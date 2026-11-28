package com.definitivetowns.hook;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.claim.Claim;
import com.definitivetowns.player.PlayerProfile;
import com.definitivetowns.town.Town;
import com.definitivetowns.town.TownRole;
import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

/**
 * Resolves every placeholder in one place, so PlaceholderAPI, the public API and any future
 * integration (scoreboards, MiniPlaceholders, ...) all show identical values.
 * Identifiers are used as {@code %dtowns_<identifier>%} in PlaceholderAPI.
 */
public final class PlaceholderService {
    public static final List<String> IDENTIFIERS = List.of(
            "town", "town_role", "town_mayor", "town_members", "town_member_limit", "town_claims",
            "town_balance", "town_balance_raw", "town_upgrades",
            "claims_used", "claims_max", "claim_owner", "claim_town",
            "balance", "balance_raw",
            "level", "xp", "xp_needed", "xp_progress", "points",
            "strength", "intelligence", "agility", "health_regen", "mana_regen",
            "mana", "max_mana", "dodge_chance", "magic_multiplier", "health_regen_rate", "mana_regen_rate",
            "mob_level_here", "active_quests", "completed_quests", "market_chests", "platform");

    private final DefinitiveTowns plugin;

    public PlaceholderService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    /** @return the value, or null for an unknown identifier */
    public String resolve(OfflinePlayer player, String identifier) {
        String id = identifier.toLowerCase(Locale.ROOT);
        if (id.equals("platform")) return plugin.platform().name();
        if (player == null) return "";
        Town town = plugin.towns().townOf(player.getUniqueId());
        String none = plugin.messages().raw("placeholders.none");
        switch (id) {
            case "town": return town == null ? none : town.name();
            case "town_role": {
                TownRole r = town == null ? null : town.role(player.getUniqueId());
                return r == null ? none : r.name();
            }
            case "town_mayor": return town == null ? none : String.valueOf(Bukkit.getOfflinePlayer(town.mayor()).getName());
            case "town_members": return town == null ? "0" : String.valueOf(town.members().size());
            case "town_member_limit": return town == null ? "0" : String.valueOf(plugin.towns().memberLimit(town));
            case "town_claims": return town == null ? "0" : String.valueOf(plugin.claims().claimsOfTown(town.id()).size());
            case "town_balance": return town == null ? plugin.economy().format(0) : plugin.economy().format(plugin.treasury().balance(town));
            case "town_tier": return town == null ? "0" : String.valueOf(town.tier());
            case "town_tier_name": return town == null ? none : plugin.tiers().displayName(plugin.tiers().of(town));
            case "town_tier_progress": return town == null ? "0" : String.valueOf(plugin.tiers().percent(town));
            case "town_balance_limit": return town == null ? plugin.economy().format(0) : plugin.economy().format(plugin.treasury().limit(town));
            case "bank": return plugin.economy().format(plugin.bank().balance(player));
            case "bank_raw": return Text.num(plugin.bank().balance(player));
            case "bank_limit": return plugin.economy().format(Math.max(0, plugin.bank().limit(player)));
            case "town_balance_raw": return town == null ? "0" : Text.num(plugin.treasury().balance(town));
            case "town_upgrades": return town == null ? "0" : String.valueOf(town.upgrades().values().stream().mapToInt(Integer::intValue).sum());
            case "claims_used": return String.valueOf(plugin.claims().personalClaimsOf(player.getUniqueId()).size());
            case "claims_max": return String.valueOf(plugin.claims().limit(player.getUniqueId()));
            case "balance": return plugin.economy().format(plugin.economy().balance(player));
            case "balance_raw": return Text.num(plugin.economy().balance(player));
            case "market_chests": return String.valueOf(plugin.market().chestsOf(player.getUniqueId()).size());
            default: break;
        }

        PlayerProfile prof = plugin.profiles().get(player.getUniqueId());
        switch (id) {
            case "level": return String.valueOf(prof.level());
            case "xp": return Text.num(Math.floor(prof.xp()));
            case "xp_needed": return Text.num(Math.ceil(plugin.levels().xpRequired(prof.level())));
            case "xp_progress": return String.valueOf(Math.round(plugin.levels().progress(prof) * 100));
            case "points": return String.valueOf(prof.unspentPoints());
            case "active_quests": return String.valueOf(prof.activeQuests().size());
            case "completed_quests": return String.valueOf(prof.completedQuests().size());
            default: break;
        }

        Player online = player.getPlayer();
        if (online == null) return "";
        switch (id) {
            case "strength": return String.valueOf(plugin.stats().effective(online, com.definitivetowns.player.Stat.STRENGTH));
            case "intelligence": return String.valueOf(plugin.stats().effective(online, com.definitivetowns.player.Stat.INTELLIGENCE));
            case "agility": return String.valueOf(plugin.stats().effective(online, com.definitivetowns.player.Stat.AGILITY));
            case "health_regen": return String.valueOf(plugin.stats().effective(online, com.definitivetowns.player.Stat.HEALTH_REGEN));
            case "mana_regen": return String.valueOf(plugin.stats().effective(online, com.definitivetowns.player.Stat.MANA_REGEN));
            case "mana": return Text.num(Math.floor(prof.mana()));
            case "max_mana": return Text.num(Math.floor(plugin.stats().maxMana(online)));
            case "dodge_chance": return Text.one(plugin.stats().dodgeChance(online));
            case "magic_multiplier": return Text.num(plugin.stats().magicDamageMultiplier(online));
            case "health_regen_rate": return Text.num(plugin.stats().healthRegen(online));
            case "mana_regen_rate": return Text.num(plugin.stats().manaRegen(online));
            case "mob_level_here": return String.valueOf(plugin.mobs().levelAt(online.getLocation()));
            case "claim_owner": {
                Claim c = plugin.claims().at(online.getLocation());
                return c == null ? none : String.valueOf(Bukkit.getOfflinePlayer(c.owner()).getName());
            }
            case "claim_town": {
                Claim c = plugin.claims().at(online.getLocation());
                Town t = c == null ? null : plugin.towns().byId(c.townId());
                return t == null ? none : t.name();
            }
            default: return null;
        }
    }
}
