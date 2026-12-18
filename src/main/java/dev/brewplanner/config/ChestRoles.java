package dev.brewplanner.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What each storage block is for ("this chest holds ingredients"), set from the panel beside an open chest.
 * Automation takes each kind of item only from chests marked for it (any chest in reach when none are), and puts
 * finished potions in the chest marked for them. Saved per world or server in config/brew-planner-chests.json.
 */
public final class ChestRoles {
	public enum Role {
		INGREDIENTS(Items.NETHER_WART),
		BOTTLES(Items.GLASS_BOTTLE),
		FUEL(Items.BLAZE_POWDER),
		POTIONS(Items.BREWING_STAND);

		private final net.minecraft.world.item.Item icon;

		Role(net.minecraft.world.item.Item icon) {
			this.icon = icon;
		}

		public ItemStack icon() {
			return new ItemStack(icon);
		}

		public String key() {
			return name().toLowerCase();
		}
	}

	private static final Logger LOGGER = LoggerFactory.getLogger("brew-planner");
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("brew-planner-chests.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** world -> "dimension x y z" -> roles */
	private static Map<String, Map<String, Set<Role>>> all;

	private ChestRoles() {}

	public static Set<Role> get(BlockPos pos) {
		Set<Role> roles = world().get(posKey(pos));
		return roles == null ? EnumSet.noneOf(Role.class) : EnumSet.copyOf(roles);
	}

	public static void toggle(BlockPos pos, Role role) {
		Map<String, Set<Role>> world = world();
		String key = posKey(pos);
		Set<Role> roles = world.computeIfAbsent(key, k -> EnumSet.noneOf(Role.class));
		if (!roles.remove(role)) roles.add(role);
		if (roles.isEmpty()) world.remove(key);
		save();
	}

	public static void clearWorld() {
		world().clear();
		save();
	}

	/** Every marked block in the current world and dimension, with its roles. */
	public static Map<BlockPos, Set<Role>> markedHere() {
		Minecraft mc = Minecraft.getInstance();
		Map<BlockPos, Set<Role>> out = new LinkedHashMap<>();
		if (mc.level == null) return out;
		String dim = mc.level.dimension().identifier().toString() + " ";
		world().forEach((key, roles) -> {
			if (!key.startsWith(dim)) return;
			String[] xyz = key.substring(dim.length()).split(" ");
			try {
				out.put(new BlockPos(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2])), EnumSet.copyOf(roles));
			} catch (RuntimeException ignored) {
				// hand-edited key
			}
		});
		return out;
	}

	/** Whether any storage block in this world is marked with {@code role}. */
	public static boolean anyMarked(Role role, Iterable<BlockPos> among) {
		for (BlockPos p : among) if (get(p).contains(role)) return true;
		return false;
	}

	/** Both halves of a double chest share one mark: we store it on the half that isn't LEFT. */
	public static BlockPos canonical(BlockPos pos) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return pos;
		BlockState state = mc.level.getBlockState(pos);
		if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) == ChestType.LEFT) {
			return pos.relative(ChestBlock.getConnectedDirection(state)).immutable();
		}
		return pos.immutable();
	}

	private static String posKey(BlockPos pos) {
		Minecraft mc = Minecraft.getInstance();
		BlockPos p = canonical(pos);
		String dim = mc.level == null ? "?" : mc.level.dimension().identifier().toString();
		return dim + " " + p.getX() + " " + p.getY() + " " + p.getZ();
	}

	private static String worldKey() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.getSingleplayerServer() != null) return "world:" + mc.getSingleplayerServer().getWorldData().getLevelName();
		if (mc.getCurrentServer() != null) return "server:" + mc.getCurrentServer().ip;
		return "unknown";
	}

	private static Map<String, Set<Role>> world() {
		if (all == null) load();
		return all.computeIfAbsent(worldKey(), k -> new LinkedHashMap<>());
	}

	private static void load() {
		all = new LinkedHashMap<>();
		if (!Files.exists(FILE)) return;
		try {
			Map<String, Map<String, Set<Role>>> loaded = GSON.fromJson(Files.readString(FILE),
				new TypeToken<Map<String, Map<String, Set<Role>>>>() {}.getType());
			if (loaded != null) {
				loaded.forEach((w, m) -> {
					Map<String, Set<Role>> copy = new LinkedHashMap<>();
					if (m != null) m.forEach((k, r) -> {
						if (r != null) {
							r.remove(null);
							if (!r.isEmpty()) copy.put(k, EnumSet.copyOf(r));
						}
					});
					all.put(w, copy);
				});
			}
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Could not read {}", FILE, e);
		}
	}

	private static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(all));
		} catch (IOException e) {
			LOGGER.warn("Could not save {}", FILE, e);
		}
	}
}
