package dev.brewplanner.auto;

import dev.brewplanner.config.ChestRoles;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;

/** A pink-purple outline and a tag ("Brewing: Ingredients") over every chest with a role, within 24 blocks. */
public final class ChestOutlines {
	private static final int OUTLINE = 0xFFD66BFF; // Brew Planner pink-purple: each of our mods has its own color
	private static final int RANGE = 24;

	private ChestOutlines() {}

	/** Called every client tick. */
	public static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) return;
		Map<BlockPos, Set<ChestRoles.Role>> marked = ChestRoles.markedHere();
		if (marked.isEmpty()) return;
		try (var ignored = mc.collectPerTickGizmos()) {
			marked.forEach((pos, roles) -> {
				if (pos.distToCenterSqr(mc.player.position()) > (double) RANGE * RANGE) return;
				BlockState state = mc.level.getBlockState(pos);
				if (!Reach.isStorage(state.getBlock())) return;
				AABB box = new AABB(pos);
				if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
					box = box.minmax(new AABB(ChestBlock.getConnectedBlockPos(pos, state)));
				}
				Gizmos.cuboid(box.inflate(0.002), GizmoStyle.stroke(OUTLINE, 2.5f));
				Gizmos.billboardTextOverBlock(tag(roles), pos, 0, OUTLINE, 1.0f);
			});
		}
	}

	private static String tag(Set<ChestRoles.Role> roles) {
		StringJoiner names = new StringJoiner(", ");
		for (ChestRoles.Role r : roles) names.add(Component.translatable("brewplanner.chest.tag." + r.key()).getString());
		return Component.translatable("brewplanner.chest.tag", names.toString()).getString();
	}
}
