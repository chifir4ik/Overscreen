package dev.chifir4ik.overscreen.play;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A video frame as a GPU texture. The capture thread hands over RGBA bytes with {@link #offerOwned};
 * the render thread uploads them in {@link #view()} / {@link #worldTexture()}.
 * The texture is registered in the game's texture manager, so the world renderer can draw it by {@link Identifier}.
 */
public final class VideoSurface implements AutoCloseable {
	private static final AtomicInteger COUNTER = new AtomicInteger();

	private final Identifier id = Identifier.fromNamespaceAndPath("overscreen", "video/" + COUNTER.incrementAndGet());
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
			tex = new DynamicTexture(() -> "overscreen_video", image) {
				@Override public void upload() {
					sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);   // smooth picture on a quad in the world
					super.upload();
				}
			};
			mc.getTextureManager().register(id, tex);
			tw = pw; th = ph;
		}
		NativeImage img = tex.getPixels();
		if (img != null && !img.isClosed() && img.getPointer() != 0) {
			// в 26.1 у NativeImage нет getPixelBytes(): пиксели лежат в off-heap памяти, берём их напрямую
			ByteBuffer dst = org.lwjgl.system.MemoryUtil.memByteBuffer(img.getPointer(), tw * th * 4);
			dst.clear();
			dst.put(pending, 0, Math.min(pending.length, dst.capacity()));
			dst.clear();
			tex.upload();
		}
		dirty = false;
		spare = pending;                                   // already copied into the texture
		pending = null;
	}

	/** Any thread. A buffer of exactly this size to reuse, or null. */
	public synchronized byte[] takeSpare(int len) {
		byte[] s = spare;
		if (s != null && s.length == len) { spare = null; return s; }
		return null;
	}

	/** Render thread only. Returns null until the first frame arrived. */
	public synchronized GpuTextureView view() {
		upload();
		return tex == null ? null : tex.getTextureView();
	}

	/** Render thread only. Identifier of the registered texture (for world quads), or null until the first frame arrived. */
	public synchronized Identifier worldTexture() {
		upload();
		return tex == null ? null : id;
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
