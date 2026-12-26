package com.definitivetowns.economy;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.storage.YamlFile;
import com.definitivetowns.town.Town;
import com.definitivetowns.util.ItemBuilder;
import com.definitivetowns.util.Result;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Physical "Town Cash": paper notes worth a fixed amount, used for in-person trades.
 * Every note carries a unique serial. With cash.prevent-duplication the serial must be one this
 * server issued and not yet redeemed, so duplicated or forged notes are worthless.
 */
public final class CashService {
    private final DefinitiveTowns plugin;
    private final Map<String, Double> issued = new HashMap<>();
    private YamlFile file;

    public CashService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public void load() {
        file = plugin.storage().file("cash.yml");
        issued.clear();
        ConfigurationSection s = file.cfg().getConfigurationSection("issued");
        if (s != null) for (String serial : s.getKeys(false)) issued.put(serial, s.getDouble(serial));
    }

    public void save(boolean async) {
        if (file == null) return;
        YamlConfiguration cfg = file.clear();
        for (Map.Entry<String, Double> e : issued.entrySet()) cfg.set("issued." + e.getKey(), e.getValue());
        file.save(async);
    }

    // ------------------------------------------------------------------ items

    public ItemStack createNote(double amount, String issuer) {
        var cfg = plugin.configs().main();
        String formatted = billAmount(amount);
        ItemStack item = new ItemBuilder(plugin.compat().material(cfg.getString("cash.material", "PAPER"), Material.PAPER))
                .name(plugin.messages().get("cash.bill-name", "amount", formatted, "issuer", issuer))
                .lore(plugin.messages().list("cash.bill-lore", "amount", formatted, "issuer", issuer))
                .modelData(cfg.getInt("cash.custom-model-data", 0))
                .glow(cfg.getBoolean("cash.glow", true))
                .flags(ItemFlag.HIDE_ATTRIBUTES)
                .build();
        String serial = UUID.randomUUID().toString();
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(plugin.keys().cashValue, PersistentDataType.DOUBLE, amount);
        pdc.set(plugin.keys().cashSerial, PersistentDataType.STRING, serial);
        item.setItemMeta(meta);
        issued.put(serial, amount);
        save(true);
        return item;
    }

    /** "$1,000" for whole amounts, "$12.50" otherwise (the "$x Bill" name). */
    public String billAmount(double amount) {
        String symbol = plugin.configs().main().getString("economy.currency-symbol", "$");
        java.text.DecimalFormat f = new java.text.DecimalFormat(amount == Math.rint(amount) ? "#,##0" : "#,##0.00",
                java.text.DecimalFormatSymbols.getInstance(java.util.Locale.US));
        return symbol + f.format(amount);
    }

    public boolean isCash(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(plugin.keys().cashValue, PersistentDataType.DOUBLE);
    }

    public double value(ItemStack item) {
        if (!isCash(item)) return 0;
        Double v = item.getItemMeta().getPersistentDataContainer().get(plugin.keys().cashValue, PersistentDataType.DOUBLE);
        return v == null ? 0 : v;
    }

    private String serial(ItemStack item) {
        return item.getItemMeta().getPersistentDataContainer().get(plugin.keys().cashSerial, PersistentDataType.STRING);
    }

    public Result checkAmount(double amount) {
        var cfg = plugin.configs().main();
        double min = cfg.getDouble("cash.min-amount", 1);
        double max = cfg.getDouble("cash.max-amount", 100000);
        if (amount < min || amount > max) {
            return Result.fail("cash.invalid-amount", "min", plugin.economy().format(min), "max", plugin.economy().format(max));
        }
        return null;
    }

    public void give(Player p, ItemStack item) {
        p.getInventory().addItem(item).values().forEach(left -> p.getWorld().dropItemNaturally(p.getLocation(), left));
    }

    /** Validates and consumes the held cash note; returns its value or -1 when invalid. */
    private double consumeHeld(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!isCash(hand)) return -1;
        double value = value(hand);
        String serial = serial(hand);
        if (plugin.configs().main().getBoolean("cash.prevent-duplication", true)) {
            Double known = serial == null ? null : issued.get(serial);
            if (known == null || Math.abs(known - value) > 0.0001 || hand.getAmount() != 1) return -2;
            issued.remove(serial);
            save(true);
        }
        double total = value * hand.getAmount();
        player.getInventory().setItemInMainHand(null);
        return total;
    }

    // ------------------------------------------------------------------ personal cash

    public Result withdraw(Player player, double amount) {
        if (!plugin.isEnabled(Feature.CASH)) return Result.fail("module-disabled");
        Result bad = checkAmount(amount);
        if (bad != null) return bad;
        if (!plugin.economy().available()) return Result.fail("economy-unavailable");
        if (!plugin.economy().has(player, amount)) return Result.fail("not-enough-money", "amount", plugin.economy().format(amount));
        if (!plugin.economy().withdraw(player, amount)) return Result.fail("economy-error");
        give(player, createNote(amount, player.getName()));
        player.saveData(); // a crash must not lose the bill (the money has already left the wallet)
        return Result.ok("cash.withdrawn", "amount", plugin.economy().format(amount));
    }

    public Result deposit(Player player) {
        if (!plugin.isEnabled(Feature.CASH)) return Result.fail("module-disabled");
        if (!plugin.economy().available()) return Result.fail("economy-unavailable");
        double value = consumeHeld(player);
        if (value == -1) return Result.fail("cash.not-holding");
        if (value == -2) return Result.fail("cash.invalid-note");
        plugin.economy().deposit(player, value);
        return Result.ok("cash.deposited", "amount", plugin.economy().format(value));
    }

    // ------------------------------------------------------------------ town cash (treasury <-> notes)

    public Result withdrawFromTown(Player player, double amount) {
        if (!plugin.isEnabled(Feature.CASH)) return Result.fail("module-disabled");
        Town town = plugin.towns().townOf(player.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        if (!plugin.treasury().canWithdraw(player, town)) return Result.fail("town.no-permission");
        Result bad = checkAmount(amount);
        if (bad != null) return bad;
        if (!plugin.treasury().take(town, amount)) return Result.fail("treasury.insufficient", "amount", plugin.economy().format(amount));
        give(player, createNote(amount, town.name()));
        player.saveData();
        return Result.ok("cash.withdrawn-town", "amount", plugin.economy().format(amount), "town", town.name());
    }

    public Result depositToTown(Player player) {
        if (!plugin.isEnabled(Feature.CASH)) return Result.fail("module-disabled");
        Town town = plugin.towns().townOf(player.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        ItemStack held = player.getInventory().getItemInMainHand();
        if (isCash(held) && value(held) * held.getAmount() > plugin.treasury().space(town)) {
            return Result.fail("treasury.limit", "limit", plugin.economy().format(plugin.treasury().limit(town)),
                    "space", plugin.economy().format(plugin.treasury().space(town)));
        }
        double value = consumeHeld(player);
        if (value == -1) return Result.fail("cash.not-holding");
        if (value == -2) return Result.fail("cash.invalid-note");
        plugin.treasury().add(town, value);
        return Result.ok("cash.deposited-town", "amount", plugin.economy().format(value), "town", town.name());
    }
}
