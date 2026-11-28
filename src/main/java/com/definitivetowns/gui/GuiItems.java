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
        return filler("gui.filler", Material.GRAY_STAINED_GLASS_PANE);
    }

    /** Background pane from a config path (material name), e.g. town-menu.filler. */
    public static ItemStack filler(String path, Material fallback) {
        DefinitiveTowns p = DefinitiveTowns.get();
        Material m = p.compat().material(p.configs().main().getString(path, fallback.name()), fallback);
        return new ItemBuilder(m).name(" ").build();
    }

    public static ItemStack back() {
        return new ItemBuilder(Material.ARROW).name(DefinitiveTowns.get().messages().get("gui.back")).build();
    }

    public static ItemStack close() {
        return new ItemBuilder(Material.BARRIER).name(DefinitiveTowns.get().messages().get("gui.close")).build();
    }
}
