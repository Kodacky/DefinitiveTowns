// In-game test of 0.2.0: Town Manager menu layout, personal bank, treasury limit, members, settings,
// and the Village -> Town upgrade. Needs a fresh plugins/DefinitiveTowns folder (default config).
const mineflayer = require('mineflayer');
const fs = require('fs');
const path = require('path');
const { Vec3 } = require('vec3');

const CONSOLE = path.join(process.env.DT_RUN_DIR || path.join(__dirname, '..', '..', 'run'), 'console.in');
const results = [];
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const consoleCmd = (c) => fs.appendFileSync(CONSOLE, c + '\n');
function check(name, ok, detail = '') {
  results.push({ name, ok });
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? '  -> ' + detail : ''}`);
}
function makeBot(username) {
  const bot = mineflayer.createBot({ host: 'localhost', port: 25565, username, version: '1.21.1', auth: 'offline' });
  bot.log = [];
  bot.on('messagestr', (m) => { if (!m.includes('❤')) bot.log.push(m); if (process.env.VERBOSE) console.log(`  [${username}] ${m}`); });
  return new Promise((resolve, reject) => {
    bot.once('spawn', () => resolve(bot));
    setTimeout(() => reject(new Error(`${username} spawn timeout`)), 60000);
  });
}
async function run(bot, command, wait = 1500) {
  const s = bot.log.length; bot.chat(command); await sleep(wait); return bot.log.slice(s);
}
const has = (lines, t) => lines.some((l) => l.includes(t));
const show = (lines) => lines.join(' | ').slice(0, 220);
function waitWindow(bot, ms = 4000) {
  return new Promise((resolve) => {
    const t = setTimeout(() => resolve(null), ms);
    bot.once('windowOpen', (w) => { clearTimeout(t); resolve(w); });
  });
}
/** All text of a slot (name + lore), flattened so numbers / words can be searched. */
const text = (it) => (it ? JSON.stringify(it.components || it.nbt || it).replace(/\\"/g, '"') : '');
const title = (w) => (w ? JSON.stringify(w.title) : '');
async function click(bot, slot, mouse = 0, mode = 0, reopen = true) {
  const s = bot.log.length;
  const p = reopen ? waitWindow(bot, 3000) : null;
  await bot.clickWindow(slot, mouse, mode);
  const w = p ? await p : null;
  await sleep(600);
  return { w, out: bot.log.slice(s) };
}
async function openNpc(bot) {
  const npc = bot.nearestEntity((e) => e.name === 'villager');
  if (!npc) return null;
  const p = waitWindow(bot);
  await bot.activateEntity(npc);
  return p;
}

async function main() {
  const tester = await makeBot('Tester');
  for (const c of ['op Tester', 'time set day', 'difficulty peaceful', 'gamerule doMobSpawning false',
    'gamemode survival Tester', 'clear Tester', 'tp Tester 8 -60 8', 'eco set Tester 200000']) consoleCmd(c);
  await sleep(3000);

  // ---------------------------------------------------------------- found a Village
  await run(tester, '/dt create Oakvale', 2000);
  await tester.equip(tester.inventory.items().find((i) => i.name === 'villager_spawn_egg'), 'hand');
  await tester.activateBlock(tester.blockAt(tester.entity.position.floored().offset(0, -1, 2)), new Vec3(0, 1, 0));
  await sleep(1500);
  for (const g of ['oak_log 128', 'cobblestone 256', 'iron_ingot 32', 'glass 64', 'wheat 64']) consoleCmd(`give Tester ${g}`);
  await sleep(1500);
  let win = await openNpc(tester);
  let r = await click(tester, 49, 0, 0, false);
  check('village founded', has(r.out, 'has been built'), show(r.out));
  if (tester.currentWindow) tester.closeWindow(tester.currentWindow);
  await sleep(500);

  // ---------------------------------------------------------------- Town Manager menu layout
  win = await openNpc(tester);
  const s = win ? win.slots : [];
  const name = (i) => (s[i] ? s[i].name : '-');
  check('town menu is a double chest', win && win.slots.length - 36 === 54);
  check('sign at slot 4', name(4) === 'oak_hanging_sign', name(4));
  check('sign shows name, tier, money/limit, leader', ['Oakvale', 'Village', '10,000', 'Tester'].every((t) => text(s[4]).includes(t)), text(s[4]).slice(0, 160));
  check('player head at slot 13 with level + stats', name(13) === 'player_head' && text(s[13]).includes('Level') && text(s[13]).includes('Strength'));
  check('chest (bank) at 20', name(20) === 'chest', name(20));
  check('ender chest (treasury) at 29', name(29) === 'ender_chest', name(29));
  check('experience bottle (upgrade) at 40', name(40) === 'experience_bottle', name(40));
  check('totem (add players) at 24', name(24) === 'totem_of_undying', name(24));
  check('door (settings) at 33', name(33) === 'jungle_door', name(33));
  check('accent cells at corners and centre', [0, 8, 22, 31, 45, 53].every((i) => name(i) === 'orange_stained_glass_pane'));
  r = await click(tester, 4, 0, 0, false);
  check('sign is not clickable', !r.w && tester.currentWindow && title(tester.currentWindow).includes('Oakvale'));

  // ---------------------------------------------------------------- personal bank (50k at Village)
  r = await click(tester, 20);
  check('chest opens Personal Bank', title(r.w).includes('Personal Bank'), title(r.w).slice(0, 80));
  for (let i = 0; i < 5; i++) r = await click(tester, 12); // deposit 10,000 x5
  check('bank holds 50,000', has(r.out, 'Bank: $50,000.00'), show(r.out));
  r = await click(tester, 10); // deposit 100 more
  check('bank refuses deposits over 50,000', has(r.out, 'at most $50,000.00'), show(r.out));
  r = await click(tester, 21); // withdraw 10,000
  check('bank withdraw', has(r.out, 'Took $10,000.00'), show(r.out));
  r = await click(tester, 45); // back

  // ---------------------------------------------------------------- treasury (10k at Village)
  r = await click(tester, 29);
  check('ender chest opens the treasury', title(r.w).includes('Treasury'), title(r.w).slice(0, 80));
  r = await click(tester, 12); // deposit 10,000
  check('treasury deposit 10,000', has(r.out, 'Deposited $10,000.00'), show(r.out));
  r = await click(tester, 10); // deposit 100
  check('treasury refuses over 10,000', has(r.out, 'at most $10,000.00'), show(r.out));
  r = await click(tester, 45);

  // ---------------------------------------------------------------- members (totem)
  const buyer = await makeBot('Buyer');
  consoleCmd('gamemode survival Buyer');
  await sleep(2000);
  win = await openNpc(tester);
  r = await click(tester, 24);
  check('totem opens members menu (0/3)', title(r.w).includes('Members') && title(r.w).includes('0/3'), title(r.w).slice(0, 120));
  const invite = r.w ? r.w.slots.findIndex((it, i) => i >= 27 && i < 45 && it && it.name === 'player_head') : -1;
  check('online townless player listed', invite >= 27 && text(r.w.slots[invite]).includes('Buyer'));
  r = await click(tester, invite);
  check('clicking a head invites', has(r.out, 'Invited Buyer'), show(r.out));
  let out = await run(buyer, '/dt town join Oakvale');
  check('invited player joins', has(out, 'You joined Oakvale'), show(out));
  if (tester.currentWindow) tester.closeWindow(tester.currentWindow);

  // ---------------------------------------------------------------- settings (door)
  win = await openNpc(tester);
  r = await click(tester, 33);
  check('door opens settings', title(r.w).includes('Settings'), title(r.w).slice(0, 80));
  r = await click(tester, 19); // first flag (pvp)
  check('toggling a town setting', has(r.out, 'pvp') || has(r.out, 'Pvp'), show(r.out));
  r = await click(tester, 45);

  // ---------------------------------------------------------------- upgrade Village -> Town
  r = await click(tester, 40);
  check('bottle opens upgrade requirements', title(r.w).includes('Upgrade to') && title(r.w).includes('Town'), title(r.w).slice(0, 100));
  check('stone bricks row 0/512', r.w && r.w.slots[0] && r.w.slots[0].name === 'stone_bricks' && text(r.w.slots[1]).includes('512'));
  check('members requirement met (2/2)', r.w && text(r.w.slots[48]).includes('2'));
  if (tester.currentWindow) tester.closeWindow(tester.currentWindow);
  for (const g of ['stone_bricks 512', 'oak_planks 512', 'iron_ingot 128', 'gold_ingot 32', 'glass 128']) consoleCmd(`give Tester ${g}`);
  await sleep(2000);
  win = await openNpc(tester);
  r = await click(tester, 40);
  r = await click(tester, 49); // deliver everything
  check('materials delivered', has(r.out, 'Delivered'), show(r.out));
  check('upgrade button appears', r.w && r.w.slots[49] && r.w.slots[49].name === 'emerald_block', r.w && r.w.slots[49] && r.w.slots[49].name);
  r = await click(tester, 49);
  check('upgraded to Town', has(r.out, 'is now a Town'), show(r.out));
  if (tester.currentWindow) tester.closeWindow(tester.currentWindow);
  out = await run(tester, '/dt town info');
  check('core grew to 5x5 (25 claims)', has(out, 'Claims: 25'), show(out));
  check('upgrade paid 5,000 from treasury', has(out, '$5,000.00'), show(out));
  win = await openNpc(tester);
  check('sign shows Town tier and 100,000 limit', win && text(win.slots[4]).includes('Town') && text(win.slots[4]).includes('100,000'), win && text(win.slots[4]).slice(0, 160));
  check('member slots now 1/8', win && text(win.slots[24]).includes('1/8'));
  if (win) tester.closeWindow(win);

  console.log(`\n${results.filter((x) => x.ok).length}/${results.length} checks passed`);
  tester.quit(); buyer.quit();
  await sleep(1000);
  process.exit(0);
}
main().catch((e) => { console.log('FATAL', e.stack || e.message); process.exit(1); });
