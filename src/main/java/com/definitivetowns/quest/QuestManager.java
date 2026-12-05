package com.definitivetowns.quest;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.api.event.QuestCompleteEvent;
import com.definitivetowns.player.PlayerProfile;
import com.definitivetowns.util.Result;
import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class QuestManager {
    private final DefinitiveTowns plugin;
    private final Map<String, Quest> quests = new LinkedHashMap<>();
    /** Quests of npc-quests.yml: done in order within their group. */
    private final java.util.Set<String> ordered = new java.util.HashSet<>();

    public QuestManager(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public void load() {
        quests.clear();
        ordered.clear();
        loadFrom(plugin.configs().quests().getConfigurationSection("quests"), false);
        loadFrom(plugin.configs().get("npc-quests.yml").getConfigurationSection("quests"), true);
        plugin.getLogger().info("Loaded " + quests.size() + " quests.");
    }

    private void loadFrom(ConfigurationSection root, boolean inOrder) {
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            try {
                List<Quest.Objective> objectives = new ArrayList<>();
                for (Map<?, ?> m : s.getMapList("objectives")) {
                    Quest.ObjectiveType type = Quest.ObjectiveType.valueOf(String.valueOf(m.get("type")).toUpperCase(Locale.ROOT));
                    Object target = m.get("target");
                    int amount = m.get("amount") instanceof Number n ? n.intValue() : 1;
                    Object desc = m.get("description");
                    objectives.add(new Quest.Objective(type, target == null ? "ANY" : String.valueOf(target), Math.max(1, amount),
                            desc == null ? Text.pretty(type.name()) + " " + (target == null ? "" : target) : String.valueOf(desc)));
                }
                if (objectives.isEmpty()) throw new IllegalArgumentException("no objectives");
                ConfigurationSection r = s.getConfigurationSection("rewards");
                Quest.Reward reward = new Quest.Reward(
                        r == null ? 0 : r.getDouble("money"),
                        r == null ? 0 : r.getDouble("xp"),
                        r == null ? List.of() : r.getStringList("items"),
                        r == null ? List.of() : r.getStringList("commands"));
                quests.put(id, new Quest(id, s.getString("name", id), s.getStringList("description"),
                        plugin.compat().material(s.getString("icon", "PAPER"), Material.PAPER),
                        s.getString("group", "default"), s.getInt("required-level", 0), s.getBoolean("repeatable", false),
                        s.getLong("cooldown-seconds", 0), objectives, reward));
                if (inOrder) ordered.add(id);
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Quest '" + id + "' is invalid: " + e.getMessage());
            }
        }
    }

    /** The quest before this one in its group when quests of the group are done in order, else null. */
    public Quest previous(Quest q) {
        if (!ordered.contains(q.id())) return null;
        Quest prev = null;
        for (Quest other : quests.values()) {
            if (other == q) return prev;
            if (ordered.contains(other.id()) && other.group().equalsIgnoreCase(q.group())) prev = other;
        }
        return null;
    }

    /** The player's active quest (a player has at most one), or null. */
    public Quest active(Player player) {
        for (String id : plugin.profiles().get(player).activeQuests().keySet()) {
            Quest q = quests.get(id);
            if (q != null) return q;
        }
        return null;
    }

    /** Progress of a quest over all its objectives (each capped at its amount). */
    public int totalProgress(Player player, Quest q) {
        int sum = 0;
        for (int i = 0; i < q.objectives().size(); i++) sum += Math.min(progress(player, q, i), q.objectives().get(i).amount());
        return sum;
    }

    /** What a quest asks for over all its objectives. */
    public int totalTarget(Quest q) {
        int sum = 0;
        for (Quest.Objective o : q.objectives()) sum += o.amount();
        return sum;
    }

    public Quest get(String id) {
        return quests.get(id);
    }

    public Collection<Quest> all() {
        return Collections.unmodifiableCollection(quests.values());
    }

    public List<Quest> inGroup(String group) {
        List<Quest> out = new ArrayList<>();
        for (Quest q : quests.values()) if (q.group().equalsIgnoreCase(group)) out.add(q);
        return out;
    }

    // ------------------------------------------------------------------ state

    public enum State {LOCKED, AVAILABLE, ACTIVE, READY, COOLDOWN, DONE}

    public State state(Player player, Quest q) {
        PlayerProfile p = plugin.profiles().get(player);
        if (p.activeQuests().containsKey(q.id())) return isComplete(player, q) ? State.READY : State.ACTIVE;
        Long done = p.completedQuests().get(q.id());
        if (done != null) {
            if (!q.repeatable()) return State.DONE;
            if (System.currentTimeMillis() < done + q.cooldownSeconds() * 1000L) return State.COOLDOWN;
        }
        if (p.level() < q.requiredLevel()) return State.LOCKED;
        Quest prev = previous(q);
        if (prev != null && !p.completedQuests().containsKey(prev.id())) return State.LOCKED;
        return State.AVAILABLE;
    }

    public long cooldownLeftSeconds(Player player, Quest q) {
        Long done = plugin.profiles().get(player).completedQuests().get(q.id());
        if (done == null) return 0;
        return Math.max(0, (done + q.cooldownSeconds() * 1000L - System.currentTimeMillis()) / 1000L);
    }

    public int progress(Player player, Quest q, int index) {
        Quest.Objective o = q.objectives().get(index);
        if (o.type() == Quest.ObjectiveType.COLLECT_ITEM) return Math.min(o.amount(), countItems(player, o.target()));
        if (o.type() == Quest.ObjectiveType.REACH_LEVEL) return Math.min(o.amount(), plugin.profiles().get(player).level());
        int[] prog = plugin.profiles().get(player).activeQuests().get(q.id());
        return prog == null || index >= prog.length ? 0 : prog[index];
    }

    public boolean isComplete(Player player, Quest q) {
        for (int i = 0; i < q.objectives().size(); i++) {
            if (progress(player, q, i) < q.objectives().get(i).amount()) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ actions

    public Result accept(Player player, Quest q) {
        if (!plugin.isEnabled(Feature.QUESTS)) return Result.fail("module-disabled");
        PlayerProfile p = plugin.profiles().get(player);
        State st = state(player, q);
        switch (st) {
            case ACTIVE, READY -> { return Result.fail("quests.already-active"); }
            case DONE -> { return Result.fail("quests.already-done"); }
            case COOLDOWN -> { return Result.fail("quests.cooldown", "time", cooldownLeftSeconds(player, q)); }
            case LOCKED -> {
                Quest prev = previous(q);
                if (prev != null && !p.completedQuests().containsKey(prev.id())) return Result.fail("quests.previous-first", "quest", prev.name());
                return Result.fail("quests.level-too-low", "level", q.requiredLevel());
            }
            default -> { }
        }
        // one quest at a time
        if (!p.activeQuests().isEmpty()) return Result.fail("quests.one-active");
        p.activeQuests().put(q.id(), new int[q.objectives().size()]);
        return Result.ok("quests.accepted", "quest", q.name());
    }

    public Result abandon(Player player, Quest q) {
        if (plugin.profiles().get(player).activeQuests().remove(q.id()) == null) return Result.fail("quests.not-active");
        return Result.ok("quests.abandoned", "quest", q.name());
    }

    public Result turnIn(Player player, Quest q) {
        PlayerProfile p = plugin.profiles().get(player);
        if (!p.activeQuests().containsKey(q.id())) return Result.fail("quests.not-active");
        if (!isComplete(player, q)) return Result.fail("quests.not-complete");
        for (Quest.Objective o : q.objectives()) {
            if (o.type() == Quest.ObjectiveType.COLLECT_ITEM) takeItems(player, o.target(), o.amount());
        }
        p.activeQuests().remove(q.id());
        p.completedQuests().put(q.id(), System.currentTimeMillis());
        giveRewards(player, q.reward());
        plugin.townNpcs().recordQuest(player, q.group()); // townsfolk quests count towards the NPC's upgrades
        Bukkit.getPluginManager().callEvent(new QuestCompleteEvent(player, q.id()));
        return Result.ok("quests.completed", "quest", q.name());
    }

    private void giveRewards(Player player, Quest.Reward r) {
        if (r.money() > 0) plugin.economy().deposit(player, r.money());
        if (r.xp() > 0) plugin.levels().addXp(player, r.xp());
        for (String entry : r.items()) {
            ItemStack item = parseItem(entry);
            if (item != null) player.getInventory().addItem(item).values()
                    .forEach(l -> player.getWorld().dropItemNaturally(player.getLocation(), l));
        }
        for (String cmd : r.commands()) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("%player%", player.getName()));
        }
    }

    /** "DIAMOND:3", "minecraft:diamond:3" or "custom:bronze_sword:1". */
    public ItemStack parseItem(String entry) {
        String[] parts = entry.split(":");
        int amount = 1;
        String name = entry;
        if (parts.length > 1) {
            try {
                amount = Integer.parseInt(parts[parts.length - 1]);
                name = entry.substring(0, entry.lastIndexOf(':'));
            } catch (NumberFormatException ignored) {
                // no amount given
            }
        }
        if (name.startsWith("custom:")) return plugin.items().create(name.substring(7), amount);
        Material m = plugin.compat().material(name);
        if (m == null) {
            plugin.getLogger().warning("Unknown quest reward item: " + entry);
            return null;
        }
        return new ItemStack(m, Math.max(1, amount));
    }

    private boolean itemMatches(String target, ItemStack it) {
        if (it == null) return false;
        if (target.startsWith("custom:")) return target.substring(7).equalsIgnoreCase(plugin.items().idOf(it));
        return plugin.items().idOf(it) == null && plugin.compat().matches(target, it.getType());
    }

    private int countItems(Player player, String target) {
        int n = 0;
        for (ItemStack it : player.getInventory().getStorageContents()) if (itemMatches(target, it)) n += it.getAmount();
        return n;
    }

    private void takeItems(Player player, String target, int amount) {
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && amount > 0; i++) {
            ItemStack it = contents[i];
            if (!itemMatches(target, it)) continue;
            int take = Math.min(amount, it.getAmount());
            it.setAmount(it.getAmount() - take);
            amount -= take;
            if (it.getAmount() <= 0) contents[i] = null;
        }
        player.getInventory().setStorageContents(contents);
    }

    // ------------------------------------------------------------------ tracking

    public void progressEntity(Player player, Quest.ObjectiveType type, EntityType entity, int amount) {
        track(player, type, o -> plugin.compat().matches(o.target(), entity), amount);
    }

    public void progressMaterial(Player player, Quest.ObjectiveType type, Material material, int amount) {
        track(player, type, o -> plugin.compat().matches(o.target(), material), amount);
    }

    private void track(Player player, Quest.ObjectiveType type, java.util.function.Predicate<Quest.Objective> match, int amount) {
        if (!plugin.isEnabled(Feature.QUESTS)) return;
        PlayerProfile p = plugin.profiles().get(player);
        for (Map.Entry<String, int[]> e : p.activeQuests().entrySet()) {
            Quest q = quests.get(e.getKey());
            if (q == null) continue;
            int[] prog = e.getValue();
            if (prog.length != q.objectives().size()) {
                prog = java.util.Arrays.copyOf(prog, q.objectives().size());
                e.setValue(prog);
            }
            boolean changed = false;
            for (int i = 0; i < q.objectives().size(); i++) {
                Quest.Objective o = q.objectives().get(i);
                if (o.type() != type || prog[i] >= o.amount() || !match.test(o)) continue;
                prog[i] = Math.min(o.amount(), prog[i] + amount);
                changed = true;
            }
            if (changed && isComplete(player, q)) plugin.messages().send(player, "quests.ready", "quest", q.name());
        }
    }
}
