package dev.brewplanner.brew;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BrewingFuel;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;

/** What you have to brew with: your inventory, plus what a chest scan found in reach. */
public final class Stock {
	/** A stack seen in a chest during the last scan. */
	public record ChestStack(BlockPos pos, int slot, ItemStack stack) {}

	/** Blaze powder brews 20 times; used when a fuel's count isn't a plain number we can read. */
	public static final int DEFAULT_FUEL_USES = 20;

	public final List<ItemStack> inventory = new ArrayList<>();
	public final List<ChestStack> chests = new ArrayList<>();

	public static Stock of(Inventory inv, List<ChestStack> chests) {
		Stock s = new Stock();
		for (ItemStack stack : inv.getNonEquipmentItems()) if (!stack.isEmpty()) s.inventory.add(stack);
		s.chests.addAll(chests);
		return s;
	}

	public int inInventory(Predicate<ItemStack> what) {
		int n = 0;
		for (ItemStack s : inventory) if (what.test(s)) n += s.getCount();
		return n;
	}

	public int inChests(Predicate<ItemStack> what) {
		int n = 0;
		for (ChestStack c : chests) if (what.test(c.stack())) n += c.stack().getCount();
		return n;
	}

	public int total(Predicate<ItemStack> what) {
		return inInventory(what) + inChests(what);
	}

	public static boolean isFuel(ItemStack stack) {
		return !stack.isEmpty() && stack.has(DataComponents.BREWING_FUEL);
	}

	/** Brews one item of this fuel gives. */
	public static int fuelUses(ItemStack stack) {
		BrewingFuel fuel = stack.get(DataComponents.BREWING_FUEL);
		if (fuel != null && fuel.uses() instanceof ResolvableInt.Constant c && c.value() > 0) return c.value();
		return DEFAULT_FUEL_USES;
	}

	/** The fuel you'd use: the first fuel item found, inventory first. Null if there's none at all. */
	public ItemStack fuel() {
		for (ItemStack s : inventory) if (isFuel(s)) return s;
		for (ChestStack c : chests) if (isFuel(c.stack())) return c.stack();
		return null;
	}
}
