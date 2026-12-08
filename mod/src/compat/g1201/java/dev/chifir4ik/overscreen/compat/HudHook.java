package dev.chifir4ik.overscreen.compat;

import dev.chifir4ik.overscreen.hud.HudPlayer;
import dev.chifir4ik.overscreen.hud.ShareHud;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;

/** Регистрирует HUD-слои. До 26.x у Fabric один общий колбэк. */
public final class HudHook {
	public static void init() {
		HudRenderCallback.EVENT.register((graphics, tickCounter) -> HudPlayer.render(new Gfx(graphics)));
		HudRenderCallback.EVENT.register((graphics, tickCounter) -> ShareHud.render(new Gfx(graphics)));
	}
	private HudHook() { }
}
