package dev.brewplanner.brew;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** How to brew {@code bottles} of a potion: the chain of brews, and everything it takes. */
public final class Plan {
	public record Step(int index, Catalog.Brew from, Catalog.Reagent reagent, Catalog.Brew to) {}

	public enum Kind { BOTTLE, REAGENT, FUEL }

	/** One line of the shopping list. */
	public record Need(Kind kind, ItemStack display, Predicate<ItemStack> matches, int need, int inInventory, int inChests) {
		public int have() {
			return inInventory + inChests;
		}

		public boolean enough() {
			return have() >= need;
		}

		/** How many still have to come out of chests. */
		public int fromChests() {
			return Math.clamp(need - inInventory, 0, inChests);
		}
	}

	public final Catalog.Brew target;
	public final Catalog.Brew start;
	public final int bottles;
	public final int batches;
	public final List<Step> steps;
	public final List<Need> needs;
	public final ItemStack fuelDisplay;

	private Plan(Catalog.Brew target, Catalog.Brew start, int bottles, List<Step> steps, List<Need> needs, ItemStack fuelDisplay) {
		this.target = target;
		this.start = start;
		this.bottles = bottles;
		this.batches = Batches.count(bottles);
		this.steps = steps;
		this.needs = needs;
		this.fuelDisplay = fuelDisplay;
	}

	/** The cheapest plan, or null if {@code target} can't be brewed from a water bottle or anything you hold. */
	public static Plan make(Catalog catalog, Catalog.Brew target, int bottles, Stock stock) {
		int batches = Batches.count(bottles);
		Map<String, Integer> starts = new HashMap<>();
		starts.put(catalog.water.key(), 0);
		Map<Catalog.Brew, Integer> held = new HashMap<>();
		for (ItemStack s : stock.inventory) count(catalog, held, s);
		for (Stock.ChestStack c : stock.chests) count(catalog, held, c.stack());
		held.forEach((b, n) -> {
			if (b != catalog.water && b != target && n >= bottles) starts.put(b.key(), 0);
		});
		List<BrewGraph.Edge> path = catalog.graph.path(starts, target.key(), r -> {
			Catalog.Reagent reagent = catalog.reagents.get(r);
			return reagent != null && stock.total(reagent::matches) >= batches ? 0 : BrewGraph.STEP / 2;
		});
		if (path == null) return null;
		List<Step> steps = new ArrayList<>();
		for (BrewGraph.Edge e : path) {
			steps.add(new Step(steps.size() + 1, catalog.brews.get(e.from()), catalog.reagents.get(e.reagent()), catalog.brews.get(e.to())));
		}
		Catalog.Brew start = steps.isEmpty() ? target : steps.getFirst().from();

		List<Need> needs = new ArrayList<>();
		if (!steps.isEmpty()) {
			Predicate<ItemStack> isStart = s -> catalog.brewOf(s) == start;
			needs.add(need(Kind.BOTTLE, start.display(), isStart, bottles, stock));
			// One reagent per batch per step; the same reagent twice in a chain adds up.
			Map<String, Integer> perReagent = new java.util.LinkedHashMap<>();
			for (Step s : steps) perReagent.merge(s.reagent().key(), batches, Integer::sum);
			perReagent.forEach((key, n) -> {
				Catalog.Reagent r = catalog.reagents.get(key);
				needs.add(need(Kind.REAGENT, r.display(), r::matches, n, stock));
			});
			ItemStack fuel = stock.fuel();
			int uses = fuel == null ? Stock.DEFAULT_FUEL_USES : Stock.fuelUses(fuel);
			ItemStack fuelDisplay = fuel == null ? new ItemStack(Items.BLAZE_POWDER) : fuel.copyWithCount(1);
			Need fuelNeed = need(Kind.FUEL, fuelDisplay, Stock::isFuel, Batches.fuelItems(steps.size() * batches, 0, uses), stock);
			// Blaze powder is fuel and a reagent: what the reagents use can't also burn.
			int reserved = 0;
			for (Need n : needs) if (n.kind() == Kind.REAGENT && n.matches().test(fuelDisplay)) reserved += n.need();
			int fromInv = Math.min(reserved, fuelNeed.inInventory());
			int fromChests = Math.min(reserved - fromInv, fuelNeed.inChests());
			needs.add(new Need(Kind.FUEL, fuelDisplay, Stock::isFuel, fuelNeed.need(), fuelNeed.inInventory() - fromInv, fuelNeed.inChests() - fromChests));
			return new Plan(target, start, bottles, steps, needs, fuelDisplay);
		}
		return new Plan(target, start, bottles, steps, needs, new ItemStack(Items.BLAZE_POWDER));
	}

	private static void count(Catalog catalog, Map<Catalog.Brew, Integer> held, ItemStack stack) {
		Catalog.Brew b = catalog.brewOf(stack);
		if (b != null) held.merge(b, stack.getCount(), Integer::sum);
	}

	private static Need need(Kind kind, ItemStack display, Predicate<ItemStack> matches, int n, Stock stock) {
		return new Need(kind, display, matches, n, stock.inInventory(matches), stock.inChests(matches));
	}

	public int brews() {
		return steps.size() * batches;
	}

	public boolean ready() {
		for (Need n : needs) if (!n.enough()) return false;
		return true;
	}

	/** Where along the chain this brew is: 0 for the start, steps.size() for the target, -1 if not on it. */
	public int indexOf(Catalog.Brew brew) {
		if (brew == null) return -1;
		if (brew == start) return 0;
		for (Step s : steps) if (s.to() == brew) return s.index();
		return -1;
	}

	public String key() {
		return target.key() + "x" + bottles;
	}
}
