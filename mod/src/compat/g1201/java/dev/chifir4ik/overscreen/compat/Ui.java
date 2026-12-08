package dev.chifir4ik.overscreen.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Открытие экранов мода. Одна точка — легче портировать. */
public final class Ui {
	/** Открывает экран; null — закрывает текущий. */
	public static void open(Screen s) {
		Minecraft.getInstance().setScreen(s);
	}

	private Ui() { }
}
