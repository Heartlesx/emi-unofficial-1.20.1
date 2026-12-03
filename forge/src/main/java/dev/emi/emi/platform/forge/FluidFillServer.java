package dev.emi.emi.platform.forge;

import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.fluid.Fluid;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Server side of the fluid fill: empties fluid containers from the player's inventory into the open
 * machine's input tank.
 */
final class FluidFillServer {

	private FluidFillServer() {
	}

	static void fill(ServerPlayerEntity player, int syncId, Identifier fluidId, NbtCompound tag, int amount) {
		if (player.currentScreenHandler == null || player.currentScreenHandler.syncId != syncId || amount <= 0) {
			return;
		}
		Fluid fluid = ForgeRegistries.FLUIDS.getValue(fluidId);
		if (fluid == null) {
			return;
		}
		FluidStack reference = new FluidStack(fluid, 1, tag == null || tag.isEmpty() ? null : tag);
		int remaining = amount;
		for (GtTankAccess.TankRef tank : GtTankAccess.inputTanks(player.currentScreenHandler)) {
			if (remaining <= 0) {
				break;
			}
			IFluidHandler handler = tank.handler;
			FluidStack current = handler.getFluidInTank(tank.index);
			if (!current.isEmpty() && !sameFluid(current, reference)) {
				continue;
			}
			int space = handler.getTankCapacity(tank.index) - current.getAmount();
			if (space <= 0) {
				continue;
			}
			remaining -= emptyContainers(player, handler, tank.index, reference, Math.min(space, remaining));
		}
		player.currentScreenHandler.syncState();
	}

	private static int emptyContainers(ServerPlayerEntity player, IFluidHandler handler, int index, FluidStack reference, int max) {
		PlayerInventory inventory = player.getInventory();
		int filled = 0;
		for (int i = 0; i < inventory.size() && filled < max; i++) {
			ItemStack stack = inventory.getStack(i);
			if (stack.isEmpty()) {
				continue;
			}
			FluidStack contained = FluidUtil.getFluidContained(stack).orElse(FluidStack.EMPTY);
			if (contained.isEmpty() || !sameFluid(contained, reference)) {
				continue;
			}
			while (filled < max && !inventory.getStack(i).isEmpty()) {
				int before = handler.getFluidInTank(index).getAmount();
				var result = FluidUtil.tryEmptyContainer(inventory.getStack(i), handler, max - filled, player, true);
				if (!result.isSuccess()) {
					break;
				}
				int moved = handler.getFluidInTank(index).getAmount() - before;
				ItemStack current = inventory.getStack(i);
				current.decrement(1);
				if (current.isEmpty()) {
					inventory.setStack(i, ItemStack.EMPTY);
				}
				ItemStack leftover = result.getResult();
				if (!leftover.isEmpty()) {
					inventory.offerOrDrop(leftover);
				}
				if (moved <= 0) {
					break;
				}
				filled += moved;
			}
		}
		for (IItemHandler backpack : ForgeBackpackReader.itemHandlers(player)) {
			if (filled >= max) {
				break;
			}
			for (int i = 0; i < backpack.getSlots() && filled < max; i++) {
				ItemStack stack = backpack.getStackInSlot(i);
				if (stack.isEmpty()) {
					continue;
				}
				FluidStack contained = FluidUtil.getFluidContained(stack).orElse(FluidStack.EMPTY);
				if (contained.isEmpty() || !sameFluid(contained, reference)) {
					continue;
				}
				while (filled < max && !backpack.getStackInSlot(i).isEmpty()) {
					int before = handler.getFluidInTank(index).getAmount();
					var result = FluidUtil.tryEmptyContainer(backpack.getStackInSlot(i), handler, max - filled, player, true);
					if (!result.isSuccess()) {
						break;
					}
					int moved = handler.getFluidInTank(index).getAmount() - before;
					if (moved <= 0) {
						break;
					}
					backpack.extractItem(i, 1, false);
					filled += moved;
					ItemStack leftover = result.getResult();
					if (!leftover.isEmpty()) {
						ItemStack rest = backpack.insertItem(i, leftover, false);
						if (!rest.isEmpty()) {
							player.getInventory().offerOrDrop(rest);
						}
					}
				}
			}
		}
		return filled;
	}

	private static boolean sameFluid(FluidStack first, FluidStack second) {
		if (first.getFluid() != second.getFluid()) {
			return false;
		}
		return tagsEqual(first.getTag(), second.getTag());
	}

	private static boolean tagsEqual(NbtCompound first, NbtCompound second) {
		boolean firstEmpty = first == null || first.isEmpty();
		boolean secondEmpty = second == null || second.isEmpty();
		return firstEmpty ? secondEmpty : !secondEmpty && first.equals(second);
	}
}
