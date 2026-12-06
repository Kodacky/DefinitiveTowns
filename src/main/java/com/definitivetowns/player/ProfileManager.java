package com.definitivetowns.player;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Loads/saves {@link PlayerProfile}s (data/players/&lt;uuid&gt;.yml). */
public final class ProfileManager {
    private final DefinitiveTowns plugin;
    private final Map<UUID, PlayerProfile> cache = new ConcurrentHashMap<>();
    private final File folder;

    public ProfileManager(DefinitiveTowns plugin) {
        this.plugin = plugin;
        this.folder = plugin.storage().folder("players");
    }

    /** Never null for online players. Offline players are loaded from disk on demand (not cached). */
    public PlayerProfile get(UUID uuid) {
        PlayerProfile p = cache.get(uuid);
        return p != null ? p : read(uuid);
    }

    public PlayerProfile get(Player player) {
        return cache.computeIfAbsent(player.getUniqueId(), this::read);
    }

    /** May be called from the async pre-login thread. */
    public void preload(UUID uuid) {
        cache.computeIfAbsent(uuid, this::read);
    }

    public void handleJoin(Player player) {
        PlayerProfile profile = get(player);
        plugin.stats().apply(player, true);
        if (profile.mana() <= 0) profile.setMana(plugin.stats().maxMana(player));
        plugin.levels().syncDisplay(player);
    }

    public void handleQuit(Player player, boolean async) {
        UUID uuid = player.getUniqueId();
        PlayerProfile p = cache.get(uuid);
        if (p != null) write(p, async);
        plugin.stats().forget(uuid);
        plugin.levels().forget(uuid);
        if (!async) {
            cache.remove(uuid);
            return;
        }
        // Keep the live profile cached briefly so a quick re-join never reads a file that is still being written.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (plugin.getServer().getPlayer(uuid) == null) cache.remove(uuid);
        }, 100L);
    }

    public Collection<PlayerProfile> online() {
        return cache.values();
    }

    /** Saves one profile right away (async), e.g. after a bank transaction. */
    public void save(PlayerProfile p) {
        write(p, true);
    }

    public void saveAll(boolean async) {
        for (PlayerProfile p : cache.values()) write(p, async);
    }

    private PlayerProfile read(UUID uuid) {
        PlayerProfile p = new PlayerProfile(uuid);
        File f = new File(folder, uuid + ".yml");
        if (!f.exists()) {
            p.setUnspentPoints(plugin.configs().levels().getInt("starting-points", 0));
            return p;
        }
        YamlConfiguration c = YamlConfiguration.loadConfiguration(f);
        p.setLevel(c.getInt("level", 1));
        p.setXp(c.getDouble("xp"));
        p.setUnspentPoints(c.getInt("points"));
        p.setMana(c.getDouble("mana"));
        p.setBank(c.getDouble("bank"));
        p.setDividendPending(c.getDouble("dividend.pending"));
        p.setDividendLast(c.getLong("dividend.last"));
        p.setRefundPending(c.getDouble("refund.pending"));
        p.setRefundTown(c.getString("refund.town", ""));
        p.setPlayerClass(c.getString("class"));
        p.setClassPointsSpent(c.getInt("class-points-spent"));
        for (Stat s : Stat.values()) p.setStat(s, c.getInt("stats." + s.key()));
        plugin.levels().syncPoints(p);
        ConfigurationSection active = c.getConfigurationSection("quests.active");
        if (active != null) {
            for (String id : active.getKeys(false)) {
                p.activeQuests().put(id, active.getIntegerList(id).stream().mapToInt(Integer::intValue).toArray());
            }
        }
        ConfigurationSection done = c.getConfigurationSection("quests.completed");
        if (done != null) for (String id : done.getKeys(false)) p.completedQuests().put(id, done.getLong(id));
        return p;
    }

    private void write(PlayerProfile p, boolean async) {
        YamlConfiguration c = new YamlConfiguration();
        c.set("level", p.level());
        c.set("xp", p.xp());
        c.set("points", p.unspentPoints());
        c.set("mana", p.mana());
        c.set("bank", p.bank());
        c.set("dividend.pending", p.dividendPending());
        c.set("dividend.last", p.dividendLast());
        c.set("refund.pending", p.refundPending());
        c.set("refund.town", p.refundTown());
        c.set("class", p.playerClass());
        c.set("class-points-spent", p.classPointsSpent());
        for (Stat s : Stat.values()) c.set("stats." + s.key(), p.stat(s));
        for (Map.Entry<String, int[]> e : p.activeQuests().entrySet()) {
            c.set("quests.active." + e.getKey(), Arrays.stream(e.getValue()).boxed().toList());
        }
        for (Map.Entry<String, Long> e : p.completedQuests().entrySet()) c.set("quests.completed." + e.getKey(), e.getValue());
        plugin.storage().write(new File(folder, p.uuid() + ".yml"), c.saveToString(), async);
    }
}
