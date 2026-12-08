package dev.chifir4ik.overscreen.compat;

/**
 * SDL-сканкоды, которые нужны общему коду. В старых версиях LWJGL-модуль SDL игрой не грузится,
 * поэтому значения захардкожены (они стабильны в самом SDL).
 */
public final class Sdl {
	public static final int ESCAPE = 41;
	public static final int TAB = 43;
	public static final int F11 = 69;
	public static final int R = 21;
	public static final int RETURN = 40;
	public static final int LSHIFT = 225;
	public static final int RCTRL = 228;
	public static final int LCTRL = 224;
	public static final int RSHIFT = 229;
	private Sdl() { }
}
