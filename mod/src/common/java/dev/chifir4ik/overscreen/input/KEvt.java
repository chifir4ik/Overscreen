package dev.chifir4ik.overscreen.input;

/**
 * Клавиша в простых числах, без классов конкретной версии игры: общий код передаёт её в захват окна.
 * key   — SDL-сканкод (его ждёт захват окна и сравнения с SDLScancode в экранах);
 * code  — «родной» код игры для KeyMapping (GLFW-клавиша в старых версиях, в 26.x совпадает с key);
 * scan  — родной сканкод игры (GLFW-сканкод в старых версиях);
 * mods  — модификаторы.
 */
public final class KEvt {
	public final int key, code, scan, mods;

	public KEvt(int key, int code, int scan, int mods) { this.key = key; this.code = code; this.scan = scan; this.mods = mods; }
}
