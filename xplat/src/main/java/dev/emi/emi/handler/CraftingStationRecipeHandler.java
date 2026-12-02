package dev.emi.emi.handler;

import java.util.List;

import com.google.common.collect.Lists;

import org.jetbrains.annotations.Nullable;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.VanillaEmiRecipeCategories;
import dev.emi.emi.api.recipe.handler.StandardRecipeHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;

/**
 * Recipe handler for Crafting Station (craftingstation:crafting_station).
 *
 * Without a native handler EMI falls back to the JEI bridge, which limits every slot to the
 * smallest stack limit of the recipe (1 when tools are involved), so shift-filling only places
 * a single set. Using EMI's own handler treats tools as catalysts and fills up to the batch limit.
 *
 * Slot layout from craftingstation 1.20.1-1.2.3's CraftingStationMenu:
 * 0 = output, 1-9 = 3x3 grid, 10+ = adjacent containers and player inventory.
 */
public class CraftingStationRecipeHandler implements StandardRecipeHandler<ScreenHandler> {

	@Override
	public List<Slot> getInputSources(ScreenHandler handler) {
		List<Slot> list = Lists.newArrayList();
		for (int i = 1; i < handler.slots.size(); i++) {
			list.add(handler.getSlot(i));
		}
		return list;
	}

	@Override
	public List<Slot> getCraftingSlots(ScreenHandler handler) {
		List<Slot> list = Lists.newArrayList();
		for (int i = 1; i < 10; i++) {
			list.add(handler.getSlot(i));
		}
		return list;
	}

	@Override
	public @Nullable Slot getOutputSlot(ScreenHandler handler) {
		return handler.slots.get(0);
	}

	@Override
	public boolean supportsRecipe(EmiRecipe recipe) {
		return recipe.getCategory() == VanillaEmiRecipeCategories.CRAFTING && recipe.supportsRecipeTree();
	}
}
