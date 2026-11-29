package com.definitivetowns.npc;

/** What GUI an NPC opens when right-clicked. */
public enum NpcType {
    /** Town overview menu. */
    TOWN,
    /** Treasury + cash (deposit / withdraw). */
    BANKER,
    /** Stock market. */
    MARKET,
    /** Quest giver (uses the NPC's quest group). */
    QUEST,
    /** Town upgrade tree. */
    UPGRADES,
    /** Player stats / level points. */
    STATS,
    /** Claim management for the chunk the player stands in. */
    CLAIM,
    /** Placed from a Town Manager egg: collects building materials, then manages the founded town. */
    TOWN_MANAGER,
    /** A townsfolk hired by a Town (town-npcs.yml): banker, miner, wizard... */
    TOWN_NPC;

    /** Types an admin may create with /dt npc create (Town Managers only come from eggs). */
    public boolean adminCreatable() {
        return this != TOWN_MANAGER && this != TOWN_NPC;
    }
}
