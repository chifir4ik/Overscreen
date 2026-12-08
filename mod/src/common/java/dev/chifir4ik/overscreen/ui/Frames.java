package dev.chifir4ik.overscreen.ui;

import dev.chifir4ik.overscreen.compat.Gfx;
import dev.chifir4ik.overscreen.config.Config;

/** Frame styles for flat (2D) pictures: the HUD player and the mod window. Styles: 0 none, 1 solid, 2 neon, 3 pixel, 4 double. */
public final class Frames {
	public static final String[] NAMES = { "нет", "простая", "неон", "пиксельная", "двойная" };
	private Frames() { }

	private static int a(int argb, float alpha) { int al = (int) (((argb >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, alpha))); return (al << 24) | (argb & 0xFFFFFF); }

	private static void ring(Gfx g, int x, int y, int w, int h, int t, int col) {
		g.fill(x - t, y - t, x + w + t, y, col);
		g.fill(x - t, y + h, x + w + t, y + h + t, col);
		g.fill(x - t, y, x, y + h, col);
		g.fill(x + w, y, x + w + t, y + h, col);
	}

	/** Draws the frame AROUND the rectangle (x, y, w, h). alpha 0..1. */
	public static void draw(Gfx g, int style, int x, int y, int w, int h, float alpha) {
		if (style <= 0) return;
		int col = Theme.accent();
		switch (style) {
			case 1 -> ring(g, x, y, w, h, 2, a(col, alpha));
			case 2 -> {
				double pulse = 0.85 + 0.15 * Math.sin(System.nanoTime() / 4.0e8);
				for (int i = 4; i >= 1; i--) ring(g, x - (i - 1), y - (i - 1), w + 2 * (i - 1), h + 2 * (i - 1), 1, a(col, (float) (alpha * 0.14f * (5 - i) * pulse)));
				ring(g, x, y, w, h, 1, a(0xFFFFFFFF, alpha));
			}
			case 3 -> {
				int s = 3, dark = (0xFF << 24) | (((col >> 16 & 0xFF) * 6 / 10) << 16) | (((col >> 8 & 0xFF) * 6 / 10) << 8) | ((col & 0xFF) * 6 / 10);
				int i = 0;
				for (int px = x - s; px < x + w + s; px += s, i++) {
					if (px < x - s + 1 || px + s > x + w + s - 1) continue;      // notched corners: stair step
					int c = a((i & 1) == 0 ? col : dark, alpha);
					g.fill(px, y - s, px + s, y, c);
					g.fill(px, y + h, px + s, y + h + s, c);
					if (i % 3 == 1) { g.fill(px, y - 2 * s, px + s, y - s, a(dark, alpha)); g.fill(px, y + h + s, px + s, y + h + 2 * s, a(dark, alpha)); }
				}
				i = 0;
				for (int py = y; py < y + h; py += s, i++) {
					int c = a((i & 1) == 0 ? dark : col, alpha);
					g.fill(x - s, py, x, Math.min(py + s, y + h), c);
					g.fill(x + w, py, x + w + s, Math.min(py + s, y + h), c);
					if (i % 3 == 1) { g.fill(x - 2 * s, py, x - s, Math.min(py + s, y + h), a(dark, alpha)); g.fill(x + w + s, py, x + w + 2 * s, Math.min(py + s, y + h), a(dark, alpha)); }
				}
			}
			case 4 -> { ring(g, x, y, w, h, 1, a(col, alpha)); ring(g, x - 3, y - 3, w + 6, h + 6, 1, a(col, alpha * 0.7f)); }
			default -> { }
		}
	}

	public static void draw(Gfx g, int x, int y, int w, int h, float alpha) { draw(g, Config.get().hudFrame, x, y, w, h, alpha); }
}
