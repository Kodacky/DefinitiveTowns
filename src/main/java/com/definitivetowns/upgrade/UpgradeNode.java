package com.definitivetowns.upgrade;

import org.bukkit.Material;

import java.util.List;
import java.util.Map;

/**
 * One node of the town upgrade tree (upgrades.yml).
 *
 * @param requires        prerequisite upgrade id -> minimum level
 * @param effectsPerLevel effect key -> value added per purchased level (see upgrades.yml for keys)
 */
public record UpgradeNode(
        String id,
        String name,
        List<String> description,
        Material icon,
        int slot,
        int maxLevel,
        List<Double> costs,
        double baseCost,
        double costMultiplier,
        Map<String, Integer> requires,
        Map<String, Double> effectsPerLevel
) {
    /** Cost of buying {@code level} (1-based). Uses the explicit cost list when present. */
    public double cost(int level) {
        if (!costs.isEmpty()) return costs.get(Math.min(level, costs.size()) - 1);
        return baseCost * Math.pow(costMultiplier, Math.max(0, level - 1));
    }
}
