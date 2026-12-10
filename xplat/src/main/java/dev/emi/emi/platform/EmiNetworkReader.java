package dev.emi.emi.platform;

import java.util.Map;

import dev.emi.emi.api.stack.EmiStack;

/**
 * Platform hook for the stock of the storage network behind the open screen (AE2 ME terminals).
 * Implemented by the Forge module; a no-op elsewhere.
 *
 * The returned map is a cached snapshot owned by the implementation. Callers may keep a reference
 * to it without copying, which keeps per-frame inventory construction cheap for large networks.
 */
public final class EmiNetworkReader {

	public interface Handler {
		/**
		 * @return The stored items of the open network, keyed by EmiStack with real stack amounts.
		 *         Empty when no supported terminal is open or the network has no items.
		 */
		Map<EmiStack, EmiStack> contents();
	}

	private static Handler handler;

	private EmiNetworkReader() {
	}

	public static void set(Handler implementation) {
		handler = implementation;
	}

	public static Map<EmiStack, EmiStack> contents() {
		return handler == null ? Map.of() : handler.contents();
	}
}
