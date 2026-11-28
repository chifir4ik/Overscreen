package dev.chifir4ik.overscreen.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** All user settings. Saved as config/overscreen.json (unknown old keys in the file are simply ignored). */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("overscreen.json");
	private static Config instance;

	public static final int SCROLL_KEYS = 0, SCROLL_WHEEL_MSG = 1, SCROLL_BAR_MSG = 2, SCROLL_REAL = 3;
	public static final int CLICK_REAL = 0, CLICK_BACKGROUND = 1;

	// ---- Capture
	public int fps = 30;                    // capture frame rate, 5..60
	public int scrollMode = SCROLL_REAL;    // how the mouse wheel is sent to the captured window
	public int scrollSpeed = 5;             // 1..10, strength of one wheel notch
	public int clickMode = CLICK_REAL;      // CLICK_REAL: the browser window briefly comes forward and gets a real click; CLICK_BACKGROUND: posted messages

	// ---- Click accuracy
	public int clickOffsetX = 0;            // -40..40, shifts every click in browser pixels (calibration)
	public int clickOffsetY = 0;            // -40..40
	public boolean worldCursor = false;      // draw a small ring on the world screen where the click will land
	public boolean aimClicks = false;       // click the world screen with the crosshair while holding X (off: the crosshair never touches the browser)
	public boolean hideClickFlash = true;   // "reliable" clicks: the browser window is made invisible while it blinks to the front
	public int cfgVer = 0;
	public boolean freezeOnAim = true;      // the world screen stops floating while you aim at it (cursor mode)
	public boolean debugClicks = false;     // show click diagnostics in the window

	// ---- HUD player
	public boolean hudEnabled = false;
	public int hudX = 12;                   // percent of free screen width, 0..100
	public int hudY = 12;                   // percent of free screen height, 0..100
	public int hudWidth = 28;               // percent of screen width, 10..60
	public int hudOpacity = 100;            // 20..100

	// ---- World screen
	public boolean worldEnabled = false;
	public boolean worldFollow = true;      // true: floats along with you; false: pinned where you put it
	public float worldDistance = 10f;       // blocks in front of you, 2..60 (works in follow AND pinned mode)
	public float worldSize = 8f;            // screen width in blocks, 1..60
	public float worldHeight = 2f;          // blocks above eye level, -10..20
	public float worldSide = 0f;            // blocks to the right (+) / left (-), -30..30
	public float worldYaw = 0f;             // extra turn of the screen, degrees, -180..180
	public float worldTilt = 0f;            // lean back (+) / forward (-), degrees, -80..80
	public float worldRoll = 0f;            // roll in the screen plane, degrees, -90..90
	public int worldOpacity = 100;          // 20..100
	public boolean worldSeeThrough = true;  // faint ghost of the screen behind blocks (the normal, depth-tested picture is always drawn too)
	public int seeThroughAlpha = 35;        // 5..100, how strong the ghost behind blocks is

	// ---- Floating (separate from the fly-in animation)
	public boolean worldFloat = true;       // gentle bobbing and swaying
	public int floatAmp = 100;              // 0..200 %
	public int floatSpeed = 100;            // 20..300 %

	// ---- Edges and frames
	public int worldEdge = 0;               // 0 hard, 1 smooth fade, 2 pixel (dithered) fade
	public int edgeSoft = 12;               // 2..40, how wide the fade zone is
	public int worldFrame = 0;              // 0 none, 1 solid, 2 neon, 3 pixel, 4 double
	public int frameWidth = 3;              // 1..12
	public boolean frameRainbow = false;    // animated rainbow instead of the accent colour
	public int hudFrame = 0;                // same styles for the HUD player and the mod window

	// ---- Look
	public int accent = 0xFF7C5CFF;         // ARGB accent colour
	public boolean rounded = true;
	public boolean animations = true;       // fly-in / idle float of the world screen
	public boolean outline = false;         // legacy (old config files): treated as hudFrame = solid
	public int dim = 90;                    // 0..100, how dark the background behind the windows is

	public static Config get() {
		if (instance == null) load();
		return instance;
	}

	/** Puts the screen position and angles back to defaults (distance, height, side, turn, tilt, roll, size). */
	public void resetWorldPose() {
		Config d = new Config();
		worldDistance = d.worldDistance; worldHeight = d.worldHeight; worldSide = d.worldSide; worldSize = d.worldSize;
		worldYaw = 0; worldTilt = 0; worldRoll = 0;
	}

	public static void load() {
		try {
			if (Files.exists(FILE)) instance = GSON.fromJson(Files.readString(FILE), Config.class);
		} catch (Exception ignored) { }
		if (instance == null) instance = new Config();
		instance.clamp();
	}

	public static void save() {
		if (instance == null) return;
		instance.clamp();
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(instance));
		} catch (IOException ignored) { }
	}

	private static int c(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

	private static float cf(float v, float lo, float hi) { return Float.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v)); }

	private void clamp() {
		if (cfgVer < 2) { worldCursor = false; aimClicks = false; cfgVer = 2; }
		if (cfgVer < 3) { scrollMode = SCROLL_REAL; cfgVer = 3; }               // the real wheel is the only mode that works in every browser
		// old files: ring and crosshair clicking off by default now
		seeThroughAlpha = c(seeThroughAlpha, 5, 100);
		if (outline) { outline = false; if (hudFrame == 0) hudFrame = 1; }     // old setting -> new frame style
		fps = c(fps, 5, 60);
		scrollMode = c(scrollMode, 0, 3);
		scrollSpeed = c(scrollSpeed, 1, 10);
		clickMode = c(clickMode, 0, 1);
		clickOffsetX = c(clickOffsetX, -40, 40);
		clickOffsetY = c(clickOffsetY, -40, 40);
		dim = c(dim, 0, 100);
		hudX = c(hudX, 0, 100);
		hudY = c(hudY, 0, 100);
		hudWidth = c(hudWidth, 10, 60);
		hudOpacity = c(hudOpacity, 20, 100);
		worldDistance = cf(worldDistance, 2, 60);
		worldSize = cf(worldSize, 1, 60);
		worldHeight = cf(worldHeight, -10, 20);
		worldSide = cf(worldSide, -30, 30);
		worldYaw = cf(worldYaw, -180, 180);
		worldTilt = cf(worldTilt, -80, 80);
		worldRoll = cf(worldRoll, -90, 90);
		floatAmp = c(floatAmp, 0, 200);
		floatSpeed = c(floatSpeed, 20, 300);
		worldEdge = c(worldEdge, 0, 2);
		edgeSoft = c(edgeSoft, 2, 40);
		worldFrame = c(worldFrame, 0, 4);
		frameWidth = c(frameWidth, 1, 12);
		hudFrame = c(hudFrame, 0, 4);
		worldOpacity = c(worldOpacity, 20, 100);
	}
}
