package dev.brewplanner.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Player settings, saved to config/brew-planner.json. Edited from the settings screen (also reachable from Mod Menu). */
public final class BrewPlannerConfig {
	public enum Side { AUTO, RIGHT, LEFT }

	/** Ticks between automated clicks. */
	public enum Speed {
		SLOW(8), NORMAL(4), FAST(2);

		public final int ticks;

		Speed(int ticks) {
			this.ticks = ticks;
		}
	}

	public static final int MAX_BOTTLES = 27;

	private static final Logger LOGGER = LoggerFactory.getLogger("brew-planner");
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("brew-planner.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static BrewPlannerConfig instance;

	/** Show the guide panel beside brewing stands. */
	public boolean showOverlay = true;
	/** Which side of the stand the panel goes on. */
	public Side overlaySide = Side.AUTO;
	/** Outline the stacks to use for the current step. */
	public boolean highlightSlots = true;
	/** How many bottles the planner starts with. */
	public int defaultBottles = 3;
	/** Click sounds on the mod's buttons. */
	public boolean sounds = true;
	/** Let the mod click for you: fetch what's needed from chests in reach and run the brewing stand. Off by default. */
	public boolean automation = false;
	/** How fast automation clicks. */
	public Speed speed = Speed.NORMAL;
	/** Automation may look in chests, barrels and shulker boxes within reach. */
	public boolean useChests = true;
	/** Show the chest role panel beside chests while automation is on. */
	public boolean chestPanel = true;
	/** When done, put the finished potions in a chest marked for them. */
	public boolean storePotions = true;

	public static BrewPlannerConfig get() {
		if (instance == null) instance = load();
		return instance;
	}

	private static BrewPlannerConfig load() {
		if (Files.exists(FILE)) {
			try {
				BrewPlannerConfig loaded = GSON.fromJson(Files.readString(FILE), BrewPlannerConfig.class);
				if (loaded != null) return loaded.sanitized();
			} catch (IOException | RuntimeException e) {
				LOGGER.warn("Could not read {}, using defaults", FILE, e);
			}
		}
		return new BrewPlannerConfig();
	}

	/** Fills in anything a hand-edited or older file left out. */
	private BrewPlannerConfig sanitized() {
		if (overlaySide == null) overlaySide = Side.AUTO;
		if (speed == null) speed = Speed.NORMAL;
		defaultBottles = Math.clamp(defaultBottles, 1, MAX_BOTTLES);
		return this;
	}

	public void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			LOGGER.warn("Could not save {}", FILE, e);
		}
	}

	public void reset() {
		BrewPlannerConfig d = new BrewPlannerConfig();
		showOverlay = d.showOverlay;
		overlaySide = d.overlaySide;
		highlightSlots = d.highlightSlots;
		defaultBottles = d.defaultBottles;
		sounds = d.sounds;
		automation = d.automation;
		speed = d.speed;
		useChests = d.useChests;
		chestPanel = d.chestPanel;
		storePotions = d.storePotions;
	}
}
