package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.gui.Menus;
import com.definitivetowns.npc.NpcData;
import com.definitivetowns.npc.NpcType;
import com.definitivetowns.storage.YamlFile;
import com.definitivetowns.util.ItemBuilder;
import com.definitivetowns.util.Result;
import com.definitivetowns.util.Text;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Founding a town: {@code /dt create} asks for a name in chat, gives a Mayor egg, the egg
 * places the Mayor NPC, and the NPC collects building materials (in any number of batches).
 * Once every material is delivered the town is created with a (2r+1)x(2r+1) chunk core around the NPC.
 */
public final class FoundingService {
    private final DefinitiveTowns plugin;
    private final Map<UUID, FoundingProject> projects = new LinkedHashMap<>();
    /** Players typing a town name in chat -> prompt expiry (millis). Read from the async chat thread. */
    private final Map<UUID, Long> prompts = new ConcurrentHashMap<>();
    private YamlFile file;

    public FoundingService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private ConfigurationSection cfg() {
        ConfigurationSection s = plugin.configs().main().getConfigurationSection("town-founding");
        return s != null ? s : new YamlConfiguration();
    }

    // ------------------------------------------------------------------ persistence

    public void load() {
        file = plugin.storage().file("foundings.yml");
        projects.clear();
        ConfigurationSection root = file.cfg().getConfigurationSection("projects");
        if (root != null) {
            for (String key : root.getKeys(false)) {
                ConfigurationSection s = root.getConfigurationSection(key);
                if (s == null) continue;
                try {
                    UUID owner = UUID.fromString(key);
                    FoundingProject p = new FoundingProject(owner, s.getString("name", "Town"), s.getLong("created"));
                    if (s.getString("npc") != null) p.place(s.getString("npc"), s.getString("world"), s.getInt("x"), s.getInt("z"));
                    ConfigurationSection d = s.getConfigurationSection("delivered");
                    if (d != null) for (String m : d.getKeys(false)) p.addDelivered(m, d.getInt(m));
                    ConfigurationSection ri = s.getConfigurationSection("refund.items");
                    if (ri != null) for (String m : ri.getKeys(false)) p.refundItems().put(m, ri.getInt(m));
                    p.addRefundMoney(s.getDouble("refund.money"));
                    projects.put(owner, p);
                } catch (IllegalArgumentException e) {
                    plugin.getLogger().warning("Skipping corrupt town founding " + key + ": " + e.getMessage());
                    file.entrySkipped();
                }
            }
        }
        requirements(); // logs invalid entries once at startup
    }

    public void save(boolean async) {
        if (file == null) return;
        YamlConfiguration c = file.clear();
        for (FoundingProject p : projects.values()) {
            String k = "projects." + p.owner() + ".";
            c.set(k + "name", p.townName());
            c.set(k + "created", p.createdAt());
            if (p.placed()) {
                c.set(k + "npc", p.npcId());
                c.set(k + "world", p.world());
                c.set(k + "x", p.chunkX());
                c.set(k + "z", p.chunkZ());
            }
            for (Map.Entry<String, Integer> e : p.deliveredMap().entrySet()) c.set(k + "delivered." + e.getKey(), e.getValue());
            for (Map.Entry<String, Integer> e : p.refundItems().entrySet()) c.set(k + "refund.items." + e.getKey(), e.getValue());
            if (p.refundMoney() > 0) c.set(k + "refund.money", p.refundMoney());
        }
        file.save(async);
    }

    // ------------------------------------------------------------------ lookups

    public List<MaterialRequirement> requirements() {
        // village-cost replaced village-requirements (0.23.3), so new prices reach servers with an older config.yml
        String key = cfg().isList("village-cost") ? "village-cost" : "village-requirements";
        return MaterialRequirement.parse(plugin, cfg().getMapList(key), rows().size(), "town-founding." + key);
    }

    /** GUI rows (1-4 by default) that show one requirement each (config town-founding.menu.rows). */
    public List<Integer> rows() {
        List<Integer> rows = cfg().getIntegerList("menu.rows");
        return rows.isEmpty() ? List.of(1, 2, 3, 4) : rows;
    }

    /** Chunks claimed around the Mayor in every direction: the first tier's claim radius (1 = 3x3). */
    public int radius() {
        return plugin.tiers().tier(1).claimRadius();
    }

    public FoundingProject projectOf(UUID owner) {
        return projects.get(owner);
    }

    public FoundingProject byNpc(String npcId) {
        if (npcId == null) return null;
        for (FoundingProject p : projects.values()) if (npcId.equals(p.npcId())) return p;
        return null;
    }

    public Collection<FoundingProject> all() {
        return Collections.unmodifiableCollection(projects.values());
    }

    public boolean complete(FoundingProject p) {
        for (MaterialRequirement r : requirements()) if (p.delivered(r) < r.amount()) return false;
        return true;
    }

    /** Overall progress 0..100 over all materials. */
    public int percent(FoundingProject p) {
        long need = 0, have = 0;
        for (MaterialRequirement r : requirements()) {
            need += r.amount();
            have += Math.min(r.amount(), p.delivered(r));
        }
        return need == 0 ? 100 : (int) Math.floor(have * 100.0 / need);
    }

    private boolean nameReserved(String name, UUID except) {
        for (FoundingProject p : projects.values()) {
            if (!p.owner().equals(except) && p.townName().equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    private Result featureCheck() {
        if (!plugin.isEnabled(Feature.TOWNS) || !plugin.isEnabled(Feature.TOWN_FOUNDING) || !plugin.isEnabled(Feature.NPCS)) {
            return Result.fail("module-disabled");
        }
        return null;
    }

    // ------------------------------------------------------------------ step 1: name

    /** {@code /dt create [name]}: asks for the name in chat (or uses the given one) and hands out the egg. */
    public Result start(Player player, String name) {
        Result off = featureCheck();
        if (off != null) return off;
        if (plugin.towns().townOf(player.getUniqueId()) != null) return Result.fail("town.already-in-town");
        FoundingProject existing = projects.get(player.getUniqueId());
        if (existing != null) {
            if (!existing.placed()) {
                giveEgg(player, existing);
                return Result.ok("founding.egg-regiven", "town", existing.townName());
            }
            NpcData npc = plugin.npcs().get(existing.npcId());
            return Result.fail("founding.in-progress", "town", existing.townName(),
                    "world", existing.world(), "x", npc == null ? existing.chunkX() * 16 : (int) npc.x(),
                    "y", npc == null ? 0 : (int) npc.y(), "z", npc == null ? existing.chunkZ() * 16 : (int) npc.z());
        }
        if (name != null) return chooseName(player, name);
        long seconds = Math.max(5, cfg().getLong("name-prompt-seconds", 60));
        long expires = System.currentTimeMillis() + seconds * 1000L;
        prompts.put(player.getUniqueId(), expires);
        UUID id = player.getUniqueId();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (prompts.remove(id, expires)) {
                Player online = plugin.getServer().getPlayer(id);
                if (online != null) plugin.messages().send(online, "founding.prompt-expired");
            }
        }, seconds * 20L);
        return Result.ok("founding.prompt", "seconds", seconds, "cancel", cancelWord());
    }

    private String cancelWord() {
        return cfg().getString("cancel-word", "cancel");
    }

    public boolean awaitingName(UUID player) {
        Long expires = prompts.get(player);
        return expires != null && expires > System.currentTimeMillis();
    }

    public void cancelPrompt(UUID player) {
        prompts.remove(player);
    }

    /** Chat answer to the name prompt (main thread). */
    public void handleNameInput(Player player, String text) {
        if (!awaitingName(player.getUniqueId())) return;
        String name = text.trim();
        if (name.equalsIgnoreCase(cancelWord())) {
            prompts.remove(player.getUniqueId());
            plugin.messages().send(player, "founding.prompt-cancelled");
            return;
        }
        Result r = chooseName(player, name);
        r.send(player);
        if (r.success()) prompts.remove(player.getUniqueId());
        else plugin.messages().send(player, "founding.prompt-retry", "cancel", cancelWord());
    }

    private Result chooseName(Player player, String name) {
        Result off = featureCheck();
        if (off != null) return off;
        if (plugin.towns().townOf(player.getUniqueId()) != null) return Result.fail("town.already-in-town");
        if (projects.containsKey(player.getUniqueId())) return Result.fail("founding.already-started");
        Result bad = plugin.towns().checkName(name);
        if (bad != null) return bad;
        if (nameReserved(name, player.getUniqueId())) return Result.fail("town.name-taken", "town", name);
        FoundingProject p = new FoundingProject(player.getUniqueId(), name, System.currentTimeMillis());
        projects.put(player.getUniqueId(), p);
        save(true);
        giveEgg(player, p);
        return Result.ok("founding.egg-received", "town", name);
    }

    // ------------------------------------------------------------------ step 2: egg

    public ItemStack egg(FoundingProject p) {
        ConfigurationSection e = cfg().getConfigurationSection("egg");
        Material mat = plugin.compat().material(e == null ? null : e.getString("material"), Material.VILLAGER_SPAWN_EGG);
        ItemStack item = new ItemBuilder(mat)
                .name(plugin.messages().get("founding.egg-name", "town", p.townName()))
                .lore(plugin.messages().list("founding.egg-lore", "town", p.townName(),
                        "size", radius() * 2 + 1))
                .modelData(e == null ? 0 : e.getInt("custom-model-data", 0))
                .glow(e != null && e.getBoolean("glow", true))
                .build();
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(plugin.keys().townEgg, PersistentDataType.STRING, p.owner().toString());
            item.setItemMeta(meta);
        }
        return item;
    }

    private void giveEgg(Player player, FoundingProject p) {
        for (ItemStack left : player.getInventory().addItem(egg(p)).values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), left);
        }
    }

    public boolean isEgg(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(plugin.keys().townEgg, PersistentDataType.STRING);
    }

    private UUID eggOwner(ItemStack item) {
        if (!isEgg(item)) return null;
        try {
            return UUID.fromString(item.getItemMeta().getPersistentDataContainer().get(plugin.keys().townEgg, PersistentDataType.STRING));
        } catch (IllegalArgumentException | NullPointerException e) {
            return null;
        }
    }

    /** Places the Mayor NPC from an egg. */
    public Result placeEgg(Player player, EquipmentSlot hand, ItemStack egg, Location loc) {
        Result off = featureCheck();
        if (off != null) return off;
        UUID owner = eggOwner(egg);
        FoundingProject p = owner == null ? null : projects.get(owner);
        if (p == null || p.placed()) {
            consume(player, hand);
            return Result.fail("founding.egg-invalid");
        }
        if (cfg().getBoolean("egg-owner-only", true) && !owner.equals(player.getUniqueId())) return Result.fail("founding.egg-not-yours");
        if (plugin.towns().townOf(player.getUniqueId()) != null) return Result.fail("town.already-in-town");
        String world = loc.getWorld().getName();
        int cx = loc.getBlockX() >> 4, cz = loc.getBlockZ() >> 4;
        if (cfg().getStringList("worlds-blacklist").contains(world)) return Result.fail("founding.world-disabled");
        if (plugin.isEnabled(Feature.CLAIMS)) {
            Result area = plugin.claims().checkTownArea(world, cx, cz, radius(), player.getUniqueId(), null);
            if (!area.success()) return area;
        }
        int buffer = plugin.configs().main().getInt("claims.min-distance-from-other-towns-chunks", 2);
        int spacing = radius() * 2 + buffer;
        for (FoundingProject other : projects.values()) {
            if (other == p || !other.placed() || !world.equals(other.world())) continue;
            if (Math.abs(other.chunkX() - cx) <= spacing && Math.abs(other.chunkZ() - cz) <= spacing) {
                return Result.fail("founding.area-reserved", "town", other.townName());
            }
        }
        NpcData npc = plugin.npcs().create(NpcType.TOWN_MANAGER, loc, null, "default");
        p.place(npc.id(), world, cx, cz);
        plugin.npcs().refresh(npc.id()); // now it knows its founder
        save(true);
        consume(player, hand);
        return Result.ok("founding.placed", "town", p.townName(), "size", radius() * 2 + 1);
    }

    private static void consume(Player player, EquipmentSlot hand) {
        PlayerInventory inv = player.getInventory();
        ItemStack it = hand == EquipmentSlot.OFF_HAND ? inv.getItemInOffHand() : inv.getItemInMainHand();
        if (it == null) return;
        it.setAmount(it.getAmount() - 1);
        if (hand == EquipmentSlot.OFF_HAND) inv.setItemInOffHand(it.getAmount() <= 0 ? null : it);
        else inv.setItemInMainHand(it.getAmount() <= 0 ? null : it);
    }

    // ------------------------------------------------------------------ step 3: materials

    /** Right-click on a Mayor NPC. */
    public void openManager(Player player, NpcData npc) {
        FoundingProject p = byNpc(npc.id());
        if (p != null) {
            Menus.founding(player, p);
            return;
        }
        Town town = plugin.towns().byManagerNpc(npc.id());
        if (town == null) {
            plugin.messages().send(player, "founding.manager-unlinked");
        } else if (town.isMember(player.getUniqueId()) && plugin.plots().landless(player.getUniqueId(), town)) {
            plugin.messages().send(player, "plot.npc-needs-land", "days", plugin.plots().daysLeft(player.getUniqueId(), town));
        } else if (town.isMember(player.getUniqueId())) {
            Menus.town(player);
        } else {
            plugin.messages().send(player, "founding.manager-of", "town", town.name());
        }
    }

    /**
     * Deposits up to {@code max} of a requirement: items from the storage slots ({@code onlySlot} >= 0 limits it
     * to that slot) or money from the wallet. Once everything is in, the GUI's finish button turns green.
     */
    public void deliver(Player player, FoundingProject p, MaterialRequirement req, int max, int onlySlot) {
        if (!p.owner().equals(player.getUniqueId())) {
            plugin.messages().send(player, "founding.owner-only");
            return;
        }
        String name = req.displayName(plugin);
        int need = req.amount() - p.delivered(req);
        if (need <= 0) {
            plugin.messages().send(player, "founding.material-done", "material", name);
            return;
        }
        int taken;
        if (req.money()) {
            if (!plugin.economy().available()) {
                plugin.messages().send(player, "economy-unavailable");
                return;
            }
            taken = MaterialDelivery.takeMoney(plugin, player, Math.min(need, max));
            if (taken <= 0) {
                plugin.messages().send(player, "founding.no-money", "amount", plugin.economy().format(Math.min(need, max)));
                return;
            }
            p.addRefundMoney(taken);
        } else {
            taken = MaterialDelivery.take(player, req, Math.min(need, max), onlySlot, p.refundItems());
            if (taken <= 0) {
                plugin.messages().send(player, "founding.nothing-to-deliver", "material", name);
                return;
            }
        }
        p.addDelivered(req.key(), taken);
        save(true);
        player.saveData(); // a crash must not bring back delivered items
        if (req.money()) {
            plugin.messages().send(player, "founding.paid", "amount", plugin.economy().format(taken),
                    "delivered", plugin.economy().format(p.delivered(req)), "required", plugin.economy().format(req.amount()));
        } else {
            plugin.messages().send(player, "founding.delivered", "amount", taken, "material", name,
                    "delivered", p.delivered(req), "required", req.amount());
        }
        if (complete(p)) plugin.messages().send(player, "founding.ready", "town", p.townName());
    }

    /** Left click on a hopper: everything. Right click: one batch (64 items / $1000, config town-founding.right-click). */
    public int batch(MaterialRequirement req) {
        return req.money() ? Math.max(1, cfg().getInt("right-click.money", 1000)) : Math.max(1, cfg().getInt("right-click.items", 64));
    }

    /** Clicking a stack in the own inventory while the founding GUI is open delivers that stack. */
    public void deliverSlot(Player player, FoundingProject p, int slot, ItemStack clicked) {
        if (clicked == null || clicked.getType().isAir() || slot < 0 || slot > 35) return;
        for (MaterialRequirement req : requirements()) {
            if (req.accepts(clicked)) {
                deliver(player, p, req, Integer.MAX_VALUE, slot);
                return;
            }
        }
        plugin.messages().send(player, "founding.not-required", "material", Text.pretty(clicked.getType().name()));
    }

    /** Creates the town once every material is delivered. Safe to call again if it failed before. */
    public void tryFound(Player player, FoundingProject p) {
        if ((!complete(p) && !plugin.cheat(player)) || !p.placed()) return;
        if (!p.owner().equals(player.getUniqueId())) {
            plugin.messages().send(player, "founding.owner-only");
            return;
        }
        if (plugin.isEnabled(Feature.CLAIMS)) {
            Result area = plugin.claims().checkTownArea(p.world(), p.chunkX(), p.chunkZ(), radius(), player.getUniqueId(), null);
            if (!area.success()) {
                area.send(player);
                plugin.messages().send(player, "founding.found-retry");
                return;
            }
        }
        Result created = plugin.towns().create(player, p.townName());
        created.send(player);
        if (!created.success()) {
            plugin.messages().send(player, "founding.found-retry");
            return;
        }
        Town town = plugin.towns().townOf(player.getUniqueId());
        town.setCore(p.npcId(), p.world(), p.chunkX(), p.chunkZ());
        int chunks = plugin.isEnabled(Feature.CLAIMS)
                ? plugin.claims().claimTownLand(town, p.world(), p.chunkX(), p.chunkZ(), radius()) : 0;
        plugin.towns().save(true);
        projects.remove(p.owner());
        save(true);
        plugin.messages().send(player, "founding.founded", "town", town.name(), "chunks", chunks, "size", radius() * 2 + 1);
        String sound = cfg().getString("founded-sound", "");
        if (sound != null && !sound.isBlank()) player.playSound(player.getLocation(), sound.toLowerCase(Locale.ROOT), 1f, 1f);
    }

    /** {@code /dt create cancel}: removes the Mayor and gives (part of) the materials back. */
    public Result cancel(Player player) {
        FoundingProject p = projects.remove(player.getUniqueId());
        prompts.remove(player.getUniqueId());
        if (p == null) return Result.fail("founding.none");
        if (p.npcId() != null) plugin.npcs().remove(p.npcId());
        double percent = Math.max(0, Math.min(100, cfg().getDouble("cancel-refund-percent", 100))) / 100.0;
        Map<String, Integer> items = p.refundItems().isEmpty() && p.refundMoney() <= 0 ? p.deliveredMap() : p.refundItems();
        int refunded = 0;
        for (Map.Entry<String, Integer> e : items.entrySet()) {
            Material m = Material.matchMaterial(e.getKey());
            int amount = (int) Math.floor(e.getValue() * percent);
            if (m == null || amount <= 0) continue;
            refunded += amount;
            while (amount > 0) {
                int stack = Math.min(amount, m.getMaxStackSize());
                amount -= stack;
                for (ItemStack left : player.getInventory().addItem(new ItemStack(m, stack)).values()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), left);
                }
            }
        }
        double money = p.refundMoney() * percent;
        if (money > 0) {
            plugin.economy().deposit(player, money);
            plugin.messages().send(player, "founding.cancel-money", "amount", plugin.economy().format(money));
        }
        save(true);
        player.saveData(); // a crash must not lose the returned materials
        return Result.ok("founding.cancelled", "town", p.townName(), "amount", refunded);
    }
}
