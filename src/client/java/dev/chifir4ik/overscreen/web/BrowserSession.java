package dev.chifir4ik.overscreen.web;

import dev.chifir4ik.overscreen.compat.Gfx;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;

/** One shared captured window used by the main window, the HUD and the world screen. */
public final class BrowserSession {
	private static final BrowserSession INSTANCE = new BrowserSession();
	public static BrowserSession get() { return INSTANCE; }

	private WindowCaptureBackend win;
	private boolean opened;
	private volatile String error = "";

	private BrowserSession() { }

	public boolean isOpen() { return opened; }
	public String error() { return error; }
	public WindowCaptureBackend backend() { return win; }
	public boolean hasFrame() { return opened && win != null && win.ready(); }

	/** Starts capturing the top-most browser window. */
	public boolean openWindowCapture() {
		if (!WindowCaptureBackend.supported()) { error = "Захват окна работает только в Windows и macOS"; return false; }
		try { if (win == null) win = new WindowCaptureBackend(); }
		catch (Throwable t) { error = "Захват окна недоступен: " + t; return false; }
		error = ""; opened = true;
		win.load("window:auto");
		return true;
	}

	/** Next candidate window (any browser or player). */
	public void nextWindow() { if (win != null && opened) win.next(); }

	public void closeSession() {
		if (win != null) win.close();
		opened = false;
	}

	public void shutdown() {
		closeSession();
		if (win != null) win.shutdown();
	}

	public void playPause() { if (opened && win != null) win.togglePause(); }
	public void seek(int s) { if (opened && win != null) win.seekBy(s); }

	// input forwarding (main window)
	public void mouse(int type, double nx, double ny, int button) { if (opened && win != null) win.mouse(type, nx, ny, button); }
	public void wheel(double nx, double ny, double dy) { if (opened && win != null) win.wheel(nx, ny, dy); }
	public void key(KeyEvent e, boolean down) { if (opened && win != null) win.key(e, down); }
	public void typed(CharacterEvent e) { if (opened && win != null) win.typed(e); }

	public void draw(Gfx g, int x, int y, int w, int h, float alpha) {
		if (win != null) win.draw(g, x, y, w, h, 0f, 0f, 1f, 1f, alpha);
	}

	/** Draws only a part (u0..u1, v0..v1 of the frame): zoomed view. */
	public void drawRegion(Gfx g, int x, int y, int w, int h, float u0, float v0, float u1, float v1, float alpha) {
		if (win != null) win.draw(g, x, y, w, h, u0, v0, u1, v1, alpha);
	}
}
