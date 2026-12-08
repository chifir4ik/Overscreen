package dev.chifir4ik.overscreen.compat;

import dev.chifir4ik.overscreen.hud.WorldPlayer;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;

/** Регистрирует рендерер мира: рисуем сразу после полупрозрачных блоков. */
public final class WorldHook {
	public static void init() {
		WorldRenderEvents.END_MAIN.register(ctx -> {
			var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
			WorldPlayer.render(ctx.matrices(), buffers);
			buffers.endBatch();                       // рисуем сразу в общий буфер: сами и сбрасываем
		});
	}
	private WorldHook() { }
}
