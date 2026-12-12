package com.definitivetowns.town;

import java.util.List;
import java.util.Map;

/**
 * A town tier (tiers.yml): Village, Town, Kingdom by default. The upgrade fields are what it costs to
 * reach this tier from the previous one; tier 1 has none. {@code perks}: what the tier unlocks (politics,
 * buy-chunks, max-plot-size, savings-dividend-percent, bounty-bonus).
 */
public record Tier(int level, String name, double treasuryLimit, double bankLimit, int memberSlots, int claimRadius,
                   double upgradeMoney, int upgradeMinMembers, List<MaterialRequirement> upgradeMaterials,
                   boolean available, Map<String, Double> perks) {

    /** Limits of 0 or less mean "no limit". */
    public static boolean unlimited(double limit) {
        return limit <= 0;
    }
}
