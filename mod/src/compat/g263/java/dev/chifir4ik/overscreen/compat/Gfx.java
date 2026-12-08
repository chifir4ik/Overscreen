package dev.chifir4ik.overscreen.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import org.joml.Matrix3x2f;

/** Thin drawing facade: the rest of the mod only uses this class to draw. */
public final class Gfx {
	private final GuiGraphicsExtractor g;

	public Gfx(GuiGraphicsExtractor g) { this.g = g; }

	public static Font font() { return Minecraft.getInstance().font; }
	public static int screenW() { return Minecraft.getInstance().getWindow().getGuiScaledWidth(); }
	public static int screenH() { return Minecraft.getInstance().getWindow().getGuiScaledHeight(); }

	public void fill(int x1, int y1, int x2, int y2, int argb) { g.fill(x1, y1, x2, y2, argb); }

	public void text(String s, int x, int y, int argb) { g.text(font(), s, x, y, argb, false); }

	public int textWidth(String s) { return font().width(s); }

	/** Draws a GPU texture (the browser frame) into the rectangle. alpha 0..1. */
	public void blit(Object viewObj, int x, int y, int w, int h, float alpha) {
		blit(viewObj, x, y, w, h, 0f, 0f, 1f, 1f, alpha);
	}

	/** Same, but only the part u0..u1 / v0..v1 of the texture (0..1) is shown: this is what zoom uses. */
	public void blit(Object viewObj, int x, int y, int w, int h, float u0, float v0, float u1, float v1, float alpha) {
		blit((GpuTextureView) viewObj, x, y, w, h, u0, v0, u1, v1, alpha);
	}

	/** Same, but only the part u0..u1 / v0..v1 of the texture (0..1) is shown: this is what zoom uses. */
	public void blit(GpuTextureView view, int x, int y, int w, int h, float u0, float v0, float u1, float v1, float alpha) {
		int a = Math.max(0, Math.min(255, (int) (alpha * 255)));
		g.guiRenderState.addGuiElement(new BlitRenderState(
			RenderPipelines.GUI_TEXTURED,
			TextureSetup.singleTexture(view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)),
			new Matrix3x2f(g.pose()),
			x, y, x + w, y + h,
			u0, u1, v0, v1,
			(a << 24) | 0xFFFFFF,
			g.scissorStack.peek()
		));
	}

	/** Rounded-looking rectangle (corner pixels trimmed). */
	public void panel(int x, int y, int w, int h, int argb, boolean rounded) {
		if (!rounded) { fill(x, y, x + w, y + h, argb); return; }
		fill(x + 2, y, x + w - 2, y + h, argb);
		fill(x, y + 2, x + w, y + h - 2, argb);
		fill(x + 1, y + 1, x + w - 1, y + h - 1, argb);
	}
}
