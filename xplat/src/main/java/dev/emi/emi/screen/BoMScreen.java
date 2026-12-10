package dev.emi.emi.screen;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.lwjgl.glfw.GLFW;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.mojang.blaze3d.systems.RenderSystem;

import dev.emi.emi.EmiPort;
import dev.emi.emi.EmiRenderHelper;
import dev.emi.emi.EmiUtil;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiPlayerInventory;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.EmiResolutionRecipe;
import dev.emi.emi.api.render.EmiTooltipComponents;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.Bounds;
import dev.emi.emi.bom.BoM;
import dev.emi.emi.bom.ChanceMaterialCost;
import dev.emi.emi.bom.ChanceState;
import dev.emi.emi.bom.FlatMaterialCost;
import dev.emi.emi.bom.FoldState;
import dev.emi.emi.bom.MaterialNode;
import dev.emi.emi.bom.MaterialTree;
import dev.emi.emi.bom.ProgressState;
import dev.emi.emi.bom.TreeCost;
import dev.emi.emi.config.EmiConfig;
import dev.emi.emi.data.EmiRecipeCategoryProperties;
import dev.emi.emi.input.EmiBind;
import dev.emi.emi.input.EmiInput;
import dev.emi.emi.registry.EmiStackList;
import dev.emi.emi.runtime.EmiDrawContext;
import dev.emi.emi.runtime.EmiFavorites;
import dev.emi.emi.runtime.EmiHistory;
import dev.emi.emi.runtime.EmiPersistentData;
import dev.emi.emi.screen.StackBatcher.Batchable;
import dev.emi.emi.screen.tooltip.EmiTooltip;
import dev.emi.emi.screen.tooltip.RecipeTooltipComponent;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.tooltip.TooltipComponent;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

public class BoMScreen extends Screen {
	private static final int NODE_WIDTH = 30;
	private static final int NODE_HORIZONTAL_SPACING = 8;
	private static final int NODE_VERTICAL_SPACING = 20;
	private static final int COST_HORIZONTAL_SPACING = 8;
	private static final int TREE_LIST_X = 8;
	private static final int TREE_LIST_Y = 8;
	private static final int TREE_LIST_WIDTH = 154;
	private static final int TREE_ROW_HEIGHT = 20;
	private static final int TREE_LIST_ROWS = 8;
	private static final int TREE_DELETE_WIDTH = 20;
	private static final Identifier VANILLA_WIDGETS = EmiPort.id("minecraft", "textures/gui/widgets.png");
	private static StackBatcher batcher = new StackBatcher();
	private static int zoom = 0;
	private List<GoalDisplay> goals = Lists.newArrayList();
	private int lastRevision = -1;
	private Bounds mode = new Bounds(-24, -50, 16, 16);
	private Bounds help = new Bounds(0, 0, 16, 16);
	private double offX, offY;
	private MaterialTree viewedTree;
	private List<Node> nodes = Lists.newArrayList();
	private List<Cost> costs = Lists.newArrayList();
	private EmiPlayerInventory playerInv;
	private Map<EmiIngredient, List<GoalCost>> goalCosts = Maps.newHashMap();
	private boolean hasRemainders = false;;
	public HandledScreen<?> old;
	private int nodeWidth = 0;
	private int nodeHeight = 0;
	private int lastMouseX, lastMouseY;
	private double scrollAcc = 0;
	private int treeListScroll = 0;

	public BoMScreen(HandledScreen<?> old) {
		super(EmiPort.translatable("screen.emi.recipe_tree"));
		this.old = old;
	}

	public void init() {
		viewedTree = BoM.tree;
		if (BoM.tree != null) {
			if (BoM.tree.hasView) {
				offX = BoM.tree.viewX;
				offY = BoM.tree.viewY;
				zoom = BoM.tree.zoom;
			} else {
				offX = 0;
				offY = height / -3;
				zoom = 0;
			}
		} else {
			offX = 0;
			offY = 0;
		}
		recalculateTree();
	}

	public void saveCurrentView() {
		if (BoM.tree != null && BoM.tree == viewedTree) {
			BoM.tree.viewX = offX;
			BoM.tree.viewY = offY;
			BoM.tree.zoom = zoom;
			BoM.tree.hasView = true;
			BoM.tree.craftingMode = BoM.craftingMode;
		}
	}

	@Override
	public void removed() {
		saveCurrentView();
		EmiPersistentData.save();
	}

	private static long countNetwork(EmiPlayerInventory inventory, EmiIngredient ingredient) {
		if (inventory == null) {
			return 0;
		}
		long total = 0;
		for (EmiStack owned : inventory.getNetworkStacks()) {
			for (EmiStack variant : ingredient.getEmiStacks()) {
				if (!variant.isEmpty() && owned.isEqual(variant)) {
					total += owned.getAmount();
					break;
				}
			}
		}
		return total;
	}

	public void recalculateTree() {
		help = new Bounds(width - 18, height - 18, 16, 16);
		goals.clear();
		lastRevision = BoM.tree == null ? -1 : BoM.tree.revision;
		if (BoM.tree != null && !BoM.tree.goals.isEmpty()) {
			List<TreeVolume> volumes = Lists.newArrayList();
			int widest = 0;
			int tallest = 0;
			for (MaterialNode goal : BoM.tree.goals) {
				TreeVolume volume = addNewNodes(goal, goal.batches, 1, 0, ChanceState.DEFAULT);
				volumes.add(volume);
				widest = Math.max(widest, volume.getMaxRight() - volume.getMinLeft());
				tallest = Math.max(tallest, getNodeHeight(goal));
			}
			int columnWidth = widest + NODE_HORIZONTAL_SPACING * 6;
			nodes = Lists.newArrayList();
			int left = Integer.MAX_VALUE;
			int right = Integer.MIN_VALUE;
			for (int i = 0; i < volumes.size(); i++) {
				TreeVolume volume = volumes.get(i);
				int shift = i * columnWidth - (volume.getMaxRight() + volume.getMinLeft()) / 2;
				left = Math.min(left, volume.getMinLeft() + shift);
				right = Math.max(right, volume.getMaxRight() + shift);
				for (Node node : volume.nodes) {
					node.x += shift;
					nodes.add(node);
				}
			}
			int center = (left + right) / 2;
			for (Node node : nodes) {
				node.x -= center;
			}
			for (int i = 0; i < volumes.size(); i++) {
				Node root = volumes.get(i).nodes.get(0);
				MaterialNode goal = BoM.tree.goals.get(i);
				int width = textRenderer.getWidth("x" + goal.batches);
				Bounds batch = new Bounds(root.x + root.width / 2 + 6, root.y - 10, width + 12, 22);
				Bounds remove = BoM.tree.goals.size() > 1
					? new Bounds(batch.x() + batch.width() - 6, batch.y() + 3, 12, 18)
					: null;
				goals.add(new GoalDisplay(goal, batch, remove));
			}

			nodeWidth = right - left;
			nodeHeight = tallest;
			playerInv = EmiPlayerInventory.of(client.player);
			BoM.tree.calculateProgress(playerInv);
			Map<EmiIngredient, FlatMaterialCost> progressCosts = BoM.tree.cost.costs.values().stream()
				.collect(Collectors.toMap(c -> c.ingredient, c -> c));
			Map<EmiIngredient, ChanceMaterialCost> chanceProgressCosts = BoM.tree.cost.chanceCosts.values().stream()
				.collect(Collectors.toMap(c -> c.ingredient, c -> c));
				
			costs.clear();
			BoM.tree.calculateCost();
			goalCosts.clear();
			if (BoM.tree.goals.size() > 1) {
				for (MaterialNode goal : BoM.tree.goals) {
					TreeCost goalCost = new TreeCost();
					goalCost.calculate(List.of(goal));
					Stream.concat(goalCost.costs.values().stream(), goalCost.chanceCosts.values().stream()).forEach(cost ->
						goalCosts.computeIfAbsent(cost.ingredient, k -> Lists.newArrayList())
							.add(new GoalCost(goal, cost.getEffectiveAmount())));
				}
			}

			List<FlatMaterialCost> treeCosts = Stream.concat(
				BoM.tree.cost.costs.values().stream(),
				BoM.tree.cost.chanceCosts.values().stream()
			).sorted((a, b) -> Integer.compare(
				EmiStackList.getIndex(a.ingredient.getEmiStacks().get(0)),
				EmiStackList.getIndex(b.ingredient.getEmiStacks().get(0))
			)).toList();
			int cy = nodeHeight * NODE_VERTICAL_SPACING * 2;
			int costX = 0;
			for (FlatMaterialCost node : treeCosts) {
				Cost cost = new Cost(node, costX, cy, false);
				cost.networkAmount = countNetwork(playerInv, node.ingredient);
				if (BoM.craftingMode) {
					if (node instanceof ChanceMaterialCost cmc) {
						if (!chanceProgressCosts.containsKey(node.ingredient)) {
							cost.alreadyDone = node.getEffectiveAmount();
						} else {
							ChanceMaterialCost progress = chanceProgressCosts.get(node.ingredient);
							cost.alreadyDone = (long) Math.ceil(cmc.amount * cmc.chance - progress.amount * progress.chance);
						}
					} else {
						if (!progressCosts.containsKey(node.ingredient)) {
							cost.alreadyDone = node.amount;
						} else {
							FlatMaterialCost progress = progressCosts.get(node.ingredient);
							cost.alreadyDone = node.amount - progress.amount;
						}
					}
				}
				costs.add(cost);
				costX += 16 + COST_HORIZONTAL_SPACING + EmiRenderHelper.getAmountOverflow(cost.getAmountText());
			}
			int costOffset = (costX - COST_HORIZONTAL_SPACING) / 2;
			for (Cost cost : costs) {
				cost.x -= costOffset;
			}

			int totalCostWidth = textRenderer.getWidth(EmiPort.translatable("emi.total_cost"));
			mode = new Bounds(totalCostWidth / 2 + 4, cy - 20, 16, 16);

			List<Cost> remainders = Lists.newArrayList();

			List<FlatMaterialCost> remainderCosts = Stream.concat(
				BoM.tree.cost.remainders.values().stream(),
				BoM.tree.cost.chanceRemainders.values().stream()
			).sorted((a, b) -> Integer.compare(
				EmiStackList.getIndex(a.ingredient.getEmiStacks().get(0)),
				EmiStackList.getIndex(b.ingredient.getEmiStacks().get(0))
			)).toList();
			cy += 40;
			int remainderX = 0;
			for (FlatMaterialCost node : remainderCosts) {
				if (node.getEffectiveAmount() <= 0) {
					continue;
				}
				Cost cost = new Cost(node, remainderX, cy, true);
				remainders.add(cost);
				remainderX += 16 + COST_HORIZONTAL_SPACING + EmiRenderHelper.getAmountOverflow(cost.getAmountText());
			}
			costOffset = (remainderX - COST_HORIZONTAL_SPACING) / 2;
			for (Cost cost : remainders) {
				cost.x -= costOffset;
			}
			costs.addAll(remainders);
			hasRemainders = !remainders.isEmpty();
		} else {
			nodes = Lists.newArrayList();
			costs.clear();
			goalCosts.clear();
			nodeWidth = 0;
			nodeHeight = 0;
			hasRemainders = false;
		}
		batcher.repopulate();
		if (client.player != null) {
			EmiFavorites.updateSynthetic(EmiPlayerInventory.of(client.player));
		}
		EmiScreenManager.repopulatePanels(dev.emi.emi.config.SidebarType.FAVORITES);
	}

	private int getCanvasCenterX() {
		return width / 2 + (BoM.trees.isEmpty() ? 0 : TREE_LIST_WIDTH / 2 + 8);
	}

	@Override
	public void render(DrawContext raw, int mouseX, int mouseY, float delta) {
		EmiDrawContext context = EmiDrawContext.wrap(raw);
		this.renderBackgroundTexture(context.raw());
		if (BoM.tree != null && BoM.tree.revision != lastRevision) {
			recalculateTree();
		}
		lastMouseX = mouseX;
		lastMouseY = mouseY;
		float scale = getScale();
		int scaledWidth = (int) ((width - (BoM.trees.isEmpty() ? 0 : TREE_LIST_WIDTH + 16)) / scale);
		int scaledHeight = (int) (height / scale);
		// TODO should be the ingredient width if higher
		int contentWidth = nodeWidth * NODE_WIDTH;
		int contentHeight = nodeHeight * NODE_VERTICAL_SPACING + 80;
		int xBound = scaledWidth / 2 + contentWidth - 100;
		int topBound = scaledHeight * 1 / -2 + 20;
		int bottomBound = contentHeight + scaledHeight / 2 - 20;
		offX = MathHelper.clamp(offX, -xBound, xBound);
		offY = MathHelper.clamp(offY, -bottomBound, -topBound);

		int mx = (int) ((mouseX - getCanvasCenterX()) / scale - offX);
		int my = (int) ((mouseY - height / 2) / scale - offY);

		MatrixStack view = RenderSystem.getModelViewStack();
		view.push();
		view.translate(getCanvasCenterX(), height / 2, 0);
		view.scale(scale, scale, 1);
		view.translate(offX, offY, 0);
		EmiPort.applyModelViewMatrix();
		if (BoM.tree != null) {
			batcher.begin(0, 0, 0);
			int cy = nodeHeight * NODE_VERTICAL_SPACING * 2;
			context.drawCenteredText(EmiPort.translatable("emi.total_cost"), 0, cy - 16);
			if (hasRemainders) {
				context.drawCenteredText(EmiPort.translatable("emi.leftovers"), 0, cy - 16 + 40);
			}
			for (Cost cost : costs) {
				cost.render(context);
			}
			for (Node node : nodes) {
				node.render(context, mx, my, delta);
			}
			for (GoalDisplay display : goals) {
				int color = display.batch.contains(mx, my) ? 0xff8099ff : -1;
				context.drawTextWithShadow(EmiPort.literal("x" + display.goal.batches),
						display.batch.x() + 6, display.batch.y() + display.batch.height() / 2 - 4, color);
				if (display.remove != null) {
					int removeColor = display.remove.contains(mx, my) ? 0xFFFF6B6B : 0xFF9A9A9A;
					Text remove = EmiPort.literal("×");
					context.drawTextWithShadow(remove, display.remove.x() + (display.remove.width() - textRenderer.getWidth(remove)) / 2,
						display.remove.y() + 4, removeColor);
				}
			}

			if (mode.contains(mx, my)) {
				context.setColor(0.5f, 0.6f, 1f, 1f);
			}
			context.drawTexture(EmiRenderHelper.WIDGETS, mode.x(), mode.y(), BoM.craftingMode ? 16 : 0, 146, mode.width(), mode.height());
			context.setColor(1f, 1f, 1f, 1f);
			batcher.draw();
		} else {
			int blankCenter = getCanvasCenterX() - width / 2;
			context.drawCenteredText(EmiPort.translatable("emi.tree_welcome", EmiRenderHelper.getEmiText()), blankCenter, -72);
			context.drawCenteredText(EmiPort.translatable("emi.no_tree"), blankCenter, -48);
			context.drawCenteredText(EmiPort.translatable("emi.random_tree"), blankCenter, -24);
			context.drawCenteredText(EmiPort.translatable("emi.random_tree_input"), blankCenter, 0);
		}

		view.pop();
		EmiPort.applyModelViewMatrix();
		renderTreeList(context, mouseX, mouseY);

		if (help.contains(mouseX, mouseY)) {
			context.setColor(0.5f, 0.6f, 1f, 1f);
		}
		context.drawTexture(EmiRenderHelper.WIDGETS, help.x(), help.y(), 0, 200, help.width(), help.height());
		context.setColor(1f, 1f, 1f, 1f);

		int treeIndex = getTreeListIndex(mouseX, mouseY);
		Hover hover = getHoveredStack(mouseX, mouseY);
		GoalDisplay hoveredGoal = getHoveredGoal(mx, my);
		if (treeIndex >= 0 && mouseX >= TREE_LIST_X + TREE_LIST_WIDTH - 20) {
			EmiRenderHelper.drawTooltip(this, context,
				List.of(EmiTooltipComponents.of(EmiPort.translatable("emi.bom.delete_tree"))), mouseX, mouseY);
		} else if (hover != null) {
			hover.drawTooltip(this, context, mouseX, mouseY);
		} else if (BoM.tree != null && hoveredGoal != null && hoveredGoal.remove != null
			&& hoveredGoal.remove.contains(mx, my)) {
			EmiRenderHelper.drawTooltip(this, context,
				List.of(EmiTooltipComponents.of(EmiPort.translatable("tooltip.emi.bom.remove_goal"))), mouseX, mouseY);
		} else if (BoM.tree != null && hoveredGoal != null && hoveredGoal.batch.contains(mx, my)) {
			List<TooltipComponent> list = Lists.newArrayList();
			list.addAll(EmiTooltip.splitTranslate("tooltip.emi.bom.batch_size", hoveredGoal.goal.batches));
			list.add(EmiTooltipComponents.of(EmiPort.translatable("tooltip.emi.bom.batch_size.ideal", EmiBind.LEFT_CLICK.getBindText())));
			EmiRenderHelper.drawTooltip(this, context, list, mouseX, mouseY);
		} else if (BoM.tree != null && mode.contains(mx, my)) {
			String key = BoM.craftingMode ? "tooltip.emi.bom.mode.craft" : "tooltip.emi.bom.mode.view";
			MaterialNode primary = BoM.tree.primaryGoal();
			List<TooltipComponent> list = EmiTooltip.splitTranslate(key, primary == null ? 1 : primary.batches);
			EmiRenderHelper.drawTooltip(this, context, list, mouseX, mouseY);
		} else if (help.contains(mouseX, mouseY)) {
		List<TooltipComponent> list =  EmiTooltip.splitTranslate("tooltip.emi.bom.help");
			EmiRenderHelper.drawTooltip(this, context, list, width - 18, height - 18, width);
		}
	}

	private void renderTreeList(EmiDrawContext context, int mouseX, int mouseY) {
		int rows = Math.min(TREE_LIST_ROWS, BoM.trees.size());
		if (rows == 0) return;
		context.drawTextWithShadow(EmiPort.translatable("emi.bom.tree_list"), TREE_LIST_X, TREE_LIST_Y - 2, 0xFFFFFFFF);
		int maxScroll = Math.max(0, BoM.trees.size() - TREE_LIST_ROWS);
		treeListScroll = MathHelper.clamp(treeListScroll, 0, maxScroll);
		for (int row = 0; row < rows; row++) {
			int index = treeListScroll + row;
			MaterialTree plan = BoM.trees.get(index);
			int y = TREE_LIST_Y + row * TREE_ROW_HEIGHT + 10;
			boolean inRow = mouseX >= TREE_LIST_X && mouseX < TREE_LIST_X + TREE_LIST_WIDTH
				&& mouseY >= y && mouseY < y + TREE_ROW_HEIGHT;
			int buttonWidth = TREE_LIST_WIDTH - TREE_DELETE_WIDTH;
			boolean selected = plan == BoM.tree;
			int rowTextureY = selected ? 46 : 66;
			context.raw().drawNineSlicedTexture(VANILLA_WIDGETS, TREE_LIST_X, y, buttonWidth, TREE_ROW_HEIGHT,
				20, 4, 200, 20, 0, rowTextureY);
			int deleteX = TREE_LIST_X + buttonWidth;
			context.raw().drawNineSlicedTexture(VANILLA_WIDGETS, deleteX, y, TREE_DELETE_WIDTH, TREE_ROW_HEIGHT,
				20, 4, 200, 20, 0, 66);
			EmiStack goal = plan.primaryGoal().ingredient.getEmiStacks().get(0);
			goal.render(context.raw(), TREE_LIST_X + 3, y + 2, 0, EmiIngredient.RENDER_ICON);
			String suffix = plan.goals.size() > 1 ? " +" + (plan.goals.size() - 1) : "";
			String name = textRenderer.trimToWidth(goal.getName().getString(),
				buttonWidth - 30 - textRenderer.getWidth(suffix)) + suffix;
			context.drawTextWithShadow(EmiPort.literal(name), TREE_LIST_X + 22, y + 6, 0xFFFFFFFF);
			Text delete = EmiPort.literal("x");
			context.drawTextWithShadow(delete, deleteX + (TREE_DELETE_WIDTH - textRenderer.getWidth(delete)) / 2,
				y + 6, 0xFFFFFFFF);
		}
	}

	private int getTreeListIndex(double mouseX, double mouseY) {
		if (BoM.trees.isEmpty() || mouseX < TREE_LIST_X || mouseX >= TREE_LIST_X + TREE_LIST_WIDTH) return -1;
		int row = ((int) mouseY - TREE_LIST_Y - 10) / TREE_ROW_HEIGHT;
		if (row < 0 || row >= Math.min(TREE_LIST_ROWS, BoM.trees.size())) return -1;
		return row;
	}

	private GoalDisplay getHoveredGoal(int mx, int my) {
		for (GoalDisplay display : goals) {
			if (display.batch.contains(mx, my) || (display.remove != null && display.remove.contains(mx, my))) {
				return display;
			}
		}
		return null;
	}

	private boolean handleGoalClick(int mx, int my) {
		GoalDisplay display = getHoveredGoal(mx, my);
		if (display == null) {
			return false;
		}
		if (display.remove != null && display.remove.contains(mx, my)) {
			MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0f));
			removeGoal(display.goal);
			return true;
		}
		long ideal = BoM.tree.cost.getIdealBatch(display.goal, 1, 1);
		if (ideal != display.goal.batches) {
			MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0f));
			display.goal.batches = ideal;
			recalculateTree();
			EmiPersistentData.save();
		}
		return true;
	}

	private boolean handleGoalScroll(long amount, int mx, int my) {
		GoalDisplay display = getHoveredGoal(mx, my);
		if (display == null || !display.batch.contains(mx, my)) {
			return false;
		}
		long adjustment = amount;
		if (EmiInput.isShiftDown()) {
			adjustment *= 16;
		} else if (EmiInput.isControlDown()) {
			if (amount > 0) {
				adjustment = display.goal.batches;
			} else {
				adjustment = -display.goal.batches / 2;
			}
		}
		if (display.goal.batches == 1 && adjustment > 1) {
			display.goal.batches = adjustment;
		} else {
			display.goal.batches += adjustment;
		}
		display.goal.batches = Math.max(1, display.goal.batches);
		recalculateTree();
		EmiPersistentData.save();
		return true;
	}

	private void removeGoal(MaterialNode goal) {
		MaterialTree tree = BoM.tree;
		if (tree == null) {
			return;
		}
		if (tree.goals.size() <= 1) {
			BoM.archiveTree(tree);
		} else {
			tree.removeGoal(goal);
			EmiPersistentData.save();
		}
		recalculateTree();
	}

	public Hover getHoveredStack(int mx, int my) {
		float scale = getScale();
		mx = (int) ((mx - getCanvasCenterX()) / scale - offX);
		my = (int) ((my - height / 2) / scale - offY);
		for (Cost cost : costs) {
			if (mx >= cost.x && mx < cost.x + 16 && my >= cost.y && my < cost.y + 16) {
				return new Hover(cost.cost.ingredient, cost);
			}
		}
		for (Node node : nodes) {
			Hover hover = node.getHover(mx, my);
			if (hover != null) {
				return hover;
			}
		}
		return null;
	}

	public int getNodeHeight(MaterialNode node) {
		if (node.recipe != null && node.state == FoldState.EXPANDED) {
			int i = 1;
			for (MaterialNode n : node.children) {
				i = Math.max(i, getNodeHeight(n));
			}
			if (node.recipe instanceof EmiResolutionRecipe) {
				return i;
			}
			return i + 1;
		}
		return 1;
	}

	public TreeVolume addNewNodes(MaterialNode node, long multiplier, long divisor, int depth, ChanceState chance) {
		if (node.catalyst) {
			multiplier = node.amount;
		} else {
			multiplier = node.amount * (int) Math.ceil(multiplier / (float) divisor);
		}
		if (node.recipe != null && node.children.size() > 0 && node.state == FoldState.EXPANDED) {
			ChanceState produced = chance.produce(node.produceChance);
			if (node.recipe instanceof EmiResolutionRecipe) {
				TreeVolume volume = addNewNodes(node.children.get(0), multiplier, node.divisor, depth, produced);
				volume.nodes.get(0).resolution = node;
				return volume;
			}
			TreeVolume left = null;
			for (int i = 0; i < node.children.size(); i++) {
				ChanceState consumed = produced.consume(node.children.get(i).consumeChance);
				TreeVolume volume = addNewNodes(node.children.get(i), multiplier, node.divisor, depth + 1, consumed);
				if (left == null) {
					left = volume;
				} else {
					left.addToRight(volume);
				}
			}
			left.addHead(node, multiplier, depth * NODE_VERTICAL_SPACING, chance);
			return left;
		}
		return new TreeVolume(node, multiplier, depth * NODE_VERTICAL_SPACING, chance);
	}

	private static void drawLine(EmiDrawContext context, int x1, int y1, int x2, int y2) {
		if (x2 < x1) {
			drawLine(context, x2, y1, x1, y2);
			return;
		}
		if (y2 < y1) {
			drawLine(context, x1, y2, x2, y1);
			return;
		}
		context.fill(x1, y1, x2 - x1 + 1, y2 - y1 + 1, 0xFFFFFFFF);
	}

	public float getScale() {
		zoom = MathHelper.clamp(zoom, -6, 4);
		int scale = (int) this.client.getWindow().getScaleFactor();
		int desired = scale + zoom;
		if (desired < 1) {
			zoom -= desired - 1;
			desired = 1;
		}
		return (float) desired / scale;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.close();
			return true;
		} else if (this.client.options.inventoryKey.matchesKey(keyCode, scanCode)) {
			this.close();
			return true;
		}
		Function<EmiBind, Boolean> function = bind -> bind.matchesKey(keyCode, scanCode);
		if (function.apply(EmiConfig.back)) {
			EmiHistory.pop();
			return true;
		}
		if (function.apply(EmiConfig.deleteRecipeTree) && BoM.tree != null) {
			client.setScreen(new DeleteRecipeTreeScreen(this, BoM.tree));
			return true;
		}
		Hover hover = getHoveredStack(lastMouseX, lastMouseY);
		if (hover != null && hover.stack != null && !hover.stack.isEmpty()) {
			if (function.apply(EmiConfig.favorite)) {
				EmiFavorites.addFavorite(hover.stack, hover.node == null ? null : hover.node.recipe);
			}
		}
		if (EmiInput.isControlDown() && keyCode == GLFW.GLFW_KEY_R) {
			List<EmiRecipe> recipes = EmiApi.getRecipeManager().getRecipes();
			if (recipes.size() > 0) {
				for (int i = 0; i < 100_000; i++) {
					EmiRecipe recipe = recipes.get(EmiUtil.RANDOM.nextInt(recipes.size()));
					if (recipe.supportsRecipeTree()) {
						if (!BoM.setGoal(recipe)) return true;
						init();
						return true;
					}
				}
			}
		} else if (EmiInput.isControlDown() && keyCode == GLFW.GLFW_KEY_C) {
			BoM.clearActive();
			init();
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	private boolean getAutoResolutions(Hover hover, BiConsumer<EmiIngredient, EmiRecipe> consumer) {
		EmiPlayerInventory inv = playerInv;
		if (inv != null) {
			List<EmiStack> stacks = hover.stack.getEmiStacks();
			if (stacks.size() > 1) {
				for (EmiStack stack : stacks) {
					if (inv.hasStack(stack)) {
						consumer.accept(hover.stack, new EmiResolutionRecipe(hover.stack, stack));
						return true;
					}
				}
				for (EmiStack stack : stacks) {
					for (Cost cost : costs) {
						if (cost.cost.ingredient.equals(stack)) {
							consumer.accept(hover.stack, new EmiResolutionRecipe(hover.stack, stack));
							return true;
						}
					}
				}
				consumer.accept(hover.stack, new EmiResolutionRecipe(hover.stack, stacks.get(0)));
				return true;
			} else {
				EmiRecipe recipe = EmiUtil.getRecipeResolution(hover.stack, inv);
				if (recipe != null) {
					consumer.accept(hover.stack, recipe);
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		int treeIndex = getTreeListIndex(mouseX, mouseY);
		if (treeIndex >= 0) {
			int planIndex = treeListScroll + treeIndex;
			if (button == 0 && planIndex < BoM.trees.size()) {
				client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0f));
				if (mouseX >= TREE_LIST_X + TREE_LIST_WIDTH - 20) {
					BoM.archiveTree(BoM.trees.get(planIndex));
					recalculateTree();
				} else if (BoM.tree != BoM.trees.get(planIndex)) {
					saveCurrentView();
					BoM.activate(BoM.trees.get(planIndex));
					init();
				}
			}
			return true;
		}
		Hover hover = getHoveredStack((int) mouseX, (int) mouseY);
		float scale = getScale();
		int mx = (int) ((mouseX - getCanvasCenterX()) / scale - offX);
		int my = (int) ((mouseY - height / 2) / scale - offY);
		if (hover != null) {
			if (button == 1 && hover.node != null && hover.node.recipe != null) {
				if (EmiInput.isShiftDown()) {
					BoM.tree.addResolution(hover.node.ingredient, null);
				} else if (!(hover.node.recipe instanceof EmiResolutionRecipe)) {
					if (hover.node.state == FoldState.EXPANDED) {
						hover.node.state = FoldState.COLLAPSED;
					} else {
						hover.node.state = FoldState.EXPANDED;
					}
				}
				recalculateTree();
				EmiPersistentData.save();
				return true;
			}
			if (hover.stack != null) {
				if (EmiInput.isShiftDown() && button == 0) {
					if (getAutoResolutions(hover, BoM.tree::addResolution)) {
						recalculateTree();
						EmiPersistentData.save();
					}
					return true;
				} else {
					if (button == 0) {
						EmiApi.displayRecipes(hover.stack);
						RecipeScreen.resolve = hover.stack;
						MinecraftClient client = MinecraftClient.getInstance();
						// The first init doesn't realize a resolution exists so we do it again. What
						// could go wrong.
						client.currentScreen.init(client, client.currentScreen.width, client.currentScreen.height);
						if (hover.node != null) {
							if (hover.node.recipe != null) {
								EmiApi.focusRecipe(hover.node.recipe);
							}
						}
						return true;
					}
				}
			}
		} else if (mode.contains(mx, my)) {
			MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0f));
			BoM.craftingMode = !BoM.craftingMode;
			BoM.saveActiveState();
			recalculateTree();
		} else if (BoM.tree != null && handleGoalClick(mx, my)) {
			return true;
		}
		Function<EmiBind, Boolean> function = bind -> bind.matchesMouse(button);
		if (function.apply(EmiConfig.back)) {
			EmiHistory.pop();
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
		if (mouseX >= TREE_LIST_X && mouseX < TREE_LIST_X + TREE_LIST_WIDTH
			&& mouseY >= TREE_LIST_Y + 10 && mouseY < TREE_LIST_Y + 10 + TREE_LIST_ROWS * TREE_ROW_HEIGHT) {
			treeListScroll = MathHelper.clamp(treeListScroll - (int) Math.signum(amount), 0,
				Math.max(0, BoM.trees.size() - TREE_LIST_ROWS));
			return true;
		}
		scrollAcc += amount;
		amount = (int) scrollAcc;
		scrollAcc %= 1;
		float scale = getScale();
		int mx = (int) ((mouseX - getCanvasCenterX()) / scale - offX);
		int my = (int) ((mouseY - height / 2) / scale - offY);
		if (BoM.tree != null && handleGoalScroll((long) amount, mx, my)) {
			return true;
		}
		zoom += (int) amount;
		saveCurrentView();
		EmiPersistentData.save();
		return true;
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
		if (button == 0 || button == 2) {
			float scale = getScale();
			offX += deltaX / scale;
			offY += deltaY / scale;
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	public void close() {
		MinecraftClient.getInstance().setScreen(old);
	}

	private static class DeleteRecipeTreeScreen extends Screen {
		private final BoMScreen parent;
		private final MaterialTree target;

		private DeleteRecipeTreeScreen(BoMScreen parent, MaterialTree target) {
			super(EmiPort.translatable("screen.emi.recipe_tree"));
			this.parent = parent;
			this.target = target;
		}

		@Override
		protected void init() {
			int dialogWidth = 260;
			int x = (width - dialogWidth) / 2;
			int y = height / 2 - 42;
			int buttonWidth = 94;
			int buttonY = y + 54;
			this.addDrawableChild(EmiPort.newButton(x + 30, buttonY, buttonWidth, 20,
				EmiPort.translatable("gui.cancel"), button -> closeWithSound()));
			this.addDrawableChild(EmiPort.newButton(x + dialogWidth - 30 - buttonWidth, buttonY, buttonWidth, 20,
				EmiPort.translatable("emi.bom.confirm_delete").setStyle(Style.EMPTY.withColor(0xFFFF6B6B)),
				button -> deleteWithSound()));
		}

		@Override
		public void render(DrawContext context, int mouseX, int mouseY, float delta) {
			renderBackgroundTexture(context);
			context.fill(0, 0, width, height, 0x99000000);
			EmiDrawContext emi = EmiDrawContext.wrap(context);
			int dialogWidth = 260;
			int dialogHeight = 82;
			int x = (width - dialogWidth) / 2;
			int y = height / 2 - 42;
			EmiRenderHelper.drawNinePatch(emi, EmiRenderHelper.BACKGROUND, x, y, dialogWidth, dialogHeight, 0, 0, 4, 1);
			emi.drawCenteredTextWithShadow(EmiPort.translatable("emi.bom.delete_confirm_title"),
				width / 2, y + 10, 0xFFFFFFFF);
			String itemName = target.primaryGoal().ingredient.getEmiStacks().get(0).getName().getString();
			String message = target.goals.size() > 1
				? EmiPort.translatable("emi.bom.delete_confirm_multi", itemName, target.goals.size()).getString()
				: EmiPort.translatable("emi.bom.delete_confirm", itemName).getString();
			emi.drawCenteredTextWithShadow(EmiPort.literal(textRenderer.trimToWidth(message, dialogWidth - 24)),
				width / 2, y + 31, 0xFFCCCCCC);
			super.render(context, mouseX, mouseY, delta);
		}

		private void closeWithSound() {
			playClickSound();
			close();
		}

		private void deleteWithSound() {
			playClickSound();
			BoM.resetTree(target);
			client.setScreen(parent);
		}

		private void playClickSound() {
			client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0f));
		}

		@Override
		public void close() {
			client.setScreen(parent);
		}

		@Override
		public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
			if (keyCode == GLFW.GLFW_KEY_ESCAPE || client.options.inventoryKey.matchesKey(keyCode, scanCode)) {
				close();
				return true;
			}
			return super.keyPressed(keyCode, scanCode, modifiers);
		}

		@Override
		public boolean shouldPause() {
			return false;
		}
	}

	private static class GoalDisplay {
		public final MaterialNode goal;
		public final Bounds batch, remove;

		public GoalDisplay(MaterialNode goal, Bounds batch, Bounds remove) {
			this.goal = goal;
			this.batch = batch;
			this.remove = remove;
		}
	}

	private static class GoalCost {
		public final MaterialNode goal;
		public final long amount;

		public GoalCost(MaterialNode goal, long amount) {
			this.goal = goal;
			this.amount = amount;
		}
	}

	private class Cost {
		public FlatMaterialCost cost;
		public int x, y;
		public long alreadyDone = 0;
		/** How much of this cost the open network could supply, shown only as a color hint. */
		public long networkAmount = 0;
		public boolean remainder;

		public Cost(FlatMaterialCost cost, int x, int y, boolean remainder) {
			this.cost = cost;
			this.x = x;
			this.y = y;
			this.remainder = remainder;
		}

		public void render(EmiDrawContext context) {
			batcher.render(cost.ingredient, context.raw(), x, y, 0, ~(EmiIngredient.RENDER_AMOUNT | EmiIngredient.RENDER_REMAINDER));
			EmiRenderHelper.renderAmount(context, x, y, getAmountText());
		}

		public Text getAmountText() {
			long adjusted = cost.getEffectiveAmount();
			Text totalText;
			if (cost instanceof ChanceMaterialCost cmc) {
				totalText = EmiPort.append(EmiPort.literal("≈"), EmiRenderHelper.getAmountText(cost.ingredient, adjusted))
					.formatted(Formatting.GOLD);
			} else {
				totalText = EmiRenderHelper.getAmountText(cost.ingredient, adjusted);
			}
			if (!remainder && BoM.craftingMode) {
				long amount = alreadyDone;
				if (amount < adjusted) {
					Text amountText = amount == 0 ? EmiPort.literal("0") : (EmiRenderHelper.getAmountText(cost.ingredient, amount));
					// Orange means the open network can cover the shortfall, red means nothing can.
					Formatting color = networkAmount >= adjusted - amount ? Formatting.GOLD : Formatting.RED;
					MutableText text = EmiPort.append(EmiPort.literal("", color), amountText);
					text = EmiPort.append(text, EmiPort.literal("/"));
					text = EmiPort.append(text, totalText);
					return text;
				}
			}
			return totalText;
		}
	}

	private class Hover {
		public EmiIngredient stack;
		public MaterialNode node, resolve;
		public EmiRecipeCategory category;
		public Cost cost;
		public long nodeAmount = -1;

		public Hover(EmiIngredient stack) {
			this.stack = stack;
		}

		public Hover(EmiIngredient stack, Cost cost) {
			this.stack = stack;
			this.cost = cost;
		}

		public Hover(EmiIngredient stack, MaterialNode node, MaterialNode resolve) {
			this.stack = stack;
			this.node = node;
			this.resolve = resolve;
		}

		public Hover(EmiIngredient stack, MaterialNode node, MaterialNode resolve, long nodeAmount) {
			this.stack = stack;
			this.node = node;
			this.resolve = resolve;
			this.nodeAmount = nodeAmount;
		}

		public Hover(EmiRecipeCategory category, MaterialNode node) {
			this.category = category;
			this.node = node;
		}

		public Hover(MaterialNode node) {
			this.node = node;
		}

		private void addCostTooltip(List<TooltipComponent> list) {
			if (cost == null || cost.remainder || playerInv == null) {
				return;
			}
			FlatMaterialCost material = cost.cost;
			if (material instanceof ChanceMaterialCost) {
				return;
			}
			List<EmiStack> variants = material.ingredient.getEmiStacks();
			if (variants.isEmpty() || variants.get(0).getItemStack().isEmpty()) {
				return;
			}
			long need = material.getEffectiveAmount();
			long have = 0;
			for (EmiStack owned : playerInv.inventory.values()) {
				for (EmiStack variant : variants) {
					if (!variant.isEmpty() && owned.isEqual(variant)) {
						have += owned.getAmount();
						break;
					}
				}
			}
			long network = countNetwork(playerInv, material.ingredient);
			if (network > 0) {
				list.add(EmiTooltipComponents.of(EmiPort.translatable("tooltip.emi.bom.cost_network",
					EmiRenderHelper.getAmountText(material.ingredient, network)).formatted(Formatting.GRAY)));
			}
			long excess = have - need;
			if (excess <= 0) {
				return;
			}
			int stackSize = variants.get(0).getItemStack().getMaxCount();
			if (stackSize > 1 && excess >= stackSize) {
				long stacks = excess / stackSize;
				long rest = excess % stackSize;
				if (rest == 0) {
					list.add(EmiTooltipComponents.of(EmiPort.translatable(
						"tooltip.emi.bom.excess_stacks", excess, stacks).formatted(Formatting.GRAY)));
				} else {
					list.add(EmiTooltipComponents.of(EmiPort.translatable(
						"tooltip.emi.bom.excess_stacks_partial", excess, stacks, rest).formatted(Formatting.GRAY)));
				}
			} else {
				list.add(EmiTooltipComponents.of(EmiPort.translatable(
					"tooltip.emi.bom.excess", excess).formatted(Formatting.GRAY)));
			}
			List<GoalCost> perGoal = goalCosts.get(material.ingredient);
			if (perGoal != null) {
				for (GoalCost goalCost : perGoal) {
					if (goalCost.amount <= 0) {
						continue;
					}
					Text name = goalCost.goal.ingredient.getEmiStacks().get(0).getName();
					Text amountText = EmiRenderHelper.getAmountText(material.ingredient, goalCost.amount);
					if (stackSize > 1 && goalCost.amount >= stackSize) {
						long stacks = goalCost.amount / stackSize;
						long rest = goalCost.amount % stackSize;
						if (rest == 0) {
							list.add(EmiTooltipComponents.of(EmiPort.translatable("tooltip.emi.bom.excess_goal_stacks",
								name, goalCost.goal.batches, amountText, stacks).formatted(Formatting.GRAY)));
						} else {
							list.add(EmiTooltipComponents.of(EmiPort.translatable("tooltip.emi.bom.excess_goal_stacks_partial",
								name, goalCost.goal.batches, amountText, stacks, rest).formatted(Formatting.GRAY)));
						}
					} else {
						list.add(EmiTooltipComponents.of(EmiPort.translatable("tooltip.emi.bom.excess_goal",
							name, goalCost.goal.batches, amountText).formatted(Formatting.GRAY)));
					}
				}
			}
		}

		private void addNodeTooltip(List<TooltipComponent> list) {
			if (nodeAmount <= 0) {
				return;
			}
			List<EmiStack> variants = stack.getEmiStacks();
			if (variants.isEmpty() || variants.get(0).getItemStack().isEmpty()) {
				return;
			}
			int stackSize = variants.get(0).getItemStack().getMaxCount();
			if (stackSize <= 1 || nodeAmount < stackSize) {
				return;
			}
			long stacks = nodeAmount / stackSize;
			long rest = nodeAmount % stackSize;
			Text amountText = EmiRenderHelper.getAmountText(stack, nodeAmount);
			if (rest == 0) {
				list.add(EmiTooltipComponents.of(EmiPort.translatable(
					"tooltip.emi.bom.node_stacks", amountText, stacks).formatted(Formatting.GRAY)));
			} else {
				list.add(EmiTooltipComponents.of(EmiPort.translatable(
					"tooltip.emi.bom.node_stacks_partial", amountText, stacks, rest).formatted(Formatting.GRAY)));
			}
		}

		public boolean drawTooltip(Screen screen, EmiDrawContext context, int mouseX, int mouseY) {
			if (stack != null) {
				List<TooltipComponent> list = Lists.newArrayList();
				list.addAll(stack.getTooltip());
				addCostTooltip(list);
				addNodeTooltip(list);
				if (EmiInput.isShiftDown()) {
					getAutoResolutions(this, (stack, recipe) -> {
						if (node == null || recipe != node.recipe) {
							list.add(new RecipeTooltipComponent(recipe, 0x4488FFAA));
						} else {
							list.add(new RecipeTooltipComponent(recipe));
						}
					});
				} else if (node != null && node.recipe != null) {
					list.add(new RecipeTooltipComponent(node.recipe));
				}
				if (node != null) {
					if (node.consumeChance != 1) {
						list.add(EmiTooltip.chance("consume", node.consumeChance));
					} else if (resolve != null && resolve.consumeChance != 1) {
						list.add(EmiTooltip.chance("consume", resolve.consumeChance));
					}
					if (node.produceChance != 1) {
						list.add(EmiTooltip.chance("produce", node.produceChance));
					}
				}
				EmiRenderHelper.drawTooltip(screen, context, list, mouseX, mouseY);
				return true;
			} else if (category != null) {
				EmiRenderHelper.drawTooltip(screen, context, category.getTooltip(), mouseX, mouseY);
				return true;
			}
			return false;
		}
	}

	private class Node {
		public Node parent = null;
		public MaterialNode resolution = null;
		public MaterialNode node;
		public int width, x, y, midOffset;
		public long amount;
		public ChanceState chance;

		public Node(MaterialNode node, long amount, int x, int y, ChanceState chance) {
			this.node = node;
			if (node.recipe != null) {
				width = 42;
			} else {
				width = 16;
			}
			this.amount = amount;
			this.x = x;
			this.y = y;
			this.chance = chance;
			int tw = EmiRenderHelper.getAmountOverflow(getAmountText());
			width += tw;
			midOffset = tw / -2;
		}

		public void render(EmiDrawContext context, int mouseX, int mouseY, float delta) {
			if (parent != null) {
				context.push();

				setColor(context, parent.node, node.consumeChance != 1 || (resolution != null && resolution.consumeChance != 1), false);
				
				int nx = x;
				int ny = y;
				int px = parent.x;
				int py = parent.y;
				int off = NODE_VERTICAL_SPACING - 1;
				if (resolution != null) {
					context.drawTexture(EmiRenderHelper.WIDGETS, x - 3, y - 19, 9, 192, 7, 7);
					drawLine(context, nx, y - 12, nx, ny - 11);
					drawLine(context, nx, py + off, nx, y - 19);
				} else {
					drawLine(context, nx, ny - 11, nx, py + off);
				}
				setColor(context, parent.node, false, false);
				drawLine(context, px, py + off, nx, py + off);
				context.pop();
			}
			int xo = 0;
			if (node.recipe != null) {
				int lx = x - width / 2;
				int ly = y - 11;
				int hx = x + width / 2;
				int hy = y + 10;
				context.push();

				setColor(context, node, node.produceChance != 1, false);

				if (node.state != FoldState.EXPANDED) {
					drawLine(context, x, hy + 1, x, hy + 3);
				} else {
					drawLine(context, x, hy + 1, x, hy + 8);
				}

				boolean hovered = mouseX >= lx && mouseY >= ly && mouseX <= hx && mouseY <= hy;
				setColor(context, node, node.produceChance != 1, hovered);
				drawLine(context, lx, ly, lx, hy);
				drawLine(context, hx, ly, hx, hy);
				drawLine(context, lx, ly, hx, ly);
				drawLine(context, lx, hy, hx, hy);
				EmiRecipeCategory cat = node.recipe.getCategory();
				if (StackBatcher.isEnabled() && EmiRecipeCategoryProperties.getSimplifiedIcon(cat) instanceof Batchable b) {
					batcher.render(b, context.raw(), x - 18 + midOffset, y - 8, delta);
				} else {
					cat.renderSimplified(context.raw(), x - 18 + midOffset, y - 8, delta);
				}
				xo = 11;
				context.pop();
			}
			context.setColor(1f, 1f, 1f, 1f);
			batcher.render(node.ingredient, context.raw(), x + xo - 8 + midOffset, y - 8, 0);
			EmiRenderHelper.renderAmount(context, x + xo - 8 + midOffset, y - 8, getAmountText());
		}

		public void setColor(EmiDrawContext context, MaterialNode node, boolean chanced, boolean hovered) {
			context.setColor(1f, 1f, 1f, 1f);
			if (chanced) {
				context.setColor(0.8f, 0.6f, 0.1f, 1f);
			}
			if (BoM.craftingMode) {
				if (node.progress == ProgressState.COMPLETED) {
					context.setColor(0.1f, 0.8f, 0.5f, 1f);
				} else if (node.progress == ProgressState.PARTIAL) {
					context.setColor(0.8f, 0.2f, 0.9f, 1f);
				}
			}
			if (hovered) {
				context.setColor(0.5f, 0.6f, 1f, 1f);
			}
		}

		public Text getAmountText() {
			if (chance.chanced()) {
				long a = Math.round(amount * chance.chance());
				a = Math.max(a, node.amount);
				return EmiPort.append(EmiPort.literal("≈"),
						EmiRenderHelper.getAmountText(node.ingredient, a))
					.formatted(Formatting.GOLD);
			} else {
				return EmiRenderHelper.getAmountText(node.ingredient, amount);
			}
		}

		public Hover getHover(int mouseX, int mouseY) {
			if (resolution != null) {
				if (mouseX >= x - 4 && mouseX < x + 4 && mouseY >= y - 19 && mouseY < y - 11) {
					return new Hover(resolution.ingredient, resolution, null);
				}
			}
			int imx = mouseX;
			if (node.recipe != null) {
				if (mouseX >= x - 18 + midOffset && mouseX < x - 2 + midOffset && mouseY >= y - 8 && mouseY < y + 8) {
					return new Hover(node.recipe.getCategory(), node);
				}
				imx -= 11;
			}
			if (imx >= x - 8 + midOffset && imx < x + 8 + midOffset && mouseY >= y - 8 && mouseY < y + 8) {
				return new Hover(node.ingredient, node, resolution, chance.chanced() ? -1 : amount);
			}
			int lx = x - width / 2;
			int ly = y - 11;
			int hx = x + width / 2;
			int hy = y + 10;
			if (mouseX >= lx && mouseY >= ly && mouseX <= hx && mouseY <= hy) {
				return new Hover(node);
			}
			return null;
		}
	}

	private class TreeVolume {
		public List<Width> widths = Lists.newArrayList();
		public List<Node> nodes = Lists.newArrayList();

		public TreeVolume(MaterialNode node, long amount, int y, ChanceState chance) {
			Node head = new Node(node, amount, 0, y, chance);
			int l = head.width / 2;
			widths.add(new Width(-l, head.width - l));
			nodes.add(head);
		}

		public void addHead(MaterialNode node, long amount, int y, ChanceState chance) {
			int x = (getLeft(0) + getRight(0)) / 2;
			Node newNode = new Node(node, amount, x, y, chance);
			for (Node n : nodes) {
				if (n.parent == null) {
					n.parent = newNode;
				}
				n.y += NODE_VERTICAL_SPACING;
			}
			int l = newNode.width / 2;
			widths.add(0, new Width(x - l, x + newNode.width - l));
			nodes.add(0, newNode);
		}

		public int getDepth() {
			return widths.size();
		}

		public int getMinLeft() {
			int m = getLeft(0);
			for (int i = 1; i < getDepth(); i++) {
				m = Math.min(m, getLeft(i));
			}
			return m;
		}

		public int getMaxRight() {
			int m = getRight(0);
			for (int i = 1; i < getDepth(); i++) {
				m = Math.max(m, getRight(i));
			}
			return m;
		}

		public int getLeft(int depth) {
			return widths.get(depth).left;
		}

		public int getRight(int depth) {
			return widths.get(depth).right;
		}

		public void addToRight(TreeVolume other) {
			int rOff = getRight(0) - other.getLeft(0) + NODE_HORIZONTAL_SPACING;
			for (int i = 1; i < getDepth() && i < other.getDepth(); i++) {
				rOff = Math.max(rOff, getRight(i) - other.getLeft(i) + NODE_HORIZONTAL_SPACING);
			}
			for (int i = 0; i < other.getDepth(); i++) {
				if (i < getDepth()) {
					widths.get(i).right = other.getRight(i) + rOff;
				} else {
					widths.add(new Width(other.getLeft(i) + rOff, other.getRight(i) + rOff));
				}
			}
			for (Node node : other.nodes) {
				node.x += rOff;
				nodes.add(node);
			}
		}

		private static class Width {
			private int left, right;

			public Width(int left, int right) {
				this.left = left;
				this.right = right;
			}
		}
	}
}
