package com.definitivetowns.player;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.item.CustomItem;
import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitRunnable;

/** Runs once per second: health/mana regen, visit boost, stat refresh, level-locked armour, action bar. */
public final class PlayerTickTask extends BukkitRunnable {
    private final DefinitiveTowns plugin;

    public PlayerTickTask(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        Attribute maxHealthAttr = plugin.compat().attribute("max_health");
        var cfg = plugin.configs().levels();
        boolean actionBar = cfg.getBoolean("display.action-bar", true);
        String format = cfg.getString("display.action-bar-format", "");
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerProfile profile = plugin.profiles().get(p);
            enforceArmourLevel(p, profile);
            plugin.visitBoosts().tick(p);
            plugin.stats().apply(p, false);

            AttributeInstance mh = maxHealthAttr == null ? null : p.getAttribute(maxHealthAttr);
            double maxHealth = mh == null ? 20 : mh.getValue();
            var hs = plugin.health();
            boolean custom = hs.tracks(p);
            if (custom) {
                // regen per second is in vanilla health points; custom HP scales it like any other heal
                if (!p.isDead()) hs.heal(p, plugin.stats().healthRegen(p)); // regen is in custom HP
            } else if (!p.isDead() && p.getHealth() < maxHealth) {
                double perVanilla = Math.max(0.0001, plugin.configs().main().getDouble("health.hp-per-vanilla-point", 5));
                p.setHealth(Math.min(maxHealth, p.getHealth() + plugin.stats().healthRegen(p) / perVanilla));
            }
            double maxMana = plugin.stats().maxMana(p);
            profile.setMana(Math.min(maxMana, profile.mana() + plugin.stats().manaRegen(p)));

            if (actionBar && !format.isBlank() && !plugin.cropWatch().inspecting(p.getUniqueId())) {
                Text.actionBar(p, Text.color(Text.replace(format,
                        "health", Text.one(custom ? hs.hp(p) : p.getHealth()), "max_health", Text.one(custom ? hs.max(p) : maxHealth),
                        "mana", Text.one(profile.mana()), "max_mana", Text.one(maxMana),
                        "level", profile.level(), "points", profile.unspentPoints())));
            }
        }
    }

    private void enforceArmourLevel(Player p, PlayerProfile profile) {
        if (!plugin.isEnabled(Feature.CUSTOM_ITEMS)) return;
        PlayerInventory inv = p.getInventory();
        ItemStack[] armour = inv.getArmorContents();
        boolean changed = false;
        for (int i = 0; i < armour.length; i++) {
            CustomItem ci = plugin.items().of(armour[i]);
            if (ci == null || ci.requiredLevel() <= profile.level()) continue;
            ItemStack removed = armour[i];
            armour[i] = null;
            changed = true;
            inv.addItem(removed).values().forEach(left -> p.getWorld().dropItemNaturally(p.getLocation(), left));
            plugin.messages().send(p, "items.level-too-low", "level", ci.requiredLevel());
        }
        if (changed) inv.setArmorContents(armour);
    }
}
