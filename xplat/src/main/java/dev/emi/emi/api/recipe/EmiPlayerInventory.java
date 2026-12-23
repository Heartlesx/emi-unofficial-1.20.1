package dev.emi.emi.api.recipe;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.jetbrains.annotations.ApiStatus;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.google.common.collect.Sets;

import dev.emi.emi.EmiPort;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.handler.EmiCraftContext;
import dev.emi.emi.api.recipe.handler.EmiRecipeHandler;
import dev.emi.emi.api.recipe.handler.StandardRecipeHandler;
import dev.emi.emi.api.stack.Comparison;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.platform.EmiBackpackReader;
import dev.emi.emi.platform.EmiFluidFiller;
import dev.emi.emi.platform.EmiNetworkReader;
import dev.emi.emi.registry.EmiRecipeFiller;
import dev.emi.emi.registry.EmiStackList;
import dev.emi.emi.runtime.EmiFavorite;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;

@SuppressWarnings({"unchecked", "rawtypes"})
public class EmiPlayerInventory {
	private final Comparison none = Comparison.DEFAULT_COMPARISON;
	private final Comparison strict = EmiPort.compareStrict();
	public Map<EmiStack, EmiStack> inventory = Maps.newHashMap();
	/**
	 * Stock of the storage network behind the open screen (AE2 ME terminals). Kept separate from
	 * {@link #inventory} so that the craftables sidebar still only lists what the player carries;
	 * the recipe tree, missing-ingredient overlays and fill button do consider it.
	 */
	private Map<EmiStack, EmiStack> external = Map.of();
	
	@Deprecated
	@ApiStatus.Internal
	public EmiPlayerInventory(PlayerEntity entity) {
		external = EmiNetworkReader.contents();
		HandledScreen<?> screen = EmiApi.getHandledScreen();
		if (screen != null && screen.getScreenHandler() != null) {
			if (screen.getScreenHandler().getCursorStack() != null) {
				addStack(screen.getScreenHandler().getCursorStack());
			}
			List<EmiRecipeHandler<?>> handlers = (List) EmiRecipeFiller.getAllHandlers(screen);
			if (!handlers.isEmpty()) {
				if (handlers.get(0) instanceof StandardRecipeHandler standard) {
					List<Slot> slots = standard.getInputSources(screen.getScreenHandler());
					for (Slot slot : slots) {
						if (slot.canTakeItems(entity)) {
							addStack(slot.getStack());
						}
					}
					addInventoryFluids(entity);
					addBackpackContents(entity);
					return;
				}
			}
		}

		PlayerInventory pInv = entity.getInventory();
		for (int i = 0; i < pInv.main.size(); i++) {
			addStack(pInv.main.get(i));
		}
		addInventoryFluids(entity);
		addBackpackContents(entity);
	}

	public EmiPlayerInventory(List<EmiStack> stacks) {
		external = EmiNetworkReader.contents();
		for (EmiStack stack : stacks) {
			addStack(stack);
		}
		HandledScreen<?> screen = EmiApi.getHandledScreen();
		if (screen != null && screen.getScreenHandler() != null) {
			if (screen.getScreenHandler().getCursorStack() != null) {
				addStack(screen.getScreenHandler().getCursorStack());
			}
		}
		addInventoryFluids(MinecraftClient.getInstance().player);
		addBackpackContents(MinecraftClient.getInstance().player);
	}

	private void addBackpackContents(PlayerEntity player) {
		for (ItemStack stack : EmiBackpackReader.contents(player)) {
			addStack(stack);
		}
	}

	private void addInventoryFluids(PlayerEntity player) {
		for (EmiStack stack : EmiFluidFiller.inventoryFluids(player)) {
			addStack(stack);
		}
		for (EmiStack stack : EmiFluidFiller.screenFluids(EmiApi.getHandledScreen())) {
			addStack(stack);
		}
	}

	public static EmiPlayerInventory of(PlayerEntity entity) {
		HandledScreen<?> screen = EmiApi.getHandledScreen();
		if (screen != null) {
			List<EmiRecipeHandler<?>> handlers = (List) EmiRecipeFiller.getAllHandlers(screen);
			if (!handlers.isEmpty()) {
				return handlers.get(0).getInventory((HandledScreen) screen);
			}
		}
		if (entity == null) {
			return new EmiPlayerInventory(List.of());
		}
		return new EmiPlayerInventory(entity);
	}

	private void addStack(ItemStack is) {
		EmiStack stack = EmiStack.of(is).comparison(c -> none);
		addStack(stack);
	}

	private void addStack(EmiStack stack) {
		if (!stack.isEmpty()) {
			inventory.merge(stack, stack, (a, b) -> a.setAmount(a.getAmount() + b.getAmount()));
		}
	}

	public Predicate<EmiRecipe> getPredicate() {
		HandledScreen screen = EmiApi.getHandledScreen();
		List<EmiRecipeHandler> handlers = EmiRecipeFiller.getAllHandlers(screen);
		if (!handlers.isEmpty()) {
			// The craftables sidebar keeps its carried-only behaviour; the network hint lives in
			// the recipe tree instead.
			EmiCraftContext context = new EmiCraftContext(screen, carriedOnly(), EmiCraftContext.Type.CRAFTABLE);
			return r -> {
				EmiRecipe handlerRecipe = EmiRecipeFiller.forHandler(r);
				for (int i = 0; i < handlers.size(); i++) {
					EmiRecipeHandler handler = handlers.get(i);
					if (handler.supportsRecipe(handlerRecipe)) {
						return handler.canCraft(handlerRecipe, context);
					}
				}
				return false;
			};
		}
		return null;
	}

	public List<EmiIngredient> getCraftables() {
		Predicate<EmiRecipe> predicate = getPredicate();
		if (predicate == null) {
			return List.of();
		}
		Set<EmiRecipe> set = Sets.newHashSet();
		for (EmiStack stack : inventory.keySet()) {
			set.addAll(EmiApi.getRecipeManager().getRecipesByInput(stack));
		}
		return set.stream().filter(r -> !r.hideCraftable() && predicate.test(r) && r.getOutputs().size() > 0)
			.map(r -> new EmiFavorite.Craftable(r))
			.sorted((a, b) -> {
				int i = Integer.compare(
					EmiStackList.getIndex(a.getStack()),
					EmiStackList.getIndex(b.getStack()));
				if (i != 0) {
					return i;
				}
				return Long.compare(a.getAmount(), b.getAmount());
			}).collect(Collectors.toList());
	}

	public List<Boolean> getCraftAvailability(EmiRecipe recipe) {
		Object2LongMap<EmiStack> used = new Object2LongOpenHashMap<>();
		List<Boolean> states = Lists.newArrayList();
		outer:
		for (EmiIngredient ingredient : recipe.getInputs()) {
			if (EmiRecipeFiller.isFluidIngredient(ingredient)) {
				states.add(true);
				continue;
			}
			for (EmiStack stack : ingredient.getEmiStacks()) {
				long desired = stack.getAmount();
				long alreadyUsed = used.getOrDefault(stack, 0);
				long available = getAvailableAmount(stack) - alreadyUsed;
				if (available >= desired) {
					used.put(stack, desired + alreadyUsed);
					states.add(true);
					continue outer;
				}
			}
			states.add(false);
		}
		return states;
	}

	public boolean canCraft(EmiRecipe recipe) {
		return canCraft(recipe, 1);
	}

	public boolean canCraft(EmiRecipe recipe, long amount) {
		return canCraft(recipe, amount, true);
	}

	/**
	 * Same as {@link #canCraft(EmiRecipe, long)}, but ignores the open network's stock so the
	 * result matches the carried-only recipe tree progress.
	 */
	public boolean canCraftCarried(EmiRecipe recipe) {
		return canCraftCarried(recipe, 1);
	}

	public boolean canCraftCarried(EmiRecipe recipe, long amount) {
		return canCraft(recipe, amount, false);
	}

	private boolean canCraft(EmiRecipe recipe, long amount, boolean includeNetwork) {
		Object2LongMap<EmiStack> used = new Object2LongOpenHashMap<>();
		outer:
		for (EmiIngredient ingredient : recipe.getInputs()) {
			if (ingredient.isEmpty()) {
				continue;
			}
			if (EmiRecipeFiller.isFluidIngredient(ingredient)) {
				continue;
			}
			for (EmiStack stack : ingredient.getEmiStacks()) {
				long desired = stack.getAmount() * amount;
				long alreadyUsed = used.getOrDefault(stack, 0);
				if (getAvailableAmount(stack, includeNetwork) - alreadyUsed >= desired) {
					used.put(stack, desired + alreadyUsed);
					continue outer;
				}
			}
			return false;
		}
		return true;
	}

	private long getAvailableAmount(EmiStack stack) {
		return getAvailableAmount(stack, true);
	}

	private long getAvailableAmount(EmiStack stack, boolean includeNetwork) {
		long amount = 0;
		EmiStack own = inventory.get(stack);
		if (own != null) {
			amount += own.getAmount();
		}
		if (includeNetwork) {
			EmiStack network = external.get(stack);
			if (network != null) {
				amount += network.getAmount();
			}
		}
		return amount;
	}

	/**
	 * A view sharing the carried items but without the network stock. The craftables sidebar and
	 * synthetic favorites use this so their state stays consistent with the recipe tree.
	 */
	public EmiPlayerInventory carriedOnly() {
		EmiPlayerInventory view = new EmiPlayerInventory();
		view.inventory = inventory;
		return view;
	}

	private EmiPlayerInventory() {
	}

	public boolean hasStack(EmiStack stack) {
		return getAvailableAmount(stack) > 0;
	}

	/**
	 * The open network's stock. Used for display only: the recipe tree counts carried items
	 * so that its material list still works as a list of things to fetch.
	 */
	public Iterable<EmiStack> getNetworkStacks() {
		return external.values();
	}

	public boolean isEqual(EmiPlayerInventory other) {
		if (other == null) {
			return false;
		}
		Comparison comparison = Comparison.of((a, b) -> {
			return strict.compare(a, b) && a.getAmount() == b.getAmount();
		});
		if (other.inventory.size() != inventory.size()) {
			return false;
		} else {
			for (EmiStack stack : inventory.keySet()) {
				if (!other.inventory.containsKey(stack) || !other.inventory.get(stack).isEqual(stack, comparison)) {
					return false;
				}
			}
		}
		return true;
	}
}
