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
	@Override public boolean keyPressed(KeyEvent e) { lastKey = new KEvt(e.key(), e.key(), e.key(), e.modifiers()); rawKey = e; return keyDown(e.key(), e.modifiers()) || super.keyPressed(e); }
	@Override public boolean keyReleased(KeyEvent e) { lastKey = new KEvt(e.key(), e.key(), e.key(), e.modifiers()); rawKey = e; keyUp(e.key(), e.modifiers()); return true; }
	@Override public boolean charTyped(CharacterEvent e) { lastChar = new CEvt(e.codepoint()); charTyped(e.codepoint()); return true; }

	/** Все клавиши движения отпускаются (экран закрыли / ушли в режим ввода текста). */
	protected void releaseMoves() { Moves.releaseAll(); }

	/** Клавиши движения отдаются игре вручную, пока открыт экран управления миром. В 26.x совпадение проверяет сам KeyEvent. */
	protected boolean feedMoves(KEvt e, boolean down) { return rawKey != null && Moves.feed(rawKey, down); }
	protected boolean matchesPlayPause(KEvt e) { return rawKey != null && Keys.PLAY_PAUSE.matches(rawKey); }

	/** Minecraft 26.x numbers mouse buttons like SDL (1 left, 2 middle, 3 right). The mod uses 0 left, 1 right, 2 middle; anything unknown counts as left. */
	private static int btn(int b) { return b == 3 ? 1 : b == 2 ? 2 : 0; }

	/** SDL only delivers typed characters after text input is switched on for the window. */
	public static void enableTextInput() {
		try { org.lwjgl.sdl.SDLKeyboard.SDL_StartTextInput(Minecraft.getInstance().getWindow().handle()); } catch (Throwable ignored) { }
	}

	public static String clipboard() { return Minecraft.getInstance().keyboardHandler.getClipboard(); }
	@Override public boolean isPauseScreen() { return false; }
}
