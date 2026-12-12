package com.definitivetowns.mob;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Custom mob drops (drops.yml, modules.mob-drops). Tables per mob type (or "any"); every entry rolls its own chance
 * and can be limited to mob levels and ranks. Items: a material, custom:&lt;id&gt; (items.yml) or staff:&lt;id&gt;.
 */
public final class MobDropListener implements Listener {
    private final DefinitiveTowns plugin;

    public MobDropListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        if (dead instanceof Player || plugin.npcs().isNpc(dead)) return;
        var cfg = plugin.configs().get("drops.yml");
        if (cfg.getBoolean("player-kills-only", true) && dead.getKiller() == null) return;
        ConfigurationSection tables = cfg.getConfigurationSection("drops");
        if (tables == null) return;
        int realLevel = plugin.mobs().level(dead);
        int level = Math.max(1, realLevel);
        String rank = plugin.mobs().rank(dead).name().toLowerCase(Locale.ROOT);
        List<ItemStack> extra = new ArrayList<>();
        boolean clearVanilla = false;
        for (String key : tables.getKeys(false)) {
            if (!key.equalsIgnoreCase("any") && !plugin.compat().matches(key, dead.getType())) continue;
            ConfigurationSection t = tables.getConfigurationSection(key);
            if (t == null) continue;
            if (!t.getBoolean("keep-vanilla", true)) clearVanilla = true;
            for (Map<?, ?> entry : t.getMapList("items")) {
                if (Boolean.TRUE.equals(entry.get("levelled-only")) && realLevel <= 0) continue;
                ItemStack item = roll(entry, level, rank, key);
                if (item == null) continue;
                extra.add(item);
                if (dead.getKiller() != null && plugin.forge().isStar(item)) plugin.messages().send(dead.getKiller(), "forge.star.dropped");
            }
        }
        if (clearVanilla) e.getDrops().clear();
        e.getDrops().addAll(extra);
    }

    /** One drops.yml entry: null when it doesn't apply or its chance fails. */
    private ItemStack roll(Map<?, ?> entry, int level, String rank, String table) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (level < num(entry.get("min-level"), 1) || level > num(entry.get("max-level"), Integer.MAX_VALUE)) return null;
        if (entry.get("ranks") instanceof List<?> ranks && !ranks.isEmpty()
                && ranks.stream().noneMatch(x -> String.valueOf(x).equalsIgnoreCase(rank))) return null;
        if (r.nextDouble(100) >= num(entry.get("chance"), 100)) return null;
        int min = 1, max = 1;
        if (entry.get("amount") instanceof List<?> a && a.size() >= 2) {
            min = (int) num(a.get(0), 1);
            max = Math.max(min, (int) num(a.get(1), min));
        } else if (entry.get("amount") != null) {
            min = max = (int) num(entry.get("amount"), 1);
        }
        int amount = min + r.nextInt(max - min + 1);
        if (amount <= 0) return null;
        String id = String.valueOf(entry.get("item"));
        String lower = id.toLowerCase(Locale.ROOT);
        ItemStack item = null;
        if (lower.equals("ascension-star") || lower.equals("upgrade-star")) {
            item = plugin.forge().star(amount);
        } else if (lower.startsWith("gem:")) {
            var gem = plugin.forge().gem(id.substring(4));
            if (gem != null) item = plugin.forge().gemItem(gem, amount);
        } else if (lower.startsWith("custom:")) {
            item = plugin.items().create(id.substring(7), amount);
        } else if (lower.startsWith("staff:")) {
            var staff = plugin.staffs().get(id.substring(6));
            if (staff != null) item = plugin.staffs().item(staff);
        } else {
            Material m = plugin.compat().material(id);
            if (m != null && m.isItem()) item = new ItemStack(m, amount);
        }
        if (item == null) plugin.getLogger().warning("drops.yml " + table + ": unknown item " + id);
        return item;
    }

    private static double num(Object o, double fallback) {
        if (o instanceof Number n) return n.doubleValue();
        try {
            return o == null ? fallback : Double.parseDouble(String.valueOf(o));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
