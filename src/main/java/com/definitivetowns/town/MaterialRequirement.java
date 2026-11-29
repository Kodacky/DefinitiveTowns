package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.Text;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Something a project needs delivered (town founding, tier upgrades): an amount of items - any of
 * {@link #accepts()}, e.g. every log type - or an amount of money ({@link #money()}).
 *
 * <p>Config entries (lists of maps):</p>
 * <pre>
 * - {id: LOGS, item: "#minecraft:logs_that_burn", icon: OAK_LOG, amount: 512}   # item tag = any of them
 * - {id: BREAD, item: BREAD, amount: 128}
 * - {id: MONEY, money: 5000, icon: PAPER}                                       # paid from the wallet
 * - {material: GLASS, amount: 64}                                               # older format
 * </pre>
 * Display names come from messages.yml {@code requirement-names.<id>} (falls back to the icon's name).
 */
public record MaterialRequirement(String key, Material icon, Set<Material> accepts, int amount, boolean money) {

    /** The icon (kept for older callers). */
    public Material material() {
        return icon;
    }

    /** Is this stack a plain (not renamed / custom) item this requirement takes? */
    public boolean accepts(ItemStack it) {
        if (money || it == null) return false;
        for (Material m : accepts) if (MaterialDelivery.plain(it, m)) return true;
        return false;
    }

    public String displayName(DefinitiveTowns plugin) {
        String path = "requirement-names." + key.toLowerCase(Locale.ROOT);
        return plugin.messages().has(path) ? plugin.messages().get(path) : Text.pretty(icon.name());
    }

    /** Parses a config list; invalid entries are logged and skipped. */
    public static List<MaterialRequirement> parse(DefinitiveTowns plugin, List<Map<?, ?>> list, int max, String where) {
        List<MaterialRequirement> out = new ArrayList<>();
        for (Map<?, ?> m : list) {
            MaterialRequirement r = parseOne(plugin, m);
            if (r == null) {
                plugin.getLogger().warning("Invalid requirement in " + where + ": " + m);
                continue;
            }
            if (out.size() < max) out.add(r);
        }
        if (out.size() >= max && list.size() > max) {
            plugin.getLogger().warning(where + " lists more than " + max + " requirements; only the first " + max + " are used.");
        }
        return out;
    }

    private static MaterialRequirement parseOne(DefinitiveTowns plugin, Map<?, ?> m) {
        Object id = m.get("id");
        if (m.get("money") instanceof Number n) {
            int amount = (int) Math.ceil(n.doubleValue());
            Material icon = plugin.compat().material(str(m.get("icon")), Material.PAPER);
            return amount <= 0 ? null : new MaterialRequirement(id == null ? "MONEY" : String.valueOf(id), icon, Set.of(), amount, true);
        }
        Set<Material> accepts = new LinkedHashSet<>();
        Object items = m.containsKey("items") ? m.get("items") : m.containsKey("item") ? m.get("item") : m.get("material");
        if (items instanceof List<?> l) {
            for (Object o : l) accepts.addAll(plugin.compat().materials(String.valueOf(o)));
        } else if (items != null) {
            accepts.addAll(plugin.compat().materials(String.valueOf(items)));
        }
        accepts.removeIf(mat -> mat == null || !mat.isItem());
        int amount = m.get("amount") instanceof Number n ? n.intValue() : 0;
        if (accepts.isEmpty() || amount <= 0) return null;
        Material icon = plugin.compat().material(str(m.get("icon")), accepts.iterator().next());
        String key = id != null ? String.valueOf(id) : accepts.size() == 1 ? accepts.iterator().next().name() : String.valueOf(items);
        return new MaterialRequirement(key, icon, Set.copyOf(accepts), amount, false);
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
