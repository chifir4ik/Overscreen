package dev.chifir4ik.overscreen.web;

import com.sun.jna.Callback;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;

/** Hand-written minimal Win32 bindings (JNA core only; Minecraft already ships JNA). */
final class Win32 {
	private Win32() { }

	interface EnumProc extends StdCallLibrary.StdCallCallback {
		boolean callback(Pointer hwnd, Pointer data);
	}

	interface User32 extends StdCallLibrary {
		User32 I = Native.load("user32", User32.class);
		boolean EnumWindows(EnumProc proc, Pointer data);
		int GetWindowTextW(Pointer h, char[] buf, int max);
		int GetClassNameW(Pointer h, char[] buf, int max);
		boolean IsWindowVisible(Pointer h);
		boolean IsIconic(Pointer h);
		boolean IsWindow(Pointer h);
		boolean GetClientRect(Pointer h, int[] rect);
		boolean GetWindowRect(Pointer h, int[] rect);
		boolean ClientToScreen(Pointer h, int[] pt);
		boolean PrintWindow(Pointer h, Pointer hdc, int flags);
		Pointer GetDC(Pointer h);
		int ReleaseDC(Pointer h, Pointer dc);
		boolean PostMessageW(Pointer h, int msg, long wParam, long lParam);
		Pointer ChildWindowFromPointEx(Pointer parent, long pt, int flags);
		int MapWindowPoints(Pointer from, Pointer to, int[] pts, int count);
		int GetWindowThreadProcessId(Pointer h, IntByReference pid);

		// real input (used by the "reliable clicks" mode)
		Pointer GetForegroundWindow();
		boolean SetForegroundWindow(Pointer h);
		void SwitchToThisWindow(Pointer h, boolean altTab);
		boolean BringWindowToTop(Pointer h);
		boolean SetCursorPos(int x, int y);
		boolean GetCursorPos(int[] pt);
		void mouse_event(int flags, int dx, int dy, int data, Pointer extra);
		boolean AttachThreadInput(int from, int to, boolean attach);
		Pointer SetThreadDpiAwarenessContext(Pointer ctx);
		Pointer WindowFromPoint(long pt);                  // screen point packed as POINT (x low, y high)
		Pointer GetAncestor(Pointer h, int flags);         // GA_ROOT = 2
		int GetDpiForWindow(Pointer h);                    // Windows 10 1607+
		long GetWindowLongPtrW(Pointer h, int index);      // GWL_EXSTYLE = -20
		long SetWindowLongPtrW(Pointer h, int index, long value);
		boolean SetWindowPos(Pointer h, Pointer after, int x, int y, int cx, int cy, int flags);
		boolean SetLayeredWindowAttributes(Pointer h, int key, byte alpha, int flags);   // LWA_ALPHA = 2
	}

	interface Kernel32 extends StdCallLibrary {
		Kernel32 I = Native.load("kernel32", Kernel32.class);
		int GetCurrentThreadId();
	}

	interface Gdi32 extends StdCallLibrary {
		Gdi32 I = Native.load("gdi32", Gdi32.class);
		Pointer CreateCompatibleDC(Pointer hdc);
		Pointer CreateDIBSection(Pointer hdc, BitmapInfoHeader bmi, int usage, PointerByReference bits, Pointer section, int offset);
		Pointer SelectObject(Pointer dc, Pointer obj);
		boolean DeleteObject(Pointer obj);
		boolean DeleteDC(Pointer dc);
	}

	/**
	 * Makes the CALLING thread per-monitor DPI aware, so window sizes and cursor coordinates it reads and sends are real pixels
	 * (the same space a browser works in). Without it a scaled display (125%, 150%...) shifts every click.
	 */
	static void perMonitorThread() {
		try { User32.I.SetThreadDpiAwarenessContext(Pointer.createConstant(-4L)); }   // DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2
		catch (Throwable ignored) { }
	}

	@Structure.FieldOrder({"biSize", "biWidth", "biHeight", "biPlanes", "biBitCount", "biCompression", "biSizeImage",
		"biXPelsPerMeter", "biYPelsPerMeter", "biClrUsed", "biClrImportant"})
	public static class BitmapInfoHeader extends Structure {
		public int biSize = 40, biWidth, biHeight;
		public short biPlanes = 1, biBitCount = 32;
		public int biCompression, biSizeImage, biXPelsPerMeter, biYPelsPerMeter, biClrUsed, biClrImportant;
	}
}
