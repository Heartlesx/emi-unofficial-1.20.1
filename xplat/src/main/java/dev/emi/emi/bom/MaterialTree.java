package dev.emi.emi.bom;

import java.util.Map;

import com.google.common.collect.Maps;

import dev.emi.emi.api.recipe.EmiPlayerInventory;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;

public class MaterialTree {
	public MaterialNode goal;
	public TreeCost cost = new TreeCost();
	public Map<EmiIngredient, EmiRecipe> resolutions = Maps.newHashMap();
	public Map<EmiIngredient, String> missingResolutions = Maps.newHashMap();
	public long batches = 1;
	public boolean craftingMode;
	public double viewX, viewY;
	public int zoom;
	public boolean hasView;
	public Map<String, FoldState> foldStates = Maps.newHashMap();

	public MaterialTree(EmiRecipe recipe) {
		this(recipe, recipe.getOutputs().get(0));
	}

	public MaterialTree(EmiRecipe recipe, EmiStack output) {
		goal = new MaterialNode(output);
		if (recipe != null) {
			goal.defineRecipe(recipe);
			resolutions.put(goal.ingredient, recipe);
		}
		recalculate();
	}

	public EmiRecipe getRecipe(EmiIngredient stack) {
		EmiRecipe recipe = resolutions.get(stack);
		if (recipe == null && !resolutions.containsKey(stack)) {
			recipe = BoM.getRecipe(stack);
		}
		if (recipe == null && missingResolutions.containsKey(stack)) {
			recipe = BoM.getRecipe(stack);
		}
		return recipe;
	}

	public void addResolution(EmiIngredient ingredient, EmiRecipe recipe) {
		missingResolutions.remove(ingredient);
		resolutions.put(ingredient, recipe);
		if (ingredient.equals(goal.ingredient)) {
			goal.recipe = recipe;
			goal.children = null;
			if (recipe != null) {
				goal.defineRecipe(recipe);
			}
			goal.amount = ingredient.getAmount();
		}
		recalculate();
	}

	public void recalculate() {
		captureFoldStates(goal, "");
		goal.recalculate(this);
		restoreFoldStates(goal, "");
	}

	public void recalculateFromSavedState() {
		goal.recalculate(this);
		restoreFoldStates(goal, "");
	}

	public void saveFoldStates() {
		captureFoldStates(goal, "");
	}

	private void captureFoldStates(MaterialNode node, String path) {
		if (node == null) return;
		if (node.recipe != null) foldStates.put(path, node.state);
		if (node.children != null) {
			for (int i = 0; i < node.children.size(); i++) {
				captureFoldStates(node.children.get(i), path + "/" + i);
			}
		}
	}

	private void restoreFoldStates(MaterialNode node, String path) {
		if (node == null) return;
		FoldState state = foldStates.get(path);
		if (state != null && node.recipe != null) node.state = state;
		if (node.children != null) {
			for (int i = 0; i < node.children.size(); i++) {
				restoreFoldStates(node.children.get(i), path + "/" + i);
			}
		}
	}

	public void calculateProgress(EmiPlayerInventory inventory) {
		cost.calculateProgress(goal, batches, inventory);
	}

	public void calculateCost() {
		cost.calculate(goal, batches);
	}
}
