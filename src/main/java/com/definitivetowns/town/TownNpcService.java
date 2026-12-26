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
 * Only residents with land (and the managers) may use them; {@link #open} opens their menu.
 *
 * <p>An NPC's link (stored in its NpcData quest-group field) is "townId|npcId".</p>
 *
 * <p>Villages buy townsfolk in the Village NPC menu (config.yml {@code village-npc-menu}): paying gives the buyer
 * an NPC egg that is placed on the village's land. Every NPC has its own upgrades ({@link Upgrade}), each with its
 * own levels. The town's upgrade map holds {@code npc_hired_<id>} once it is paid for and the level of each upgrade as
 * {@code npc_upgrade_<id>_<upgrade>}.</p>
 */
public final class TownNpcService {
    public record Def(String id, Material icon, double price, String entity,
                      String variant, String skinType, String skinValue,
                      double health, List<Upgrade> upgrades, List<String> forge) {
    }

    /** One upgrade of an NPC; {@code maxLevel}: levels open without the help of a town law. */
    public record Upgrade(String id, Material icon, String effect, int maxLevel, List<Level> levels) {
        /** Value at a level (0 = not bought). */
        double value(int level) {
            return level <= 0 || levels.isEmpty() ? 0 : levels.get(Math.min(level, levels.size()) - 1).value();
        }
    }

    /** What a level gives, costs and how many of the NPC's quests the town must have done for it. */
    public record Level(double value, double price, int quests) {
    }

    private final DefinitiveTowns plugin;
    private final Map<String, Def> defs = new LinkedHashMap<>();
    /** Player name -> address of their skin ("" while it is looked up), for skins of type PLAYER. */
    private final Map<String, String> playerSkins = new java.util.HashMap<>();

    public TownNpcService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public void load() {
        defs.clear();
        playerSkins.clear();
        ConfigurationSection root = plugin.configs().get("town-npcs.yml").getConfigurationSection("npcs");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            List<Upgrade> upgrades = new ArrayList<>();
            ConfigurationSection us = s.getConfigurationSection("upgrades");
            if (us != null) for (String key : us.getKeys(false)) {
                List<Level> levels = new ArrayList<>();
                for (Map<?, ?> m : us.getMapList(key + ".levels")) {
                    levels.add(new Level(number(m, "value"), Math.max(0, number(m, "price")), (int) number(m, "quests")));
                }
                upgrades.add(new Upgrade(key, plugin.compat().material(us.getString(key + ".icon"), Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE),
                        us.getString(key + ".effect", ""), us.getInt(key + ".max-level", levels.size()), List.copyOf(levels)));
            }
            defs.put(id, new Def(id, plugin.compat().material(s.getString("icon"), Material.EMERALD),
                    s.getDouble("price", 50000), s.getString("entity", "easy_npc:humanoid"),
                    s.getString("variant", ""), s.getString("skin.type", ""), s.getString("skin.value", ""),
                    s.getDouble("health"), List.copyOf(upgrades), s.getStringList("forge")));
        }
        plugin.getLogger().info("Loaded " + defs.size() + " town NPCs.");
    }

    private static double number(Map<?, ?> m, String key) {
        return m.get(key) instanceof Number n ? n.doubleValue() : 0;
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

    // ------------------------------------------------------------------ upgrades

    private static String hiredKey(Def d) {
        return "npc_hired_" + d.id();
    }

    private static String levelKey(Def d, Upgrade u) {
        return "npc_upgrade_" + d.id() + "_" + u.id();
    }

    /** The town paid for this NPC (Village NPC menu); it may still be an egg. */
    public boolean bought(Town town, Def d) {
        return town.upgradeLevel(hiredKey(d)) > 0 || hired(town, d) != null;
    }

    /**
     * Until 0.28.18 an NPC had tiers ({@code npc_tier_<id>}: 1 = hired, more = trained). A town saved back then keeps
     * what it paid for: each tier above the first is a level of the NPC's first upgrade.
     */
    void migrateTiers(Town town) {
        for (Def d : defs.values()) {
            int tier = town.upgradeLevel("npc_tier_" + d.id());
            if (tier <= 0) continue;
            town.setUpgradeLevel("npc_tier_" + d.id(), 0);
            town.setUpgradeLevel(hiredKey(d), 1);
            if (tier > 1 && !d.upgrades().isEmpty()) town.setUpgradeLevel(levelKey(d, d.upgrades().get(0)), tier - 1);
        }
    }

    /** Level of an NPC's upgrade, 0 = not bought. */
    public int level(Town town, Def d, Upgrade u) {
        return Math.min(u.levels().size(), town.upgradeLevel(levelKey(d, u)));
    }

    /** Highest level the town can buy: the upgrade's max-level, for the Banker plus the town's laws. */
    public int maxLevel(Town town, Def d, Upgrade u) {
        int extra = d.id().equals("banker") ? (int) plugin.laws().effect(town, "banker-levels") : 0;
        return Math.min(u.levels().size(), u.maxLevel() + extra);
    }

    /** The NPC has upgrades and every level of them is bought. */
    public boolean mastered(Town town, Def d) {
        return !d.upgrades().isEmpty() && d.upgrades().stream().allMatch(u -> level(town, d, u) >= u.levels().size());
    }

    /** A Town must pass a law (laws.yml banker-upgrades) before it can buy the Banker's upgrades. */
    public boolean upgradesLocked(Town town, Def d) {
        return d.id().equals("banker") && !plugin.laws().unlocked(town, "banker-upgrades");
    }

    public String upgradeName(Def d, Upgrade u) {
        return plugin.messages().get("town-npcs." + d.id() + ".upgrades." + u.id() + ".name");
    }

    /** What a level gives, e.g. "Sell price: +5%". */
    public String levelText(Def d, Upgrade u, int level) {
        return plugin.messages().get("town-npcs." + d.id() + ".upgrades." + u.id() + ".level",
                "value", com.definitivetowns.util.Text.num(u.value(level)), "money", plugin.economy().format(u.value(level)));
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
     * Best value of an effect over the upgrades of the town's hired NPCs, never below {@code def}.
     * Effects: treasury-limit, sell-bonus-percent (see {@link #effect(Town, Def, String)}).
     */
    public double effect(Town town, String key, double def) {
        double best = def;
        for (Def d : defs.values()) if (bought(town, d)) best = Math.max(best, effect(town, d, key));
        return best;
    }

    /** Best value of an effect over one NPC's own upgrades, 0 = none bought. */
    public double effect(Town town, Def d, String key) {
        double best = 0;
        for (Upgrade u : d.upgrades()) if (u.effect().equals(key)) best = Math.max(best, u.value(level(town, d, u)));
        return best;
    }

    /** Buys the next level of an NPC's upgrade (managers only; treasury, then personal account, then wallet). */
    public Result buyUpgrade(Player p, Town town, Def d, Upgrade u) {
        if (!plugin.isEnabled(Feature.NPCS)) return Result.fail("module-disabled");
        boolean cheat = plugin.cheat(p);
        if (!cheat && !town.role(p.getUniqueId()).canManage()) return Result.fail("town-npcs.no-permission-upgrade");
        if (!bought(town, d)) return Result.fail("town-npcs.not-hired", "npc", name(d));
        if (upgradesLocked(town, d)) return Result.fail("town-npcs.upgrades-locked", "npc", name(d));
        int next = level(town, d, u) + 1;
        String upgrade = upgradeName(d, u);
        if (next > u.levels().size()) return Result.fail("town-npcs.upgrade-max", "upgrade", upgrade);
        if (next > maxLevel(town, d, u)) return Result.fail("town-npcs.upgrade-capped", "upgrade", upgrade, "level", next);
        Level step = u.levels().get(next - 1);
        if (!cheat && questsDone(town, d) < step.quests()) {
            return Result.fail("town-npcs.upgrade-quests", "npc", name(d), "upgrade", upgrade, "level", next,
                    "done", questsDone(town, d), "needed", step.quests());
        }
        if (!cheat) {
            Result paid = plugin.townUpgrades().charge(p, town, step.price());
            if (!paid.success()) return paid;
        }
        town.setUpgradeLevel(levelKey(d, u), next);
        plugin.towns().save(true);
        plugin.towns().broadcast(town, "town-npcs.upgrade-broadcast", "player", p.getName(), "npc", name(d), "upgrade", upgrade, "level", next);
        return Result.ok("town-npcs.upgrade-bought", "npc", name(d), "upgrade", upgrade, "level", next,
                "price", plugin.economy().format(cheat ? 0 : step.price()));
    }

    // ------------------------------------------------------------------ entity / look

    /** Entity type for a town NPC (Easy NPC humanoid by default, a villager without Easy NPC). */
    public EntityType entityType(String link) {
        int bar = link == null ? -1 : link.indexOf('|');
        Def d = bar < 0 ? null : defs.get(link.substring(bar + 1));
        EntityType et = d == null ? null : plugin.compat().entityType(d.entity());
        return et == null ? EntityType.VILLAGER : et;
    }

    /** Address of the NPC's own skin (town-npcs.yml skin), "" = none, or a player's skin that is still being looked up. */
    private String skinUrl(Def d) {
        String value = d.skinValue().trim();
        if (value.isEmpty()) return "";
        if (d.skinType().equalsIgnoreCase("URL")) return value;
        if (!d.skinType().equalsIgnoreCase("PLAYER")) return "";
        String known = playerSkins.putIfAbsent(value, "");
        if (known != null) return known;
        plugin.getServer().createPlayerProfile(value).update().whenComplete((profile, error) ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    java.net.URL skin = error == null ? profile.getTextures().getSkin() : null;
                    if (skin == null) {
                        plugin.getLogger().warning("town-npcs.yml " + d.id() + ": no skin found for the player '" + value + "'.");
                        return;
                    }
                    playerSkins.put(value, skin.toString().replaceFirst("^http:", "https:"));
                    plugin.npcs().spawnAllLoaded(); // the NPCs already standing get it now
                }));
        return "";
    }

    /** Extra /summon NBT giving the NPC its Easy NPC look (built-in variant, player skin or skin URL). */
    public String extraNbt(NpcData npc) {
        Def d = defOf(npc);
        if (d == null) return "";
        String url = skinUrl(d).replace("\\", "").replace("\"", "");
        if (!url.isEmpty()) {
            // Easy NPC shows its default look for a skin without an id; it derives the id from the address like this
            java.util.UUID id = java.util.UUID.nameUUIDFromBytes(url.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            long hi = id.getMostSignificantBits(), lo = id.getLeastSignificantBits();
            return ",SkinData:{Type:\"SECURE_REMOTE_URL\",URL:\"" + url + "\",UUID:[I;" + (int) (hi >> 32) + "," + (int) hi + ","
                    + (int) (lo >> 32) + "," + (int) lo + "]}";
        }
        if (!d.variant().isEmpty()) return ",VariantType:\"" + d.variant().toUpperCase(Locale.ROOT) + "\",SkinData:{Type:\"DEFAULT\"}";
        return "";
    }

    // ------------------------------------------------------------------ actions

    /** Right-click on a town NPC: its menu. Only residents with land and managers. */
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
        town.setUpgradeLevel(hiredKey(d), 1);
        plugin.towns().save(true);
        giveEgg(p, town, d);
        plugin.towns().broadcast(town, "town-npcs.bought-broadcast", "player", p.getName(), "npc", name(d));
        return Result.ok("town-npcs.bought", "npc", name(d), "price", plugin.economy().format(price));
    }

    /**
     * Ender pearl in an NPC's menu: a manager takes the NPC back as its egg (it keeps its upgrades) to place it
     * elsewhere. Everyone else is told they can't move it.
     */
    public Result pickUp(Player p, Town town, Def d) {
        if (!town.role(p.getUniqueId()).canManage() && !plugin.cheat(p)) return Result.fail("town-npcs.cannot-move", "npc", name(d));
        NpcData npc = hired(town, d);
        if (npc == null) return Result.fail("town-npcs.not-hired", "npc", name(d));
        if (town.upgradeLevel(hiredKey(d)) <= 0) town.setUpgradeLevel(hiredKey(d), 1);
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
        if (town.upgradeLevel(hiredKey(d)) <= 0) town.setUpgradeLevel(hiredKey(d), 1);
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
