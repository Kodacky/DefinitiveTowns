package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A building material and the amount needed (town founding, tier upgrades). */
public record MaterialRequirement(Material material, int amount) {

    /** Key used to store delivered amounts. */
    public String key() {
        return material.name();
    }

    /** Parses a config list of {material, amount}; invalid entries are logged and skipped. */
    public static List<MaterialRequirement> parse(DefinitiveTowns plugin, List<Map<?, ?>> list, int max, String where) {
        List<MaterialRequirement> out = new ArrayList<>();
        for (Map<?, ?> m : list) {
            Material mat = plugin.compat().material(String.valueOf(m.get("material")));
            int amount = m.get("amount") instanceof Number n ? n.intValue() : 0;
            if (mat == null || !mat.isItem() || amount <= 0) {
                plugin.getLogger().warning("Invalid material requirement in " + where + ": " + m);
                continue;
            }
            if (out.size() < max) out.add(new MaterialRequirement(mat, amount));
        }
        if (list.size() > max) plugin.getLogger().warning(where + " lists more than " + max + " materials; only the first " + max + " are used.");
        return out;
    }
}
