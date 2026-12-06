package com.definitivetowns.player;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Text above every player's head (config.yml nameplates, text: messages.yml nameplate.text): level, class and
 * HP. A text display that follows the player (not a passenger, so teleports keep working), hidden from its own
 * player, never saved with the world. Hidden for invisible, spectating and dead players.
 */
public final class NameplateService {
    private final DefinitiveTowns plugin;
    private final Map<UUID, TextDisplay> plates = new HashMap<>();
    private BukkitTask task;
    private long ticks;

    public NameplateService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public BukkitTask start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        return task;
    }

    private void tick() {
        ticks++;
        var cfg = plugin.configs().main();
        double height = cfg.getDouble("nameplates.height", 2.45);
        int textEvery = Math.max(1, cfg.getInt("nameplates.update-ticks", 10));
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean show = !p.isDead() && p.getGameMode() != GameMode.SPECTATOR && !p.hasPotionEffect(PotionEffectType.INVISIBILITY);
            TextDisplay d = plates.get(p.getUniqueId());
            if (!show) {
                remove(p.getUniqueId());
                continue;
            }
            Location at = p.getLocation().add(0, height - (p.isSneaking() ? 0.3 : 0), 0);
            at.setYaw(0);
            at.setPitch(0);
            if (d == null || !d.isValid() || d.getWorld() != p.getWorld()) {
                remove(p.getUniqueId());
                d = spawn(p, at);
                plates.put(p.getUniqueId(), d);
                d.setText(text(p));
                continue;
            }
            d.teleport(at);
            if (ticks % textEvery == 0) d.setText(text(p));
        }
        // players who left
        Iterator<Map.Entry<UUID, TextDisplay>> it = plates.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (Bukkit.getPlayer(e.getKey()) == null) {
                e.getValue().remove();
                it.remove();
            }
        }
    }

    private TextDisplay spawn(Player owner, Location at) {
        TextDisplay d = at.getWorld().spawn(at, TextDisplay.class, t -> {
            t.setPersistent(false);
            t.setBillboard(Display.Billboard.CENTER);
            t.setTeleportDuration(2);
            t.setShadowed(true);
            t.setSeeThrough(false);
            t.setDefaultBackground(false);
            t.setBackgroundColor(Color.fromARGB(plugin.configs().main().getInt("nameplates.background-alpha", 64), 0, 0, 0));
            t.addScoreboardTag(com.definitivetowns.npc.NpcManager.NPC_TAG + "_plate");
        });
        owner.hideEntity(plugin, d); // a player doesn't see their own plate
        return d;
    }

    private String text(Player p) {
        PlayerProfile prof = plugin.profiles().get(p);
        var hs = plugin.health();
        double hp = hs.tracks(p) ? hs.hp(p) : p.getHealth();
        double max = hs.tracks(p) ? hs.max(p) : p.getMaxHealth();
        return Text.color(plugin.messages().raw("nameplate.text")
                .replace("%level%", String.valueOf(prof.level()))
                .replace("%class%", plugin.classes().displayName(p))
                .replace("%health%", Text.num(Math.ceil(hp)))
                .replace("%max_health%", Text.num(Math.ceil(max)))
                .replace("%player%", p.getName())
                .replace("\\n", "\n"));
    }

    private void remove(UUID id) {
        TextDisplay d = plates.remove(id);
        if (d != null) d.remove();
    }

    public void stop() {
        if (task != null) task.cancel();
        task = null;
        for (TextDisplay d : plates.values()) d.remove();
        plates.clear();
    }
}
