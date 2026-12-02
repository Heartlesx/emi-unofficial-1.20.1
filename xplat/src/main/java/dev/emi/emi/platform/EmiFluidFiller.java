package dev.emi.emi.platform;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiStack;
import java.util.List;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerEntity;

/**
 * Platform hook for filling the fluid ingredients of a recipe into the open machine.
 * Implemented by the Forge module; a no-op elsewhere.
 */
public final class EmiFluidFiller {

	/**
	 * @return How many batches the available fluid can support, or {@link Integer#MAX_VALUE} when
	 *         fluid filling is not applicable and the item limit should be left alone.
	 */
	public interface Handler {
		int batchesAvailable(EmiRecipe recipe, HandledScreen<?> screen);

		void fill(EmiRecipe recipe, HandledScreen<?> screen, int batches);

		/**
		 * @return The fluid held in the player's fluid containers, as stacks with their total amount.
		 */
		default List<EmiStack> inventoryFluids(PlayerEntity player) {
			return List.of();
		}

		/**
		 * @return The fluid held in the open machine's input tanks, as stacks with their total amount.
		 */
		default List<EmiStack> screenFluids(HandledScreen<?> screen) {
			return List.of();
		}
	}

	private static Handler handler;

	private EmiFluidFiller() {
	}

	public static void set(Handler implementation) {
		handler = implementation;
	}

	public static int batchesAvailable(EmiRecipe recipe, HandledScreen<?> screen) {
		return handler == null ? Integer.MAX_VALUE : handler.batchesAvailable(recipe, screen);
	}

	public static void fill(EmiRecipe recipe, HandledScreen<?> screen, int batches) {
		if (handler != null) {
			handler.fill(recipe, screen, batches);
		}
	}

	public static List<EmiStack> inventoryFluids(PlayerEntity player) {
		return handler == null || player == null ? List.of() : handler.inventoryFluids(player);
	}

	public static List<EmiStack> screenFluids(HandledScreen<?> screen) {
		return handler == null || screen == null ? List.of() : handler.screenFluids(screen);
	}
}
