package dev.chifir4ik.overscreen.compat;

import dev.chifir4ik.overscreen.hud.HudPlayer;
import dev.chifir4ik.overscreen.hud.ShareHud;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.resources.ResourceLocation;

/** Регистрирует HUD-слои. До 26.x у Fabric один общий колбэк. */
public final class HudHook {
	public static void init() {
		ResourceLocation player = ResourceLocation.fromNamespaceAndPath("overscreen", "player");
		ResourceLocation share = ResourceLocation.fromNamespaceAndPath("overscreen", "share");
		HudElementRegistry.addLast(player, (graphics, tickCounter) -> HudPlayer.render(new Gfx(graphics)));
		HudElementRegistry.addLast(share, (graphics, tickCounter) -> ShareHud.render(new Gfx(graphics)));
	}
	private HudHook() { }
}
