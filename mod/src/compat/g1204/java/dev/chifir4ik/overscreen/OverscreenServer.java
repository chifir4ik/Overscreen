package dev.chifir4ik.overscreen;

import dev.chifir4ik.overscreen.share.Net;
import dev.chifir4ik.overscreen.share.ScreenRelay;
import dev.chifir4ik.overscreen.share.ShareProto;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** Сервер «демки» на Fabric и в одиночной игре: то же, что делает плагин для Paper. */
public final class OverscreenServer implements ModInitializer {
	private static final ResourceLocation CHANNEL = new ResourceLocation(ShareProto.CHANNEL);

	@Override
	public void onInitialize() {
		ScreenRelay relay = new ScreenRelay();
		ServerPlayNetworking.registerGlobalReceiver(CHANNEL, (server, player, handler, buf, responseSender) -> {
			byte[] data = Net.read(buf);
			server.execute(() -> relay.receive(peer(player), data));
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> relay.quit(handler.player.getUUID()));
	}

	private static ScreenRelay.Peer peer(ServerPlayer p) {
		return new ScreenRelay.Peer() {
			@Override public UUID id() { return p.getUUID(); }
			@Override public String name() { return p.getName().getString(); }
			@Override public void send(byte[] data) {
				if (p.hasDisconnected()) return;
				try {
					if (ServerPlayNetworking.canSend(p, CHANNEL)) {
						FriendlyByteBuf buf = PacketByteBufs.create();
						buf.writeBytes(data);
						ServerPlayNetworking.send(p, CHANNEL, buf);
					}
				} catch (Throwable ignored) { }
			}
		};
	}
}
