package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.storage.YamlFile;
import com.definitivetowns.util.ChatButtons;
import com.definitivetowns.util.Result;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Agreements between Towns (tier perk {@code politics} and the law that opens it, needed by both sides; config.yml {@code diplomacy}).
 * <ul>
 *   <li>PEACE and TRADE (a trade treaty) are asked for by one town's leaders and must be accepted by the other's
 *   ([Accept] / [Decline] in chat, or the button in the Diplomacy menu). They last {@code peace-days} /
 *   {@code trade-days}, then the towns are NEUTRAL again. No cooldown. At peace, their players can't hurt
 *   each other.</li>
 *   <li>WAR is declared at once (when {@code war.enabled}), ends by itself after {@code war.days}, or earlier
 *   when the other side accepts a ceasefire. The declaring town can't declare war on the same town again for
 *   {@code war.cooldown-days} after declaring. WAR marks the other side as an enemy on JourneyMap.</li>
 * </ul>
 */
public final class DiplomacyService {
    public enum Relation { NEUTRAL, PEACE, TRADE, WAR }

    /** A relation between two towns and when it ends ({@code by} = the town that declared a war). */
    public record Pact(Relation relation, long until, UUID by) {
    }

    /** An offer waiting for the other town: PEACE, TRADE, or NEUTRAL = a ceasefire. */
    private record Proposal(UUID from, UUID to, Relation relation, long expires) {
    }

    private static final long DAY = 86_400_000L;

    private final DefinitiveTowns plugin;
    private final Map<String, Pact> pacts = new HashMap<>();
    /** Pending offers, key = "from|to". */
    private final Map<String, Proposal> proposals = new HashMap<>();
    /** War declarations, key = "declarer|target" -> when the declarer may declare war on the target again. */
    private final Map<String, Long> warCooldowns = new HashMap<>();
    private YamlFile file;
    private BukkitTask ticker;

    public DiplomacyService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private static String pair(UUID a, UUID b) {
        return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
    }

    private ConfigurationSection cfg() {
        ConfigurationSection c = plugin.configs().main().getConfigurationSection("diplomacy");
        return c == null ? new YamlConfiguration() : c;
    }

    private long duration(Relation r) {
        return switch (r) {
            case PEACE -> (long) (cfg().getDouble("peace-days", 30) * DAY);
            case TRADE -> (long) (cfg().getDouble("trade-days", 30) * DAY);
            case WAR -> (long) (cfg().getDouble("war.days", 7) * DAY);
            case NEUTRAL -> 0;
        };
    }

    public boolean warEnabled() {
        return cfg().getBoolean("war.enabled", false);
    }

    // ------------------------------------------------------------------ persistence

    public void load() {
        file = plugin.storage().file("diplomacy.yml");
        pacts.clear();
        warCooldowns.clear();
        ConfigurationSection root = file.cfg().getConfigurationSection("relations");
        if (root != null) {
            for (String key : root.getKeys(false)) {
                ConfigurationSection s = root.getConfigurationSection(key);
                try {
                    if (s == null) { // written before 0.28.12, when agreements had no end date
                        file.entrySkipped();
                        continue;
                    }
                    String by = s.getString("by", "");
                    pacts.put(key.replace('_', '|'), new Pact(Relation.valueOf(s.getString("relation", "NEUTRAL")),
                            s.getLong("until"), by.isEmpty() ? null : UUID.fromString(by)));
                } catch (IllegalArgumentException e) {
                    plugin.getLogger().warning("Skipping bad diplomacy entry " + key);
                    file.entrySkipped();
                }
            }
        }
        ConfigurationSection cd = file.cfg().getConfigurationSection("war-cooldowns");
        if (cd != null) for (String key : cd.getKeys(false)) warCooldowns.put(key.replace('_', '|'), cd.getLong(key));
        if (ticker != null) ticker.cancel();
        // agreements and wars end on time even when nobody looks at them
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::expire, 1200L, 1200L);
    }

    public void save(boolean async) {
        if (file == null) return;
        YamlConfiguration c = file.clear();
        // '|' is fine in YAML keys, but '_' keeps them readable as one token
        for (Map.Entry<String, Pact> e : pacts.entrySet()) {
            String p = "relations." + e.getKey().replace('|', '_') + ".";
            c.set(p + "relation", e.getValue().relation().name());
            c.set(p + "until", e.getValue().until());
            if (e.getValue().by() != null) c.set(p + "by", e.getValue().by().toString());
        }
        for (Map.Entry<String, Long> e : warCooldowns.entrySet()) c.set("war-cooldowns." + e.getKey().replace('|', '_'), e.getValue());
        file.save(async);
    }

    /** Ends what ran out of time and tells both towns. */
    private void expire() {
        long now = System.currentTimeMillis();
        boolean changed = warCooldowns.values().removeIf(t -> t <= now);
        for (var it = pacts.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (e.getValue().until() > now) continue;
            it.remove();
            changed = true;
            String[] ids = e.getKey().split("\\|");
            Town a = plugin.towns().byId(UUID.fromString(ids[0]));
            Town b = plugin.towns().byId(UUID.fromString(ids[1]));
            String rel = name(e.getValue().relation());
            if (a != null && b != null) {
                plugin.towns().broadcast(a, "diplomacy.expired-broadcast", "town", b.name(), "relation", rel);
                plugin.towns().broadcast(b, "diplomacy.expired-broadcast", "town", a.name(), "relation", rel);
            }
        }
        proposals.values().removeIf(p -> p.expires() < now);
        if (changed) {
            save(true);
            plugin.journeyMap().markDirty();
        }
    }

    // ------------------------------------------------------------------ lookups

    public Relation relation(Town a, Town b) {
        Pact p = pact(a, b);
        return p == null ? Relation.NEUTRAL : p.relation();
    }

    /** The agreement or war between two towns, null when neutral. */
    public Pact pact(Town a, Town b) {
        if (a == null || b == null || a.id().equals(b.id())) return null;
        Pact p = pacts.get(pair(a.id(), b.id()));
        return p == null || p.until() <= System.currentTimeMillis() ? null : p;
    }

    /** What {@code from} offers {@code to} right now (PEACE, TRADE, NEUTRAL = ceasefire), or null. */
    public Relation offer(Town from, Town to) {
        if (from == null || to == null) return null;
        Proposal p = proposals.get(from.id() + "|" + to.id());
        return p == null || p.expires() < System.currentTimeMillis() ? null : p.relation();
    }

    /** Milliseconds before {@code declarer} may declare war on {@code target} again (0 = now). */
    public long warCooldown(Town declarer, Town target) {
        Long until = warCooldowns.get(declarer.id() + "|" + target.id());
        return until == null ? 0 : Math.max(0, until - System.currentTimeMillis());
    }

    /** The settlement's tier allows politics and its law (laws.yml) is passed. */
    public boolean hasPolitics(Town t) {
        return t != null && plugin.tiers().perk(t, "politics", 0) > 0 && plugin.laws().unlocked(t, "politics");
    }

    /** Every other town that takes part in diplomacy, by name. */
    public List<Town> partners(Town own) {
        List<Town> out = new ArrayList<>();
        for (Town t : plugin.towns().all()) if (!t.id().equals(own.id()) && hasPolitics(t)) out.add(t);
        out.sort((x, y) -> x.name().compareToIgnoreCase(y.name()));
        return out;
    }

    public String name(Relation r) {
        return plugin.messages().get("diplomacy.names." + r.name().toLowerCase(Locale.ROOT));
    }

    /** "12d 5h" / "5h 20m" / "20m" (messages.yml diplomacy.time-*). */
    public String timeLeft(long millis) {
        long minutes = Math.max(1, millis / 60_000L);
        long d = minutes / 1440, h = minutes % 1440 / 60, m = minutes % 60;
        if (d > 0) return plugin.messages().get("diplomacy.time-days", "days", d, "hours", h);
        if (h > 0) return plugin.messages().get("diplomacy.time-hours", "hours", h, "minutes", m);
        return plugin.messages().get("diplomacy.time-minutes", "minutes", m);
    }

    public List<String> describe(Town town) {
        List<String> out = new ArrayList<>();
        for (Town other : plugin.towns().all()) {
            Pact p = pact(town, other);
            if (p != null) out.add(plugin.messages().get("diplomacy.list-entry", "town", other.name(),
                    "relation", name(p.relation()), "left", timeLeft(p.until() - System.currentTimeMillis())));
        }
        return out;
    }

    // ------------------------------------------------------------------ actions

    private Result managerCheck(Player p, Town own) {
        if (!plugin.isEnabled(Feature.TOWN_UPGRADES)) return Result.fail("module-disabled");
        if (own == null) return Result.fail("town.not-in-town");
        if (!own.role(p.getUniqueId()).canManage()) return Result.fail("diplomacy.no-permission");
        if (!hasPolitics(own)) return Result.fail("diplomacy.no-politics");
        return null;
    }

    /** The other town of an action, or a failure. */
    private Result otherCheck(Town own, Town other, String otherName) {
        if (other == null) return Result.fail("town.not-found", "town", otherName);
        if (other.id().equals(own.id())) return Result.fail("diplomacy.self");
        if (!hasPolitics(other)) return Result.fail("diplomacy.other-no-politics", "town", other.name());
        return null;
    }

    /**
     * Asks {@code other} for PEACE or TRADE, or - at war - for a ceasefire (NEUTRAL). Their leaders answer in chat
     * or in their Diplomacy menu. When {@code other} already offers the same, this accepts their offer instead.
     */
    public Result propose(Player p, Town other, Relation relation) {
        Town own = plugin.towns().townOf(p.getUniqueId());
        Result bad = managerCheck(p, own);
        if (bad != null) return bad;
        bad = otherCheck(own, other, "?");
        if (bad != null) return bad;
        if (relation == Relation.WAR) return declareWar(p, other);
        Relation now = relation(own, other);
        if (relation == Relation.NEUTRAL && now != Relation.WAR) return Result.fail("diplomacy.not-at-war", "town", other.name());
        if (relation != Relation.NEUTRAL && now == Relation.WAR) return Result.fail("diplomacy.at-war", "town", other.name());
        if (relation == now) return Result.fail("diplomacy.already", "town", other.name(), "relation", name(relation));
        if (offer(other, own) == relation) return answer(p, other, true);
        long ttl = Math.max(30, cfg().getLong("proposal-expire-seconds", 300)) * 1000L;
        proposals.put(own.id() + "|" + other.id(), new Proposal(own.id(), other.id(), relation, System.currentTimeMillis() + ttl));
        String offerKey = relation == Relation.NEUTRAL ? "diplomacy.ceasefire-proposal" : "diplomacy.proposal";
        for (UUID m : other.members()) {
            Player online = Bukkit.getPlayer(m);
            if (online == null || !other.role(m).canManage()) continue;
            ChatButtons.send(online, plugin.messages().get(offerKey, "town", own.name(), "relation", name(relation)),
                    Map.of("accept", new ChatButtons.Button(plugin.messages().raw("diplomacy.accept-button"),
                                    "/dt town relation accept " + own.name(), plugin.messages().raw("diplomacy.accept-hover")),
                            "decline", new ChatButtons.Button(plugin.messages().raw("diplomacy.decline-button"),
                                    "/dt town relation decline " + own.name(), plugin.messages().raw("diplomacy.decline-hover"))));
        }
        return Result.ok(relation == Relation.NEUTRAL ? "diplomacy.ceasefire-proposed" : "diplomacy.proposed",
                "town", other.name(), "relation", name(relation));
    }

    /** {@code /dt town relation <town> <peace|trade|war|ceasefire>} */
    public Result propose(Player p, String otherName, Relation relation) {
        Town other = plugin.towns().byName(otherName);
        if (other == null) return Result.fail("town.not-found", "town", otherName);
        return propose(p, other, relation);
    }

    /** Declares war at once: it lasts war.days; the declarer waits war.cooldown-days to declare on them again. */
    private Result declareWar(Player p, Town other) {
        Town own = plugin.towns().townOf(p.getUniqueId());
        if (!warEnabled()) return Result.fail("diplomacy.war-disabled");
        if (relation(own, other) == Relation.WAR) return Result.fail("diplomacy.already", "town", other.name(), "relation", name(Relation.WAR));
        long cooldown = warCooldown(own, other);
        if (cooldown > 0) return Result.fail("diplomacy.war-cooldown", "town", other.name(), "left", timeLeft(cooldown));
        long now = System.currentTimeMillis();
        set(own, other, new Pact(Relation.WAR, now + duration(Relation.WAR), own.id()));
        warCooldowns.put(own.id() + "|" + other.id(), now + (long) (cfg().getDouble("war.cooldown-days", 3) * DAY));
        proposals.remove(own.id() + "|" + other.id());
        proposals.remove(other.id() + "|" + own.id());
        save(true);
        String left = timeLeft(duration(Relation.WAR));
        plugin.towns().broadcast(own, "diplomacy.war-declared-broadcast", "town", other.name(), "left", left);
        plugin.towns().broadcast(other, "diplomacy.war-received-broadcast", "town", own.name(), "left", left);
        return Result.ok("diplomacy.war-declared", "town", other.name(), "left", left);
    }

    public Result answer(Player p, String fromName, boolean accept) {
        Town from = plugin.towns().byName(fromName);
        if (from == null) return Result.fail("diplomacy.no-proposal", "town", fromName);
        return answer(p, from, accept);
    }

    public Result answer(Player p, Town from, boolean accept) {
        Town own = plugin.towns().townOf(p.getUniqueId());
        Result bad = managerCheck(p, own);
        if (bad != null) return bad;
        Relation offered = offer(from, own);
        if (offered == null) return Result.fail("diplomacy.no-proposal", "town", from.name());
        proposals.remove(from.id() + "|" + own.id());
        String rel = name(offered);
        if (!accept) {
            notifyManagers(from, "diplomacy.declined-notice", "town", own.name(), "relation", rel);
            return Result.ok("diplomacy.declined", "town", from.name());
        }
        if (!hasPolitics(from)) return Result.fail("diplomacy.other-no-politics", "town", from.name());
        if (offered == Relation.NEUTRAL) {
            if (relation(own, from) != Relation.WAR) return Result.fail("diplomacy.not-at-war", "town", from.name());
            set(own, from, null);
            plugin.towns().broadcast(own, "diplomacy.ceasefire-broadcast", "town", from.name());
            plugin.towns().broadcast(from, "diplomacy.ceasefire-broadcast", "town", own.name());
            return Result.ok("diplomacy.ceasefire-accepted", "town", from.name());
        }
        if (relation(own, from) == Relation.WAR) return Result.fail("diplomacy.at-war", "town", from.name());
        long until = System.currentTimeMillis() + duration(offered);
        set(own, from, new Pact(offered, until, null));
        plugin.fleaMarket().matchWaiting(); // the two markets are linked now
        String left = timeLeft(duration(offered));
        plugin.towns().broadcast(own, "diplomacy.agreed-broadcast", "town", from.name(), "relation", rel, "left", left);
        plugin.towns().broadcast(from, "diplomacy.agreed-broadcast", "town", own.name(), "relation", rel, "left", left);
        return Result.ok("diplomacy.accepted", "town", from.name(), "relation", rel, "left", left);
    }

    /** null = back to neutral */
    private void set(Town a, Town b, Pact pact) {
        if (pact == null) pacts.remove(pair(a.id(), b.id()));
        else pacts.put(pair(a.id(), b.id()), pact);
        save(true);
        plugin.journeyMap().markDirty();
    }

    private void notifyManagers(Town town, String key, Object... pairs) {
        for (UUID m : town.members()) {
            Player online = Bukkit.getPlayer(m);
            if (online != null && town.role(m).canManage()) plugin.messages().send(online, key, pairs);
        }
    }

    public void removeTown(UUID townId) {
        pacts.keySet().removeIf(k -> k.contains(townId.toString()));
        proposals.keySet().removeIf(k -> k.contains(townId.toString()));
        warCooldowns.keySet().removeIf(k -> k.contains(townId.toString()));
        save(true);
    }
}
