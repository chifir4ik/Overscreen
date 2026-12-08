package dev.chifir4ik.overscreen.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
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
	protected KeyEvent rawKey;   // сырое событие игры: нужно версионному Moves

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
	protected boolean feedMoves(KEvt e, boolean down) { return rawKey != null && Moves.feed(rawKey, down); }
	/** Совпало ли событие с клавишей Play/Pause браузера. */
	protected boolean matchesPlayPause(KEvt e) { return rawKey != null && Keys.PLAY_PAUSE.matches(rawKey); }

	/** Без ванильного фона совсем: каждый экран мода рисует свой собственный. */
	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { }

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		draw(new Gfx(g), mx, my);
	}

	@Override public boolean mouseClicked(MouseButtonEvent e, boolean dbl) { mouseDown(e.x(), e.y(), btn(e.button())); return true; }
	@Override public boolean mouseReleased(MouseButtonEvent e) { mouseUp(e.x(), e.y(), btn(e.button())); return true; }
	@Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) { mouseDrag(e.x(), e.y(), btn(e.button())); return true; }
	@Override public void mouseMoved(double x, double y) { mouseHover(x, y); }
	@Override public boolean mouseScrolled(double x, double y, double sx, double sy) { scrolled(x, y, sy); return true; }

	@Override
	public boolean keyPressed(KeyEvent e) {
		lastKey = new KEvt(e.key(), e.key(), e.key(), e.modifiers());
		rawKey = e;
		return keyDown(e.key(), e.modifiers()) || super.keyPressed(e);
	}

	@Override
	public boolean keyReleased(KeyEvent e) {
		lastKey = new KEvt(e.key(), e.key(), e.key(), e.modifiers());
		rawKey = e;
		keyUp(e.key(), e.modifiers());
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent e) {
		lastChar = new CEvt(e.codepoint());
		charTyped(e.codepoint());
		return true;
	}

	/** Эти версии нумеруют кнопки мыши как SDL (1 левая, 2 средняя, 3 правая). Мод ждёт 0/1/2. */
	private static int btn(int b) { return b == 3 ? 1 : b == 2 ? 2 : 0; }

	/** В старых версиях текст игра и так доставляет, переключать ввод окна не нужно. */
	public static void enableTextInput() { }

	public static String clipboard() { return Minecraft.getInstance().keyboardHandler.getClipboard(); }
	@Override public boolean isPauseScreen() { return false; }
}
