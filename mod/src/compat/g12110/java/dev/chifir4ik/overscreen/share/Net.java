package dev.chifir4ik.overscreen.share;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * Сетевая часть клиента зависит от версии игры (payload-records здесь, свои пакеты в 1.20.x),
 * поэтому общий код зовёт только этот класс.
 */
public final class Net {
	private static volatile Consumer<byte[]> fromServer = d -> { };
	private Net() { }

	/** Общий код подписывается на сообщения сервера. */
	public static void onServerMessage(Consumer<byte[]> handler) { fromServer = handler; }
	/** Вызывает версионный приёмник пакетов. */
	public static void received(byte[] data) { fromServer.accept(data); }

	/** Регистрирует приёмник. */
	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(SharePayload.TYPE, (payload, ctx) -> received(payload.data()));
	}

	public static boolean canSend() {
		try { return ClientPlayNetworking.canSend(SharePayload.TYPE); } catch (RuntimeException e) { return false; }
	}

	public static void send(byte[] data) {
		if (data == null || data.length == 0) return;
		try { if (canSend()) ClientPlayNetworking.send(new SharePayload(data)); } catch (Throwable ignored) { }
	}
}
