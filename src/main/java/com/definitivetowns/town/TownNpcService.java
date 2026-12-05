package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.claim.Claim;
import com.definitivetowns.npc.NpcData;
import com.definitivetowns.npc.NpcType;
import com.definitivetowns.util.Result;
import com.definitivetowns.util.ItemBuilder;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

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
 *
 * <p>Villages buy townsfolk in the Village NPC menu (config.yml {@code village-npc-menu}): paying gives the buyer
 * an NPC egg that is placed on the village's land. A bought NPC has a tier (1 at first, raised by its own
 * upgrades later), stored in the town's upgrade map as {@code npc_tier_<id>}; its HP comes from {@code health}
 * per tier and the settlement tier caps the NPC tier ({@code max-tier}).</p>
 */
public final class TownNpcService {
    public record Def(String id, Material icon, int slot, int statusSlot, double price, String entity,
                      String variant, String skinType, String skinValue, List<String> services,
                      List<Double> health, Map<Integer, Integer> maxTier, List<Double> upgradePrices,
                      List<String> upgradeIcons, List<Integer> upgradeQuests, Map<String, List<Double>> effects) {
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
            Map<Integer, Integer> maxTier = new LinkedHashMap<>();
            ConfigurationSection mt = s.getConfigurationSection("max-tier");
            if (mt != null) {
                for (String k : mt.getKeys(false)) {
                    try {
                        maxTier.put(Integer.parseInt(k), mt.getInt(k));
                    } catch (NumberFormatException ignored) {
                        plugin.getLogger().warning("town-npcs.yml " + id + ".max-tier: keys must be settlement tiers (numbers)");
                    }
                }
            }
            Map<String, List<Double>> effects = new LinkedHashMap<>();
            ConfigurationSection ef = s.getConfigurationSection("effects");
            if (ef != null) for (String k : ef.getKeys(false)) effects.put(k, ef.getDoubleList(k));
            defs.put(id, new Def(id, plugin.compat().material(s.getString("icon"), Material.EMERALD), s.getInt("slot", -1),
                    s.getInt("status-slot", -1), s.getDouble("price", 50000), s.getString("entity", "easy_npc:humanoid"),
                    s.getString("variant", ""), s.getString("skin.type", ""), s.getString("skin.value", ""),
                    s.getStringList("services"), s.getDoubleList("health"), maxTier,
                    s.getDoubleList("upgrade-prices"), s.getStringList("upgrade-icons"), s.getIntegerList("upgrade-quests"),
                    effects));
        }
        plugin.getLogger().info("Loaded " + defs.size() + " town NPCs.");
        for (Def d : defs.values()) {
            if (d.upgradePrices().isEmpty() && !d.health().isEmpty()) {
                plugin.getLogger().warning("town-npcs.yml " + d.id() + " has no upgrade-prices: its upgrade menu has no tiers to buy.");
            }
        }
    }

    public List<Def> all() {
        return Collections.unmodifiableList(new ArrayList<>(defs.values()));
    }

    public Def get(String id) {
        return defs.get(id);
    }

    public String name(Def d) {
        return plugin.messages().get("town-npcs." + d.id() + ".name");
    }

    private static String link(Town town, Def d) {
        return town.id() + "|" + d.id();
    }

    private Def defOf(NpcData npc) {
        return defOfLink(npc.questGroup());
    }

    private Town townOf(NpcData npc) {
        return townOfLink(npc.questGroup());
    }

    private Def defOfLink(String link) {
        int bar = link == null ? -1 : link.indexOf('|');
        return bar < 0 ? null : defs.get(link.substring(bar + 1));
    }

    private Town townOfLink(String link) {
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

    // ------------------------------------------------------------------ tiers / health

    private static String tierKey(Def d) {
        return "npc_tier_" + d.id();
    }

    /** The town paid for this NPC (Village NPC menu); it may still be an egg. */
    public boolean bought(Town town, Def d) {
        return town.upgradeLevel(tierKey(d)) > 0 || hired(town, d) != null;
    }

    /** NPC tier: 1 once bought, raised by the NPC's own upgrades (later). */
    public int tier(Town town, Def d) {
        return Math.max(1, town.upgradeLevel(tierKey(d)));
    }

    /** Highest NPC tier the settlement's tier allows (town-npcs.yml max-tier), else every health step. */
    public int maxTier(Town town, Def d) {
        int steps = Math.max(1, Math.max(d.health().size(), d.upgradePrices().size() + 1));
        return Math.min(steps, d.maxTier().getOrDefault(town.tier(), steps));
    }

    /** Every tier the NPC has (tier 1 plus one per upgrade price). */
    public int tierCount(Def d) {
        return Math.max(1, Math.max(d.health().size(), d.upgradePrices().size() + 1));
    }

    /** Quests of this NPC the town must have completed before buying {@code toTier} (0 = none). */
    public int questsNeeded(Def d, int toTier) {
        int i = toTier - 2;
        return i < 0 || i >= d.upgradeQuests().size() ? 0 : d.upgradeQuests().get(i);
    }

    private static String questKey(Def d) {
        return "npc_quests_" + d.id();
    }

    /** Quests of this NPC (quests.yml group = the NPC id, e.g. "banker") completed by the town's members. */
    public int questsDone(Town town, Def d) {
        return town.upgradeLevel(questKey(d));
    }

    /** A member turned in a quest: counts for their town when its group is a townsfolk id. */
    public void recordQuest(Player p, String group) {
        Def d = group == null ? null : defs.get(group);
        Town town = d == null ? null : plugin.towns().townOf(p.getUniqueId());
        if (town == null) return;
        town.setUpgradeLevel(questKey(d), questsDone(town, d) + 1);
        plugin.towns().save(true);
    }

    /**
     * Best value of a townsfolk effect over the town's bought NPCs at their tier (town-npcs.yml effects, one
     * value per tier), never below {@code def}. Effects: treasury-limit (Banker), sell-bonus-percent (Miner,
     * Lumberjack; used by NPC trading later).
     */
    public double effect(Town town, String key, double def) {
        double best = def;
        for (Def d : defs.values()) {
            List<Double> values = d.effects().get(key);
            if (values == null || values.isEmpty() || !bought(town, d)) continue;
            double v = values.get(Math.min(tier(town, d), values.size()) - 1);
            if (v > best) best = v;
        }
        return best;
    }

    /** Price of reaching {@code toTier} (2 = the first upgrade); -1 when it has no price. */
    public double upgradePrice(Def d, int toTier) {
        int i = toTier - 2;
        return i < 0 || i >= d.upgradePrices().size() ? -1 : d.upgradePrices().get(i);
    }

    /** The tool shown for a tier (town-npcs.yml upgrade-icons, tier 1 first), else the NPC's icon. */
    public Material tierIcon(Def d, int tier) {
        if (d.upgradeIcons().isEmpty()) return d.icon();
        if (tier < 1) tier = 1;
        return plugin.compat().material(d.upgradeIcons().get(Math.min(tier, d.upgradeIcons().size()) - 1), d.icon());
    }

    /**
     * Buys the NPC's next tier (managers only; treasury, then personal account, then wallet). The settlement's
     * tier caps how far an NPC can rise (max-tier). Its bonuses per tier come later.
     */
    public Result upgradeTier(Player p, Town town, Def d) {
        if (!plugin.isEnabled(Feature.NPCS)) return Result.fail("module-disabled");
        boolean cheat = plugin.cheat(p);
        if (!cheat && !town.role(p.getUniqueId()).canManage()) return Result.fail("town-npcs.no-permission-upgrade");
        if (!bought(town, d)) return Result.fail("town-npcs.not-hired", "npc", name(d));
        int next = tier(town, d) + 1;
        if (next > maxTier(town, d)) {
            return Result.fail(next > tierCount(d) ? "town-npcs.tier-max" : "town-npcs.tier-capped", "npc", name(d),
                    "tier", tier(town, d));
        }
        double price = Math.max(0, upgradePrice(d, next));
        int needed = questsNeeded(d, next);
        if (!cheat && questsDone(town, d) < needed) {
            return Result.fail("town-npcs.tier-quests", "npc", name(d), "done", questsDone(town, d), "needed", needed, "tier", next);
        }
        if (!cheat) {
            Result paid = plugin.townUpgrades().charge(p, town, price);
            if (!paid.success()) return paid;
        }
        town.setUpgradeLevel(tierKey(d), next);
        plugin.towns().save(true);
        plugin.towns().broadcast(town, "town-npcs.tier-broadcast", "player", p.getName(), "npc", name(d), "tier", next);
        return Result.ok("town-npcs.tier-bought", "npc", name(d), "tier", next, "price", plugin.economy().format(price));
    }

    /** The NPC's HP at its tier (town-npcs.yml health, one value per tier); 0 when not configured. */
    public double health(Town town, Def d) {
        if (d.health().isEmpty()) return 0;
        return d.health().get(Math.min(tier(town, d), d.health().size()) - 1);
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
        if (town.upgradeLevel(tierKey(d)) <= 0) town.setUpgradeLevel(tierKey(d), 1);
        plugin.towns().save(true);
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
        if (d.id().equals("banker")) com.definitivetowns.gui.Menus.banker(p, npc);
        else com.definitivetowns.gui.Menus.classNpc(p, npc); // Miner, Lumberjack and the other classes
    }

    /** Town and definition of a hired NPC (null when it is not a town NPC). */
    public Town townOfNpc(NpcData npc) {
        return townOf(npc);
    }

    public Def defOfNpc(NpcData npc) {
        return defOf(npc);
    }

    // ------------------------------------------------------------------ Village NPC menu: buying an egg

    /**
     * Buys a townsfolk for a village (managers only): paid from the treasury, then the buyer's personal account,
     * then their wallet; the buyer receives the NPC egg. If it was bought but the egg was never placed, a
     * replacement egg is handed out for free.
     */
    public Result buy(Player p, Town town, Def d, double price) {
        if (!plugin.isEnabled(Feature.NPCS)) return Result.fail("module-disabled");
        boolean cheat = plugin.cheat(p);
        if (!cheat && !town.role(p.getUniqueId()).canManage()) return Result.fail("town-npcs.no-permission");
        if (hired(town, d) != null) return Result.fail("town-npcs.already-hired", "npc", name(d));
        if (bought(town, d)) {
            giveEgg(p, town, d);
            return Result.ok("town-npcs.egg-regiven", "npc", name(d));
        }
        if (!cheat) {
            Result paid = plugin.townUpgrades().charge(p, town, price);
            if (!paid.success()) return paid;
        }
        town.setUpgradeLevel(tierKey(d), 1);
        plugin.towns().save(true);
        giveEgg(p, town, d);
        plugin.towns().broadcast(town, "town-npcs.bought-broadcast", "player", p.getName(), "npc", name(d));
        return Result.ok("town-npcs.bought", "npc", name(d), "price", plugin.economy().format(price));
    }

    /**
     * Ender pearl in an NPC's menu: a manager takes the NPC back as its egg (it keeps its tier) to place it
     * elsewhere. Everyone else is told they can't move it.
     */
    public Result pickUp(Player p, Town town, Def d) {
        if (!town.role(p.getUniqueId()).canManage() && !plugin.cheat(p)) return Result.fail("town-npcs.cannot-move", "npc", name(d));
        NpcData npc = hired(town, d);
        if (npc == null) return Result.fail("town-npcs.not-hired", "npc", name(d));
        if (town.upgradeLevel(tierKey(d)) <= 0) town.setUpgradeLevel(tierKey(d), 1);
        plugin.towns().save(true);
        plugin.npcs().remove(npc.id());
        giveEgg(p, town, d);
        return Result.ok("town-npcs.picked-up", "npc", name(d));
    }

    public ItemStack egg(Town town, Def d) {
        var cfg = plugin.configs().main();
        String base = "village-npc-menu.egg.";
        Material mat = plugin.compat().material(cfg.getString(base + "material"), Material.VILLAGER_SPAWN_EGG);
        ItemStack item = new ItemBuilder(mat)
                .name(plugin.messages().get("town-npcs.egg-name", "npc", name(d), "town", town.name()))
                .lore(plugin.messages().list("town-npcs.egg-lore", "npc", name(d), "town", town.name()))
                .modelData(cfg.getInt(base + "custom-model-data", 0))
                .glow(cfg.getBoolean(base + "glow", true))
                .build();
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(plugin.keys().npcEgg, PersistentDataType.STRING, link(town, d));
            item.setItemMeta(meta);
        }
        return item;
    }

    private void giveEgg(Player p, Town town, Def d) {
        for (ItemStack left : p.getInventory().addItem(egg(town, d)).values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), left);
        }
    }

    public boolean isEgg(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(plugin.keys().npcEgg, PersistentDataType.STRING);
    }

    /** Places a townsfolk from its egg: a manager of its town, on that town's land, once. */
    public Result placeEgg(Player p, EquipmentSlot hand, ItemStack egg, Location loc) {
        String link = egg.getItemMeta().getPersistentDataContainer().get(plugin.keys().npcEgg, PersistentDataType.STRING);
        Town town = townOfLink(link);
        Def d = defOfLink(link);
        if (town == null || d == null) {
            consume(p, hand);
            return Result.fail("town-npcs.egg-invalid");
        }
        if (!town.isMember(p.getUniqueId()) || (!town.role(p.getUniqueId()).canManage() && !plugin.cheat(p))) {
            return Result.fail("town-npcs.egg-not-yours", "town", town.name());
        }
        if (hired(town, d) != null) {
            consume(p, hand);
            return Result.fail("town-npcs.already-hired", "npc", name(d));
        }
        Claim c = plugin.claims().at(loc);
        if (c == null || !c.townLand() || !town.id().equals(c.townId())) return Result.fail("town-npcs.not-on-town-land");
        if (town.upgradeLevel(tierKey(d)) <= 0) town.setUpgradeLevel(tierKey(d), 1);
        plugin.towns().save(true);
        plugin.npcs().create(NpcType.TOWN_NPC, loc, name(d), link(town, d));
        consume(p, hand);
        return Result.ok("town-npcs.placed", "npc", name(d));
    }

    private static void consume(Player player, EquipmentSlot hand) {
        PlayerInventory inv = player.getInventory();
        ItemStack it = hand == EquipmentSlot.OFF_HAND ? inv.getItemInOffHand() : inv.getItemInMainHand();
        if (it == null) return;
        it.setAmount(it.getAmount() - 1);
        if (hand == EquipmentSlot.OFF_HAND) inv.setItemInOffHand(it.getAmount() <= 0 ? null : it);
        else inv.setItemInMainHand(it.getAmount() <= 0 ? null : it);
    }

    /** Disbanding: the town's NPCs leave. */
    public void removeTown(Town town) {
        String prefix = town.id() + "|";
        for (NpcData n : new ArrayList<>(plugin.npcs().all())) {
            if (n.type() == NpcType.TOWN_NPC && n.questGroup() != null && n.questGroup().startsWith(prefix)) plugin.npcs().remove(n.id());
        }
    }
}
