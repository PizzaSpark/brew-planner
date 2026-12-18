package dev.brewplanner.gui;

import dev.brewplanner.BrewPlannerClient;
import dev.brewplanner.auto.Automation;
import dev.brewplanner.brew.Batches;
import dev.brewplanner.brew.Catalog;
import dev.brewplanner.brew.Plan;
import dev.brewplanner.brew.PlanState;
import dev.brewplanner.brew.StandView;
import dev.brewplanner.brew.Stock;
import dev.brewplanner.config.BrewPlannerConfig;
import dev.brewplanner.mixin.ContainerScreenAccessor;
import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.BrewingStandScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * A guide panel beside the brewing stand: says what goes in next, outlines the stacks to use, and keeps up by
 * itself, since it reads how far along the bottles in the stand are.
 */
public final class StandOverlay {
	private static final int WIDTH = 160, MIN_WIDTH = 118;

	private static final Ui.Hits HITS = new Ui.Hits();
	private static int panelX, panelY, panelW, panelH;
	private static Component note;

	private StandOverlay() {}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof BrewingStandScreen stand) || !BrewPlannerConfig.get().showOverlay) return;
			note = null;
			StandView.reset();
			ScreenEvents.afterExtract(screen).register((s, g) -> extract(stand, g));
			ScreenEvents.afterTick(screen).register(s -> {
				if (PlanState.following != null && !PlanState.following.steps.isEmpty()) {
					StandView.tick(stand.getMenu(), PlanState.following, Catalog.get());
				}
			});
			ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
				if (!Ui.inside(event.x(), event.y(), panelX, panelY, panelW, panelH)) return true;
				if (HITS.click(event.x(), event.y(), event.button())) Ui.clickSound();
				return false; // never let a click on the panel reach the stand (it would drop the held item)
			});
		});
	}

	/** Follows the potion last picked in the planner, planned with what you carry. Public for the game test. */
	public static void brewPicked() {
		Minecraft mc = Minecraft.getInstance();
		Catalog catalog = Catalog.get();
		Catalog.Brew target = PlanState.targetKey == null ? null : catalog.brews.get(PlanState.targetKey);
		if (target == null) return;
		Plan plan = Plan.make(catalog, target, PlanState.bottles, Stock.of(mc.player.getInventory(), List.of()));
		if (plan == null || plan.steps.isEmpty()) {
			note = Component.translatable(plan == null ? "brewplanner.cant_brew" : "brewplanner.plan.have_it");
			return;
		}
		note = null;
		PlanState.follow(plan);
		StandView.reset();
	}

	// ---- drawing ----------------------------------------------------------------------------

	private static void extract(BrewingStandScreen screen, GuiGraphicsExtractor g) {
		HITS.clear();
		Font font = Minecraft.getInstance().font;
		ContainerScreenAccessor acc = (ContainerScreenAccessor) screen;
		int left = acc.brewplanner$leftPos(), top = acc.brewplanner$topPos();
		int iw = acc.brewplanner$imageWidth();

		int rightSpace = screen.width - (left + iw) - 6;
		int leftSpace = left - 6;
		boolean right = switch (BrewPlannerConfig.get().overlaySide) {
			case RIGHT -> true;
			case LEFT -> false;
			case AUTO -> rightSpace >= WIDTH || rightSpace >= leftSpace;
		};
		if (right) {
			panelW = Math.max(MIN_WIDTH, Math.min(WIDTH, rightSpace));
			panelX = Math.min(left + iw + 4, screen.width - panelW - 2);
		} else {
			panelW = Math.max(MIN_WIDTH, Math.min(WIDTH, leftSpace));
			panelX = Math.max(2, left - panelW - 4);
		}
		panelY = top;
		int maxH = screen.height - panelY - 4;

		Plan plan = PlanState.following;
		if (plan != null && !plan.steps.isEmpty()) {
			StandView.Reading r = StandView.read(screen.getMenu(), plan, Catalog.get());
			if (BrewPlannerConfig.get().highlightSlots) highlight(screen, g, plan, r, left, top);
			drawFollowing(screen, g, font, plan, r, maxH);
		} else {
			drawIdle(g, font);
		}
	}

	private static void highlight(BrewingStandScreen screen, GuiGraphicsExtractor g, Plan plan, StandView.Reading r, int left, int top) {
		BrewingStandMenu menu = screen.getMenu();
		Catalog catalog = Catalog.get();
		Predicate<ItemStack> use = null;
		int color = Ui.ACCENT, fillColor = 0x30D66BFF;
		switch (r.next()) {
			case ADD_BOTTLES -> use = s -> catalog.brewOf(s) == plan.start;
			case ADD_REAGENT -> {
				use = plan.steps.get(r.step()).reagent()::matches;
				color = Ui.MAGIC;
				fillColor = 0x305FD4E8;
			}
			case ADD_FUEL -> use = Stock::isFuel;
			default -> {}
		}
		for (Slot slot : menu.slots) {
			ItemStack stack = slot.getItem();
			int sx = left + slot.x - 1, sy = top + slot.y - 1;
			if (slot.container instanceof Inventory) {
				if (use != null && !stack.isEmpty() && use.test(stack)) {
					g.fill(sx + 1, sy + 1, sx + 17, sy + 17, fillColor);
					Ui.outline(g, sx, sy, 18, 18, color);
				}
				continue;
			}
			int i = slot.index;
			if (i < StandView.BOTTLE_SLOTS && !stack.isEmpty()) {
				boolean ok = r.next() != StandView.Next.WRONG_BOTTLES && plan.indexOf(catalog.brewOf(stack)) >= 0;
				Ui.outline(g, sx, sy, 18, 18, ok ? Ui.GOOD : Ui.BAD);
			} else if (i < StandView.BOTTLE_SLOTS && r.next() == StandView.Next.ADD_BOTTLES
				&& i < Batches.bottlesIn(plan.bottles, PlanState.batchesDone)) {
				Ui.outline(g, sx, sy, 18, 18, Ui.ACCENT);
			} else if (i == StandView.REAGENT_SLOT) {
				if (r.next() == StandView.Next.WRONG_REAGENT) Ui.outline(g, sx, sy, 18, 18, Ui.BAD);
				else if (r.next() == StandView.Next.ADD_REAGENT) Ui.outline(g, sx, sy, 18, 18, Ui.MAGIC);
			} else if (i == StandView.FUEL_SLOT && r.next() == StandView.Next.ADD_FUEL) {
				Ui.outline(g, sx, sy, 18, 18, Ui.ACCENT);
			}
		}
	}

	private static int header(GuiGraphicsExtractor g, Font font, int x, int y, int w, int reserved) {
		String title = Component.translatable("brewplanner.title").getString();
		if (font.width(title) <= w - 12 - reserved) g.text(font, title, x + 6, y + 6, Ui.ACCENT, false);
		g.fill(x + 1, y + 17, x + w - 1, y + 18, Ui.BORDER);
		return y + 22;
	}

	private static void drawIdle(GuiGraphicsExtractor g, Font font) {
		int x = panelX, y = panelY, w = panelW;
		Catalog.Brew picked = PlanState.targetKey == null ? null : Catalog.get().brews.get(PlanState.targetKey);
		List<FormattedCharSequence> text = font.split(Component.translatable(picked == null ? "brewplanner.overlay.idle"
			: "brewplanner.overlay.idle_picked"), w - 12);
		List<FormattedCharSequence> tip = font.split(Component.translatable("brewplanner.overlay.tip",
			BrewPlannerClient.OPEN.getTranslatedKeyMessage()), w - 12);
		List<FormattedCharSequence> noteLines = note == null ? List.of() : font.split(note, w - 12);
		int buttonH = picked == null ? 0 : 22 + 20;
		panelH = 22 + text.size() * 10 + 4 + buttonH + noteLines.size() * 10 + (noteLines.isEmpty() ? 0 : 4) + tip.size() * 10 + 6;
		Ui.box(g, x, y, w, panelH, Ui.BG, Ui.BORDER);
		int cy = header(g, font, x, y, w, 0);
		for (var line : text) {
			g.text(font, line, x + 6, cy, Ui.TEXT, false);
			cy += 10;
		}
		cy += 4;
		if (picked != null) {
			Ui.box(g, x + 4, cy, w - 8, 20, Ui.PANEL, Ui.BORDER);
			g.item(picked.display(), x + 7, cy + 2);
			tooltipIfHover(g, font, picked.display(), x + 7, cy + 2);
			g.text(font, Ui.fit(font, PlanState.bottles + " × " + picked.label(), w - 34), x + 26, cy + 6, Ui.TEXT, false);
			cy += 22;
			Ui.button(g, font, HITS, x + 6, cy, w - 12, 16, Component.translatable("brewplanner.overlay.brew_this"), true, true,
				StandOverlay::brewPicked);
			cy += 20;
		}
		for (var line : noteLines) {
			g.text(font, line, x + 6, cy, Ui.BAD, false);
			cy += 10;
		}
		if (!noteLines.isEmpty()) cy += 4;
		for (var line : tip) {
			g.text(font, line, x + 6, cy, Ui.FAINT, false);
			cy += 10;
		}
	}

	private static void drawFollowing(BrewingStandScreen screen, GuiGraphicsExtractor g, Font font, Plan plan, StandView.Reading r, int maxH) {
		int x = panelX, y = panelY, w = panelW;
		int n = plan.steps.size();
		boolean auto = Automation.enabled();
		int stepRow = 18;
		int cardH = auto ? 74 : 58;
		int listTop = 22 + 20 + cardH + 6;
		int fitRows = Math.max(1, (maxH - listTop - 6) / stepRow);
		int rows = Math.min(n, fitRows);
		panelH = Math.min(maxH, listTop + rows * stepRow + 6);
		Ui.box(g, x, y, w, panelH, Ui.BG, Ui.BORDER);
		boolean done = r.next() == StandView.Next.DONE;
		Component counter = done ? Component.translatable("brewplanner.overlay.done_short")
			: Component.translatable("brewplanner.overlay.batch", Math.min(PlanState.batchesDone + 1, plan.batches), plan.batches);
		int cy = header(g, font, x, y, w, font.width(counter) + 18);
		boolean closeHover = Ui.inside(g.mouseX(), g.mouseY(), x + w - 14, y + 3, 11, 11);
		g.text(font, "×", x + w - 11, y + 5, closeHover ? Ui.BAD : Ui.MUTED, false);
		HITS.add(x + w - 14, y + 3, 11, 11, b -> {
			if (Automation.running()) Automation.stop(Component.translatable("brewplanner.auto.stopped"));
			PlanState.stopFollowing();
		});
		g.text(font, counter, x + w - 18 - font.width(counter), y + 6, Ui.MUTED, false);

		// target
		g.item(plan.target.display(), x + 6, cy);
		tooltipIfHover(g, font, plan.target.display(), x + 6, cy);
		g.text(font, Ui.fit(font, plan.bottles + " × " + plan.target.label(), w - 32), x + 26, cy + 4, Ui.TEXT, false);
		cy += 20;

		// what to do now
		boolean good = r.next() == StandView.Next.TAKE_OUT || done;
		boolean bad = r.next() == StandView.Next.WRONG_BOTTLES || r.next() == StandView.Next.WRONG_REAGENT;
		Ui.box(g, x + 4, cy, w - 8, cardH, Ui.PANEL, good ? Ui.GOOD : bad ? Ui.BAD : Ui.BORDER);
		ItemStack icon = switch (r.next()) {
			case ADD_BOTTLES -> plan.start.display();
			case ADD_REAGENT, WRONG_REAGENT, BREWING -> plan.steps.get(Math.max(0, r.step())).reagent().display();
			case ADD_FUEL -> plan.fuelDisplay;
			case TAKE_OUT, DONE -> plan.target.display();
			default -> ItemStack.EMPTY;
		};
		if (!icon.isEmpty()) {
			g.item(icon, x + 9, cy + 5);
			tooltipIfHover(g, font, icon, x + 9, cy + 5);
		}
		Component what = instruction(plan, r, screen.getMenu());
		int ty = cy + 4;
		for (var line : font.split(what, w - 38).stream().limit(3).toList()) {
			g.text(font, line, x + 29, ty, bad ? Ui.BAD : good ? Ui.GOOD : Ui.TEXT, false);
			ty += 10;
		}
		if (r.next() == StandView.Next.BREWING && screen.getMenu().getBrewingTicks() > 0) {
			int total = 400;
			int left = screen.getMenu().getBrewingTicks();
			int bw = w - 20;
			g.fill(x + 10, cy + 36, x + 10 + bw, cy + 38, Ui.BORDER);
			g.fill(x + 10, cy + 36, x + 10 + bw * Math.clamp(total - left, 0, total) / total, cy + 38, Ui.MAGIC);
		}
		boolean working = Automation.running() && Automation.status() != null;
		if (working) g.text(font, Ui.fit(font, Automation.status().getString(), w - 20), x + 10, cy + 42, Ui.ACCENT, false);
		if (done) {
			Ui.button(g, font, HITS, x + 10, cy + cardH - 17, w - 20, 13, Component.translatable("brewplanner.overlay.clear"), false, true,
				PlanState::stopFollowing);
		} else if (auto) {
			boolean running = Automation.running();
			Component label = Component.translatable(running ? "brewplanner.auto.stop" : "brewplanner.auto.here");
			Ui.button(g, font, HITS, x + 10, cy + cardH - 17, w - 20, 13, label, !running, true, () -> {
				if (running) Automation.stop(Component.translatable("brewplanner.auto.stopped"));
				else Automation.runAtStand();
			});
		}

		// every step
		int ly = cy + cardH + 6;
		int current = r.next() == StandView.Next.TAKE_OUT || done ? n : Math.max(0, r.step());
		int first = Math.max(0, Math.min(current - 1, n - rows));
		for (int i = first; i < first + rows; i++) {
			Plan.Step s = plan.steps.get(i);
			boolean now = i == current && r.next() != StandView.Next.ADD_BOTTLES;
			boolean past = i < current;
			if (now) g.fill(x + 4, ly, x + w - 4, ly + stepRow, 0x22D66BFF);
			g.text(font, past ? "✔" : String.valueOf(s.index()), x + 7, ly + 5, past ? Ui.GOOD : now ? Ui.ACCENT : Ui.FAINT, false);
			g.item(s.reagent().display(), x + 18, ly + 1);
			g.text(font, "→", x + 36, ly + 5, Ui.FAINT, false);
			g.item(s.to().display(), x + 44, ly + 1);
			tooltipIfHover(g, font, s.reagent().display(), x + 18, ly + 1);
			tooltipIfHover(g, font, s.to().display(), x + 44, ly + 1);
			g.text(font, Ui.fit(font, s.to().label(), w - 70), x + 63, ly + 5, past ? Ui.FAINT : Ui.MUTED, false);
			if (past) g.fill(x + 16, ly, x + 62, ly + stepRow, 0x88101318);
			ly += stepRow;
		}
	}

	private static Component instruction(Plan plan, StandView.Reading r, BrewingStandMenu menu) {
		return switch (r.next()) {
			case ADD_BOTTLES -> Component.translatable("brewplanner.overlay.add_bottles",
				Batches.bottlesIn(plan.bottles, PlanState.batchesDone), plan.start.display().getHoverName());
			case WRONG_BOTTLES -> Component.translatable("brewplanner.overlay.wrong_bottles");
			case WRONG_REAGENT -> Component.translatable("brewplanner.overlay.wrong_reagent",
				menu.getSlot(StandView.REAGENT_SLOT).getItem().getHoverName());
			case ADD_FUEL -> Component.translatable("brewplanner.overlay.add_fuel", plan.fuelDisplay.getHoverName());
			case ADD_REAGENT -> Component.translatable("brewplanner.overlay.add_reagent", r.step() + 1,
				plan.steps.get(r.step()).reagent().display().getHoverName());
			case BREWING -> Component.translatable("brewplanner.overlay.brewing", r.step() + 1, plan.steps.size(),
				(menu.getBrewingTicks() + 19) / 20);
			case TAKE_OUT -> PlanState.batchesDone + 1 < plan.batches
				? Component.translatable("brewplanner.overlay.take_out_more", plan.batches - PlanState.batchesDone - 1)
				: Component.translatable("brewplanner.overlay.take_out");
			case DONE -> Component.translatable("brewplanner.overlay.done", plan.bottles, plan.target.display().getHoverName());
		};
	}

	private static void tooltipIfHover(GuiGraphicsExtractor g, Font font, ItemStack stack, int x, int y) {
		if (Ui.inside(g.mouseX(), g.mouseY(), x, y, 16, 16)) g.setTooltipForNextFrame(font, stack, g.mouseX(), g.mouseY());
	}
}
