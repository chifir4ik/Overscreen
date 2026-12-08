package dev.chifir4ik.overscreen.compat;

import dev.chifir4ik.overscreen.hud.WorldPlayer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

/** Регистрирует рендерер мира: рисуем сразу после полупрозрачных блоков. */
public final class WorldHook {
	public static void init() {
		WorldRenderEvents.AFTER_TRANSLUCENT.register(ctx -> {
			if (ctx.consumers() != null) WorldPlayer.render(ctx.matrixStack(), ctx.consumers());
		});
	}
	private WorldHook() { }
}
