package com.definitivetowns.magic;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.ItemBuilder;
import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Staffs (staffs.yml): crafted from a stick with a material on top. Right-click (or hold it) shoots a coloured bolt
 * that flies straight and damages the first creature it touches: a roll of the staff's min-max x spell power, then
 * armour like any hit (DamageService). The bolt is drawn with dust particles in the staff's colour.
 */
public final class StaffService {
    public record Staff(String id, Material ingredient, int min, int max, double attacksPerSecond, double range,
                        double speed, Color color, String rarity, Material material, int modelData) {
    }

    private final DefinitiveTowns plugin;
    private final Map<String, Staff> staffs = new LinkedHashMap<>();
    private final List<NamespacedKey> recipes = new ArrayList<>();
    /** player -> game time when the staff may fire again */
    private final Map<UUID, Long> ready = new HashMap<>();
    final NamespacedKey staffKey;

    public StaffService(DefinitiveTowns plugin) {
        this.plugin = plugin;
        this.staffKey = plugin.keys().key("staff");
    }

    public void load() {
        for (NamespacedKey k : recipes) Bukkit.removeRecipe(k);
        recipes.clear();
        staffs.clear();
        ConfigurationSection root = plugin.configs().get("staffs.yml").getConfigurationSection("staffs");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            Material ingredient = plugin.compat().material(s.getString("ingredient"));
            List<Integer> dmg = s.getIntegerList("damage");
            if (ingredient == null || dmg.size() < 2) {
                plugin.getLogger().warning("staffs.yml " + id + ": needs an ingredient and damage [min, max]");
                continue;
            }
            Color color;
            try {
                color = Color.fromRGB(Integer.parseInt(s.getString("color", "FFFFFF").replace("#", ""), 16));
            } catch (NumberFormatException e) {
                color = Color.WHITE;
            }
            Staff staff = new Staff(id, ingredient, Math.min(dmg.get(0), dmg.get(1)), Math.max(dmg.get(0), dmg.get(1)),
                    Math.max(0.1, s.getDouble("attacks-per-second", 1.25)), s.getDouble("range", 24), Math.max(0.2, s.getDouble("speed", 1.5)),
                    color, s.getString("rarity", "common"), plugin.compat().material(s.getString("material"), Material.STICK),
                    s.getInt("custom-model-data", 0));
            staffs.put(id, staff);
            NamespacedKey key = plugin.keys().key("staff_" + id);
            ShapedRecipe recipe = new ShapedRecipe(key, item(staff));
            recipe.shape("X", "S");
            recipe.setIngredient('X', ingredient);
            recipe.setIngredient('S', Material.STICK);
            try {
                if (Bukkit.addRecipe(recipe)) recipes.add(key);
            } catch (IllegalStateException e) {
                plugin.getLogger().warning("Staff recipe " + id + " already exists: " + e.getMessage());
            }
        }
        plugin.getLogger().info("Loaded " + staffs.size() + " staffs.");
    }

    public void unload() {
        for (NamespacedKey k : recipes) Bukkit.removeRecipe(k);
        recipes.clear();
    }

    public Staff get(String id) {
        return staffs.get(id);
    }

    /** The staff an item is, or null. */
    public Staff of(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(staffKey, PersistentDataType.STRING);
        return id == null ? null : staffs.get(id);
    }

    /** A staff item with its RPG tooltip (messages.yml staffs). */
    public ItemStack item(Staff s) {
        var msg = plugin.messages();
        String rarity = s.rarity().toLowerCase(Locale.ROOT);
        ItemStack it = new ItemBuilder(s.material()).name(msg.get("staffs.rarity-color." + rarity) + msg.raw("staffs." + s.id() + ".name"))
                .lore(lore(s, rarity, null)).modelData(s.modelData()).flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build();
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(staffKey, PersistentDataType.STRING, s.id());
            meta.setMaxStackSize(1); // a weapon, not a bundle of sticks
            it.setItemMeta(meta);
        }
        return it;
    }

    /** New name colour and tooltip after the forge raised a staff's rarity. */
    public void relore(ItemStack it, Staff s) {
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return;
        var msg = plugin.messages();
        String rarity = plugin.forge().rarityId(it);
        var special = plugin.gear().of(it); // Fire Staff... keep their own name
        meta.setDisplayName(special != null ? plugin.gear().name(special)
                : msg.get("staffs.rarity-color." + rarity) + msg.raw("staffs." + s.id() + ".name"));
        meta.setLore(lore(s, rarity, it));
        it.setItemMeta(meta);
    }

    private List<String> lore(Staff s, String rarity, ItemStack it) {
        var msg = plugin.messages();
        List<String> lore = new ArrayList<>();
        lore.add(msg.get("item-tooltip.kind", "kind", msg.get("staffs.kind")));
        lore.add("");
        lore.add(plugin.forge().damageLine("staffs.damage", s.min(), s.max(), it));
        lore.add(msg.get("staffs.speed", "speed", Text.num(s.attacksPerSecond())));
        lore.add(msg.get("staffs.range", "range", Text.num(s.range())));
        lore.addAll(plugin.gear().effectLines(it));
        List<String> sockets = plugin.forge().socketLines(it);
        if (!sockets.isEmpty()) {
            lore.add("");
            lore.addAll(sockets);
        }
        var special = plugin.gear().of(it);
        List<String> flavor = msg.list(special != null ? "elemental-gear.items." + special.id() + ".flavor" : "staffs." + s.id() + ".flavor");
        if (!flavor.isEmpty()) {
            lore.add("");
            lore.addAll(flavor);
        }
        lore.add("");
        lore.add(msg.get("staffs.use"));
        lore.add("");
        lore.add(msg.get("item-tooltip.rarity." + rarity));
        return lore;
    }

    // ------------------------------------------------------------------ casting

    /** Fires a bolt when the staff is ready (holding right-click calls this every few ticks). */
    public void cast(Player p, Staff s) {
        if (plugin.statuses().frozen(p)) return;
        long now = p.getWorld().getGameTime();
        Long at = ready.get(p.getUniqueId());
        if (at != null && now < at) return;
        long cooldown = Math.max(1, Math.round(20 / s.attacksPerSecond()));
        ready.put(p.getUniqueId(), now + cooldown);
        p.setCooldown(s.material(), (int) cooldown);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ILLUSIONER_CAST_SPELL, 0.5f, 1.6f);
        fly(p, s, p.getInventory().getItemInMainHand().clone());
    }

    public void forget(UUID id) {
        ready.remove(id);
    }

    /** The bolt: flies `speed` blocks a tick up to `range`, drawn with dust, stops at a block or the first creature. */
    private void fly(Player caster, Staff s, ItemStack item) {
        Location start = caster.getEyeLocation();
        Vector dir = start.getDirection().normalize();
        Particle.DustOptions dust = new Particle.DustOptions(plugin.gear().color(item, s.color()), 1.1f);
        new BukkitRunnable() {
            Location pos = start.clone().add(dir.clone().multiply(0.6));
            double travelled = 0;

            @Override
            public void run() {
                if (!caster.isOnline() || travelled >= s.range()) {
                    cancel();
                    return;
                }
                double step = Math.min(s.speed(), s.range() - travelled);
                var world = pos.getWorld();
                RayTraceResult block = world.rayTraceBlocks(pos, dir, step, FluidCollisionMode.NEVER, true);
                double reach = block == null ? step : block.getHitPosition().distance(pos.toVector());
                RayTraceResult hit = world.rayTraceEntities(pos, dir, reach, 0.35,
                        e -> e instanceof LivingEntity && e != caster && !plugin.npcs().isNpc(e) && !e.isDead());
                double drawn = hit != null ? hit.getHitPosition().distance(pos.toVector()) : reach;
                for (double d = 0; d <= drawn; d += 0.3) {
                    world.spawnParticle(Particle.DUST, pos.clone().add(dir.clone().multiply(d)), 1, 0, 0, 0, 0, dust);
                }
                if (hit != null && hit.getHitEntity() instanceof LivingEntity target) {
                    strike(caster, s, target, item);
                    cancel();
                    return;
                }
                if (block != null) {
                    world.spawnParticle(Particle.DUST, block.getHitPosition().toLocation(world), 6, 0.1, 0.1, 0.1, 0, dust);
                    cancel();
                    return;
                }
                pos.add(dir.clone().multiply(step));
                travelled += step;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** Magic damage: the roll x spell power, then armour (DamageService), with vanilla's knockback and hit flash. */
    private void strike(Player caster, Staff s, LivingEntity target, ItemStack item) {
        double roll = s.min() + ThreadLocalRandom.current().nextInt(s.max() - s.min() + 1);
        double damage = roll * plugin.forge().damageMultiplier(item) * plugin.stats().magicDamageMultiplier(caster);
        target.getWorld().spawnParticle(Particle.DUST, target.getLocation().add(0, target.getHeight() / 2, 0), 12,
                target.getWidth() / 2, target.getHeight() / 3, target.getWidth() / 2, 0, new Particle.DustOptions(plugin.gear().color(item, s.color()), 1.4f));
        target.setNoDamageTicks(0); // a bolt always lands
        plugin.damage().magicHit(caster, target, damage, item);
    }
}
