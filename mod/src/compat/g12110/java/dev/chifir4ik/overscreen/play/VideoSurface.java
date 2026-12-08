package dev.chifir4ik.overscreen.play;

import com.mojang.blaze3d.platform.NativeImage;
import dev.chifir4ik.overscreen.compat.Tex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicInteger;
import java.nio.ByteBuffer;

/**
 * Кадр видео как GPU-текстура. Поток захвата отдаёт RGBA-байты через {@link #offerOwned};
 * рендер-поток загружает их в {@link #view()} / {@link #worldTexture()}.
 * Текстура зарегистрирована в менеджере текстур, поэтому рендерер мира рисует её по {@link ResourceLocation}.
 */
public final class VideoSurface implements AutoCloseable {
	private static final AtomicInteger COUNTER = new AtomicInteger();

	private final ResourceLocation id = ResourceLocation.fromNamespaceAndPath("overscreen", "video/" + COUNTER.incrementAndGet());
	private DynamicTexture tex;
	private int tw, th;
	private byte[] pending;
	private int pw, ph;
	private boolean dirty;
	private byte[] spare;                                  // a used frame buffer the capture thread can fill again (no 8 MB garbage per frame)

	/** Any thread. Takes ownership of an RGBA array (no copy). */
	public synchronized void offerOwned(byte[] rgba, int w, int h) { if (pending != null && pending != rgba) spare = pending; pending = rgba; pw = w; ph = h; dirty = true; }

	/** Render thread only. Uploads a new frame if there is one. */
	private void upload() {
		if (!dirty || pending == null) return;
		if (tex == null || tw != pw || th != ph) {
			Minecraft mc = Minecraft.getInstance();
			if (tex != null) mc.getTextureManager().release(id);
			NativeImage image = new NativeImage(pw, ph, false);
			tex = new DynamicTexture(() -> "overscreen_video", image);
			mc.getTextureManager().register(id, tex);
			tw = pw; th = ph;
		}
		NativeImage img = tex.getPixels();
		if (img != null) {
			ByteBuffer dst = pixels(img, tw, th);
			if (dst != null) {
				dst.clear();
				dst.put(pending, 0, Math.min(pending.length, dst.capacity()));
				dst.clear();
			} else {
				fillByPixel(img, pending, tw, th);
			}
			tex.upload();
		}
		dirty = false;
		spare = pending;                                   // already copied into the texture
		pending = null;
	}

	/** Прямой доступ к пиксельному буферу NativeImage: поле зовётся pixels во всех версиях 1.20.x–1.21.x. */
	private static Field pixelField;

	private static ByteBuffer pixels(NativeImage img, int w, int h) {
		try {
			if (pixelField == null) {
				pixelField = NativeImage.class.getDeclaredField("pixels");
				pixelField.setAccessible(true);
			}
			ByteBuffer b = (ByteBuffer) pixelField.get(img);
			return b != null && b.capacity() >= w * h * 4 ? b.duplicate() : null;
		} catch (Throwable ignored) {
			return null;
		}
	}

	/** Запасной путь, если поле переименовали: медленнее, но работает. */
	private static void fillByPixel(NativeImage img, byte[] rgba, int w, int h) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int i = (y * w + x) * 4;
				int r = rgba[i] & 0xFF, g = rgba[i + 1] & 0xFF, b = rgba[i + 2] & 0xFF, a = rgba[i + 3] & 0xFF;
				img.setPixel(x, y, (a << 24) | (r << 16) | (g << 8) | b);
			}
		}
	}

	/** Any thread. A buffer of exactly this size to reuse, or null. */
	public synchronized byte[] takeSpare(int len) {
		byte[] s = spare;
		if (s != null && s.length == len) { spare = null; return s; }
		return null;
	}

	/** Render thread only. Returns null until the first frame arrived. */
	public synchronized Tex view() {
		upload();
		return tex == null ? null : new Tex(id, tw, th);
	}

	/** Render thread only. Registered texture (for world quads), or null until the first frame arrived. */
	public synchronized Tex worldTexture() {
		upload();
		return tex == null ? null : new Tex(id, tw, th);
	}

	public synchronized int width() { return tw; }
	public synchronized int height() { return th; }

	/** Aspect ratio (width / height) of the last frame. */
	public synchronized float aspect() { return tw > 0 && th > 0 ? tw / (float) th : 16f / 9f; }

	public synchronized void clear() {
		if (tex != null) { Minecraft.getInstance().getTextureManager().release(id); tex = null; }
		pending = null; dirty = false; tw = th = 0;
	}

	@Override public void close() { clear(); }
}
