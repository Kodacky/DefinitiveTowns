package com.definitivetowns.api;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.claim.Claim;
import com.definitivetowns.player.PlayerProfile;
import com.definitivetowns.player.Stat;
import com.definitivetowns.town.Town;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Optional;
import java.util.UUID;

public final class ApiImpl implements DefinitiveTownsApi {
    private final DefinitiveTowns plugin;

    public ApiImpl(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @Override public String version() { return plugin.getDescription().getVersion(); }

    @Override public Optional<Town> townOf(UUID player) { return Optional.ofNullable(plugin.towns().townOf(player)); }
    @Override public Optional<Town> townByName(String name) { return Optional.ofNullable(plugin.towns().byName(name)); }
    @Override public Optional<Claim> claimAt(Location location) { return Optional.ofNullable(plugin.claims().at(location)); }
    @Override public boolean canBuild(Player player, Location location) { return plugin.claims().canBuild(player, location); }
    @Override public double treasuryBalance(Town town) { return plugin.treasury().balance(town); }
    @Override public boolean depositToTreasury(Town town, double amount) { return plugin.treasury().add(town, amount); }
    @Override public boolean withdrawFromTreasury(Town town, double amount) { return plugin.treasury().take(town, amount); }
    @Override public int townTier(Town town) { return town.tier(); }
    @Override public double treasuryLimit(Town town) { return plugin.treasury().limit(town); }
    @Override public double bankBalance(OfflinePlayer player) { return plugin.bank().balance(player); }
    @Override public java.util.Optional<String> activeQuestName(Player player) {
        var q = plugin.quests().active(player);
        return q == null ? java.util.Optional.empty() : java.util.Optional.of(com.definitivetowns.util.Text.color(q.name()));
    }
    @Override public int activeQuestProgress(Player player) {
        var q = plugin.quests().active(player);
        return q == null ? 0 : plugin.quests().totalProgress(player, q);
    }
    @Override public int activeQuestTarget(Player player) {
        var q = plugin.quests().active(player);
        return q == null ? 0 : plugin.quests().totalTarget(q);
    }
    @Override public double upgradeEffect(Town town, String effectKey) { return plugin.townUpgrades().effect(town, effectKey, 0); }

    @Override public int level(OfflinePlayer player) { return plugin.profiles().get(player.getUniqueId()).level(); }
    @Override public void addXp(Player player, double amount) { plugin.levels().addXp(player, amount); }
    @Override public int stat(Player player, Stat stat) { return plugin.stats().effective(player, stat); }
    @Override public double mana(Player player) { return plugin.profiles().get(player).mana(); }
    @Override public double maxMana(Player player) { return plugin.stats().maxMana(player); }

    @Override
    public boolean consumeMana(Player player, double amount) {
        PlayerProfile p = plugin.profiles().get(player);
        if (p.mana() < amount) return false;
        p.setMana(p.mana() - amount);
        return true;
    }

    @Override public double magicDamageMultiplier(Player player) { return plugin.stats().magicDamageMultiplier(player); }

    @Override public int mobLevel(Entity entity) { return plugin.mobs().level(entity); }
    @Override public int mobLevelAt(Location location) {
        int[] r = plugin.mobs().levelRange(location);
        return r == null ? 0 : r[0];
    }
    @Override public ItemStack customItem(String id, int amount) { return plugin.items().create(id, amount); }
    @Override public String customItemId(ItemStack item) { return plugin.items().idOf(item); }

    @Override
    public String placeholder(OfflinePlayer player, String identifier) {
        String v = plugin.placeholders().resolve(player, identifier);
        return v == null ? "" : v;
    }

    @Override public boolean isModdedPlatform() { return plugin.platform().isModded(); }
}
