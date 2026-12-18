package dev.brewplanner.gui;

import dev.brewplanner.auto.Automation;
import dev.brewplanner.auto.Reach;
import dev.brewplanner.config.BrewPlannerConfig;
import dev.brewplanner.config.ChestRoles;
import dev.brewplanner.mixin.ContainerScreenAccessor;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * A small panel beside an open chest, barrel or shulker box: mark what it's for (ingredients, bottles, fuel,
 * finished potions). Automation then takes each kind only from chests marked for it, and stores potions in the
 * potions chest. Shown while automation is on.
 */
public final class ChestRolePanel {
	private static final int WIDTH = 132, ROW = 18;

	private static final Ui.Hits HITS = new Ui.Hits();
	private static final java.util.Map<net.minecraft.client.gui.screens.Screen, BlockPos> OPENED = new java.util.WeakHashMap<>();
	private static int panelX, panelY, panelW, panelH;

	private ChestRolePanel() {}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof ContainerScreen || screen instanceof ShulkerBoxScreen)) return;
			if (!Automation.enabled() || !BrewPlannerConfig.get().chestPanel || !BrewPlannerConfig.get().useChests) return;
			// A screen can be set up more than once (resizes): remember where it is the first time.
			BlockPos pos = OPENED.computeIfAbsent(screen, s -> Reach.openedStorage(client));
			if (pos == null) return;
			AbstractContainerScreen<?> container = (AbstractContainerScreen<?>) screen;
			panelW = 0;
			ScreenEvents.afterExtract(screen).register((s, g) -> extract(container, g, pos));
			ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
				if (!Ui.inside(event.x(), event.y(), panelX, panelY, panelW, panelH)) return true;
				if (HITS.click(event.x(), event.y(), event.button())) Ui.clickSound();
				return false;
			});
		});
	}

	/** Whether the panel was drawn in the last frame. For the game test. */
	public static boolean shown() {
		return System.currentTimeMillis() - lastDrawn < 500;
	}

	private static long lastDrawn;

	private static void extract(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, BlockPos pos) {
		HITS.clear();
		lastDrawn = System.currentTimeMillis();
		Font font = Minecraft.getInstance().font;
		ContainerScreenAccessor acc = (ContainerScreenAccessor) screen;
		int left = acc.brewplanner$leftPos(), top = acc.brewplanner$topPos(), iw = acc.brewplanner$imageWidth();
		int rightSpace = screen.width - (left + iw) - 6;
		int leftSpace = left - 6;
		boolean right = rightSpace >= WIDTH || rightSpace >= leftSpace;
		panelW = Math.max(100, Math.min(WIDTH, right ? rightSpace : leftSpace));
		panelX = right ? Math.min(left + iw + 4, screen.width - panelW - 2) : Math.max(2, left - panelW - 4);
		panelY = top;
		int x = panelX, y = panelY, w = panelW;

		Set<ChestRoles.Role> roles = ChestRoles.get(pos);
		List<FormattedCharSequence> hint = font.split(Component.translatable(roles.isEmpty()
			? "brewplanner.chest.hint" : "brewplanner.chest.hint_marked"), w - 12);
		ChestRoles.Role[] all = ChestRoles.Role.values();
		panelH = 22 + 12 + all.length * ROW + 4 + hint.size() * 10 + 6;
		Ui.box(g, x, y, w, panelH, Ui.BG, Ui.BORDER);
		String title = Component.translatable("brewplanner.title").getString();
		g.text(font, Ui.fit(font, title, w - 12), x + 6, y + 6, Ui.ACCENT, false);
		g.fill(x + 1, y + 17, x + w - 1, y + 18, Ui.BORDER);
		int cy = y + 22;
		g.text(font, Ui.fit(font, Component.translatable("brewplanner.chest.question").getString(), w - 12), x + 6, cy, Ui.MUTED, false);
		cy += 12;
		for (ChestRoles.Role role : all) {
			boolean on = roles.contains(role);
			boolean hover = Ui.inside(g.mouseX(), g.mouseY(), x + 4, cy, w - 8, ROW - 1);
			Ui.box(g, x + 4, cy, w - 8, ROW - 1, on ? Ui.ACCENT_SOFT : hover ? Ui.PANEL_HI : Ui.PANEL, on ? Ui.ACCENT : Ui.BORDER);
			g.item(role.icon(), x + 6, cy);
			g.text(font, Ui.fit(font, Component.translatable("brewplanner.chest.role." + role.key()).getString(), w - 44), x + 25, cy + 5,
				on ? Ui.TEXT : Ui.MUTED, false);
			int bx = x + w - 17, by = cy + 4;
			Ui.box(g, bx, by, 9, 9, on ? Ui.ACCENT : Ui.PANEL_HI, on ? Ui.ACCENT : Ui.BORDER_HI);
			if (on) g.fill(bx + 3, by + 3, bx + 6, by + 6, 0xFF1C0F22);
			HITS.add(x + 4, cy, w - 8, ROW - 1, b -> ChestRoles.toggle(pos, role));
			if (hover) {
				g.setComponentTooltipForNextFrame(font, List.of(Component.translatable("brewplanner.chest.role." + role.key() + ".hint")),
					g.mouseX(), g.mouseY());
			}
			cy += ROW;
		}
		cy += 4;
		for (var line : hint) {
			g.text(font, line, x + 6, cy, Ui.FAINT, false);
			cy += 10;
		}
	}
}
