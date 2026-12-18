package dev.brewplanner.brew;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.BrewingRecipe;
import net.minecraft.world.item.crafting.PotionIngredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Every potion the brewing stand can make, read from the game's brewing recipes. In singleplayer these are the
 * world's own recipes (data packs and mods included). On a server the client never receives them, so we fall
 * back to the vanilla recipes shipped inside the game.
 */
public final class Catalog {
	private static final Logger LOGGER = LoggerFactory.getLogger("brew-planner");

	public enum Source { WORLD, VANILLA }

	/** A brewable potion (or the water bottle everything starts from). */
	public record Brew(String key, ItemStack display) {
		public String name() {
			return display.getHoverName().getString();
		}

		/** Short label: the effects with level and time ("Strength II (1:30)"), or the name for potions without any. */
		public String label() {
			PotionContents c = display.get(DataComponents.POTION_CONTENTS);
			if (c == null || !c.hasEffects()) return name();
			float scale = display.getOrDefault(DataComponents.POTION_DURATION_SCALE, 1.0F);
			StringBuilder sb = new StringBuilder();
			for (MobEffectInstance e : c.getAllEffects()) {
				if (!sb.isEmpty()) sb.append(", ");
				sb.append(PotionContents.getPotionDescription(e.getEffect(), e.getAmplifier()).getString());
				if (!e.endsWithin(20)) sb.append(" (").append(MobEffectUtil.formatDuration(e, scale, 20.0F).getString()).append(")");
			}
			return sb.toString();
		}
	}

	/** A reagent: what goes in the top slot. */
	public record Reagent(String key, ItemStack display, PotionIngredient ingredient) {
		public boolean matches(ItemStack stack) {
			return !stack.isEmpty() && ingredient.test(stack);
		}
	}

	public final Source source;
	public final BrewGraph graph = new BrewGraph();
	public final Map<String, Brew> brews = new LinkedHashMap<>();
	public final Map<String, Reagent> reagents = new LinkedHashMap<>();
	/** Containers (potion, splash, lingering, ...) in the order they first appear. */
	public final List<Item> containers = new ArrayList<>();
	public final Brew water;

	private static Catalog cached;
	private static Object cachedFor;

	private Catalog(Source source, Collection<BrewingRecipe> recipes) {
		this.source = source;
		ItemStack waterStack = PotionContents.createItemStack(Items.POTION, Potions.WATER);
		water = brew(waterStack);
		// Walk out from the water bottle: every potion a chain of brews can reach.
		Deque<Brew> queue = new ArrayDeque<>(List.of(water));
		while (!queue.isEmpty()) {
			Brew from = queue.poll();
			for (BrewingRecipe recipe : recipes) {
				if (!recipe.getInput().test(from.display)) continue;
				ItemStack out = recipe.getOutput().create();
				if (out.isEmpty()) continue;
				Reagent reagent = reagent(recipe.getReagent());
				if (reagent == null) continue;
				boolean isNew = !brews.containsKey(key(out));
				Brew to = brew(out);
				graph.add(from.key, reagent.key, to.key);
				if (isNew) queue.add(to);
			}
		}
		for (Brew b : brews.values()) if (!containers.contains(b.display.getItem())) containers.add(b.display.getItem());
	}

	/** The catalog for the world you're in; rebuilt when you change worlds or servers. */
	public static Catalog get() {
		Minecraft mc = Minecraft.getInstance();
		var server = mc.getSingleplayerServer();
		Object owner = server != null ? server.getRecipeManager() : mc.level;
		if (cached == null || cachedFor != owner) {
			cached = server != null ? fromServer(server.getRecipeManager().getRecipes()) : fromVanilla(mc);
			cachedFor = owner;
		}
		return cached;
	}

	private static Catalog fromServer(Collection<RecipeHolder<?>> holders) {
		List<BrewingRecipe> recipes = new ArrayList<>();
		for (RecipeHolder<?> h : holders) if (h.value() instanceof BrewingRecipe r) recipes.add(r);
		return new Catalog(Source.WORLD, recipes);
	}

	private static Catalog fromVanilla(Minecraft mc) {
		List<BrewingRecipe> recipes = new ArrayList<>();
		try {
			RegistryOps<com.google.gson.JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, mc.level.registryAccess());
			var pack = ServerPacksSource.createVanillaPackSource().fullResources();
			pack.listResources(PackType.SERVER_DATA, "minecraft", "recipe/brewing", (id, supplier) -> {
				try (InputStream in = supplier.get()) {
					var json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
					BrewingRecipe.MAP_CODEC.codec().parse(ops, json).result().ifPresent(recipes::add);
				} catch (Exception e) {
					LOGGER.debug("Skipping {}", id, e);
				}
			});
		} catch (RuntimeException e) {
			LOGGER.warn("Could not read the vanilla brewing recipes", e);
		}
		return new Catalog(Source.VANILLA, recipes);
	}

	public static String key(ItemStack stack) {
		String item = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
		String potion = contents == null ? "" : contents.potion().flatMap(Holder::unwrapKey).map(k -> k.identifier().toString()).orElse("");
		return item + "|" + potion;
	}

	private Brew brew(ItemStack stack) {
		return brews.computeIfAbsent(key(stack), k -> new Brew(k, stack.copyWithCount(1)));
	}

	private Reagent reagent(PotionIngredient ingredient) {
		var item = ingredient.ingredient().items().findFirst();
		if (item.isEmpty()) return null;
		ItemStack display = new ItemStack(item.get());
		String key = BuiltInRegistries.ITEM.getKey(display.getItem()) + (ingredient.potions().isPresent() ? "#" + ingredient.hashCode() : "");
		return reagents.computeIfAbsent(key, k -> new Reagent(k, display, ingredient));
	}

	/** Which brew this stack is, or null if it isn't one we know. */
	public Brew brewOf(ItemStack stack) {
		return stack.isEmpty() ? null : brews.get(key(stack));
	}

	/** The potions worth picking: everything but the water bottle, grouped by container, then by name. */
	public List<Brew> pickable(Item container) {
		List<Brew> out = new ArrayList<>();
		for (Brew b : brews.values()) if (b != water && b.display.is(container)) out.add(b);
		out.sort(Comparator.comparing((Brew b) -> base(b) ? 0 : 1).thenComparing(Brew::name, String.CASE_INSENSITIVE_ORDER)
			.thenComparing(Brew::key));
		return out;
	}

	/** Awkward, mundane, thick and plain water: no effects. Listed first, they're stepping stones. */
	public static boolean base(Brew b) {
		PotionContents c = b.display.get(DataComponents.POTION_CONTENTS);
		return c == null || !c.hasEffects();
	}

	public static Holder<Potion> potionOf(ItemStack stack) {
		PotionContents c = stack.get(DataComponents.POTION_CONTENTS);
		return c == null ? null : c.potion().orElse(null);
	}
}
