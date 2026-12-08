package dev.chifir4ik.overscreen.compat;

/** SDL-сканкоды, которые нужны общему коду (в 26.x берём из LWJGL). */
public final class Sdl {
	public static final int ESCAPE = org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_ESCAPE;
	public static final int TAB = org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_TAB;
	public static final int F11 = org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_F11;
	public static final int R = org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_R;
	public static final int RETURN = org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_RETURN;
	public static final int LSHIFT = org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_LSHIFT;
	public static final int RCTRL = org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_RCTRL;
	public static final int LCTRL = org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_LCTRL;
	public static final int RSHIFT = org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_RSHIFT;
	private Sdl() { }
}
