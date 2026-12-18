package dev.brewplanner.auto;

import dev.brewplanner.brew.Batches;
import dev.brewplanner.brew.Catalog;
import dev.brewplanner.brew.Plan;
import dev.brewplanner.brew.PlanState;
import dev.brewplanner.brew.StandView;
import dev.brewplanner.brew.Stock;
import dev.brewplanner.config.BrewPlannerConfig;
import dev.brewplanner.config.ChestRoles;
import java.util.HashSet;
import java.util.Set;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BrewingStandScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Does the brewing for you, one click at a time: looks through chests in reach, fetches what the plan needs (from
 * chests marked for it), opens the brewing stand, runs every batch, and puts the potions away. Off unless turned on
 * in the settings. Everything goes through normal container clicks and block use, like a player would.
 */
public final class Automation {
	public enum Stage { IDLE, SCAN, FETCH, OPEN_STAND, STAND, STORE }

	private static final int OPEN_TIMEOUT = 40, SETTLE = 3, START_TIMEOUT = 60;

	private static Stage stage = Stage.IDLE;
	private static Component status;
	private static int cooldown;

	// Opening a block's container
	private static BlockPos current;
	private static int prevContainerId, waited, settled;
	private static boolean seenOpen;

	// Scan
	private static final Deque<BlockPos> queue = new ArrayDeque<>();
	private static final List<Stock.ChestStack> found = new ArrayList<>();
	private static Runnable afterScan;
	private static boolean fullRun;

	// Fetch: per chest, what to take out of it
	private record Want(Predicate<ItemStack> matches, int[] left) {}
	private static final Map<BlockPos, List<Want>> toFetch = new LinkedHashMap<>();
	private static Plan plan;

	// Stand
	private static int idleTicks;

	private Automation() {}

	public static boolean enabled() {
		return BrewPlannerConfig.get().automation;
	}

	public static boolean running() {
		return stage != Stage.IDLE;
	}

	public static Stage stage() {
		return stage;
	}

	/** The last thing automation did or why it stopped; null when there's nothing to say. */
	public static Component status() {
		return status;
	}

	private static boolean chestsAllowed() {
		return BrewPlannerConfig.get().useChests;
	}

	// ---- starting and stopping ----------------------------------------------------------------

	/** Looks inside every chest, barrel and shulker box in reach and remembers what's in them. */
	public static void scan(Runnable after) {
		Minecraft mc = Minecraft.getInstance();
		if (!enabled() || running() || mc.player == null || !claimLock()) return;
		fullRun = false;
		beginScan(mc, after);
	}

	private static void beginScan(Minecraft mc, Runnable after) {
		mc.gui.setScreen(null);
		queue.clear();
		queue.addAll(Reach.containers(mc));
		found.clear();
		afterScan = after;
		current = null;
		cooldown = 0;
		stage = Stage.SCAN;
		status = Component.translatable("brewplanner.auto.scanning");
		if (queue.isEmpty()) finishScan(mc);
	}

	/** What stops automation from starting, or null if it can. Chest contents are checked after the scan. */
	public static Component problem(Plan plan, boolean atStand) {
		Minecraft mc = Minecraft.getInstance();
		String busy = AutomationLock.otherHolder();
		if (busy != null) return Component.translatable("brewplanner.auto.busy", busy);
		if (plan == null) return Component.translatable("brewplanner.cant_brew");
		if (plan.steps.isEmpty()) return Component.translatable("brewplanner.plan.have_it");
		if (!atStand && Reach.stand(mc) == null) return Component.translatable("brewplanner.auto.no_stand");
		if (!chestsAllowed() || atStand) {
			for (Plan.Need n : plan.needs) {
				if (n.inInventory() < n.need()) return Component.translatable("brewplanner.auto.missing", n.display().getHoverName());
			}
		}
		return null;
	}

	/** Scans chests in reach (if allowed), fetches what's missing, opens the nearest stand and brews everything. */
	public static void start(Plan plan) {
		Minecraft mc = Minecraft.getInstance();
		if (!enabled() || running()) return;
		Component problem = problem(plan, false);
		if (problem != null) {
			say(problem);
			return;
		}
		if (!claimLock()) return;
		Automation.plan = plan;
		PlanState.follow(plan);
		StandView.reset();
		if (chestsAllowed()) {
			fullRun = true;
			beginScan(mc, null);
		} else {
			mc.gui.setScreen(null);
			current = null;
			stage = Stage.OPEN_STAND;
			status = Component.translatable("brewplanner.auto.opening_stand");
		}
	}

	/** Runs the rest of the plan being followed at the stand that's open now. */
	public static void runAtStand() {
		if (!enabled() || running() || PlanState.following == null) return;
		Component problem = problem(PlanState.following, true);
		if (problem != null) {
			say(problem);
			return;
		}
		if (!claimLock()) return;
		plan = PlanState.following;
		beginStand();
	}

	public static void stop(Component why) {
		Minecraft mc = Minecraft.getInstance();
		boolean inStorage = stage == Stage.SCAN || stage == Stage.FETCH || stage == Stage.STORE;
		stage = Stage.IDLE;
		current = null;
		AutomationLock.release();
		if (inStorage && mc.player != null && mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
		say(why);
	}

	/** Takes the shared automation lock, or says which of our other mods is busy. */
	private static boolean claimLock() {
		if (AutomationLock.claim()) return true;
		say(Component.translatable("brewplanner.auto.busy", AutomationLock.otherHolder()));
		return false;
	}

	private static void say(Component message) {
		status = message;
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && message != null) {
			player.sendOverlayMessage(Component.translatable("brewplanner.auto.prefix").append(message));
		}
	}

	// ---- ticking --------------------------------------------------------------------------------

	public static void tick(Minecraft mc) {
		if (stage == Stage.IDLE) {
			if (AutomationLock.held()) AutomationLock.release(); // finished on its own last tick
			return;
		}
		if (mc.player == null || mc.level == null) {
			stage = Stage.IDLE;
			AutomationLock.release();
			return;
		}
		if (stage == Stage.STAND && mc.gui.screen() instanceof BrewingStandScreen s && plan != null) {
			StandView.tick(s.getMenu(), plan, Catalog.get()); // count batches every tick, even while waiting
		}
		if (cooldown > 0) {
			cooldown--;
			return;
		}
		switch (stage) {
			case SCAN -> tickScan(mc);
			case FETCH -> tickFetch(mc);
			case OPEN_STAND -> tickOpenStand(mc);
			case STAND -> tickStand(mc);
			case STORE -> tickStore(mc);
			default -> {}
		}
	}

	private static int delay() {
		return BrewPlannerConfig.get().speed.ticks;
	}

	private enum Open { WAITING, READY, FAILED }

	/**
	 * Right-clicks {@code pos} on the first call; on later calls, says whether its container is open and its
	 * contents have arrived (READY), or it never opened (FAILED: blocked, or not a container).
	 */
	private static Open openAndWait(Minecraft mc, BlockPos pos) {
		LocalPlayer player = mc.player;
		if (current == null || !current.equals(pos)) {
			current = pos;
			prevContainerId = player.containerMenu.containerId;
			waited = 0;
			settled = 0;
			seenOpen = false;
			if (!Reach.open(mc, pos)) stop(Component.translatable("brewplanner.auto.sneaking"));
			return Open.WAITING;
		}
		AbstractContainerMenu menu = player.containerMenu;
		boolean open = menu != player.inventoryMenu && menu.containerId != prevContainerId;
		if (!open) {
			if (seenOpen) {
				stop(Component.translatable("brewplanner.auto.stopped")); // the player closed it
				return Open.WAITING;
			}
			return ++waited > OPEN_TIMEOUT ? Open.FAILED : Open.WAITING;
		}
		seenOpen = true;
		return settled++ < SETTLE ? Open.WAITING : Open.READY;
	}

	// ---- scan ---------------------------------------------------------------------------------

	private static void tickScan(Minecraft mc) {
		if (current == null) {
			if (queue.isEmpty()) {
				finishScan(mc);
				return;
			}
			openAndWait(mc, queue.poll());
			return;
		}
		Open state = openAndWait(mc, current);
		if (state == Open.FAILED) { // blocked or not openable: skip it
			current = null;
			return;
		}
		if (state != Open.READY || stage != Stage.SCAN) return;
		for (Slot slot : mc.player.containerMenu.slots) {
			if (slot.container instanceof Inventory) continue;
			ItemStack stack = slot.getItem();
			if (!stack.isEmpty()) found.add(new Stock.ChestStack(current, slot.index, stack.copy()));
		}
		mc.player.closeContainer();
		current = null;
		cooldown = delay();
	}

	private static void finishScan(Minecraft mc) {
		stage = Stage.IDLE;
		PlanState.chestStacks.clear();
		PlanState.chestStacks.addAll(found);
		long chests = found.stream().map(Stock.ChestStack::pos).distinct().count();
		if (!fullRun) {
			say(Component.translatable("brewplanner.auto.scanned", chests));
			if (afterScan != null) afterScan.run();
			return;
		}
		// "Do it for me": plan again with what the chests hold, then fetch from the right chests.
		Plan fresh = Plan.make(Catalog.get(), plan.target, plan.bottles, Stock.of(mc.player.getInventory(), usableStacks(found)));
		if (fresh == null || fresh.steps.isEmpty()) {
			say(Component.translatable("brewplanner.cant_brew"));
			return;
		}
		for (Plan.Need n : fresh.needs) {
			if (!n.enough()) {
				say(Component.translatable("brewplanner.auto.missing_n", n.need() - n.have(), n.display().getHoverName()));
				return;
			}
		}
		plan = fresh;
		PlanState.follow(fresh);
		toFetch.clear();
		int stacks = 0;
		for (Plan.Need n : fresh.needs) {
			int[] left = {n.fromChests()};
			if (left[0] <= 0) continue;
			for (Stock.ChestStack c : sources(n.kind(), found)) {
				if (left[0] <= 0) break;
				if (!n.matches().test(c.stack())) continue;
				List<Want> wants = toFetch.computeIfAbsent(c.pos(), p -> new ArrayList<>());
				if (wants.stream().noneMatch(w -> w.left == left)) wants.add(new Want(n.matches(), left));
				stacks++;
				left[0] -= c.stack().getCount();
			}
		}
		if (stacks > freeSlots(mc.player)) {
			say(Component.translatable("brewplanner.auto.need_space", stacks));
			return;
		}
		// The wants share their counters, so re-arm them for the real fetch.
		for (Plan.Need n : fresh.needs) {
			for (List<Want> wants : toFetch.values()) for (Want w : wants) if (w.matches == n.matches()) w.left[0] = n.fromChests();
		}
		current = null;
		stage = toFetch.isEmpty() ? Stage.OPEN_STAND : Stage.FETCH;
		status = Component.translatable(toFetch.isEmpty() ? "brewplanner.auto.opening_stand" : "brewplanner.auto.fetching");
	}

	/** Stacks in chests automation may take from: chests marked for potions only are left alone. */
	private static List<Stock.ChestStack> usableStacks(List<Stock.ChestStack> stacks) {
		List<Stock.ChestStack> out = new ArrayList<>();
		for (Stock.ChestStack c : stacks) {
			var roles = ChestRoles.get(c.pos());
			if (roles.size() == 1 && roles.contains(ChestRoles.Role.POTIONS)) continue;
			out.add(c);
		}
		return out;
	}

	/** Where a kind of item may come from: chests marked for it if there are any, otherwise any usable chest. */
	public static List<Stock.ChestStack> sources(Plan.Kind kind, List<Stock.ChestStack> stacks) {
		ChestRoles.Role role = switch (kind) {
			case BOTTLE -> ChestRoles.Role.BOTTLES;
			case REAGENT -> ChestRoles.Role.INGREDIENTS;
			case FUEL -> ChestRoles.Role.FUEL;
		};
		List<Stock.ChestStack> marked = new ArrayList<>();
		for (Stock.ChestStack c : stacks) if (ChestRoles.get(c.pos()).contains(role)) marked.add(c);
		return marked.isEmpty() ? usableStacks(stacks) : marked;
	}

	// ---- fetch --------------------------------------------------------------------------------

	private static void tickFetch(Minecraft mc) {
		if (current == null) {
			toFetch.values().removeIf(wants -> wants.stream().allMatch(w -> w.left[0] <= 0));
			if (toFetch.isEmpty()) {
				PlanState.chestStacks.clear(); // they've moved; scan again to see what's left
				stage = Stage.OPEN_STAND;
				status = Component.translatable("brewplanner.auto.opening_stand");
				return;
			}
			openAndWait(mc, toFetch.keySet().iterator().next());
			return;
		}
		Open state = openAndWait(mc, current);
		if (state == Open.FAILED) {
			stop(Component.translatable("brewplanner.auto.chest_closed"));
			return;
		}
		if (state != Open.READY || stage != Stage.FETCH) return;
		AbstractContainerMenu menu = mc.player.containerMenu;
		for (Want w : toFetch.getOrDefault(current, List.of())) {
			if (w.left[0] <= 0) continue;
			for (Slot slot : menu.slots) {
				if (slot.container instanceof Inventory || !w.matches.test(slot.getItem())) continue;
				w.left[0] -= slot.getItem().getCount();
				click(mc, menu, slot.index, 0, ContainerInput.QUICK_MOVE);
				cooldown = delay();
				return;
			}
			w.left[0] = 0; // nothing more of it here; the plan was checked, so another chest has it
		}
		toFetch.remove(current);
		mc.player.closeContainer();
		current = null;
		cooldown = delay();
	}

	// ---- stand --------------------------------------------------------------------------------

	private static void tickOpenStand(Minecraft mc) {
		if (current == null) {
			BlockPos stand = Reach.stand(mc);
			if (stand == null) {
				stop(Component.translatable("brewplanner.auto.no_stand"));
				return;
			}
			openAndWait(mc, stand);
			return;
		}
		Open state = openAndWait(mc, current);
		if (state == Open.FAILED || (state == Open.READY && !(mc.player.containerMenu instanceof BrewingStandMenu))) {
			stop(Component.translatable("brewplanner.auto.no_stand"));
			return;
		}
		if (state != Open.READY || stage != Stage.OPEN_STAND) return;
		current = null;
		beginStand();
	}

	private static void beginStand() {
		fullChests.clear();
		stage = Stage.STAND;
		idleTicks = 0;
		cooldown = delay();
		status = Component.translatable("brewplanner.auto.working");
	}

	private static void tickStand(Minecraft mc) {
		if (!(mc.gui.screen() instanceof BrewingStandScreen screen) || plan == null) {
			stop(Component.translatable("brewplanner.auto.stopped"));
			return;
		}
		BrewingStandMenu menu = screen.getMenu();
		Catalog catalog = Catalog.get();
		// Something on the cursor (from the player, or a click that didn't land): put it away.
		if (!menu.getCarried().isEmpty()) {
			int empty = emptyInventorySlot(menu);
			if (empty < 0) {
				stop(Component.translatable("brewplanner.auto.need_space", 1));
				return;
			}
			click(mc, menu, empty, 0, ContainerInput.PICKUP);
			cooldown = delay();
			return;
		}
		StandView.Reading r = StandView.read(menu, plan, catalog);
		int batchBottles = Batches.bottlesIn(plan.bottles, PlanState.batchesDone);
		// Top up the first batch's bottles before the first reagent goes in.
		boolean topUp = r.step() == 0 && r.bottles() > 0 && r.bottles() < batchBottles
			&& (r.next() == StandView.Next.ADD_REAGENT || r.next() == StandView.Next.ADD_FUEL);
		switch (topUp ? StandView.Next.ADD_BOTTLES : r.next()) {
			case DONE -> finishStand(mc);
			case ADD_BOTTLES -> {
				for (int i = 0; i < StandView.BOTTLE_SLOTS && i < batchBottles; i++) {
					if (!menu.getSlot(i).getItem().isEmpty()) continue;
					int from = findInInventory(menu, s -> catalog.brewOf(s) == plan.start);
					if (from < 0) {
						stop(Component.translatable("brewplanner.auto.missing", plan.start.display().getHoverName()));
						return;
					}
					placeOne(mc, menu, from, i);
					return;
				}
			}
			case WRONG_BOTTLES -> stop(Component.translatable("brewplanner.overlay.wrong_bottles"));
			case WRONG_REAGENT -> {
				click(mc, menu, StandView.REAGENT_SLOT, 0, ContainerInput.QUICK_MOVE);
				cooldown = delay();
			}
			case ADD_FUEL -> {
				Plan.Step step = plan.steps.get(r.step());
				// Don't burn the blaze powder this step needs as its reagent if there's only one.
				int from = findInInventory(menu, s -> Stock.isFuel(s) && !(step.reagent().matches(s) && s.getCount() < 2));
				if (from < 0) from = findInInventory(menu, Stock::isFuel);
				if (from < 0) {
					stop(Component.translatable("brewplanner.auto.missing", plan.fuelDisplay.getHoverName()));
					return;
				}
				placeOne(mc, menu, from, StandView.FUEL_SLOT);
			}
			case ADD_REAGENT -> {
				Plan.Step step = plan.steps.get(r.step());
				int from = findInInventory(menu, step.reagent()::matches);
				if (from < 0) {
					stop(Component.translatable("brewplanner.auto.missing", step.reagent().display().getHoverName()));
					return;
				}
				placeOne(mc, menu, from, StandView.REAGENT_SLOT);
				idleTicks = 0;
			}
			case BREWING -> {
				if (menu.getBrewingTicks() > 0) {
					idleTicks = 0;
					status = Component.translatable("brewplanner.auto.brewing", r.step() + 1, plan.steps.size(),
						PlanState.batchesDone + 1, plan.batches);
				} else if (++idleTicks > START_TIMEOUT) {
					stop(Component.translatable("brewplanner.auto.wont_brew"));
				}
			}
			case TAKE_OUT -> {
				if (emptyInventorySlot(menu) < 0) {
					stop(Component.translatable("brewplanner.auto.need_space", 1));
					return;
				}
				for (int i = 0; i < StandView.BOTTLE_SLOTS; i++) {
					if (menu.getSlot(i).getItem().isEmpty()) continue;
					click(mc, menu, i, 0, ContainerInput.QUICK_MOVE);
					cooldown = delay();
					return;
				}
			}
		}
	}

	private static void finishStand(Minecraft mc) {
		if (BrewPlannerConfig.get().storePotions && chestsAllowed()) {
			BlockPos chest = potionChest(mc);
			if (chest != null) {
				mc.player.closeContainer();
				current = null;
				stage = Stage.STORE;
				status = Component.translatable("brewplanner.auto.storing");
				cooldown = delay();
				return;
			}
		}
		stage = Stage.IDLE;
		say(Component.translatable("brewplanner.auto.done", plan.bottles, plan.target.display().getHoverName()));
	}

	/** Potions chests found full during this run; storing moves on to the next one. */
	private static final Set<BlockPos> fullChests = new HashSet<>();

	/** The potions chests found full in this run (for the game test). */
	public static Set<BlockPos> fullChests() {
		return Set.copyOf(fullChests);
	}

	/** The nearest chest in reach marked for finished potions that isn't known to be full. */
	public static BlockPos potionChest(Minecraft mc) {
		for (BlockPos p : Reach.containers(mc)) {
			if (ChestRoles.get(p).contains(ChestRoles.Role.POTIONS) && !fullChests.contains(p)) return p;
		}
		return null;
	}

	private static void tickStore(Minecraft mc) {
		if (current == null) {
			BlockPos chest = potionChest(mc);
			if (chest == null) {
				// finishStand only comes here when a potions chest exists, so every one was full
				stop(Component.translatable("brewplanner.auto.no_room", plan.bottles, plan.target.display().getHoverName()));
				return;
			}
			openAndWait(mc, chest);
			return;
		}
		Open state = openAndWait(mc, current);
		if (state == Open.FAILED) {
			stop(Component.translatable("brewplanner.auto.chest_closed"));
			return;
		}
		if (state != Open.READY || stage != Stage.STORE) return;
		AbstractContainerMenu menu = mc.player.containerMenu;
		Catalog catalog = Catalog.get();
		for (Slot slot : menu.slots) {
			if (slot.container instanceof Inventory && catalog.brewOf(slot.getItem()) == plan.target) {
				ItemStack before = slot.getItem().copy();
				click(mc, menu, slot.index, 0, ContainerInput.QUICK_MOVE);
				if (ItemStack.matches(before, slot.getItem())) {
					// nothing moved: this chest is full, try the next potions chest
					fullChests.add(current);
					mc.player.closeContainer();
					current = null;
					cooldown = delay();
					return;
				}
				cooldown = delay();
				return;
			}
		}
		mc.player.closeContainer();
		current = null;
		stage = Stage.IDLE;
		say(Component.translatable("brewplanner.auto.stored", plan.bottles, plan.target.display().getHoverName()));
	}

	// ---- clicks -------------------------------------------------------------------------------

	/** Moves one item: pick up the stack, right-click one into the slot, put the rest back. */
	private static void placeOne(Minecraft mc, AbstractContainerMenu menu, int from, int to) {
		click(mc, menu, from, 0, ContainerInput.PICKUP);
		click(mc, menu, to, 1, ContainerInput.PICKUP);
		if (!menu.getCarried().isEmpty()) click(mc, menu, from, 0, ContainerInput.PICKUP);
		cooldown = delay();
	}

	private static int findInInventory(AbstractContainerMenu menu, Predicate<ItemStack> what) {
		for (Slot slot : menu.slots) {
			if (slot.container instanceof Inventory && !slot.getItem().isEmpty() && what.test(slot.getItem())) return slot.index;
		}
		return -1;
	}

	private static int emptyInventorySlot(AbstractContainerMenu menu) {
		for (Slot slot : menu.slots) {
			if (slot.container instanceof Inventory && slot.getItem().isEmpty()) return slot.index;
		}
		return -1;
	}

	private static int freeSlots(LocalPlayer player) {
		int free = 0;
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) if (stack.isEmpty()) free++;
		return free;
	}

	private static void click(Minecraft mc, AbstractContainerMenu menu, int slot, int button, ContainerInput input) {
		mc.gameMode.handleContainerInput(menu.containerId, slot, button, input, mc.player);
	}
}
