package dev.brewplanner.gui;

import dev.brewplanner.auto.Automation;
import dev.brewplanner.brew.Catalog;
import dev.brewplanner.brew.Plan;
import dev.brewplanner.brew.PlanState;
import dev.brewplanner.brew.Stock;
import dev.brewplanner.config.BrewPlannerConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.mojang.blaze3d.platform.InputConstants;

/** The planner: pick a potion, see the chain of brews and everything it takes, then follow it at a stand. */
public class PlannerScreen extends Screen {
	private static final int HEADER = 16;
	private static final int COL_A = 0, COL_B = 1, COL_C = 2;

	private final Ui.Hits hits = new Ui.Hits();
	private final int[] scroll = new int[3];
	private final int[] contentHeight = new int[3];
	private final int[][] views = new int[3][4];

	private Catalog catalog;
	private Plan plan;
	private String planInputs;
	private int ticks;
	private Component status;
	private long statusUntil;

	public PlannerScreen() {
		super(Component.translatable("brewplanner.title"));
	}

	@Override
	protected void init() {
		catalog = Catalog.get();
		PlanState.containerIndex = Math.clamp(PlanState.containerIndex, 0, Math.max(0, catalog.containers.size() - 1));
		if (PlanState.targetKey != null && !catalog.brews.containsKey(PlanState.targetKey)) PlanState.targetKey = null;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ---- state ------------------------------------------------------------------------------

	private static boolean chestsAllowed() {
		return Automation.enabled() && BrewPlannerConfig.get().useChests;
	}

	private Stock stock() {
		return Stock.of(minecraft.player.getInventory(), chestsAllowed() ? PlanState.chestStacks : List.of());
	}

	/** Plans again when the pick changes, and every half second for inventory changes. */
	private void updatePlan() {
		Catalog.Brew target = PlanState.targetKey == null ? null : catalog.brews.get(PlanState.targetKey);
		String inputs = PlanState.targetKey + "x" + PlanState.bottles + "/" + PlanState.chestStacks.size();
		if (target == null) {
			plan = null;
			planInputs = inputs;
			return;
		}
		if (!inputs.equals(planInputs) || ticks % 10 == 0) {
			plan = Plan.make(catalog, target, PlanState.bottles, stock());
			planInputs = inputs;
		}
	}

	@Override
	public void tick() {
		ticks++;
	}

	/** Public for the game test. */
	public Plan plan() {
		updatePlan();
		return plan;
	}

	/** Looks through nearby chests, then comes back here. Public for the game test. */
	public void scanChests() {
		Automation.scan(() -> minecraft.gui.setScreen(new PlannerScreen()));
	}

	/** "Do it for me". Public for the game test; false if it can't start. */
	public boolean startAutomation() {
		updatePlan();
		if (plan == null || Automation.problem(plan, false) != null) return false;
		Automation.start(plan);
		return Automation.running();
	}

	private void flash(Component message) {
		status = message;
		statusUntil = System.currentTimeMillis() + 2500;
	}

	private List<Catalog.Brew> visibleBrews() {
		if (catalog.containers.isEmpty()) return List.of();
		Item container = catalog.containers.get(PlanState.containerIndex);
		String q = PlanState.search.toLowerCase(Locale.ROOT);
		List<Catalog.Brew> out = new ArrayList<>();
		for (Catalog.Brew b : catalog.pickable(container)) {
			if (q.isEmpty() || b.name().toLowerCase(Locale.ROOT).contains(q) || b.label().toLowerCase(Locale.ROOT).contains(q)) out.add(b);
		}
		return out;
	}

	// ---- drawing ----------------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		hits.clear();
		if (catalog == null) init();
		updatePlan();

		int w = Math.min(width - 16, 580);
		int h = Math.min(height - 16, 330);
		int x0 = (width - w) / 2;
		int y0 = (height - h) / 2;
		g.fill(0, 0, width, height, Ui.SHADE);
		Ui.box(g, x0, y0, w, h, Ui.BG, Ui.BORDER);

		drawHeader(g, x0, y0, w);

		int top = y0 + 28;
		int bottom = y0 + h - 8;
		int gap = 6;
		int inner = w - 16 - 2 * gap;
		int aw = inner * 33 / 100;
		int bw = inner * 29 / 100;
		int cw = inner - aw - bw;
		int ax = x0 + 8;
		int bx = ax + aw + gap;
		int cx = bx + bw + gap;
		drawPotions(g, ax, top, aw, bottom - top);
		drawSteps(g, bx, top, bw, bottom - top);
		drawNeeds(g, cx, top, cw, bottom - top);
	}

	private void drawHeader(GuiGraphicsExtractor g, int x0, int y0, int w) {
		g.item(new ItemStack(Items.BREWING_STAND), x0 + 7, y0 + 5);
		g.text(font, title, x0 + 27, y0 + 7, Ui.ACCENT, false);
		Component gear = Component.translatable("brewplanner.settings.button");
		int gw = font.width(gear) + 14;
		int gx = x0 + w - 8 - gw;
		Ui.button(g, font, hits, gx, y0 + 5, gw, 15, gear, false, true, () -> minecraft.gui.setScreen(new SettingsScreen(this)));

		int textX = x0 + 27 + font.width(title) + 8;
		int room = gx - textX - 6;
		if (status != null && System.currentTimeMillis() < statusUntil) {
			g.text(font, Ui.fit(font, status.getString(), room), textX, y0 + 7, Ui.ACCENT, false);
		} else {
			Component source = Component.translatable(catalog.source == Catalog.Source.WORLD ? "brewplanner.source.world" : "brewplanner.source.vanilla");
			g.text(font, Ui.fit(font, source.getString(), room), textX, y0 + 7, Ui.FAINT, false);
			if (Ui.inside(g.mouseX(), g.mouseY(), textX, y0 + 5, Math.min(room, font.width(source)), 12)) {
				g.setComponentTooltipForNextFrame(font, List.of(Component.translatable(catalog.source == Catalog.Source.WORLD
					? "brewplanner.source.world.hint" : "brewplanner.source.vanilla.hint")), g.mouseX(), g.mouseY());
			}
		}
		g.fill(x0 + 1, y0 + 23, x0 + w - 1, y0 + 24, Ui.BORDER);
	}

	/** Column frame with a title; sets up the scrolled viewport and returns its top-left y offset by scroll. */
	private int beginColumn(GuiGraphicsExtractor g, int col, int x, int y, int w, int h, Component heading, int top, int footer) {
		Ui.box(g, x, y, w, h, Ui.PANEL, Ui.BORDER);
		g.text(font, heading, x + 6, y + 5, Ui.MUTED, false);
		int vx = x + 1, vy = y + HEADER + top, vw = w - 2, vh = h - HEADER - top - 1 - footer;
		views[col] = new int[] {vx, vy, vw, vh};
		int max = Math.max(0, contentHeight[col] - vh);
		scroll[col] = Math.clamp(scroll[col], 0, max);
		g.enableScissor(vx, vy, vx + vw, vy + vh);
		hits.clip(vx, vy, vx + vw, vy + vh);
		return vy - scroll[col];
	}

	private void endColumn(GuiGraphicsExtractor g, int col, int contentH) {
		g.disableScissor();
		hits.unclip();
		contentHeight[col] = contentH;
		int[] v = views[col];
		if (contentH > v[3]) {
			int barH = Math.max(12, v[3] * v[3] / contentH);
			int barY = v[1] + (v[3] - barH) * scroll[col] / Math.max(1, contentH - v[3]);
			g.fill(v[0] + v[2] - 3, barY, v[0] + v[2] - 1, barY + barH, Ui.BORDER_HI);
		}
	}

	private boolean mouseIn(GuiGraphicsExtractor g, int col) {
		int[] v = views[col];
		return Ui.inside(g.mouseX(), g.mouseY(), v[0], v[1], v[2], v[3]);
	}

	// Column A: every potion, one tab per container (potion, splash, lingering, ...)
	private void drawPotions(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		List<Catalog.Brew> brews = visibleBrews();
		Component heading = PlanState.search.isEmpty()
			? Component.translatable("brewplanner.col.potion")
			: Component.translatable("brewplanner.col.search", PlanState.search);
		int tabsH = catalog.containers.size() > 1 ? 21 : 0;
		// tabs (not scrolled)
		int tx = x + 4;
		int cy = beginColumn(g, COL_A, x, y, w, h, Component.literal(Ui.fit(font, heading.getString(), w - 12)), tabsH, 0);
		g.disableScissor();
		hits.unclip();
		for (int i = 0; i < catalog.containers.size() && tabsH > 0; i++) {
			ItemStack icon = catalog.pickable(catalog.containers.get(i)).stream().filter(b -> !Catalog.base(b)).findFirst()
				.map(Catalog.Brew::display).orElse(new ItemStack(catalog.containers.get(i)));
			boolean on = i == PlanState.containerIndex;
			boolean hover = Ui.inside(g.mouseX(), g.mouseY(), tx, y + HEADER, 20, 19);
			Ui.box(g, tx, y + HEADER, 20, 19, on ? Ui.ACCENT_SOFT : hover ? Ui.PANEL_HI : Ui.PANEL, on ? Ui.ACCENT : Ui.BORDER);
			g.item(icon, tx + 2, y + HEADER + 2);
			int index = i;
			hits.add(tx, y + HEADER, 20, 19, b -> {
				PlanState.containerIndex = index;
				scroll[COL_A] = 0;
			});
			if (hover) g.setComponentTooltipForNextFrame(font, List.of(new ItemStack(catalog.containers.get(i)).getHoverName()), g.mouseX(), g.mouseY());
			tx += 22;
		}
		if (tabsH > 0 && tx + 4 < x + w) {
			g.text(font, Ui.fit(font, Component.translatable("brewplanner.type_to_search").getString(), x + w - tx - 6), tx + 3, y + HEADER + 6, Ui.FAINT, false);
		}
		int[] v = views[COL_A];
		g.enableScissor(v[0], v[1], v[0] + v[2], v[1] + v[3]);
		hits.clip(v[0], v[1], v[0] + v[2], v[1] + v[3]);

		int row = 18;
		int ry = cy + 1;
		for (Catalog.Brew b : brews) {
			boolean on = b.key().equals(PlanState.targetKey);
			boolean hover = mouseIn(g, COL_A) && Ui.inside(g.mouseX(), g.mouseY(), x + 1, ry, w - 2, row);
			if (on) g.fill(x + 1, ry, x + w - 1, ry + row, 0x22D66BFF);
			if (hover) g.fill(x + 1, ry, x + w - 1, ry + row, Ui.HOVER);
			if (on) g.fill(x + 1, ry, x + 3, ry + row, Ui.ACCENT);
			g.item(b.display(), x + 5, ry + 1);
			int color = on ? Ui.TEXT : Catalog.base(b) ? Ui.FAINT : Ui.MUTED;
			g.text(font, Ui.fit(font, b.label(), w - 30), x + 24, ry + 5, color, false);
			hits.add(x + 1, ry, w - 2, row, btn -> {
				PlanState.targetKey = b.key();
				scroll[COL_B] = 0;
				scroll[COL_C] = 0;
			});
			if (hover) g.setTooltipForNextFrame(font, b.display(), g.mouseX(), g.mouseY());
			ry += row;
		}
		int used = brews.size() * row + 2;
		if (brews.isEmpty()) used = message(g, x, cy, w, Component.translatable("brewplanner.empty.potions"), Ui.FAINT);
		endColumn(g, COL_A, used);
	}

	// Column B: the chain of brews
	private void drawSteps(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		Component heading = plan == null ? Component.translatable("brewplanner.col.steps.none")
			: Component.translatable("brewplanner.col.steps", plan.steps.size());
		int cy = beginColumn(g, COL_B, x, y, w, h, heading, 0, 0);
		int used;
		if (PlanState.targetKey == null) {
			used = message(g, x, cy, w, Component.translatable("brewplanner.hint.pick"), Ui.FAINT);
		} else if (plan == null) {
			used = message(g, x, cy, w, Component.translatable("brewplanner.cant_brew"), Ui.BAD);
		} else if (plan.steps.isEmpty()) {
			used = message(g, x, cy, w, Component.translatable("brewplanner.plan.have_it"), Ui.GOOD);
		} else {
			int row = 22;
			int ry = cy + 2;
			// start
			g.item(plan.start.display(), x + 6, ry + 2);
			icon(g, COL_B, plan.start.display(), x + 6, ry + 2);
			Component start = Component.translatable(plan.start == catalog.water ? "brewplanner.start.water" : "brewplanner.start.yours", plan.bottles);
			g.text(font, Ui.fit(font, start.getString(), w - 32), x + 26, ry + 2, Ui.MUTED, false);
			g.text(font, Ui.fit(font, plan.start.label(), w - 32), x + 26, ry + 11, Ui.TEXT, false);
			ry += row + 2;
			for (Plan.Step s : plan.steps) {
				boolean hover = mouseIn(g, COL_B) && Ui.inside(g.mouseX(), g.mouseY(), x + 1, ry, w - 2, row);
				if (hover) g.fill(x + 1, ry, x + w - 1, ry + row, Ui.HOVER);
				Ui.box(g, x + 5, ry + 4, 14, 14, Ui.ACCENT_SOFT, Ui.ACCENT);
				g.centeredText(font, String.valueOf(s.index()), x + 12, ry + 7, Ui.ACCENT);
				g.item(s.reagent().display(), x + 22, ry + 3);
				int tx = x + 41;
				g.text(font, Ui.fit(font, s.reagent().display().getHoverName().getString(), w - 46), tx, ry + 2, Ui.MAGIC, false);
				g.text(font, Ui.fit(font, "→ " + s.to().label(), w - 46), tx, ry + 11, Ui.TEXT, false);
				if (hover) {
					ItemStack tip = Ui.inside(g.mouseX(), g.mouseY(), x + 22, ry + 3, 16, 16) ? s.reagent().display() : s.to().display();
					g.setTooltipForNextFrame(font, tip, g.mouseX(), g.mouseY());
				}
				ry += row;
			}
			used = ry - cy + 2;
		}
		endColumn(g, COL_B, used);
	}

	// Column C: what it takes, and the buttons
	private void drawNeeds(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		boolean canFollow = plan != null && !plan.steps.isEmpty();
		int footer = canFollow ? (Automation.enabled() ? 52 : 24) : 0;
		int cy = beginColumn(g, COL_C, x, y, w, h, Component.translatable("brewplanner.col.need"), 0, footer);

		// bottle count in the header: ‹ 3 ›
		g.disableScissor();
		hits.unclip();
		String count = Component.translatable("brewplanner.bottles", PlanState.bottles).getString();
		int cw = font.width(count);
		int rx = x + w - 6;
		boolean hr = Ui.inside(g.mouseX(), g.mouseY(), rx - 9, y + 2, 10, 12);
		g.text(font, "›", rx - 5, y + 5, hr ? Ui.ACCENT : Ui.MUTED, false);
		hits.add(rx - 9, y + 2, 10, 12, b -> setBottles(PlanState.bottles + (b == 1 ? 3 : 1)));
		g.text(font, count, rx - 11 - cw, y + 5, Ui.ACCENT, false);
		boolean hl = Ui.inside(g.mouseX(), g.mouseY(), rx - 22 - cw, y + 2, 10, 12);
		g.text(font, "‹", rx - 19 - cw, y + 5, hl ? Ui.ACCENT : Ui.MUTED, false);
		hits.add(rx - 22 - cw, y + 2, 10, 12, b -> setBottles(PlanState.bottles - (b == 1 ? 3 : 1)));
		int[] v = views[COL_C];
		g.enableScissor(v[0], v[1], v[0] + v[2], v[1] + v[3]);
		hits.clip(v[0], v[1], v[0] + v[2], v[1] + v[3]);

		int used;
		if (!canFollow) {
			used = message(g, x, cy, w, Component.translatable("brewplanner.hint.needs"), Ui.FAINT);
		} else {
			int row = 22;
			int ry = cy + 2;
			for (Plan.Need n : plan.needs) {
				icon(g, COL_C, n.display(), x + 5, ry + 2);
				String name = switch (n.kind()) {
					case BOTTLE -> n.display().getHoverName().getString();
					case FUEL -> Component.translatable("brewplanner.need.fuel", n.display().getHoverName()).getString();
					case REAGENT -> n.display().getHoverName().getString();
				};
				String amount = n.have() + "/" + n.need();
				int aw = font.width(amount);
				g.text(font, Ui.fit(font, name, w - 34 - aw), x + 24, ry + 2, Ui.TEXT, false);
				g.text(font, amount, x + w - 6 - aw, ry + 2, n.enough() ? Ui.GOOD : Ui.BAD, false);
				Component sub = n.fromChests() > 0 ? Component.translatable("brewplanner.need.in_chests", n.fromChests())
					: n.enough() ? Component.translatable("brewplanner.need.carried")
					: Component.translatable("brewplanner.need.short", n.need() - n.have());
				int subColor = n.fromChests() > 0 ? Ui.MAGIC : n.enough() ? Ui.FAINT : Ui.BAD;
				if (!n.enough() && n.kind() == Plan.Kind.BOTTLE && plan.start == catalog.water) {
					sub = Component.translatable("brewplanner.need.fill");
				}
				g.text(font, Ui.fit(font, sub.getString(), w - 30), x + 24, ry + 11, subColor, false);
				ry += row;
			}
			Component brews = Component.translatable("brewplanner.need.summary", plan.batches, plan.brews());
			g.text(font, Ui.fit(font, brews.getString(), w - 12), x + 6, ry + 4, Ui.FAINT, false);
			used = ry - cy + 16;
		}
		endColumn(g, COL_C, used);
		if (footer > 0) drawFooter(g, x, y + h - footer - 1, w, footer);
	}

	private void setBottles(int n) {
		PlanState.bottles = Math.clamp(n, 1, BrewPlannerConfig.MAX_BOTTLES);
	}

	private void drawFooter(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x + 1, y, x + w - 1, y + 1, Ui.BORDER);
		int by = y + 6;
		boolean following = PlanState.following != null && PlanState.following.key().equals(plan.key());
		if (Automation.enabled()) {
			Component problem = Automation.problem(plan, false);
			Component check = problem != null ? problem
				: chestsAllowed() ? Component.translatable("brewplanner.auto.ready_chests")
				: Component.translatable("brewplanner.auto.ready");
			g.text(font, Ui.fit(font, check.getString(), w - 14), x + 7, by + 2, problem == null ? Ui.GOOD : Ui.BAD, false);
			by += 13;
			int half = (w - 16) / 2;
			if (chestsAllowed()) {
				Component scan = Component.translatable(PlanState.chestStacks.isEmpty() ? "brewplanner.auto.scan" : "brewplanner.auto.rescan");
				Ui.button(g, font, hits, x + 6, by, half, 13, Component.literal(Ui.fit(font, scan.getString(), half - 6)), false,
					!Automation.running(), this::scanChests);
			}
			Component auto = Component.translatable("brewplanner.auto.start");
			Ui.button(g, font, hits, x + w - 6 - half, by, half, 13, Component.literal(Ui.fit(font, auto.getString(), half - 6)),
				problem == null, problem == null && !Automation.running(), this::startAutomation);
			by += 16;
		}
		Component label = Component.translatable(following ? "brewplanner.following" : "brewplanner.follow");
		Ui.button(g, font, hits, x + 6, by, w - 12, 13, label, following, true, () -> {
			if (following) {
				PlanState.stopFollowing();
			} else {
				PlanState.follow(plan);
				flash(Component.translatable("brewplanner.status.follow"));
			}
		});
	}

	private int message(GuiGraphicsExtractor g, int x, int y, int w, Component text, int color) {
		int ty = y + 8;
		for (var line : font.split(text, w - 14)) {
			g.text(font, line, x + 7, ty, color, false);
			ty += 10;
		}
		return ty - y + 4;
	}

	private void icon(GuiGraphicsExtractor g, int col, ItemStack stack, int x, int y) {
		g.item(stack, x, y);
		int[] v = views[col];
		if (Ui.inside(g.mouseX(), g.mouseY(), x, y, 16, 16) && Ui.inside(g.mouseX(), g.mouseY(), v[0], v[1], v[2], v[3])) {
			g.setTooltipForNextFrame(font, stack, g.mouseX(), g.mouseY());
		}
	}

	// ---- input ------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (hits.click(event.x(), event.y(), event.button())) {
			Ui.clickSound();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
		for (int col = 0; col < 3; col++) {
			int[] v = views[col];
			if (Ui.inside(mx, my, v[0], v[1], v[2], v[3])) {
				scroll[col] -= (int) Math.round(scrollY * 18);
				return true;
			}
		}
		return super.mouseScrolled(mx, my, scrollX, scrollY);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (event.isAllowedChatCharacter() && PlanState.search.length() < 30) {
			PlanState.search += event.codepointAsString();
			scroll[COL_A] = 0;
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_BACKSPACE && !PlanState.search.isEmpty()) {
			PlanState.search = PlanState.search.substring(0, PlanState.search.length() - 1);
			return true;
		}
		return super.keyPressed(event);
	}
}
