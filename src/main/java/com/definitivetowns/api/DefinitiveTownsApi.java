package com.definitivetowns.api;

import com.definitivetowns.claim.Claim;
import com.definitivetowns.player.Stat;
import com.definitivetowns.town.Town;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.Optional;
import java.util.UUID;

/**
 * Public API for other plugins. Obtain it with {@link #get()} or through the Bukkit ServicesManager.
 * Events live in {@code com.definitivetowns.api.event}.
 */
public interface DefinitiveTownsApi {

    static DefinitiveTownsApi get() {
        RegisteredServiceProvider<DefinitiveTownsApi> rsp = Bukkit.getServicesManager().getRegistration(DefinitiveTownsApi.class);
        return rsp == null ? null : rsp.getProvider();
    }

    String version();

    // towns & claims
    Optional<Town> townOf(UUID player);
    Optional<Town> townByName(String name);
    Optional<Claim> claimAt(Location location);
    boolean canBuild(Player player, Location location);
    double treasuryBalance(Town town);
    boolean depositToTreasury(Town town, double amount);
    boolean withdrawFromTreasury(Town town, double amount);
    /** A perk of the town's tier (tiers.yml perks: politics, buy-chunks, max-plot-size, ...), 0 when it has none. */
    double tierPerk(Town town, String perkKey);
    /** Town tier, 1 = Village. */
    int townTier(Town town);
    /** Most the treasury can hold at the town's tier (0 or less = unlimited). */
    double treasuryLimit(Town town);
    /** Personal bank balance (money stored outside the Vault wallet). */
    double bankBalance(OfflinePlayer player);

    // player progression
    int level(OfflinePlayer player);
    void addXp(Player player, double amount);
    int stat(Player player, Stat stat);
    double mana(Player player);
    double maxMana(Player player);
    /** Consumes mana if the player has enough. */
    boolean consumeMana(Player player, double amount);
    double magicDamageMultiplier(Player player);

    // world / items
    int mobLevel(Entity entity);
    int mobLevelAt(Location location);
    ItemStack customItem(String id, int amount);
    String customItemId(ItemStack item);

    // quests (a player has at most one active quest)
    /** Name of the player's active quest, or empty when none is active. */
    Optional<String> activeQuestName(Player player);
    /** Progress of the active quest over all its objectives (0 when none is active). */
    int activeQuestProgress(Player player);
    /** What the active quest asks for over all its objectives (0 when none is active). */
    int activeQuestTarget(Player player);

    /** Same values as the %dtowns_...% PlaceholderAPI placeholders (identifier without prefix). */
    String placeholder(OfflinePlayer player, String identifier);

    boolean isModdedPlatform();
}
