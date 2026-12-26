# Definitive Towns

Economy / claim plugin for Minecraft **1.21.1** (Spigot, Paper, Arclight): towns with laws and community votes,
personal claims, a Vault-backed treasury, physical cash, NPC menus, quests, plugin levels and stats,
custom gear, distance-scaled mobs, mod auto-detection and a player-run stock market.

- Build: `./gradlew build` → `build/libs/DefinitiveTowns-<version>.jar`
- Requirements: [LIBRARIES.md](LIBRARIES.md) · Versioning: [VERSIONING.md](VERSIONING.md) · Changes: [CHANGELOG.md](CHANGELOG.md)
- JourneyMap overlay protocol: [docs/JOURNEYMAP.md](docs/JOURNEYMAP.md)

## Config files
| File | Contents |
|---|---|
| config.yml | platform, module switches, towns, claims, treasury, cash, NPCs, mod support, JourneyMap |
| messages.yml | every message and GUI text |
| levels.yml | XP formula, stats, vanilla-XP handling, XP sources |
| mobs.yml | mob level scaling |
| items.yml | custom armours / weapons / tools |
| elemental-gear.yml | elemental weapons, armour, tools and staffs: recipes, looks, effects |
| tiers.yml | settlement tiers, their limits and perks |
| village-upgrades.yml | Village Upgrades (Claim Size, Crop Growth) |
| laws.yml | the Laws of a Town: order, prices, community votes, effects, visit boost |
| quests.yml | quests |
| flea-market.yml | the Flea Market (stock market, buy orders) |

## Commands (`/dt`, `/dtowns`, `/definitivetowns`)
`menu` · `town <create|invite|join|leave|kick|promote|demote|transfer|deposit|withdraw|info|list|bank|disband>` ·
`claim [menu|remove|trust|untrust|flag|list]` · `unclaim` · `stats [add <stat> [n]]` ·
`cash <withdraw|deposit|townwithdraw|towndeposit>` · `market` (the Flea Market) ·
`quests [group]` · admin: `npc <create|remove|list>`, `item <list|give>`, `admin <setlevel|givexp|addpoints|gear>`, `mods`, `reload`

## Placeholders (PlaceholderAPI, `%dtowns_<id>%`)
Town: `town`, `town_role`, `town_mayor`, `town_members`, `town_member_limit`, `town_claims`, `town_balance`,
`town_balance_raw`, `town_upgrades` · Claims: `claims_used`, `claims_max`, `claim_owner`, `claim_town` ·
Money: `balance`, `balance_raw` · Player: `level`, `xp`, `xp_needed`, `xp_progress`, `points`, `strength`,
`intelligence`, `agility`, `health_regen`, `mana_regen`, `mana`, `max_mana`, `dodge_chance`,
`magic_multiplier`, `health_regen_rate`, `mana_regen_rate` · Other: `mob_level_here`, `active_quests`,
`completed_quests`, `platform`

## API
```java
DefinitiveTownsApi api = DefinitiveTownsApi.get();
api.townOf(player.getUniqueId()).ifPresent(town -> api.treasuryBalance(town));
api.consumeMana(player, 20);
```
Events: `TownCreateEvent`, `TownDisbandEvent`, `ClaimCreateEvent`,
`MarketPurchaseEvent` (cancellable where it makes sense), `PlayerLevelUpEvent`, `QuestCompleteEvent`.
