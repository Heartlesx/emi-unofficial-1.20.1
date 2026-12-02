package dev.emi.emi.platform.forge;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.screen.ScreenHandler;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;

/**
 * Reads the fluid tanks of a GregTech machine out of LDlib's widget tree, without a compile time
 * dependency on either mod. All lookups are reflective so the class is safe to load on the server
 * when GT is absent.
 */
final class GtTankAccess {
	private static final String MODULAR_CONTAINER = "com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer";
	private static final String TANK_WIDGET = "com.gregtechceu.gtceu.api.gui.widget.TankWidget";

	private GtTankAccess() {
	}

	static List<TankRef> inputTanks(ScreenHandler handler) {
		List<TankRef> tanks = new ArrayList<>();
		if (handler == null || !MODULAR_CONTAINER.equals(handler.getClass().getName())) {
			return tanks;
		}
		try {
			Object ui = handler.getClass().getMethod("getModularUI").invoke(handler);
			Method flat = ui.getClass().getMethod("getFlatWidgetCollection");
			if (!(flat.invoke(ui) instanceof List<?> widgets)) {
				return tanks;
			}
			for (Object widget : widgets) {
				if (widget == null || !isTankWidget(widget.getClass())) {
					continue;
				}
				Method ingredientIO = widget.getClass().getMethod("getIngredientIO");
				if (!"INPUT".equals(String.valueOf(ingredientIO.invoke(widget)))) {
					continue;
				}
				Method getFluid = widget.getClass().getMethod("getFluid");
				Method getHandler = widget.getClass().getMethod("getFluidTank");
				Method getTank = widget.getClass().getMethod("getTank");
				FluidStack fluid = (FluidStack) getFluid.invoke(widget);
				IFluidHandler tankHandler = (IFluidHandler) getHandler.invoke(widget);
				int index = (Integer) getTank.invoke(widget);
				if (tankHandler != null) {
					tanks.add(new TankRef(fluid, tankHandler, index));
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// GT is missing or its UI internals changed; behave as if there is no fluid support.
			return new ArrayList<>();
		}
		return tanks;
	}

	private static boolean isTankWidget(Class<?> type) {
		for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
			if (TANK_WIDGET.equals(current.getName())) {
				return true;
			}
		}
		return false;
	}

	static final class TankRef {
		final FluidStack fluid;
		final IFluidHandler handler;
		final int index;

		TankRef(FluidStack fluid, IFluidHandler handler, int index) {
			this.fluid = fluid == null ? FluidStack.EMPTY : fluid;
			this.handler = handler;
			this.index = index;
		}
	}
}
