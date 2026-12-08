package dev.chifir4ik.overscreen.play;

import com.mojang.blaze3d.platform.NativeImage;
import dev.chifir4ik.overscreen.compat.Tex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** A small ring-and-dot texture: the cursor drawn on the screen floating in the world, exactly where a click would land. */
public final class CursorTexture {
	private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("overscreen", "video/cursor");
	private static final int S = 32;
	private static DynamicTexture tex;

	private CursorTexture() { }

	/** Render thread only. */
	public static Tex get() {
		if (tex == null) create();
		return new Tex(ID, S, S);
	}

	private static void create() {
		Minecraft mc = Minecraft.getInstance();
		NativeImage image = new NativeImage(S, S, false);
		double c = (S - 1) / 2.0;
		for (int y = 0; y < S; y++) {
			for (int x = 0; x < S; x++) {
				double d = Math.hypot(x - c, y - c);
				int r = 0, g = 0, b = 0, a = 0;
				if (d <= 1.9) { r = g = b = 255; a = 255; }                     // centre dot
				else if (d >= 7 && d <= 10) { r = g = b = 255; a = 255; }       // white ring
				else if ((d >= 5.8 && d < 7) || (d > 10 && d <= 11.4)) { a = 210; }   // dark outline, readable on any picture
				image.setPixel(x, y, (a << 24) | (r << 16) | (g << 8) | b);
			}
		}
		tex = new DynamicTexture(() -> "overscreen_cursor", image);
		mc.getTextureManager().register(ID, tex);
		tex.upload();
	}
}
