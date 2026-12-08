package dev.chifir4ik.overscreen;

import dev.chifir4ik.overscreen.share.ScreenRelay;
import dev.chifir4ik.overscreen.share.SharePayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** Сервер «демки» на Fabric и в одиночной игре: то же, что делает плагин для Paper. */
public final class OverscreenServer implements ModInitializer {
	@Override
	public void onInitialize() {
		PayloadTypeRegistry.serverboundPlay().register(SharePayload.TYPE, SharePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SharePayload.TYPE, SharePayload.CODEC);
		ScreenRelay relay = new ScreenRelay();
		ServerPlayNetworking.registerGlobalReceiver(SharePayload.TYPE, (payload, ctx) -> relay.receive(peer(ctx.player()), payload.data()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> relay.quit(handler.player.getUUID()));
	}

	private static ScreenRelay.Peer peer(ServerPlayer p) {
		return new ScreenRelay.Peer() {
			@Override public UUID id() { return p.getUUID(); }
			@Override public String name() { return p.getName().getString(); }
			@Override public void send(byte[] data) {
				if (p.hasDisconnected()) return;
				try { if (ServerPlayNetworking.canSend(p, SharePayload.TYPE)) ServerPlayNetworking.send(p, new SharePayload(data)); } catch (Throwable ignored) { }
			}
		};
	}
}
