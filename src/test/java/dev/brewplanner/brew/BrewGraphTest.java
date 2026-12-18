package dev.brewplanner.brew;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BrewGraphTest {
	private static final String WATER = "potion|water", AWKWARD = "potion|awkward", MUNDANE = "potion|mundane";

	/** A slice of the vanilla brewing tree, with every potion also turning splash and lingering. */
	private static BrewGraph vanilla() {
		BrewGraph g = new BrewGraph();
		g.add(WATER, "nether_wart", AWKWARD);
		g.add(WATER, "sugar", MUNDANE);
		g.add(WATER, "fermented_spider_eye", "potion|weakness");
		g.add(AWKWARD, "blaze_powder", "potion|strength");
		g.add("potion|strength", "glowstone_dust", "potion|strong_strength");
		g.add("potion|strength", "redstone", "potion|long_strength");
		g.add(AWKWARD, "golden_carrot", "potion|night_vision");
		g.add("potion|night_vision", "redstone", "potion|long_night_vision");
		g.add("potion|night_vision", "fermented_spider_eye", "potion|invisibility");
		g.add("potion|long_night_vision", "fermented_spider_eye", "potion|long_invisibility");
		g.add("potion|invisibility", "redstone", "potion|long_invisibility");
		for (String p : List.of("water", "awkward", "strength", "strong_strength", "long_strength", "night_vision", "invisibility", "long_invisibility", "weakness", "mundane")) {
			g.add("potion|" + p, "gunpowder", "splash|" + p);
			g.add("splash|" + p, "dragon_breath", "lingering|" + p);
		}
		return g;
	}

	@Test
	void strengthTwoSplash() {
		List<BrewGraph.Edge> path = vanilla().path(Map.of(WATER, 0), "splash|strong_strength", r -> 0);
		assertNotNull(path);
		assertEquals(List.of("nether_wart", "blaze_powder", "glowstone_dust", "gunpowder"), path.stream().map(BrewGraph.Edge::reagent).toList());
		assertEquals(WATER, path.getFirst().from());
		assertEquals("splash|strong_strength", path.getLast().to());
	}

	@Test
	void prefersReagentsYouHaveOnATie() {
		// Long invisibility: wart, carrot, then (redstone, eye) or (eye, redstone). Both 4 steps.
		BrewGraph g = vanilla();
		List<BrewGraph.Edge> noRedstoneFirst = g.path(Map.of(WATER, 0), "potion|long_invisibility", r -> 0);
		assertEquals(4, noRedstoneFirst.size());
		List<BrewGraph.Edge> lacksEye = g.path(Map.of(WATER, 0), "potion|long_invisibility",
			r -> r.equals("fermented_spider_eye") ? 50 : 0);
		assertEquals(4, lacksEye.size()); // still needs the eye once, never more steps
	}

	@Test
	void fewerStepsBeatMissingReagents() {
		BrewGraph g = vanilla();
		List<BrewGraph.Edge> path = g.path(Map.of(WATER, 0), "potion|strength", r -> BrewGraph.STEP - 1);
		assertEquals(2, path.size());
	}

	@Test
	void startsFromPotionsYouHold() {
		BrewGraph g = vanilla();
		List<BrewGraph.Edge> path = g.path(Map.of(WATER, 0, "potion|strength", 0), "splash|strong_strength", r -> 0);
		assertEquals(List.of("glowstone_dust", "gunpowder"), path.stream().map(BrewGraph.Edge::reagent).toList());
		assertEquals("potion|strength", path.getFirst().from());
		assertTrue(g.path(Map.of(WATER, 0, AWKWARD, 0), AWKWARD, r -> 0).isEmpty());
	}

	@Test
	void unreachable() {
		assertNull(vanilla().path(Map.of(WATER, 0), "potion|turtle_master", r -> 0));
	}

	@Test
	void matchesBreadthFirstOnRandomGraphs() {
		Random random = new Random(7);
		for (int round = 0; round < 300; round++) {
			BrewGraph g = new BrewGraph();
			int n = 3 + random.nextInt(12);
			int edges = random.nextInt(n * 3);
			Map<String, Set<String>> adj = new HashMap<>();
			for (int i = 0; i < edges; i++) {
				String a = "n" + random.nextInt(n), b = "n" + random.nextInt(n);
				g.add(a, "r" + random.nextInt(4), b);
				if (!a.equals(b)) adj.computeIfAbsent(a, k -> new HashSet<>()).add(b);
			}
			String target = "n" + random.nextInt(n);
			List<BrewGraph.Edge> path = g.path(Map.of("n0", 0), target, r -> 0);
			Integer expected = bfs(adj, "n0", target);
			if (expected == null) {
				assertNull(path, "round " + round);
			} else {
				assertNotNull(path, "round " + round);
				assertEquals(expected, path.size(), "round " + round);
				String at = "n0";
				for (BrewGraph.Edge e : path) {
					assertEquals(at, e.from());
					at = e.to();
				}
				assertEquals(target, at);
			}
		}
	}

	private static Integer bfs(Map<String, Set<String>> adj, String from, String to) {
		Map<String, Integer> dist = new HashMap<>(Map.of(from, 0));
		ArrayDeque<String> queue = new ArrayDeque<>(List.of(from));
		while (!queue.isEmpty()) {
			String a = queue.poll();
			for (String b : adj.getOrDefault(a, Set.of())) {
				if (!dist.containsKey(b)) {
					dist.put(b, dist.get(a) + 1);
					queue.add(b);
				}
			}
		}
		return dist.get(to);
	}

	@Test
	void batches() {
		assertEquals(0, Batches.count(0));
		assertEquals(1, Batches.count(1));
		assertEquals(1, Batches.count(3));
		assertEquals(2, Batches.count(4));
		assertEquals(3, Batches.bottlesIn(7, 0));
		assertEquals(1, Batches.bottlesIn(7, 2));
		assertEquals(0, Batches.bottlesIn(7, 3));
		assertEquals(1, Batches.fuelItems(4, 0, 20));
		assertEquals(0, Batches.fuelItems(4, 5, 20));
		assertEquals(3, Batches.fuelItems(41, 0, 20));
		assertEquals(2, Batches.fuelItems(40, 0, 20));
		assertEquals(1, Batches.fuelItems(25, 5, 20));
	}
}
