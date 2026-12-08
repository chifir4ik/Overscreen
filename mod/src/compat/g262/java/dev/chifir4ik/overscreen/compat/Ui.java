package dev.chifir4ik.overscreen.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Открытие экранов мода: в 26.x экран живёт в gui, раньше был прямо в Minecraft. Одна точка — легче портировать. */
public final class Ui {
	/** Открывает экран; null — закрывает текущий. */
	public static void open(Screen s) {
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(s);
	}

	private Ui() { }
}
