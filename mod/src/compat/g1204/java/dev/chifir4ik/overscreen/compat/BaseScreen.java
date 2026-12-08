package dev.chifir4ik.overscreen.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import dev.chifir4ik.overscreen.input.CEvt;
import dev.chifir4ik.overscreen.input.KEvt;

/**
 * Основа экранов мода для 1.20.x–1.21.x: события приходят с GLFW-кодами, а общий код мода думает
 * в SDL-сканкодах (захват окна). Здесь они конвертируются, и экран выглядит для общего кода как в 26.x.
 */
public abstract class BaseScreen extends Screen {
	/** Событие, обрабатываемое прямо сейчас (общий код получает его нетронутым). */
	protected KEvt lastKey;
	protected CEvt lastChar;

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

	/** Все клавиши движения отпускаются (экран закрыли / ушли в режим ввода текста). */
	protected void releaseMoves() { Moves.releaseAll(); }

	/** Клавиши движения (WASD и т.д.) вручную отдаются игре, пока открыт экран: true, если событие совпало с одной из них. */
	protected boolean feedMoves(KEvt e, boolean down) { return e != null && Moves.feed(e, down); }
	/** Совпало ли событие с клавишей Play/Pause браузера. */
	protected boolean matchesPlayPause(KEvt e) { return e != null && Keys.PLAY_PAUSE.matches(e.code, e.scan); }

	/** Без ванильного фона совсем: каждый экран мода рисует свой собственный. */
	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { }

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		draw(new Gfx(g), mx, my);
	}

	@Override public boolean mouseClicked(double x, double y, int button) { mouseDown(x, y, btn(button)); return true; }
	@Override public boolean mouseReleased(double x, double y, int button) { mouseUp(x, y, btn(button)); return true; }
	@Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) { mouseDrag(x, y, btn(button)); return true; }
	@Override public void mouseMoved(double x, double y) { mouseHover(x, y); }
	@Override public boolean mouseScrolled(double x, double y, double sx, double sy) { scrolled(x, y, sy); return true; }

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		lastKey = new KEvt(sdl(keyCode), keyCode, scanCode, modifiers);
		return keyDown(lastKey.key, modifiers) || super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
		lastKey = new KEvt(sdl(keyCode), keyCode, scanCode, modifiers);
		keyUp(lastKey.key, modifiers);
		return true;
	}

	@Override
	public boolean charTyped(char codePoint, int modifiers) {
		lastChar = new CEvt(codePoint);
		charTyped(codePoint);
		return true;
	}

	/** GLFW нумерует кнопки мыши как мод (0 левая, 1 правая, 2 средняя) — совпадает, ничего переводить не надо. */
	private static int btn(int b) { return b; }

	/** В старых версиях текст игра и так доставляет, переключать ввод окна не нужно. */
	public static void enableTextInput() { }

	public static String clipboard() { return Minecraft.getInstance().keyboardHandler.getClipboard(); }
	@Override public boolean isPauseScreen() { return false; }

	// ---------------------------------------------------------------- GLFW keycode -> SDL scancode

	/** GLFW-код клавиши -> SDL-сканкод (0, если клавиша не из таблицы: захват её просто не получит, текст всё равно дойдёт через charTyped). */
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
