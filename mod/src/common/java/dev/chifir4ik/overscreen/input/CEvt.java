package dev.chifir4ik.overscreen.input;

/** Введённый символ (кодовая точка Unicode) — общий код передаёт его в захват окна. */
public final class CEvt {
	public final int cp;

	public CEvt(int cp) { this.cp = cp; }
}
