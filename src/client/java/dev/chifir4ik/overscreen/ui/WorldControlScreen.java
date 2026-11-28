package dev.chifir4ik.overscreen.ui;

import dev.chifir4ik.overscreen.compat.BaseScreen;
import dev.chifir4ik.overscreen.compat.Gfx;
import dev.chifir4ik.overscreen.compat.Keys;
import dev.chifir4ik.overscreen.hud.WorldPlayer;
import dev.chifir4ik.overscreen.web.BrowserSession;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import org.lwjgl.sdl.SDLScancode;

/**
 * Control the screen floating in the world with the mouse cursor. The world keeps rendering behind this transparent screen
 * (no blur, no darkening), the cursor is aimed at the screen like a ray and clicks, wheel and keys go to the captured window.
 * <p>
 * You can still move: WASD, Space and Shift walk / jump / sneak as usual, so you can step closer to the screen, and holding
 * the right mouse button while moving the mouse turns your head. Tab switches to typing mode, where every key goes to the browser
 * (WASD included) so you can type into a search field. Esc leaves.
 */
public final class WorldControlScreen extends BaseScreen {
	private final BrowserSession session = BrowserSession.get();
	private boolean down, looking, typing;
	private double[] last;
	private double lookX, lookY;

	public WorldControlScreen() { super("Overscreen world"); }

	private double[] pick(double x, double y) { return WorldPlayer.pick(x, y, this.width, this.height); }

	// ---- walking: the movement keys are fed to the game by hand, because an open screen normally releases them

	private static KeyMapping[] moves() {
		Options o = Minecraft.getInstance().options;
		return new KeyMapping[] { o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift };
	}
	private boolean moveKey(boolean pressed) {
		boolean any = false;
		for (KeyMapping k : moves()) if (k.matches(lastKey)) { k.setDown(pressed); any = true; }
		return any;
	}
	private static void releaseMove() { for (KeyMapping k : moves()) k.setDown(false); }

	@Override protected void init() { WorldPlayer.setFrozen(true); }

	@Override public void removed() { releaseMove(); WorldPlayer.setFrozen(false); super.removed(); }

	private void look(double dx, double dy) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		double k = 2.0 * mc.getWindow().getGuiScale();     // roughly the feel of normal mouse look
		mc.player.turn(dx * k, dy * k);
	}

	@Override protected void draw(Gfx g, int mx, int my) {
		double[] p = pick(mx, my);
		WorldPlayer.setHover(p);                                                // the ring on the screen shows where a click lands
		if (p != null && session.isOpen()) session.mouse(0, p[0], p[1], 0);   // hover / drag follows the cursor
		String l1 = typing ? "ВВОД в браузер (WASD тоже уходят в браузер) · Tab: ходить"
			: (p != null ? "Экран под курсором" : "Наведи курсор на экран");
		String l2 = typing ? "Esc: выйти"
			: "WASD / Пробел / Shift: ходить · ПКМ + мышь: повернуться · Tab: ввод текста · Esc: выйти";
		int w = Math.max(g.textWidth(l1), g.textWidth(l2));
		g.fill((this.width - w) / 2 - 8, this.height - 36, (this.width + w) / 2 + 8, this.height - 8, 0x90000000);
		g.text(l1, (this.width - g.textWidth(l1)) / 2, this.height - 32, typing ? Theme.WARN : (p != null ? Theme.OK : Theme.MUTED));
		g.text(l2, (this.width - g.textWidth(l2)) / 2, this.height - 20, Theme.MUTED);
		if (p != null) { int sz = 3; g.fill(mx - sz, my - 1, mx + sz + 1, my + 2, 0xFFFFFFFF); g.fill(mx - 1, my - sz, mx + 2, my + sz + 1, 0xFFFFFFFF); }
	}

	@Override protected void mouseDown(double x, double y, int button) {
		if (button == 1) { looking = true; lookX = x; lookY = y; return; }      // right button: look around
		double[] p = pick(x, y);
		if (p == null) return;
		down = true; last = p;
		session.mouse(1, p[0], p[1], button);
	}
	@Override protected void mouseDrag(double x, double y, int button) {
		if (button == 1 && looking) { look(x - lookX, y - lookY); lookX = x; lookY = y; }
	}
	@Override protected void mouseUp(double x, double y, int button) {
		if (button == 1) { looking = false; return; }
		if (!down) return;
		down = false;
		double[] p = pick(x, y);
		if (p == null) p = last;
		if (p != null) session.mouse(2, p[0], p[1], button);
	}
	@Override protected void scrolled(double x, double y, double dy) {
		double[] p = pick(x, y);
		if (p != null) session.wheel(p[0], p[1], dy);
	}

	@Override protected boolean keyDown(int key, int mods) {
		if (key == SDLScancode.SDL_SCANCODE_TAB) { typing = !typing; releaseMove(); return true; }
		if (!typing) {
			if (moveKey(true)) return true;
			if (Keys.PLAY_PAUSE.matches(lastKey)) { session.playPause(); return true; }
		}
		if (session.isOpen() && key != SDLScancode.SDL_SCANCODE_ESCAPE) { session.key(lastKey, true); return true; }
		return false;   // Esc closes the screen
	}
	@Override protected void keyUp(int key, int mods) {
		if (!typing && moveKey(false)) return;
		if (session.isOpen() && key != SDLScancode.SDL_SCANCODE_ESCAPE) session.key(lastKey, false);
	}
	@Override protected void charTyped(int cp) { if (typing && session.isOpen()) session.typed(lastChar); }
}
