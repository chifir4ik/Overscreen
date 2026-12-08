package dev.chifir4ik.overscreen.share;

import dev.chifir4ik.overscreen.play.VideoSurface;
import dev.chifir4ik.overscreen.web.BrowserSession;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * «Демка в дискорде, но в игре»: ты показываешь захваченное окно, другие игроки с модом смотрят
 * его на своём экране в мире. Кадры идут через сервер (плагин или серверная часть мода) чанками,
 * сервер собирает их и раздаёт смотрящим. Никто не смотрит без своего согласия: показывающий
 * включает показ кнопкой, зритель — клавишей V.
 */
public final class Share {
	private static final Share INSTANCE = new Share();
	public static Share get() { return INSTANCE; }

	private static final int SHARE_FPS = 30;          // частота кадров потока зрителям
	private static final int SHARE_W = 1280;          // ширина потока (высота по пропорции)
	private static final float JPEG_Q_MAX = 0.62f, JPEG_Q_MIN = 0.3f;   // качество адаптивное, см. encode()
	/** Целевой бюджет кадра: ~60 КБ * 30 fps ≈ 1.8 МБ/с + 96 КБ/с звука. Выше — качество плавно падает. */
	private static final int FRAME_BUDGET = 60_000;

	private final VideoSurface remote = new VideoSurface();
	private final ExecutorService enc = single("overscreen-share-enc");
	private final ExecutorService dec = single("overscreen-share-dec");
	private final AtomicBoolean encBusy = new AtomicBoolean();

	private volatile boolean broadcasting;
	private volatile UUID showHost;                   // кто сейчас объявил показ
	private volatile String showName = "";
	private volatile UUID watching;                   // чей экран смотрим
	private volatile String watchingName = "";
	private volatile String note = "";                // короткая подсказка (в HUD на пару секунд)
	private volatile long noteNs;
	private volatile long lastFrameNs;
	private volatile long audioPid;
	private volatile float jpegQ = JPEG_Q_MAX;
	private int stream;
	private final WasapiLoopback audio = new WasapiLoopback();
	private final AudioOut out = new AudioOut();
	private final Adpcm.Encoder audioEnc = new Adpcm.Encoder();

	private Share() { }

	/** Регистрирует сеть и сбрасывает состояние при входе в мир. */
	public void init() {
		ClientPlayNetworking.registerGlobalReceiver(SharePayload.TYPE, (payload, ctx) -> receive(payload.data()));
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> reset());
	}

	private static ExecutorService single(String name) {
		ExecutorService ex = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, name); t.setDaemon(true); return t; });
		return ex;
	}

	private void reset() {
		broadcasting = false;
		showHost = null; showName = "";
		watching = null; watchingName = "";
		note = ""; noteNs = 0;
		remote.clear();
		audio.stop();
		out.stop();
		if (ClientPlayNetworking.canSend(SharePayload.TYPE)) send(ShareProto.hello());
	}

	// ---------------------------------------------------------------- показ (я хост)

	public boolean broadcasting() { return broadcasting; }

	public void toggleBroadcast() {
		if (broadcasting) {
			broadcasting = false;
			send(ShareProto.stop());
			audio.stop();
			note("Показ остановлен");
			return;
		}
		BrowserSession s = BrowserSession.get();
		if (!s.isOpen()) { note("Сначала захвати окно («Захват окна»)"); return; }
		if (!ClientPlayNetworking.canSend(SharePayload.TYPE)) { note("На сервере нужен плагин OverscreenShare или этот мод"); return; }
		broadcasting = true;
		stream++;
		jpegQ = JPEG_Q_MAX;
		send(ShareProto.start());
		audioPid = BrowserSession.get().backend().capturedPid();
		long pid = audioPid;
		if (pid != 0 && System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win")) {
			audioEnc.predictor = 0;
			audioEnc.index = 0;
			audio.start(pid, this::onLocalAudio);
			note("Показ запущен со звуком окна: тебя могут смотреть (V у зрителей)");
		} else {
			note("Показ запущен (без звука: звук только на Windows): тебя могут смотреть (V)");
		}
	}

	/** Кадр локального захвата. Любой поток (поток захвата); копирует и кодирует в фоне. */
	public void onLocalFrame(byte[] rgba, int w, int h) {
		long now = System.nanoTime();
		if (!broadcasting || now - lastFrameNs < 1_000_000_000L / SHARE_FPS || !encBusy.compareAndSet(false, true)) return;
		lastFrameNs = now;
		long pid = BrowserSession.get().backend().capturedPid();          // окно переподхватили? звук — за новым процессом
		if (pid != 0 && pid != audioPid && System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win")) {
			audioPid = pid;
			audioEnc.predictor = 0;
			audioEnc.index = 0;
			audio.start(pid, this::onLocalAudio);
		}
		byte[] copy = new byte[rgba.length];
		System.arraycopy(rgba, 0, copy, 0, rgba.length);
		enc.submit(() -> {
			try { encode(copy, w, h); } catch (Throwable ignored) { } finally { encBusy.set(false); }
		});
	}

	private void encode(byte[] rgba, int w, int h) {
		int step = Math.max(1, Math.min((w + SHARE_W - 1) / SHARE_W, w));
		int ow = w / step, oh = h / step;
		if (ow < 16 || oh < 16) return;
		int[] argb = new int[ow * oh];
		for (int y = 0; y < oh; y++) {
			int src = (y * step) * w;
			int dst = y * ow;
			for (int x = 0; x < ow; x++) argb[dst + x] = pack(rgba, (src + x * step) * 4);
		}
		byte[] jpeg = jpeg(argb, ow, oh, jpegQ);
		if (jpeg.length > FRAME_BUDGET) {                                    // кадр жирнее бюджета — плавно меняем качество
			jpegQ = Math.max(JPEG_Q_MIN, jpegQ * 0.78f);
			jpeg = jpeg(argb, ow, oh, jpegQ);
		} else if (jpeg.length < FRAME_BUDGET * 0.55 && jpegQ < JPEG_Q_MAX) {
			jpegQ = Math.min(JPEG_Q_MAX, jpegQ * 1.18f);
			jpeg = jpeg(argb, ow, oh, jpegQ);
		}
		if (jpeg.length > ShareProto.MAX_FRAME || jpeg.length == 0) return;
		int id = stream;
		int total = (jpeg.length + ShareProto.MAX_BYTES - 1) / ShareProto.MAX_BYTES;
		for (int i = 0; i < total; i++) {
			int from = i * ShareProto.MAX_BYTES, to = Math.min(jpeg.length, from + ShareProto.MAX_BYTES);
			byte[] part = new byte[to - from];
			System.arraycopy(jpeg, from, part, 0, part.length);
			if (!send(ShareProto.chunk(id, total, i, part))) return;
		}
	}

	// ---------------------------------------------------------------- звук (я хост)

	/** Блок звука захваченного окна (поток WASAPI): сжимаем ADPCM и шлём — relay раздаст. */
	private void onLocalAudio(byte[] block) {
		if (!broadcasting) return;
		short[] pcm = new short[block.length / 2];
		for (int i = 0; i < pcm.length; i++) pcm[i] = (short) ((block[i * 2] & 0xFF) | (block[i * 2 + 1] << 8));
		byte[] packed = audioEnc.encode(pcm, pcm.length);
		int id = stream;
		int total = (packed.length + ShareProto.MAX_BYTES - 1) / ShareProto.MAX_BYTES;
		for (int i = 0; i < total; i++) {
			int from = i * ShareProto.MAX_BYTES, to = Math.min(packed.length, from + ShareProto.MAX_BYTES);
			byte[] part = new byte[to - from];
			System.arraycopy(packed, from, part, 0, part.length);
			if (!send(ShareProto.audioChunk(id, total, i, part))) return;
		}
	}

	private static int pack(byte[] rgba, int o) {
		return (rgba[o] & 0xFF) << 16 | (rgba[o + 1] & 0xFF) << 8 | (rgba[o + 2] & 0xFF) | 0xFF000000;
	}

	private static byte[] jpeg(int[] argb, int w, int h, float q) {
		try {
			BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
			img.setRGB(0, 0, w, h, argb, 0, w);
			ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
			ImageWriteParam p = writer.getDefaultWriteParam();
			p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			p.setCompressionQuality(q);
			ByteArrayOutputStream bos = new ByteArrayOutputStream(64 * 1024);
			try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bos)) {
				writer.setOutput(out);
				writer.write(null, new IIOImage(img, null, null), p);
			}
			writer.dispose();
			return bos.toByteArray();
		} catch (Throwable t) {
			return new byte[0];
		}
	}

	// ---------------------------------------------------------------- просмотр (я зритель)

	public boolean viewing() { return watching != null; }
	public VideoSurface surface() { return remote; }

	/** Клавиша V: начать / перестать смотреть показ. */
	public void toggleWatch() {
		if (viewing()) {
			send(ShareProto.unwatch(watching));
			watching = null; watchingName = "";
			remote.clear();
			out.stop();
			note("Просмотр выключен");
			return;
		}
		UUID host = showHost;
		if (host == null) { note("Сейчас никто не показывает экран"); return; }
		if (!send(ShareProto.watch(host))) { note("На сервере нужен плагин OverscreenShare или этот мод"); return; }
		watching = host;
		watchingName = showName;
		note("Смотрим: " + showName + " (экран в мире)");
	}

	// ---------------------------------------------------------------- приём

	private void receive(byte[] data) {
		ShareProto.Msg m = ShareProto.read(data);
		if (m == null) return;
		switch (m.type) {
			case ShareProto.SHOW -> { showHost = m.who; showName = m.name; note(m.name + " показывает экран · V — смотреть"); }
			case ShareProto.HIDE -> {
				if (m.who.equals(showHost)) { showHost = null; showName = ""; }
				if (m.who.equals(watching)) { watching = null; watchingName = ""; remote.clear(); out.stop(); note("Показ закончился"); }
			}
			case ShareProto.FRAME -> {
				if (m.who.equals(watching) && m.data.length > 0) {
					byte[] jpeg = m.data;
					dec.submit(() -> decode(jpeg));
				}
			}
			case ShareProto.AUDIO_MSG -> {
				if (m.who.equals(watching) && m.data.length > 0) {
					short[] pcm = Adpcm.decode(m.data);
					if (pcm != null) {
						byte[] block = new byte[pcm.length * 2];
						for (int i = 0; i < pcm.length; i++) {
							block[i * 2] = (byte) pcm[i];
							block[i * 2 + 1] = (byte) (pcm[i] >> 8);
						}
						out.play(block);
					}
				}
			}
			case ShareProto.DENIED -> note("Не получилось смотреть: мест нет или показ уже кончился");
			default -> { }
		}
	}

	private void decode(byte[] jpeg) {
		try {
			BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpeg));
			if (img == null) return;
			int w = img.getWidth(), h = img.getHeight();
			int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
			byte[] rgba = new byte[w * h * 4];
			for (int i = 0, o = 0; i < argb.length; i++, o += 4) {
				int px = argb[i];
				rgba[o] = (byte) (px >> 16); rgba[o + 1] = (byte) (px >> 8); rgba[o + 2] = (byte) px; rgba[o + 3] = (byte) (px >> 24);
			}
			remote.offerOwned(rgba, w, h);
		} catch (Throwable ignored) { }
	}

	// ---------------------------------------------------------------- подсказки

	private void note(String s) { note = s; noteNs = System.nanoTime(); }

	/** Текст для HUD-подсказки или null. */
	public String hint() {
		if (broadcasting) {
			String st = audio.status();
			return st.isEmpty() ? "Ты показываешь свой экран со звуком" : "Ты показываешь экран (без звука: " + st + ")";
		}
		if (note != null && !note.isEmpty() && System.nanoTime() - noteNs < 4_000_000_000L) return note;
		if (viewing()) return "Смотришь: " + watchingName + " · V — перестать";
		return null;
	}

	private static boolean send(byte[] data) {
		try {
			if (data.length == 0 || !ClientPlayNetworking.canSend(SharePayload.TYPE)) return false;
			ClientPlayNetworking.send(new SharePayload(data));
			return true;
		} catch (Throwable t) {
			return false;
		}
	}
}
