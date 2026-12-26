package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.claim.Claim;
import com.definitivetowns.player.Stat;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The visit boost of the town laws (laws.yml effects {@code boost-*}): residents of a Town and the people of its
 * allies ({@code visit-boost.allies}) get it on the town's land and keep it for {@code boost-minutes} after leaving.
 * Boosts of several towns don't add up: the best value of each counts.
 */
public final class VisitBoostService {
    public record Boost(double agility, double strength, double intelligence, double health, double mana,
                        double regenPercent, double xpPercent) {
        static final Boost NONE = new Boost(0, 0, 0, 0, 0, 0, 0);

        Boost best(Boost o) {
            return new Boost(Math.max(agility, o.agility), Math.max(strength, o.strength), Math.max(intelligence, o.intelligence),
                    Math.max(health, o.health), Math.max(mana, o.mana), Math.max(regenPercent, o.regenPercent), Math.max(xpPercent, o.xpPercent));
        }

        public int points(Stat stat) {
            return (int) switch (stat) {
                case AGILITY -> agility;
                case STRENGTH -> strength;
                case INTELLIGENCE -> intelligence;
                case HEALTH_REGEN, MANA_REGEN -> 0;
            };
        }
    }

    private final DefinitiveTowns plugin;
    /** player -> town -> when that town's boost runs out (millis) */
    private final Map<UUID, Map<UUID, Long>> visits = new HashMap<>();
    /** What each boosted player gets right now, refreshed every second. */
    private final Map<UUID, Boost> active = new HashMap<>();

    public VisitBoostService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public Boost of(Player p) {
        return active.getOrDefault(p.getUniqueId(), Boost.NONE);
    }

    /** Once per second per player: renews the boost on a town's land and drops the ones that ran out. */
    public void tick(Player p) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        Claim claim = plugin.claims().at(p.getLocation());
        Town here = claim == null ? null : plugin.towns().byId(claim.townId());
        double minutes = here == null ? 0 : plugin.laws().highest(here, "boost-minutes");
        if (minutes > 0 && welcome(p, here)) {
            visits.computeIfAbsent(id, k -> new HashMap<>()).put(here.id(), now + (long) (minutes * 60_000));
        }
        Boost boost = Boost.NONE;
        Map<UUID, Long> mine = visits.get(id);
        if (mine != null) {
            for (var it = mine.entrySet().iterator(); it.hasNext(); ) {
                var visit = it.next();
                Town town = plugin.towns().byId(visit.getKey());
                if (town == null || visit.getValue() <= now || !welcome(p, town)) it.remove();
                else boost = boost.best(boostOf(town));
            }
            if (mine.isEmpty()) visits.remove(id);
        }
        if (boost.equals(Boost.NONE)) {
            if (active.remove(id) != null) plugin.messages().send(p, "laws.boost-ended");
        } else if (active.put(id, boost) == null && here != null) {
            plugin.messages().send(p, "laws.boost-started", "town", here.name(), "minutes", Math.round(minutes));
        }
    }

    /** Residents, and the people of towns with an allied relation. */
    private boolean welcome(Player p, Town town) {
        if (town.isMember(p.getUniqueId())) return true;
        Town own = plugin.towns().townOf(p.getUniqueId());
        if (own == null) return false;
        List<String> allies = plugin.configs().get("laws.yml").getStringList("visit-boost.allies");
        return allies.contains(plugin.diplomacy().relation(own, town).name());
    }

    private Boost boostOf(Town town) {
        LawService laws = plugin.laws();
        return new Boost(laws.effect(town, "boost-agility"), laws.effect(town, "boost-strength"), laws.effect(town, "boost-intelligence"),
                laws.effect(town, "boost-health"), laws.effect(town, "boost-mana"),
                laws.effect(town, "boost-regen-percent"), laws.effect(town, "boost-xp-percent"));
    }
}
