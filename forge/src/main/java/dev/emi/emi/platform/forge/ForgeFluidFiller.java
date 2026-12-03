package dev.emi.emi.platform.forge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.platform.EmiFluidFiller;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.Fluid;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Client side of the fluid fill: works out how many batches the tanks and the player's fluid
 * containers can support, and asks the server to move the fluid into the machine.
 */
public class ForgeFluidFiller implements EmiFluidFiller.Handler {

	@Override
	public int batchesAvailable(EmiRecipe recipe, HandledScreen<?> screen) {
		if (!EmiFluidNetworking.supported || screen == null) {
			return Integer.MAX_VALUE;
		}
		Map<FluidKey, Long> needs = needs(recipe);
		if (needs.isEmpty()) {
			return Integer.MAX_VALUE;
		}
		List<GtTankAccess.TankRef> tanks = GtTankAccess.inputTanks(screen.getScreenHandler());
		if (tanks.isEmpty()) {
			return Integer.MAX_VALUE;
		}
		Map<FluidKey, Long> containers = containerFluid();
		long batches = Long.MAX_VALUE;
		for (Map.Entry<FluidKey, Long> need : needs.entrySet()) {
			long available = 0;
			for (GtTankAccess.TankRef tank : tanks) {
				FluidStack current = tank.fluid;
				if (!current.isEmpty() && !matches(current, need.getKey())) {
					continue;
				}
				long space = tank.handler.getTankCapacity(tank.index) - current.getAmount();
				long stored = containers.getOrDefault(need.getKey(), 0L);
				available = current.getAmount() + (space > 0 ? Math.min(space, stored) : stored);
				break;
			}
			batches = Math.min(batches, available / Math.max(1, need.getValue()));
		}
		return (int) Math.min(batches, Integer.MAX_VALUE);
	}

	@Override
	public void fill(EmiRecipe recipe, HandledScreen<?> screen, int batches) {
		if (!EmiFluidNetworking.supported || screen == null) {
			return;
		}
		if (GtTankAccess.inputTanks(screen.getScreenHandler()).isEmpty()) {
			return;
		}
		int available = batchesAvailable(recipe, screen);
		int use = available == Integer.MAX_VALUE ? batches : Math.min(batches, available);
		if (use <= 0) {
			return;
		}
		for (Map.Entry<FluidKey, Long> need : needs(recipe).entrySet()) {
			long amount = need.getValue() * use;
			if (amount <= 0) {
				continue;
			}
			EmiFluidNetworking.sendFill(screen.getScreenHandler().syncId, need.getKey().fluid,
				need.getKey().tag, (int) Math.min(amount, Integer.MAX_VALUE));
		}
	}

	private static Map<FluidKey, Long> needs(EmiRecipe recipe) {
		Map<FluidKey, Long> needs = new LinkedHashMap<>();
		for (EmiIngredient ingredient : recipe.getInputs()) {
			if (ingredient.isEmpty()) {
				continue;
			}
			for (EmiStack stack : ingredient.getEmiStacks()) {
				if (!(stack.getKey() instanceof Fluid fluid)) {
					continue;
				}
				Identifier id = ForgeRegistries.FLUIDS.getKey(fluid);
				if (id == null) {
					continue;
				}
				FluidKey key = new FluidKey(id, stack.getNbt());
				needs.merge(key, Math.max(1, stack.getAmount()), Long::sum);
				break;
			}
		}
		return needs;
	}

	@Override
	public List<EmiStack> inventoryFluids(PlayerEntity player) {
		List<EmiStack> stacks = new ArrayList<>();
		for (Map.Entry<FluidKey, Long> entry : containerFluid(player).entrySet()) {
			Fluid fluid = ForgeRegistries.FLUIDS.getValue(entry.getKey().fluid);
			if (fluid != null) {
				stacks.add(EmiStack.of(fluid, entry.getKey().tag.isEmpty() ? null : entry.getKey().tag, entry.getValue()));
			}
		}
		return stacks;
	}

	@Override
	public List<EmiStack> screenFluids(HandledScreen<?> screen) {
		List<EmiStack> stacks = new ArrayList<>();
		Map<IFluidHandler, Set<Integer>> seen = new IdentityHashMap<>();
		for (GtTankAccess.TankRef tank : GtTankAccess.inputTanks(screen.getScreenHandler())) {
			if (tank.fluid.isEmpty()) {
				continue;
			}
			if (!seen.computeIfAbsent(tank.handler, key -> new HashSet<>()).add(tank.index)) {
				continue;
			}
			Fluid fluid = tank.fluid.getFluid();
			if (ForgeRegistries.FLUIDS.getKey(fluid) == null) {
				continue;
			}
			NbtCompound tag = tank.fluid.getTag();
			stacks.add(EmiStack.of(fluid, tag == null || tag.isEmpty() ? null : tag, tank.fluid.getAmount()));
		}
		return stacks;
	}

	private static Map<FluidKey, Long> containerFluid() {
		return containerFluid(MinecraftClient.getInstance().player);
	}

	private static Map<FluidKey, Long> containerFluid(PlayerEntity player) {
		Map<FluidKey, Long> fluids = new LinkedHashMap<>();
		if (player == null) {
			return fluids;
		}
		for (ItemStack stack : player.getInventory().main) {
			addContainer(fluids, stack);
		}
		for (ItemStack stack : player.getInventory().offHand) {
			addContainer(fluids, stack);
		}
		for (ItemStack stack : ForgeBackpackReader.carriedContents(player)) {
			addContainer(fluids, stack);
		}
		return fluids;
	}

	private static void addContainer(Map<FluidKey, Long> fluids, ItemStack stack) {
		if (stack.isEmpty()) {
			return;
		}
		FluidStack contained = FluidUtil.getFluidContained(stack).orElse(FluidStack.EMPTY);
		if (contained.isEmpty() || contained.getFluid() == null) {
			return;
		}
		Identifier id = ForgeRegistries.FLUIDS.getKey(contained.getFluid());
		if (id == null) {
			return;
		}
		FluidKey key = new FluidKey(id, contained.getTag());
		fluids.merge(key, (long) contained.getAmount() * stack.getCount(), Long::sum);
	}

	private static boolean matches(FluidStack stack, FluidKey key) {
		Identifier id = ForgeRegistries.FLUIDS.getKey(stack.getFluid());
		return key.fluid.equals(id) && key.tag.equals(normalize(stack.getTag()));
	}

	private static NbtCompound normalize(NbtCompound tag) {
		return tag == null ? new NbtCompound() : tag;
	}

	private static final class FluidKey {
		private final Identifier fluid;
		private final NbtCompound tag;

		private FluidKey(Identifier fluid, NbtCompound tag) {
			this.fluid = fluid;
			this.tag = normalize(tag);
		}

		@Override
		public boolean equals(Object obj) {
			return obj instanceof FluidKey other && fluid.equals(other.fluid) && tag.equals(other.tag);
		}

		@Override
		public int hashCode() {
			return 31 * fluid.hashCode() + tag.hashCode();
		}
	}
}
