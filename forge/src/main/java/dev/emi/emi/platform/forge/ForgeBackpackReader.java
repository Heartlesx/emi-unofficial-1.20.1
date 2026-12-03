package dev.emi.emi.platform.forge;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.platform.EmiBackpackReader;
import dev.emi.emi.registry.EmiRecipeFiller;
import dev.emi.emi.runtime.EmiLog;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Reads the contents of carried Sophisticated Backpacks.
 *
 * Sophisticated Backpacks 3.x keeps backpack contents in world saved data keyed by a per-backpack
 * UUID, not in the item stack, so the client only has them after the mod's own contents
 * request/response round trip. We trigger that request (at most once every {@link #REQUEST_INTERVAL_MS}
 * per backpack) and read the result through the backpack item handler, the same path the mod uses
 * for automation.
 *
 * Everything touching the backpack or Curios mods is reflective so there is no compile dependency;
 * any failure degrades to "no backpack contents" instead of crashing.
 */
public class ForgeBackpackReader implements EmiBackpackReader.Handler {
	private static final String BACKPACK_NAMESPACE = "sophisticatedbackpacks";
	private static final String BACKPACK_PACKAGE = "net.p3pp3rf1y.sophisticatedbackpacks";
	private static final String SB_PACKET_HANDLER = BACKPACK_PACKAGE + ".network.SBPPacketHandler";
	private static final String SB_REQUEST_CONTENTS = BACKPACK_PACKAGE + ".network.RequestBackpackInventoryContentsMessage";
	private static final String SB_WRAPPER = BACKPACK_PACKAGE + ".backpack.wrapper.BackpackWrapper";
	private static final String CURIOS_API = "top.theillusivec4.curios.api.CuriosApi";
	private static final String CURIOS_HANDLER = "top.theillusivec4.curios.api.type.capability.ICuriosItemHandler";

	/** The client has to ask the server for backpack contents; keep the traffic at one request per two seconds. */
	private static final long REQUEST_INTERVAL_MS = 2000;
	private static final long CACHE_MS = 250;

	private static boolean backpackUnavailable;
	private static boolean contentsRequestUnavailable;
	private static Object wrapperCapability;
	private static Constructor<?> wrapperConstructor;
	private static Method wrapperGetContentsUuid;
	private static Method wrapperGetInventoryHandler;

	private static Object packetHandler;
	private static Method packetSendToServer;
	private static Constructor<?> contentsRequestConstructor;

	private static boolean curiosUnavailable;
	private static Method curiosGetInventory;
	private static Method curiosGetEquipped;

	private static PlayerEntity cachedPlayer;
	private static List<ItemStack> cachedContents = List.of();
	private static long cachedAt;
	private static final Map<UUID, Long> lastRequest = new HashMap<>();

	@Override
	public List<ItemStack> contents(PlayerEntity player) {
		if (player == null || backpackScreenOpen()) {
			return List.of();
		}
		return carriedContents(player);
	}

	/**
	 * @return The items stored in the player's carried backpacks, without the open-screen dedupe.
	 *         Used for fluid sources: fluid containers are never counted from slots, so the open
	 *         backpack's containers still have to be scanned.
	 */
	public static List<ItemStack> carriedContents(PlayerEntity player) {
		if (player == null) {
			return List.of();
		}
		long now = System.currentTimeMillis();
		if (player == cachedPlayer && now - cachedAt < CACHE_MS) {
			return cachedContents;
		}
		List<ItemStack> contents = new ArrayList<>();
		initBackpack();
		if (!backpackUnavailable) {
			for (ItemStack stack : carriedStacks(player)) {
				if (!isBackpack(stack)) {
					continue;
				}
				Object wrapper = wrapper(stack);
				if (wrapper == null) {
					continue;
				}
				requestContents(wrapper, now);
				IItemHandler handler = inventoryHandler(wrapper);
				if (handler == null) {
					continue;
				}
				for (int i = 0; i < handler.getSlots(); i++) {
					ItemStack stored = handler.getStackInSlot(i);
					if (!stored.isEmpty()) {
						contents.add(stored);
					}
				}
			}
		}
		cachedPlayer = player;
		cachedContents = contents;
		cachedAt = now;
		return contents;
	}

	@Override
	public ItemStack extractItem(PlayerEntity player, ItemStack template, int amount) {
		if (player == null || amount <= 0) {
			return ItemStack.EMPTY;
		}
		initBackpack();
		ItemStack result = ItemStack.EMPTY;
		if (backpackUnavailable) {
			return result;
		}
		for (ItemStack stack : carriedStacks(player)) {
			if (!isBackpack(stack)) {
				continue;
			}
			// Share the wrapper the backpack item exposes, so extraction updates the same handler the
			// mod's own inventory tick and GUI save from. A separate wrapper would be overwritten by it.
			Object wrapper = sharedWrapper(stack);
			if (wrapper == null) {
				wrapper = wrapper(stack);
			}
			if (wrapper == null) {
				continue;
			}
			IItemHandler handler = inventoryHandler(wrapper);
			if (handler == null) {
				continue;
			}
			for (int i = 0; i < handler.getSlots() && result.getCount() < amount; i++) {
				ItemStack stored = handler.getStackInSlot(i);
				if (stored.isEmpty() || !ItemStack.canCombine(stored, template)) {
					continue;
				}
				ItemStack taken = handler.extractItem(i, amount - result.getCount(), false);
				if (taken.isEmpty()) {
					continue;
				}
				if (result.isEmpty()) {
					result = taken.copy();
				} else {
					result.increment(taken.getCount());
				}
			}
			if (result.getCount() >= amount) {
				break;
			}
		}
		return result;
	}

	/**
	 * @return The item handlers of all carried backpacks, for server side container handling.
	 */
	public static List<IItemHandler> itemHandlers(PlayerEntity player) {
		List<IItemHandler> handlers = new ArrayList<>();
		if (player == null) {
			return handlers;
		}
		initBackpack();
		if (backpackUnavailable) {
			return handlers;
		}
		for (ItemStack stack : carriedStacks(player)) {
			if (!isBackpack(stack)) {
				continue;
			}
			Object wrapper = sharedWrapper(stack);
			if (wrapper == null) {
				wrapper = wrapper(stack);
			}
			if (wrapper == null) {
				continue;
			}
			IItemHandler handler = inventoryHandler(wrapper);
			if (handler != null) {
				handlers.add(handler);
			}
		}
		return handlers;
	}

	private static List<ItemStack> carriedStacks(PlayerEntity player) {
		List<ItemStack> stacks = new ArrayList<>();
		stacks.addAll(player.getInventory().main);
		stacks.addAll(player.getInventory().offHand);
		stacks.addAll(player.getInventory().armor);
		Object equipped = equippedCurios(player);
		if (equipped instanceof IItemHandler handler) {
			for (int i = 0; i < handler.getSlots(); i++) {
				stacks.add(handler.getStackInSlot(i));
			}
		}
		return stacks;
	}

	private static Object equippedCurios(PlayerEntity player) {
		initCurios();
		if (curiosUnavailable) {
			return null;
		}
		try {
			Object lazy = curiosGetInventory.invoke(null, player);
			Object inventory;
			if (lazy instanceof LazyOptional<?> optional) {
				inventory = optional.orElse(null);
			} else {
				inventory = lazy.getClass().getMethod("orElse", Object.class).invoke(lazy, (Object) null);
			}
			if (inventory == null) {
				return null;
			}
			return curiosGetEquipped.invoke(inventory);
		} catch (Throwable t) {
			curiosUnavailable = true;
			return null;
		}
	}

	private static boolean isBackpack(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		Identifier id = ForgeRegistries.ITEMS.getKey(stack.getItem());
		return id != null && BACKPACK_NAMESPACE.equals(id.getNamespace());
	}

	/**
	 * With the backpack screen open its storage slots are already part of the screen handler, so
	 * reading the backpack again would count everything twice.
	 */
	private static boolean backpackScreenOpen() {
		HandledScreen<?> screen = EmiApi.getHandledScreen();
		if (screen == null) {
			return false;
		}
		return screen.getScreenHandler().getClass().getName().startsWith(BACKPACK_PACKAGE)
			&& !EmiRecipeFiller.getAllHandlers(screen).isEmpty();
	}

	private static Object sharedWrapper(ItemStack stack) {
		if (wrapperCapability == null) {
			return null;
		}
		try {
			@SuppressWarnings({"unchecked", "rawtypes"})
			LazyOptional<?> optional = stack.getCapability((net.minecraftforge.common.capabilities.Capability) wrapperCapability);
			return optional.orElse(null);
		} catch (Throwable t) {
			return null;
		}
	}

	private static Object wrapper(ItemStack stack) {
		if (wrapperConstructor == null) {
			return null;
		}
		try {
			return wrapperConstructor.newInstance(stack);
		} catch (Throwable t) {
			return null;
		}
	}

	private static IItemHandler inventoryHandler(Object wrapper) {
		try {
			Object handler = wrapperGetInventoryHandler.invoke(wrapper);
			return handler instanceof IItemHandler itemHandler ? itemHandler : null;
		} catch (Throwable t) {
			return null;
		}
	}

	private static void requestContents(Object wrapper, long now) {
		initContentsRequest();
		if (contentsRequestUnavailable) {
			return;
		}
		try {
			if (!(wrapperGetContentsUuid.invoke(wrapper) instanceof Optional<?> optional) || optional.isEmpty()) {
				return;
			}
			UUID uuid = (UUID) optional.get();
			Long previous = lastRequest.get(uuid);
			if (previous != null && now - previous < REQUEST_INTERVAL_MS) {
				return;
			}
			lastRequest.put(uuid, now);
			packetSendToServer.invoke(packetHandler, contentsRequestConstructor.newInstance(uuid));
		} catch (Throwable t) {
			contentsRequestUnavailable = true;
			EmiLog.warn("Could not request backpack contents: " + t);
		}
	}

	private static synchronized void initBackpack() {
		if (wrapperConstructor != null || backpackUnavailable) {
			return;
		}
		try {
			Class<?> wrapper = Class.forName(SB_WRAPPER);
			wrapperConstructor = wrapper.getConstructor(ItemStack.class);
			wrapperGetContentsUuid = wrapper.getMethod("getContentsUuid");
			wrapperGetInventoryHandler = wrapper.getMethod("getInventoryHandler");
			wrapperCapability = Class.forName(BACKPACK_PACKAGE + ".api.CapabilityBackpackWrapper")
				.getMethod("getCapabilityInstance").invoke(null);
		} catch (Throwable t) {
			backpackUnavailable = true;
			EmiLog.warn("Sophisticated Backpacks support disabled: " + t);
		}
	}

	private static synchronized void initContentsRequest() {
		if (packetHandler != null || contentsRequestUnavailable) {
			return;
		}
		try {
			Object handler = Class.forName(SB_PACKET_HANDLER).getField("INSTANCE").get(null);
			packetSendToServer = handler.getClass().getMethod("sendToServer", Object.class);
			contentsRequestConstructor = Class.forName(SB_REQUEST_CONTENTS).getConstructor(UUID.class);
			packetHandler = handler;
		} catch (Throwable t) {
			contentsRequestUnavailable = true;
			EmiLog.warn("Backpack contents sync disabled: " + t);
		}
	}

	private static synchronized void initCurios() {
		if (curiosGetInventory != null || curiosUnavailable) {
			return;
		}
		try {
			curiosGetInventory = Class.forName(CURIOS_API).getMethod("getCuriosInventory", LivingEntity.class);
			curiosGetEquipped = Class.forName(CURIOS_HANDLER).getMethod("getEquippedCurios");
		} catch (Throwable t) {
			curiosUnavailable = true;
		}
	}
}
