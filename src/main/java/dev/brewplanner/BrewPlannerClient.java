package dev.brewplanner;

import com.mojang.blaze3d.platform.InputConstants;
import dev.brewplanner.auto.Automation;
import dev.brewplanner.gui.ChestRolePanel;
import dev.brewplanner.gui.PlannerScreen;
import dev.brewplanner.gui.StandOverlay;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class BrewPlannerClient implements ClientModInitializer {
	public static final String MOD_ID = "brew-planner";
	public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static final KeyMapping OPEN = new KeyMapping("key.brew-planner.open", InputConstants.KEY_N, CATEGORY);

	@Override
	public void onInitializeClient() {
		KeyMappingHelper.registerKeyMapping(OPEN);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			Automation.tick(client);
			dev.brewplanner.auto.ChestOutlines.tick(client);
			while (OPEN.consumeClick()) {
				if (Automation.running()) {
					Automation.stop(Component.translatable("brewplanner.auto.stopped"));
				} else if (client.player != null && client.level != null && client.gui.screen() == null) {
					client.gui.setScreen(new PlannerScreen());
				}
			}
		});
		StandOverlay.register();
		ChestRolePanel.register();
	}
}
