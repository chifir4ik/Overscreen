package dev.chifir4ik.overscreen.play;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.nio.ByteBuffer;

/** A small ring-and-dot texture: the cursor drawn on the screen floating in the world, exactly where a click would land. */
public final class CursorTexture {
	private static final Identifier ID = Identifier.fromNamespaceAndPath("overscreen", "video/cursor");
	private static final int S = 32;
	private static DynamicTexture tex;

	private CursorTexture() { }

	/** Render thread only. */
	public static Identifier get() {
		if (tex == null) create();
		return ID;
	}

	private static void create() {
		Minecraft mc = Minecraft.getInstance();
		NativeImage image = new NativeImage(S, S, false);
		tex = new DynamicTexture(() -> "overscreen_cursor", image) {
			@Override public void upload() {
				sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
				super.upload();
			}
		};
		mc.getTextureManager().register(ID, tex);
		NativeImage img = tex.getPixels();
		if (img == null || img.isClosed() || img.getPointer() == 0) return;
		ByteBuffer dst = org.lwjgl.system.MemoryUtil.memByteBuffer(img.getPointer(), S * S * 4);
		dst.clear();
		byte[] px = new byte[S * S * 4];
		double c = (S - 1) / 2.0;
		for (int y = 0; y < S; y++) {
			for (int x = 0; x < S; x++) {
				double d = Math.hypot(x - c, y - c);
				int r = 0, g = 0, b = 0, a = 0;
				if (d <= 1.9) { r = g = b = 255; a = 255; }                     // centre dot
				else if (d >= 7 && d <= 10) { r = g = b = 255; a = 255; }       // white ring
				else if ((d >= 5.8 && d < 7) || (d > 10 && d <= 11.4)) { a = 210; }   // dark outline, readable on any picture
				int i = (y * S + x) * 4;
				px[i] = (byte) r; px[i + 1] = (byte) g; px[i + 2] = (byte) b; px[i + 3] = (byte) a;
			}
		}
		dst.put(px, 0, Math.min(px.length, dst.capacity()));
		dst.clear();
		tex.upload();
	}
}
