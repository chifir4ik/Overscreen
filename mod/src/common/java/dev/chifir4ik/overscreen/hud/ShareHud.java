package dev.chifir4ik.overscreen.hud;

import dev.chifir4ik.overscreen.compat.Gfx;
import dev.chifir4ik.overscreen.share.Share;
import dev.chifir4ik.overscreen.ui.Theme;

/** Маленькая подсказка сверху: кто показывает экран и как начать / перестать смотреть. */
public final class ShareHud {
	private ShareHud() { }

	public static void render(Gfx g) {
		String s = Share.get().hint();
		if (s == null) return;
		int sw = Gfx.screenW();
		int w = g.textWidth(s) + 16, h = 18;
		int x = (sw - w) / 2, y = 6;
		g.fill(x, y, x + w, y + h, 0xA0000000);
		g.text(s, x + 8, y + 5, Theme.TEXT);
	}
}
