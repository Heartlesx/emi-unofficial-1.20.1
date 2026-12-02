package dev.emi.emi.platform.forge;

import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Private channel for the fluid fill feature. Kept separate from EMI's own channel so servers
 * running other EMI builds simply ignore it instead of failing to decode an unknown message.
 */
public class EmiFluidNetworking {
	private static final String VERSION = "1";
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
		new Identifier("emiunofficial:fluid"), () -> VERSION,
		NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));

	/** Set when the server confirms it understands fluid fill. */
	public static boolean supported;

	public static void init() {
		int i = 0;
		CHANNEL.registerMessage(i++, FillFluidC2SPacket.class, FillFluidC2SPacket::write, FillFluidC2SPacket::new,
			serverHandler(FillFluidC2SPacket::apply), Optional.of(NetworkDirection.PLAY_TO_SERVER));
		CHANNEL.registerMessage(i++, FluidSupportS2CPacket.class, FluidSupportS2CPacket::write, FluidSupportS2CPacket::new,
			clientHandler(FluidSupportS2CPacket::apply), Optional.of(NetworkDirection.PLAY_TO_CLIENT));
	}

	public static void sendSupport(ServerPlayerEntity player) {
		CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new FluidSupportS2CPacket());
	}

	public static void sendFill(int syncId, Identifier fluid, NbtCompound tag, int amount) {
		CHANNEL.sendToServer(new FillFluidC2SPacket(syncId, fluid, tag, amount));
	}

	private static <T> BiConsumer<T, Supplier<NetworkEvent.Context>> serverHandler(BiConsumer<T, PlayerEntity> handler) {
		return (message, context) -> {
			context.get().enqueueWork(() -> {
				handler.accept(message, context.get().getSender());
				context.get().setPacketHandled(true);
			});
		};
	}

	private static <T> BiConsumer<T, Supplier<NetworkEvent.Context>> clientHandler(BiConsumer<T, PlayerEntity> handler) {
		return (message, context) -> {
			context.get().enqueueWork(() -> {
				handler.accept(message, MinecraftClient.getInstance().player);
				context.get().setPacketHandled(true);
			});
		};
	}

	public static class FillFluidC2SPacket {
		private final int syncId;
		private final Identifier fluid;
		private final NbtCompound tag;
		private final int amount;

		public FillFluidC2SPacket(int syncId, Identifier fluid, NbtCompound tag, int amount) {
			this.syncId = syncId;
			this.fluid = fluid;
			this.tag = tag;
			this.amount = amount;
		}

		public FillFluidC2SPacket(PacketByteBuf buf) {
			this.syncId = buf.readInt();
			this.fluid = buf.readIdentifier();
			this.tag = buf.readNbt();
			this.amount = buf.readVarInt();
		}

		public void write(PacketByteBuf buf) {
			buf.writeInt(syncId);
			buf.writeIdentifier(fluid);
			buf.writeNbt(tag);
			buf.writeVarInt(amount);
		}

		public void apply(PlayerEntity player) {
			if (player instanceof ServerPlayerEntity serverPlayer) {
				FluidFillServer.fill(serverPlayer, syncId, fluid, tag, amount);
			}
		}
	}

	public static class FluidSupportS2CPacket {

		public FluidSupportS2CPacket() {
		}

		public FluidSupportS2CPacket(PacketByteBuf buf) {
		}

		public void write(PacketByteBuf buf) {
		}

		public void apply(PlayerEntity player) {
			supported = true;
		}
	}
}
