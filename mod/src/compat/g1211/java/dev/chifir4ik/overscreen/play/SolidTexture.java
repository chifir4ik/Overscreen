package dev.chifir4ik.overscreen.play;

import com.mojang.blaze3d.platform.NativeImage;
import dev.chifir4ik.overscreen.compat.Tex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** A plain white 4x4 texture: lets the world renderer draw flat coloured quads (frames) with the same render type as the picture. */
public final class SolidTexture {
	private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("overscreen", "video/solid");
	private static final int S = 4;
	private static DynamicTexture tex;

	private SolidTexture() { }

	/** Render thread only. */
	public static Tex get() {
		if (tex == null) create();
		return new Tex(ID, S, S);
	}

	private static void create() {
		Minecraft mc = Minecraft.getInstance();
		NativeImage image = new NativeImage(S, S, false);
		for (int y = 0; y < S; y++)
			for (int x = 0; x < S; x++)
				image.setPixelRGBA(x, y, 0xFFFFFFFF);
		tex = new DynamicTexture(image);
		mc.getTextureManager().register(ID, tex);
		tex.upload();
	}
}
