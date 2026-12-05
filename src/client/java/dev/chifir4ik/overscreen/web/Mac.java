package dev.chifir4ik.overscreen.web;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Hand-written minimal macOS bindings (CoreGraphics, CoreFoundation, Accessibility; JNA core only) and the helpers
 * WindowCaptureBackend uses on a Mac. Needs two permissions for the app that started Minecraft (the launcher):
 * "Screen Recording" (to see other windows) and "Accessibility" (to send keys and clicks).
 */
public final class Mac {
	private Mac() { }

	public static final boolean IS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");

	@Structure.FieldOrder({"x", "y"})
	public static class Point extends Structure {
		public double x, y;
		public static class ByValue extends Point implements Structure.ByValue {
			public ByValue() { }
			public ByValue(double x, double y) { this.x = x; this.y = y; }
		}
	}

	@Structure.FieldOrder({"x", "y", "w", "h"})
	public static class Rect extends Structure {
		public double x, y, w, h;
		public static class ByValue extends Rect implements Structure.ByValue { }
	}

	interface CG extends Library {
		CG I = Native.load("CoreGraphics", CG.class);
		Pointer CGWindowListCopyWindowInfo(int option, int relativeTo);
		// ponytail: deprecated since macOS 14 but still works (checked on 26.5); ScreenCaptureKit needs ObjC blocks, switch when Apple removes it
		Pointer CGWindowListCreateImage(Rect.ByValue r, int listOption, int windowId, int imageOption);
		boolean CGRectMakeWithDictionaryRepresentation(Pointer dict, Rect out);
		long CGImageGetWidth(Pointer img);
		long CGImageGetHeight(Pointer img);
		long CGImageGetBytesPerRow(Pointer img);
		Pointer CGImageGetDataProvider(Pointer img);
		Pointer CGDataProviderCopyData(Pointer provider);
		boolean CGPreflightScreenCaptureAccess();
		boolean CGRequestScreenCaptureAccess();

		Pointer CGEventCreate(Pointer source);
		Point.ByValue CGEventGetLocation(Pointer e);
		Pointer CGEventCreateKeyboardEvent(Pointer source, short keycode, boolean down);
		void CGEventKeyboardSetUnicodeString(Pointer e, long length, char[] s);
		Pointer CGEventCreateMouseEvent(Pointer source, int type, Point.ByValue at, int button);
		Pointer CGEventCreateScrollWheelEvent2(Pointer source, int units, int wheelCount, int w1, int w2, int w3);
		void CGEventSetIntegerValueField(Pointer e, int field, long value);
		void CGEventPostToPid(int pid, Pointer e);
		void CGEventPost(int tap, Pointer e);
		int CGWarpMouseCursorPosition(Point.ByValue at);
	}

	interface CF extends Library {
		CF I = Native.load("CoreFoundation", CF.class);
		long CFArrayGetCount(Pointer a);
		Pointer CFArrayGetValueAtIndex(Pointer a, long i);
		Pointer CFDictionaryGetValue(Pointer d, Pointer key);
		Pointer CFStringCreateWithCString(Pointer alloc, String s, int encoding);
		boolean CFStringGetCString(Pointer s, byte[] buf, long size, int encoding);
		boolean CFNumberGetValue(Pointer n, int type, long[] out);
		boolean CFBooleanGetValue(Pointer b);
		long CFDataGetLength(Pointer d);
		Pointer CFDataGetBytePtr(Pointer d);
		void CFRelease(Pointer p);
	}

	interface AX extends Library {
		AX I = Native.load("ApplicationServices", AX.class);
		boolean AXIsProcessTrusted();
		Pointer AXUIElementCreateApplication(int pid);
		int AXUIElementSetAttributeValue(Pointer element, Pointer attribute, Pointer value);
	}

	private static final int UTF8 = 0x08000100;
	// class init must not touch JNA off a Mac: MainScreen reads Mac.IS on every OS, and these fields live in the same <clinit>
	private static Pointer cfs(String s) { return IS ? CF.I.CFStringCreateWithCString(null, s, UTF8) : null; }   // kept for the whole run: constant keys
	private static final Pointer K_ID = cfs("kCGWindowNumber"), K_PID = cfs("kCGWindowOwnerPID"), K_OWNER = cfs("kCGWindowOwnerName"),
		K_NAME = cfs("kCGWindowName"), K_LAYER = cfs("kCGWindowLayer"), K_BOUNDS = cfs("kCGWindowBounds"), K_ONSCREEN = cfs("kCGWindowIsOnscreen"),
		K_FRONTMOST = cfs("AXFrontmost");
	private static final Pointer TRUE = IS ? NativeLibrary.getInstance("CoreFoundation").getGlobalVariableAddress("kCFBooleanTrue").getPointer(0) : null;

	private static String str(Pointer p) {
		if (p == null) return "";
		byte[] b = new byte[1024];
		return CF.I.CFStringGetCString(p, b, b.length, UTF8) ? Native.toString(b, "UTF-8") : "";
	}
	private static long num(Pointer p) { long[] o = new long[1]; if (p != null) CF.I.CFNumberGetValue(p, 4, o); return o[0]; }   // kCFNumberSInt64Type

	// ---------------------------------------------------------------- windows

	/** A normal (layer 0) window; x, y, w, h are global screen points, the same space mouse events use. */
	record Info(int id, int pid, String owner, String title, double x, double y, double w, double h, boolean onscreen) {
		boolean contains(double px, double py) { return px >= x && py >= y && px < x + w && py < y + h; }
	}

	private static List<Info> windows(int option, int relativeTo) {
		List<Info> out = new ArrayList<>();
		Pointer arr = CG.I.CGWindowListCopyWindowInfo(option, relativeTo);
		if (arr == null) return out;
		try {
			for (long i = 0, n = CF.I.CFArrayGetCount(arr); i < n; i++) {
				Pointer d = CF.I.CFArrayGetValueAtIndex(arr, i);
				if (num(CF.I.CFDictionaryGetValue(d, K_LAYER)) != 0) continue;
				Rect r = new Rect();
				CG.I.CGRectMakeWithDictionaryRepresentation(CF.I.CFDictionaryGetValue(d, K_BOUNDS), r);
				r.read();
				Pointer on = CF.I.CFDictionaryGetValue(d, K_ONSCREEN);
				out.add(new Info((int) num(CF.I.CFDictionaryGetValue(d, K_ID)), (int) num(CF.I.CFDictionaryGetValue(d, K_PID)),
					str(CF.I.CFDictionaryGetValue(d, K_OWNER)), str(CF.I.CFDictionaryGetValue(d, K_NAME)), r.x, r.y, r.w, r.h,
					on != null && CF.I.CFBooleanGetValue(on)));
			}
		} finally { CF.I.CFRelease(arr); }
		return out;
	}

	/** One window by id; null when it was closed. */
	static Info info(int id) {
		for (Info i : windows(8, id)) if (i.id() == id) return i;          // kCGWindowListOptionIncludingWindow
		return null;
	}

	private static final Set<String> BROWSERS = Set.of("Google Chrome", "Firefox", "Safari", "Microsoft Edge", "Arc", "Brave Browser",
		"Opera", "Yandex", "Chromium", "Vivaldi", "Zen", "Orion");

	/** Same rules as on Windows: visible, titled, big enough, not Minecraft; browsers first (front to back). */
	static List<WindowCaptureBackend.Win> listWindows() {
		long me = ProcessHandle.current().pid();
		List<WindowCaptureBackend.Win> browsers = new ArrayList<>(), rest = new ArrayList<>();
		for (Info i : windows(1 | 16, 0)) {                                // on screen only, no desktop; front to back
			if (i.pid() == me || i.title().isEmpty() || i.w() < 320 || i.h() < 200) continue;
			boolean b = BROWSERS.contains(i.owner());
			(b ? browsers : rest).add(new WindowCaptureBackend.Win(Pointer.createConstant(i.id()), i.title(), i.owner(), (int) i.w(), (int) i.h(), b));
		}
		browsers.addAll(rest);
		return browsers;
	}

	/** Front-most normal window under a screen point, 0 if none. */
	static int topAt(double x, double y) {
		for (Info i : windows(1 | 16, 0)) if (i.contains(x, y)) return i.id();
		return 0;
	}

	/** Which permissions are missing ("" = all granted). They belong to the app that started the game, not to Minecraft itself. */
	public static String missing() {
		String s = "";
		if (!CG.I.CGPreflightScreenCaptureAccess()) s = "«Запись экрана»";
		if (!AX.I.AXIsProcessTrusted()) s += (s.isEmpty() ? "" : " и ") + "«Универсальный доступ»";
		return s;
	}

	/** Status text when something is missing (and asks the system once, so the launcher shows up in the list). */
	static String permissions() {
		String s = missing();
		if (s.contains("Запись")) CG.I.CGRequestScreenCaptureAccess();
		return s.isEmpty() ? "" : "Нет доступа: " + s + ". Нажми «Доступ macOS» вверху";
	}

	/** Opens System Settings > Privacy on a pane: "Privacy_ScreenCapture" or "Privacy_Accessibility". */
	public static void openSettings(String pane) {
		try { new ProcessBuilder("open", "x-apple.systempreferences:com.apple.preference.security?" + pane).start(); } catch (Exception ignored) { }
	}

	/** Name of the app that started the game (the launcher, or Terminal): macOS gives the permissions to it. "" if not found. */
	public static String launcher() {
		for (var p = ProcessHandle.current().parent(); p.isPresent(); p = p.get().parent()) {
			String c = p.get().info().command().orElse("");
			int i = c.indexOf(".app/");
			if (i > 0) return c.substring(c.lastIndexOf('/', i) + 1, i);
		}
		return "";
	}

	// ---------------------------------------------------------------- capture

	/**
	 * The window's picture, also when other windows cover it (not when it is minimized or on another Space).
	 * Fills size with {width, height, stride in ints}. Pixels come as BGRA = little-endian 0xAARRGGBB, exactly like a Windows DIB.
	 */
	static int[] capture(int id, int[] buf, int[] size) {
		Rect.ByValue none = new Rect.ByValue();                             // CGRectNull: just the window's own bounds
		none.x = none.y = Double.POSITIVE_INFINITY;
		Pointer img = CG.I.CGWindowListCreateImage(none, 8, id, 1);       // IncludingWindow, BoundsIgnoreFraming (no shadow)
		if (img == null) return null;
		try {
			int w = (int) CG.I.CGImageGetWidth(img), h = (int) CG.I.CGImageGetHeight(img), stride = (int) CG.I.CGImageGetBytesPerRow(img) / 4;
			if (w <= 1 || h <= 1) return null;
			Pointer data = CG.I.CGDataProviderCopyData(CG.I.CGImageGetDataProvider(img));
			if (data == null) return null;
			try {
				int n = stride * h;
				if (buf.length < n) buf = new int[n];
				CF.I.CFDataGetBytePtr(data).read(0, buf, 0, n);
				size[0] = w; size[1] = h; size[2] = stride;
				return buf;
			} finally { CF.I.CFRelease(data); }
		} finally { CF.I.CFRelease(img); }
	}

	// ---------------------------------------------------------------- input

	private static void post(int pid, Pointer e) {
		if (e == null) return;
		if (pid > 0) CG.I.CGEventPostToPid(pid, e); else CG.I.CGEventPost(0, e);   // 0 = kCGHIDEventTap: the real cursor
		CF.I.CFRelease(e);
		// Chrome drops events posted to it back to back (5 chars typed -> 2 arrive); runs on the input thread, so waiting is fine
		if (pid > 0) try { Thread.sleep(8); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
	}

	/** Keys reach a background window. vk = Windows virtual key (the backend's common language). */
	static void key(int pid, int vk, boolean down) {
		if (pid <= 0) return;                                               // no captured app: never fall back to the global event stream
		int kc = keycode(vk);
		if (kc >= 0) post(pid, CG.I.CGEventCreateKeyboardEvent(null, (short) kc, down));
	}

	/** One typed character, independent of the keyboard layout. */
	static void text(int pid, char c) {
		if (pid <= 0) return;
		for (boolean down : new boolean[] { true, false }) {
			Pointer e = CG.I.CGEventCreateKeyboardEvent(null, (short) 0, down);
			CG.I.CGEventKeyboardSetUnicodeString(e, 1, new char[] { c });
			post(pid, e);
		}
	}

	/** True for keys whose text comes through text() instead (letters, digits, space). */
	static boolean textKey(int vk) { return vk == 32 || vk >= '0' && vk <= '9' || vk >= 'A' && vk <= 'Z'; }

	private static Pointer mouseEvent(int type, double x, double y, int button) {
		Pointer e = CG.I.CGEventCreateMouseEvent(null, type, new Point.ByValue(x, y), button);
		CG.I.CGEventSetIntegerValueField(e, 1, 1);                          // kCGMouseEventClickState: single click
		return e;
	}

	private static int[] mouseTypes(int button) {                           // {down, up, dragged, CGMouseButton}
		return switch (button) { case 1 -> new int[] { 3, 4, 7, 1 }; case 2 -> new int[] { 25, 26, 27, 2 }; default -> new int[] { 1, 2, 6, 0 }; };
	}

	/** Background click (most browsers ignore it, some players do not). */
	static void postClick(int pid, double x, double y, int button) {
		int[] t = mouseTypes(button);
		post(pid, mouseEvent(t[0], x, y, t[3]));
		post(pid, mouseEvent(t[1], x, y, t[3]));
	}

	private static void activate(int pid) {
		Pointer app = AX.I.AXUIElementCreateApplication(pid);
		if (app == null) return;
		AX.I.AXUIElementSetAttributeValue(app, K_FRONTMOST, TRUE);
		CF.I.CFRelease(app);
	}

	/**
	 * A REAL click (or wheel when lines != 0) at screen points a..b: the browser comes to the front, the system cursor acts there,
	 * then the cursor and the focus go back to the game. Returns true if the browser really was on top at that point.
	 */
	static boolean realInput(int id, int pid, double ax, double ay, double bx, double by, int button, int lines) throws InterruptedException {
		Pointer probe = CG.I.CGEventCreate(null);
		Point.ByValue old = CG.I.CGEventGetLocation(probe);
		CF.I.CFRelease(probe);
		activate(pid);
		boolean ok = false;
		for (int i = 0; i < 40 && !(ok = topAt(ax, ay) == id); i++) Thread.sleep(25);   // up to 1 s: a switch of Spaces is animated
		try {
			if (!ok) return false;                                          // another window covers the spot: do not click into it
			CG.I.CGWarpMouseCursorPosition(new Point.ByValue(ax, ay));
			Thread.sleep(25);
			if (lines != 0) {
				while (lines != 0) {
					int st = Math.max(-3, Math.min(3, lines));
					post(0, CG.I.CGEventCreateScrollWheelEvent2(null, 1, 1, st, 0, 0));   // kCGScrollEventUnitLine, positive = up
					lines -= st;
					Thread.sleep(8);
				}
			} else {
				int[] t = mouseTypes(button);
				post(0, mouseEvent(t[0], ax, ay, t[3]));
				Thread.sleep(40);
				if (Math.abs(bx - ax) + Math.abs(by - ay) > 6)
					for (int i = 1; i <= 6; i++) { post(0, mouseEvent(t[2], ax + (bx - ax) * i / 6, ay + (by - ay) * i / 6, t[3])); Thread.sleep(12); }
				post(0, mouseEvent(t[1], bx, by, t[3]));
			}
			Thread.sleep(30);
		} finally {
			CG.I.CGWarpMouseCursorPosition(old);
			activate((int) ProcessHandle.current().pid());
		}
		return ok;
	}

	private static final int[] LETTERS = { 0, 11, 8, 2, 14, 3, 5, 4, 34, 38, 40, 37, 46, 45, 31, 35, 12, 15, 1, 17, 32, 9, 13, 7, 16, 6 };
	private static final int[] DIGITS = { 29, 18, 19, 20, 21, 23, 22, 26, 28, 25 };
	private static final int[] FKEYS = { 122, 120, 99, 118, 96, 97, 98, 100, 101, 109, 103, 111 };

	/** Windows virtual key -> macOS key code (-1 = unknown). */
	private static int keycode(int vk) {
		if (vk >= 'A' && vk <= 'Z') return LETTERS[vk - 'A'];
		if (vk >= '0' && vk <= '9') return DIGITS[vk - '0'];
		if (vk >= 112 && vk <= 123) return FKEYS[vk - 112];
		return switch (vk) { case 13 -> 36; case 27 -> 53; case 8 -> 51; case 9 -> 48; case 32 -> 49; case 33 -> 116; case 34 -> 121; case 35 -> 119;
			case 36 -> 115; case 37 -> 123; case 38 -> 126; case 39 -> 124; case 40 -> 125; case 46 -> 117; default -> -1; };
	}
}
