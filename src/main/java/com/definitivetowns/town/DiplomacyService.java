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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Agreements between settlements ("Politics" upgrade, effect {@code politics}, needed by both sides).
 * A manager proposes TRUCE, TRADE or WAR to another settlement; its managers answer with [Accept] /
 * [Decline] in chat. Either side may return to NEUTRAL at any time.
 *
 * <p>Truce and trade partners see each other's market wares. This only links the two settlements directly:
 * a partner's own partners are not added.</p>
 */
public final class DiplomacyService {
    public enum Relation { NEUTRAL, TRUCE, TRADE, WAR }

    private record Proposal(UUID from, UUID to, Relation relation, long expires) {
    }

    private final DefinitiveTowns plugin;
    private final Map<String, Relation> relations = new HashMap<>();
    /** Pending proposals, key = "from|to". */
    private final Map<String, Proposal> proposals = new HashMap<>();
    private YamlFile file;

    public DiplomacyService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private static String pair(UUID a, UUID b) {
        return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
    }

    // ------------------------------------------------------------------ persistence

    public void load() {
        file = plugin.storage().file("diplomacy.yml");
        relations.clear();
        ConfigurationSection root = file.cfg().getConfigurationSection("relations");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            try {
                relations.put(key.replace('_', '|'), Relation.valueOf(root.getString(key, "NEUTRAL")));
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Skipping bad diplomacy entry " + key);
            }
        }
    }

    public void save(boolean async) {
        if (file == null) return;
        YamlConfiguration c = file.clear();
        // '|' is fine in YAML keys, but '_' keeps them readable as one token
        for (Map.Entry<String, Relation> e : relations.entrySet()) c.set("relations." + e.getKey().replace('|', '_'), e.getValue().name());
        file.save(async);
    }

    // ------------------------------------------------------------------ lookups

    public Relation relation(Town a, Town b) {
        if (a == null || b == null || a.id().equals(b.id())) return Relation.NEUTRAL;
        return relations.getOrDefault(pair(a.id(), b.id()), Relation.NEUTRAL);
    }

    public boolean hasPolitics(Town t) {
        return t != null && plugin.townUpgrades().effect(t, "politics", 0) > 0;
    }

    /** Market partners: a direct truce or trade agreement (never through a third settlement). */
    public boolean marketPartners(Town a, Town b) {
        if (!hasPolitics(a) || !hasPolitics(b)) return false;
        Relation r = relation(a, b);
        return r == Relation.TRUCE || r == Relation.TRADE;
    }

    public List<String> describe(Town town) {
        List<String> out = new ArrayList<>();
        for (Town other : plugin.towns().all()) {
            Relation r = relation(town, other);
            if (r != Relation.NEUTRAL) out.add(plugin.messages().get("diplomacy.list-entry", "town", other.name(),
                    "relation", plugin.messages().get("diplomacy.names." + r.name().toLowerCase(Locale.ROOT))));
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

    /** {@code /dt town relation <town> <truce|trade|war|neutral>} */
    public Result propose(Player p, String otherName, Relation relation) {
        Town own = plugin.towns().townOf(p.getUniqueId());
        Result bad = managerCheck(p, own);
        if (bad != null) return bad;
        Town other = plugin.towns().byName(otherName);
        if (other == null) return Result.fail("town.not-found", "town", otherName);
        if (other.id().equals(own.id())) return Result.fail("diplomacy.self");
        if (!hasPolitics(other)) return Result.fail("diplomacy.other-no-politics", "town", other.name());
        String rel = plugin.messages().get("diplomacy.names." + relation.name().toLowerCase(Locale.ROOT));
        if (relation(own, other) == relation) return Result.fail("diplomacy.already", "town", other.name(), "relation", rel);
        if (relation == Relation.NEUTRAL) {
            set(own, other, Relation.NEUTRAL);
            notifyManagers(other, "diplomacy.ended-notice", "town", own.name());
            return Result.ok("diplomacy.ended", "town", other.name());
        }
        long ttl = Math.max(30, plugin.configs().main().getLong("diplomacy.proposal-expire-seconds", 300)) * 1000L;
        proposals.put(own.id() + "|" + other.id(), new Proposal(own.id(), other.id(), relation, System.currentTimeMillis() + ttl));
        for (UUID m : other.members()) {
            Player online = Bukkit.getPlayer(m);
            if (online == null || !other.role(m).canManage()) continue;
            ChatButtons.send(online, plugin.messages().get("diplomacy.proposal", "town", own.name(), "relation", rel),
                    Map.of("accept", new ChatButtons.Button(plugin.messages().raw("diplomacy.accept-button"),
                                    "/dt town relation accept " + own.name(), plugin.messages().raw("diplomacy.accept-hover")),
                            "decline", new ChatButtons.Button(plugin.messages().raw("diplomacy.decline-button"),
                                    "/dt town relation decline " + own.name(), plugin.messages().raw("diplomacy.decline-hover"))));
        }
        return Result.ok("diplomacy.proposed", "town", other.name(), "relation", rel);
    }

    public Result answer(Player p, String fromName, boolean accept) {
        Town own = plugin.towns().townOf(p.getUniqueId());
        Result bad = managerCheck(p, own);
        if (bad != null) return bad;
        Town from = plugin.towns().byName(fromName);
        Proposal prop = from == null ? null : proposals.get(from.id() + "|" + own.id());
        if (prop == null || prop.expires() < System.currentTimeMillis()) return Result.fail("diplomacy.no-proposal", "town", fromName);
        proposals.remove(from.id() + "|" + own.id());
        String rel = plugin.messages().get("diplomacy.names." + prop.relation().name().toLowerCase(Locale.ROOT));
        if (!accept) {
            notifyManagers(from, "diplomacy.declined-notice", "town", own.name(), "relation", rel);
            return Result.ok("diplomacy.declined", "town", from.name());
        }
        if (!hasPolitics(from)) return Result.fail("diplomacy.other-no-politics", "town", from.name());
        set(own, from, prop.relation());
        plugin.towns().broadcast(own, "diplomacy.agreed-broadcast", "town", from.name(), "relation", rel);
        plugin.towns().broadcast(from, "diplomacy.agreed-broadcast", "town", own.name(), "relation", rel);
        return Result.ok("diplomacy.accepted", "town", from.name(), "relation", rel);
    }

    private void set(Town a, Town b, Relation r) {
        if (r == Relation.NEUTRAL) relations.remove(pair(a.id(), b.id()));
        else relations.put(pair(a.id(), b.id()), r);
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
        relations.keySet().removeIf(k -> k.contains(townId.toString()));
        proposals.keySet().removeIf(k -> k.contains(townId.toString()));
        save(true);
    }
}
