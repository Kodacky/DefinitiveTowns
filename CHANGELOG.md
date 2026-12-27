# Changelog

Versioning rules: see [VERSIONING.md](VERSIONING.md).

## 0.28.27 — fix
- **Back arrows in every menu that opens from another one.** They were missing in Village Upgrades, Claim Size and Crop
  Growth, the townsfolk menu, the NPC upgrades and the menu for adding an item to the Flea Market. The arrow is in the middle
  of the bottom row (config.yml `<menu>.back`).
- The arrow in the NPC upgrades returns to where you came from: the NPC or the townsfolk menu.
- The arrow in the treasury returns to the Banker when it was opened there; it always led to the Mayor's menu.
- On the Flea Market the item on top of the add menu is only information now, the arrow took over its "Click to go back".

## 0.28.26 — balance
- **Mobs far above your level are really dangerous** (`combat.yml level-gap`): from the 4th level of difference on, every
  level takes 5% off everything you do to them (hits, arrows, bolts, burning, poison; at least 5% stays) and adds 5% to
  their hits (up to double). A level 8 player with a diamond staff needed about 15 bolts for a level 33 zombie, now
  about 280, and one hit from it kills. Mobs up to 3 levels above, weaker ones and fights between players are unchanged.
- `/dt admin mob info` shows the level gap.

## 0.28.25 — tweak
- **Managers from the residents menu:** the leader makes a resident a manager, or back again, with shift + left-click on
  their head (Villages and Towns; at most `towns.max-managers` including the leader). They are told in chat.
- What was called "assistant" is a "manager" in every text (`messages.yml town.role-names`); saved data and the role names
  in the config files stay.
- A manager who becomes a resident again gets the full time to buy a plot. Before, one who had joined long ago would have
  been removed from the settlement within the hour.
- Claim settings and House Rules say **Allowed / Not allowed** instead of "In force", in the chat line too.
- **Burning is weaker:** 2% of full health per second with a Legendary weapon, 4% with a Mythical one, whatever it is made
  of (was 3-10%).

## 0.28.24 — Armour for mobs, fire and ice balance
- **Every vanilla mob has armour** (`mobs.yml armor-levels`): it stops 5% of a hit at level 1, 20% at 20, 40% at 35, 50% at
  50 and 65% at 100. Their HP is lower by the same share, so killing one takes exactly as many hits as before; a level 35
  zombie shows 540 HP instead of 900. Mobs that already stand in the world keep their old HP and have no armour.
- **Fire goes through armour, poison skips it.** That is burning weapons on everyone, and any fire on mobs (lava, Fire
  Aspect, sunlight).
- **Elites and Bosses take less from fire:** 33% and 10% of it (`combat.yml fire-on-mobs`). The Wither, Ender Dragon and
  Warden count as Bosses (`mobs.yml boss-types`).
- **Freezing:** Bosses thaw in half the time (`elemental-gear.yml effects.freeze boss-percent`). Frozen enemies still take
  damage from everything and 50% more from fire: burning, lava, hits with burning weapons, flaming arrows. They can't
  teleport or cast spells either.
- `/dt admin mob info` tells how much of your hits the mob's armour stops.

## 0.28.23 — tweak
- **Burning and poison are damage per second**, in the tooltips and in `elemental-gear.yml`: one `seconds` value replaces
  `ticks` and `tick-seconds`. The damage itself is the same (it already came once a second).

## 0.28.22 — Elemental weapons, armour, tools and staffs
- **22 new pieces of gear** (`elemental-gear.yml`, `modules.elemental-gear`), crafted from a diamond or netherite item
  forged to Legendary or higher. The item keeps its rarity, gems, enchantments, durability and numbers and can be forged
  further; recipes are in the recipe book.
- **Fire** (blaze rod): Flaming Sword, Axe of Flame, Fire Staff (burn for % of the enemy's health), Burned armour (full
  set: 50% less fire damage), Blaze Pickaxe (connected blocks burn and break), Smelter Axe (also needs a furnace; logs
  drop charcoal), Glass Shovel (sand drops glass).
- **Ice** (blue ice): Icicle, Freezing Axe, Icy Staff (chance to freeze), Frozen armour (full set: no freezing), Iced
  Pickaxe (mines water as ice).
- **Poison** (fermented spider eye): Poison Dagger, Corroded Axe (damage over time past armour, grows with Strength).
- **Treecapitator** (diamonds and a sapling) fells whole trees, never logs placed by players from this version on;
  **Treasure Shovel** (four blocks) finds ingots and gems in sand and dirt.
- `/dt admin gear <id> [diamond|netherite] [rarity] [player]` for testing.
- One plain value in a server's config file is no longer overwritten when the bundled file has several there.

## 0.28.21 — tweak
- **The Mayor is the leader now:** the NPC that runs a Village or Town is called "Mayor" plus the name of the player who
  leads it and wears that player's skin, in a Kingdom "King" plus the name (messages.yml `npc.leader-names`). From the
  moment it is placed it stands for its founder; it follows when the leadership is passed on.
- The fixed Mayor skin of 0.28.20 and its setting `npcs.skins` are gone again.

## 0.28.20 — tweak
- **The Mayor has a skin.** Every NPC type can have its own now (config.yml `npcs.skins`), not only hired townsfolk.
- Skin links starting with `http://` work too.

## 0.28.19 — Townsfolk upgrades instead of tiers, skins
- **Townsfolk have no tiers any more.** Each one has its own upgrades with their own levels (`town-npcs.yml` `upgrades`):
  the Banker's Greater Vault (treasury limit), the Miner's and Lumberjack's Sharper Bargains (sell prices) - same
  values, prices and required quests as before. The upgrade menu has one row per upgrade, up to four.
- Tiers already paid for become levels of these upgrades. Townsfolk always show their netherite tool.
- The Royal Mint law raises the maximum level of every Banker upgrade that has more levels than its `max-level`.
- **Own skins work:** `skin` in `town-npcs.yml` never showed, because Easy NPC needs an id with it. An image address and a
  player name both work now, and `/dt reload` shows a changed skin without a restart.
- New skins for Xardas, John, Mordecai and Jerry (Easy NPC 7.6 no longer has the looks Xardas and John used).

## 0.28.18 — bugfix
- **Every townsfolk has the regular buttons again:** Training, Tasks and Sell Goods were missing on the General, Armorer
  and Wizard. While there is nothing behind a button yet, it says so instead of opening an empty menu.

## 0.28.17 — tweak
- Movement speed from Agility is no longer capped: every point gives its 5% (levels.yml `max-speed-percent` is gone).

## 0.28.16 — Laws of a Town, community votes, the Mayor
- **Laws replace the upgrade menu of a Town** (minecart in the Mayor's menu; `laws.yml`): 16 steps passed in a snake
  from the bottom left. Minecarts are great laws (chest minecart once passed), panes minor laws (red, then green),
  lecterns community projects. Order, prices, effects and slots are configurable. Villages keep Village Upgrades.
- **Community votes:** residents pay for one of two projects with the book and quill in the Mayor's menu - left-click
  from the wallet, right-click from the personal account. The first to reach its goal is in force at once; money for
  the other goes back to the players' personal accounts and it is closed for good.
- **Visit boost:** residents and allies (peace, trade treaty) get Agility, HP / mana regeneration, Strength,
  Intelligence, HP, mana and EXP on the town's land, for 10 (later 30) minutes after leaving.
- Laws grow the town's land to 15x15, 17x17, 21x21 and 25x25, unlock the Banker's upgrades and politics in a Town, and
  open the new forge rarity **Mythical** (+30%, $15,000, 20 Ascension Stars).
- The laws for enchanting chance and repair cost can be passed, but do nothing until townsfolk offer those services.
- **The Town Manager is now called Mayor**, also the ones already placed. New layout of the Town's menu: banner =
  politics, piglin head = townsfolk.
- Agility gives 5% speed per point (was 1%), still at most +100%.
- The settings menu is called House Rules, so it isn't mixed up with the Laws.
- Older config files get the new layout, texts and values automatically.

## 0.28.15 — tweak
- **General, Armorer and Wizard can be hired** in the townsfolk menu for $250 each, so swords, bows, armour and
  staffs have a forge again. The menu has a second row of townsfolk (config.yml `village-npc-menu`, now 4 rows);
  older config files that still have the previous layout get the new one automatically.
- Townsfolk without tiers or quests no longer show Training / Tasks buttons that open an empty menu.

## 0.28.14 — bugfix
- **Damaged data files no longer wipe data.** Every file in `plugins/DefinitiveTowns/data` keeps its previous
  version as `<file>.bak`. A file that can't be read is restored from it and the damaged one is kept as
  `<file>.broken-<time>`. If the backup is damaged too, the plugin stops without touching any data file (a damaged
  player file only keeps that player out, with a message). When single entries can't be loaded, the original file is
  kept before the next save drops them.
- **Linking markets fills waiting orders.** Matching buy and sell orders that already existed are filled when a
  peace or trade treaty is accepted, when a player joins a town and at server start. The older order sets the price.
- **Server crashes no longer copy or lose items.** The inventory is saved together with Flea Market trades, sales to
  townsfolk, bills taken from the bank or treasury, and founding / rank deliveries. An item lying in a forge is
  stored with the player and comes back when they next join.
- Dying with a forge open no longer deletes the item in it: it drops with the rest.

## 0.28.13 — tweak
- The Flea Market is no longer one market for everyone: you trade with your own town, plus towns you have
  **peace or a trade treaty** with - direct partners only, it doesn't chain through their partners. Offers,
  stock, prices, buy orders and matching all follow that; players without a town trade with nobody. The price
  history (1H / 1D / 1W / 1M change) stays realm-wide. The market's info icon shows who you trade with.

## 0.28.12 — Diplomacy menu
- The banner in the Town Management Menu opens **Diplomacy** (needs the tier perk `politics`): laid out like the
  residents menu, a banner per other Town - grey neutral, green peace, blue trade treaty, red war - with leader,
  residents, rank, time left and pending offers. Click = that town's menu (Ask for Peace, Ask for a Trade Treaty,
  Declare War); right-click a red banner = ask for a ceasefire.
- Relations reworked: Truce is now **Peace** (players of the two towns can't hurt each other). Peace and Trade
  Treaty must be accepted and last 30 days (`diplomacy.peace-days` / `trade-days`), no cooldown. War is declared
  at once, ends after 7 days or when the other side accepts a ceasefire; the declarer waits 3 days before
  declaring war on the same town again (`diplomacy.war`). **War is switched off for now** (`war.enabled: false`).
  Ending an agreement early ("neutral") is gone; `/dt town relation <town> <peace|trade|war|ceasefire>`.
- Agreements and wars end on time (checked every minute) and both towns are told.

## 0.28.11 — tweak
- Towns have their own Town Management Menu again (design 2026-12-12, config.yml `town-main-menu`, messages
  `gui.town-menu`): the village layout plus a piglin head (slot 30) that opens the townsfolk menu and a banner
  (slot 32) for Diplomacy - locked for now, until its upgrade exists. Villages keep their menu.

## 0.28.10 — tweak
- Each townsfolk's forge only works items of their trade (town-npcs.yml `forge`, a new key per NPC):
  Miner - pickaxes and shovels; Lumberjack - axes; Wizard - staffs; General - swords, bows, crossbows, tridents,
  maces; Armorer - armour. Others forge nothing. The forge's info sign says what the NPC works
  (messages.yml `town-npcs.<id>.forge-items`); other items get a "not my trade" message.

## 0.28.9 — the Flea Market
- The Exchange is now the **Flea Market**, so it no longer sounds like the Banker's Gold Exchange: menus, texts,
  `flea-market.yml` (was exchange.yml), `modules.flea-market`, config.yml `flea-market-gui` / `-purchase-gui` /
  `-stock-gui` / `-add-gui`, messages `flea-market.*` / `gui.flea-market.*`, code package `market/`.
  Old market data (`data/exchange-data.yml`) is renamed to `data/flea-market-data.yml` automatically.
- Buy orders for goods nobody sells: the Add Stock menu has two modes - **right-click anywhere** switches between
  Sell Offer (the default) and Buy Order (price per item, any amount up to max-buy-order-amount, money into escrow).
- Your Stock: the empty item frame can be clicked to write an item's name (for goods you don't carry);
  right-click the chosen item to pick another one. Your buy orders are listed with your offers (click = collect,
  shift-click = cancel and refund the escrow; filled orders glow).
- Removed leftovers: the unused exchange-confirm-gui, a duplicate sign-input block and the banker's old sell
  button in config.yml, two unused market texts.

## 0.28.8 — cleanup (code audit)
- The old chest market is removed (MarketService, `/dt market addchest|removechest|price|unprice|offers`,
  market.yml, its data file, menus, messages, `definitivetowns.market.sell`, `MarketPurchaseEvent`, the
  `market_chests` placeholder). `/dt market` and the Market admin NPC open the Exchange.
- Removed unused code: 7 unused methods (deliver-all for tier materials, NPC relocate, claimsOf, ...), unused
  imports, the market-only diplomacy check.
- messages.yml: about 200 lines of texts nothing used any more (legacy menus gui.treasury / cash / materials /
  founding / members / settings / tier, old hire / upgrade / money-reward lines).
- config.yml: unused keys removed (config-version, treasury / bank deposit and withdraw amounts, cash denominations,
  town-tiers-gui, gui.materials, the UPGRADES NPC name, mod-support integrations for market and quests).

## 0.28.7 — tweak
- The Town-only menus are gone for good (no switch): Town main menu, Town Upgrades, the Town NPC hiring menu and
  the orange accent panes, with their config.yml sections and messages. Towns use the Village menus.
- The Town upgrade tree is removed (`tier-upgrades.yml`, buying, its tier-up requirement, `UpgradePurchaseEvent`).
  What it unlocked is now a perk of the Town tier itself (`tiers.yml perks`): politics, buy-chunks,
  max-plot-size 3 (Kingdom 5), savings-dividend-percent 1, bounty-bonus 25. API: `upgradeEffect` -> `tierPerk`.
- Member, bank and treasury limits come from the tier only (townsfolk still raise the treasury limit).
- town-npcs.yml: the unused `slot`, `status-slot` and `services` keys are gone.
- New project rule (CLAUDE.md): no dead code - replaced things are removed completely.

## 0.28.6 — tweak
- Towns use the Village menus for now: the Village main menu layout, Village Upgrades (townsfolk, claim size) and
  the same blue accents everywhere (no orange). `config.yml town-gui.own-layout: true` brings the Town layouts back.
- Crop Growth is the Village's own upgrade: once a village becomes a Town it stops working, its icon says
  "Villages only" and it can't be bought. Townsfolk stay as they were.

## 0.28.5 — bugfix
- Village menu: the pane left of the minecart (slot 39) is blue.

## 0.28.4 — bugfix
- Village menu: the pane at the bottom left of the lectern (slot 30) is black, not blue. Changed bundled values now
  reach existing config files too, as long as the server still has the old value (ConfigManager migrations).

## 0.28.3 — tweak
- Hovering an item on the Exchange (and the item in the purchase menu) shows the asking price (highest buy order),
  the market price (lowest offer), the total stock and the price change over 1H / 1D / 1W / 1M real time
  (green ▲ / red ▼). The lowest offer price is recorded every time it changes (`exchange.yml price-history-days`).
  `/dt admin markettest` gives its items a made-up past so the changes show right away.

## 0.28.2 — Exchange: Your Stock and Add Stock menus
- Your Stock (design 2026-12-12, minecart on the Exchange, `config.yml exchange-stock-gui`): your offers oldest
  first; sold-out offers are enchanted and stay until their money is claimed. Item frame: click an item in your
  inventory, it appears in the frame, click it to put it on the market. Sign: on the market now, sold in total,
  money earned. Hopper: claims the money from sold items (shows what waits). Shift-click an offer to take it back.
- Add Stock (`exchange-add-gui`): the item on top, gold nugget = price per item, sign = amount (capped to what you
  carry), click the item block to put it on the market.
- Sellers' money now waits in their offers (escrow) until claimed with the hopper, instead of going straight into
  the wallet. Lifetime stats per seller are saved.

## 0.28.1 — Exchange: purchase menu and buy orders
- New purchase menu (design 2026-12-12, `config.yml exchange-purchase-gui`): the item on top with its offers;
  chest = buy 1, chest x64 = buy 64, ender chest = as many as fit, sign = type an amount (more than fits gives what
  fits). Instant buys never give more than fits in the inventory. Barrier = back.
- Buy orders: bell = set one up (enchanted while on / active), gold nugget = price per item, hopper = amount, green
  concrete = place it - price x amount goes into escrow from the wallet. It fills from cheaper sell offers right
  away (paying their price, the difference is refunded) and from new sell offers at or below the price (paying the
  order's price). While an order exists the green concrete is enchanted, shows filled x/y, what is ready and the
  escrow left, and gives the bought items (as many as fit). Bell on an active order cancels it and refunds the
  escrow left; a fully filled order turns the bell back to normal. Buyers and sellers get chat messages.
- Items with buy orders show on the Exchange even when nobody sells them ("Highest buy order" in the lore).
- Typed input (search, prices, amounts) uses a sign editor: a sign appears for a moment at your feet and is removed
  when you press Done (`config.yml sign-input`; falls back to chat without free air).

## 0.28.0 — the Exchange (stock market)
- New Banker menu (design 2026-12-12): chest minecart = the Exchange, hopper = Gold Exchange (the banker's gold
  buying). The ender pearl button is gone from the banker's menu (`banker-menu.move-button`); an ender pearl used
  on the NPC still picks it up.
- The Exchange (`exchange.yml`, `modules.exchange`, also `/dt market`): every item on the market sorted like NEI
  (vanilla first, then by mod, registry order) with its lowest price and stock. Arrow = previous page (barrier on
  page one: back to the banker), spectral arrow = next page, sign = search (typed in chat), minecart = your offers.
- Stock-market order book: sellers name a price per item, buyers always get the cheapest offers first and the price
  climbs to the next offer when one runs out. Buy 1 / 16 / 64 or a typed amount; the item shows its price levels.
  Sellers are paid into their wallet straight away, online or offline.
- Selling: click an item in your inventory in "Your Offers", type the price and amount in chat, confirm - the items
  go to the market. Shift-click an offer to take it back (unsold items return). Only plain goods that stack to 16+
  (wood, stone, crops, ores, mob drops) - no tools, weapons, armour or other single items (`allowed-items`).
- `/dt admin markettest` turns simulated offers on / off for testing (never saved).

## 0.27.4 — tweak
- Ruby gems look like tier 1 redstone, tier 2 enchanted redstone, tier 3 enchanted redstone block. Gems have
  `icon` (replaces `material`, so the new looks reach existing gems.yml files) and `glow` for the enchanted look.

## 0.27.3 — admin tool
- `/dt admin balance <player>` shows a player's wallet and personal account; `add`, `remove` and `set <amount>`
  change the wallet, or the personal account with `account` at the end
  (`/dt admin balance Steve add 500 account`). Remove never goes below 0. Works for offline players.
  Permission `definitivetowns.admin.economy` (part of `definitivetowns.admin`); every change is logged.

## 0.27.2 — tweak
- The gems' share in tooltips ("+(7.6-10.6)") is gold now; the total stays green. New message keys
  `item-tooltip.damage-with-gems / ranged-with-gems / armor-with-gems`, `staffs.damage-with-gems`.

## 0.27.1 — bugfix
- Clicking a gem in the forge took it from the inventory but never set it into the weapon (the first gem of an
  item failed). Gems now go into the socket first and leave the inventory only once they are set.
- Versioning rule clarified (VERSIONING.md): changes and extensions of existing features are +0.0.1; 0.27.0
  should have been 0.26.2.

## 0.27.0 — gem sockets per line, gems by item kind, armour at the forge
- Tooltips list one line per socket the rarity opens: "◇ - Empty Socket", or "❖ - <gem name>" with the ❖ in the
  gem's category colour (`messages.yml gems.socket-empty / socket-gem`).
- Gems only fit matching items (`gems.yml categories`): damage gems -> weapons, defence gems -> armour, utility gems
  -> tools, magic gems -> staffs.
- Armour can now be forged: each rarity step adds `armor-percent` armour (10 / 15 / 20 / 25%, compounding) and opens
  a gem socket. New defence gems: Chipped Amber +5%, Amber +10%, Flawless Amber +15% armour (green "+(x)" in the
  tooltip like damage gems).

## 0.26.1 — tweak
- Gem symbols: every gem shows as ❖ in its category's colour - red = damage, orange = defensive, grey = mining and
  utility, purple = magic (`gems.yml category`, `messages.yml gems.category-symbols`). The rubies are damage gems.

## 0.26.0 — forge redesign and gems
- New Forge menu (design 2026-12-12, `config.yml forge-gui`): click a weapon in your inventory and it moves into
  both item frames; click a frame (or close the menu) to get it back.
- Left: gems. One socket per rarity step (Uncommon 1 ... Legendary 4, `forge.yml gem-sockets`), opening from the
  bottom up - red pane = sealed, orange = open. Click a gem in your inventory to set it into the lowest free
  socket, click a set gem to take it out (`gems.yml removable`). The sign sums up the gems' bonuses.
- Right: ascension. The panes take the weapon's rarity colour (grey, green, light blue, magenta, orange; red when
  empty); the button raises the rarity and its tooltip shows the new stats, the price, "You have x/y Ascension
  Stars" and whether you can upgrade.
- Gems (`gems.yml`): Chipped Ruby +5%, Ruby +10%, Flawless Ruby +15% damage; their bonuses add up on top of the
  rarity. Tooltips: damage turns green with the gems' share, "16.5 - 27.5 +(1.5-2.5)", and a "Gems: ◆ ◇ ◇" line.
  Gems and Ascension Stars can't be placed, crafted with or used on creatures.
- `drops.yml` can drop gems (`item: gem:<id>`); `/dt admin gem <id> [amount] [player]`.

## 0.25.1 — tweak
- The Ascension Star drop moved to `drops.yml` (`any: {item: ascension-star, chance: 0.5, levelled-only: true}`),
  where every mob drop lives; `forge.yml` no longer has a drop chance. New entry option `levelled-only`.
- `drops.yml` now gets new shipped entries added to existing files on its own (set chance: 0 to turn one off).

## 0.25.0 — the forge: rarity upgrades and Ascension Stars
- The anvil in a Miner's / Lumberjack's menu opens the Forge: the held weapon (or click one in your inventory),
  the price, and a preview one rarity higher. Common -> Uncommon -> Rare -> Epic -> Legendary adds +10% / +15% /
  +20% / +25% damage, each on top of the last (wooden sword 15-25 -> 16.5-27.5 -> 19-31.6 -> 22.8-37.9 -> 28.5-47.4).
  Strength and class bonuses apply on top. Works for swords, axes, tools, bows, crossbows, tridents, maces and staffs.
- Costs (`forge.yml`): 250 / 500 / 1,500 / 5,000 money and 1 / 3 / 5 / 10 Ascension Stars.
- Ascension Star: a nether star with its own lore, 0.5% chance to drop from levelled mobs killed by a player. It
  can't be used in any crafting recipe (no beacons). `drops.yml` can also drop it (`item: ascension-star`).
- Tooltips show the upgraded damage and the rarity; staffs change their name colour too.
- `/dt admin stars [amount] [player]` gives Ascension Stars for testing.

## 0.24.1 — tweak
- The Banker only buys gold, for more than a Miner at its highest tier pays (Miner gold ingot 3 +25% = 3.75):
  gold nugget 0.45, raw gold 3, gold ingot 4, raw gold block 27, gold block 36. `npc-shop.yml` now uses
  `buy-lists` (replaces `shops`), so the new prices reach servers that already have the file.

## 0.24.0 — selling to townsfolk
- A hopper under the quest book in the Miner's, Lumberjack's and Banker's menus opens their sell menu: every item
  in your bags that NPC buys, with the amount, the price each and the total.
- Clicking an item opens the confirmation: red concrete = back, the item in the middle, green concrete = sell one
  stack; common goods (cobblestone, stone, logs, planks...) also get a hopper below the item to sell all of them.
- Low prices on purpose (`npc-shop.yml`): cobblestone 0.10, stone 0.15, logs 0.25, coal 0.75, iron ingot 2, gold
  ingot 3, emerald 8, diamond 20... The Miner buys stone and ores, the Lumberjack logs, planks and saplings, the
  Banker gold, emeralds and diamonds. The NPC's sell-bonus-percent by tier (0-25%) is added. Only plain items.

## 0.23.3 — tweak
- Founding a Village costs 1,000 money (was 5,000), besides the logs, cobblestone and bread
  (`config.yml town-founding.village-cost`, replaces `village-requirements`).
- Miner, Lumberjack and Banker cost 250 each in the Village NPC menu (was 5,000)
  (`config.yml village-npc-menu.townsfolk`, replaces `npcs`).

## 0.23.2 — tweak
- Strength gives +10% attack damage and Intelligence +10% spell power per point (was 1.5%), new keys
  `levels.yml stats.strength.attack-damage-percent` / `stats.intelligence.spell-damage-percent`.
- The Stats menu descriptions now show the numbers from levels.yml (`messages.yml gui.stats-menu.about-<stat>`).

## 0.23.1 — tweak
- Bosses are rare now: 0.03% per spawn (was 0.3%) and after one appears no other Boss can appear within 512 blocks
  for 30 minutes. Elites keep 3% but at most one per 64 blocks every 3 minutes. Settings: `mobs.yml rank-limits`.

## 0.23.0 — kill rewards, Elite / Boss notices, custom drops
- Every kill of a levelled mob shows one chat line with the mob, the XP and the coins received
  (`messages.yml mobs.kill-reward`, own lines for Elites and Bosses).
- Coins per kill (`mobs.yml kill-rewards.coins`), rising evenly with the mob's level from level 1 to 100: regular
  1-20, Elite 20-50, Boss 250-1,000. Town Better Bounties still adds its bonus.
- When an Elite or a Boss spawns, players nearby (64 / 128 blocks) are told something strong is around - no
  coordinates, they have to find it (`mobs.yml rank-announcements`, Elite notices at most once a minute).
- Custom drops foundation (`drops.yml`, `modules.mob-drops`): tables per mob type or "any", each entry with an item
  (material, custom:<id> or staff:<id>), amount, chance, level limits and ranks; vanilla drops can be kept or
  replaced. Ships empty - the drops come later.

## 0.22.3 — tweak
- A little variety in mob levels: each mob spawns at the level of its distance or one level lower / higher (where
  level 15 belongs: 14, 15 or 16). `mobs.yml level-by-distance.spread` (0 = always exact). Level 1 never goes lower.

## 0.22.2 — tweak
- Mob levels are no longer random: the level depends only on the distance from 0,0 (`mobs.yml level-by-distance`).
  Level 1 within 350 blocks, then +1 every 100 blocks: level 8 at 1,000, 18 at 2,000, 28-33 at 3,000-3,500 (the
  wall), 100 from 10,150. The old random zones stay available with `level-by-distance.enabled: false`.

## 0.22.1 — tweak
- Smoother mob curve, the wall moved from level 15-20 to level 30-35. Mob HP and damage now follow "level:
  multiplier" points (`mobs.yml hp-levels`, `combat.yml mob-damage-levels`), added to existing files on their own.
- Zombie HP: level 3 109 (was 139), 10 150 (339), 20 260 (829), 30 550 (1,598), 35 900, 50 2,200, 100 unchanged.
  Zombie damage: level 10 21 (was 33), 20 32 (59), 30 54, 35 78, 100 unchanged.
- With matching gear a same-level mob takes about 4-6 hits up to level 20, 8 at 25, 11 at 30 and 17 at 35.

## 0.22.0 — staffs
- Staffs (`staffs.yml`, `modules.magic`): a stick with flint, an iron nugget, a gold nugget, an emerald, a diamond
  or a netherite ingot on top (any crafting grid). Damage 15% below the matching sword: flint 13-21, iron 21-30,
  gold 22-31, emerald 24-34, diamond 26-36, netherite 30-43.
- Right-click shoots a bolt of coloured particles (grey, silver, gold, green, aqua, dark purple) that flies 24 blocks
  and hits the first creature: the roll x spell power (Intelligence, Wizard / Paladin), armour blocks it like a
  physical hit; knockback and the hit flash are vanilla. Holding right-click keeps casting at 1.25 casts per second
  (`attacks-per-second` per staff). Right-clicking a usable block uses the block (sneak to cast anyway).
- Hitting a mob with the staff itself deals fist damage (4-6). Staffs don't stack and have an RPG tooltip (COMMON).

## 0.21.11 — tweak
- `/dt admin resetclass [player]` (permission `definitivetowns.admin.level`): the player is an Adept again with
  every class point back, and can choose a class anew (yourself when no player is given).

## 0.21.10 — bugfix
- Hits sometimes didn't land on burning mobs: every burn tick gave the mob vanilla invulnerability frames, during
  which a hit only counts if it is stronger than the last damage. Burning, poison, wither and freezing no longer
  give invulnerability frames, so they never swallow a player's hit.

## 0.21.9 — tweak
- RPG tooltips for vanilla weapons and armour (`messages.yml item-tooltip`): kind ("One-handed Sword", "Battle Axe",
  "Chestplate"...), damage range, attack speed (Quick / Steady / Heavy), armour, a short flavour line per material
  and the rarity - vanilla items are always COMMON (Uncommon, Rare, Epic and Legendary are ready for our own
  items). Items already updated by 0.21.5 get the new tooltip on their own.

## 0.21.8 — tweak
- Removed the clean-up of modded mobs leveled by older versions (not needed; Cobblemon keeps its own levels).

## 0.21.7 — tweak
- Damage numbers come out of a mob whenever it loses or gains HP, from any source - hits, fire, lava, poison,
  falling - and healing shows in green ("+12"). Over players only with `config.yml damage-indicators.players`.

## 0.21.6 — bugfix
- Errors in the console when chunks loaded (e.g. after respawning): cleaning up Pokemon that an older version had
  leveled tried to remove their name, which Cobblemon doesn't accept. The "[Lv.X] ..." nickname is now cleared
  through Cobblemon itself; if a mod still refuses, the name is left and nothing breaks.

## 0.21.5 — bugfix
- Our damage didn't apply on the Arclight server (a level 100 zombie died in 3 netherite hits): the server ignores
  the damage written into the hit event and applies vanilla's. HP no longer depends on it: a hit that must not kill
  can't kill, a hit that empties our HP always kills, and one tick later the hearts show exactly the HP left.
- Mobs from mods (Pokemon...) keep their own health (no custom HP).
- Scaled mobs show their HP behind the name, always visible: "[Lv.100] Zombie ❤ 17.7k/17.7k" (`mobs.yml name-tag
  show-health / health`).
- Floating damage numbers when a player hits something ("-45", criticals "-67!" in gold; `config.yml
  damage-indicators`).
- Vanilla weapons and armour show our numbers in their lore - "Damage: 35-50", "Ranged damage: 25-40",
  "Armour: 45" - and hide vanilla's attribute lines (`config.yml item-lore`, `messages.yml item-lore`).

## 0.21.4 — bugfix
- Mobs from mods (Cobblemon and others) got levels. Only vanilla Minecraft mobs are leveled now (`mobs.yml
  scale-modded-mobs: false`); modded mobs leveled before lose their level, rank, HP, size and glow when their chunk
  loads. `mod-support.integrations.mob-scaling` is no longer used.

## 0.21.3 — tweak
- `/dt admin mob spawn <type> <level> [normal|elite|boss]` (permission `definitivetowns.admin.mob`) spawns a mob with
  that level and rank where you look. Spawn eggs and /summon still give plain, unscaled mobs (`mobs.yml
  ignored-spawn-reasons`).
- `/dt admin mob info`: level, rank, HP, melee damage before armour and armour of the mob you look at, and how much
  of its damage your armour stops.

## 0.21.2 — tweak
- Elites are 25% bigger and give off orange sparks (WAX_ON); Bosses are 50-150% bigger (random), glow through walls
  and burn with blue soul flames. Size, glow and particles per rank in `mobs.yml ranks` (scale-min / scale-max,
  glowing, particle, particle-count). Saved Elites / Bosses get their particles back when their chunk loads.

## 0.21.1 — tweak
- Steeper wall around mob level 15-20: mob HP 100 x (1 + 0.07 x (level - 1))^2.5 (level 10: 339, 20: 829, 50: 4,131),
  mob damage vanilla x 5 x (1 + 0.06 x (level - 1))^1.8 (zombie level 20: 59), defence K = 100 + 8 per attacker level.
  With a diamond sword, diamond armour and every point in Strength a level 20 zombie takes ~18 hits and kills you
  in ~7. New keys (`mobs.yml hp-curve`, `combat.yml mob-damage-curve`, `defense.k-per-level`) so the new values
  reach existing files.

## 0.21.0 — mobs and damage
- Mob levels by distance (`mobs.yml level-zones`): 1-10 within 1,000 blocks of the centre, then every 250 blocks the
  lowest level +2 and the highest +3 (1,250: 3-13, 3,500: 21-40, 8,500: 61-100), max 100.
- Elites (3%, x3 HP, x1.5 damage, x5 XP) and Bosses (0.3%, x10 HP, x2.5 damage, x25 XP) with a visible name;
  `ranks.chance-multiplier` scales both chances.
- Mob HP: 100 x (vanilla max health / 20) x (1 + 0.05 x (level - 1))^2 - a level 1 zombie has 100, level 50 1,190,
  level 100 3,540.
- Mob XP: 8 + 0.5 x level^1.5 (level 1: 8.5, 50: 185, 100: 508), +10% per level the mob is above you (max +100%),
  -10% per level below (min 10%), x rank. About 165 hours of same-level kills from 1 to 100.
- Vanilla damage is replaced (`combat.yml`): weapons roll min-max (wooden sword 15-25 ... netherite 35-50, axes
  28-40 ... 45-60, bow 25-40, crossbow 30-45, trident 40-55, fist 4-6), with vanilla attack charge, criticals (x1.5)
  and sweeps; Strength / class bonuses on top; enchantments add nothing. Mobs hit for vanilla x 5 x level scaling
  (zombie 15 at level 1, ~76 at level 50). Falling, fire, drowning... take the vanilla share of max HP.
- Hyperbolic defence: damage x (1 - D / (D + K)), D = armour points per worn piece (iron set 75, diamond 100,
  netherite 120), K = 100 + 5 per attacker level. Shields block fully, Resistance -20% per level.
  Knockback, the hit flash, sounds and death stay vanilla.

## 0.20.0 — classes and the new Stats menu
- 1 stat point per level (`levels.yml stat-points-per-level`). Every player's points are re-synced to their level;
  if more were spent than the level allows (the old 3 per level), the stats are reset and the points given back.
- Stats menu redesigned (`config.yml stats-menu`): player head with every current stat (gear and class
  included), sword = Strength, feather = Agility, book = Intelligence, red splash potion = Health Regen, water
  splash bottle = Mana Regen, armor stand = choose a class (the class icon once chosen).
- Classes (`classes.yml`, chosen once from level 10 in the class menu `class-select-menu`; "You are now X" title):
  Gatherer (+25% speed, +25% luck, +50% mining speed), Warrior (+35% HP, +75% attack, +50% armour), Paladin
  (+100% health and mana regen, +50 HP, +25% spell power), Huntsman (+50% speed, +15% dodge, +50% bow damage,
  -25% bow reload), Wizard (+50% spell power, +100% mana pool, +25% mana regen), Necromancer (+75% summon
  power, +100% mana pool, +75% mana regen). Luck and summon power are stored for later content. 1 class point at
  level 10 and 1 per level after (for class upgrades, coming later).
- Chat: `[Lv.12] [Warrior]` in front of every message (`[Adept]` without a class; `messages.yml chat.prefix`).
- Level, class and HP float above every player's head (`config.yml nameplates`, `messages.yml nameplate.text`).
- PlaceholderAPI: `%dtowns_class%`, `%dtowns_class_id%`, `%dtowns_class_points%`.

## 0.19.0 — player stats
- Players start with 100 HP (`config.yml health.player-base-hp`). Hearts always stay at 10 and show the share of
  HP left; Strength no longer adds heart containers.
- Stats per point (`levels.yml stats`, new keys): Strength +10 HP and +1.5% attack damage; Intelligence +10 mana
  and +1.5% spell power; Agility +1% movement speed (cap 100%) and +0.25% dodge; Health Regen +0.25 HP/s; Mana
  Regen +0.5 mana/s. Old keys (health-per-point, damage-per-point, mana-per-point, ...) are no longer read.
- Health regen from stats now heals custom HP directly (0.25 HP/s per point, not x5).

## 0.18.2 — tweak
- Level curve: XP to the next level = 25 x (level^2 + 3 x level) (`levels.yml xp-curve`), so 1 -> 2 costs 100,
  2 -> 3 250, 50 -> 51 66,250, 99 -> 100 252,450; 8,580,000 XP from level 1 to the max level 100.
  `xp-formula` is gone.

## 0.18.1 — tweak
- Modded crops are no longer found automatically on every start. `/dt admin crops scan` finds every modded block
  with an age that isn't timed yet, adds it to `crops.yml modded.times` with `modded.default-minutes` (25) and
  lists it in chat; edit the times there and `/dt reload`. `modded.scan` is gone.

## 0.18.0 — timed crops
- Crops grow on a fixed timer instead of vanilla random ticks (`modules.timed-crops`, new file `crops.yml`):
  wheat, carrots, potatoes, beetroot, torchflower, melon / pumpkin stems and cocoa 20 min, nether wart 30 min,
  sweet berries 15 min from planted to fully grown, every stage an equal share; sugar cane a new block every
  6 min (3 high), cactus 8 min (3 high), bamboo 2 min (16 high). Vanilla's random growth of these is cancelled;
  bone meal, berry picking and villager farming still work.
- Modded crops: on start every modded block with an age is found and gets 25 minutes
  (`modded.default-minutes`, own times in `modded.times`, `exclude` to leave one vanilla).
- Crops keep growing while their chunk is unloaded and catch up when it loads. Light (9+, block or sky, any time
  of day) is still needed where vanilla needs it; dry farmland grows at half speed. `speed-multiplier` speeds
  everything up for testing (/gamerule randomTickSpeed no longer affects these crops; /tick rate does).
- Crop Growth (village upgrade) now makes timed crops exactly faster: -50% time = ripe in half the time.
- Crop inspector shows the exact share grown and time left of timed crops (and the next block of sugar cane,
  cactus, bamboo); `/dt admin crops stats` lists timed crops with their full-grow time.
- Crops are tracked from planting (or the first time vanilla tries to grow an older crop) in `data/crops.yml`.

## 0.17.1 — bugfix
- Crop inspector blinked: the HP / mana / level action bar overwrote it every second. That bar now pauses while the
  inspector is on and comes back when it is turned off.

## 0.17.0 — crop inspector
- `/dt admin crops` (permission `definitivetowns.admin.crops`, default op) toggles the crop inspector: look at a
  crop and the action bar shows its stage, a smooth percentage, the time left until ripe and the Crop Growth bonus
  on that land. The part of the current stage and the time left come from the measured average time per stage
  of that crop at that bonus (game time: 20 ticks = 1 s, so /tick rate changes it).
- `/dt admin crops stats`: per crop and bonus level - vanilla growth steps, bonus steps from Crop Growth (with the
  % extra; -20% time should give about +25%) and the average time per stage. `/dt admin crops reset` clears them.

## 0.16.0 — Crop Growth for more plants
- Crop Growth now also speeds up (only on the village's own land, by the same percent):
  - stacking plants (`crop-growth-stacking`): sugar cane (3 high), cactus (3), bamboo (16) get extra blocks on top;
    a cactus never grows next to a block it would break on;
  - spreading plants (`crop-growth-spreading`): brown and red mushrooms spread more often, with the vanilla rules
    (dark spot they can stand on, at most 5 in a 9x3x9 area) and never off the village's land;
  - modded crops that ripen by age: `crop-growth-blocks` takes namespaced keys and "namespace:*" for a whole mod
    (`cobblemon:*` and `farmersdelight:*` are listed by default); `crop-growth-exclude` keeps blocks out.
- Kelp, vines, chorus flowers and pitcher crops are always left alone.

## 0.15.6 — bugfix
- Crop Growth stopped some plants for good: it raised the "age" of every growing block, but for kelp, cave /
  weeping / twisting vines and chorus flowers age is how much longer they may grow, and two-block (pitcher) and
  modded crops could get stuck. It now only speeds up crops whose age is their ripeness, listed in
  `village-upgrades.yml crop-growth-blocks` (wheat, carrots, potatoes, beetroots, nether wart, cocoa, sweet
  berries, melon / pumpkin stems, torchflower). Plants already stopped have to be broken and replanted.

## 0.15.5 — bugfix
- Upgrade menus: the top icon always explains the menu in the RPG style - what the upgrade does (Crop Growth,
  Claim Size, Banker, Miner, Lumberjack), the current step / tier, and the next step / tier with its price and
  what it gives, or "Fully mastered / trained" at the end.

## 0.15.4 — bugfix
- Crop Growth / Claim Size menus: the smithing template is gone and all five steps are panes in the middle
  (`npc-upgrade-menu.path-bar`, slots 11-15), red until bought, then green; click the next one to buy. The icon on
  top only shows the progress (enchanted at the last step) and no longer buys anything.

## 0.15.3 — bugfix
- Village NPC menu: a bought Miner / Lumberjack showed the wooden tool from the menu layout at every tier and was
  enchanted as soon as it was bought. It now shows its tier's tool (wood, stone, iron, diamond, netherite) and is
  enchanted only at its last tier. Unbought NPCs keep the layout's icon.

## 0.15.2 — bugfix
- Banker / Miner / Lumberjack upgrades showed no tiers to buy on servers that kept an older `town-npcs.yml`
  (no upgrade prices, quests or effects there). `town-npcs.yml` and `village-upgrades.yml` now take every
  missing value from the plugin's own copy, like config.yml, so no file has to be deleted. A warning is logged
  for an NPC without upgrade prices.
- Upgrade menus: clicking a red pane that can't be bought yet now says why (buy the step / tier before first,
  unlock the first step with the icon on top, or the settlement must grow) instead of doing nothing.

## 0.15.1 — bugfix
- Town NPCs showed the default Steve skin: Easy NPC resets a freshly summoned NPC to its default variant when it
  finishes spawning, wiping the look passed to /summon. The look (town-npcs.yml variant / skin) is now merged
  into the NPC again a moment after it spawns, and every time its chunk loads - so NPCs that are already placed
  get their look back without being moved, and a changed look shows after a restart.

## 0.15.0 — Townsfolk quests
- Quests menu (book in the Banker / Classes menu, `config.yml quest-menu`): 30 quests per NPC, ten per page,
  done in order from top left to bottom right. Book and quill = not taken (click to accept), enchanted book =
  active (click to turn in once done, shift + right click to abandon), book = completed. Arrows switch pages;
  the left arrow on the first page goes back to the NPC's menu.
- `npc-quests.yml` (new file): 30 quests each for the Banker, Miner and Lumberjack (collecting, mining,
  chopping, crafting and hunting, rising rewards). Every turned-in quest counts for the town towards the NPC's
  upgrades.
- Only one quest can be active at a time ("You can't have more than one quest active"); `quests.yml
  settings.max-active` is gone.
- PlaceholderAPI: `%dtowns_quest_name%`, `%dtowns_quest_progress%`, `%dtowns_quest_target%` (active quest,
  "No active quest" when none), and `%dtowns_quest_<id>_name|status|progress|target%` for one quest (e.g.
  `%dtowns_quest_miner_01_progress%`). API: `activeQuestName`, `activeQuestProgress`, `activeQuestTarget`.

## 0.14.0 — Classes menu
- Classes menu (right-click a Miner, Lumberjack or another class NPC; `config.yml class-menu`): the NPC's tool on
  top (material follows its tier, enchanted at the last one) with tier and health, anvil = tool upgrades of the
  class (menu comes later), smithing template = the NPC upgrade menu (the same one the Village NPC menu opens),
  book = quests (later), ender pearl = the leader and assistants take the NPC back as its egg.

## 0.13.1 — bugfix
- Crop Growth and Claim Size menus use the NPC upgrade menu layout: the wheat / grass block icon on top buys the
  first step, the smithing template shows step x/5 and the current bonus, the four panes are steps 2-5 (red until
  bought, then green). The stand-in `village-path-menu` layout is gone.
- Crop Growth now cuts the time crops need to grow fully by its percent (-10% ... -50%), only on the village's
  own land.
- Upgrade menu icons (NPC tools, wheat, grass block) are enchanted at the last tier.

## 0.13.0 — Village upgrade tree
- Village upgrade paths (`village-upgrades.yml`, new file), each bought step by step:
  Crop Growth +10% ($5k), +15% ($7k), +20% ($15k), +30% ($25k), +50% ($50k) - crops on the settlement's land
  get that chance per growth step to grow one stage further; Claim Size 5x5 ($10k), 7x7 ($10k), 9x9 ($15k),
  10x10 ($25k), 11x11 ($50k) - the land is claimed when bought (a blocked area costs nothing).
- Wheat / grass block in Village Upgrades open these paths (stand-in layout `village-path-menu` until the
  design arrives): one pane per step, red until bought, then green; click the next one to buy.
- Townsfolk tiers follow the tree (`town-npcs.yml`): Banker tier 2-5 cost $10k/$15k/$20k/$30k and need 5/10/15/15
  banker quests, raising the town treasury limit to $15k/$20k/$30k/$50k. Miner and Lumberjack tier 2-5 cost
  $10k/$15k/$25k/$50k and need 5/10/15/25 of their quests, for +5%/+10%/+15%/+25% sell price (NPC trading
  comes later). The upgrade panes show the quest progress and what each tier gives.
- Quest tracking: a turned-in quest whose `group` is a townsfolk id (`banker`, `miner`, `lumberjack`, ...)
  counts for the player's town. Cheat mode skips the quest requirement.
- Servers: delete `town-npcs.yml` to get the new prices, quests and effects (`village-upgrades.yml` is created).

## 0.12.1 — bugfix
- The Banker's item in the NPC upgrade menu is always a gold block (no tier materials).
  Servers: delete `town-npcs.yml` (or set the banker's `upgrade-icons: [GOLD_BLOCK]`).

## 0.12.0 — NPC upgrade menu
- NPC upgrade menu (single chest, `config.yml npc-upgrade-menu`): opened from the Banker's smithing template
  or by clicking a placed NPC in the Village NPC menu. Top: the NPC's tool, whose material follows its tier
  (wood, stone, iron, diamond, netherite; banker: copper, iron, gold, diamond, netherite block). Smithing
  template: tier x/y and health. Four panes = tiers 2-5: red until bought, then green; clicking the next red
  pane buys it (managers only, paid treasury first, then personal account, then wallet; cheat mode is free).
- `town-npcs.yml`: `upgrade-prices` (default $10k, $25k, $50k, $100k) and `upgrade-icons` for the Banker,
  Miner and Lumberjack; Miner and Lumberjack reach tier 5 in a Village too. Tier bonuses come later.
- Servers: delete `town-npcs.yml` to get the upgrade prices and icons.

## 0.11.1 — bugfix
- Banker menu ender pearl: the leader and assistants take the banker back as its egg (it keeps its tier) to place
  it elsewhere on their land; other players are told they can't move it.

## 0.11.0 — Village townsfolk, Banker, custom health
- Village NPC menu (piglin head in Village Upgrades, single chest, `config.yml village-npc-menu`): Miner
  (wooden pickaxe), Lumberjack (wooden axe), Banker (gold block), $5,000 each. Clicking buys the NPC (managers
  only) and gives the buyer its egg; the egg is placed on the village's land. A bought but unplaced NPC gives a
  replacement egg.
- Upgrade payments stack: the town treasury pays first, then the buyer's personal account, then their wallet.
  If all three together fall short, nothing is taken and chat says how much is missing. Used by village NPCs,
  Town upgrades, Town NPC hiring and bought chunks.
- Banker menu (right-click the Banker, `banker-menu`): sign with the banker's tier and HP, gold block = the
  treasury, smithing template = banker upgrades (later), book = quests (later), ender pearl = move the banker
  to where you stand.
- Townsfolk tiers: an NPC starts at tier 1; `town-npcs.yml health` gives HP per tier (Banker 100k, 125k, 150k,
  250k, 500k) and `max-tier` caps it per settlement tier (Village: 5). NPCs can't be hurt yet.
- Custom health (`modules.custom-health`, `config.yml health`): the plugin keeps every player's and mob's HP
  itself; vanilla hearts only show the share left. Max HP, damage and healing are vanilla values x 5 by default
  (a player has 100 HP). The action bar shows the custom HP; health regen from stats heals custom HP.
- Servers: delete `town-npcs.yml` to get the Banker's health tiers.

## 0.10.1 — bugfix
- Residents menu: head slots without a player stay empty instead of showing black panes.

## 0.10.0 — new Village menus, upgrade rework begins
- Village Management Menu redesigned (`config.yml village-main-menu`): lectern = information + settings,
  player head = members, smithing template = tier up (Town Founding), hopper minecart = Village Upgrades.
  The treasury button is no longer in the village menu (`/dt bank` still opens it).
- Village Upgrades menu is now a single chest (`village-upgrades-menu`): piglin head = Townsfolk, grass block
  = Claim Size, wheat = Crop Growth Speed. Their own menus come later.
- Removed the six old Village upgrades (Expand Land, Above the Limits, Unlock Safety, Big Village, Printing
  Money, Final Expansion). Printing Money (the leader's daily treasury dividend) is gone; Personal Investment
  (Town) still pays. A Village no longer needs upgrades before Town Founding.
- Protection laws in the settings menu are always unlocked.
- A Village holds only its leader (`tiers.yml` tier 1 `member-slots: 0`).
- Removed the old upgrade tree: `upgrades.yml`, `/dt upgrades`, the UPGRADES NPC type (saved ones become
  town-menu NPCs) and its effects (treasury interest, extra market chests, market tax reduction, extra
  personal claims).
- Town (tier 2) menus and upgrades are unchanged.
- Servers: delete `tiers.yml` and `tier-upgrades.yml` to get the new versions.

## 0.9.0 — Town NPCs
- NPC's GUI (piglin head in the Town Management Menu, needs "Hall of Townsfolk"): seven townsfolk
  (`town-npcs.yml`) - Mordecai the Banker, Steve the Real Estate Manager, Jerry the Miner, John the
  Lumberjack, Xardas the Wizard, General Gerard, Sara the Armorer. Hired for $50,000 each from the town
  treasury where the manager stands (town land), moved with a click; red / green status panes; back arrow.
- Town NPCs are Easy NPC humanoids with their own built-in look (variant), or a player-name / URL skin set in
  `town-npcs.yml`. Only residents with land (and managers) can use them; their service menus (item upgrades,
  quests, buying items) come later (`services` reserved per NPC). Disbanding removes them.
- Cheat mode also hires town NPCs for free.

## 0.8.1 — bugfix
- Protection laws didn't appear in the settings menu (so "Unlock Safety" seemed to do nothing) on servers
  whose config.yml came from an older version: Bukkit ignores the bundled defaults when a setting is read
  with a fallback, and the law slots fell back to "none". Missing settings are now filled from the bundled
  defaults when the config loads (in memory; the server's file is not rewritten). This also covers every other
  setting added in newer versions.
- The law buttons always show; before "Unlock Safety" is bought, clicking one says the upgrade is not purchased.
- Upgrades and bought chunks are paid from the town treasury only (never a wallet or personal account);
  `tier-upgrades.yml pay-from` was removed.

## 0.8.0 — admin cheat mode
- `/dt admin cheat` (permission `definitivetowns.admin.cheat`, default op) toggles cheat mode for the admin
  who runs it: village founding finishes without materials, village / town upgrades are free and ignore
  order and rank, Town Founding (tier-up) skips materials, treasury money, residents and the upgrade rule
  and costs nothing. Not saved: a restart turns it off. Turning it on / off is logged.

## 0.7.0 — Village & Town GUIs, upgrades, plots, politics
**Update note:** delete `messages.yml`, `items.yml`, `quests.yml`, `upgrades.yml` and `tiers.yml` from
`plugins/DefinitiveTowns/` once, so the new texts and Town rules load.

- **All GUIs redesigned** from the design screenshots (nether-star corners, blue accents for Villages,
  orange for Towns), every slot / material / custom-model-data configurable:
  - Village founding: 512 logs (any type), 512 cobblestone, 128 bread, $5,000; 5 panes per row turn green
    per 20%; hopper left = everything, right = 64 items / $1,000; red dye turns green dye, click = found.
  - Village / Town Management Menu (sign, lectern info, invitations, upgrades, treasury, founding, NPC's).
  - Treasury: personal account (left) + town treasury (right), $100 / $1,000 / $10,000, amount typed in
    chat, max; left deposit, right withdraw, shift-right withdraw as a "$x Bill"; 25% bars.
  - Members: residents / travellers (lectern), player heads with level, stats, purse, village; kick / leave
    after typing `confirm`; invitations with [Accept] / [Decline].
  - Settings: the 7 protection laws, rename (chat), disband after typing `confirm`.
  - Village Upgrades (6, in order), Town Founding (1,024 stone bricks, 64 gold blocks, 128 obsidian,
    $25,000 in the treasury), Town Upgrades (8, in order).
- **Village upgrades:** 5x5 / 9x9 / 11x11 land, $100K account / $25K treasury, protection settings unlock,
  daily 5% treasury dividend for the leader ([COLLECT] in chat).
- **Town:** $250K accounts, $100K treasury, 10 players. Upgrades: Hall of Townsfolk (NPC's menu), Real
  Estate (plots up to 3x3), 15x15 land, Politics, Personal Investment (1% daily savings dividend), Better
  Bounties (+25% mob money), Looks Crowded (15 players), Unlimited Chunks (Surveyor's Rod `/dt chunkwand`:
  basket, distance pricing, particle borders, [BUY] / [CLEAR]).
- **Plots** (`/dt plot`): managers sell plots of town land, residents must buy one within 7 days of joining
  or are removed; without land no town NPCs. Plot owners build on their plot only.
- **Politics** (`/dt town relation`): truce / trade / war offers with [Accept] / [Decline]; truce and trade
  partners see each other's market (direct partners only); war shows red on JourneyMap.
- **Rules:** at most 3 managers per settlement; dying loses 50% of the wallet (`death-penalty`); disbanding
  refunds every personal account ([COLLECT] for offline members).
- **Requirements** accept item tags (`#minecraft:logs_that_burn`) and money.
- **All texts rewritten in an RPG style.**

## 0.6.3 — bugfix
- Town Manager menu matches the design: black glass-pane outline along the edges between the orange
  corners (`town-menu.border`), grey glass panes inside (`town-menu.filler`). 0.6.2 wrongly made all of it black.

## 0.6.2 — bugfix
- Town Manager menu background is black glass panes, as in the design (was grey). New setting
  `town-menu.filler`; other menus still use `gui.filler`.

## 0.6.1 — bugfix
- Town information sign showed "Members: 1/$10,000.00" and raw `%mayor%`, `%role%`, `%claims%` on servers
  whose messages.yml was created before 0.2.0: the sign reused the old `gui.town.info-lore` key with new
  placeholders. It now uses its own key `gui.town.sign-lore` (adds the claim count), and the old placeholder
  names are still filled in for customised copies.

## 0.6.0 — Easy NPC
- Definitive Towns NPCs (Town Manager, Banker, ...) are now Easy NPC entities by default
  (`npcs.entity-type: "easy_npc:humanoid"`). Modded NPC entities are spawned with `/summon`; without Easy NPC
  the plugin falls back to villagers and logs which Easy NPC types exist. Existing NPCs are converted to the
  configured entity type when their chunk loads.
- `/dt npc clearforeign` also removes Easy NPC entities that are not ours (`npcs.foreign-cleanup.npc-mods`).
- NPCs carry the scoreboard tag `definitivetowns_npc`; mob scaling and the cleanup always skip it.

## 0.5.0 — clear other plugins' NPCs
- `/dt npc clearforeign [radius] [confirm]` (permission `definitivetowns.admin.npc`): finds villager /
  wandering-trader NPCs created by other plugins in loaded chunks (whole server, or a radius around you).
  Without `confirm` it only lists them. Detection is configurable in `npcs.foreign-cleanup`: no AI,
  invulnerable or Citizens "NPC" metadata by default; Definitive Towns NPCs and normal (even renamed)
  villagers are never touched.

## 0.4.0 — JourneyMap claim borders
- New client addon `journeymap-addon/` (NeoForge 1.21.1, JourneyMap 6.0.0+, addon version 1.0.0): draws
  claim borders on JourneyMap. Green = your town + your claims, blue = other members' claims in your town,
  grey = everything else (all grey when you own no claim). Yellow (kingdom towns) and red (enemies) are
  supported by the addon and protocol but nothing produces them yet.
- Server protocol v2 (`docs/JOURNEYMAP.md`): one area per relation, colours from `journeymap.colors`
  (replaces `own-town-color` / `other-town-color`). Updates go out on join, world change, channel register,
  claim and membership changes.

## 0.3.1 — bugfix
- Experience orbs are disabled (`levels.yml vanilla-xp.spawn-orbs: false`): no orb spawns from any source.
  The XP they would carry goes straight to the player (mob kills, ores, furnaces, fishing, breeding,
  bottles o' enchanting) at `orb-rate`. Villager trades give no XP while orbs are off.

## 0.3.0 — player level replaces vanilla XP
- Every vanilla XP source now gives plugin XP (`levels.yml vanilla-xp.mode: CONVERT`):
  - experience orbs (mob kills, ores, smelting, breeding, fishing, bottles o' enchanting, trading) at
    `orb-rate` (100%);
  - XP given directly by mods, other plugins or `/xp` (e.g. the Cobblemon battle-XP addon) at `other-rate`
    (5%). It is detected by watching the XP bar every `watch-interval-ticks`.
- The XP bar always shows the plugin level; it is restored after respawn, world and game-mode changes.
- Enchanting tables and anvils are allowed again and never reduce the plugin level (they spend the levels
  shown on the bar, which is put back right after). `block-enchanting-table` now defaults to false.
- Player deaths drop no XP and keep the level; player-placed ores drop no XP.
- `vanilla-xp.disable` was replaced by `vanilla-xp.mode` (`CONVERT` / `DISABLE`).

## 0.2.0 — Town Manager menu, tiers, personal bank
- **Town tiers** (`tiers.yml`, `modules.town-tiers`): Village (founded by `/dt create`) → Town → Kingdom.
  Each tier sets the treasury limit, personal bank limit, how many players can be added and the core size
  (3x3 → 5x5 → 7x7). Upgrading needs materials (delivered in batches, same rows as founding), treasury money
  and a member count; the core grows around the Town Manager. New API event `TownTierUpEvent`.
- **New Town Manager menu** (after founding, also `/dt menu`), layout in config.yml `town-menu`:
  town information sign (name, tier, treasury / limit, upgrade progress, leader), your head with level and
  stats, personal bank (chest), treasury (ender chest), upgrade town (experience bottle), add players
  (totem), settings (door).
- **Personal bank** (`/dt bank`, `modules.personal-bank`): money kept outside the wallet; 50,000 at Village.
- **Treasury limit**: 10,000 at Village. Deposits over the limit are refused; market tax and interest stop
  at the limit.
- **Members menu**: invite online townless players by clicking their head, remove members (shift-right-click).
  Member limit = leader + the tier's slots (3 at Village); `towns.base-member-limit` was removed.
- **Settings menu**: town-land flags for the whole town, disband (leader) / leave.
- Residents can now build on town land by default (`claims.town-land.build-roles`).
- Founding/tier material rows share messages (`gui.materials`) and icons (`gui.materials` in config.yml);
  `town-founding.claim-radius` moved to tier 1's `claim-radius`.
- New placeholders: `town_tier`, `town_tier_name`, `town_tier_progress`, `town_balance_limit`, `bank`,
  `bank_raw`, `bank_limit`. API: `townTier`, `treasuryLimit`, `bankBalance`.

## 0.1.0 — town founding
- New founding flow (`modules.town-founding`, config `town-founding`):
  `/dt create` → type the town name in chat → receive a **Town Manager** egg → place it → right-click the
  Town Manager and deliver 5 building materials in any number of batches → the town is created and claims
  the 3x3 chunks around the Town Manager (`claim-radius`).
- Town Manager GUI: one row per material with a 7-cell progress bar (filled / partial / empty) and
  delivered/required counts; deliver per material, everything at once, or by clicking stacks in your inventory.
  Icons take a material and custom-model-data from config for resource-pack graphics.
- `/dt create cancel` removes the Town Manager and returns the delivered materials (`cancel-refund-percent`).
- Town land: core chunks are claims marked as town land. They don't count towards personal claim limits,
  can't be unclaimed, and follow town roles (`claims.town-land.build-roles`).
- After founding, the Town Manager opens the town menu for members.
- Every GUI is now a double chest (54 slots); `upgrades.yml settings.gui-rows` was removed.
- `/dt town create` goes through the founding flow when it is enabled. `towns.creation-cost` now defaults to 0.

## 0.0.2 — bugfix
- Unknown `/dt` subcommands from the console now answer "Unknown command" instead of "Only players can do that".
- `/dt npc list` shows a message when there are no NPCs.
- Messages missing from an existing messages.yml (e.g. keys added in an update) now fall back to the
  built-in text instead of showing "Missing message".

## 0.0.1 — foundation
- Project setup: Gradle (Kotlin DSL), Java 21, Spigot API 1.21.1, `plugin.yml`, configs.
- Platform switch (`platform.mode`: AUTO / BUKKIT / ARCLIGHT) and a version-compat layer.
- Towns: create, invite, join, leave, kick, roles (mayor / assistant / resident), transfer, disband.
- Personal chunk claims with protection, flags, trust list, limits raised by town upgrades; claim GUI.
- Town upgrade tree (upgrades.yml) paid from the treasury, with prerequisites and effects.
- Town treasury through Vault (internal ledger or Vault bank account), interest upgrade.
- Town cash: paper notes with serial numbers and anti-duplication, personal and treasury cash.
- NPCs (built-in, no dependency): town, banker, market, quest, upgrades, stats, claim.
- Quests from NPCs (kill, break, place, fish, craft, collect, reach level).
- Player levels replace vanilla XP; stats Strength, Intelligence, Agility, Health Regen, Mana Regen.
- Custom armours, weapons and tools (items.yml) with level requirements and stat bonuses.
- Mob levels scaling with distance from 0,0.
- Mod support: scans mods folder + registries on Arclight, modded items/entities used automatically.
- Player stock market with seller chest pools, tax to town treasury, price history and trend.
- PlaceholderAPI expansion (`%dtowns_...%`), public API + events, JourneyMap claim-data bridge.
