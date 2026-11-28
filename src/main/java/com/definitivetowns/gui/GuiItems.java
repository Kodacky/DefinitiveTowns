package com.definitivetowns.gui;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.ItemBuilder;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/** Shared GUI items, configurable under config.yml {@code gui}. */
public final class GuiItems {
    private GuiItems() {
    }

    public static ItemStack filler() {
        DefinitiveTowns p = DefinitiveTowns.get();
        Material m = p.compat().material(p.configs().main().getString("gui.filler", "GRAY_STAINED_GLASS_PANE"), Material.GRAY_STAINED_GLASS_PANE);
        return new ItemBuilder(m).name(" ").build();
    }

    public static ItemStack back() {
        return new ItemBuilder(Material.ARROW).name(DefinitiveTowns.get().messages().get("gui.back")).build();
    }

    public static ItemStack close() {
        return new ItemBuilder(Material.BARRIER).name(DefinitiveTowns.get().messages().get("gui.close")).build();
    }
}
