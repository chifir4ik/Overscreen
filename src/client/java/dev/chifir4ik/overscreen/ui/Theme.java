package dev.chifir4ik.overscreen.ui;

import dev.chifir4ik.overscreen.config.Config;

public final class Theme {
	public static final int BG = 0xE6101018, PANEL = 0xFF181824, PANEL_HI = 0xFF232334,
		TEXT = 0xFFF2F2FA, MUTED = 0xFF8A8AA0, OK = 0xFF4CD08A, WARN = 0xFFFFB347;
	private Theme() { }
	public static int accent() { return Config.get().accent; }
	/** Window background; how dark it is comes from the "dim" setting. */
	public static int bg() { return ((Config.get().dim * 255 / 100) << 24) | 0x101018; }
	/** Dark veil behind the settings panel. */
	public static int veil() { return ((Config.get().dim * 180 / 100) << 24); }
	public static int withAlpha(int argb, int a) { return (a << 24) | (argb & 0xFFFFFF); }
}
