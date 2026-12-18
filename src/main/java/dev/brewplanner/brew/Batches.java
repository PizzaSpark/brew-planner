package dev.brewplanner.brew;

/** How many trips through the stand a number of bottles takes, and how much fuel that burns. No Minecraft classes. */
public final class Batches {
	/** A brewing stand holds three bottles. */
	public static final int PER_BATCH = 3;

	private Batches() {}

	public static int count(int bottles) {
		return Math.max(0, (bottles + PER_BATCH - 1) / PER_BATCH);
	}

	/** Bottles in batch {@code index} (0-based) of {@code bottles} in all. */
	public static int bottlesIn(int bottles, int index) {
		return Math.clamp(bottles - index * PER_BATCH, 0, PER_BATCH);
	}

	/**
	 * Fuel items to add, given the brews still to do and the brews left in the stand's current fuel.
	 * @param usesPerItem brews one fuel item gives (20 for blaze powder)
	 */
	public static int fuelItems(int brews, int fuelInStand, int usesPerItem) {
		int short_ = brews - Math.max(0, fuelInStand);
		if (short_ <= 0) return 0;
		int uses = Math.max(1, usesPerItem);
		return (short_ + uses - 1) / uses;
	}
}
