package dev.chifir4ik.overscreen.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;

/** Thin drawing facade: the rest of the mod only uses this class to draw. */
public final class Gfx {
	private final GuiGraphics g;

	public Gfx(GuiGraphics g) { this.g = g; }

	public static Font font() { return Minecraft.getInstance().font; }
	public static int screenW() { return Minecraft.getInstance().getWindow().getGuiScaledWidth(); }
	public static int screenH() { return Minecraft.getInstance().getWindow().getGuiScaledHeight(); }

	public void fill(int x1, int y1, int x2, int y2, int argb) { g.fill(x1, y1, x2, y2, argb); }

	public void text(String s, int x, int y, int argb) { g.drawString(font(), s, x, y, argb, false); }

	public int textWidth(String s) { return font().width(s); }

	/** Draws a texture (the browser frame) into the rectangle. alpha 0..1. */
	public void blit(Object viewObj, int x, int y, int w, int h, float alpha) {
		blit(viewObj, x, y, w, h, 0f, 0f, 1f, 1f, alpha);
	}

	/** Same, but only the part u0..u1 / v0..v1 of the texture (0..1) is shown: this is what zoom uses. */
	public void blit(Object viewObj, int x, int y, int w, int h, float u0, float v0, float u1, float v1, float alpha) {
		Tex t = (Tex) viewObj;
		int uw = Math.max(1, Math.round((u1 - u0) * t.w()));
		int vh = Math.max(1, Math.round((v1 - v0) * t.h()));
		int tint = (Math.max(0, Math.min(255, (int) (alpha * 255))) << 24) | 0xFFFFFF;
		g.blit(RenderPipelines.GUI_TEXTURED, t.id(), x, y, u0 * t.w(), v0 * t.h(), w, h, uw, vh, t.w(), t.h(), tint);
	}

	/** Rounded-looking rectangle (corner pixels trimmed). */
	public void panel(int x, int y, int w, int h, int argb, boolean rounded) {
		if (!rounded) { fill(x, y, x + w, y + h, argb); return; }
		fill(x + 2, y, x + w - 2, y + h, argb);
		fill(x, y + 2, x + w, y + h - 2, argb);
		fill(x + 1, y + 1, x + w - 1, y + h - 1, argb);
	}
}
