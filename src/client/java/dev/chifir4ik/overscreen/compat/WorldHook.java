package dev.chifir4ik.overscreen.compat;

import dev.chifir4ik.overscreen.hud.WorldPlayer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

/** Registers the world renderer (same event Overtone uses for its flying lyrics on 26.3). */
public final class WorldHook {
	public static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> WorldPlayer.render(ctx.poseStack(), ctx.submitNodeCollector()));
	}
	private WorldHook() { }
}
