package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.player.PlayerProfile;
import com.definitivetowns.storage.UnreadableDataException;
import com.definitivetowns.util.Result;
import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The laws of a Town (laws.yml), passed one after another. Major and minor laws are bought by the leader and
 * assistants; in between the residents decide community votes: they pay for one of two projects, the first to reach
 * its goal is passed and the money given to the other one goes back.
 *
 * <p>A passed law is stored in the town's upgrade map as {@code law_<id>}, the money given to an undecided vote in
 * {@link Town#lawFunds()}. The rest of the plugin asks for {@link #effect}, {@link #highest} or {@link #unlocked}.</p>
 */
public final class LawService {
    public enum Kind { MAJOR, MINOR, PROJECT }

    /** PASSED: in force. OPEN: can be passed / paid for now. LOCKED: an earlier law is missing. LOST: another project won. */
    public enum State { PASSED, OPEN, LOCKED, LOST, UNAVAILABLE }

    /** One law; {@code price} is the goal of a community project. */
    public record Law(String id, Kind kind, int slot, double price, Map<String, Double> effects) {
    }

    /** One place in the order: a single law, or the projects of a community vote. */
    private record Step(List<Law> options, boolean available, boolean blocksNext) {
    }

    private final DefinitiveTowns plugin;
    private final List<Step> steps = new ArrayList<>();

    public LawService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ laws.yml

    public void load() {
        steps.clear();
        Set<String> ids = new HashSet<>();
        for (Map<?, ?> m : plugin.configs().get("laws.yml").getMapList("laws")) {
            String type = String.valueOf(m.get("type")).toUpperCase(Locale.ROOT);
            List<Law> options = new ArrayList<>();
            if (type.equals("VOTE")) {
                if (m.get("projects") instanceof List<?> projects) {
                    for (Object o : projects) if (o instanceof Map<?, ?> project) add(options, ids, project, Kind.PROJECT, "goal");
                }
            } else {
                add(options, ids, m, type.equals("MAJOR") ? Kind.MAJOR : Kind.MINOR, "price");
            }
            if (options.isEmpty()) continue;
            steps.add(new Step(List.copyOf(options), !Boolean.FALSE.equals(m.get("available")), !Boolean.FALSE.equals(m.get("blocks-next"))));
        }
        plugin.getLogger().info("Loaded " + ids.size() + " town laws.");
    }

    private void add(List<Law> to, Set<String> ids, Map<?, ?> m, Kind kind, String priceKey) {
        String id = m.get("id") == null ? "" : String.valueOf(m.get("id"));
        if (id.isBlank() || id.contains(".") || !ids.add(id)) {
            plugin.getLogger().warning("laws.yml: a law needs its own id (without dots), got '" + id + "'");
            return;
        }
        Map<String, Double> effects = new LinkedHashMap<>();
        if (m.get("effects") instanceof Map<?, ?> e) {
            e.forEach((k, v) -> effects.put(String.valueOf(k), v instanceof Number n ? n.doubleValue() : 0.0));
        }
        to.add(new Law(id, kind, m.get("slot") instanceof Number n ? n.intValue() : -1,
                m.get(priceKey) instanceof Number n ? Math.max(0, n.doubleValue()) : 0, Collections.unmodifiableMap(effects)));
    }

    public List<Law> all() {
        List<Law> out = new ArrayList<>();
        for (Step s : steps) out.addAll(s.options());
        return out;
    }

    // ------------------------------------------------------------------ what a town has

    private static String storeKey(Law law) {
        return "law_" + law.id();
    }

    public boolean passed(Town town, Law law) {
        return town.upgradeLevel(storeKey(law)) > 0;
    }

    /** The law passed at this step, or null while it is undecided. */
    private Law passedAt(Town town, Step step) {
        for (Law l : step.options()) if (passed(town, l)) return l;
        return null;
    }

    private Step stepOf(Law law) {
        for (Step s : steps) if (s.options().contains(law)) return s;
        throw new IllegalArgumentException("Not a law of laws.yml: " + law.id());
    }

    /** The first earlier step that still has to be decided before this one, or null. */
    private Step missingBefore(Town town, Step step) {
        for (Step s : steps) {
            if (s == step) return null;
            if (s.available() && s.blocksNext() && passedAt(town, s) == null) return s;
        }
        return null;
    }

    public State state(Town town, Law law) {
        if (passed(town, law)) return State.PASSED;
        Step step = stepOf(law);
        if (passedAt(town, step) != null) return State.LOST;
        if (!step.available()) return State.UNAVAILABLE;
        return missingBefore(town, step) == null ? State.OPEN : State.LOCKED;
    }

    /** The project that won the vote this law lost. */
    public Law winner(Town town, Law lost) {
        return passedAt(town, stepOf(lost));
    }

    /** What has to be decided before this law: the name of a law, or "the community vote". */
    public String missingName(Town town, Law law) {
        Step missing = missingBefore(town, stepOf(law));
        if (missing == null) return "";
        Law first = missing.options().get(0);
        return first.kind() == Kind.PROJECT ? plugin.messages().get("laws.the-vote") : name(first);
    }

    /** The projects the residents can pay for right now (empty = no vote is running). */
    public List<Law> openVote(Town town) {
        if (!active(town)) return List.of();
        for (Step s : steps) {
            if (s.options().get(0).kind() == Kind.PROJECT && state(town, s.options().get(0)) == State.OPEN) return s.options();
        }
        return List.of();
    }

    // ------------------------------------------------------------------ effects

    /** Laws belong to Towns (tier 2 and up). */
    private boolean active(Town town) {
        return town != null && town.tier() >= 2 && plugin.isEnabled(Feature.TOWN_UPGRADES);
    }

    /** Sum of an effect over the town's passed laws (0 = none). */
    public double effect(Town town, String key) {
        if (!active(town)) return 0;
        double sum = 0;
        for (Step s : steps) for (Law l : s.options()) if (l.effects().containsKey(key) && passed(town, l)) sum += l.effects().get(key);
        return sum;
    }

    /** Highest value of an effect over the town's passed laws, for effects that replace each other (0 = none). */
    public double highest(Town town, String key) {
        if (!active(town)) return 0;
        double best = 0;
        for (Step s : steps) for (Law l : s.options()) if (l.effects().containsKey(key) && passed(town, l)) best = Math.max(best, l.effects().get(key));
        return best;
    }

    /** True unless a law of laws.yml unlocks this and the town has not passed it. */
    public boolean unlocked(Town town, String key) {
        if (!active(town)) return true;
        return effect(town, key) > 0 || all().stream().noneMatch(l -> l.effects().containsKey(key));
    }

    // ------------------------------------------------------------------ texts

    public String name(Law law) {
        return plugin.messages().get("laws." + law.id() + ".name");
    }

    /** The law's description with the numbers of its effects. */
    public List<String> lore(Law law) {
        List<Object> pairs = new ArrayList<>();
        law.effects().forEach((k, v) -> {
            pairs.add(k);
            pairs.add(Text.num(v));
        });
        return plugin.messages().list("laws." + law.id() + ".lore", pairs.toArray());
    }

    // ------------------------------------------------------------------ passing a law

    /** The leader or an assistant passes a major / minor law. A blocked land expansion costs nothing. */
    public Result pass(Player p, Town town, Law law) {
        if (!active(town)) return Result.fail("module-disabled");
        boolean cheat = plugin.cheat(p);
        if (!cheat && !town.role(p.getUniqueId()).canManage()) return Result.fail("laws.no-permission");
        Result closed = closed(town, law);
        if (closed != null) return closed;
        if (law.kind() == Kind.PROJECT) return Result.fail("laws.vote-only", "law", name(law));
        if (!cheat) {
            Result paid = plugin.townUpgrades().charge(p, town, law.price());
            if (!paid.success()) return paid;
        }
        enact(town, law);
        plugin.towns().broadcast(town, "laws.passed-broadcast", "player", p.getName(), "law", name(law));
        return Result.ok("laws.passed", "law", name(law), "price", plugin.economy().format(cheat ? 0 : law.price()));
    }

    /** Why this law can't be passed or paid for now, or null when it can. */
    private Result closed(Town town, Law law) {
        return switch (state(town, law)) {
            case PASSED -> Result.fail("laws.already-passed", "law", name(law));
            case LOST -> Result.fail("laws.vote-lost", "law", name(law), "winner", name(winner(town, law)));
            case UNAVAILABLE -> Result.fail("laws.unavailable");
            case LOCKED -> Result.fail("laws.locked", "missing", missingName(town, law));
            case OPEN -> plugin.townUpgrades().growthBlocked(town, claimSize(law));
        };
    }

    private static int claimSize(Law law) {
        return law.effects().getOrDefault("claim-size", 0.0).intValue();
    }

    private void enact(Town town, Law law) {
        plugin.townUpgrades().grow(town, claimSize(law));
        town.setUpgradeLevel(storeKey(law), 1);
        plugin.towns().save(true);
        for (UUID m : town.members()) {
            Player online = Bukkit.getPlayer(m);
            if (online != null) online.playSound(online.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1f);
        }
    }

    // ------------------------------------------------------------------ community votes

    /** Money given to a project so far. */
    public double raised(Town town, Law project) {
        double sum = 0;
        for (double v : town.lawFunds().getOrDefault(project.id(), Map.of()).values()) sum += v;
        return cents(sum);
    }

    public double share(Town town, Law project, UUID player) {
        return town.lawFunds().getOrDefault(project.id(), Map.of()).getOrDefault(player, 0.0);
    }

    private static double cents(double v) {
        return Math.round(v * 100) / 100.0;
    }

    /**
     * A resident pays for a project, from their wallet or their personal account, never more than it still needs.
     * Reaching the goal decides the vote. In cheat mode the project is finished at once, for free.
     */
    public Result fund(Player p, Town town, Law project, double amount, boolean fromAccount) {
        if (!active(town)) return Result.fail("module-disabled");
        if (!town.isMember(p.getUniqueId())) return Result.fail("town.not-in-town");
        Result closed = closed(town, project);
        if (closed != null) return closed;
        if (plugin.cheat(p)) {
            decide(town, project);
            return Result.ok("laws.funded-cheat", "law", name(project));
        }
        double give = Math.min(cents(amount), cents(project.price() - raised(town, project)));
        if (give <= 0) return Result.fail("invalid-amount");
        if (fromAccount) {
            if (!plugin.isEnabled(Feature.PERSONAL_BANK)) return Result.fail("module-disabled");
            PlayerProfile prof = plugin.profiles().get(p);
            if (prof.bank() < give) return Result.fail("bank.insufficient", "amount", plugin.economy().format(give));
            prof.setBank(prof.bank() - give);
            plugin.profiles().save(prof);
        } else {
            if (!plugin.economy().available()) return Result.fail("economy-unavailable");
            if (!plugin.economy().has(p, give)) return Result.fail("not-enough-money", "amount", plugin.economy().format(give));
            if (!plugin.economy().withdraw(p, give)) return Result.fail("economy-error");
        }
        town.lawFunds().computeIfAbsent(project.id(), k -> new HashMap<>()).merge(p.getUniqueId(), give, Double::sum);
        plugin.towns().save(true);
        plugin.towns().broadcast(town, "laws.funded-broadcast", "player", p.getName(), "amount", plugin.economy().format(give),
                "law", name(project), "raised", plugin.economy().format(raised(town, project)), "goal", plugin.economy().format(project.price()));
        if (raised(town, project) >= project.price()) decide(town, project);
        return Result.ok("laws.funded", "amount", plugin.economy().format(give), "law", name(project));
    }

    /** The project won: it is in force at once and everyone who paid for the others gets their money back. */
    private void decide(Town town, Law project) {
        Map<UUID, Double> back = new HashMap<>();
        for (Law l : stepOf(project).options()) {
            Map<UUID, Double> paid = town.lawFunds().remove(l.id());
            if (paid != null && l != project) paid.forEach((id, v) -> back.merge(id, v, Double::sum));
        }
        enact(town, project);
        plugin.towns().broadcast(town, "laws.vote-won-broadcast", "law", name(project));
        refund(town, back);
    }

    /** Takes everything given to undecided votes out of the town (it is being disbanded), per player. */
    Map<UUID, Double> takeFunds(Town town) {
        Map<UUID, Double> out = new HashMap<>();
        for (Map<UUID, Double> paid : town.lawFunds().values()) paid.forEach((id, v) -> out.merge(id, v, Double::sum));
        town.lawFunds().clear();
        return out;
    }

    /** Pays money back into the players' personal accounts (without that module: their wallets). */
    void refund(Town town, Map<UUID, Double> amounts) {
        amounts.forEach((id, amount) -> {
            try {
                boolean wallet = !plugin.isEnabled(Feature.PERSONAL_BANK) && plugin.economy().deposit(Bukkit.getOfflinePlayer(id), amount);
                if (!wallet) {
                    PlayerProfile prof = plugin.profiles().get(id);
                    prof.setBank(prof.bank() + amount);
                    plugin.profiles().save(prof);
                }
                Player online = Bukkit.getPlayer(id);
                if (online != null) plugin.messages().send(online, "laws.refunded", "amount", plugin.economy().format(amount), "town", town.name());
            } catch (UnreadableDataException e) {
                plugin.getLogger().severe("Could not refund " + amount + " to " + id + " (vote in " + town.name() + "): " + e.getMessage());
            }
        });
    }
}
