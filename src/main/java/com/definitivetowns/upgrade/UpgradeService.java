package com.definitivetowns.upgrade;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.api.event.UpgradePurchaseEvent;
import com.definitivetowns.town.Town;
import com.definitivetowns.town.TownRole;
import com.definitivetowns.util.Result;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Town upgrade tree, defined entirely in upgrades.yml. */
public final class UpgradeService {
    private final DefinitiveTowns plugin;
    private final Map<String, UpgradeNode> nodes = new LinkedHashMap<>();

    public UpgradeService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public void load() {
        nodes.clear();
        ConfigurationSection root = plugin.configs().upgrades().getConfigurationSection("upgrades");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            Map<String, Integer> requires = new LinkedHashMap<>();
            ConfigurationSection req = s.getConfigurationSection("requires");
            if (req != null) for (String k : req.getKeys(false)) requires.put(k, req.getInt(k, 1));
            Map<String, Double> effects = new LinkedHashMap<>();
            ConfigurationSection eff = s.getConfigurationSection("effects-per-level");
            if (eff != null) for (String k : eff.getKeys(false)) effects.put(k, eff.getDouble(k));
            nodes.put(id, new UpgradeNode(
                    id,
                    s.getString("name", id),
                    s.getStringList("description"),
                    plugin.compat().material(s.getString("icon", "BOOK"), Material.BOOK),
                    s.getInt("slot", -1),
                    Math.max(1, s.getInt("max-level", 1)),
                    s.getDoubleList("costs"),
                    s.getDouble("base-cost", 1000),
                    s.getDouble("cost-multiplier", 1.5),
                    requires,
                    effects));
        }
        plugin.getLogger().info("Loaded " + nodes.size() + " town upgrades.");
    }

    public Collection<UpgradeNode> nodes() {
        return Collections.unmodifiableCollection(nodes.values());
    }

    public UpgradeNode node(String id) {
        return nodes.get(id);
    }

    /** Sum of an effect over every upgrade the town owns. Returns 0 if the module is off. */
    public double effect(Town town, String effectKey) {
        if (town == null || !plugin.isEnabled(Feature.UPGRADES)) return 0;
        double total = 0;
        for (UpgradeNode n : nodes.values()) {
            int lvl = town.upgradeLevel(n.id());
            if (lvl > 0) total += n.effectsPerLevel().getOrDefault(effectKey, 0.0) * lvl;
        }
        return total;
    }

    public boolean prerequisitesMet(Town town, UpgradeNode node) {
        for (Map.Entry<String, Integer> r : node.requires().entrySet()) {
            if (town.upgradeLevel(r.getKey()) < r.getValue()) return false;
        }
        return true;
    }

    public Result purchase(Player player, Town town, UpgradeNode node) {
        if (!plugin.isEnabled(Feature.UPGRADES)) return Result.fail("module-disabled");
        TownRole role = town.role(player.getUniqueId());
        List<String> allowed = plugin.configs().upgrades().getStringList("settings.purchase-roles");
        if (role == null || !(allowed.isEmpty() ? role == TownRole.MAYOR : allowed.contains(role.name()))) {
            return Result.fail("town.no-permission");
        }
        int current = town.upgradeLevel(node.id());
        if (current >= node.maxLevel()) return Result.fail("upgrade.max-level");
        if (!prerequisitesMet(town, node)) return Result.fail("upgrade.locked");
        int next = current + 1;
        double cost = node.cost(next);
        if (plugin.treasury().balance(town) < cost) {
            return Result.fail("treasury.insufficient", "amount", plugin.economy().format(cost));
        }
        UpgradePurchaseEvent event = new UpgradePurchaseEvent(player, town, node.id(), next, cost);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return Result.fail("action-cancelled");
        if (!plugin.treasury().take(town, cost)) return Result.fail("economy-error");
        town.setUpgradeLevel(node.id(), next);
        plugin.towns().save(true);
        plugin.towns().broadcast(town, "upgrade.purchased-broadcast", "upgrade", node.name(), "level", next, "player", player.getName());
        return Result.ok("upgrade.purchased", "upgrade", node.name(), "level", next, "cost", plugin.economy().format(cost));
    }
}
