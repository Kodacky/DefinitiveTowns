package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.claim.Claim;
import com.definitivetowns.gui.Gui;
import com.definitivetowns.npc.NpcData;
import com.definitivetowns.npc.NpcType;
import com.definitivetowns.util.Result;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Town NPCs (town-npcs.yml): townsfolk a Town hires once each (Banker, Real Estate Manager, Miner, Lumberjack,
 * Wizard, General, Armorer). They are Easy NPC entities with their own look and stand on the town's land.
 * Only residents with land (and the managers) may use them. What they offer - item upgrades, quests,
 * buying items of their trade - is listed under {@code services} and gets its GUIs later; {@link #open}
 * is the single entry point for that.
 *
 * <p>An NPC's link (stored in its NpcData quest-group field) is "townId|npcId".</p>
 */
public final class TownNpcService {
    public record Def(String id, Material icon, int slot, int statusSlot, double price, String entity,
                      String variant, String skinType, String skinValue, List<String> services) {
    }

    private final DefinitiveTowns plugin;
    private final Map<String, Def> defs = new LinkedHashMap<>();

    public TownNpcService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public void load() {
        defs.clear();
        ConfigurationSection root = plugin.configs().get("town-npcs.yml").getConfigurationSection("npcs");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            defs.put(id, new Def(id, plugin.compat().material(s.getString("icon"), Material.EMERALD), s.getInt("slot", -1),
                    s.getInt("status-slot", -1), s.getDouble("price", 50000), s.getString("entity", "easy_npc:humanoid"),
                    s.getString("variant", ""), s.getString("skin.type", ""), s.getString("skin.value", ""),
                    s.getStringList("services")));
        }
        plugin.getLogger().info("Loaded " + defs.size() + " town NPCs.");
    }

    public List<Def> all() {
        return Collections.unmodifiableList(new ArrayList<>(defs.values()));
    }

    public String name(Def d) {
        return plugin.messages().get("town-npcs." + d.id() + ".name");
    }

    private static String link(Town town, Def d) {
        return town.id() + "|" + d.id();
    }

    private Def defOf(NpcData npc) {
        String link = npc.questGroup();
        int bar = link == null ? -1 : link.indexOf('|');
        return bar < 0 ? null : defs.get(link.substring(bar + 1));
    }

    private Town townOf(NpcData npc) {
        String link = npc.questGroup();
        int bar = link == null ? -1 : link.indexOf('|');
        try {
            return bar < 0 ? null : plugin.towns().byId(java.util.UUID.fromString(link.substring(0, bar)));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The town's hired NPC of this kind, or null. */
    public NpcData hired(Town town, Def d) {
        String link = link(town, d);
        for (NpcData n : plugin.npcs().all()) if (n.type() == NpcType.TOWN_NPC && link.equals(n.questGroup())) return n;
        return null;
    }

    public boolean unlocked(Town town) {
        return plugin.townUpgrades().effect(town, "unlock-npcs", 0) > 0;
    }

    // ------------------------------------------------------------------ entity / look

    /** Entity type for a town NPC (Easy NPC humanoid by default, a villager without Easy NPC). */
    public EntityType entityType(String link) {
        int bar = link == null ? -1 : link.indexOf('|');
        Def d = bar < 0 ? null : defs.get(link.substring(bar + 1));
        EntityType et = d == null ? null : plugin.compat().entityType(d.entity());
        return et == null ? EntityType.VILLAGER : et;
    }

    /** Extra /summon NBT giving the NPC its Easy NPC look (built-in variant, player skin or skin URL). */
    public String extraNbt(NpcData npc) {
        Def d = defOf(npc);
        if (d == null) return "";
        String type = d.skinType().toUpperCase(Locale.ROOT);
        String value = d.skinValue().replace("\\", "").replace("\"", "");
        if (type.equals("PLAYER") && !value.isEmpty()) return ",SkinData:{Type:\"PLAYER_SKIN\",Name:\"" + value + "\"}";
        if (type.equals("URL") && !value.isEmpty()) return ",SkinData:{Type:\"SECURE_REMOTE_URL\",URL:\"" + value + "\"}";
        if (!d.variant().isEmpty()) return ",VariantType:\"" + d.variant().toUpperCase(Locale.ROOT) + "\",SkinData:{Type:\"DEFAULT\"}";
        return "";
    }

    // ------------------------------------------------------------------ actions

    private Result standingOnTownLand(Player p, Town town) {
        Claim c = plugin.claims().at(p.getLocation());
        if (c == null || !c.townLand() || !town.id().equals(c.townId())) return Result.fail("town-npcs.not-on-town-land");
        return null;
    }

    /** Hires the NPC where the manager stands (on the town's land), paid from the treasury. */
    public Result hire(Player p, Town town, Def d) {
        if (!plugin.isEnabled(Feature.NPCS)) return Result.fail("module-disabled");
        boolean cheat = plugin.cheat(p);
        if (!cheat && !unlocked(town)) return Result.fail("town-upgrades.npcs-locked");
        if (!cheat && !town.role(p.getUniqueId()).canManage()) return Result.fail("town-npcs.no-permission");
        if (hired(town, d) != null) return Result.fail("town-npcs.already-hired", "npc", name(d));
        Result where = standingOnTownLand(p, town);
        if (where != null) return where;
        if (!cheat) {
            Result paid = plugin.townUpgrades().charge(p, town, d.price());
            if (!paid.success()) return paid;
        }
        Location loc = p.getLocation();
        plugin.npcs().create(NpcType.TOWN_NPC, loc, name(d), link(town, d));
        plugin.towns().broadcast(town, "town-npcs.hired-broadcast", "player", p.getName(), "npc", name(d));
        return Result.ok("town-npcs.hired", "npc", name(d), "price", plugin.economy().format(d.price()));
    }

    /** Moves a hired NPC to where the manager stands (on the town's land). */
    public Result move(Player p, Town town, Def d) {
        if (!town.role(p.getUniqueId()).canManage() && !plugin.cheat(p)) return Result.fail("town-npcs.no-permission");
        NpcData npc = hired(town, d);
        if (npc == null) return Result.fail("town-npcs.not-hired", "npc", name(d));
        Result where = standingOnTownLand(p, town);
        if (where != null) return where;
        plugin.npcs().relocate(npc.id(), p.getLocation());
        return Result.ok("town-npcs.moved", "npc", name(d));
    }

    /** Right-click on a town NPC: its services (GUIs come later). Only residents with land and managers. */
    public void open(Player p, NpcData npc) {
        Town town = townOf(npc);
        Def d = defOf(npc);
        if (town == null || d == null) {
            plugin.messages().send(p, "founding.manager-unlinked");
            return;
        }
        if (!town.isMember(p.getUniqueId())) {
            plugin.messages().send(p, "town-npcs.residents-only", "town", town.name(), "npc", name(d));
            return;
        }
        if (plugin.plots().landless(p.getUniqueId(), town)) {
            plugin.messages().send(p, "plot.npc-needs-land", "days", plugin.plots().daysLeft(p.getUniqueId(), town));
            return;
        }
        new Gui(plugin.messages().get("town-npcs." + d.id() + ".title", "town", town.name())).open(p);
    }

    /** Disbanding: the town's NPCs leave. */
    public void removeTown(Town town) {
        String prefix = town.id() + "|";
        for (NpcData n : new ArrayList<>(plugin.npcs().all())) {
            if (n.type() == NpcType.TOWN_NPC && n.questGroup() != null && n.questGroup().startsWith(prefix)) plugin.npcs().remove(n.id());
        }
    }
}
