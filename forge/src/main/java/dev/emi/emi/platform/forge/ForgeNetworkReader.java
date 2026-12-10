package dev.emi.emi.platform.forge;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.platform.EmiAgnos;
import dev.emi.emi.platform.EmiNetworkReader;
import dev.emi.emi.runtime.EmiLog;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;

/**
 * Reads the stored items of the ME network behind an open AE2 terminal.
 *
 * AE2 syncs the network contents to the client through the terminal menu's client repo
 * ({@code MEStorageMenu#getClientRepo()}). EMI only looks at screen slots when computing
 * what the player has, so network stock is otherwise invisible to the recipe tree and
 * the fill button, even though AE2's own recipe transfer pulls ingredients from the network.
 *
 * Everything is reflective so there is no AE2 compile dependency; any failure degrades to
 * "no network contents" instead of crashing. The snapshot is cached per menu because EMI
 * constructs an EmiPlayerInventory every frame while the fill button is hovered.
 */
public class ForgeNetworkReader implements EmiNetworkReader.Handler {
	private static final long CACHE_MS = 500;

	private static boolean unavailable;
	private static boolean failureLogged;
	private static Class<?> menuClass;
	private static Class<?> repoClass;
	private static Class<?> entryClass;
	private static Method getClientRepo;
	private static Method getAllEntries;
	private static Method getWhat;
	private static Method getStoredAmount;
	private static Method itemKeyToStack;
	private static Class<?> itemKeyClass;
	private static Method configInstance;
	private static Method exposeInventoryToEmi;
	private static Boolean exposesNetworkToEmi;

	private ScreenHandler cachedMenu;
	private long cachedAt;
	private Map<EmiStack, EmiStack> cached = Map.of();

	@Override
	public Map<EmiStack, EmiStack> contents() {
		try {
			if (!initialize()) {
				return Map.of();
			}
			// When AE2 itself exposes the network to EMI, its recipe handler already adds the
			// network stacks and adding them again would double every amount.
			if (exposesNetworkToEmi()) {
				return Map.of();
			}
			HandledScreen<?> screen = EmiApi.getHandledScreen();
			if (screen == null) {
				return Map.of();
			}
			ScreenHandler menu = screen.getScreenHandler();
			if (menu == null || !menuClass.isInstance(menu)) {
				return Map.of();
			}
			long now = System.currentTimeMillis();
			if (menu == cachedMenu && now - cachedAt < CACHE_MS) {
				return cached;
			}
			cached = read(menu);
			cachedMenu = menu;
			cachedAt = now;
			return cached;
		} catch (Throwable t) {
			warnOnce(t);
			return Map.of();
		}
	}

	private static boolean initialize() {
		if (unavailable) {
			return false;
		}
		if (menuClass != null) {
			return true;
		}
		if (!EmiAgnos.isModLoaded("ae2")) {
			unavailable = true;
			return false;
		}
		try {
			menuClass = Class.forName("appeng.menu.me.common.MEStorageMenu");
			getClientRepo = menuClass.getMethod("getClientRepo");
			repoClass = Class.forName("appeng.menu.me.common.IClientRepo");
			getAllEntries = repoClass.getMethod("getAllEntries");
			entryClass = Class.forName("appeng.menu.me.common.GridInventoryEntry");
			getWhat = entryClass.getMethod("getWhat");
			getStoredAmount = entryClass.getMethod("getStoredAmount");
			itemKeyClass = Class.forName("appeng.api.stacks.AEItemKey");
			itemKeyToStack = itemKeyClass.getMethod("toStack");
			Class<?> aeConfigClass = Class.forName("appeng.core.AEConfig");
			configInstance = aeConfigClass.getMethod("instance");
			exposeInventoryToEmi = aeConfigClass.getMethod("isExposeNetworkInventoryToEmi");
			return true;
		} catch (Throwable t) {
			unavailable = true;
			warnOnce(t);
			return false;
		}
	}

	private static boolean exposesNetworkToEmi() {
		if (exposesNetworkToEmi == null) {
			try {
				Object config = configInstance.invoke(null);
				exposesNetworkToEmi = (Boolean) exposeInventoryToEmi.invoke(config);
			} catch (Throwable t) {
				// Treat an unreadable config as disabled; read() then adds the network ourselves.
				exposesNetworkToEmi = false;
			}
		}
		return exposesNetworkToEmi;
	}

	private static Map<EmiStack, EmiStack> read(ScreenHandler menu) throws Exception {
		Object repo = getClientRepo.invoke(menu);
		if (repo == null || !repoClass.isInstance(repo)) {
			return Map.of();
		}
		Object entries = getAllEntries.invoke(repo);
		if (!(entries instanceof Iterable<?> iterable)) {
			return Map.of();
		}
		// Only items: the craft grid works with items, and fluid availability has its own path.
		Map<EmiStack, EmiStack> map = new HashMap<>();
		for (Object entry : iterable) {
			if (entry == null) {
				continue;
			}
			Object what = getWhat.invoke(entry);
			if (what == null || !itemKeyClass.isInstance(what)) {
				continue;
			}
			long amount = (Long) getStoredAmount.invoke(entry);
			// Only stored stock; craftable-but-empty entries are not items the player has.
			if (amount <= 0) {
				continue;
			}
			Object stack = itemKeyToStack.invoke(what);
			if (!(stack instanceof ItemStack itemStack) || itemStack.isEmpty()) {
				continue;
			}
			EmiStack emiStack = EmiStack.of(itemStack, amount);
			map.put(emiStack, emiStack);
		}
		return map;
	}

	private static void warnOnce(Throwable t) {
		if (!failureLogged) {
			failureLogged = true;
			EmiLog.warn("AE2 network inventory is unavailable for EMI: " + t);
		}
	}
}
