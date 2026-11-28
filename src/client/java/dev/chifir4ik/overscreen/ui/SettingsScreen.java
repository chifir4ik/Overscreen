package dev.chifir4ik.overscreen.ui;

import dev.chifir4ik.overscreen.compat.BaseScreen;
import dev.chifir4ik.overscreen.compat.Gfx;
import dev.chifir4ik.overscreen.config.Config;
import dev.chifir4ik.overscreen.hud.WorldPlayer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.List;

/** Settings in eight tabs, so nothing has to scroll. Left click: next / toggle, right click: back / reset to default. */
public final class SettingsScreen extends BaseScreen {
	private static final int[] ACCENTS = { 0xFF7C5CFF, 0xFFFF3B3B, 0xFF3FA9F5, 0xFF4CD08A, 0xFFFFB347, 0xFFFF6AD5, 0xFFE8E8F0 };
	private static final String[] TABS = { "Захват", "HUD", "Мир", "Угол", "Рамки", "Клики", "Вид", "О моде" };
	private static final String[] EDGE_NAMES = { "резкие", "плавный переход", "пиксельный переход" };
	private static final String[] FRAME_NAMES = { "нет", "простая", "неон", "пиксельная", "двойная" };
	private static final String[] SCROLL_NAMES = { "стрелки ↑↓", "сообщение колеса", "полоса прокрутки", "настоящее колесо" };
	private static final String[] CLICK_NAMES = { "надёжные", "фоновые" };
	private static final Config D = new Config();          // defaults, for the tick on the sliders and the right-click reset
	private static int tab;                                // remembered between openings

	public static final String DEVELOPER = "chifir4ik";
	public static final String DISCLAIMER = "Разработчик " + DEVELOPER + " не несёт ответственности за то, что пользователи выводят на экран через мод, "
		+ "и за всё, что при этом происходит. Мод только показывает окно, которое игрок открыл сам.";

	private final Screen parent;
	private final List<Widget> widgets = new ArrayList<>();
	private int px, py, pw, ph;

	public SettingsScreen(Screen parent) { super("Settings"); this.parent = parent; }

	@Override protected void init() {
		widgets.clear();
		Config c = Config.get();
		pw = Math.min(470, this.width - 24); ph = Math.min(this.height - 24, 300);
		px = (this.width - pw) / 2; py = (this.height - ph) / 2;
		int x = px + 16, w = pw - 32, y = py + 62;

		// tabs
		int tw = (pw - 32 - (TABS.length - 1) * 4) / TABS.length;
		for (int i = 0; i < TABS.length; i++) {
			final int idx = i;
			widgets.add(new Widget.Button(TABS[i], tab == i, () -> { tab = idx; init(); }).hint("Вкладка настроек").bounds(x + i * (tw + 4), py + 28, tw, 20));
		}

		switch (tab) {
			case 0 -> {
				widgets.add(new Widget.Slider("Частота кадров захвата", 5, 60, " fps", () -> c.fps, v -> c.fps = v).def(D.fps)
					.hint("Выше: плавнее, но тяжелее для ПК. ПКМ: сбросить.").bounds(x, y, w, 20)); y += 32;
				widgets.add(new Widget.Slider("Скорость прокрутки", 1, 10, "", () -> c.scrollSpeed, v -> c.scrollSpeed = v).def(D.scrollSpeed)
					.hint("Сколько прокручивается за один щелчок колеса. ПКМ: сбросить.").bounds(x, y, w, 20)); y += 32;
				widgets.add(new Widget.Button(() -> "Колесо мыши: " + SCROLL_NAMES[c.scrollMode], false,
					() -> { c.scrollMode = (c.scrollMode + 1) % SCROLL_NAMES.length; Config.save(); })
					.alt(() -> { c.scrollMode = (c.scrollMode + SCROLL_NAMES.length - 1) % SCROLL_NAMES.length; Config.save(); })
					.hint("Настоящее колесо работает везде: окно на миг невидимо выходит вперёд. Остальные способы только для особых случаев. ПКМ: назад.").bounds(x, y, w, 22)); y += 28;
				widgets.add(new Widget.Button(() -> "Клики мыши: " + CLICK_NAMES[c.clickMode], false,
					() -> { c.clickMode = (c.clickMode + 1) % CLICK_NAMES.length; Config.save(); })
					.alt(() -> { c.clickMode = (c.clickMode + CLICK_NAMES.length - 1) % CLICK_NAMES.length; Config.save(); })
					.hint("Надёжные: окно браузера на миг выходит вперёд и кликает по-настоящему. Фоновые: без мигания, но работают не везде.").bounds(x, y, w, 22));
			}
			case 1 -> {
				widgets.add(new Widget.Toggle("Плеер на HUD", () -> c.hudEnabled, v -> { c.hudEnabled = v; Config.save(); }).hint("Картинка поверх игры. Клавиша J.").bounds(x, y, w, 18)); y += 26;
				widgets.add(new Widget.Slider("Размер", 10, 60, "%", () -> c.hudWidth, v -> c.hudWidth = v).def(D.hudWidth).hint("Ширина в процентах экрана. ПКМ: сбросить.").bounds(x, y, w, 20)); y += 30;
				widgets.add(new Widget.Slider("Позиция X", 0, 100, "%", () -> c.hudX, v -> c.hudX = v).def(D.hudX).hint("Положение по горизонтали. ПКМ: сбросить.").bounds(x, y, w / 2 - 6, 20));
				widgets.add(new Widget.Slider("Позиция Y", 0, 100, "%", () -> c.hudY, v -> c.hudY = v).def(D.hudY).hint("Положение по вертикали. ПКМ: сбросить.").bounds(x + w / 2 + 6, y, w / 2 - 6, 20)); y += 30;
				widgets.add(new Widget.Slider("Прозрачность", 20, 100, "%", () -> c.hudOpacity, v -> c.hudOpacity = v).def(D.hudOpacity).hint("Насколько картинка просвечивает. ПКМ: сбросить.").bounds(x, y, w, 20));
			}
			case 2 -> {
				widgets.add(new Widget.Toggle("Экран в мире", () -> c.worldEnabled, v -> { c.worldEnabled = v; Config.save(); }).hint("Экран, который парит в мире. Клавиша H.").bounds(x, y, w, 18)); y += 24;
				widgets.add(new Widget.Button(() -> c.worldFollow ? "Режим: следует за мной" : "Режим: закреплён на месте", true,
					() -> { if (c.worldFollow) WorldPlayer.pinHere(); else WorldPlayer.togglePin(); })
					.hint("Следует: плывёт за тобой. Закреплён: стоит на месте, вокруг можно ходить. Расстояние и высота работают в обоих режимах. Клавиша G.").bounds(x, y, w / 2 + 40, 22));
				widgets.add(new Widget.Button("Поставить здесь", false, WorldPlayer::pinHere).hint("Закрепить экран там, где он сейчас.").bounds(x + w / 2 + 46, y, w / 2 - 46, 22)); y += 30;
				widgets.add(new Widget.FSlider("Расстояние", 2, 60, 0.5, " бл.", () -> c.worldDistance, v -> c.worldDistance = v).def(D.worldDistance).hint("Как далеко от тебя экран. Работает сразу, в любом режиме. ПКМ: сбросить.").bounds(x, y, w / 2 - 6, 20));
				widgets.add(new Widget.FSlider("Высота", -10, 20, 0.1, " бл.", () -> c.worldHeight, v -> c.worldHeight = v).def(D.worldHeight).hint("Высота центра экрана над уровнем глаз. Работает сразу. ПКМ: сбросить.").bounds(x + w / 2 + 6, y, w / 2 - 6, 20)); y += 30;
				widgets.add(new Widget.FSlider("Сдвиг вбок", -30, 30, 0.1, " бл.", () -> c.worldSide, v -> c.worldSide = v).def(D.worldSide).hint("Левее (минус) или правее (плюс) от направления взгляда. ПКМ: сбросить.").bounds(x, y, w / 2 - 6, 20));
				widgets.add(new Widget.FSlider("Ширина экрана", 1, 60, 0.5, " бл.", () -> c.worldSize, v -> c.worldSize = v).def(D.worldSize).hint("Размер экрана в блоках. ПКМ: сбросить.").bounds(x + w / 2 + 6, y, w / 2 - 6, 20)); y += 30;
				widgets.add(new Widget.Slider("Прозрачность", 20, 100, "%", () -> c.worldOpacity, v -> c.worldOpacity = v).def(D.worldOpacity).hint("Насколько экран просвечивает. ПКМ: сбросить.").bounds(x, y, w / 2 - 6, 20));
				widgets.add(new Widget.Slider("Сила сквозь блоки", 5, 100, "%", () -> c.seeThroughAlpha, v -> c.seeThroughAlpha = v).def(D.seeThroughAlpha).hint("Насколько ярко видно экран за блоками. ПКМ: сбросить.").bounds(x + w / 2 + 6, y, w / 2 - 6, 20)); y += 30;
				widgets.add(new Widget.Toggle("Видно сквозь блоки", () -> c.worldSeeThrough, v -> { c.worldSeeThrough = v; Config.save(); }).hint("За стенами и землёй виден слабый «призрак» экрана. Сам экран, воду и облака это не портит.").bounds(x, y, w, 18));
			}
			case 3 -> {
				widgets.add(new Widget.FSlider("Поворот", -180, 180, 1, "°", () -> c.worldYaw, v -> c.worldYaw = v).def(D.worldYaw).hint("Довернуть экран влево / вправо. Лучше всего крутить мышью: кнопка ниже. ПКМ: сбросить.").bounds(x, y, w / 2 - 6, 20));
				widgets.add(new Widget.FSlider("Наклон", -80, 80, 1, "°", () -> c.worldTilt, v -> c.worldTilt = v).def(D.worldTilt).hint("Верх экрана назад (плюс) или вперёд (минус), как у ноутбука. ПКМ: сбросить.").bounds(x + w / 2 + 6, y, w / 2 - 6, 20)); y += 30;
				widgets.add(new Widget.FSlider("Крен", -90, 90, 1, "°", () -> c.worldRoll, v -> c.worldRoll = v).def(D.worldRoll).hint("Повернуть картинку в её плоскости, как наклонённую голову. ПКМ: сбросить.").bounds(x, y, w / 2 - 6, 20));
				widgets.add(new Widget.Button("Сбросить положение", false, () -> { c.resetWorldPose(); Config.save(); }).hint("Расстояние, высота, сдвиг, ширина и все углы обратно по умолчанию.").bounds(x + w / 2 + 6, y, w / 2 - 6, 22)); y += 30;
				widgets.add(new Widget.Button("Крутить мышью (клавиша U)", true, () -> Minecraft.getInstance().gui.setScreen(new WorldAdjustScreen(this)))
					.hint("Открывает экран в мире: ЛКМ-перетаскивание крутит и наклоняет, ПКМ двигает, колесо меняет расстояние.").bounds(x, y, w, 22)); y += 30;
				widgets.add(new Widget.Toggle("Парение", () -> c.worldFloat, v -> { c.worldFloat = v; Config.save(); }).hint("Лёгкое покачивание и дрейф экрана. Отдельно от анимации появления.").bounds(x, y, w, 18)); y += 24;
				widgets.add(new Widget.Slider("Сила парения", 0, 200, "%", () -> c.floatAmp, v -> c.floatAmp = v).def(D.floatAmp).hint("Насколько сильно экран качается. ПКМ: сбросить.").bounds(x, y, w / 2 - 6, 20));
				widgets.add(new Widget.Slider("Скорость парения", 20, 300, "%", () -> c.floatSpeed, v -> c.floatSpeed = v).def(D.floatSpeed).hint("Как быстро экран качается. ПКМ: сбросить.").bounds(x + w / 2 + 6, y, w / 2 - 6, 20)); y += 30;
				widgets.add(new Widget.Toggle("Анимация появления", () -> c.animations, v -> { c.animations = v; Config.save(); }).hint("Экран вылетает снизу и вырастает. Не зависит от парения.").bounds(x, y, w, 18));
			}
			case 4 -> {
				widgets.add(new Widget.Button(() -> "Края картинки: " + EDGE_NAMES[c.worldEdge], true,
					() -> { c.worldEdge = (c.worldEdge + 1) % EDGE_NAMES.length; Config.save(); })
					.alt(() -> { c.worldEdge = (c.worldEdge + EDGE_NAMES.length - 1) % EDGE_NAMES.length; Config.save(); })
					.hint("Резкие, плавно растворяются в мир или рассыпаются пикселями. Экран в мире. ПКМ: назад.").bounds(x, y, w, 22)); y += 28;
				widgets.add(new Widget.Slider("Ширина перехода", 2, 40, "%", () -> c.edgeSoft, v -> c.edgeSoft = v).def(D.edgeSoft).hint("Насколько далеко от края идёт переход. ПКМ: сбросить.").bounds(x, y, w, 20)); y += 30;
				widgets.add(new Widget.Button(() -> "Рамка экрана в мире: " + FRAME_NAMES[c.worldFrame], true,
					() -> { c.worldFrame = (c.worldFrame + 1) % FRAME_NAMES.length; Config.save(); })
					.alt(() -> { c.worldFrame = (c.worldFrame + FRAME_NAMES.length - 1) % FRAME_NAMES.length; Config.save(); })
					.hint("Простая, неоновое свечение, пиксельные блоки, двойная линия. ПКМ: назад.").bounds(x, y, w, 22)); y += 28;
				widgets.add(new Widget.Slider("Толщина рамки", 1, 12, "", () -> c.frameWidth, v -> c.frameWidth = v).def(D.frameWidth).hint("Толщина рамки экрана в мире. ПКМ: сбросить.").bounds(x, y, w, 20)); y += 30;
				widgets.add(new Widget.Toggle("Радужная рамка", () -> c.frameRainbow, v -> { c.frameRainbow = v; Config.save(); }).hint("Переливается вместо цвета акцента.").bounds(x, y, w, 18)); y += 24;
				widgets.add(new Widget.Button(() -> "Рамка HUD и окна: " + FRAME_NAMES[c.hudFrame], false,
					() -> { c.hudFrame = (c.hudFrame + 1) % FRAME_NAMES.length; Config.save(); })
					.alt(() -> { c.hudFrame = (c.hudFrame + FRAME_NAMES.length - 1) % FRAME_NAMES.length; Config.save(); })
					.hint("Те же стили для плеера на HUD и окна мода. ПКМ: назад.").bounds(x, y, w, 22));
			}
			case 5 -> {
				widgets.add(new Widget.Slider("Сдвиг клика по X", -40, 40, " px", () -> c.clickOffsetX, v -> c.clickOffsetX = v).def(D.clickOffsetX)
					.hint("Клики попадают левее или правее нужного? Сдвинь. Считается в пикселях самого браузера. ПКМ: сбросить.").bounds(x, y, w / 2 - 6, 20));
				widgets.add(new Widget.Slider("Сдвиг клика по Y", -40, 40, " px", () -> c.clickOffsetY, v -> c.clickOffsetY = v).def(D.clickOffsetY)
					.hint("Клики попадают выше или ниже нужного? Сдвинь. Считается в пикселях самого браузера. ПКМ: сбросить.").bounds(x + w / 2 + 6, y, w / 2 - 6, 20)); y += 32;
				widgets.add(new Widget.Toggle("Клик прицелом (держать X)", () -> c.aimClicks, v -> { c.aimClicks = v; Config.save(); })
					.hint("Выключено: перекрестие вообще не трогает браузер. Включено: держи X и целься, клик уйдёт в экран.").bounds(x, y, w, 18)); y += 24;
				widgets.add(new Widget.Toggle("Не мигать окном при клике", () -> c.hideClickFlash, v -> { c.hideClickFlash = v; Config.save(); })
					.hint("Надёжные клики: окно браузера на миг выходит вперёд, но делаем его невидимым.").bounds(x, y, w, 18)); y += 24;
				widgets.add(new Widget.Toggle("Кольцо-курсор на экране в мире", () -> c.worldCursor, v -> { c.worldCursor = v; Config.save(); })
					.hint("Показывает на экране в мире точку, куда попадёт клик.").bounds(x, y, w, 18)); y += 24;
				widgets.add(new Widget.Toggle("Экран замирает, пока целишься", () -> c.freezeOnAim, v -> { c.freezeOnAim = v; Config.save(); })
					.hint("В режиме курсора (Y) экран перестаёт плавать и поворачиваться: в него проще попасть.").bounds(x, y, w, 18)); y += 24;
				widgets.add(new Widget.Toggle("Диагностика кликов", () -> c.debugClicks, v -> { c.debugClicks = v; Config.save(); })
					.hint("В окне мода: красный крест там, куда ушёл клик, и цифры (размеры, DPI, попал ли клик в браузер).").bounds(x, y, w, 18));
			}
			case 6 -> {
				widgets.add(new Widget.Toggle("Скруглённые углы", () -> c.rounded, v -> { c.rounded = v; Config.save(); }).hint("Скругление кнопок и панелей.").bounds(x, y, w, 18)); y += 30;
				widgets.add(new Widget.Slider("Затемнение фона", 0, 100, "%", () -> c.dim, v -> c.dim = v).def(D.dim).hint("Насколько тёмный фон за окном мода. ПКМ: сбросить.").bounds(x, y, w, 20)); y += 30;
				for (int i = 0; i < ACCENTS.length; i++) widgets.add(new Swatch(ACCENTS[i]).hint("Цвет акцента").bounds(x + i * 34, y + 12, 28, 16));
			}
			default -> { }
		}
		widgets.add(new Widget.Button("Готово", true, this::onClose).bounds(px + pw - 96, py + ph - 32, 80, 22));
	}

	@Override protected void draw(Gfx g, int mx, int my) {
		g.fill(0, 0, this.width, this.height, Theme.veil());
		g.panel(px, py, pw, ph, Theme.PANEL, Config.get().rounded);
		g.fill(px, py, px + pw, py + 3, Theme.accent());
		g.text("Настройки Overscreen", px + 16, py + 10, Theme.TEXT);
		if (tab == 6) g.text("Цвет акцента", px + 16, py + 62 + 30 + 30, Theme.MUTED);
		if (tab == 7) drawAbout(g);
		String hint = "";
		for (Widget w : widgets) { w.render(g, mx, my); if (w.hovered() && !w.hintText().isEmpty()) hint = w.hintText(); }
		if (tab != 7 && hint.isEmpty()) hint = "ЛКМ: далее / переключить · ПКМ: назад / сбросить по умолчанию";
		int hy = py + ph - 58;
		for (String line : wrap(g, hint, pw - 32)) { g.text(line, px + 16, hy, Theme.MUTED); hy += 10; }
	}

	private void drawAbout(Gfx g) {
		int x = px + 16, y = py + 60, w = pw - 32;
		String ver = FabricLoader.getInstance().getModContainer("overscreen").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("");
		g.text("Overscreen " + ver, x, y, Theme.TEXT); y += 14;
		g.text("Разработчик: " + DEVELOPER, x, y, Theme.accent()); y += 20;
		g.text("Отказ от ответственности", x, y, Theme.WARN); y += 12;
		for (String line : wrap(g, DISCLAIMER, w)) { g.text(line, x, y, Theme.MUTED); y += 10; }
	}

	private static List<String> wrap(Gfx g, String text, int maxW) {
		List<String> out = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		for (String word : text.split(" ")) {
			String t = cur.length() == 0 ? word : cur + " " + word;
			if (g.textWidth(t) > maxW && cur.length() > 0) { out.add(cur.toString()); cur = new StringBuilder(word); }
			else { cur = new StringBuilder(t); }
		}
		if (cur.length() > 0) out.add(cur.toString());
		return out;
	}

	@Override protected void mouseDown(double x, double y, int b) { for (Widget w : new ArrayList<>(widgets)) if (w.click(x, y, b)) break; }
	@Override protected void mouseDrag(double x, double y, int b) { for (Widget w : widgets) w.drag(x, y); }
	@Override protected void mouseUp(double x, double y, int b) { for (Widget w : widgets) w.release(); Config.save(); }
	@Override protected void scrolled(double x, double y, double dy) { for (Widget w : widgets) if (w.scroll(x, y, dy)) break; }
	@Override public void onClose() { Config.save(); Minecraft.getInstance().gui.setScreen(parent); }

	/** Colour dot that sets the accent colour. */
	private static final class Swatch extends Widget {
		private final int col;
		Swatch(int col) { this.col = col; this.slop = 2; }
		@Override public void render(Gfx g, int mx, int my) {
			hover = contains(mx, my);
			g.panel(x, y, w, h, col, true);
			if (Config.get().accent == col) g.fill(x + w / 2 - 3, y + h / 2 - 1, x + w / 2 + 3, y + h / 2 + 1, 0xFF101018);
			else if (hover) g.fill(x + 2, y + h - 3, x + w - 2, y + h - 2, Theme.TEXT);
		}
		@Override public boolean click(double mx, double my) {
			if (!contains(mx, my)) return false;
			Config.get().accent = col; Config.save(); return true;
		}
	}
}
