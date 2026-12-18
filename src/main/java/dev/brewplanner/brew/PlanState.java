package dev.brewplanner.brew;

import dev.brewplanner.config.BrewPlannerConfig;
import java.util.ArrayList;
import java.util.List;

/** What the planner and the stand guide share while the game runs. */
public final class PlanState {
	/** The potion picked in the planner (a {@link Catalog.Brew} key). */
	public static String targetKey;
	/** How many bottles to brew. */
	public static int bottles = BrewPlannerConfig.get().defaultBottles;
	/** Which container tab (potion, splash, lingering, ...) the planner shows. */
	public static int containerIndex;
	/** Text typed into the planner to filter potions. */
	public static String search = "";

	/** The plan the stand guide follows, or null. */
	public static Plan following;
	/** Batches finished for the plan being followed. */
	public static int batchesDone;

	/** Stacks seen in chests within reach at the last scan. Cleared when they may have moved. */
	public static final List<Stock.ChestStack> chestStacks = new ArrayList<>();

	private PlanState() {}

	public static void follow(Plan plan) {
		following = plan;
		batchesDone = 0;
	}

	public static void stopFollowing() {
		following = null;
		batchesDone = 0;
	}

	public static boolean finished() {
		return following != null && batchesDone >= following.batches;
	}
}
