package dev.chifir4ik.overscreen.play;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.nio.ByteBuffer;

/** A plain white 4x4 texture: lets the world renderer draw flat coloured quads (frames) with the same render type as the picture. */
public final class SolidTexture {
	private static final Identifier ID = Identifier.fromNamespaceAndPath("overscreen", "video/solid");
	private static final int S = 4;
	private static DynamicTexture tex;

	private SolidTexture() { }

	/** Render thread only. */
	public static Identifier get() {
		if (tex == null) create();
		return ID;
	}

	private static void create() {
		Minecraft mc = Minecraft.getInstance();
		NativeImage image = new NativeImage(S, S, false);
		tex = new DynamicTexture(() -> "overscreen_solid", image) {
			@Override public void upload() {
				sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
				super.upload();
			}
		};
		mc.getTextureManager().register(ID, tex);
		NativeImage img = tex.getPixels();
		if (img == null || img.isClosed() || img.getPointer() == 0) return;
		ByteBuffer dst = org.lwjgl.system.MemoryUtil.memByteBuffer(img.getPointer(), S * S * 4);
		dst.clear();
		byte[] px = new byte[S * S * 4];
		java.util.Arrays.fill(px, (byte) 255);
		dst.put(px, 0, Math.min(px.length, dst.capacity()));
		dst.clear();
		tex.upload();
	}
}
