package com.definitivetowns.town;

import java.util.List;

/**
 * A town tier (tiers.yml): Village, Town, Kingdom by default. The upgrade fields are what it costs to
 * reach this tier from the previous one; tier 1 has none.
 */
public record Tier(int level, String name, double treasuryLimit, double bankLimit, int memberSlots, int claimRadius,
                   double upgradeMoney, int upgradeMinMembers, List<MaterialRequirement> upgradeMaterials,
                   boolean available) {

    /** Limits of 0 or less mean "no limit". */
    public static boolean unlimited(double limit) {
        return limit <= 0;
    }
}
