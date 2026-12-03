package dev.emi.emi.platform;

import java.util.List;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;

/**
 * Platform hook for the contents of carried Sophisticated Backpacks.
 * Implemented by the Forge module; a no-op elsewhere.
 */
public final class EmiBackpackReader {

	public interface Handler {
		/**
		 * @return The items stored in the player's carried backpacks, one stack per occupied slot.
		 *         Empty when the backpack contents are already visible in the open screen.
		 */
		List<ItemStack> contents(PlayerEntity player);

		/**
		 * @return Up to {@code amount} matching items taken out of the player's carried backpacks,
		 *         or an empty stack when nothing could be taken.
		 */
		ItemStack extractItem(PlayerEntity player, ItemStack template, int amount);
	}

	private static Handler handler;

	private EmiBackpackReader() {
	}

	public static void set(Handler implementation) {
		handler = implementation;
	}

	public static List<ItemStack> contents(PlayerEntity player) {
		return handler == null || player == null ? List.of() : handler.contents(player);
	}

	public static ItemStack extractItem(PlayerEntity player, ItemStack template, int amount) {
		if (handler == null || player == null || template.isEmpty() || amount <= 0) {
			return ItemStack.EMPTY;
		}
		return handler.extractItem(player, template, amount);
	}
}
