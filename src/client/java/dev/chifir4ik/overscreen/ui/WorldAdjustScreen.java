package dev.chifir4ik.overscreen.ui;

import dev.chifir4ik.overscreen.compat.BaseScreen;
import dev.chifir4ik.overscreen.compat.Gfx;
import dev.chifir4ik.overscreen.config.Config;
import dev.chifir4ik.overscreen.hud.WorldPlayer;
import dev.chifir4ik.overscreen.web.BrowserSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.sdl.SDLScancode;

import java.util.ArrayList;
import java.util.List;

/**
 * Set the world screen up with the mouse while looking at it (the world keeps rendering behind this transparent screen).
 * Left drag: turn and tilt. Right drag: move it sideways / up and down. Wheel: distance. Shift + wheel: size. Ctrl + wheel: roll.
 * R: reset. Sliders at the bottom do the same with exact numbers. Esc / Done: leave. Opens with the U key.
 */
public final class WorldAdjustScreen extends BaseScreen {
	private static final Config D = new Config();
	private final Screen parent;
	private final List<Widget> widgets = new ArrayList<>();
	private int px, py, pw, ph;
	private boolean shift, ctrl;
	private int dragBtn = -1;
	private double lx, ly;

	public WorldAdjustScreen(Screen parent) { super("Overscreen adjust"); this.parent = parent; }

	@Override protected void init() {
		Config c = Config.get();
		c.worldEnabled = true;                                  // you want to see it while adjusting
		WorldPlayer.setFrozenForce(true);                       // no gliding to a new heading while you set it up
		widgets.clear();
		pw = Math.min(this.width - 16, 540); ph = 82;
		px = (this.width - pw) / 2; py = this.height - ph - 8;
		int gap = 8, cw = (pw - 24 - gap * 3) / 4, x = px + 12, y = py + 8;
		widgets.add(new Widget.FSlider("Расстояние", 2, 60, 0.5, " бл.", () -> c.worldDistance, v -> c.worldDistance = v).def(D.worldDistance).bounds(x, y, cw, 20));
		widgets.add(new Widget.FSlider("Высота", -10, 20, 0.1, " бл.", () -> c.worldHeight, v -> c.worldHeight = v).def(D.worldHeight).bounds(x + (cw + gap), y, cw, 20));
		widgets.add(new Widget.FSlider("Вбок", -30, 30, 0.1, " бл.", () -> c.worldSide, v -> c.worldSide = v).def(D.worldSide).bounds(x + 2 * (cw + gap), y, cw, 20));
		widgets.add(new Widget.FSlider("Ширина", 1, 60, 0.5, " бл.", () -> c.worldSize, v -> c.worldSize = v).def(D.worldSize).bounds(x + 3 * (cw + gap), y, cw, 20));
		y += 32;
		widgets.add(new Widget.FSlider("Поворот", -180, 180, 1, "°", () -> c.worldYaw, v -> c.worldYaw = v).def(D.worldYaw).bounds(x, y, cw, 20));
		widgets.add(new Widget.FSlider("Наклон", -80, 80, 1, "°", () -> c.worldTilt, v -> c.worldTilt = v).def(D.worldTilt).bounds(x + (cw + gap), y, cw, 20));
		widgets.add(new Widget.FSlider("Крен", -90, 90, 1, "°", () -> c.worldRoll, v -> c.worldRoll = v).def(D.worldRoll).bounds(x + 2 * (cw + gap), y, cw, 20));
		widgets.add(new Widget.Button("Сброс", false, () -> { c.resetWorldPose(); Config.save(); }).bounds(x + 3 * (cw + gap), y - 1, (cw - gap) / 2, 22));
		widgets.add(new Widget.Button("Готово", true, this::onClose).bounds(x + 3 * (cw + gap) + (cw - gap) / 2 + gap, y - 1, cw - (cw - gap) / 2 - gap, 22));
	}

	@Override public void removed() { WorldPlayer.setFrozenForce(false); Config.save(); super.removed(); }
	@Override public void onClose() { Config.save(); Minecraft.getInstance().gui.setScreen(parent); }

	private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
	private static float wrap180(float a) { while (a > 180f) a -= 360f; while (a < -180f) a += 360f; return a; }

	@Override protected void draw(Gfx g, int mx, int my) {
		boolean open = BrowserSession.get().isOpen();
		String[] lines = open
			? new String[] { "ЛКМ-тащи: крутить и наклонять · ПКМ-тащи: двигать вбок и вверх-вниз",
				"Колесо: расстояние · Shift + колесо: ширина · Ctrl + колесо: крен · R: сброс · Esc: готово" }
			: new String[] { "Экрана пока нет: открой Overscreen (K) и нажми «Захват окна»", "Esc: выйти" };
		int w = Math.max(g.textWidth(lines[0]), g.textWidth(lines[1]));
		g.fill((this.width - w) / 2 - 8, 8, (this.width + w) / 2 + 8, 36, 0x90000000);
		g.text(lines[0], (this.width - g.textWidth(lines[0])) / 2, 12, open ? Theme.TEXT : Theme.WARN);
		g.text(lines[1], (this.width - g.textWidth(lines[1])) / 2, 24, Theme.MUTED);
		g.panel(px, py, pw, ph, 0xE0181824, Config.get().rounded);
		for (Widget wd : widgets) wd.render(g, mx, my);
	}

	private boolean inPanel(double x, double y) { return x >= px && x < px + pw && y >= py && y < py + ph; }

	@Override protected void mouseDown(double x, double y, int button) {
		if (inPanel(x, y)) { for (Widget wd : new ArrayList<>(widgets)) if (wd.click(x, y, button)) break; return; }
		dragBtn = button; lx = x; ly = y;
	}

	@Override protected void mouseDrag(double x, double y, int button) {
		for (Widget wd : widgets) wd.drag(x, y);
		if (dragBtn < 0 || button != dragBtn) return;
		Config c = Config.get();
		double dx = x - lx, dy = y - ly;
		lx = x; ly = y;
		if (button == 0) {                                                        // turn and tilt
			c.worldYaw = wrap180(c.worldYaw + (float) (dx * 0.35));
			c.worldTilt = clamp(c.worldTilt - (float) (dy * 0.3), -80, 80);
		} else if (button == 1) {                                                 // slide
			c.worldSide = clamp(c.worldSide + (float) (dx * 0.03), -30, 30);
			c.worldHeight = clamp(c.worldHeight - (float) (dy * 0.03), -10, 20);
		}
	}

	@Override protected void mouseUp(double x, double y, int button) {
		for (Widget wd : widgets) wd.release();
		dragBtn = -1;
		Config.save();
	}

	@Override protected void scrolled(double x, double y, double dy) {
		if (inPanel(x, y)) { for (Widget wd : widgets) if (wd.scroll(x, y, dy)) return; return; }
		Config c = Config.get();
		float d = dy > 0 ? 1f : -1f;
		if (ctrl) c.worldRoll = clamp(c.worldRoll + d * 3f, -90, 90);
		else if (shift) c.worldSize = clamp(c.worldSize + d * 0.5f, 1, 60);
		else c.worldDistance = clamp(c.worldDistance + d * 0.5f, 2, 60);
	}

	@Override protected boolean keyDown(int key, int mods) {
		if (key == SDLScancode.SDL_SCANCODE_LSHIFT || key == SDLScancode.SDL_SCANCODE_RSHIFT) shift = true;
		if (key == SDLScancode.SDL_SCANCODE_LCTRL || key == SDLScancode.SDL_SCANCODE_RCTRL) ctrl = true;
		if (key == SDLScancode.SDL_SCANCODE_R) { Config c = Config.get(); c.resetWorldPose(); Config.save(); return true; }
		if (key == SDLScancode.SDL_SCANCODE_RETURN) { onClose(); return true; }
		return false;   // Esc closes the screen
	}

	@Override protected void keyUp(int key, int mods) {
		if (key == SDLScancode.SDL_SCANCODE_LSHIFT || key == SDLScancode.SDL_SCANCODE_RSHIFT) shift = false;
		if (key == SDLScancode.SDL_SCANCODE_LCTRL || key == SDLScancode.SDL_SCANCODE_RCTRL) ctrl = false;
	}
}
