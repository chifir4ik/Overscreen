package dev.chifir4ik.overscreen.ui;

import dev.chifir4ik.overscreen.compat.Gfx;
import dev.chifir4ik.overscreen.config.Config;

import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * Tiny self-drawn widgets, so the mod does not depend on Minecraft's widget API.
 * Same controls as in Overtone: left click = next / toggle, right click = back (buttons) or reset to default (sliders,
 * the default is marked with a white tick), and a hint line for the widget under the cursor.
 */
public abstract class Widget {
	public int x, y, w, h;
	protected boolean hover;
	protected int slop;           // extra pixels around the widget that still count as a hit (small buttons are easier to press)
	protected String hint = "";

	public Widget bounds(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; return this; }
	public Widget hint(String s) { this.hint = s; return this; }
	public String hintText() { return hint; }
	public boolean hovered() { return hover; }
	public boolean contains(double mx, double my) { return mx >= x - slop && mx < x + w + slop && my >= y - slop && my < y + h + slop; }
	public abstract void render(Gfx g, int mx, int my);
	public boolean click(double mx, double my) { return false; }
	/** Click with a mouse button (0 left, 1 right). Left is the plain click by default. */
	public boolean click(double mx, double my, int button) { return button == 0 && click(mx, my); }
	public void drag(double mx, double my) { }
	public void release() { }
	/** Mouse wheel over the widget; true if it was used. */
	public boolean scroll(double mx, double my, double dy) { return false; }

	// ---------------------------------------------------------------- Button
	public static final class Button extends Widget {
		private final Supplier<String> label; private final Runnable action; private final boolean primary;
		private Runnable alt;
		public Button(String label, boolean primary, Runnable action) { this(() -> label, primary, action); }
		public Button(Supplier<String> label, boolean primary, Runnable action) { this.label = label; this.primary = primary; this.action = action; this.slop = 2; }
		/** What a right click does (e.g. the previous value of a "cycle" button). */
		public Button alt(Runnable r) { this.alt = r; return this; }
		@Override public void render(Gfx g, int mx, int my) {
			hover = contains(mx, my);
			int base = primary ? Theme.accent() : Theme.PANEL_HI;
			int col = hover ? Theme.withAlpha(base, 0xFF) : Theme.withAlpha(base, primary ? 0xDD : 0xFF);
			g.panel(x, y, w, h, col, Config.get().rounded);
			if (hover) g.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, Theme.TEXT);     // underline: you can see which button you are about to press
			String s = label.get();
			g.text(s, x + (w - g.textWidth(s)) / 2, y + (h - 8) / 2, Theme.TEXT);
		}
		@Override public boolean click(double mx, double my) { if (contains(mx, my)) { action.run(); return true; } return false; }
		@Override public boolean click(double mx, double my, int button) {
			if (!contains(mx, my)) return false;
			if (button == 0) { action.run(); return true; }
			if (button == 1 && alt != null) { alt.run(); return true; }
			return false;
		}
	}

	// ---------------------------------------------------------------- Toggle
	public static final class Toggle extends Widget {
		private final String label; private final Supplier<Boolean> get; private final Consumer<Boolean> set;
		public Toggle(String label, Supplier<Boolean> get, Consumer<Boolean> set) { this.label = label; this.get = get; this.set = set; this.slop = 2; }
		@Override public void render(Gfx g, int mx, int my) {
			hover = contains(mx, my);
			g.text(label, x, y + (h - 8) / 2, Theme.TEXT);
			int tw = 28, th = 12, tx = x + w - tw, ty = y + (h - th) / 2;
			boolean on = get.get();
			g.panel(tx, ty, tw, th, on ? Theme.accent() : Theme.PANEL_HI, true);
			int kx = on ? tx + tw - th + 1 : tx + 1;
			g.panel(kx, ty + 1, th - 2, th - 2, Theme.TEXT, true);
		}
		@Override public boolean click(double mx, double my) { if (contains(mx, my)) { set.accept(!get.get()); return true; } return false; }
	}

	// ---------------------------------------------------------------- Slider
	public static final class Slider extends Widget {
		private final String label; private final int min, max; private final Supplier<Integer> get; private final IntConsumer set; private final String unit;
		private boolean dragging;
		private int def = Integer.MIN_VALUE;
		public Slider(String label, int min, int max, String unit, Supplier<Integer> get, IntConsumer set) {
			this.label = label; this.min = min; this.max = max; this.unit = unit; this.get = get; this.set = set;
		}
		/** Default value: marked with a white tick, right click resets to it. */
		public Slider def(int v) { this.def = v; return this; }
		@Override public void render(Gfx g, int mx, int my) {
			hover = contains(mx, my);
			g.text(label, x, y, Theme.TEXT);
			String v = get.get() + unit;
			g.text(v, x + w - g.textWidth(v), y, Theme.MUTED);
			int ty = y + 14;
			g.panel(x, ty, w, 4, Theme.PANEL_HI, true);
			double f = (get.get() - min) / (double) (max - min);
			int fw = (int) (w * f);
			g.panel(x, ty, Math.max(4, fw), 4, Theme.accent(), true);
			if (def != Integer.MIN_VALUE) {
				int dx = x + (int) (w * ((def - min) / (double) (max - min)));
				g.fill(dx, ty - 2, dx + 1, ty + 6, 0xCCFFFFFF);
			}
			g.panel(x + fw - 3, ty - 3, 7, 10, Theme.TEXT, true);
		}
		private void apply(double mx) {
			double f = Math.max(0, Math.min(1, (mx - x) / w));
			set.accept((int) Math.round(min + f * (max - min)));
		}
		@Override public boolean click(double mx, double my) { if (contains(mx, my)) { dragging = true; apply(mx); return true; } return false; }
		@Override public boolean click(double mx, double my, int button) {
			if (button == 1 && contains(mx, my)) { if (def != Integer.MIN_VALUE) { set.accept(def); Config.save(); } return true; }
			return button == 0 && click(mx, my);
		}
		@Override public void drag(double mx, double my) { if (dragging) apply(mx); }
		@Override public void release() { if (dragging) { dragging = false; Config.save(); } }
		@Override public boolean scroll(double mx, double my, double dy) {
			if (!contains(mx, my)) return false;
			int step = Math.max(1, (max - min) / 50);
			set.accept(Math.max(min, Math.min(max, get.get() + (dy > 0 ? step : -step))));
			Config.save();
			return true;
		}
	}

	// ---------------------------------------------------------------- Slider with fractional values
	public static final class FSlider extends Widget {
		private final String label, unit; private final double min, max, step; private final Supplier<Float> get; private final Consumer<Float> set;
		private final int decimals;
		private boolean dragging;
		private double def = Double.NaN;
		public FSlider(String label, double min, double max, double step, String unit, Supplier<Float> get, Consumer<Float> set) {
			this.label = label; this.min = min; this.max = max; this.step = step; this.unit = unit; this.get = get; this.set = set;
			this.decimals = step >= 1 ? 0 : (step >= 0.1 ? 1 : 2);
		}
		public FSlider def(double v) { this.def = v; return this; }
		private double snap(double v) { v = Math.round(v / step) * step; return Math.max(min, Math.min(max, v)); }
		@Override public void render(Gfx g, int mx, int my) {
			hover = contains(mx, my);
			g.text(label, x, y, Theme.TEXT);
			String v = String.format(java.util.Locale.ROOT, "%." + decimals + "f", get.get()) + unit;
			g.text(v, x + w - g.textWidth(v), y, Theme.MUTED);
			int ty = y + 14;
			g.panel(x, ty, w, 4, Theme.PANEL_HI, true);
			double f = (get.get() - min) / (max - min);
			int fw = (int) (w * Math.max(0, Math.min(1, f)));
			g.panel(x, ty, Math.max(4, fw), 4, Theme.accent(), true);
			if (!Double.isNaN(def)) {
				int dx = x + (int) (w * ((def - min) / (max - min)));
				g.fill(dx, ty - 2, dx + 1, ty + 6, 0xCCFFFFFF);
			}
			g.panel(x + fw - 3, ty - 3, 7, 10, Theme.TEXT, true);
		}
		private void apply(double mx) {
			double f = Math.max(0, Math.min(1, (mx - x) / w));
			set.accept((float) snap(min + f * (max - min)));
		}
		@Override public boolean click(double mx, double my) { if (contains(mx, my)) { dragging = true; apply(mx); return true; } return false; }
		@Override public boolean click(double mx, double my, int button) {
			if (button == 1 && contains(mx, my)) { if (!Double.isNaN(def)) { set.accept((float) def); Config.save(); } return true; }
			return button == 0 && click(mx, my);
		}
		@Override public void drag(double mx, double my) { if (dragging) apply(mx); }
		@Override public void release() { if (dragging) { dragging = false; Config.save(); } }
		@Override public boolean scroll(double mx, double my, double dy) {
			if (!contains(mx, my)) return false;
			double st = Math.max(step, snap((max - min) / 50));
			set.accept((float) snap(get.get() + (dy > 0 ? st : -st)));
			Config.save();
			return true;
		}
	}
}
