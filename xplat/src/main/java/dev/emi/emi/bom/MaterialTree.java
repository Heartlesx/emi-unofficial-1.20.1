package dev.emi.emi.bom;

import java.util.List;
import java.util.Map;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;

import dev.emi.emi.api.recipe.EmiPlayerInventory;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;

public class MaterialTree {
	public List<MaterialNode> goals = Lists.newArrayList();
	// Legacy single-goal field kept in sync with goals for mods compiled against EMI 1.1.x.
	public MaterialNode goal;
	public TreeCost cost = new TreeCost();
	public Map<EmiIngredient, EmiRecipe> resolutions = Maps.newHashMap();
	public Map<EmiIngredient, String> missingResolutions = Maps.newHashMap();
	public boolean craftingMode;
	public double viewX, viewY;
	public int zoom;
	public boolean hasView;
	public Map<String, FoldState> foldStates = Maps.newHashMap();
	// Bumped whenever the goals change so open screens can notice
	public int revision;

	public MaterialTree() {
	}

	public MaterialTree(EmiRecipe recipe) {
		this(recipe, recipe.getOutputs().get(0));
	}

	public MaterialTree(EmiRecipe recipe, EmiStack output) {
		addGoal(recipe, output);
	}

	public MaterialNode primaryGoal() {
		return goals.isEmpty() ? null : goals.get(0);
	}

	public void syncGoalAlias() {
		goal = primaryGoal();
	}

	public MaterialNode addGoal(EmiRecipe recipe, EmiStack output) {
		MaterialNode goal = new MaterialNode(output);
		if (recipe != null) {
			goal.defineRecipe(recipe);
			resolutions.put(goal.ingredient, recipe);
		}
		goals.add(goal);
		syncGoalAlias();
		recalculate();
		return goal;
	}

	public MaterialNode getGoal(EmiIngredient ingredient) {
		for (MaterialNode goal : goals) {
			if (goal.ingredient.equals(ingredient)) {
				return goal;
			}
		}
		return null;
	}

	public void removeGoal(MaterialNode goal) {
		goals.remove(goal);
		syncGoalAlias();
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
		for (MaterialNode goal : goals) {
			if (ingredient.equals(goal.ingredient)) {
				goal.recipe = recipe;
				goal.children = null;
				if (recipe != null) {
					goal.defineRecipe(recipe);
				}
				goal.amount = ingredient.getAmount();
			}
		}
		recalculate();
	}

	public void recalculate() {
		revision++;
		foldStates.clear();
		for (int i = 0; i < goals.size(); i++) {
			captureFoldStates(goals.get(i), Integer.toString(i));
		}
		for (MaterialNode goal : goals) {
			goal.recalculate(this);
		}
		for (int i = 0; i < goals.size(); i++) {
			restoreFoldStates(goals.get(i), Integer.toString(i));
		}
	}

	public void recalculateFromSavedState() {
		for (MaterialNode goal : goals) {
			goal.recalculate(this);
		}
		for (int i = 0; i < goals.size(); i++) {
			restoreFoldStates(goals.get(i), Integer.toString(i));
		}
	}

	public void saveFoldStates() {
		foldStates.clear();
		for (int i = 0; i < goals.size(); i++) {
			captureFoldStates(goals.get(i), Integer.toString(i));
		}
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
		cost.calculateProgress(goals, inventory);
	}

	public void calculateCost() {
		cost.calculate(goals);
	}
}
