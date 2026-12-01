package dev.emi.emi.widget;

import java.util.List;

import dev.emi.emi.EmiPort;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.widget.Bounds;
import dev.emi.emi.bom.BoM;
import dev.emi.emi.runtime.EmiDrawContext;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.TooltipComponent;

public class RecipeAddToTreeButtonWidget extends RecipeButtonWidget {

	public RecipeAddToTreeButtonWidget(int x, int y, EmiRecipe recipe) {
		super(x, y, 36, 0, recipe);
	}

	@Override
	public void render(DrawContext raw, int mouseX, int mouseY, float delta) {
		EmiDrawContext context = EmiDrawContext.wrap(raw);
		Bounds bounds = getBounds();
		int bx = bounds.x();
		int by = bounds.y();
		boolean hovered = bounds.contains(mouseX, mouseY);
		int background = hovered ? 0xFF2E3A66 : 0xFF232A45;
		int border = hovered ? 0xFFAEC2FF : 0xFF8099FF;
		int plus = hovered ? 0xFFFFFFFF : 0xFFB7C6FF;
		context.fill(bx, by, 12, 12, background);
		context.fill(bx, by, 12, 1, border);
		context.fill(bx, by + 11, 12, 1, border);
		context.fill(bx, by, 1, 12, border);
		context.fill(bx + 11, by, 1, 12, border);
		context.fill(bx + 5, by + 2, 2, 8, plus);
		context.fill(bx + 2, by + 5, 8, 2, plus);
	}

	@Override
	public List<TooltipComponent> getTooltip(int mouseX, int mouseY) {
		return List.of(TooltipComponent.of(EmiPort.ordered(EmiPort.translatable("tooltip.emi.add_to_tree"))));
	}

	@Override
	public boolean mouseClicked(int mouseX, int mouseY, int button) {
		if (!BoM.addGoalToActive(recipe, recipe.getOutputs().get(0))) return true;
		this.playButtonSound();
		return true;
	}
}
