package dev.chifir4ik.overscreen.ui;

import dev.chifir4ik.overscreen.compat.BaseScreen;
import dev.chifir4ik.overscreen.compat.Gfx;
import dev.chifir4ik.overscreen.config.Config;
import dev.chifir4ik.overscreen.hud.WorldPlayer;
import dev.chifir4ik.overscreen.share.Share;
import dev.chifir4ik.overscreen.web.BrowserSession;
import dev.chifir4ik.overscreen.web.Mac;
import dev.chifir4ik.overscreen.web.WindowCaptureBackend;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLScancode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Main window: the captured browser window, playback controls and the switches for HUD / world output.
 * Small things in the browser (like the player's own full screen button) are easier to hit with the magnifier:
 * the + / - buttons or Ctrl + mouse wheel zoom in, the right mouse button drags the picture around while it is zoomed.
 * F11 (or the button) shows the picture over the whole screen.
 */
public final class MainScreen extends BaseScreen {
	private static final int PAD = 12, BAR = 24;

	private final BrowserSession session = BrowserSession.get();
	private final List<Widget> widgets = new ArrayList<>();
	private final List<Widget> playback = new ArrayList<>();   // shown only while a window is captured
	private final List<Widget> macButtons = new ArrayList<>(); // on the "macOS access" panel
	private boolean macHelp = Mac.IS && !Mac.missing().isEmpty();   // opens by itself while a permission is missing
	private String macMissing = "", macLauncher = "";
	private long macCheckNs;
	private double vx, vy, vw, vh;                            // video area (exact, so small buttons can be hit)
	private double u0, v0 = 0, u1 = 1, v1 = 1;                // visible part of the frame (zoom)
	private double zoom = 1, cu = 0.5, cv = 0.5;              // zoom factor and the centre of the visible part
	private boolean full;                                      // video over the whole screen, Esc goes back
	private long fullNs;
	private boolean two;                                       // bottom buttons need two rows on a narrow screen
	private boolean dragVideo, panning, ctrl;
	private int dragBtn;
	private double panX, panY;

	public MainScreen() { super("Overscreen"); if (Mac.IS) macLauncher = Mac.launcher(); }

	private void setFull(boolean f) { full = f; fullNs = System.nanoTime(); }

	@Override protected void init() {
		widgets.clear(); playback.clear();
		int W = this.width, H = this.height;

		widgets.add(new Widget.Button("Захват окна", true, session::openWindowCapture).bounds(PAD, PAD, 112, BAR));
		widgets.add(new Widget.Button("Другое окно", false, session::nextWindow).bounds(PAD + 118, PAD, 112, BAR));
		widgets.add(new Widget.Button("На весь экран", false, () -> { if (session.isOpen()) setFull(true); }).bounds(PAD + 236, PAD, 124, BAR));
		if (W >= (Mac.IS ? 690 : 620)) widgets.add(new Widget.Button("Угол экрана", false, () -> Minecraft.getInstance().gui.setScreen(new WorldAdjustScreen(this))).hint("Крутить, наклонять и двигать экран в мире мышью. Клавиша U.").bounds(PAD + 366, PAD, 100, BAR));
		if (Mac.IS) widgets.add(new Widget.Button("Доступ macOS", !Mac.missing().isEmpty(), () -> macHelp = !macHelp)
			.hint("Как разрешить моду видеть окна и кликать в них").bounds(W - PAD - 96 - 6 - 100, PAD, 100, BAR));
		macButtons.clear();
		int pw = Math.min(W - PAD * 2, 480), px = (W - pw) / 2, py = PAD + BAR + 16 + 14 + 11 * 9 + 10, bw = (pw - 24 - 8) / 3;
		macButtons.add(new Widget.Button("«Запись экрана»", true, () -> Mac.openSettings("Privacy_ScreenCapture")).bounds(px + 12, py, bw, BAR));
		macButtons.add(new Widget.Button("«Универс. доступ»", true, () -> Mac.openSettings("Privacy_Accessibility")).bounds(px + 12 + bw + 4, py, bw, BAR));
		macButtons.add(new Widget.Button("Закрыть", false, () -> macHelp = false).bounds(px + 12 + (bw + 4) * 2, py, bw, BAR));
		widgets.add(new Widget.Button("Настройки", false, () -> Minecraft.getInstance().gui.setScreen(new SettingsScreen(this))).bounds(W - PAD - 96, PAD, 96, BAR));

		int gap = 4;
		int leftW = 40 + gap + 104 + gap + 40 + 10 + 30 + gap + 52 + gap + 30;
		int rightW = 130 + gap + 104 + gap + 88 + gap + 104;
		two = leftW + rightW + PAD * 2 + 12 > W;
		int rowR = H - PAD - BAR;                       // right group (output switches), always on the lowest row
		int rowL = two ? rowR - BAR - gap : rowR;       // left group (playback + zoom)

		int x = PAD;
		playback.add(new Widget.Button("-10", false, () -> session.seek(-10)).bounds(x, rowL, 40, BAR)); x += 40 + gap;
		playback.add(new Widget.Button("Пауза / Пуск", true, session::playPause).bounds(x, rowL, 104, BAR)); x += 104 + gap;
		playback.add(new Widget.Button("+10", false, () -> session.seek(10)).bounds(x, rowL, 40, BAR)); x += 40 + 10;
		playback.add(new Widget.Button("-", false, () -> zoomAt(vx + vw / 2, vy + vh / 2, zoom / 1.5)).bounds(x, rowL, 30, BAR)); x += 30 + gap;
		playback.add(new Widget.Button(() -> String.format(Locale.ROOT, "Лупа x%.1f", zoom), false, () -> { zoom = 1; cu = cv = 0.5; }).bounds(x, rowL, 52 + 10, BAR)); x += 62 + gap;
		playback.add(new Widget.Button("+", false, () -> zoomAt(vx + vw / 2, vy + vh / 2, zoom * 1.5)).bounds(x, rowL, 30, BAR));

		// output switches, right-aligned
		int rx = W - PAD;
		Widget pin = new Widget.Button(() -> Config.get().worldFollow ? "Закрепить экран" : "Отпустить экран", false, WorldPlayer::togglePin).bounds(rx - 130, rowR, 130, BAR);
		rx -= 130 + gap;
		Widget world = new Widget.Button(() -> Config.get().worldEnabled ? "В мире: вкл" : "В мире: выкл", false,
			() -> { Config c = Config.get(); c.worldEnabled = !c.worldEnabled; Config.save(); }).bounds(rx - 104, rowR, 104, BAR);
		rx -= 104 + gap;
		Widget hud = new Widget.Button(() -> Config.get().hudEnabled ? "HUD: вкл" : "HUD: выкл", false,
			() -> { Config c = Config.get(); c.hudEnabled = !c.hudEnabled; Config.save(); }).bounds(rx - 88, rowR, 88, BAR);
		rx -= 88 + gap;
		Widget show = new Widget.Button(() -> Share.get().broadcasting() ? "Показ: вкл" : "Показать всем", false, Share.get()::toggleBroadcast)
			.hint("«Демка в дискорде» в игре: игроки с модом смогут смотреть твой экран со звуком (клавиша V у них). Звук берётся системный — как в дискорде.").bounds(rx - 104, rowR, 104, BAR);
		widgets.add(show); widgets.add(hud); widgets.add(world); widgets.add(pin);
	}

	private void layout() {
		double aspect = session.hasFrame() ? session.backend().surface().aspect() : 16.0 / 9.0;
		double top = full ? 0 : PAD + BAR + 10;
		double bottom = full ? this.height : this.height - (PAD + BAR + 10) - (two ? BAR + 4 : 0);
		double availW = full ? this.width : this.width - PAD * 2, availH = bottom - top;
		vw = Math.min(availW, availH * aspect);
		vh = vw / aspect;
		vx = (this.width - vw) / 2; vy = top + Math.max(0, (availH - vh) / 2);

		zoom = Math.max(1, Math.min(8, zoom));
		double half = 0.5 / zoom;
		cu = Math.max(half, Math.min(1 - half, cu));
		cv = Math.max(half, Math.min(1 - half, cv));
		u0 = cu - half; u1 = cu + half; v0 = cv - half; v1 = cv + half;
	}

	/** Zooms so that the point of the picture under (x, y) stays under it. */
	private void zoomAt(double x, double y, double nz) {
		nz = Math.max(1, Math.min(8, nz));
		double fx = vw > 0 ? (x - vx) / vw : 0.5, fy = vh > 0 ? (y - vy) / vh : 0.5;
		double u = u0 + fx * (u1 - u0), v = v0 + fy * (v1 - v0);
		zoom = nz;
		double span = 1 / zoom;
		cu = u - fx * span + span / 2; cv = v - fy * span + span / 2;
	}

	private boolean inVideo(double x, double y) { return x >= vx && x < vx + vw && y >= vy && y < vy + vh; }
	private double nx(double x) { return u0 + (x - vx) / vw * (u1 - u0); }
	private double ny(double y) { return v0 + (y - vy) / vh * (v1 - v0); }

	@Override protected void draw(Gfx g, int mx, int my) {
		int W = this.width, H = this.height;
		g.fill(0, 0, W, H, Theme.bg());
		layout();

		if (!session.isOpen()) {
			g.panel((int) vx, (int) vy, (int) vw, (int) vh, Theme.PANEL, Config.get().rounded);
			center(g, "Открой браузер с видео (не сворачивай окно)", (int) (vy + vh / 2) - 14, Theme.TEXT);
			center(g, "и нажми «Захват окна»", (int) (vy + vh / 2) - 2, Theme.TEXT);
			center(g, "Картинку можно вывести на HUD или в мир: кнопки внизу", (int) (vy + vh / 2) + 18, Theme.MUTED);
		} else {
			Frames.draw(g, (int) Math.round(vx), (int) Math.round(vy), (int) Math.round(vw), (int) Math.round(vh), 1f);
			session.drawRegion(g, (int) Math.round(vx), (int) Math.round(vy), (int) Math.round(vw), (int) Math.round(vh),
				(float) u0, (float) v0, (float) u1, (float) v1, 1f);
		}
		if (Config.get().debugClicks && session.isOpen() && session.backend() != null) drawDebug(g);
		if (full) {
			if (System.nanoTime() - fullNs < 3_000_000_000L) {
				String s = "Esc или F11: выйти · Ctrl + колесо: приблизить";
				int tw = g.textWidth(s);
				g.fill(W / 2 - tw / 2 - 6, 6, W / 2 + tw / 2 + 6, 22, 0xA0000000);
				g.text(s, W / 2 - tw / 2, 11, Theme.TEXT);
			}
			return;
		}
		for (Widget w : widgets) w.render(g, mx, my);
		if (session.isOpen()) for (Widget w : playback) w.render(g, mx, my);
		if (macHelp) drawMacHelp(g, mx, my);
		if (!session.error().isEmpty()) g.text(session.error(), PAD, H - 10, Theme.WARN);
		else if (session.isOpen() && session.backend() != null && session.backend().slow()) {
			String m = "Браузер отдаёт кадр " + session.backend().captureMs() + " мс (это ~" + Math.max(1, 1000 / Math.max(1, session.backend().captureMs()))
				+ " fps). Видео идёт через оверлей: отключи в браузере аппаратные оверлеи (см. README), или нажми «Захват окна» ещё раз.";
			g.text(m, PAD, (int) (vy + vh) + 4, Theme.WARN);
		}
	}

	/** How to give the launcher the two macOS permissions (button "Доступ macOS"). */
	private void drawMacHelp(Gfx g, int mx, int my) {
		long now = System.nanoTime();
		if (now - macCheckNs > 1_000_000_000L) { macMissing = Mac.missing(); macCheckNs = now; }   // turns green right after the switch is flipped
		int W = this.width, pw = Math.min(W - PAD * 2, 480), px = (W - pw) / 2, py = PAD + BAR + 16;
		String app = macLauncher.isEmpty() ? "своему лаунчеру" : "приложению «" + macLauncher + "»";
		String[] l = {
			"macOS пускает к чужим окнам только с разрешения. Его выдают",
			"не Minecraft, а программе, которой ты запускаешь игру: своему",
			"лаунчеру (или Терминалу, если запускаешь из него).",
			"Сейчас игру запустил: " + (macLauncher.isEmpty() ? "не удалось определить" : "«" + macLauncher + "»"),
			"1. Открой «Запись экрана» и включи там " + app + ".",
			"   Нет в списке? Нажми + и выбери его в «Программах».",
			"2. То же в «Универсальном доступе» (клики и клавиши).",
			"3. Закрой лаунчер полностью (Cmd+Q) вместе с игрой и запусти снова.",
			macMissing.isEmpty() ? "Всё выдано, можно жать «Захват окна»" : "Не хватает: " + macMissing,
		};
		g.panel(px, py, pw, 14 + 11 * l.length + 10 + BAR + 10, Theme.PANEL, Config.get().rounded);
		g.text("Доступ для macOS", px + 12, py + 6, Theme.TEXT);
		for (int i = 0; i < l.length; i++)
			g.text(l[i], px + 12, py + 20 + 11 * i, i == l.length - 1 ? (macMissing.isEmpty() ? Theme.OK : Theme.WARN) : i == 3 ? Theme.TEXT : Theme.MUTED);
		for (Widget w : macButtons) w.render(g, mx, my);
	}

	/** Click diagnostics (Settings > Clicks): a cross where the last click was sent, and the numbers behind it. */
	private void drawDebug(Gfx g) {
		WindowCaptureBackend b = session.backend();
		double lu = b.lastNx(), lv = b.lastNy();
		if (lu >= 0 && lu >= u0 && lu <= u1 && lv >= v0 && lv <= v1) {
			int sx = (int) Math.round(vx + (lu - u0) / (u1 - u0) * vw), sy = (int) Math.round(vy + (lv - v0) / (v1 - v0) * vh);
			g.fill(sx - 7, sy - 1, sx + 8, sy + 2, 0xFFFF2D2D);
			g.fill(sx - 1, sy - 7, sx + 2, sy + 8, 0xFFFF2D2D);
		}
		String l1 = b.sizeInfo(), l2 = b.lastClick();
		int w = Math.max(g.textWidth(l1), g.textWidth(l2));
		int x = (int) vx + 4, y = (int) vy + 4;
		g.fill(x - 3, y - 3, x + w + 3, y + 22, 0xC0000000);
		g.text(l1, x, y, Theme.TEXT);
		g.text(l2, x, y + 11, l2.contains("МИМО") ? Theme.WARN : Theme.OK);
	}

	private void center(Gfx g, String s, int y, int col) { g.text(s, (int) (vx + (vw - g.textWidth(s)) / 2), y, col); }

	@Override protected void mouseDown(double x, double y, int button) {
		if (!full) for (Widget w : widgets) if (w.click(x, y, button)) return;
		if (macHelp && !full) { for (Widget w : macButtons) if (w.click(x, y, button)) return; return; }   // the panel covers the picture
		if (session.isOpen()) {
			if (!full) for (Widget w : playback) if (w.click(x, y, button)) return;
			if (inVideo(x, y)) {
				if (button == 1 && zoom > 1.001) { panning = true; panX = x; panY = y; return; }   // zoomed: right button drags the picture
				dragVideo = true; dragBtn = button;
				session.mouse(1, nx(x), ny(y), button);
			}
		}
	}
	@Override protected void mouseUp(double x, double y, int button) {
		for (Widget w : widgets) w.release();
		for (Widget w : macButtons) w.release();
		panning = false;
		if (dragVideo) { dragVideo = false; session.mouse(2, nx(x), ny(y), dragBtn); }
	}
	@Override protected void mouseDrag(double x, double y, int button) {
		if (panning) {
			cu -= (x - panX) / vw * (u1 - u0); cv -= (y - panY) / vh * (v1 - v0);
			panX = x; panY = y;
		} else if (dragVideo) session.mouse(0, nx(x), ny(y), dragBtn);
	}
	@Override protected void mouseHover(double x, double y) { if (session.isOpen() && inVideo(x, y)) session.mouse(0, nx(x), ny(y), 0); }

	@Override protected void scrolled(double x, double y, double dy) {
		if (!session.isOpen() || !inVideo(x, y)) return;
		if (ctrl) zoomAt(x, y, dy > 0 ? zoom * 1.25 : zoom / 1.25);
		else session.wheel(nx(x), ny(y), dy);
	}

	@Override protected boolean keyDown(int key, int mods) {
		if (key == SDLScancode.SDL_SCANCODE_LCTRL || key == SDLScancode.SDL_SCANCODE_RCTRL) ctrl = true;
		if (key == SDLScancode.SDL_SCANCODE_F11) { if (session.isOpen()) setFull(!full); return true; }
		if (full && key == SDLScancode.SDL_SCANCODE_ESCAPE) { full = false; return true; }   // Esc leaves full screen first
		if (session.isOpen() && key != SDLScancode.SDL_SCANCODE_ESCAPE) { session.key(lastKey, true); return true; }
		return false;   // Esc closes the screen
	}
	@Override protected void keyUp(int key, int mods) {
		if (key == SDLScancode.SDL_SCANCODE_LCTRL || key == SDLScancode.SDL_SCANCODE_RCTRL) ctrl = false;
		if (session.isOpen() && key != SDLScancode.SDL_SCANCODE_ESCAPE && key != SDLScancode.SDL_SCANCODE_F11) session.key(lastKey, false);
	}
	@Override protected void charTyped(int cp) { if (session.isOpen()) session.typed(lastChar); }
}
