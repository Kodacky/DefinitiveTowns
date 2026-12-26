package com.definitivetowns.town;

public enum TownRole {
    MAYOR(3),
    /** Shown as "Manager" (messages.yml town.role-names); saved and configured under this older name. */
    ASSISTANT(2),
    RESIDENT(1);

    private final int weight;

    TownRole(int weight) {
        this.weight = weight;
    }

    public boolean atLeast(TownRole other) {
        return weight >= other.weight;
    }

    /** Can manage claims flags, upgrades and invites. */
    public boolean canManage() {
        return atLeast(ASSISTANT);
    }
}
