package dev.chifir4ik.overscreen;

import dev.chifir4ik.overscreen.compat.HudHook;
import dev.chifir4ik.overscreen.compat.Keys;
import dev.chifir4ik.overscreen.compat.Ui;
import dev.chifir4ik.overscreen.compat.WorldHook;
import dev.chifir4ik.overscreen.config.Config;
import dev.chifir4ik.overscreen.hud.WorldPlayer;
import dev.chifir4ik.overscreen.share.Share;
import dev.chifir4ik.overscreen.ui.MainScreen;
import dev.chifir4ik.overscreen.ui.WorldAdjustScreen;
import dev.chifir4ik.overscreen.ui.WorldControlScreen;
import dev.chifir4ik.overscreen.web.BrowserSession;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

public final class OverscreenClient implements ClientModInitializer {
	public static final String ID = "overscreen";

	@Override public void onInitializeClient() {
		Config.load();
		Keys.init();
		HudHook.init();
		WorldHook.init();
		Share.get().init();

		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> BrowserSession.get().shutdown());

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (Keys.OPEN.consumeClick()) Ui.open(new MainScreen());
			while (Keys.TOGGLE_HUD.consumeClick()) { Config c = Config.get(); c.hudEnabled = !c.hudEnabled; Config.save(); }
			while (Keys.TOGGLE_WORLD.consumeClick()) { Config c = Config.get(); c.worldEnabled = !c.worldEnabled; Config.save(); }
			while (Keys.PLACE_WORLD.consumeClick()) WorldPlayer.togglePin();
			while (Keys.CONTROL_WORLD.consumeClick()) if (WorldPlayer.isShown()) Ui.open(new WorldControlScreen());
			while (Keys.ADJUST_WORLD.consumeClick()) Ui.open(new WorldAdjustScreen(null));
			while (Keys.PLAY_PAUSE.consumeClick()) BrowserSession.get().playPause();
			while (Keys.SCROLL_UP.consumeClick()) WorldPlayer.aimScroll(1);
			while (Keys.SCROLL_DOWN.consumeClick()) WorldPlayer.aimScroll(-1);
			while (Keys.WATCH.consumeClick()) Share.get().toggleWatch();
		});
	}
}
