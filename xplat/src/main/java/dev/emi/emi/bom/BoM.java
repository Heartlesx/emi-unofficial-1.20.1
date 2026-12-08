package dev.emi.emi.bom;

import java.util.Map;
import java.util.Set;
import java.util.List;

import com.google.common.collect.Maps;
import com.google.common.collect.Sets;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.common.collect.Lists;

import dev.emi.emi.EmiPort;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiResolutionRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.stack.TagEmiIngredient;
import dev.emi.emi.api.stack.serializer.EmiIngredientSerializer;
import dev.emi.emi.data.RecipeDefaults;
import dev.emi.emi.runtime.EmiPersistentData;
import dev.emi.emi.runtime.EmiLog;
import dev.emi.emi.screen.BoMScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;
import net.minecraft.util.JsonHelper;

public class BoM {
	private static RecipeDefaults defaults = new RecipeDefaults();
	public static MaterialTree tree;
	public static List<MaterialTree> trees = Lists.newArrayList();
	public static List<MaterialTree> archivedTrees = Lists.newArrayList();
	private static EmiStack activeGoal;
	public static final int MAX_TREES = 10;
	public static final int MAX_GOALS = 5;
	public static Map<EmiIngredient, EmiRecipe> defaultRecipes = Maps.newHashMap();
	public static Map<EmiIngredient, EmiRecipe> addedRecipes = Maps.newHashMap();
	public static Set<EmiRecipe> disabledRecipes = Sets.newHashSet();
	public static boolean craftingMode = false;

	public static void setDefaults(RecipeDefaults defaults) {
		BoM.defaults = defaults;
		MinecraftClient.getInstance().execute(() -> reload());
	}

	public static JsonObject saveAdded() {
		JsonArray added = new JsonArray();
		JsonObject addedTags = new JsonObject();
		JsonObject resolutions = new JsonObject();
		Set<Identifier> placed = Sets.newHashSet();
		for (Map.Entry<EmiIngredient, EmiRecipe> entry : addedRecipes.entrySet()) {
			EmiRecipe recipe = entry.getValue();
			if (recipe instanceof EmiResolutionRecipe err) {
				if (err.ingredient instanceof TagEmiIngredient tei) {
					JsonElement el = EmiIngredientSerializer.getSerialized(tei.copy().setAmount(1).setChance(1));
					JsonElement val = EmiIngredientSerializer.getSerialized(err.stack);
					if (el != null && JsonHelper.isString(el) && val != null) {
						addedTags.add(el.getAsString(), val);
					}
				}
			} else if (recipe != null && recipe.getId() != null && !placed.contains(recipe.getId())) {
				DefaultStatus status = getRecipeStatus(recipe);
				placed.add(recipe.getId());
				if (status == DefaultStatus.FULL) {
					added.add(recipe.getId().toString());
				} else if (status == DefaultStatus.PARTIAL) {
					JsonArray arr = new JsonArray();
					for (EmiStack stack : recipe.getOutputs()) {
						if (getRecipe(stack) == recipe) {
							JsonElement el = EmiIngredientSerializer.getSerialized(stack);
							if (el != null) {
								arr.add(el);
							}
						}
					}
					if (!arr.isEmpty()) {
						resolutions.add(recipe.getId().toString(), arr);
					}
				}
			}
		}
		JsonArray disabled = new JsonArray();
		for (EmiRecipe recipe : disabledRecipes) {
			if (recipe != null && recipe.getId() != null) {
				disabled.add(recipe.getId().toString());
			}
		}
		JsonObject obj = new JsonObject();
		obj.add("added", added);
		obj.add("tags", addedTags);
		obj.add("resolutions", resolutions);
		obj.add("disabled", disabled);
		return obj;
	}

	public static void loadAdded(JsonObject object) {
		addedRecipes.clear();
		disabledRecipes.clear();
		JsonArray disabled = JsonHelper.getArray(object, "disabled", new JsonArray());
		for (JsonElement el : disabled) {
			Identifier id = EmiPort.id(el.getAsString());
			EmiRecipe recipe = EmiApi.getRecipeManager().getRecipe(id);
			disabledRecipes.add(recipe);
		}
		JsonArray added = JsonHelper.getArray(object, "added", new JsonArray());
		for (JsonElement el : added) {
			Identifier id = EmiPort.id(el.getAsString());
			EmiRecipe recipe = EmiApi.getRecipeManager().getRecipe(id);
			if (recipe != null && !disabledRecipes.contains(recipe)) {
				for (EmiStack output : recipe.getOutputs()) {
					addedRecipes.put(output, recipe);
				}
			}
		}
		JsonObject resolutions = JsonHelper.getObject(object, "resolutions", new JsonObject());
		for (String key : resolutions.keySet()) {
			Identifier id = EmiPort.id(key);
			EmiRecipe recipe = EmiApi.getRecipeManager().getRecipe(id);
			if (recipe != null && JsonHelper.hasArray(resolutions, key)) {
				JsonArray arr = JsonHelper.getArray(resolutions, key);
				for (JsonElement el : arr) {
					EmiIngredient stack = EmiIngredientSerializer.getDeserialized(el);
					if (!stack.isEmpty()) {
						addedRecipes.put(stack, recipe);
					}
				}
			}
		}
		JsonObject addedTags = JsonHelper.getObject(object, "tags", new JsonObject());
		for (String key : addedTags.keySet()) {
			EmiIngredient tag = EmiIngredientSerializer.getDeserialized(new JsonPrimitive(key));
			EmiIngredient stack = EmiIngredientSerializer.getDeserialized(addedTags.get(key));
			if (!tag.isEmpty() && !stack.isEmpty() && stack.getEmiStacks().size() == 1 && tag.getEmiStacks().containsAll(stack.getEmiStacks())) {
				addedRecipes.put(tag, new EmiResolutionRecipe(tag, stack.getEmiStacks().get(0)));
			}
		}
	}

	public static JsonObject saveTrees() {
		if (MinecraftClient.getInstance().currentScreen instanceof BoMScreen screen) {
			screen.saveCurrentView();
		}
		JsonArray savedTrees = new JsonArray();
		for (MaterialTree savedTree : trees) {
			JsonObject plan = saveTree(savedTree);
			if (plan != null) savedTrees.add(plan);
		}
		JsonArray savedArchivedTrees = new JsonArray();
		for (MaterialTree savedTree : archivedTrees) {
			JsonObject plan = saveTree(savedTree);
			if (plan != null) savedArchivedTrees.add(plan);
		}
		JsonObject result = new JsonObject();
		result.add("trees", savedTrees);
		result.add("archived", savedArchivedTrees);
		JsonElement active = activeGoal == null ? null : EmiIngredientSerializer.getSerialized(activeGoal);
		if (active != null) result.add("active", active);
		return result;
	}

	private static JsonObject saveTree(MaterialTree savedTree) {
		savedTree.saveFoldStates();
		JsonObject plan = new JsonObject();
		JsonArray goals = new JsonArray();
		for (MaterialNode goal : savedTree.goals) {
			JsonElement serialized = EmiIngredientSerializer.getSerialized(goal.ingredient);
			if (serialized == null) continue;
			JsonObject savedGoal = new JsonObject();
			savedGoal.add("goal", serialized);
			savedGoal.addProperty("goalAmount", goal.amount);
			savedGoal.addProperty("batches", goal.batches);
			goals.add(savedGoal);
		}
		if (goals.isEmpty()) return null;
		plan.add("goals", goals);
		plan.addProperty("crafting", savedTree == tree ? craftingMode : savedTree.craftingMode);
		plan.addProperty("viewX", savedTree.viewX);
		plan.addProperty("viewY", savedTree.viewY);
		plan.addProperty("zoom", savedTree.zoom);
		plan.addProperty("hasView", savedTree.hasView);
		JsonArray resolutions = new JsonArray();
		for (Map.Entry<EmiIngredient, EmiRecipe> entry : savedTree.resolutions.entrySet()) {
			addResolutionJson(resolutions, entry.getKey(), entry.getValue());
		}
		for (Map.Entry<EmiIngredient, String> entry : savedTree.missingResolutions.entrySet()) {
			JsonObject resolution = new JsonObject();
			JsonElement ingredient = EmiIngredientSerializer.getSerialized(entry.getKey());
			if (ingredient != null) {
				resolution.add("ingredient", ingredient);
				resolution.addProperty("id", entry.getValue());
				resolutions.add(resolution);
			}
		}
		plan.add("resolutions", resolutions);
		JsonObject folds = new JsonObject();
		savedTree.foldStates.forEach((path, state) -> folds.addProperty(path, state.name()));
		plan.add("folds", folds);
		return plan;
	}

	private static void addResolutionJson(JsonArray resolutions, EmiIngredient ingredient, EmiRecipe recipe) {
		JsonElement serializedIngredient = EmiIngredientSerializer.getSerialized(ingredient);
		if (serializedIngredient == null) return;
		JsonObject resolution = new JsonObject();
		resolution.add("ingredient", serializedIngredient);
		if (recipe instanceof EmiResolutionRecipe err) {
			JsonElement stack = EmiIngredientSerializer.getSerialized(err.stack);
			if (stack != null) resolution.add("stack", stack);
		} else if (recipe != null && recipe.getId() != null) {
			resolution.addProperty("id", recipe.getId().toString());
		} else {
			resolution.addProperty("raw", true);
		}
		resolutions.add(resolution);
	}

	public static void loadTrees(JsonObject object) {
		trees.clear();
		archivedTrees.clear();
		tree = null;
		activeGoal = null;
		craftingMode = false;
		loadTreeList(JsonHelper.getArray(object, "trees", new JsonArray()), trees);
		if (trees.size() > MAX_TREES) {
			trees = Lists.newArrayList(trees.subList(0, MAX_TREES));
		}
		loadTreeList(JsonHelper.getArray(object, "archived", new JsonArray()), archivedTrees);
		if (JsonHelper.hasElement(object, "active")) {
			EmiIngredient savedGoal = EmiIngredientSerializer.getDeserialized(object.get("active"));
			if (!savedGoal.isEmpty() && savedGoal.getEmiStacks().size() == 1) {
				activeGoal = savedGoal.getEmiStacks().get(0).copy().setAmount(1).setChance(1);
				for (MaterialTree loadedTree : trees) {
					if (hasGoal(loadedTree, activeGoal)) {
						tree = loadedTree;
						craftingMode = loadedTree.craftingMode;
						break;
					}
				}
			}
		}
	}

	private static void loadTreeList(JsonArray savedTrees, List<MaterialTree> destination) {
		for (JsonElement element : savedTrees) {
			MaterialTree loadedTree = loadTree(element);
			if (loadedTree != null && !containsGoal(trees, loadedTree.primaryGoal().ingredient)
				&& !containsGoal(archivedTrees, loadedTree.primaryGoal().ingredient)) {
				destination.add(loadedTree);
			}
		}
	}

	private static MaterialTree loadTree(JsonElement element) {
		try {
			JsonObject plan = element.getAsJsonObject();
			boolean legacy = !JsonHelper.hasArray(plan, "goals");
			MaterialTree loadedTree = new MaterialTree();
			if (legacy) {
				MaterialNode goal = loadGoalNode(plan.get("goal"),
					JsonHelper.getLong(plan, "goalAmount", 0), JsonHelper.getLong(plan, "batches", 1));
				if (goal == null) return null;
				loadedTree.goals.add(goal);
			} else {
				for (JsonElement goalElement : JsonHelper.getArray(plan, "goals")) {
					JsonObject savedGoal = goalElement.getAsJsonObject();
					MaterialNode goal = loadGoalNode(savedGoal.get("goal"),
						JsonHelper.getLong(savedGoal, "goalAmount", 0), JsonHelper.getLong(savedGoal, "batches", 1));
					if (goal != null) {
						loadedTree.goals.add(goal);
					}
				}
				if (loadedTree.goals.isEmpty()) return null;
			}
			loadedTree.syncGoalAlias();
			for (MaterialNode goal : loadedTree.goals) {
				if (goal.recipe != null) {
					loadedTree.resolutions.put(goal.ingredient, goal.recipe);
				}
			}
			loadedTree.craftingMode = JsonHelper.getBoolean(plan, "crafting", false);
			loadedTree.viewX = JsonHelper.getDouble(plan, "viewX", 0);
			loadedTree.viewY = JsonHelper.getDouble(plan, "viewY", 0);
			loadedTree.zoom = JsonHelper.getInt(plan, "zoom", 0);
			loadedTree.hasView = JsonHelper.getBoolean(plan, "hasView", false);
			JsonObject folds = JsonHelper.getObject(plan, "folds", new JsonObject());
			for (String path : folds.keySet()) {
				try {
					loadedTree.foldStates.put(legacy ? "0" + path : path, FoldState.valueOf(folds.get(path).getAsString()));
				} catch (IllegalArgumentException ignored) {
				}
			}
			JsonArray resolutions = JsonHelper.getArray(plan, "resolutions", new JsonArray());
			for (JsonElement resolutionElement : resolutions) {
				JsonObject resolution = resolutionElement.getAsJsonObject();
				EmiIngredient ingredient = EmiIngredientSerializer.getDeserialized(resolution.get("ingredient"));
				if (ingredient.isEmpty()) continue;
				if (JsonHelper.hasString(resolution, "id")) {
					String idString = JsonHelper.getString(resolution, "id");
					EmiRecipe recipe = EmiApi.getRecipeManager().getRecipe(EmiPort.id(idString));
					if (recipe == null) {
						loadedTree.missingResolutions.put(ingredient, idString);
						for (MaterialNode goal : loadedTree.goals) {
							if (ingredient.equals(goal.ingredient)) {
								loadedTree.resolutions.remove(goal.ingredient);
								goal.recipe = getRecipe(goal.ingredient);
								if (goal.recipe != null) goal.defineRecipe(goal.recipe);
							}
						}
					} else {
						loadedTree.resolutions.put(ingredient, recipe);
						for (MaterialNode goal : loadedTree.goals) {
							if (ingredient.equals(goal.ingredient)) {
								goal.defineRecipe(recipe);
							}
						}
					}
				} else if (JsonHelper.hasElement(resolution, "stack")) {
					EmiIngredient stack = EmiIngredientSerializer.getDeserialized(resolution.get("stack"));
					if (!stack.isEmpty() && stack.getEmiStacks().size() == 1) {
						EmiRecipe selected = new EmiResolutionRecipe(ingredient, stack.getEmiStacks().get(0));
						loadedTree.resolutions.put(ingredient, selected);
						for (MaterialNode goal : loadedTree.goals) {
							if (ingredient.equals(goal.ingredient)) goal.defineRecipe(selected);
						}
					}
				} else {
					loadedTree.resolutions.put(ingredient, null);
					for (MaterialNode goal : loadedTree.goals) {
						if (ingredient.equals(goal.ingredient)) goal.defineRecipe(null);
					}
				}
			}
			loadedTree.recalculateFromSavedState();
			return loadedTree;
		} catch (Exception e) {
			EmiLog.error("Failed to load recipe tree", e);
			return null;
		}
	}

	private static MaterialNode loadGoalNode(JsonElement serialized, long amount, long batches) {
		if (serialized == null) return null;
		EmiIngredient ingredient = EmiIngredientSerializer.getDeserialized(serialized);
		if (ingredient.isEmpty() || ingredient.getEmiStacks().size() != 1) return null;
		EmiStack stack = ingredient.getEmiStacks().get(0).copy().setAmount(1).setChance(1);
		EmiRecipe recipe = getRecipe(stack);
		if (amount <= 0) {
			amount = getGoalAmount(recipe, stack);
		}
		stack.setAmount(Math.max(1, amount));
		MaterialNode goal = new MaterialNode(stack);
		if (recipe != null) {
			goal.defineRecipe(recipe);
		}
		goal.batches = Math.max(1, batches);
		return goal;
	}

	private static boolean containsGoal(List<MaterialTree> candidates, EmiIngredient goal) {
		return candidates.stream().anyMatch(existing -> existing.primaryGoal() != null
			&& sameGoal(existing.primaryGoal().ingredient, goal));
	}

	private static boolean hasGoal(MaterialTree tree, EmiIngredient ingredient) {
		return tree.goals.stream().anyMatch(goal -> sameGoal(goal.ingredient, ingredient));
	}

	public static boolean setGoal(EmiRecipe recipe) {
		return setGoal(recipe, recipe.getOutputs().get(0));
	}

	public static boolean setGoal(EmiRecipe recipe, EmiStack output) {
		if (MinecraftClient.getInstance().currentScreen instanceof BoMScreen screen) {
			screen.saveCurrentView();
		}
		for (MaterialTree existing : trees) {
			if (hasGoal(existing, output)) {
				activate(existing);
				return true;
			}
		}
		for (MaterialTree archived : archivedTrees) {
			if (hasGoal(archived, output)) {
				if (trees.size() >= MAX_TREES) {
					showTreeLimitMessage();
					return false;
				}
				archivedTrees.remove(archived);
				trees.add(0, archived);
				activate(archived);
				return true;
			}
		}
		if (trees.size() >= MAX_TREES) {
			showTreeLimitMessage();
			return false;
		}
		EmiStack goalOutput = output.copy().setAmount(getGoalAmount(recipe, output));
		MaterialTree created = new MaterialTree(recipe, goalOutput);
		trees.add(0, created);
		activate(created);
		return true;
	}

	public static boolean addGoalToActive(EmiRecipe recipe, EmiStack output) {
		if (MinecraftClient.getInstance().currentScreen instanceof BoMScreen screen) {
			screen.saveCurrentView();
		}
		if (tree == null) {
			if (!setGoal(recipe, output)) {
				return false;
			}
			notifyGoalAdded(output.copy().setAmount(1).setChance(1), tree.goals.size());
			return true;
		}
		EmiIngredient ingredient = output.copy().setAmount(1).setChance(1);
		MaterialNode existing = tree.getGoal(ingredient);
		if (existing != null) {
			existing.batches++;
			tree.recalculate();
			EmiPersistentData.save();
			notifyGoalAdded(existing.ingredient, tree.goals.size());
			return true;
		}
		if (tree.goals.size() >= MAX_GOALS) {
			sendMessage(EmiPort.translatable("emi.bom.goal_limit", MAX_GOALS));
			return false;
		}
		tree.addGoal(recipe, output.copy().setAmount(getGoalAmount(recipe, output)));
		EmiPersistentData.save();
		notifyGoalAdded(ingredient, tree.goals.size());
		return true;
	}

	private static void notifyGoalAdded(EmiIngredient ingredient, int count) {
		String name = ingredient.getEmiStacks().get(0).getName().getString();
		sendMessage(EmiPort.translatable("emi.bom.goal_added", name, count));
	}

	private static void sendMessage(net.minecraft.text.Text text) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player != null) client.player.sendMessage(text, true);
	}

	private static void showTreeLimitMessage() {
		sendMessage(EmiPort.translatable("emi.bom.tree_limit", MAX_TREES));
	}

	private static boolean sameGoal(EmiIngredient first, EmiIngredient second) {
		JsonElement a = EmiIngredientSerializer.getSerialized(first.copy().setAmount(1).setChance(1));
		JsonElement b = EmiIngredientSerializer.getSerialized(second.copy().setAmount(1).setChance(1));
		return a != null && a.equals(b);
	}

	private static long getGoalAmount(EmiRecipe recipe, EmiStack goal) {
		if (recipe != null) {
			for (EmiStack output : recipe.getOutputs()) {
				if (sameGoal(output, goal)) return output.getAmount();
			}
			for (EmiStack output : recipe.getOutputs()) {
				if (goal.getId() != null && goal.getId().equals(output.getId())) return output.getAmount();
			}
			if (!recipe.getOutputs().isEmpty()) return recipe.getOutputs().get(0).getAmount();
		}
		return goal.getAmount();
	}

	public static void activate(MaterialTree selected) {
		if (tree != null) tree.craftingMode = craftingMode;
		trees.remove(selected);
		trees.add(0, selected);
		tree = selected;
		EmiStack primary = selected.primaryGoal().ingredient.getEmiStacks().get(0);
		activeGoal = primary.copy().setAmount(1).setChance(1);
		craftingMode = selected.craftingMode;
		EmiPersistentData.save();
	}

	public static void clearActive() {
		if (MinecraftClient.getInstance().currentScreen instanceof BoMScreen screen) {
			screen.saveCurrentView();
		}
		if (tree != null) tree.craftingMode = craftingMode;
		tree = null;
		craftingMode = false;
		EmiPersistentData.save();
	}

	public static void archiveTree(MaterialTree removed) {
		if (tree == removed && MinecraftClient.getInstance().currentScreen instanceof BoMScreen screen) {
			screen.saveCurrentView();
		}
		trees.remove(removed);
		if (!containsGoal(archivedTrees, removed.primaryGoal().ingredient)) {
			archivedTrees.add(0, removed);
		}
		if (tree == removed) {
			tree = null;
			activeGoal = null;
			craftingMode = false;
		}
		EmiPersistentData.save();
	}

	public static void resetTree(MaterialTree removed) {
		if (tree != removed) return;
		if (MinecraftClient.getInstance().currentScreen instanceof BoMScreen screen) {
			screen.saveCurrentView();
		}
		int index = trees.indexOf(removed);
		EmiIngredient primary = removed.primaryGoal().ingredient;
		trees.removeIf(existing -> sameGoal(existing.primaryGoal().ingredient, primary));
		archivedTrees.removeIf(existing -> sameGoal(existing.primaryGoal().ingredient, primary));
		MaterialTree replacement = new MaterialTree();
		for (MaterialNode old : removed.goals) {
			EmiStack goal = old.ingredient.getEmiStacks().get(0).copy().setAmount(1).setChance(1);
			EmiRecipe recipe = getRecipe(goal);
			goal.setAmount(Math.max(1, getGoalAmount(recipe, goal)));
			MaterialNode node = replacement.addGoal(recipe, goal);
			node.batches = Math.max(1, old.batches);
		}
		trees.add(Math.max(0, Math.min(index, trees.size())), replacement);
		tree = replacement;
		activeGoal = replacement.primaryGoal().ingredient.getEmiStacks().get(0).copy().setAmount(1).setChance(1);
		craftingMode = false;
		EmiPersistentData.save();
	}

	public static void saveActiveState() {
		if (tree != null) tree.craftingMode = craftingMode;
		EmiPersistentData.save();
	}

	public static void reload() {
		defaultRecipes = defaults.bake();
	}

	public static boolean isRecipeEnabled(EmiRecipe recipe) {
		return !disabledRecipes.contains(recipe) && (defaultRecipes.values().contains(recipe) || addedRecipes.values().contains(recipe));
	}

	public static DefaultStatus getRecipeStatus(EmiRecipe recipe) {
		int found = 0;
		for (EmiStack stack : recipe.getOutputs()) {
			if (recipe.equals(getRecipe(stack))) {
				found++;
			}
		}
		if (found == 0) {
			return DefaultStatus.EMPTY;
		} else if (found >= recipe.getOutputs().size()) {
			return DefaultStatus.FULL;
		} else {
			return DefaultStatus.PARTIAL;
		}
	}

	public static EmiRecipe getRecipe(EmiIngredient stack) {
		EmiRecipe recipe = addedRecipes.get(stack);
		if (recipe == null) {
			recipe = defaultRecipes.get(stack);
			if (recipe != null && disabledRecipes.contains(recipe)) {
				return null;
			}
		}
		return recipe;
	}

	public static void addResolution(EmiIngredient ingredient, EmiRecipe recipe) {
		tree.addResolution(ingredient, recipe);
		EmiPersistentData.save();
	}

	public static boolean isDefaultRecipe(EmiIngredient stack, EmiRecipe recipe) {
		if (recipe instanceof EmiResolutionRecipe err) {
			if (getRecipe(err.ingredient) instanceof EmiResolutionRecipe res) {
				return stack.equals(res.stack);
			}
		}
		return getRecipe(stack) == recipe;
	}

	public static void addRecipe(EmiRecipe recipe) {
		disabledRecipes.remove(recipe);
		for (EmiStack stack : recipe.getOutputs()) {
			addedRecipes.put(stack, recipe);
		}
		EmiPersistentData.save();
		recalculate();
	}

	public static void addRecipe(EmiIngredient stack, EmiRecipe recipe) {
		if (recipe instanceof EmiResolutionRecipe err) {
			stack = err.ingredient;
		}
		addedRecipes.put(stack, recipe);
		EmiPersistentData.save();
		recalculate();
	}

	public static void removeRecipe(EmiRecipe recipe) {
		for (EmiStack stack : recipe.getOutputs()) {
			addedRecipes.remove(stack, recipe);
		}
		if (getRecipeStatus(recipe) != DefaultStatus.EMPTY) {
			disabledRecipes.add(recipe);
		}
		EmiPersistentData.save();
		recalculate();
	}

	public static void removeRecipe(EmiIngredient stack, EmiRecipe recipe) {
		if (recipe instanceof EmiResolutionRecipe err) {
			if (addedRecipes.get(err.ingredient) instanceof EmiResolutionRecipe res && stack.equals(res.stack)) {
				addedRecipes.remove(err.ingredient);
			}
		} else {
			addedRecipes.remove(stack, recipe);
		}
		if (getRecipeStatus(recipe) != DefaultStatus.EMPTY) {
			disabledRecipes.add(recipe);
		}
		EmiPersistentData.save();
		recalculate();
	}

	private static void recalculate() {
		if (tree != null) {
			tree.recalculate();
		}
	}

	public static enum DefaultStatus {
		EMPTY,
		PARTIAL,
		FULL
	}
}
