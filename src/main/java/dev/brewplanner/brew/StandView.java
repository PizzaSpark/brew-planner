package dev.brewplanner.brew;

import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.item.ItemStack;

/**
 * Reads an open brewing stand against the plan being followed and says what to do next. It looks only at what's in
 * the stand, so it can't get out of step: whatever the bottles are tells how far along the chain they are.
 */
public final class StandView {
	public static final int BOTTLE_SLOTS = 3, REAGENT_SLOT = 3, FUEL_SLOT = 4;

	public enum Next {
		/** Put start bottles in. */
		ADD_BOTTLES,
		/** A bottle that isn't on the plan's chain, or bottles at different steps. */
		WRONG_BOTTLES,
		/** Something in the top slot that isn't this step's reagent. */
		WRONG_REAGENT,
		/** No fuel left in the stand and none in the fuel slot. */
		ADD_FUEL,
		/** Put this step's reagent in the top slot. */
		ADD_REAGENT,
		/** Wait for it. */
		BREWING,
		/** The bottles are finished: take them out. */
		TAKE_OUT,
		/** Every batch is done. */
		DONE
	}

	/** @param step the step to do next (0-based index into plan.steps), or -1 */
	public record Reading(Next next, int step, int bottles) {}

	private static boolean wasFinal;

	private StandView() {}

	public static Reading read(BrewingStandMenu menu, Plan plan, Catalog catalog) {
		int at = Integer.MAX_VALUE, highest = -1, bottles = 0;
		boolean wrong = false;
		for (int i = 0; i < BOTTLE_SLOTS; i++) {
			ItemStack stack = menu.getSlot(i).getItem();
			if (stack.isEmpty()) continue;
			bottles++;
			int index = plan.indexOf(catalog.brewOf(stack));
			if (index < 0) wrong = true;
			at = Math.min(at, index);
			highest = Math.max(highest, index);
		}
		ItemStack reagentStack = menu.getSlot(REAGENT_SLOT).getItem();
		if (bottles == 0) return new Reading(PlanState.batchesDone >= plan.batches ? Next.DONE : Next.ADD_BOTTLES, 0, 0);
		if (wrong || at != highest) return new Reading(Next.WRONG_BOTTLES, -1, bottles);
		if (at >= plan.steps.size()) return new Reading(Next.TAKE_OUT, plan.steps.size(), bottles);
		Plan.Step step = plan.steps.get(at);
		if (menu.getBrewingTicks() > 0) return new Reading(Next.BREWING, at, bottles);
		if (!reagentStack.isEmpty() && !step.reagent().matches(reagentStack)) return new Reading(Next.WRONG_REAGENT, at, bottles);
		boolean fuelSlotEmpty = menu.getSlot(FUEL_SLOT).getItem().isEmpty();
		if (menu.getFuel() <= 0 && fuelSlotEmpty) return new Reading(Next.ADD_FUEL, at, bottles);
		if (reagentStack.isEmpty()) return new Reading(Next.ADD_REAGENT, at, bottles);
		return new Reading(Next.BREWING, at, bottles); // reagent in, the stand starts next tick
	}

	/** Counts a batch as done when finished bottles leave the stand. Call every tick the stand is open. */
	public static void tick(BrewingStandMenu menu, Plan plan, Catalog catalog) {
		Reading r = read(menu, plan, catalog);
		if (r.next() == Next.TAKE_OUT) {
			wasFinal = true;
		} else if (wasFinal) {
			wasFinal = false;
			if (r.bottles() == 0 || r.next() == Next.ADD_BOTTLES) PlanState.batchesDone++;
		}
	}

	public static void reset() {
		wasFinal = false;
	}
}
