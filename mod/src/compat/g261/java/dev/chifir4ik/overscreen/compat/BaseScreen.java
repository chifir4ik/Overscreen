package dev.chifir4ik.overscreen.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import dev.chifir4ik.overscreen.input.CEvt;
import dev.chifir4ik.overscreen.input.KEvt;
import net.minecraft.network.chat.Component;

public abstract class BaseScreen extends Screen {
	/** The raw events being handled right now (so a browser can receive them untouched). */
	protected KEvt lastKey;
	protected CEvt lastChar;
	protected KeyEvent rawKey;   // сырая клавиша игры: нужна версионному Moves

	protected BaseScreen(String title) { super(Component.literal(title)); }

	protected abstract void draw(Gfx gfx, int mx, int my);
	protected void mouseDown(double x, double y, int button) { }
	protected void mouseUp(double x, double y, int button) { }
	protected void mouseDrag(double x, double y, int button) { }
	protected void mouseHover(double x, double y) { }
	protected void scrolled(double x, double y, double dy) { }
	protected boolean keyDown(int key, int mods) { return false; }
	protected void keyUp(int key, int mods) { }
	protected void charTyped(int codePoint) { }

	/**
	 * No vanilla background at all. By default Minecraft blurs everything behind an open screen (the world and the floating
	 * screen too), which is exactly the "everything gets blurry" problem. Every screen of this mod paints its own backdrop.
	 * (Deliberately without @Override: if a future version renames this method the mod still builds, it just blurs again.)
	 */
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) { }

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		draw(new Gfx(g), mx, my);
	}

	@Override public boolean mouseClicked(MouseButtonEvent e, boolean dbl) { mouseDown(e.x(), e.y(), btn(e.button())); return true; }
	@Override public boolean mouseReleased(MouseButtonEvent e) { mouseUp(e.x(), e.y(), btn(e.button())); return true; }
	@Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) { mouseDrag(e.x(), e.y(), btn(e.button())); return true; }
	@Override public void mouseMoved(double x, double y) { mouseHover(x, y); }
	@Override public boolean mouseScrolled(double x, double y, double sx, double sy) { scrolled(x, y, sy); return true; }
	@Override public boolean keyPressed(KeyEvent e) { lastKey = new KEvt(sdl(e.key()), e.key(), e.scancode(), e.modifiers()); rawKey = e; return keyDown(lastKey.key, e.modifiers()) || super.keyPressed(e); }
	@Override public boolean keyReleased(KeyEvent e) { lastKey = new KEvt(sdl(e.key()), e.key(), e.scancode(), e.modifiers()); rawKey = e; keyUp(lastKey.key, e.modifiers()); return true; }
	@Override public boolean charTyped(CharacterEvent e) { lastChar = new CEvt(e.codepoint()); charTyped(e.codepoint()); return true; }

	/** Все клавиши движения отпускаются (экран закрыли / ушли в режим ввода текста). */
	protected void releaseMoves() { Moves.releaseAll(); }

	/** Клавиши движения отдаются игре вручную, пока открыт экран управления миром. В 26.x совпадение проверяет сам KeyEvent. */
	protected boolean feedMoves(KEvt e, boolean down) { return rawKey != null && Moves.feed(rawKey, down); }
	protected boolean matchesPlayPause(KEvt e) { return rawKey != null && Keys.PLAY_PAUSE.matches(rawKey); }

	/** В 26.1/26.2 окно игры на GLFW: кнопки мыши уже в нумерации мода (0 левая, 1 правая, 2 средняя) — ничего переводить не надо. */
	private static int btn(int b) { return b; }

	/** В 26.2 LWJGL-модуль SDL игрой не грузится: ввод текста работает без переключения окна (проверить ввод в браузере на 26.2). */
	public static void enableTextInput() { }

	public static String clipboard() { return Minecraft.getInstance().keyboardHandler.getClipboard(); }
	@Override public boolean isPauseScreen() { return false; }

	// ---------------------------------------------------------------- GLFW keycode -> SDL scancode

	/** В 26.1/26.2 окно игры на GLFW (KeyEvent несёт GLFW-коды), а общий код мода думает в SDL-сканкодах (Sdl.*). */
	private static int sdl(int glfw) {
		if (glfw >= 'A' && glfw <= 'Z') return glfw - 61;                 // A..Z -> 4..29
		if (glfw >= '0' && glfw <= '9') return glfw - 18;                 // 0..9 -> 30..38
		switch (glfw) {
			case 32: return 44;            // space
			case 39: return 53;            // apostrophe
			case 44: return 54;            // comma
			case 45: return 45;            // minus
			case 46: return 55;            // period
			case 47: return 56;            // slash
			case 59: return 51;            // semicolon
			case 61: return 46;            // equal
			case 91: return 47;            // left bracket
			case 92: return 49;            // backslash
			case 93: return 48;            // right bracket
			case 96: return 52;            // grave
			case 256: return 41;           // escape
			case 257: return 40;           // enter
			case 258: return 43;           // tab
			case 259: return 42;           // backspace
			case 260: return 73;           // insert
			case 261: return 76;           // delete
			case 262: return 79;           // right
			case 263: return 80;           // left
			case 264: return 81;           // down
			case 265: return 82;           // up
			case 266: return 75;           // page up
			case 267: return 78;           // page down
			case 268: return 74;           // home
			case 269: return 77;           // end
			case 280: return 57;           // caps lock
			case 281: return 71;           // scroll lock
			case 284: return 72;           // pause
			case 290: case 291: case 292: case 293: case 294: case 295:
			case 296: case 297: case 298: case 299: case 300: case 301:
				return glfw - 232;         // F1..F12 -> 58..69
			case 320: return 98;           // keypad 0
			case 321: case 322: case 323: case 324: case 325:
			case 326: case 327: case 328: case 329:
				return glfw - 232;         // keypad 1..9 -> 89..97
			case 330: return 99;           // keypad period
			case 331: return 84;           // keypad divide
			case 332: return 85;           // keypad multiply
			case 333: return 86;           // keypad subtract
			case 334: return 87;           // keypad add
			case 335: return 88;           // keypad enter
			case 340: return 225;          // left shift
			case 341: return 224;          // left control
			case 342: return 226;          // left alt
			case 343: return 227;          // left super
			case 344: return 229;          // right shift
			case 345: return 228;          // right control
			case 346: return 230;          // right alt
			case 347: return 231;          // right super
			case 348: return 101;          // menu
			default: return 0;
		}
	}
}
