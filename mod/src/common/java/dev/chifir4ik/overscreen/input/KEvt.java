package dev.chifir4ik.overscreen.input;

/**
 * Клавиша в простых числах, без классов конкретной версии игры: общий код передаёт её в захват окна.
 * key — SDL-сканкод (как его отдаёт BaseScreen), mods — модификаторы.
 */
public final class KEvt {
	public final int key, mods;

	public KEvt(int key, int mods) { this.key = key; this.mods = mods; }
}
