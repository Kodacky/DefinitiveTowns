package com.definitivetowns.gear;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Elemental tools: Blaze and Iced Pickaxe, Smelter Axe, Glass and Treasure Shovel, Treecapitator. Every extra block is
 * broken as the player (claims, durability, quests and other plugins see it).
 */
public final class GearToolListener implements Listener {
    private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private record Fell(Block block, Material type) {
    }

    private final DefinitiveTowns plugin;
    private final PlacedLogs placed;
    private final Set<Block> burning = new HashSet<>();
    /** True while we break blocks ourselves: those must not start the effect again. */
    private boolean working;

    public GearToolListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
        this.placed = new PlacedLogs(plugin.keys().key("placed_logs"));
    }

    // ------------------------------------------------------------------ player-placed logs

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (Tag.LOGS.isTagged(e.getBlockPlaced().getType())) placed.add(e.getBlockPlaced());
    }

    /** A tree that grew where a player's log once stood is a real tree. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGrow(StructureGrowEvent e) {
        for (BlockState s : e.getBlocks()) if (Tag.LOGS.isTagged(s.getType())) placed.remove(s.getBlock());
    }

    // ------------------------------------------------------------------ mining

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        boolean placedLog = Tag.LOGS.isTagged(b.getType()) && placed.contains(b);
        if (placedLog) placed.remove(b);
        Player p = e.getPlayer();
        if (working || p.getGameMode() == GameMode.CREATIVE) return;
        ItemStack tool = p.getInventory().getItemInMainHand();
        var def = plugin.gear().of(tool);
        if (def == null) return;
        ConfigurationSection s = plugin.gear().effect(def.effect());
        if (p.isSneaking() && s.getBoolean("sneak-to-skip", false)) return;
        switch (def.effect()) {
            case "burning-vein" -> burnVein(p, b, s);
            case "tree-felling" -> {
                if (!placedLog && Tag.LOGS.isTagged(b.getType())) fellTree(p, b, s);
            }
            case "treasure" -> findTreasure(b, s);
            default -> { }
        }
    }

    /** Whether the player may break this block (quietly: no message for every block of a neighbour's land). */
    private boolean allowed(Player p, Block b) {
        return !plugin.isEnabled(Feature.CLAIMS) || plugin.claims().canBuild(p, b.getLocation());
    }

    private boolean holds(Player p, String effect) {
        return p.isOnline() && !p.isDead() && plugin.gear().has(p.getInventory().getItemInMainHand(), effect);
    }

    private boolean breakAs(Player p, Block b) {
        working = true;
        try {
            return p.breakBlock(b);
        } finally {
            working = false;
        }
    }

    /** Asks the server (claims, other plugins) whether the player may break it; for blocks broken without the tool. */
    private boolean asks(Player p, Block b) {
        working = true;
        try {
            BlockBreakEvent e = new BlockBreakEvent(b, p);
            Bukkit.getPluginManager().callEvent(e);
            return !e.isCancelled();
        } finally {
            working = false;
        }
    }

    // ------------------------------------------------------------------ Blaze Pickaxe

    private void burnVein(Player p, Block from, ConfigurationSection s) {
        if (burning.contains(from) || !Tag.MINEABLE_PICKAXE.isTagged(from.getType())) return;
        Material type = from.getType();
        List<Block> vein = connected(from, s.getInt("max-blocks", 26), b -> b.getType() == type && !burning.contains(b)
                && !(b.getState() instanceof TileState) && allowed(p, b));
        if (vein.isEmpty()) return;
        burning.addAll(vein);
        from.getWorld().playSound(from.getLocation(), Sound.ITEM_FIRECHARGE_USE, 0.6f, 1.2f);
        int ticks = Math.max(1, s.getInt("burn-ticks", 10));
        new BukkitRunnable() {
            int age = 0;

            @Override
            public void run() {
                if (age < ticks) {
                    if (age % 4 == 0) for (Block b : vein) flames(b);
                    age++;
                    return;
                }
                cancel();
                burning.removeAll(vein);
                for (Block b : vein) {
                    if (!holds(p, "burning-vein")) return; // put away or worn out: the fire goes out
                    if (b.getType() == type && b.getWorld().equals(p.getWorld())) breakAs(p, b);
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private static void flames(Block b) {
        b.getWorld().spawnParticle(Particle.FLAME, b.getLocation().add(0.5, 0.5, 0.5), 5, 0.35, 0.35, 0.35, 0.01);
    }

    /** Blocks connected to one (corners too), nearest first, without the block itself. */
    private static List<Block> connected(Block from, int max, java.util.function.Predicate<Block> wanted) {
        List<Block> out = new ArrayList<>();
        Set<Block> seen = new HashSet<>(Set.of(from));
        Deque<Block> open = new ArrayDeque<>(List.of(from));
        while (!open.isEmpty()) {
            Block at = open.poll();
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    for (int z = -1; z <= 1; z++) {
                        if (out.size() >= max) return out;
                        Block b = at.getRelative(x, y, z);
                        if (!seen.add(b) || !wanted.test(b)) continue;
                        out.add(b);
                        open.add(b);
                    }
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ Treecapitator

    private void fellTree(Player p, Block from, ConfigurationSection s) {
        Material type = from.getType();
        List<Block> logs = connected(from, s.getInt("max-logs", 256), b -> b.getType() == type && !placed.contains(b));
        List<Block> leaves = leavesOf(from, logs, s.getInt("max-leaves", 1500));
        if (leaves.size() < s.getInt("min-leaves", 4)) return; // a house or a pillar, no tree
        List<Fell> plan = new ArrayList<>();
        for (Block b : logs) if (allowed(p, b)) plan.add(new Fell(b, type));
        for (Block b : leaves) if (allowed(p, b)) plan.add(new Fell(b, b.getType()));
        int perTick = Math.max(1, s.getInt("blocks-per-tick", 40));
        new BukkitRunnable() {
            int next = 0;

            @Override
            public void run() {
                for (int i = 0; i < perTick; i++) {
                    if (next >= plan.size() || !holds(p, "tree-felling")) {
                        cancel();
                        return;
                    }
                    Fell f = plan.get(next++);
                    if (f.block().getType() != f.type()) continue; // changed in the meantime
                    if (f.type() == type) breakAs(p, f.block());
                    else if (asks(p, f.block())) f.block().breakNaturally(); // leaves don't wear the axe down
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /**
     * The natural leaves that hang on these logs. Leaves know their distance to the nearest log; one that is nearer to
     * another tree than to ours belongs to that tree.
     */
    private static List<Block> leavesOf(Block from, List<Block> logs, int max) {
        List<Block> out = new ArrayList<>();
        Set<Block> seen = new HashSet<>(logs);
        seen.add(from);
        List<Block> ring = new ArrayList<>(seen);
        for (int distance = 1; distance < 7 && !ring.isEmpty(); distance++) {
            List<Block> next = new ArrayList<>();
            for (Block at : ring) {
                for (int[] d : SIDES) {
                    Block b = at.getRelative(d[0], d[1], d[2]);
                    if (seen.contains(b) || !(b.getBlockData() instanceof Leaves l) || l.isPersistent() || l.getDistance() < distance) continue;
                    if (out.size() >= max) return out;
                    seen.add(b);
                    out.add(b);
                    next.add(b);
                }
            }
            ring = next;
        }
        return out;
    }

    // ------------------------------------------------------------------ Treasure Shovel

    private void findTreasure(Block b, ConfigurationSection s) {
        if (s.getStringList("blocks").stream().noneMatch(spec -> plugin.gear().matches(spec, b.getType()))) return;
        for (Map<?, ?> find : s.getMapList("finds")) {
            if (!(find.get("chance") instanceof Number chance) || ThreadLocalRandom.current().nextDouble(100) >= chance.doubleValue()) continue;
            Material m = plugin.compat().material(String.valueOf(find.get("item")));
            if (m == null || !m.isItem()) continue;
            Location at = b.getLocation().add(0.5, 0.5, 0.5);
            b.getWorld().dropItemNaturally(at, new ItemStack(m));
            b.getWorld().playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.4f);
        }
    }

    // ------------------------------------------------------------------ Smelter Axe, Glass Shovel

    /** Logs drop charcoal, sand drops glass: whatever the effect's {@code converts} list says. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrops(BlockDropItemEvent e) {
        var def = plugin.gear().of(e.getPlayer().getInventory().getItemInMainHand());
        ConfigurationSection converts = def == null ? null : plugin.gear().effect(def.effect()).getConfigurationSection("converts");
        if (converts == null) return;
        for (Item drop : e.getItems()) {
            ItemStack it = drop.getItemStack();
            if (it.getType() != e.getBlockState().getType()) continue; // only the block itself, never what lay inside
            for (String spec : converts.getKeys(false)) {
                Material to = plugin.gear().matches(spec, it.getType()) ? plugin.compat().material(converts.getString(spec)) : null;
                if (to == null) continue;
                drop.setItemStack(new ItemStack(to, it.getAmount()));
                break;
            }
        }
    }

    // ------------------------------------------------------------------ Iced Pickaxe

    /** No ignoreCancelled: Bukkit marks every click into the air (and water is air to it) as cancelled. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onSwing(PlayerInteractEvent e) {
        if (e.getAction() != Action.LEFT_CLICK_AIR && e.getAction() != Action.LEFT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!plugin.gear().has(e.getItem(), "ice-mining") || p.getGameMode() == GameMode.SPECTATOR) return;
        boolean block = e.getAction() == Action.LEFT_CLICK_BLOCK;
        // under water a block can still be mined normally; from above the water is in the way
        if (block && (e.useInteractedBlock() == Event.Result.DENY || p.getEyeLocation().getBlock().getType() == Material.WATER)) return;
        ConfigurationSection s = plugin.gear().effect("ice-mining");
        Location eye = p.getEyeLocation();
        RayTraceResult hit = p.getWorld().rayTraceBlocks(eye, eye.getDirection(), s.getDouble("reach", 5), FluidCollisionMode.SOURCE_ONLY, false);
        Block water = hit == null ? null : hit.getHitBlock();
        if (water == null || water.getType() != Material.WATER) return;
        if (block) e.setCancelled(true);
        if (!asks(p, water)) return;
        water.setType(Material.AIR);
        Location at = water.getLocation().add(0.5, 0.5, 0.5);
        Material ice = plugin.compat().material(s.getString("drop"), Material.ICE);
        water.getWorld().spawnParticle(Particle.BLOCK, at, 20, 0.3, 0.3, 0.3, ice.isBlock() ? ice.createBlockData() : Material.ICE.createBlockData());
        water.getWorld().playSound(at, Sound.BLOCK_GLASS_BREAK, 0.8f, 1f);
        if (p.getGameMode() == GameMode.CREATIVE) return;
        water.getWorld().dropItemNaturally(at, new ItemStack(ice));
        wear(p);
    }

    /** One point of wear, like mining a block (Unbreaking helps). */
    private void wear(Player p) {
        ItemStack tool = p.getInventory().getItemInMainHand();
        ItemMeta meta = tool.getItemMeta();
        if (!(meta instanceof Damageable d) || meta.isUnbreakable()) return;
        Enchantment unbreaking = plugin.compat().enchantment("unbreaking");
        if (unbreaking != null && ThreadLocalRandom.current().nextInt(tool.getEnchantmentLevel(unbreaking) + 1) > 0) return;
        int max = d.hasMaxDamage() ? d.getMaxDamage() : tool.getType().getMaxDurability();
        if (d.getDamage() + 1 >= max) {
            p.getInventory().setItemInMainHand(null);
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ITEM_BREAK, 1f, 1f);
            return;
        }
        d.setDamage(d.getDamage() + 1);
        tool.setItemMeta(meta);
        p.getInventory().setItemInMainHand(tool);
    }
}
