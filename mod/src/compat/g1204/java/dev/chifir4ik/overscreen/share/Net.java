package dev.chifir4ik.overscreen.share;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * Сетевая часть клиента зависит от версии игры (payload-records здесь, сырые буферы в 1.20.x),
 * поэтому общий код зовёт только этот класс.
 */
public final class Net {
	public static final ResourceLocation CHANNEL = new ResourceLocation(ShareProto.CHANNEL);
	private static volatile Consumer<byte[]> fromServer = d -> { };
	private Net() { }

	/** Общий код подписывается на сообщения сервера. */
	public static void onServerMessage(Consumer<byte[]> handler) { fromServer = handler; }
	/** Вызывает версионный приёмник пакетов. */
	public static void received(byte[] data) { fromServer.accept(data); }

	/** Регистрирует приёмник. */
	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(CHANNEL, (client, handler, buf, responseSender) -> {
			byte[] data = read(buf);
			client.execute(() -> received(data));
		});
	}

	public static boolean canSend() {
		try { return ClientPlayNetworking.canSend(CHANNEL); } catch (RuntimeException e) { return false; }
	}

	public static void send(byte[] data) {
		if (data == null || data.length == 0) return;
		try {
			if (canSend()) {
				FriendlyByteBuf buf = PacketByteBufs.create();
				buf.writeBytes(data);
				ClientPlayNetworking.send(CHANNEL, buf);
			}
		} catch (Throwable ignored) { }
	}

	/** Сырые байты канала: читает всё, что пришло, ограничивая размер (защита от мусора). */
	public static byte[] read(FriendlyByteBuf buf) {
		int n = buf.readableBytes();
		if (n > ShareProto.MAX_PACKET) { buf.skipBytes(n); return new byte[0]; }
		byte[] b = new byte[n];
		buf.readBytes(b);
		return b;
	}
}
