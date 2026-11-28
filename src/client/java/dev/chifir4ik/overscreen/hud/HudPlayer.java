package dev.chifir4ik.overscreen.hud;

import dev.chifir4ik.overscreen.compat.Gfx;
import dev.chifir4ik.overscreen.config.Config;
import dev.chifir4ik.overscreen.ui.Frames;
import dev.chifir4ik.overscreen.web.BrowserSession;

/** Draws the video as a floating window over the game while you play. */
public final class HudPlayer {
	private HudPlayer() { }

	public static void render(Gfx g) {
		Config c = Config.get();
		BrowserSession s = BrowserSession.get();
		if (!c.hudEnabled || !s.isOpen()) return;
		int sw = Gfx.screenW(), sh = Gfx.screenH();
		int w = sw * c.hudWidth / 100, h = w * 9 / 16;
		int x = (sw - w) * c.hudX / 100, y = (sh - h) * c.hudY / 100;
		Frames.draw(g, x, y, w, h, c.hudOpacity / 100f);
		s.draw(g, x, y, w, h, c.hudOpacity / 100f);
	}
}
