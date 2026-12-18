package dev.brewplanner.test;

import com.terraformersmc.modmenu.ModMenu;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.brewplanner.auto.Automation;
import dev.brewplanner.auto.Reach;
import dev.brewplanner.brew.Catalog;
import dev.brewplanner.brew.Plan;
import dev.brewplanner.brew.PlanState;
import dev.brewplanner.brew.StandView;
import dev.brewplanner.config.BrewPlannerConfig;
import dev.brewplanner.config.ChestRoles;
import dev.brewplanner.gui.PlannerScreen;
import dev.brewplanner.gui.SettingsScreen;
import dev.brewplanner.gui.StandOverlay;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.BrewingStandScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

public class BrewPlannerGameTest implements FabricClientGameTest {
	private static final String STRONG_STRENGTH_SPLASH = "minecraft:splash_potion|minecraft:strong_strength";
	private static final String LONG_FIRE_RES = "minecraft:potion|minecraft:long_fire_resistance";
	private static final String WATER_BOTTLE = "potion[potion_contents={potion:\"minecraft:water\"}]";

	/**
	 * Set BREWPLANNER_GALLERY=1 to shoot Modrinth gallery images: build.gradle starts the game at 1280x720
	 * (resizing a running window crashes the GPU driver on this PC), and shots get "gallery-" names.
	 */
	private static final boolean GALLERY = System.getenv("BREWPLANNER_GALLERY") != null;

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot((GALLERY ? "gallery-" : "") + name);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		if (GALLERY) {
			ctx.runOnClient(mc -> mc.options.guiScale().set(2));
			ctx.waitTicks(5);
		}
		// 0. Mod Menu: listed with icon and blurb; "Configure" opens our settings (title screen: no world yet)
		ctx.setScreen(() -> ModMenuApi.createModsScreen(null));
		ctx.waitTicks(10);
		ctx.getInput().typeChars("brew");
		ctx.waitTicks(10);
		shot(ctx, "brew-planner-0a-modmenu-list");
		if (!ctx.computeOnClient(mc -> ModMenu.hasConfigScreen("brew-planner"))) throw new AssertionError("Mod Menu does not see our settings screen");
		ctx.setScreen(() -> ModMenu.getConfigScreen("brew-planner", ModMenuApi.createModsScreen(null)));
		ctx.waitTicks(5);
		if (!ctx.computeOnClient(mc -> mc.gui.screen() instanceof SettingsScreen)) throw new AssertionError("Configure did not open SettingsScreen");
		shot(ctx, "brew-planner-0b-settings");
		ctx.setScreen(() -> null);

		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(40);
			server.runCommand("gamemode survival @a");
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("give @a nether_wart 4");
			server.runCommand("give @a blaze_powder 3");
			server.runCommand("give @a glowstone_dust 2");
			server.runCommand("give @a gunpowder 1");
			server.runCommand("give @a " + WATER_BOTTLE + " 3");
			ctx.waitTicks(10);

			// 1. The catalog comes from the world's own recipes
			int brews = ctx.computeOnClient(mc -> Catalog.get().brews.size());
			Catalog.Source source = ctx.computeOnClient(mc -> Catalog.get().source);
			if (brews < 100 || source != Catalog.Source.WORLD) throw new AssertionError("Catalog has " + brews + " brews from " + source);

			// 2. Planner: Splash Potion of Strength II, three bottles, all carried
			ctx.runOnClient(mc -> {
				Catalog c = Catalog.get();
				PlanState.containerIndex = c.containers.indexOf(Items.SPLASH_POTION);
				PlanState.targetKey = STRONG_STRENGTH_SPLASH;
				PlanState.bottles = 3;
			});
			ctx.setScreen(PlannerScreen::new);
			ctx.waitTicks(10);
			shot(ctx, "brew-planner-1-planner");
			Plan plan = ctx.computeOnClient(mc -> ((PlannerScreen) mc.gui.screen()).plan());
			if (plan == null || plan.steps.size() != 4) throw new AssertionError("Expected a 4-step plan, got " + (plan == null ? null : plan.steps.size()));
			if (!plan.ready()) throw new AssertionError("Plan should have everything it needs: " + plan.needs);

			// 2b. Search
			ctx.getInput().typeChars("fire");
			ctx.runOnClient(mc -> PlanState.containerIndex = Catalog.get().containers.indexOf(Items.POTION));
			ctx.waitTicks(5);
			shot(ctx, "brew-planner-2-search");
			ctx.runOnClient(mc -> {
				PlanState.search = "";
				PlanState.containerIndex = Catalog.get().containers.indexOf(Items.SPLASH_POTION);
			});
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);

			// 3. A real brewing stand; the guide offers to brew what was picked
			BlockPos stand = server.computeOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				BlockPos feet = p.blockPosition();
				p.level().setBlockAndUpdate(feet.offset(2, 0, 0), Blocks.BREWING_STAND.defaultBlockState());
				return feet.offset(2, 0, 0);
			});
			openStand(server, stand);
			ctx.waitForScreen(BrewingStandScreen.class);
			ctx.waitTicks(5);
			shot(ctx, "brew-planner-3-stand-idle");

			ctx.runOnClient(mc -> StandOverlay.brewPicked());
			ctx.waitTicks(3);
			expectNext(ctx, StandView.Next.ADD_BOTTLES);
			shot(ctx, "brew-planner-4-stand-bottles");

			// 4. Brew it by hand, step by step, and check the guide keeps up
			server.runCommand("tick rate 100");
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				BrewingStandMenu m = (BrewingStandMenu) p.containerMenu;
				for (int i = 0; i < 3; i++) moveOne(m, p, Items.POTION, i);
			});
			ctx.waitTicks(3);
			expectNext(ctx, StandView.Next.ADD_FUEL);
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				moveOne((BrewingStandMenu) p.containerMenu, p, Items.BLAZE_POWDER, StandView.FUEL_SLOT);
			});
			ctx.waitTicks(3);
			expectNext(ctx, StandView.Next.ADD_REAGENT);
			shot(ctx, "brew-planner-5-stand-reagent");
			for (int step = 0; step < 4; step++) {
				Plan.Step want = ctx.computeOnClient(mc -> PlanState.following.steps.get(StandView.read(
					((BrewingStandScreen) mc.gui.screen()).getMenu(), PlanState.following, Catalog.get()).step()));
				if (want.index() != step + 1) throw new AssertionError("Guide is on step " + want.index() + ", expected " + (step + 1));
				ItemStack reagent = want.reagent().display();
				server.runOnServer(s -> {
					ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
					moveOne((BrewingStandMenu) p.containerMenu, p, reagent.getItem(), StandView.REAGENT_SLOT);
				});
				ctx.waitTicks(4);
				if (step == 1) shot(ctx, "brew-planner-6-stand-brewing");
				ctx.waitFor(mc -> {
					var r = StandView.read(((BrewingStandScreen) mc.gui.screen()).getMenu(), PlanState.following, Catalog.get());
					return r.next() == StandView.Next.TAKE_OUT || (r.step() > want.index() - 1 && r.next() != StandView.Next.BREWING);
				}, 400);
			}
			expectNext(ctx, StandView.Next.TAKE_OUT);
			shot(ctx, "brew-planner-7-stand-take-out");
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				for (int i = 0; i < 3; i++) p.containerMenu.quickMoveStack(p, i);
				p.containerMenu.broadcastChanges();
			});
			ctx.waitTicks(5);
			expectNext(ctx, StandView.Next.DONE);
			shot(ctx, "brew-planner-8-stand-done");
			int splashes = ctx.computeOnClient(mc -> {
				int n = 0;
				for (ItemStack st : mc.player.getInventory().getNonEquipmentItems()) if (Catalog.key(st).equals(STRONG_STRENGTH_SPLASH)) n += st.getCount();
				return n;
			});
			if (splashes != 3) throw new AssertionError("Expected 3 splash Strength II, have " + splashes);
			ctx.runOnClient(mc -> mc.player.closeContainer());
			ctx.waitTicks(5);

			// 5. Automation with chest roles: ingredients chest, bottles chest, a potions chest, and an
			// unmarked chest whose nether wart must be left alone.
			ctx.runOnClient(mc -> {
				BrewPlannerConfig.get().automation = true;
				BrewPlannerConfig.get().speed = BrewPlannerConfig.Speed.FAST;
				PlanState.stopFollowing();
				PlanState.chestStacks.clear();
			});
			server.runCommand("tick rate 20");
			server.runCommand("clear @a");
			BlockPos[] chests = server.computeOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				BlockPos feet = p.blockPosition();
				// the last one is a full potions chest, nearer than the real one: storing must skip it
				BlockPos[] at = {feet.offset(-2, 0, 0), feet.offset(0, 0, -2), feet.offset(0, 0, 2), feet.offset(-2, 0, 2), feet.offset(1, 0, 1)};
				for (BlockPos pos : at) {
					p.level().setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
					p.level().setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
				}
				return at;
			});
			BlockPos ingredients = chests[0], bottles = chests[1], potions = chests[2], other = chests[3], full = chests[4];
			ctx.waitFor(mc -> java.util.Arrays.stream(chests).allMatch(p -> mc.level.getBlockState(p).is(Blocks.CHEST)), 400);
			fill(server, ingredients, "nether_wart 2", "magma_cream 2", "redstone 2", "blaze_powder 2");
			fill(server, bottles, WATER_BOTTLE + " 1", WATER_BOTTLE + " 1", WATER_BOTTLE + " 1");
			fill(server, other, "nether_wart 5", "magma_cream 5");
			server.runOnServer(s -> {
				var be = (ChestBlockEntity) s.overworld().getBlockEntity(full);
				for (int i = 0; i < be.getContainerSize(); i++) be.setItem(i, new net.minecraft.world.item.ItemStack(Items.COBBLESTONE, 64));
			});
			ctx.runOnClient(mc -> {
				ChestRoles.toggle(ingredients, ChestRoles.Role.INGREDIENTS);
				ChestRoles.toggle(ingredients, ChestRoles.Role.FUEL);
				ChestRoles.toggle(bottles, ChestRoles.Role.BOTTLES);
				ChestRoles.toggle(potions, ChestRoles.Role.POTIONS);
				ChestRoles.toggle(full, ChestRoles.Role.POTIONS);
			});
			// the chest role panel beside an open chest
			ctx.runOnClient(mc -> Reach.setOpened(mc, ingredients));
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				p.openMenu((MenuProvider) s.overworld().getBlockEntity(ingredients));
			});
			ctx.waitForScreen(ContainerScreen.class);
			ctx.waitTicks(5);
			shot(ctx, "brew-planner-9-chest-roles");
			if (!ctx.computeOnClient(mc -> dev.brewplanner.gui.ChestRolePanel.shown())) throw new AssertionError("Chest roles panel not shown");
			ctx.runOnClient(mc -> mc.player.closeContainer());
			ctx.waitTicks(5);

			server.runCommand("tick rate 100");
			ctx.runOnClient(mc -> {
				PlanState.containerIndex = Catalog.get().containers.indexOf(Items.POTION);
				PlanState.targetKey = LONG_FIRE_RES;
				PlanState.bottles = 3;
			});
			ctx.setScreen(PlannerScreen::new);
			ctx.waitTicks(5);
			ctx.runOnClient(mc -> ((PlannerScreen) mc.gui.screen()).scanChests());
			ctx.waitFor(mc -> !Automation.running() && mc.gui.screen() instanceof PlannerScreen, 600);
			ctx.waitTicks(15);
			shot(ctx, "brew-planner-10-planner-chests");

			// Another of our mods automating blocks us; once it lets go we can start.
			ctx.runOnClient(mc -> net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put(dev.brewplanner.auto.AutomationLock.KEY, "anvil-order"));
			boolean blocked = ctx.computeOnClient(mc -> ((PlannerScreen) mc.gui.screen()).startAutomation());
			if (blocked) throw new AssertionError("Started while another mod held the automation lock");
			ctx.runOnClient(mc -> net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().remove(dev.brewplanner.auto.AutomationLock.KEY));
			boolean started = ctx.computeOnClient(mc -> ((PlannerScreen) mc.gui.screen()).startAutomation());
			if (!started) throw new AssertionError("Do it for me would not start: " + ctx.computeOnClient(mc -> String.valueOf(Automation.status())));
			ctx.waitFor(mc -> Automation.stage() == Automation.Stage.FETCH && mc.gui.screen() instanceof ContainerScreen, 600);
			ctx.waitTicks(2);
			shot(ctx, "brew-planner-11-auto-fetch");
			ctx.waitFor(mc -> mc.gui.screen() instanceof BrewingStandScreen && mc.player.containerMenu instanceof BrewingStandMenu m
				&& m.getBrewingTicks() > 0, 1200);
			ctx.waitTicks(2);
			shot(ctx, "brew-planner-12-auto-stand");
			ctx.waitFor(mc -> !Automation.running(), 3000);
			String status = ctx.computeOnClient(mc -> String.valueOf(Automation.status() == null ? null : Automation.status().getString()));
			boolean finished = ctx.computeOnClient(mc -> PlanState.finished());
			if (!finished) throw new AssertionError("Automation stopped early: " + status);
			ctx.waitTicks(5);
			shot(ctx, "brew-planner-13-auto-done");
			if (ctx.computeOnClient(mc -> net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get(dev.brewplanner.auto.AutomationLock.KEY)) != null) {
				throw new AssertionError("Automation lock not released after finishing");
			}

			int stored = countIn(server, potions, LONG_FIRE_RES);
			if (stored != 3) throw new AssertionError("Potions chest should hold 3 Long Fire Resistance, has " + stored + " (" + status + ")");
			if (!ctx.computeOnClient(mc -> Automation.fullChests().contains(full))) {
				throw new AssertionError("Storing never tried the full potions chest first, so the full-chest path wasn't tested");
			}
			if (countIn(server, full, LONG_FIRE_RES) != 0) throw new AssertionError("Potions went into the full chest");
			int wart = server.computeOnServer(s -> {
				var be = (ChestBlockEntity) s.overworld().getBlockEntity(other);
				int n = 0;
				for (int i = 0; i < be.getContainerSize(); i++) if (be.getItem(i).is(Items.NETHER_WART)) n += be.getItem(i).getCount();
				return n;
			});
			if (wart != 5) throw new AssertionError("Unmarked chest's nether wart was touched: " + wart + " left");

			// 6. Settings inside a world
			ctx.setScreen(() -> new SettingsScreen(null));
			ctx.waitTicks(5);
			shot(ctx, "brew-planner-14-settings");
			ctx.setScreen(() -> null);
		}
	}

	private static void openStand(TestServerContext server, BlockPos pos) {
		server.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			p.openMenu((MenuProvider) s.overworld().getBlockEntity(pos));
		});
	}

	private static void expectNext(ClientGameTestContext ctx, StandView.Next want) {
		StandView.Next got = ctx.computeOnClient(mc -> StandView.read(((BrewingStandScreen) mc.gui.screen()).getMenu(),
			PlanState.following, Catalog.get()).next());
		if (got != want) throw new AssertionError("Guide says " + got + ", expected " + want);
	}

	/** Moves one item of {@code item} from the player's inventory into stand slot {@code to}, on the server. */
	private static void moveOne(BrewingStandMenu m, ServerPlayer p, net.minecraft.world.item.Item item, int to) {
		for (int i = 5; i < m.slots.size(); i++) {
			ItemStack stack = m.getSlot(i).getItem();
			if (stack.is(item)) {
				ItemStack one = stack.split(1);
				ItemStack there = m.getSlot(to).getItem();
				if (there.isEmpty()) m.getSlot(to).set(one);
				else there.grow(1);
				m.getSlot(i).setChanged();
				m.broadcastChanges();
				return;
			}
		}
		throw new AssertionError("No " + item + " in the inventory");
	}

	private static void fill(TestServerContext server, BlockPos chest, String... items) {
		for (int i = 0; i < items.length; i++) {
			server.runCommand("item replace block " + chest.getX() + " " + chest.getY() + " " + chest.getZ() + " container." + (i * 2) + " with " + items[i]);
		}
	}

	private static int countIn(TestServerContext server, BlockPos chest, String key) {
		return server.computeOnServer(s -> {
			var be = (ChestBlockEntity) s.overworld().getBlockEntity(chest);
			int n = 0;
			for (int i = 0; i < be.getContainerSize(); i++) if (Catalog.key(be.getItem(i)).equals(key)) n += be.getItem(i).getCount();
			return n;
		});
	}
}
