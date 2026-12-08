package dev.chifir4ik.overscreen.web;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import dev.chifir4ik.overscreen.compat.Gfx;
import dev.chifir4ik.overscreen.config.Config;
import dev.chifir4ik.overscreen.play.VideoSurface;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Shows ANY already open window (Firefox, Chrome, Edge, a player...) inside the game.
 * Windows: PrintWindow(PW_RENDERFULLCONTENT), which works even when the window is behind Minecraft (but not when it is minimized).
 * macOS: CGWindowListCreateImage, same rules (see {@link Mac}). The window is still played/decoded by its own program, so codecs
 * and DRM are not an issue. Mouse and keyboard are forwarded to the window with PostMessage / CGEventPostToPid (best effort).
 */
public final class WindowCaptureBackend {
	public record Win(Pointer hwnd, String title, String cls, int w, int h, boolean browser) { }

	private final VideoSurface surface = new VideoSurface();
	private volatile Thread worker;
	private volatile boolean stop;
	private volatile Pointer target;
	private volatile String title = "", status = "Ищу окно браузера...";
	private volatile boolean hasFrame;
	private volatile int clientW = 1, clientH = 1;
	private int cycle;
	private volatile int captureMs;                       // how long one PrintWindow takes (smoothed)
	private volatile boolean clicking;                    // a real click is in progress: do not capture the window while it is hidden/blinking
	private volatile long usedNs = System.nanoTime();   // last time somebody drew the picture (capture sleeps when nobody does)

	public static boolean supported() { return Mac.IS || System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win"); }

	// ---------------------------------------------------------------- window list

	public static List<Win> listWindows() {
		if (Mac.IS) return Mac.listWindows();
		List<Win> out = new ArrayList<>();
		long me = ProcessHandle.current().pid();
		Win32.EnumProc proc = (hwnd, data) -> {
			try {
				if (!Win32.User32.I.IsWindowVisible(hwnd) || Win32.User32.I.IsIconic(hwnd)) return true;
				IntByReference pid = new IntByReference();
				Win32.User32.I.GetWindowThreadProcessId(hwnd, pid);
				if (pid.getValue() == me) return true;                       // not Minecraft itself
				char[] t = new char[256], c = new char[128];
				int tl = Win32.User32.I.GetWindowTextW(hwnd, t, t.length);
				int cl = Win32.User32.I.GetClassNameW(hwnd, c, c.length);
				if (tl <= 0) return true;
				String title = new String(t, 0, tl), cls = new String(c, 0, cl);
				if (cls.equals("ApplicationFrameWindow") || cls.equals("Windows.UI.Core.CoreWindow") || cls.equals("Progman") || cls.equals("Shell_TrayWnd")) return true;
				int[] r = new int[4];
				Win32.User32.I.GetClientRect(hwnd, r);
				if (r[2] < 320 || r[3] < 200) return true;
				boolean browser = cls.equals("MozillaWindowClass") || cls.equals("Chrome_WidgetWin_1");
				out.add(new Win(hwnd, title, cls, r[2], r[3], browser));
			} catch (Throwable ignored) { }
			return true;
		};
		Win32.User32.I.EnumWindows(proc, null);
		// browsers first (in z-order, i.e. the one used last comes first), then everything else
		List<Win> sorted = new ArrayList<>();
		for (Win w : out) if (w.browser()) sorted.add(w);
		for (Win w : out) if (!w.browser()) sorted.add(w);
		return sorted;
	}

	// ---------------------------------------------------------------- Backend

	public boolean ready() { return hasFrame; }
	public String status() { return status; }
	public String title() { return title; }
		
	/** "window:auto" picks the top-most browser window; "window:next" cycles through all candidate windows. */
	public void load(String what) {
		if (!supported()) { status = "Захват окна работает только в Windows и macOS"; return; }
		List<Win> l;
		try {
			if (Mac.IS) { String need = Mac.permissions(); if (!need.isEmpty()) { status = need; return; } }   // without them every title is empty
			l = listWindows();
		} catch (Throwable t) { status = "Ошибка JNA: " + t; return; }
		if (l.isEmpty()) { status = "Нет подходящих окон: открой браузер (не сворачивай)"; return; }
		Win pick;
		if ("window:next".equals(what)) { cycle = (cycle + 1) % l.size(); pick = l.get(cycle); }
		else { cycle = 0; pick = l.get(0); }
		startCapture(pick);
	}

	/** Тот же самый сайт/браузер открыли заново? Ищем окно по процессу или заголовку. */
	private Pointer reacquire() {
		try {
			Win best = null; int bestScore = 0;
			for (Win w : listWindows()) {
				int score = 0;
				if (targetPid != 0 && pidOf(w.hwnd()) == targetPid) score += 4;
				if (w.title().equals(title)) score += 3;
				if (score > bestScore) { bestScore = score; best = w; }
			}
			return bestScore >= 3 ? best.hwnd() : null;
		} catch (Throwable t) {
			return null;
		}
	}

	private long pidOf(Pointer hwnd) {
		IntByReference pid = new IntByReference();
		Win32.User32.I.GetWindowThreadProcessId(hwnd, pid);
		return pid.getValue() & 0xFFFFFFFFL;
	}

	private void notePid() { Pointer h = target; targetPid = h == null ? 0 : pidOf(h); }

	/** pid процесса захваченного окна (0 = нет) — для звука «как в дискорде». */
	public long capturedPid() {
		if (Mac.IS) return macPid;
		Pointer hwnd = target;
		if (hwnd == null) return 0;
		IntByReference pid = new IntByReference();
		Win32.User32.I.GetWindowThreadProcessId(hwnd, pid);
		return pid.getValue() & 0xFFFFFFFFL;
	}

	private void startCapture(Win w) {
		stopWorker();
		target = w.hwnd(); title = w.title(); hasFrame = false; stop = false; touch();
		if (!Mac.IS) notePid();
		status = "Захват: " + shorten(w.title());
		if (Mac.IS) {
			Mac.Info i = Mac.info(macId());
			macPid = i == null ? 0 : i.pid();
		}
		Thread t = new Thread(Mac.IS ? this::runMac : this::run, "overscreen-wincap");
		t.setDaemon(true);
		worker = t;
		t.start();
	}

	public void next() { load("window:next"); }

	private static String shorten(String s) { return s.length() > 60 ? s.substring(0, 57) + "..." : s; }

	/** Called by every renderer that shows the picture; keeps the capture loop awake. */
	public void touch() { usedNs = System.nanoTime(); }
	public VideoSurface surface() { return surface; }

	public void draw(Gfx g, int x, int y, int w, int h, float u0, float v0, float u1, float v1, float alpha) {
		touch();
		GpuTextureView v = hasFrame ? surface.view() : null;
		if (v != null) { g.blit(v, x, y, w, h, u0, v0, u1, v1, alpha); return; }
		g.fill(x, y, x + w, y + h, 0xFF0B0B10);
		String s = status.isEmpty() ? "Загрузка..." : status;
		g.text(s, x + (w - g.textWidth(s)) / 2, y + h / 2 - 4, 0xFF8A8AA0);
	}

	public void close() { stopWorker(); surface.clear(); hasFrame = false; }
	public void shutdown() { close(); io.shutdownNow(); }

	private void stopWorker() {
		stop = true;
		Thread t = worker;
		if (t != null) { t.interrupt(); try { t.join(1500); } catch (InterruptedException ignored) { } }
		worker = null;
	}

	// ---------------------------------------------------------------- capture loop

	private void run() {
		Win32.perMonitorThread();
		Win32.User32 u = Win32.User32.I;
		Win32.Gdi32 gdi = Win32.Gdi32.I;
		Pointer hwnd = target;
		Pointer screenDc = u.GetDC(null);
		Pointer memDc = gdi.CreateCompatibleDC(screenDc);
		Pointer dib = null, oldBmp = null, bits = null;
		int dibW = 0, dibH = 0;
		int[] ints = new int[0];
		int slowStreak = 0; boolean resetDone = false; double avgMs = 0;
		try {
			while (!stop) {
				long t0 = System.nanoTime();
				if (t0 - usedNs > 1_500_000_000L) { Thread.sleep(100); continue; }
				if (clicking) { Thread.sleep(20); continue; }   // nothing shows the picture: do not burn CPU
				if (!u.IsWindow(hwnd)) {
					status = "Окно закрыто, ищу его заново..."; hasFrame = false; Thread.sleep(700);
					Pointer again = reacquire();
					if (again != null) { hwnd = again; target = again; notePid(); status = "Снова захвачено: " + shorten(title); }
					continue;
				}
				if (u.IsIconic(hwnd)) { status = "Окно свёрнуто: разверни его (можно под Minecraft)"; Thread.sleep(250); continue; }

				int[] wr = new int[4], cr = new int[4], pt = {0, 0};
				u.GetWindowRect(hwnd, wr);
				u.GetClientRect(hwnd, cr);
				u.ClientToScreen(hwnd, pt);
				int ww = wr[2] - wr[0], wh = wr[3] - wr[1], cw = cr[2], ch = cr[3];
				int offX = pt[0] - wr[0], offY = pt[1] - wr[1];
				if (ww <= 0 || wh <= 0 || cw <= 0 || ch <= 0) { Thread.sleep(100); continue; }
				clientW = cw; clientH = ch;

				if (dib == null || dibW != ww || dibH != wh) {
					if (dib != null) { gdi.SelectObject(memDc, oldBmp); gdi.DeleteObject(dib); }
					Win32.BitmapInfoHeader bi = new Win32.BitmapInfoHeader();
					bi.biWidth = ww; bi.biHeight = -wh;                    // top-down
					PointerByReference pp = new PointerByReference();
					dib = gdi.CreateDIBSection(screenDc, bi, 0, pp, null, 0);
					bits = pp.getValue();
					oldBmp = gdi.SelectObject(memDc, dib);
					dibW = ww; dibH = wh;
					ints = new int[ww * wh];
				}
				long p0 = System.nanoTime();
				boolean printed = u.PrintWindow(hwnd, memDc, 2);                       // 2 = PW_RENDERFULLCONTENT
				double pms = (System.nanoTime() - p0) / 1.0e6;
				avgMs = avgMs == 0 ? pms : avgMs * 0.8 + pms * 0.2;
				captureMs = (int) avgMs;
				if (avgMs > 300) {
					if (++slowStreak == 12 && !resetDone) { resetDone = true; dibW = 0; Thread.sleep(250); continue; }   // one clean restart of the capture surface
				} else { slowStreak = 0; if (avgMs < 150) resetDone = false; }
				if (!printed) { Thread.sleep(50); continue; }
				bits.read(0, ints, 0, ints.length);
				publish(ints, ww, offX, offY, cw, ch);

				long fpsMs = 1000L / Math.max(5, Math.min(60, Config.get().fps));
				long spent = (System.nanoTime() - t0) / 1_000_000;
				if (spent < fpsMs) Thread.sleep(fpsMs - spent);
			}
		} catch (InterruptedException ignored) {
		} catch (Throwable t) {
			status = "Ошибка захвата: " + t.getClass().getSimpleName() + " " + t.getMessage();
			System.out.println("[Overscreen/wincap] " + t);
		} finally {
			try { if (dib != null) { gdi.SelectObject(memDc, oldBmp); gdi.DeleteObject(dib); } gdi.DeleteDC(memDc); u.ReleaseDC(null, screenDc); } catch (Throwable ignored) { }
		}
	}

	private int black;
	private int[] row = new int[0];

	/** BGRA pixels (0xAARRGGBB ints, stride = ints per row) of the client area at offX, offY -> the surface as RGBA. */
	private void publish(int[] ints, int stride, int offX, int offY, int cw, int ch) {
		int step = Math.max(1, (int) Math.ceil(cw / 1920.0));                  // keep textures <= ~1920 wide
		int ow = cw / step, oh = ch / step;
		byte[] out = surface.takeSpare(ow * oh * 4);                           // reuse the buffer the renderer is done with
		if (out == null) out = new byte[ow * oh * 4];
		if (row.length != ow) row = new int[ow];
		java.nio.IntBuffer ob = java.nio.ByteBuffer.wrap(out).order(java.nio.ByteOrder.LITTLE_ENDIAN).asIntBuffer();
		boolean any = false;
		for (int y = 0; y < oh; y++) {
			int src = (offY + y * step) * stride + offX;
			for (int x = 0; x < ow; x++, src += step) {
				int px = ints[src];                                            // BGRA in memory = 0xAARRGGBB, wanted RGBA = 0xAABBGGRR
				row[x] = (px & 0xFF00FF00) | ((px >> 16) & 0xFF) | ((px & 0xFF) << 16) | 0xFF000000;
				if ((px & 0xFFFFFF) != 0) any = true;
			}
			ob.put(row, 0, ow);
		}
		surface.offerOwned(out, ow, oh);
		dev.chifir4ik.overscreen.share.Share.get().onLocalFrame(out, ow, oh);
		if (!hasFrame) hasFrame = true;
		if (!any) { if (++black == 60) status = "Чёрный кадр: окно перекрыто/DRM? попробуй другое окно"; } else black = 0;
	}

	// ---------------------------------------------------------------- macOS capture loop

	private volatile int macPid;
	private volatile long targetPid;
	private int macId() { Pointer t = target; return t == null ? 0 : (int) Pointer.nativeValue(t); }

	private void runMac() {
		int id = macId();
		int[] ints = new int[0], size = new int[3];
		double avgMs = 0;
		try {
			while (!stop) {
				long t0 = System.nanoTime();
				if (t0 - usedNs > 1_500_000_000L) { Thread.sleep(100); continue; }   // nothing shows the picture: do not burn CPU
				if (clicking) { Thread.sleep(20); continue; }
				Mac.Info i = Mac.info(id);
				if (i == null) { status = "Окно закрыто"; hasFrame = false; Thread.sleep(300); continue; }
				if (!i.onscreen()) { status = "Окно свёрнуто или на другом столе: верни его (можно под Minecraft)"; Thread.sleep(250); continue; }
				clientW = Math.max(1, (int) i.w()); clientH = Math.max(1, (int) i.h());   // points: what clicks use
				int[] got = Mac.capture(id, ints, size);
				avgMs = avgMs == 0 ? (System.nanoTime() - t0) / 1.0e6 : avgMs * 0.8 + (System.nanoTime() - t0) / 1.0e6 * 0.2;
				captureMs = (int) avgMs;
				if (got == null) { Thread.sleep(50); continue; }
				ints = got;
				publish(ints, size[2], 0, 0, size[0], size[1]);

				long fpsMs = 1000L / Math.max(5, Math.min(60, Config.get().fps));
				long spent = (System.nanoTime() - t0) / 1_000_000;
				if (spent < fpsMs) Thread.sleep(fpsMs - spent);
			}
		} catch (InterruptedException ignored) {
		} catch (Throwable t) {
			status = "Ошибка захвата: " + t.getClass().getSimpleName() + " " + t.getMessage();
			System.out.println("[Overscreen/wincap] " + t);
		}
	}

	/** Picture position -> global screen point of the captured Mac window. */
	private double[] macPoint(double nx, double ny) {
		Mac.Info i = Mac.info(macId());
		return i == null ? null : new double[] { i.x() + bx(nx), i.y() + by(ny) };
	}

	private void macReal(double nx1, double ny1, double nx2, double ny2, int button, int lines) {
		double[] a = macPoint(nx1, ny1), b = macPoint(nx2, ny2);
		if (a == null || b == null || macPid == 0) return;
		clicking = true;
		Boolean oldPause = pauseOnLostFocus(null);
		pauseOnLostFocus(Boolean.FALSE);                                    // the game must not open its pause menu because focus left for a moment
		try {
			boolean ok = Mac.realInput(macId(), macPid, a[0], a[1], b[0], b[1], button, lines);
			lastClick = "настоящий " + (lines != 0 ? "скролл" : "клик") + ": экран " + (int) a[0] + "," + (int) a[1] + " · "
				+ (ok ? "попал в окно" : "МИМО: сверху окно другой программы, клик не отправлен");
		} catch (InterruptedException ignored) {
		} finally {
			if (oldPause != null) pauseOnLostFocus(oldPause);
			clicking = false;
		}
	}

	private void macMouse(int type, double nx, double ny, int button) {
		boolean real = Config.get().clickMode == Config.CLICK_REAL;
		if (type == 1) {
			lastNx = nx; lastNy = ny;
			pressed = true; downNx = nx; downNy = ny; downButton = button;
		} else if (type == 2 && pressed) {
			pressed = false;
			if (real) macReal(downNx, downNy, nx, ny, downButton, 0);
			else {
				double[] p = macPoint(nx, ny);
				if (p != null) Mac.postClick(macPid, p[0], p[1], button);
				lastClick = "фоновый клик (браузеры на Mac его обычно не принимают)";
			}
		}                                                                   // moves: Mac windows ignore a posted hover anyway
	}

	// ---------------------------------------------------------------- input
	// Everything that talks to Win32 input runs on ONE dedicated thread: the render thread never blocks, events keep their
	// order, and that thread is per-monitor DPI aware so the pixel coordinates it sends match the browser's.

	private final ThreadPoolExecutor io = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(),
		r -> { Thread t = new Thread(() -> { Win32.perMonitorThread(); r.run(); }, "overscreen-input"); t.setDaemon(true); return t; });

	private void post(Runnable r) { try { io.execute(r); } catch (Throwable ignored) { } }

	private record Hit(Pointer hwnd, int x, int y) { }

	/** Picture position (0..1) -> pixel of the browser's client area, with the user's calibration shift. */
	private int bx(double nx) { return (int) Math.max(0, Math.min(clientW - 1, Math.floor(nx * clientW + Config.get().clickOffsetX))); }
	private int by(double ny) { return (int) Math.max(0, Math.min(clientH - 1, Math.floor(ny * clientH + Config.get().clickOffsetY))); }

	// ---- diagnostics (shown in the window when "debug clicks" is on)
	private volatile double lastNx = -1, lastNy = -1;
	private volatile String lastClick = "кликов ещё не было";

	public double lastNx() { return lastNx; }
	public double lastNy() { return lastNy; }
	public String lastClick() { return lastClick; }

	/** Milliseconds one captured frame takes; above ~300 the picture runs at a few fps. */
	public int captureMs() { return captureMs; }
	public boolean slow() { return hasFrame && captureMs > 300; }

	public String sizeInfo() {
		int dpi = 0;
		try { if (target != null) dpi = Win32.User32.I.GetDpiForWindow(target); } catch (Throwable ignored) { }
		return "клиент " + clientW + "x" + clientH + " · кадр " + surface.width() + "x" + surface.height() + " · DPI " + dpi
			+ " · захват " + captureMs + " мс · сдвиг " + Config.get().clickOffsetX + "," + Config.get().clickOffsetY;
	}

	private static String className(Pointer h) {
		try {
			char[] c = new char[128];
			int n = Win32.User32.I.GetClassNameW(h, c, c.length);
			return n > 0 ? new String(c, 0, n) : "?";
		} catch (Throwable t) { return "?"; }
	}

	/** True if the top-most window at this screen point belongs to the captured window (nothing covers it). */
	private static boolean overTarget(Pointer top, int[] sp) {
		try {
			Win32.User32 u = Win32.User32.I;
			Pointer w = u.WindowFromPoint((sp[0] & 0xFFFFFFFFL) | ((long) sp[1] << 32));
			if (w == null) return false;
			Pointer root = u.GetAncestor(w, 2);
			return root != null && Pointer.nativeValue(root) == Pointer.nativeValue(top);
		} catch (Throwable t) { return true; }
	}

	/** Finds the deepest child window under a point of the client area (browsers render in a child window). */
	private Hit hit(double nx, double ny) {
		Pointer h = target;
		if (h == null) return null;
		int x = bx(nx), y = by(ny);
		Win32.User32 u = Win32.User32.I;
		for (int i = 0; i < 8; i++) {
			long pt = (x & 0xFFFFFFFFL) | ((long) y << 32);
			Pointer c = u.ChildWindowFromPointEx(h, pt, 0x3);   // skip invisible + disabled
			if (c == null || Pointer.nativeValue(c) == Pointer.nativeValue(h)) break;
			int[] p = {x, y};
			u.MapWindowPoints(h, c, p, 1);
			x = p[0]; y = p[1]; h = c;
		}
		return new Hit(h, x, y);
	}

	private static long xy(int x, int y) { return ((long) (y & 0xFFFF) << 16) | (x & 0xFFFF); }

	// ---- mouse. type: 0 = move / drag, 1 = press, 2 = release. button: Minecraft numbering, 0 left, 1 right, 2 middle.

	private int buttons;                       // buttons held (background mode)
	private boolean pressed;                   // a press waits for its release (real-click mode)
	private double downNx, downNy;
	private int downButton;
	private double wheelAcc;

	public void mouse(int type, double nx, double ny, int button) {
		if (type == 0 && io.getQueue().size() > 6) return;      // drop move spam while a click is being performed
		post(() -> mouseNow(type, nx, ny, button));
	}

	private void mouseNow(int type, double nx, double ny, int button) {
		if (Mac.IS) { macMouse(type, nx, ny, button); return; }
		Hit h = hit(nx, ny); if (h == null) return;
		int down, up, mask;
		switch (button) {
			case 1 -> { down = 0x204; up = 0x205; mask = 0x2; }      // right:  WM_RBUTTONDOWN / UP, MK_RBUTTON
			case 2 -> { down = 0x207; up = 0x208; mask = 0x10; }     // middle: WM_MBUTTONDOWN / UP, MK_MBUTTON
			default -> { down = 0x201; up = 0x202; mask = 0x1; }     // left
		}
		boolean real = Config.get().clickMode == Config.CLICK_REAL;
		Win32.User32 u = Win32.User32.I;
		switch (type) {
			case 1 -> {
				lastNx = nx; lastNy = ny;
				lastClick = "нажатие: пиксель " + h.x() + "," + h.y() + " в " + className(h.hwnd()) + (real ? " (настоящий клик)" : " (фоновый)");
				u.PostMessageW(h.hwnd(), 0x200, 0, xy(h.x(), h.y()));                  // hover first, so the page knows where the pointer is
				if (real) { pressed = true; downNx = nx; downNy = ny; downButton = button; }
				else { buttons |= mask; u.PostMessageW(h.hwnd(), down, buttons, xy(h.x(), h.y())); }
			}
			case 2 -> {
				if (real) { if (pressed) { pressed = false; realClick(downNx, downNy, nx, ny, downButton); } }
				else { u.PostMessageW(h.hwnd(), up, buttons, xy(h.x(), h.y())); buttons &= ~mask; }
			}
			default -> u.PostMessageW(h.hwnd(), 0x200, real ? 0 : buttons, xy(h.x(), h.y()));
		}
	}

	/**
	 * A REAL click. Browsers (Chrome, Edge, Firefox) increasingly ignore mouse messages that were only posted to their window,
	 * so for a click the browser is brought to the front for a blink, the system cursor clicks on the spot, and the cursor and the
	 * focus go straight back to Minecraft. If the pointer moved between press and release, it is done as a quick drag.
	 */
	private void realClick(double nx1, double ny1, double nx2, double ny2, int button) {
		Win32.User32 u = Win32.User32.I;
		Pointer top = target;
		if (top == null || !u.IsWindow(top) || u.IsIconic(top)) return;
		clicking = true;
		Pointer game = u.GetForegroundWindow();
		boolean hid = false;
		long exOld = 0;
		if (Config.get().hideClickFlash) {                                   // nearly invisible (but still clickable) while it blinks to the front
			try {
				exOld = u.GetWindowLongPtrW(top, -20);
				u.SetWindowLongPtrW(top, -20, exOld | 0x80000L);            // WS_EX_LAYERED
				u.SetLayeredWindowAttributes(top, 0, (byte) 1, 2);          // LWA_ALPHA, alpha 1/255
				hid = true;
			} catch (Throwable ignored) { }
		}
		Boolean oldPause = pauseOnLostFocus(null);
		pauseOnLostFocus(Boolean.FALSE);                                    // the game must not open its pause menu because focus left for a moment
		int[] old = new int[2]; u.GetCursorPos(old);
		int[] a = { bx(nx1), by(ny1) };
		int[] b = { bx(nx2), by(ny2) };
		u.ClientToScreen(top, a); u.ClientToScreen(top, b);
		boolean drag = Math.abs(b[0] - a[0]) + Math.abs(b[1] - a[1]) > 6;
		int dn = button == 1 ? 0x8 : button == 2 ? 0x20 : 0x2, upf = button == 1 ? 0x10 : button == 2 ? 0x40 : 0x4;   // MOUSEEVENTF_*
		try {
			foreground(top);
			Thread.sleep(60);
			u.SetCursorPos(a[0], a[1]);
			Thread.sleep(25);
			if (!overTarget(top, a)) {                                   // something still covers the browser: bring it forward once more
				foreground(top);
				Thread.sleep(90);
				u.SetCursorPos(a[0], a[1]);
				Thread.sleep(25);
			}
			boolean ok = overTarget(top, a);
			lastClick = "настоящий клик: экран " + a[0] + "," + a[1] + " · " + (ok ? "попал в браузер" : "МИМО: сверху окно другой программы");
			u.mouse_event(dn, 0, 0, 0, null);
			Thread.sleep(40);
			if (drag) for (int i = 1; i <= 6; i++) { u.SetCursorPos(a[0] + (b[0] - a[0]) * i / 6, a[1] + (b[1] - a[1]) * i / 6); Thread.sleep(12); }
			u.mouse_event(upf, 0, 0, 0, null);
			Thread.sleep(30);
		} catch (InterruptedException ignored) {
		} finally {
			u.SetCursorPos(old[0], old[1]);
			if (game != null) foreground(game);
			if (hid) {
				try {
					Thread.sleep(40);                                       // the game is in front again: now the browser may become visible
					u.SetLayeredWindowAttributes(top, 0, (byte) 255, 2);
					u.SetWindowLongPtrW(top, -20, exOld);
				} catch (Throwable ignored) { }
			}
			if (oldPause != null) pauseOnLostFocus(oldPause);
			clicking = false;
		}
	}

	/** Reads (arg null) or sets Options.pauseOnLostFocus by name; returns the old value, null if the option is not found. */
	private static Boolean pauseOnLostFocus(Boolean set) {
		try {
			Object o = Minecraft.getInstance().options;
			java.lang.reflect.Field f = o.getClass().getField("pauseOnLostFocus");
			if (f.getType() != boolean.class) return null;
			boolean old = f.getBoolean(o);
			if (set != null) f.setBoolean(o, set);
			return old;
		} catch (Throwable t) { return null; }
	}

	/** Brings a window to the front even when another program's window is in front. */
	private static void foreground(Pointer h) {
		Win32.User32 u = Win32.User32.I;
		try {
			Pointer fg = u.GetForegroundWindow();
			int fgThread = fg == null ? 0 : u.GetWindowThreadProcessId(fg, null);
			int me = Win32.Kernel32.I.GetCurrentThreadId();
			boolean attached = fgThread != 0 && fgThread != me && u.AttachThreadInput(me, fgThread, true);
			u.BringWindowToTop(h);
			u.SetForegroundWindow(h);
			if (attached) u.AttachThreadInput(me, fgThread, false);
			Pointer now = u.GetForegroundWindow();
			if (now == null || Pointer.nativeValue(now) != Pointer.nativeValue(h)) u.SwitchToThisWindow(h, true);
		} catch (Throwable ignored) { }
	}

	/**
	 * Mouse wheel. Browsers ignore a posted WM_MOUSEWHEEL when the pointer is not really over them (Minecraft covers them),
	 * so the default sends arrow keys; the other two modes are alternatives selectable in the settings.
	 */
	public void wheel(double nx, double ny, double delta) {
		if (Config.get().scrollMode == Config.SCROLL_REAL) {              // notches that arrive close together share ONE blink
			synchronized (wheelLock) {
				wheelPend += delta; wheelNx = nx; wheelNy = ny;
				if (wheelQueued) return;
				wheelQueued = true;
			}
			post(this::realWheel);
			return;
		}
		post(() -> wheelNow(nx, ny, delta));
	}

	private final Object wheelLock = new Object();
	private double wheelPend, wheelNx, wheelNy;
	private boolean wheelQueued;

	/** Nearly invisible (but still clickable) window; returns the old extended style, or Long.MIN_VALUE if it did not work. */
	private static long hideWindow(Pointer top) {
		try {
			Win32.User32 u = Win32.User32.I;
			long ex = u.GetWindowLongPtrW(top, -20);
			u.SetWindowLongPtrW(top, -20, ex | 0x80000L);                 // WS_EX_LAYERED
			u.SetLayeredWindowAttributes(top, 0, (byte) 1, 2);            // LWA_ALPHA, 1/255
			return ex;
		} catch (Throwable t) { return Long.MIN_VALUE; }
	}

	private static void showWindow(Pointer top, long ex) {
		if (ex == Long.MIN_VALUE) return;
		try {
			Win32.User32 u = Win32.User32.I;
			u.SetLayeredWindowAttributes(top, 0, (byte) 255, 2);
			u.SetWindowLongPtrW(top, -20, ex);
		} catch (Throwable ignored) { }
	}

	/**
	 * The REAL wheel. Chromium sends every wheel event to the window under the real cursor, so a posted wheel message does nothing
	 * while Minecraft is on top. So: the browser is lifted above the game WITHOUT taking focus (SWP_NOACTIVATE) and made invisible,
	 * the cursor jumps onto it, the wheel turns, and everything goes back (browser behind the game, cursor where it was).
	 */
	private void realWheel() {
		double d; double nx, ny;
		synchronized (wheelLock) { d = wheelPend; wheelPend = 0; nx = wheelNx; ny = wheelNy; wheelQueued = false; }
		if (Math.abs(d) < 1e-6) return;
		if (Mac.IS) {
			int lines = (int) Math.round(d * 3 * Config.get().scrollSpeed / 5.0);   // same amount as below: 120 = one notch = 3 lines
			macReal(nx, ny, nx, ny, 0, lines == 0 ? (d > 0 ? 1 : -1) : lines);
			return;
		}
		Win32.User32 u = Win32.User32.I;
		Pointer top = target;
		if (top == null || !u.IsWindow(top) || u.IsIconic(top)) return;
		clicking = true;
		Pointer game = u.GetForegroundWindow();
		int[] old = new int[2]; u.GetCursorPos(old);
		int[] a = { bx(nx), by(ny) };
		u.ClientToScreen(top, a);
		long ex = Config.get().hideClickFlash ? hideWindow(top) : Long.MIN_VALUE;
		try {
			u.SetWindowPos(top, Pointer.createConstant(-1L), 0, 0, 0, 0, 0x13);         // HWND_TOPMOST, no move / size / activate
			Thread.sleep(35);
			u.SetCursorPos(a[0], a[1]);
			Thread.sleep(15);
			int total = (int) Math.round(d * 120 * Config.get().scrollSpeed / 5.0);
			if (total == 0) total = d > 0 ? 1 : -1;
			while (total != 0) {
				int st = Math.max(-120, Math.min(120, total));
				u.mouse_event(0x800, 0, 0, st, null);                                    // MOUSEEVENTF_WHEEL
				total -= st;
				Thread.sleep(8);
			}
			Thread.sleep(20);
		} catch (InterruptedException ignored) {
		} finally {
			u.SetCursorPos(old[0], old[1]);
			try {
				u.SetWindowPos(top, Pointer.createConstant(-2L), 0, 0, 0, 0, 0x13);     // HWND_NOTOPMOST
				if (game != null) u.SetWindowPos(top, game, 0, 0, 0, 0, 0x13);          // right behind the game again
			} catch (Throwable ignored) { }
			try { Thread.sleep(30); } catch (InterruptedException ignored) { }
			showWindow(top, ex);
			clicking = false;
		}
	}

	private void wheelNow(double nx, double ny, double delta) {
		Hit h = Mac.IS ? null : hit(nx, ny); if (h == null && !Mac.IS) return;
		Win32.User32 u = Mac.IS ? null : Win32.User32.I;
		switch (Mac.IS ? Config.SCROLL_KEYS : Config.get().scrollMode) {      // Mac: no wheel/scrollbar messages, arrow keys work in background
			case Config.SCROLL_WHEEL_MSG -> {
				u.PostMessageW(h.hwnd(), 0x200, 0, xy(h.x(), h.y()));
				int[] sp = {bx(nx), by(ny)};
				u.ClientToScreen(target, sp);
				long wParam = ((long) ((int) Math.round(delta * 120 * Config.get().scrollSpeed / 3.0) & 0xFFFF)) << 16;
				u.PostMessageW(h.hwnd(), 0x20A, wParam, xy(sp[0], sp[1]));       // WM_MOUSEWHEEL, screen coordinates
			}
			case Config.SCROLL_BAR_MSG -> {
				wheelAcc += delta * Config.get().scrollSpeed;
				int n = (int) wheelAcc; wheelAcc -= n;
				for (int i = 0; i < Math.abs(n); i++) u.PostMessageW(h.hwnd(), 0x115, n > 0 ? 0 : 1, 0);   // WM_VSCROLL: SB_LINEUP / SB_LINEDOWN
			}
			default -> {
				wheelAcc += delta * Config.get().scrollSpeed;                    // key presses per notch
				int n = (int) wheelAcc; wheelAcc -= n;
				for (int i = 0; i < Math.abs(n); i++) { int vk = n > 0 ? 38 : 40; postKey(vk, true); postKey(vk, false); }
			}
		}
	}

	// ---- keyboard

	public void key(KeyEvent e, boolean down) {
		int vk = vk(e.key());
		if (Mac.IS && Mac.textKey(vk)) return;                             // Mac: their text comes through typed(), whatever the layout
		post(() -> postKey(vk, down));
	}

	public void typed(CharacterEvent e) {
		int cp = e.codepoint();
		if (cp > 0xFFFF) return;
		if (Mac.IS) { if (cp >= 32) post(() -> Mac.text(macPid, (char) cp)); return; }
		post(() -> { if (target != null) Win32.User32.I.PostMessageW(deepFocus(), 0x102, cp, 1); });
	}

	private Pointer deepFocus() { Hit h = hit(0.5, 0.5); return h == null ? target : h.hwnd(); }

	private void postKey(int vk, boolean down) {
		if (vk <= 0 || target == null) return;
		if (Mac.IS) { Mac.key(macPid, vk, down); return; }
		boolean ext = vk >= 33 && vk <= 40 || vk == 46;
		long lp = 1L | (ext ? 1L << 24 : 0) | (down ? 0 : (1L << 30) | (1L << 31));
		Win32.User32.I.PostMessageW(deepFocus(), down ? 0x100 : 0x101, vk, lp);
	}

	/** SDL scancode -> Windows virtual key (0 = unknown). */
	private static int vk(int sc) {
		if (sc >= 4 && sc <= 29) return 'A' + sc - 4;
		if (sc >= 30 && sc <= 38) return '1' + sc - 30;
		if (sc == 39) return '0';
		if (sc >= 58 && sc <= 69) return 112 + sc - 58;
		return switch (sc) { case 40 -> 13; case 41 -> 27; case 42 -> 8; case 43 -> 9; case 44 -> 32; case 74 -> 36; case 75 -> 33; case 76 -> 46;
			case 77 -> 35; case 78 -> 34; case 79 -> 39; case 80 -> 37; case 81 -> 40; case 82 -> 38; default -> 0; };
	}

	// ---------------------------------------------------------------- playback controls (keyboard shortcuts of the player)

	public void togglePause() { post(() -> { postKey(32, true); postKey(32, false); }); }
	public void seekBy(int seconds) {
		int key = seconds < 0 ? 37 : 39;
		int n = Math.max(1, Math.abs(seconds) / 5);
		post(() -> { for (int i = 0; i < n; i++) { postKey(key, true); postKey(key, false); } });
	}
}
