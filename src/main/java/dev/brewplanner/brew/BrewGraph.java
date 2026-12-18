package dev.brewplanner.brew;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.ToIntFunction;

/**
 * Which brew turns into which, with no Minecraft classes: nodes are potions ("minecraft:potion|minecraft:awkward"),
 * edges are one trip through the brewing stand with one reagent. Finds the cheapest chain of brews to a target.
 */
public final class BrewGraph {
	/** One brewing step: {@code from} plus {@code reagent} gives {@code to}. */
	public record Edge(String from, String reagent, String to) {}

	private final Map<String, List<Edge>> out = new HashMap<>();

	public void add(String from, String reagent, String to) {
		if (from.equals(to)) return;
		List<Edge> edges = out.computeIfAbsent(from, k -> new ArrayList<>());
		for (Edge e : edges) if (e.to.equals(to) && e.reagent.equals(reagent)) return;
		edges.add(new Edge(from, reagent, to));
	}

	public List<Edge> from(String node) {
		return out.getOrDefault(node, List.of());
	}

	/** Step cost: each brew costs {@link #STEP}, plus whatever {@code reagentPenalty} adds (e.g. for reagents you lack). */
	public static final int STEP = 100;

	/**
	 * Cheapest chain of brews from any of {@code starts} to {@code target}.
	 * @param starts         where you may begin, each with its own starting cost (0 for water bottles or potions you hold)
	 * @param reagentPenalty extra cost of a step that uses this reagent, at most {@link #STEP} - 1 so fewer steps always win
	 * @return the edges in order (empty if the target is a start), or null if the target can't be brewed
	 */
	public List<Edge> path(Map<String, Integer> starts, String target, ToIntFunction<String> reagentPenalty) {
		Map<String, Integer> best = new HashMap<>();
		Map<String, Edge> via = new HashMap<>();
		record Entry(String node, int cost) {}
		PriorityQueue<Entry> queue = new PriorityQueue<>((a, b) -> a.cost != b.cost ? Integer.compare(a.cost, b.cost) : a.node.compareTo(b.node));
		starts.forEach((node, cost) -> {
			if (cost < best.getOrDefault(node, Integer.MAX_VALUE)) {
				best.put(node, cost);
				queue.add(new Entry(node, cost));
			}
		});
		while (!queue.isEmpty()) {
			Entry e = queue.poll();
			if (e.cost > best.getOrDefault(e.node, Integer.MAX_VALUE)) continue;
			if (e.node.equals(target)) break;
			for (Edge edge : from(e.node)) {
				int cost = e.cost + STEP + Math.clamp(reagentPenalty.applyAsInt(edge.reagent), 0, STEP - 1);
				if (cost < best.getOrDefault(edge.to, Integer.MAX_VALUE)) {
					best.put(edge.to, cost);
					via.put(edge.to, edge);
					queue.add(new Entry(edge.to, cost));
				}
			}
		}
		if (!best.containsKey(target)) return null;
		List<Edge> path = new ArrayList<>();
		String node = target;
		while (via.containsKey(node) && !(starts.containsKey(node) && starts.get(node).equals(best.get(node)))) {
			Edge edge = via.get(node);
			path.add(edge);
			node = edge.from;
		}
		Collections.reverse(path);
		return path;
	}
}
