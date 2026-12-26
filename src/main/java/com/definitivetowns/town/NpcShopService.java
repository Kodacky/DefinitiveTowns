package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.Result;
import com.definitivetowns.util.Text;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Townsfolk buying resources (npc-shop.yml, hopper in an NPC's menu): every NPC buys its own goods for a small
 * price - the Miner stone and ores, the Lumberjack wood. Only plain items (no names, enchantments or custom items)
 * from the player's bags. The NPC's sell-bonus-percent (town-npcs.yml effects, by its tier) raises the price.
 */
public final class NpcShopService {
    /** What an NPC pays for a material; sellAll = the "sell all" hopper is offered (common goods). */
    public record Offer(Material material, double price, boolean sellAll) {
    }

    private final DefinitiveTowns plugin;

    public NpcShopService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private ConfigurationSection shop(String npcId) {
        // buy-lists replaced shops (0.24.1), so changed prices reach servers that already have the file
        var cfg = plugin.configs().get("npc-shop.yml");
        return cfg.getConfigurationSection((cfg.isConfigurationSection("buy-lists") ? "buy-lists." : "shops.") + npcId);
    }

    /** Whether this NPC buys anything. */
    public boolean hasShop(TownNpcService.Def d) {
        ConfigurationSection s = shop(d.id());
        return s != null && !s.getKeys(false).isEmpty();
    }

    /** What the NPC pays for a material (null = it doesn't buy it). First matching entry wins. */
    public Offer offer(TownNpcService.Def d, Material m) {
        ConfigurationSection s = shop(d.id());
        if (s == null) return null;
        for (String key : s.getKeys(false)) {
            double price = s.isConfigurationSection(key) ? s.getDouble(key + ".price") : s.getDouble(key);
            if (price <= 0) continue;
            if (plugin.compat().materials(key).contains(m)) {
                return new Offer(m, price, s.getBoolean(key + ".sell-all", false));
            }
        }
        return null;
    }

    /** The NPC's own sell bonus at its tier, in percent. */
    public double bonusPercent(Town town, TownNpcService.Def d) {
        List<Double> values = d.effects().get("sell-bonus-percent");
        if (values == null || values.isEmpty()) return 0;
        int tier = Math.max(1, plugin.townNpcs().tier(town, d));
        return values.get(Math.min(tier, values.size()) - 1);
    }

    /** Price of one item with the NPC's bonus. */
    public double unitPrice(Town town, TownNpcService.Def d, Offer o) {
        return o.price() * (1 + bonusPercent(town, d) / 100.0);
    }

    /** Everything in the player's bags the NPC buys, material -> amount, in inventory order. */
    public Map<Material, Integer> sellable(Player p, TownNpcService.Def d) {
        Map<Material, Integer> out = new LinkedHashMap<>();
        Map<Material, Boolean> checked = new java.util.HashMap<>();
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it == null || it.getType().isAir()) continue;
            Material m = it.getType();
            boolean buys = checked.computeIfAbsent(m, x -> offer(d, x) != null);
            if (buys && MaterialDelivery.plain(it, m)) out.merge(m, it.getAmount(), Integer::sum);
        }
        return out;
    }

    /** Plain items of a material in the player's bags. */
    public int count(Player p, Material m) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) if (MaterialDelivery.plain(it, m)) n += it.getAmount();
        return n;
    }

    /** Sells up to {@code amount} plain items of {@code m} to the NPC: takes them and pays the player's wallet. */
    public Result sell(Player p, Town town, TownNpcService.Def d, Material m, int amount) {
        Offer o = offer(d, m);
        if (o == null) return Result.fail("npc-shop.not-bought");
        int have = count(p, m);
        int sell = Math.min(have, amount);
        if (sell <= 0) return Result.fail("npc-shop.nothing", "item", Text.pretty(m.name()));
        double total = round(unitPrice(town, d, o) * sell);
        PlayerInventory inv = p.getInventory();
        ItemStack[] contents = inv.getStorageContents();
        int left = sell;
        for (int i = 0; i < contents.length && left > 0; i++) {
            ItemStack it = contents[i];
            if (!MaterialDelivery.plain(it, m)) continue;
            int take = Math.min(left, it.getAmount());
            left -= take;
            if (take >= it.getAmount()) contents[i] = null;
            else it.setAmount(it.getAmount() - take);
        }
        inv.setStorageContents(contents);
        if (total > 0 && !plugin.economy().deposit(p, total)) {
            // no economy: give the items back
            inv.addItem(new ItemStack(m, sell)).values().forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
            return Result.fail("npc-shop.no-economy");
        }
        p.saveData(); // a crash must not bring back items that were paid for
        return Result.ok("npc-shop.sold", "amount", sell, "item", Text.pretty(m.name()), "money", plugin.economy().format(total),
                "npc", plugin.townNpcs().name(d));
    }

    public static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
