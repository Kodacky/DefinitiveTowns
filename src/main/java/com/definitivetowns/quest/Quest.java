package com.definitivetowns.quest;

import org.bukkit.Material;

import java.util.List;

/** A quest from quests.yml. {@code group} links it to quest-giver NPCs of the same group. */
public record Quest(
        String id,
        String name,
        List<String> description,
        Material icon,
        String group,
        int requiredLevel,
        boolean repeatable,
        long cooldownSeconds,
        List<Objective> objectives,
        Reward reward
) {
    public enum ObjectiveType {
        KILL_ENTITY, BREAK_BLOCK, PLACE_BLOCK, FISH, CRAFT,
        /** Items are checked and taken when the quest is turned in. */
        COLLECT_ITEM,
        /** Checked on turn-in. */
        REACH_LEVEL
    }

    /** @param target material / entity type / "custom:&lt;item id&gt;"; ANY or empty matches everything */
    public record Objective(ObjectiveType type, String target, int amount, String description) {
        public boolean tracked() {
            return type != ObjectiveType.COLLECT_ITEM && type != ObjectiveType.REACH_LEVEL;
        }
    }

    /** @param items entries like "DIAMOND:3" or "custom:bronze_sword:1"; commands use %player% */
    public record Reward(double money, double xp, List<String> items, List<String> commands) {
    }
}
