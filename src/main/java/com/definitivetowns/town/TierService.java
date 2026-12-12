package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.api.event.TownTierUpEvent;
import com.definitivetowns.util.Result;
import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * Town tiers (tiers.yml). A town starts at tier 1; members deliver the next tier's materials in batches
 * and a manager upgrades once the materials, treasury money and member count are there. Each tier sets
 * the treasury and personal bank limits, how many players can be added and how far the town core reaches.
 */
public final class TierService {
    private final DefinitiveTowns plugin;
    private final TreeMap<Integer, Tier> tiers = new TreeMap<>();

    public TierService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private YamlConfiguration cfg() {
        return plugin.configs().tiers();
    }

    public void load() {
        tiers.clear();
        ConfigurationSection root = cfg().getConfigurationSection("tiers");
        if (root != null) {
            for (String key : root.getKeys(false)) {
                ConfigurationSection s = root.getConfigurationSection(key);
                int level;
                try {
                    level = Integer.parseInt(key);
                } catch (NumberFormatException e) {
                    plugin.getLogger().warning("tiers.yml: tier keys must be numbers (1, 2, 3...), got " + key);
                    continue;
                }
                if (s == null || level < 1) continue;
                ConfigurationSection up = s.getConfigurationSection("upgrade");
                List<MaterialRequirement> mats = up == null ? List.of()
                        : MaterialRequirement.parse(plugin, up.getMapList("materials"), MaterialDelivery.MAX_ROWS, "tiers.yml tier " + key);
                java.util.Map<String, Double> perks = new java.util.HashMap<>();
                ConfigurationSection ps = s.getConfigurationSection("perks");
                if (ps != null) for (String k : ps.getKeys(false)) perks.put(k, ps.getDouble(k));
                tiers.put(level, new Tier(level, s.getString("name", "Tier " + level),
                        s.getDouble("treasury-limit", 0), s.getDouble("bank-limit", 0),
                        Math.max(0, s.getInt("member-slots", 3)), Math.max(0, s.getInt("claim-radius", 1)),
                        up == null ? 0 : Math.max(0, up.getDouble("money", 0)),
                        up == null ? 0 : Math.max(0, up.getInt("min-members", 0)), mats,
                        s.getBoolean("available", true), java.util.Map.copyOf(perks)));
            }
        }
        if (!tiers.containsKey(1)) {
            plugin.getLogger().warning("tiers.yml has no tier 1; using built-in defaults for it.");
            tiers.put(1, new Tier(1, "Village", 10000, 50000, 3, 1, 0, 0, List.of(), true, java.util.Map.of()));
        }
        plugin.getLogger().info("Loaded " + tiers.size() + " town tiers.");
    }

    // ------------------------------------------------------------------ lookups

    /** A perk of the town's tier (tiers.yml tiers.<n>.perks), or {@code def} when the tier doesn't have it. */
    public double perk(Town town, String key, double def) {
        return of(town).perks().getOrDefault(key, def);
    }

    /** The tier with this level, or the highest one below it. */
    public Tier tier(int level) {
        var e = tiers.floorEntry(Math.max(1, level));
        return e == null ? tiers.firstEntry().getValue() : e.getValue();
    }

    public Tier of(Town town) {
        return tier(town.tier());
    }

    /** The next tier, or null at the top (or when tiers are switched off). */
    public Tier next(Town town) {
        if (!plugin.isEnabled(Feature.TOWN_TIERS)) return null;
        var e = tiers.higherEntry(town.tier());
        return e == null ? null : e.getValue();
    }

    public int maxTier() {
        return tiers.lastKey();
    }

    public String displayName(Tier tier) {
        return Text.color(tier.name());
    }

    public boolean canDeliver(Player p, Town town) {
        return hasRole(p, town, "deliver-roles");
    }

    public boolean canUpgrade(Player p, Town town) {
        return hasRole(p, town, "upgrade-roles");
    }

    private boolean hasRole(Player p, Town town, String path) {
        TownRole role = town.role(p.getUniqueId());
        return role != null && cfg().getStringList(path).contains(role.name());
    }

    /** Overall progress 0..100 to the next tier: the average completion of every requirement. */
    public int percent(Town town) {
        Tier next = next(town);
        if (next == null) return 100;
        double sum = 0;
        int parts = 0;
        for (MaterialRequirement r : next.upgradeMaterials()) {
            sum += Math.min(1.0, (double) town.tierDelivered(r) / r.amount());
            parts++;
        }
        if (next.upgradeMoney() > 0) {
            sum += Math.min(1.0, plugin.treasury().balance(town) / next.upgradeMoney());
            parts++;
        }
        if (next.upgradeMinMembers() > 0) {
            sum += Math.min(1.0, (double) town.members().size() / next.upgradeMinMembers());
            parts++;
        }
        return parts == 0 ? 100 : (int) Math.floor(sum / parts * 100);
    }

    /** Everything for the next tier is in: materials delivered, money in the treasury, enough residents. */
    public boolean readyToRise(Town town, Tier next) {
        return materialsComplete(town, next)
                && plugin.treasury().balance(town) >= next.upgradeMoney()
                && town.members().size() >= next.upgradeMinMembers();
    }

    public boolean materialsComplete(Town town, Tier next) {
        for (MaterialRequirement r : next.upgradeMaterials()) if (town.tierDelivered(r) < r.amount()) return false;
        return true;
    }

    // ------------------------------------------------------------------ deliveries

    public void deliver(Player p, Town town, MaterialRequirement req, int max, int onlySlot) {
        if (!canDeliver(p, town)) {
            plugin.messages().send(p, "tier.no-permission");
            return;
        }
        int need = req.amount() - town.tierDelivered(req);
        String name = req.displayName(plugin);
        if (need <= 0) {
            plugin.messages().send(p, "founding.material-done", "material", name);
            return;
        }
        int taken = req.money() ? MaterialDelivery.takeMoney(plugin, p, Math.min(need, max))
                : MaterialDelivery.take(p, req, Math.min(need, max), onlySlot, null);
        if (taken <= 0) {
            plugin.messages().send(p, "founding.nothing-to-deliver", "material", name);
            return;
        }
        town.addTierDelivered(req.key(), taken);
        plugin.towns().save(true);
        plugin.messages().send(p, "founding.delivered", "amount", taken, "material", name,
                "delivered", town.tierDelivered(req), "required", req.amount());
    }

    public void deliverAll(Player p, Town town) {
        Tier next = next(town);
        if (next == null) return;
        if (!canDeliver(p, town)) {
            plugin.messages().send(p, "tier.no-permission");
            return;
        }
        int total = 0;
        for (MaterialRequirement r : next.upgradeMaterials()) {
            int need = r.amount() - town.tierDelivered(r);
            if (need <= 0) continue;
            int taken = r.money() ? 0 : MaterialDelivery.take(p, r, need, -1, null);
            if (taken > 0) {
                town.addTierDelivered(r.key(), taken);
                total += taken;
            }
        }
        if (total == 0) {
            plugin.messages().send(p, "founding.nothing-at-all");
            return;
        }
        plugin.towns().save(true);
        plugin.messages().send(p, "founding.delivered-all", "amount", total, "percent", percent(town));
    }

    public void deliverSlot(Player p, Town town, int slot, ItemStack clicked) {
        Tier next = next(town);
        if (next == null || clicked == null || clicked.getType().isAir() || slot < 0 || slot > 35) return;
        for (MaterialRequirement r : next.upgradeMaterials()) {
            if (r.accepts(clicked)) {
                deliver(p, town, r, Integer.MAX_VALUE, slot);
                return;
            }
        }
        plugin.messages().send(p, "founding.not-required", "material", Text.pretty(clicked.getType().name()));
    }

    // ------------------------------------------------------------------ upgrade

    public Result upgrade(Player p, Town town) {
        if (!plugin.isEnabled(Feature.TOWN_TIERS)) return Result.fail("module-disabled");
        Tier next = next(town);
        if (next == null) return Result.fail("tier.max", "tier", displayName(of(town)));
        if (!next.available()) return Result.fail("tier.not-available", "tier", displayName(next));
        boolean cheat = plugin.cheat(p); // cheat mode: skip every requirement and pay nothing
        if (!cheat) {
            if (!canUpgrade(p, town)) return Result.fail("tier.no-permission");
            if (!materialsComplete(town, next)) return Result.fail("tier.materials-missing");
            if (town.members().size() < next.upgradeMinMembers()) {
                return Result.fail("tier.members-missing", "members", town.members().size(), "required", next.upgradeMinMembers());
            }
            if (plugin.treasury().balance(town) < next.upgradeMoney()) {
                return Result.fail("tier.money-missing", "amount", plugin.economy().format(next.upgradeMoney()));
            }
        }
        boolean claims = plugin.isEnabled(Feature.CLAIMS) && town.centerWorld() != null && next.claimRadius() > plugin.townUpgrades().claimRadius(town);
        if (claims) {
            Result area = plugin.claims().checkTownArea(town.centerWorld(), town.centerX(), town.centerZ(), next.claimRadius(),
                    town.mayor(), town.id());
            if (!area.success()) return area;
        }
        TownTierUpEvent event = new TownTierUpEvent(p, town, next.level());
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return Result.fail("action-cancelled");
        if (!cheat && !plugin.treasury().take(town, next.upgradeMoney())) return Result.fail("tier.money-missing",
                "amount", plugin.economy().format(next.upgradeMoney()));
        town.setTier(next.level());
        town.clearTierDelivered();
        int added = claims ? plugin.claims().claimTownLand(town, town.centerWorld(), town.centerX(), town.centerZ(), next.claimRadius()) : 0;
        plugin.towns().save(true);
        int size = next.claimRadius() * 2 + 1;
        plugin.towns().broadcast(town, "tier.upgraded", "town", town.name(), "tier", displayName(next),
                "size", size, "chunks", added);
        String sound = cfg().getString("upgrade-sound", "");
        if (sound != null && !sound.isBlank()) {
            for (java.util.UUID m : town.members()) {
                Player online = Bukkit.getPlayer(m);
                if (online != null) online.playSound(online.getLocation(), sound.toLowerCase(Locale.ROOT), 1f, 1f);
            }
        }
        return Result.ok("tier.upgraded-self", "tier", displayName(next));
    }

    /** Readable list of tier names for messages. */
    public List<String> names() {
        List<String> out = new ArrayList<>();
        for (Tier t : tiers.values()) out.add(displayName(t));
        return out;
    }
}
