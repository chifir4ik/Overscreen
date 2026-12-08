package dev.chifir4ik.overscreen.compat;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.ResourceLocation;

public final class Keys {
	private static final KeyMapping.Category CATEGORY =
			KeyMapping.Category.register(ResourceLocation.fromNamespaceAndPath("overscreen", "main"));

	public static final KeyMapping OPEN = make("key.overscreen.open", InputConstants.KEY_K);
	public static final KeyMapping TOGGLE_HUD = make("key.overscreen.toggle_hud", InputConstants.KEY_J);
	public static final KeyMapping TOGGLE_WORLD = make("key.overscreen.toggle_world", InputConstants.KEY_H);
	public static final KeyMapping PLACE_WORLD = make("key.overscreen.place_world", InputConstants.KEY_G);
	public static final KeyMapping CONTROL_WORLD = make("key.overscreen.control_world", InputConstants.KEY_Y);
	public static final KeyMapping ADJUST_WORLD = make("key.overscreen.adjust_world", InputConstants.KEY_U);
	public static final KeyMapping PLAY_PAUSE = make("key.overscreen.play_pause", InputConstants.KEY_P);

	public static final KeyMapping CLICK_AIM = make("key.overscreen.click_aim", InputConstants.KEY_X);
	public static final KeyMapping SCROLL_UP = make("key.overscreen.scroll_up", InputConstants.KEY_PAGEUP);
	public static final KeyMapping SCROLL_DOWN = make("key.overscreen.scroll_down", InputConstants.KEY_PAGEDOWN);
	public static final KeyMapping WATCH = make("key.overscreen.watch", InputConstants.KEY_V);

	private static KeyMapping make(String id, int key) {
		return new KeyMapping(id, InputConstants.Type.KEYSYM, key, CATEGORY);
	}

	public static void init() {
		KeyBindingHelper.registerKeyBinding(OPEN);
		KeyBindingHelper.registerKeyBinding(TOGGLE_HUD);
		KeyBindingHelper.registerKeyBinding(TOGGLE_WORLD);
		KeyBindingHelper.registerKeyBinding(PLACE_WORLD);
		KeyBindingHelper.registerKeyBinding(CONTROL_WORLD);
		KeyBindingHelper.registerKeyBinding(ADJUST_WORLD);
		KeyBindingHelper.registerKeyBinding(PLAY_PAUSE);
		KeyBindingHelper.registerKeyBinding(CLICK_AIM);
		KeyBindingHelper.registerKeyBinding(SCROLL_UP);
		KeyBindingHelper.registerKeyBinding(SCROLL_DOWN);
		KeyBindingHelper.registerKeyBinding(WATCH);
	}
	private Keys() { }
}
