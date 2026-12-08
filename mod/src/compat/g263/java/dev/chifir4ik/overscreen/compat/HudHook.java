package dev.chifir4ik.overscreen.compat;

import dev.chifir4ik.overscreen.hud.HudPlayer;
import dev.chifir4ik.overscreen.hud.ShareHud;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.resources.Identifier;

/** Registers the HUD layer. Fabric's HUD API is new; adjust here if names differ. */
public final class HudHook {
	public static void init() {
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("overscreen", "player"),
			(graphics, tickCounter) -> HudPlayer.render(new Gfx(graphics)));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("overscreen", "share"),
			(graphics, tickCounter) -> ShareHud.render(new Gfx(graphics)));
	}
	private HudHook() { }
}
