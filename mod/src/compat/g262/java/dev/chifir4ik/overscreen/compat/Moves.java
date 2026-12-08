package dev.chifir4ik.overscreen.compat;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.input.KeyEvent;

/**
 * Клавиши движения (WASD, прыжок, Shift) вручную отдаются игре, пока открыт экран управления миром:
 * с открытым экраном игра обычно отпускает все клавиши. Способ совпадения клавиши зависит от версии.
 */
public final class Moves {
	private static KeyMapping[] moves() {
		Options o = Minecraft.getInstance().options;
		return new KeyMapping[] { o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift };
	}

	/** Нажал/отпустил: true, если событие совпало с одной из клавиш движения (и игра о нём узнала). */
	public static boolean feed(KeyEvent e, boolean down) {
		boolean any = false;
		for (KeyMapping k : moves()) if (k.matches(e)) { k.setDown(down); any = true; }
		return any;
	}

	public static void releaseAll() { for (KeyMapping k : moves()) k.setDown(false); }

	private Moves() { }
}
