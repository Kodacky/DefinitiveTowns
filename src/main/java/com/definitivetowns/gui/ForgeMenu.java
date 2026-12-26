package com.definitivetowns.gui;

import com.definitivetowns.forge.ForgeService;
import com.definitivetowns.npc.NpcData;
import com.definitivetowns.town.Town;
import com.definitivetowns.town.TownNpcService;
import com.definitivetowns.util.Result;
import com.definitivetowns.util.Text;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * The Forge (design 2026-12-12; anvil in a townsfolk's menu), layout in config.yml {@code forge-gui}. Clicking a
 * weapon in the inventory moves it into the forge (both item frames show it; clicking a frame gives it back, so does
 * closing the menu). Left = gems: the sockets fill from the bottom up, a rarity opens that many (red pane = locked,
 * orange = open); clicking a gem in the inventory sets it into the lowest free socket, clicking a set gem takes it
 * out; the sign sums up the gems. Right = ascension: panes in the colour of the weapon's rarity, the button raises
 * the rarity (its tooltip shows the new stats, the price and whether you can afford it).
 * <p>While it lies in the forge the weapon is also written into the player's own data, which the server saves
 * together with the inventory: after a crash {@link #restore} hands it back when they join.</p>
 */
public final class ForgeMenu {
    private static final String BASE = "forge-gui.";
    private static final String MT = "gui.forge-gui.";
    /** Open forges, so their weapons go back to their owners when the plugin stops. */
    private static final Set<ForgeMenu> OPEN = Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());

    private final Player p;
    private final NpcData npc;
    private final Gui gui;
    private ItemStack weapon;
    private int weaponSlot = -1;

    ForgeMenu(Player p, NpcData npc) {
        this.p = p;
        this.npc = npc;
        var tn = Menus.plugin().townNpcs();
        var d = tn.defOfNpc(npc);
        this.gui = new Gui(Menus.msg().get(MT + "title", "npc", d == null ? "" : tn.name(d)));
    }

    private static ForgeService forge() {
        return Menus.plugin().forge();
    }

    private static org.bukkit.configuration.file.YamlConfiguration cfg() {
        return Menus.plugin().configs().main();
    }

    /** The town this forge stands in (null once it is disbanded). */
    private Town town() {
        return Menus.plugin().townNpcs().townOfNpc(npc);
    }

    void open() {
        var tn = Menus.plugin().townNpcs();
        Town town = town();
        TownNpcService.Def d = tn.defOfNpc(npc);
        if (town == null || d == null) return;
        ItemStack corner = Menus.cfgIcon(BASE + "corner", Material.NETHER_STAR).name(" ").build();
        for (int s : cfg().getIntegerList(BASE + "corner.slots")) gui.set(s, corner);
        ItemStack accent = Menus.accentPane(BASE);
        for (int s : cfg().getIntegerList(BASE + "accent.slots")) gui.set(s, accent);
        gui.set(Menus.cfgSlot(BASE + "info", 4), Menus.cfgIcon(BASE + "info", Material.ANVIL)
                .name(Menus.msg().get(MT + "info-name", "npc", tn.name(d))).lore(Menus.msg().list(MT + "info-lore", "npc", tn.name(d), "items", Menus.msg().get("town-npcs." + d.id() + ".forge-items"))).build());
        gui.set(Menus.cfgSlot(BASE + "back", 49), Menus.cfgIcon(BASE + "back", Material.ARROW).name(Menus.msg().get("gui.back")).build(),
                e -> tn.open(p, npc)); // the close handler gives the weapon back
        render();
        gui.fill(Menus.cfgIcon(BASE + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build());
        gui.onPlayerInventoryClick(e -> {
            if (e.getClickedInventory() != p.getInventory()) return;
            clickInventory(e.getSlot());
        });
        gui.onClose(() -> {
            giveBackQuietly();
            OPEN.remove(this);
        });
        OPEN.add(this);
        gui.open(p);
    }

    // ------------------------------------------------------------------ drawing

    private void render() {
        var msg = Menus.msg();
        var forge = forge();
        boolean has = weapon != null;
        int rarity = has ? forge.rarity(weapon) : -1;

        // the weapon in both frames (click = take it back)
        for (String frame : List.of("gem-frame", "ascend-frame")) {
            int slot = Menus.cfgSlot(BASE + frame, frame.equals("gem-frame") ? 19 : 24);
            if (has) gui.set(slot, withLore(weapon.clone(), msg.list(MT + "frame-take")), e -> giveBack());
            else gui.set(slot, Menus.cfgIcon(BASE + frame, frame.equals("gem-frame") ? Material.ITEM_FRAME : Material.GLOW_ITEM_FRAME)
                    .name(msg.get(MT + "frame-empty-name")).lore(msg.list(MT + "frame-empty-lore")).build(), null);
        }

        // ---- gems (left)
        List<Integer> sockets = cfg().getIntegerList(BASE + "gem-sockets.slots");
        List<Integer> locks = cfg().getIntegerList(BASE + "gem-locks.slots");
        int open = has ? forge.sockets(weapon) : 0;
        List<String> set = has ? forge.socketed(weapon) : List.of();
        for (int i = 0; i < sockets.size(); i++) {
            final int index = i;
            boolean unlocked = i < open;
            if (i < locks.size()) {
                gui.set(locks.get(i), Menus.cfgIcon(BASE + (unlocked ? "gem-locks.open" : "gem-locks.locked"),
                        unlocked ? Material.ORANGE_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE).name(" ").build());
            }
            ForgeService.Gem gem = i < set.size() ? forge.gem(set.get(i)) : null;
            if (gem != null) {
                ItemStack icon = forge.gemItem(gem, 1);
                List<String> lore = new ArrayList<>(icon.getItemMeta().getLore());
                if (removable()) lore.addAll(msg.list(MT + "gem-remove"));
                gui.set(sockets.get(i), withLore(icon, lore, true), removable() ? e -> removeGem(index) : null);
            } else {
                // the rarity that opens this socket
                int needed = 0;
                while (needed < ForgeService.RARITIES.size() - 1 && forge.sockets(needed) <= i) needed++;
                String unlockAt = rarityName(needed);
                String key = !has ? "socket-no-item" : unlocked ? "socket-empty" : "socket-locked";
                gui.set(sockets.get(i), Menus.cfgIcon(BASE + "gem-sockets", Material.OAK_BUTTON)
                        .name(msg.get(MT + key + "-name")).lore(msg.list(MT + key + "-lore", "rarity", unlockAt)).build(), null);
            }
        }
        // the sign: everything the gems give
        List<String> sign = new ArrayList<>();
        if (!has) sign.addAll(msg.list(MT + "gem-sign-no-item"));
        else {
            double dmg = forge.gemDamagePercent(weapon);
            double def = forge.gemDefensePercent(weapon);
            sign.add(msg.get(MT + "gem-sign-sockets", "used", set.size(), "open", open));
            if (dmg != 0) sign.add(msg.get(MT + "gem-sign-damage", "percent", Text.num(dmg)));
            if (def != 0) sign.add(msg.get(MT + "gem-sign-defense", "percent", Text.num(def)));
            if (dmg == 0 && def == 0) sign.add(msg.get(MT + "gem-sign-none"));
        }
        gui.set(Menus.cfgSlot(BASE + "gem-sign", 28), Menus.cfgIcon(BASE + "gem-sign", Material.OAK_HANGING_SIGN)
                .name(msg.get(MT + "gem-sign-name")).lore(sign).build(), null);

        // ---- ascension (right)
        String paneKey = has ? "ascend-panes.rarity." + ForgeService.RARITIES.get(rarity) : "ascend-panes.empty";
        ItemStack pane = Menus.cfgIcon(BASE + paneKey, has ? rarityPane(rarity) : Material.RED_STAINED_GLASS_PANE).name(" ").build();
        for (int s : cfg().getIntegerList(BASE + "ascend-panes.slots")) gui.set(s, pane);
        int button = Menus.cfgSlot(BASE + "ascend-button", 33);
        if (!has) {
            gui.set(button, Menus.cfgIcon(BASE + "ascend-button", Material.OAK_BUTTON)
                    .name(msg.get(MT + "ascend-name-no-item")).lore(msg.list(MT + "ascend-lore-no-item")).build(), null);
        } else if (rarity >= forge.maxRarity(town())) {
            boolean peak = rarity >= ForgeService.RARITIES.size() - 1; // else a town law opens the next rarity
            gui.set(button, Menus.cfgIcon(BASE + "ascend-button", Material.OAK_BUTTON)
                    .name(msg.get(MT + "ascend-name-top", "rarity", rarityName(rarity)))
                    .lore(peak ? msg.list(MT + "ascend-lore-max") : msg.list(MT + "ascend-lore-sealed", "rarity", rarityName(rarity + 1))).build(), null);
        } else {
            int to = rarity + 1;
            int need = forge.stepStars(to);
            int have = forge.stars(p);
            double price = forge.stepMoney(to);
            boolean rich = price <= 0 || Menus.plugin().economy().has(p, price);
            boolean can = have >= need && rich;
            List<String> lore = new ArrayList<>();
            ItemStack preview = forge.preview(weapon);
            if (preview != null && preview.hasItemMeta() && preview.getItemMeta().hasLore()) {
                lore.add(msg.get(MT + "ascend-preview", "rarity", rarityName(to)));
                lore.addAll(preview.getItemMeta().getLore());
                lore.add("");
            }
            lore.add(msg.get(forge.isArmor(weapon) ? MT + "ascend-gain-armor" : MT + "ascend-gain",
                    "percent", Text.num(forge.stepPercent(weapon, to)), "sockets", forge.sockets(to)));
            lore.add(msg.get(MT + "ascend-cost", "money", Menus.money(price)));
            lore.add(msg.get(have >= need ? MT + "ascend-stars-ok" : MT + "ascend-stars-missing", "have", have, "need", need));
            lore.add("");
            lore.add(msg.get(can ? MT + "ascend-can" : MT + "ascend-cannot"));
            gui.set(button, Menus.cfgIcon(BASE + "ascend-button", Material.OAK_BUTTON)
                    .name(msg.get(MT + "ascend-name", "rarity", rarityName(to))).lore(lore).build(), e -> ascend());
        }
    }

    private static ItemStack withLore(ItemStack it, List<String> extra) {
        return withLore(it, extra, false);
    }

    private static ItemStack withLore(ItemStack it, List<String> lines, boolean replace) {
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return it;
        List<String> lore = replace || !meta.hasLore() ? new ArrayList<>() : new ArrayList<>(meta.getLore());
        if (!replace && !lore.isEmpty() && !lines.isEmpty()) lore.add("");
        lore.addAll(lines);
        meta.setLore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        it.setItemMeta(meta);
        return it;
    }

    private static String rarityName(int rarity) {
        return Menus.msg().get("forge.rarity-names." + ForgeService.RARITIES.get(Math.max(0, Math.min(ForgeService.RARITIES.size() - 1, rarity))));
    }

    private static Material rarityPane(int rarity) {
        return switch (rarity) {
            case 1 -> Material.GREEN_STAINED_GLASS_PANE;
            case 2 -> Material.LIGHT_BLUE_STAINED_GLASS_PANE;
            case 3 -> Material.MAGENTA_STAINED_GLASS_PANE;
            case 4 -> Material.ORANGE_STAINED_GLASS_PANE;
            case 5 -> Material.PINK_STAINED_GLASS_PANE;
            default -> Material.GRAY_STAINED_GLASS_PANE;
        };
    }

    private boolean removable() {
        return Menus.plugin().configs().get("gems.yml").getBoolean("removable", true);
    }

    // ------------------------------------------------------------------ actions

    /** A click in the player's own inventory: a weapon goes into the forge, a gem into the weapon. */
    private void clickInventory(int slot) {
        var forge = forge();
        ItemStack clicked = p.getInventory().getItem(slot);
        if (clicked == null || clicked.getType().isAir()) return;
        ForgeService.Gem gem = forge.gemOf(clicked);
        if (gem != null) {
            socketGem(slot, gem);
            return;
        }
        if (!forge.upgradeable(clicked)) {
            Menus.msg().send(p, "forge.not-upgradeable");
            return;
        }
        var def = Menus.plugin().townNpcs().defOfNpc(npc);
        if (!forge.forges(def, clicked)) {
            Menus.msg().send(p, "forge.wrong-profession", "npc", Menus.plugin().townNpcs().name(def),
                    "items", Menus.msg().get("town-npcs." + def.id() + ".forge-items"));
            return;
        }
        if (weapon != null) giveBackQuietly();
        weapon = clicked.clone();
        weaponSlot = slot;
        forge.refresh(weapon);
        remember();
        p.getInventory().setItem(slot, null);
        render();
    }

    private void socketGem(int slot, ForgeService.Gem gem) {
        var forge = forge();
        if (weapon == null) {
            Menus.msg().send(p, "gems.no-weapon");
            return;
        }
        if (!forge.fits(gem, weapon)) {
            Menus.msg().send(p, "gems.wrong-item", "gem", Menus.msg().get("gems." + gem.id() + ".name"), "items", forge.fitsText(gem));
            return;
        }
        List<String> set = forge.socketed(weapon);
        if (set.size() >= forge.sockets(weapon)) {
            Menus.msg().send(p, "gems.no-free-socket");
            return;
        }
        ItemStack stack = p.getInventory().getItem(slot);
        if (stack == null || !gem.equals(forge.gemOf(stack))) return;
        // set the gem first, take it from the inventory only once it's in
        set.add(gem.id());
        forge.setSocketed(weapon, set);
        forge.refresh(weapon);
        remember();
        stack.setAmount(stack.getAmount() - 1);
        p.getInventory().setItem(slot, stack.getAmount() <= 0 ? null : stack);
        p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
        Menus.msg().send(p, "gems.socketed", "gem", Menus.msg().get("gems." + gem.id() + ".name"));
        render();
    }

    private void removeGem(int index) {
        var forge = forge();
        if (weapon == null) return;
        List<String> set = forge.socketed(weapon);
        if (index >= set.size()) return;
        ForgeService.Gem gem = forge.gem(set.remove(index));
        forge.setSocketed(weapon, set);
        forge.refresh(weapon);
        remember();
        if (gem != null) give(forge.gemItem(gem, 1), -1);
        render();
    }

    private void ascend() {
        if (weapon == null) return;
        Result r = forge().upgrade(p, town(), weapon);
        r.send(p);
        if (r.success()) {
            remember();
            p.saveData(); // a crash must not undo an upgrade that was paid for
        }
        render();
    }

    /** The weapon goes back to its slot (or anywhere free, or the ground) and the forge is empty again. */
    private void giveBack() {
        giveBackQuietly();
        render();
    }

    private void giveBackQuietly() {
        if (weapon == null) return;
        ItemStack it = weapon;
        weapon = null;
        remember();
        give(it, weaponSlot);
        weaponSlot = -1;
    }

    /** Writes the weapon in the forge into the player's data (nothing in the forge: removes it). */
    private void remember() {
        var data = p.getPersistentDataContainer();
        var key = Menus.plugin().keys().forgeItem;
        if (weapon == null) {
            data.remove(key);
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("item", weapon);
        data.set(key, PersistentDataType.BYTE_ARRAY, yaml.saveToString().getBytes(StandardCharsets.UTF_8));
    }

    /** On join: a weapon that was in the forge when the server crashed goes back to its owner. */
    public static void restore(Player p) {
        var data = p.getPersistentDataContainer();
        var key = Menus.plugin().keys().forgeItem;
        byte[] stored = data.get(key, PersistentDataType.BYTE_ARRAY);
        if (stored == null) return;
        ItemStack it = YamlConfiguration.loadConfiguration(new StringReader(new String(stored, StandardCharsets.UTF_8))).getItemStack("item");
        if (it == null) {
            Menus.plugin().getLogger().severe("The forge item of " + p.getName() + " could not be read; it stays in their player data.");
            return;
        }
        data.remove(key);
        give(p, it, -1);
        Menus.msg().send(p, "forge.returned", "item", forge().name(it));
    }

    /**
     * The owner died at the forge: the weapon drops with everything else. (The server closes the menu only after it
     * listed the drops, so a weapon given back then would be deleted with the inventory.)
     */
    public static void died(PlayerDeathEvent e) {
        for (ForgeMenu m : OPEN) {
            if (!m.p.equals(e.getEntity()) || m.weapon == null) continue;
            if (e.getKeepInventory()) {
                m.giveBackQuietly();
                continue;
            }
            e.getDrops().add(m.weapon);
            m.weapon = null;
            m.remember();
        }
    }

    private void give(ItemStack it, int slot) {
        give(p, it, slot);
    }

    private static void give(Player p, ItemStack it, int slot) {
        var inv = p.getInventory();
        if (slot >= 0 && (inv.getItem(slot) == null || inv.getItem(slot).getType().isAir())) {
            inv.setItem(slot, it);
            return;
        }
        inv.addItem(it).values().forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
    }

    /** Plugin stopping: every weapon in an open forge goes back to its owner. */
    public static void returnAll() {
        for (ForgeMenu m : new ArrayList<>(OPEN)) m.giveBackQuietly();
        OPEN.clear();
    }
}
