package dev.emi.emi.ae2;

import java.lang.reflect.Method;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.EmiStackProvider;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.stack.EmiStackInteraction;
import dev.emi.emi.api.widget.Bounds;
import dev.emi.emi.mixin.accessor.HandledScreenAccessor;
import dev.emi.emi.platform.EmiAgnos;
import dev.emi.emi.runtime.EmiLog;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;

/**
 * Restores EMI on AE2's crafting plan screen. That screen is a HandledScreen whose
 * menu has no slots, so EmiScreenBase treats it as empty, and AE2's generic stack
 * provider reports plan entries with amount 0, which EMI considers empty.
 */
@EmiEntrypoint
public class Ae2CraftConfirmPlugin implements EmiPlugin {
	private static final String CRAFT_CONFIRM_SCREEN = "appeng.client.gui.me.crafting.CraftConfirmScreen";
	private static Method getStackUnderMouse;
	private static Method stackWithBoundsStack;
	private static Method genericStackWhat;
	private static Class<?> itemKeyClass;
	private static Method itemKeyToStack;
	private static Method toEmiStack;
	private static boolean conversionFailedLogged = false;

	@Override
	@SuppressWarnings("unchecked")
	public void register(EmiRegistry registry) {
		if (!EmiAgnos.isModLoaded("ae2")) {
			return;
		}
		try {
			Class<?> screenClass = Class.forName(CRAFT_CONFIRM_SCREEN);
			Class<?> stackWithBoundsClass = Class.forName("appeng.client.gui.StackWithBounds");
			Class<?> genericStackClass = Class.forName("appeng.api.stacks.GenericStack");
			getStackUnderMouse = screenClass.getMethod("getStackUnderMouse", double.class, double.class);
			stackWithBoundsStack = stackWithBoundsClass.getMethod("stack");
			genericStackWhat = genericStackClass.getMethod("what");
			itemKeyClass = Class.forName("appeng.api.stacks.AEItemKey");
			itemKeyToStack = itemKeyClass.getMethod("toStack");
			Class<?> helperClass = Class.forName("appeng.integration.modules.emi.EmiStackHelper");
			for (Method method : helperClass.getMethods()) {
				if (method.getName().equals("toEmiStack") && method.getParameterCount() == 1
						&& method.getParameterTypes()[0].isAssignableFrom(genericStackClass)) {
					toEmiStack = method;
					break;
				}
			}
			Class<Screen> screen = (Class<Screen>) screenClass;
			registry.addScreenBoundsProvider(screen, Ae2CraftConfirmPlugin::getBounds);
			registry.addStackProvider(screen, new Provider());
		} catch (Throwable t) {
			EmiLog.warn("AE2 crafting plan integration is unavailable: " + t);
		}
	}

	private static Bounds getBounds(Screen screen) {
		HandledScreenAccessor accessor = (HandledScreenAccessor) screen;
		return new Bounds(accessor.getX(), accessor.getY(), accessor.getBackgroundWidth(), accessor.getBackgroundHeight());
	}

	private static class Provider implements EmiStackProvider<Screen> {
		@Override
		public EmiStackInteraction getStackAt(Screen screen, int x, int y) {
			try {
				Object stackWithBounds = getStackUnderMouse.invoke(screen, (double) x, (double) y);
				if (stackWithBounds == null) {
					return EmiStackInteraction.EMPTY;
				}
				Object genericStack = stackWithBoundsStack.invoke(stackWithBounds);
				if (genericStack == null) {
					return EmiStackInteraction.EMPTY;
				}
				EmiStack stack = null;
				Object what = genericStackWhat.invoke(genericStack);
				if (itemKeyClass.isInstance(what)) {
					stack = EmiStack.of((ItemStack) itemKeyToStack.invoke(what), 1);
				} else if (toEmiStack != null) {
					EmiStack converted = (EmiStack) toEmiStack.invoke(null, genericStack);
					if (converted != null && converted != EmiStack.EMPTY && !converted.isEmpty()) {
						stack = converted.copy().setAmount(1);
					}
				}
				if (stack == null || stack.isEmpty()) {
					return EmiStackInteraction.EMPTY;
				}
				// Not clickable, so AE2's own tooltip stays and EMI does not draw a duplicate.
				// Key lookups use getHoveredStack(..., true), which accepts non-clickable stacks.
				return new EmiStackInteraction(stack, null, false);
			} catch (Throwable t) {
				if (!conversionFailedLogged) {
					conversionFailedLogged = true;
					EmiLog.warn("Failed to resolve AE2 crafting plan stack: " + t);
				}
				return EmiStackInteraction.EMPTY;
			}
		}
	}
}
