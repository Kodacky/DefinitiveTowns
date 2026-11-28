// In-game test of town founding (0.1.0): /dt create -> chat name -> Town Manager egg -> materials GUI -> 3x3 town.
// Needs a fresh plugins/DefinitiveTowns folder and default town-founding config. See README.md.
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
  bot.on('messagestr', (m) => { bot.log.push(m); if (process.env.VERBOSE) console.log(`  [${username}] ${m}`); });
  bot.on('kicked', (r) => console.log(`${username} kicked:`, JSON.stringify(r)));
  return new Promise((resolve, reject) => {
    bot.once('spawn', () => resolve(bot));
    bot.once('end', (r) => reject(new Error(`${username} disconnected: ${r}`)));
    setTimeout(() => reject(new Error(`${username} spawn timeout`)), 60000);
  });
}

async function run(bot, command, wait = 1500) {
  const start = bot.log.length;
  bot.chat(command);
  await sleep(wait);
  return bot.log.slice(start).filter((l) => !l.includes('❤'));
}
const has = (lines, text) => lines.some((l) => l.includes(text));
const show = (lines) => lines.join(' | ').slice(0, 240);
function waitWindow(bot, ms = 4000) {
  return new Promise((resolve) => {
    const t = setTimeout(() => resolve(null), ms);
    bot.once('windowOpen', (w) => { clearTimeout(t); resolve(w); });
  });
}
const title = (w) => (w ? (typeof w.title === 'string' ? w.title : JSON.stringify(w.title)) : '');
const topSize = (w) => (w ? w.slots.length - 36 : 0);
const itemName = (it) => (it ? JSON.stringify(it.customName || it.displayName || it.name) : '');
const count = (bot, name) => bot.inventory.items().filter((i) => i.name === name).reduce((a, i) => a + i.count, 0);

/** Clicks a GUI slot and waits for the GUI to reopen; returns the reopened window and the chat lines. */
async function clickAndReopen(bot, slot, mouse = 0, mode = 0) {
  const s = bot.log.length;
  const p = waitWindow(bot, 3000);
  await bot.clickWindow(slot, mouse, mode);
  const w = await p;
  await sleep(500);
  return { w, out: bot.log.slice(s) };
}

async function openNpc(bot, name) {
  const npc = bot.nearestEntity((e) => e.name === 'villager');
  if (!npc) return null;
  const p = waitWindow(bot);
  await bot.activateEntity(npc);
  return p;
}

async function main() {
  const tester = await makeBot('Tester');
  consoleCmd('op Tester');
  consoleCmd('time set day');
  consoleCmd('difficulty peaceful');
  consoleCmd('gamerule doMobSpawning false');
  consoleCmd('gamemode survival Tester');
  consoleCmd('clear Tester');
  consoleCmd('tp Tester 8 -60 8');
  await sleep(3000);

  // ---------------------------------------------------------------- name prompt + egg
  let out = await run(tester, '/dt create');
  check('/dt create asks for a name in chat', has(out, 'name of your town'), show(out));
  out = await run(tester, 'x');
  check('invalid name rejected, prompt stays', has(out, 'Town names need') && has(out, 'Try another name'), show(out));
  out = await run(tester, 'Oakvale', 2000);
  check('chat name accepted', has(out, 'will be called Oakvale'), show(out));
  check('Town Manager egg received', count(tester, 'villager_spawn_egg') === 1);

  // ---------------------------------------------------------------- place the egg
  const egg = tester.inventory.items().find((i) => i.name === 'villager_spawn_egg');
  await tester.equip(egg, 'hand');
  const ground = tester.blockAt(tester.entity.position.floored().offset(0, -1, 2));
  let s = tester.log.length;
  await tester.activateBlock(ground, new Vec3(0, 1, 0));
  await sleep(2000);
  out = tester.log.slice(s);
  check('egg places the Town Manager', has(out, 'Town Manager placed'), show(out));
  check('egg consumed', count(tester, 'villager_spawn_egg') === 0);
  const npc = tester.nearestEntity((e) => e.name === 'villager');
  check('Town Manager NPC spawned', !!npc, npc ? JSON.stringify(npc.metadata && npc.metadata[2]).slice(0, 80) : '');
  out = await run(tester, '/dt create');
  check('second /dt create says already building', has(out, 'already building'), show(out));

  // ---------------------------------------------------------------- materials GUI
  consoleCmd('give Tester oak_log 64');
  await sleep(1200);
  let win = await openNpc(tester);
  check('Town Manager opens material GUI', title(win).includes('Town Manager'), title(win));
  check('material GUI is a double chest (54 slots)', topSize(win) === 54, `size=${topSize(win)}`);
  check('row 1 shows oak logs', win && win.slots[0] && win.slots[0].name === 'oak_log', win && win.slots[0] && win.slots[0].name);
  check('empty bar is red', win && [1, 2, 3, 4, 5, 6, 7].every((i) => win.slots[i] && win.slots[i].name === 'red_stained_glass_pane'));

  let r = await clickAndReopen(tester, 8); // deliver oak logs
  check('deliver button takes 64 logs', has(r.out, 'Delivered 64x Oak Log') && has(r.out, '64/128'), show(r.out));
  win = r.w;
  const bar = win ? [1, 2, 3, 4, 5, 6, 7].map((i) => win.slots[i] && win.slots[i].name.split('_')[0]) : [];
  check('50% bar = 3 green, 1 yellow, 3 red', bar.join(',') === 'lime,lime,lime,yellow,red,red,red', bar.join(','));
  check('bar cell shows 64/128', win && itemName(win.slots[1]).includes('64') && itemName(win.slots[1]).includes('128'), itemName(win && win.slots[1]).slice(0, 120));
  check('logs left the inventory', count(tester, 'oak_log') === 0);
  if (tester.currentWindow) tester.closeWindow(tester.currentWindow);

  // batch 2: rest of the logs, by clicking the stack in the own inventory
  consoleCmd('give Tester oak_log 64');
  consoleCmd('give Tester cobblestone 256');
  consoleCmd('give Tester iron_ingot 32');
  consoleCmd('give Tester glass 64');
  consoleCmd('give Tester wheat 40');
  consoleCmd('give Tester dirt 5');
  await sleep(1500);
  win = await openNpc(tester);
  let logSlot = win ? win.slots.findIndex((it, i) => i >= 54 && it && it.name === 'oak_log') : -1;
  r = await clickAndReopen(tester, logSlot);
  check('clicking own stack delivers it', has(r.out, '128/128'), show(r.out));
  win = r.w;
  check('complete material row is all green', win && [1, 2, 3, 4, 5, 6, 7].every((i) => win.slots[i] && win.slots[i].name === 'lime_stained_glass_pane'));
  const dirtSlot = win ? win.slots.findIndex((it, i) => i >= 54 && it && it.name === 'dirt') : -1;
  r = await clickAndReopen(tester, dirtSlot);
  check('unrelated item refused', has(r.out, 'not needed'), show(r.out));

  r = await clickAndReopen(tester, 49); // deliver everything (wheat is 24 short)
  check('deliver everything', has(r.out, 'Delivered') && has(r.out, 'items'), show(r.out));
  check('not founded while wheat is missing', !has(r.out, 'has been built'));
  win = r.w;
  check('wheat row shows 40/64', win && itemName(win.slots[37]).includes('40'), itemName(win && win.slots[37]).slice(0, 120));
  if (tester.currentWindow) tester.closeWindow(tester.currentWindow);

  // ---------------------------------------------------------------- completion
  consoleCmd('give Tester wheat 30');
  await sleep(1200);
  win = await openNpc(tester);
  s = tester.log.length;
  await tester.clickWindow(44, 0, 0); // wheat deliver button (row 5, slot 8)
  await sleep(2000);
  out = tester.log.slice(s);
  check('last batch founds the town', has(out, 'has been built'), show(out));
  check('only the missing 24 wheat were taken', count(tester, 'wheat') === 6, `wheat=${count(tester, 'wheat')}`);
  if (tester.currentWindow) tester.closeWindow(tester.currentWindow);

  out = await run(tester, '/dt town info');
  check('town exists with 9 claims', has(out, 'Oakvale') && has(out, 'Claims: 9'), show(out));
  out = await run(tester, '/dt claim list');
  check('town land is not a personal claim (0/4)', has(out, '(0/4)'), show(out));
  out = await run(tester, '/dt unclaim');
  check('town land cannot be unclaimed', has(out, "can't be unclaimed"), show(out));
  win = await openNpc(tester);
  check('Town Manager now opens the town menu', title(win).includes('Oakvale') && !title(win).includes('Town Manager'), title(win));
  check('town menu is a double chest', topSize(win) === 54, `size=${topSize(win)}`);
  if (win) tester.closeWindow(win);
  for (const cmd of ['/dt stats', '/dt upgrades', '/dt quests', '/dt claim menu']) {
    const p = waitWindow(tester);
    tester.chat(cmd);
    const w = await p;
    check(`${cmd} GUI is a double chest`, topSize(w) === 54, `size=${topSize(w)}`);
    if (w) tester.closeWindow(w);
    await sleep(300);
  }

  // ---------------------------------------------------------------- second player
  const buyer = await makeBot('Buyer');
  consoleCmd('gamemode survival Buyer');
  consoleCmd('clear Buyer');
  consoleCmd('tp Buyer 20 -60 20'); // chunk (1,1): inside Oakvale's 3x3
  await sleep(2500);
  const target = buyer.blockAt(buyer.entity.position.floored().offset(0, -1, 0));
  s = buyer.log.length;
  try { await buyer.dig(target, true); } catch (e) { /* cancelled */ }
  await sleep(1000);
  check('stranger cannot build on town land', has(buyer.log.slice(s), 'protected'), show(buyer.log.slice(s)));
  out = await run(buyer, '/dt create Oakvale');
  check('taken name refused', has(out, 'already exists'), show(out));
  out = await run(buyer, '/dt create Riverton', 2000);
  check('/dt create <name> skips the prompt', has(out, 'will be called Riverton'), show(out));
  await buyer.equip(buyer.inventory.items().find((i) => i.name === 'villager_spawn_egg'), 'hand');
  s = buyer.log.length;
  await buyer.activateBlock(target, new Vec3(0, 1, 0));
  await sleep(1500);
  check('egg refused inside another town', has(buyer.log.slice(s), 'already claimed'), show(buyer.log.slice(s)));
  check('refused egg is kept', count(buyer, 'villager_spawn_egg') === 1);

  consoleCmd('tp Buyer 300 -60 300');
  await sleep(3000);
  const g2 = buyer.blockAt(buyer.entity.position.floored().offset(0, -1, 2));
  s = buyer.log.length;
  await buyer.activateBlock(g2, new Vec3(0, 1, 0));
  await sleep(2000);
  check('egg placed far away', has(buyer.log.slice(s), 'Town Manager placed'), show(buyer.log.slice(s)));
  consoleCmd('give Buyer glass 10');
  await sleep(1200);
  win = await openNpc(buyer);
  r = await clickAndReopen(buyer, 49);
  check('partial delivery saved (10 glass)', has(r.out, 'Delivered 10'), show(r.out));
  if (buyer.currentWindow) buyer.closeWindow(buyer.currentWindow);

  console.log(`\n${results.filter((x) => x.ok).length}/${results.length} checks passed`);
  tester.quit();
  buyer.quit();
  await sleep(1000);
  process.exit(0);
}

main().catch((e) => { console.log('FATAL', e.stack || e.message); process.exit(1); });
