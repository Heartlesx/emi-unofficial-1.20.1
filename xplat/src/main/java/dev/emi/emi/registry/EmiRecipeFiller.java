package dev.emi.emi.registry;

import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import org.jetbrains.annotations.Nullable;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;

import dev.emi.emi.EmiPort;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiPlayerInventory;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.handler.EmiCraftContext;
import dev.emi.emi.api.recipe.handler.EmiRecipeHandler;
import dev.emi.emi.api.recipe.handler.StandardRecipeHandler;
import dev.emi.emi.api.stack.Comparison;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import dev.emi.emi.config.EmiConfig;
import dev.emi.emi.platform.EmiBackpackReader;
import dev.emi.emi.platform.EmiClient;
import dev.emi.emi.platform.EmiFluidFiller;
import dev.emi.emi.handler.CoercedRecipeHandler;
import dev.emi.emi.mixin.accessor.CraftingResultSlotAccessor;
import dev.emi.emi.runtime.EmiLog;
import dev.emi.emi.runtime.EmiSidebars;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.Fluid;
import net.minecraft.inventory.RecipeInputInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.Recipe;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.CraftingResultSlot;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Identifier;

public class EmiRecipeFiller {
	public static Map<ScreenHandlerType<?>, List<EmiRecipeHandler<?>>> handlers = Maps.newHashMap();
	public static BiFunction<ScreenHandler, EmiRecipe, EmiRecipeHandler<?>> extraHandlers = (h, r) -> null;
	/**
	 * Re-Avaritia registers its EMI recipe categories under different ids than its JEI categories
	 * (e.g. avaritia:end_crafting_table in EMI vs avaritia:end_craft in JEI). PackagedAvaritia's
	 * encoder handlers match recipes by the JEI ids, so they reject recipes from these EMI
	 * categories. Alias the ids while talking to recipe handlers; the displayed categories keep
	 * their original ids, names and icons.
	 */
	private static final Map<Identifier, Identifier> HANDLER_CATEGORY_ALIASES = Map.of(
		EmiPort.id("avaritia", "end_crafting_table"), EmiPort.id("avaritia", "end_craft"),
		EmiPort.id("avaritia", "nether_crafting_table"), EmiPort.id("avaritia", "nether_craft"),
		EmiPort.id("avaritia", "sculk_crafting_table"), EmiPort.id("avaritia", "sculk_craft"),
		EmiPort.id("avaritia", "extreme_crafting_table"), EmiPort.id("avaritia", "extreme_craft")
	);
	private static final Map<EmiRecipeCategory, EmiRecipeCategory> aliasedCategories = Maps.newHashMap();

	public static void clear() {
		handlers.clear();
		extraHandlers = (h, r) -> null;
		aliasedCategories.clear();
	}

	public static EmiRecipe forHandler(EmiRecipe recipe) {
		Identifier alias = HANDLER_CATEGORY_ALIASES.get(recipe.getCategory().getId());
		if (alias == null) {
			return recipe;
		}
		EmiRecipeCategory category = aliasedCategories.computeIfAbsent(recipe.getCategory(),
			c -> new EmiRecipeCategory(alias, c.icon, c.simplified, c.sorter));
		return new HandlerRecipe(recipe, category);
	}

	public static boolean isSupported(EmiRecipe recipe) {
		EmiRecipe handlerRecipe = forHandler(recipe);
		for (List<EmiRecipeHandler<?>> list : handlers.values()) {
			for (EmiRecipeHandler<?> handler : list) {
				if (handler.supportsRecipe(handlerRecipe) && handler.alwaysDisplaySupport(handlerRecipe)) {
					return true;
				}
			}
		}
		HandledScreen<?> hs = EmiApi.getHandledScreen();
		if (hs != null) {
			for (EmiRecipeHandler<?> handler : getAllHandlers(hs)) {
				if (handler.supportsRecipe(handlerRecipe)) {
					return true;
				}
			}
			EmiRecipeHandler<?> handler = extraHandlers.apply(hs.getScreenHandler(), recipe);
			if (handler != null && handler.supportsRecipe(handlerRecipe)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Like {@link #isSupported(EmiRecipe)}, but only considers handlers for the screen that is
	 * currently open. The fill button uses this so it is not drawn when the open screen cannot
	 * perform the recipe, e.g. a GT machine recipe while an AE crafting terminal is open.
	 */
	public static boolean isSupportedOnCurrentScreen(EmiRecipe recipe) {
		HandledScreen<?> hs = EmiApi.getHandledScreen();
		if (hs == null) {
			return isSupported(recipe);
		}
		EmiRecipe handlerRecipe = forHandler(recipe);
		for (EmiRecipeHandler<?> handler : getAllHandlers(hs)) {
			if (handler.supportsRecipe(handlerRecipe)) {
				return true;
			}
		}
		EmiRecipeHandler<?> handler = extraHandlers.apply(hs.getScreenHandler(), recipe);
		return handler != null && handler.supportsRecipe(handlerRecipe);
	}

	@SuppressWarnings("unchecked")
	public static <T extends ScreenHandler> List<EmiRecipeHandler<T>> getAllHandlers(HandledScreen<T> screen) {
		if (screen != null) {
			T screenHandler = screen.getScreenHandler();
			ScreenHandlerType<?> type;
			try {
				type = screenHandler instanceof PlayerScreenHandler ? null : screenHandler.getType();
			} catch (UnsupportedOperationException e) {
				type = null;
			}
			if ((type != null || screenHandler instanceof PlayerScreenHandler) && handlers.containsKey(type)) {
				return (List<EmiRecipeHandler<T>>) (List<?>) handlers.get(type);
			}
			for (Slot slot : screen.getScreenHandler().slots) {
				if (slot instanceof CraftingResultSlot crs) {
					RecipeInputInventory inv = ((CraftingResultSlotAccessor) crs).getInput();
					if (inv != null && inv.getWidth() > 0 && inv.getHeight() > 0) {
						return List.of(new CoercedRecipeHandler<T>(crs));
					}
				}
			}
		}
		return List.of();
	}

	@SuppressWarnings("unchecked")
	public static <T extends ScreenHandler> @Nullable EmiRecipeHandler<T> getFirstValidHandler(EmiRecipe recipe, HandledScreen<T> screen) {
		EmiRecipe handlerRecipe = forHandler(recipe);
		EmiRecipeHandler<T> ret = null;
		for (EmiRecipeHandler<T> handler : getAllHandlers(screen)) {
			if (handler.supportsRecipe(handlerRecipe)) {
				ret = handler;
				break;
			}
		}
		if (ret == null || (ret instanceof CoercedRecipeHandler && !(screen instanceof InventoryScreen))) {
			EmiRecipeHandler<T> extra = (EmiRecipeHandler<T>) extraHandlers.apply(screen.getScreenHandler(), recipe);
			if (extra != null) {
				ret = extra;
			}
		}
		return ret;
	}

	public static boolean isFluidIngredient(EmiIngredient ingredient) {
		List<EmiStack> stacks = ingredient.getEmiStacks();
		if (stacks.isEmpty()) {
			return false;
		}
		for (EmiStack stack : stacks) {
			if (!(stack.getKey() instanceof Fluid)) {
				return false;
			}
		}
		return true;
	}

	public static <T extends ScreenHandler> boolean performFill(EmiRecipe recipe, HandledScreen<T> screen,
			EmiCraftContext.Type type, EmiCraftContext.Destination destination, int amount) {
		EmiRecipe handlerRecipe = forHandler(recipe);
		EmiRecipeHandler<T> handler = getFirstValidHandler(recipe, screen);
		if (handler != null && handler.supportsRecipe(handlerRecipe)) {
			EmiPlayerInventory inv = handler.getInventory(screen);
			EmiCraftContext<T> context = new EmiCraftContext<T>(screen, inv, type, destination, amount);
			if (handler.canCraft(handlerRecipe, context)) {
				EmiSidebars.craft(recipe);
				boolean crafted = handler.craft(handlerRecipe, context);
				if (crafted) {
					MinecraftClient.getInstance().setScreen(screen);
				}
				return crafted;
			}
		}
		return false;
	}

	public static <T extends ScreenHandler> @Nullable List<ItemStack> getStacks(StandardRecipeHandler<T> handler, EmiRecipe recipe, HandledScreen<T> screen, int amount) {
		try {
			T screenHandler = screen.getScreenHandler();
			if (handler != null) {
				List<Slot> slots = handler.getInputSources(screenHandler);
				List<Slot> craftingSlots = handler.getCraftingSlots(recipe, screenHandler);
				List<EmiIngredient> ingredients = recipe.getInputs();
				List<DiscoveredItem> discovered = Lists.newArrayList();
				Object2IntMap<EmiStack> weightDivider = new Object2IntOpenHashMap<>();
				// Backpack contents are not slots; only plan with them when the server can extract them.
				List<ItemStack> backpackStacks = EmiClient.onServer
					? EmiBackpackReader.contents(MinecraftClient.getInstance().player) : List.of();
				for (int i = 0; i < ingredients.size(); i++) {
					List<DiscoveredItem> d = Lists.newArrayList();
					EmiIngredient ingredient = ingredients.get(i);
					List<EmiStack> emiStacks = ingredient.getEmiStacks();
					if (ingredient.isEmpty()) {
						discovered.add(null);
						continue;
					}
					if (isFluidIngredient(ingredient)) {
						discovered.add(null);
						continue;
					}
					for (int e = 0; e < emiStacks.size(); e++) {
						EmiStack stack = emiStacks.get(e);
						slotLoop:
						for (Slot s : slots) {
							ItemStack ss = s.getStack();
							if (EmiStack.of(s.getStack()).isEqual(stack)) {
								for (DiscoveredItem di : d) {
									if (ItemStack.canCombine(ss, di.stack)) {
										di.amount += ss.getCount();
										continue slotLoop;
									}
								}
								d.add(new DiscoveredItem(stack, ss, ss.getCount(), (int) ingredient.getAmount(), ss.getMaxCount()));
							}
						}
					}
					if (!backpackStacks.isEmpty()) {
						for (EmiStack stack : emiStacks) {
							long available = 0;
							ItemStack matched = null;
							for (ItemStack stored : backpackStacks) {
								if (EmiStack.of(stored).isEqual(stack)) {
									available += stored.getCount();
									if (matched == null) {
										matched = stored;
									}
								}
							}
							if (available <= 0 || matched == null) {
								continue;
							}
							ItemStack template = matched.copy();
							boolean merged = false;
							for (DiscoveredItem di : d) {
								if (ItemStack.canCombine(di.stack, template)) {
									di.amount = (int) Math.min((long) di.amount + available, Integer.MAX_VALUE);
									merged = true;
									break;
								}
							}
							if (!merged) {
								d.add(new DiscoveredItem(stack, template, (int) Math.min(available, Integer.MAX_VALUE),
									(int) ingredient.getAmount(), Integer.MAX_VALUE));
							}
						}
					}
					DiscoveredItem biggest = null;
					for (DiscoveredItem di : d) {
						if (biggest == null) {
							biggest = di;
						} else {
							int a = di.amount / (weightDivider.getOrDefault(di.ingredient, 0) + di.consumed);
							int ba = biggest.amount / (weightDivider.getOrDefault(biggest.ingredient, 0) + biggest.consumed);
							if (ba < a) {
								biggest = di;
							}
						}
					}
					if (biggest == null || i >= craftingSlots.size()) {
						return null;
					}
					Slot slot = craftingSlots.get(i);
					if (slot == null) {
						return null;
					}
					weightDivider.put(biggest.ingredient, weightDivider.getOrDefault(biggest.ingredient, 0) + biggest.consumed);
					biggest.max = Math.min(biggest.max, slot.getMaxItemCount()) / Math.max(1, biggest.consumed);
					discovered.add(biggest);
				}
				if (discovered.isEmpty()) {
					return null;
				}

				List<DiscoveredItem> unique = Lists.newArrayList();
				outer:
				for (DiscoveredItem di : discovered) {
					if (di == null) {
						continue;
					}
					for (DiscoveredItem ui : unique) {
						if (ItemStack.canCombine(di.stack, ui.stack)) {
							ui.consumed += di.consumed;
							ui.max = Math.min(ui.max, di.max);
							continue outer;
						}
					}
					unique.add(new DiscoveredItem(di.ingredient, di.stack, di.amount, di.consumed, di.max));
				}
				int maxAmount = Integer.MAX_VALUE;
				for (DiscoveredItem ui : unique) {
					if (!ui.catalyst()) {
						maxAmount = Math.min(maxAmount, ui.amount / ui.consumed);
						maxAmount = Math.min(maxAmount, ui.max);
					}
				}
				maxAmount = Math.min(maxAmount, amount + batchesAlreadyPresent(recipe, handler, screen));
				if (!EmiConfig.ignoreFluidIngredients) {
					int fluidBatches = EmiFluidFiller.batchesAvailable(recipe, screen);
					if (fluidBatches > 0) {
						maxAmount = Math.min(maxAmount, fluidBatches);
					}
				}

				if (maxAmount == 0) {
					return null;
				}

				List<ItemStack> desired = Lists.newArrayList();
				for (int i = 0; i < discovered.size(); i++) {
					DiscoveredItem di = discovered.get(i);
					if (di != null) {
						ItemStack is = di.stack.copy();
						int a = di.catalyst() ? di.consumed : di.consumed * maxAmount;
						is.setCount(a);
						desired.add(is);
					} else {
						desired.add(ItemStack.EMPTY);
					}
				}
				// Fluid ingredients contribute an empty placeholder. Drop trailing placeholders so the list
				// matches the crafting slots, since the fill packet requires crafting.size() >= stacks.size().
				while (desired.size() > craftingSlots.size()) {
					desired.remove(desired.size() - 1);
				}
				return desired;
			}
		} catch (Exception e) {
			EmiLog.error("Error collecting stacks", e);
		}
		return null;
	}

	public static int getBatches(EmiRecipe recipe, List<ItemStack> stacks) {
		List<EmiIngredient> inputs = recipe.getInputs();
		int batches = Integer.MAX_VALUE;
		boolean any = false;
		for (int i = 0; i < inputs.size() && i < stacks.size(); i++) {
			EmiIngredient input = inputs.get(i);
			ItemStack stack = stacks.get(i);
			if (input.isEmpty() || stack.isEmpty() || isCatalyst(input)) {
				continue;
			}
			any = true;
			long consumed = Math.max(1, input.getAmount());
			batches = Math.min(batches, (int) (stack.getCount() / consumed));
		}
		if (!any) {
			return -1;
		}
		return batches == Integer.MAX_VALUE ? 0 : Math.max(batches, 0);
	}

	private static boolean isCatalyst(EmiIngredient input) {
		for (EmiStack stack : input.getEmiStacks()) {
			EmiStack remainder = stack.getRemainder();
			if (!remainder.isEmpty() && remainder.isEqual(stack)) {
				return true;
			}
		}
		return false;
	}

	public static <T extends ScreenHandler> int batchesAlreadyPresent(EmiRecipe recipe, StandardRecipeHandler<T> handler, HandledScreen<T> screen) {
		List<EmiIngredient> inputs = recipe.getInputs();
		List<ItemStack> stacks = Lists.newArrayList();
		Slot output = handler.getOutputSlot(screen.getScreenHandler());
		if (output != null && !output.getStack().isEmpty() && recipe.getOutputs().size() > 0
				&& !ItemStack.areEqual(output.getStack(), recipe.getOutputs().get(0).getItemStack())) {
			return 0;
		}
		for (Slot slot : handler.getCraftingSlots(recipe, screen.getScreenHandler())) {
			if (slot != null) {
				stacks.add(slot.getStack());
			} else {
				stacks.add(ItemStack.EMPTY);
			}
		}
		long amount = Long.MAX_VALUE;
		outer:
		for (int i = 0; i < inputs.size(); i++) {
			EmiIngredient input = inputs.get(i);
			if (isFluidIngredient(input)) {
				continue;
			}
			if (input.isEmpty()) {
				if (stacks.get(i).isEmpty()) {
					continue;
				}
				return 0;
			}
			if (i >= stacks.size()) {
				return 0;
			}
			EmiStack es = EmiStack.of(stacks.get(i));
			for (EmiStack v : input.getEmiStacks()) {
				if (v.isEmpty()) {
					continue;
				}
				if (v.isEqual(es) && es.getAmount() >= v.getAmount()) {
					amount = Math.min(amount, es.getAmount() / v.getAmount());
					continue outer;
				}
			}
			return 0;
		}
		if (amount < Long.MAX_VALUE && amount > 0) {
			return (int) amount;
		}
		return 0;
	}

	public static <T extends ScreenHandler> boolean clientFill(StandardRecipeHandler<T> handler, EmiRecipe recipe,
			HandledScreen<T> screen, List<ItemStack> stacks, EmiCraftContext.Destination destination) {
		T screenHandler = screen.getScreenHandler();
		if (handler != null && screenHandler.getCursorStack().isEmpty()) {
			MinecraftClient client = MinecraftClient.getInstance();
			ClientPlayerInteractionManager manager = client.interactionManager;
			PlayerEntity player = client.player;
			List<Slot> clear = handler.getCraftingSlots(screenHandler);
			for (Slot slot : clear) {
				if (slot != null) {
					manager.clickSlot(screenHandler.syncId, slot.id, 0, SlotActionType.QUICK_MOVE, player);
				}
			}
			List<Slot> inputs = handler.getInputSources(screenHandler);
			List<Slot> slots = handler.getCraftingSlots(recipe, screenHandler);
			outer:
			for (int i = 0; i < stacks.size(); i++) {
				ItemStack stack = stacks.get(i);
				if (stack.isEmpty()) {
					continue;
				}
				if (i >= slots.size()) {
					return false;
				}
				Slot crafting = slots.get(i);
				if (crafting == null) {
					return false;
				}
				int needed = stack.getCount();
				for (Slot input : inputs) {
					if (slots.contains(input)) {
						continue;
					}
					ItemStack is = input.getStack().copy();
					if (ItemStack.canCombine(is, stack)) {
						manager.clickSlot(screenHandler.syncId, input.id, 0, SlotActionType.PICKUP, player);
						if (is.getCount() <= needed) {
							needed -= is.getCount();
							manager.clickSlot(screenHandler.syncId, crafting.id, 0, SlotActionType.PICKUP, player);
						} else {
							while (needed > 0) {
								manager.clickSlot(screenHandler.syncId, crafting.id, 1, SlotActionType.PICKUP, player);
								needed--;
							}
							manager.clickSlot(screenHandler.syncId, input.id, 0, SlotActionType.PICKUP, player);
						}
					}
					if (needed == 0) {
						continue outer;
					}
				}
				return false;
			}
			Slot slot = handler.getOutputSlot(screenHandler);
			if (slot != null) {
				if (destination == EmiCraftContext.Destination.CURSOR) {
					manager.clickSlot(screenHandler.syncId, slot.id, 0, SlotActionType.PICKUP, player);
				} else if (destination == EmiCraftContext.Destination.INVENTORY) {
					manager.clickSlot(screenHandler.syncId, slot.id, 0, SlotActionType.QUICK_MOVE, player);
				}
			}
			return true;
		}
		return false;
	}

	private static class DiscoveredItem {
		private static final Comparison COMPARISON = Comparison.DEFAULT_COMPARISON;
		public EmiStack ingredient;
		public ItemStack stack;
		public int consumed;
		public int amount;
		public int max;

		public DiscoveredItem(EmiStack ingredient, ItemStack stack, int amount, int consumed, int max) {
			this.ingredient = ingredient;
			this.stack = stack.copy();
			this.amount = amount;
			this.consumed = consumed;
			this.max = max;
		}

		public boolean catalyst() {
			return ingredient.getRemainder().isEqual(ingredient, COMPARISON);
		}
	}

	private static class HandlerRecipe implements EmiRecipe {
		private final EmiRecipe recipe;
		private final EmiRecipeCategory category;

		public HandlerRecipe(EmiRecipe recipe, EmiRecipeCategory category) {
			this.recipe = recipe;
			this.category = category;
		}

		@Override
		public EmiRecipeCategory getCategory() {
			return category;
		}

		@Override
		public Identifier getId() {
			return recipe.getId();
		}

		@Override
		public List<EmiIngredient> getInputs() {
			return recipe.getInputs();
		}

		@Override
		public List<EmiIngredient> getCatalysts() {
			return recipe.getCatalysts();
		}

		@Override
		public List<EmiStack> getOutputs() {
			return recipe.getOutputs();
		}

		@Override
		public int getDisplayWidth() {
			return recipe.getDisplayWidth();
		}

		@Override
		public int getDisplayHeight() {
			return recipe.getDisplayHeight();
		}

		@Override
		public void addWidgets(WidgetHolder widgets) {
			recipe.addWidgets(widgets);
		}

		@Override
		public boolean supportsRecipeTree() {
			return recipe.supportsRecipeTree();
		}

		@Override
		public boolean hideCraftable() {
			return recipe.hideCraftable();
		}

		@Override
		public @Nullable Recipe<?> getBackingRecipe() {
			return recipe.getBackingRecipe();
		}
	}
}
