// In-game smoke test for Definitive Towns, driven by two mineflayer bots.
// See README.md in this folder. The server's console must read from <run dir>/console.in.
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
  bot.on('error', (e) => console.log(`${username} error:`, e.message));
  return new Promise((resolve, reject) => {
    bot.once('spawn', () => resolve(bot));
    bot.once('end', (r) => reject(new Error(`${username} disconnected: ${r}`)));
    setTimeout(() => reject(new Error(`${username} spawn timeout`)), 60000);
  });
}

/** Sends a command and returns chat lines received within `wait` ms. */
async function run(bot, command, wait = 1500) {
  const start = bot.log.length;
  bot.chat(command);
  await sleep(wait);
  return bot.log.slice(start);
}
const has = (lines, text) => lines.some((l) => l.includes(text));
const show = (lines) => lines.join(' | ').slice(0, 220);

function waitWindow(bot, ms = 4000) {
  return new Promise((resolve) => {
    const t = setTimeout(() => resolve(null), ms);
    bot.once('windowOpen', (w) => { clearTimeout(t); resolve(w); });
  });
}
const title = (w) => (w ? (typeof w.title === 'string' ? w.title : JSON.stringify(w.title)) : '');
const count = (bot, name) => bot.inventory.items().filter((i) => i.name === name).reduce((a, i) => a + i.count, 0);

async function main() {
  const tester = await makeBot('Tester');
  const buyer = await makeBot('Buyer');
  check('both bots joined the Arclight server', true);

  consoleCmd('op Tester');
  consoleCmd('eco give Tester 50000');
  consoleCmd('eco give Buyer 10000');
  consoleCmd('tp Tester 8 -60 8');
  consoleCmd('tp Buyer 4 -60 4');
  consoleCmd('gamemode survival Tester');
  consoleCmd('gamemode survival Buyer');
  await sleep(3000);

  // ---------------------------------------------------------------- towns & claims
  let out = await run(tester, '/dt town create Oakvale');
  check('town create', has(out, 'You founded Oakvale'), show(out));
  out = await run(tester, '/dt claim');
  check('claim chunk', has(out, 'Claimed chunk'), show(out));
  out = await run(tester, '/dt claim');
  check('double claim rejected', has(out, 'already claimed'), show(out));
  out = await run(tester, '/dt claim list');
  check('claim list shows 1/4', has(out, '(1/4)'), show(out));

  // ---------------------------------------------------------------- treasury & upgrades
  out = await run(tester, '/dt town deposit 5000');
  check('treasury deposit', has(out, 'Deposited') && has(out, '5,000.00'), show(out));
  const upWinP = waitWindow(tester);
  tester.chat('/dt upgrades');
  let win = await upWinP;
  check('upgrade tree GUI opens', title(win).includes('Upgrades'), title(win));
  if (win) {
    const s = tester.log.length;
    await tester.clickWindow(10, 0, 0);
    await sleep(1500);
    check('buy upgrade Expanded Lands I', has(tester.log.slice(s), 'Bought'), show(tester.log.slice(s)));
    tester.closeWindow(tester.currentWindow || win);
  }
  out = await run(tester, '/dt claim list');
  check('upgrade raised claim limit to 6', has(out, '(1/6)'), show(out));
  out = await run(tester, '/dt town withdraw 999999');
  check('over-withdraw rejected', has(out, "doesn't hold"), show(out));

  // ---------------------------------------------------------------- cash
  out = await run(tester, '/dt cash withdraw 100');
  check('cash withdraw message', has(out, 'cash note'), show(out));
  const paper = tester.inventory.items().find((i) => i.name === 'paper');
  check('cash note item in inventory', !!paper);
  if (paper) {
    await tester.equip(paper, 'hand');
    out = await run(tester, '/dt cash deposit');
    check('cash deposit', has(out, 'Deposited $100.00 in cash'), show(out));
    check('cash note consumed', count(tester, 'paper') === 0);
  }

  // ---------------------------------------------------------------- levels & stats
  const hpBefore = maxHealth(tester);
  out = await run(tester, '/dt admin givexp Tester 1000', 2000);
  check('level up from XP', tester.log.some((l) => l.includes('LEVEL UP')), show(out));
  out = await run(tester, '/dt stats add strength 4', 2500);
  check('allocate strength points', has(out, '+4 strength'), show(out));
  const hpAfter = maxHealth(tester);
  check('strength raised max health (+2 HP)', hpAfter !== null && hpBefore !== null && Math.abs(hpAfter - hpBefore - 2) < 0.01,
    `before=${hpBefore} after=${hpAfter}`);
  check('XP bar shows plugin level', tester.experience.level > 1, `bar level=${tester.experience.level}`);

  // ---------------------------------------------------------------- NPC
  out = await run(tester, '/dt npc create banker', 2500);
  check('NPC created', has(out, 'Created NPC'), show(out));
  const npc = tester.nearestEntity((e) => e.name === 'villager');
  check('NPC entity spawned', !!npc);
  if (npc) {
    const p = waitWindow(tester);
    await tester.activateEntity(npc);
    win = await p;
    check('banker NPC opens treasury GUI', title(win).includes('Treasury'), title(win));
    if (win) tester.closeWindow(win);
  }

  // ---------------------------------------------------------------- market
  consoleCmd('give Tester chest 1');
  consoleCmd('give Tester diamond 20');
  await sleep(1500);
  const chestPos = tester.entity.position.floored().offset(2, 0, 0);
  const ground = tester.blockAt(chestPos.offset(0, -1, 0));
  await tester.equip(tester.inventory.items().find((i) => i.name === 'chest'), 'hand');
  try { await tester.placeBlock(ground, new Vec3(0, 1, 0)); } catch (e) { console.log('place error', e.message); }
  await sleep(800);
  const chestBlock = tester.blockAt(chestPos);
  check('chest placed in claim', chestBlock && chestBlock.name === 'chest', chestBlock && chestBlock.name);
  await tester.lookAt(chestPos.offset(0.5, 0.5, 0.5), true);
  out = await run(tester, '/dt market addchest');
  check('market addchest', has(out, 'added to your market'), show(out));
  if (chestBlock && chestBlock.name === 'chest') {
    const c = await tester.openContainer(chestBlock);
    await c.deposit(tester.registry.itemsByName.diamond.id, null, 10);
    c.close();
    await sleep(800);
  }
  await tester.equip(tester.inventory.items().find((i) => i.name === 'diamond'), 'hand');
  out = await run(tester, '/dt market price 5');
  check('market price set', has(out, 'You now sell'), show(out));

  const mp = waitWindow(buyer);
  buyer.chat('/dt market');
  win = await mp;
  check('market GUI opens for buyer', title(win).includes('Market'), title(win));
  if (win) {
    const slot0 = win.slots[0];
    check('market lists diamonds', !!slot0 && slot0.name === 'diamond', slot0 && slot0.name);
    let s = buyer.log.length;
    await buyer.clickWindow(0, 0, 0);
    await sleep(1500);
    check('buy 1 diamond', has(buyer.log.slice(s), 'Bought 1x'), show(buyer.log.slice(s)));
    check('buyer received diamond', count(buyer, 'diamond') === 1, `diamonds=${count(buyer, 'diamond')}`);
    check('seller notified of sale', tester.log.some((l) => l.includes('bought 1x')));
    if (buyer.currentWindow) {
      s = buyer.log.length;
      await buyer.clickWindow(0, 0, 1); // shift-click: 16, only 9 left
      await sleep(1500);
      check('shift-buy takes remaining 9', has(buyer.log.slice(s), 'Bought 9x'), show(buyer.log.slice(s)));
      if (buyer.currentWindow) buyer.closeWindow(buyer.currentWindow);
    }
  }

  // ---------------------------------------------------------------- protection
  const target = buyer.blockAt(buyer.entity.position.floored().offset(0, -1, 0));
  const s = buyer.log.length;
  try { await buyer.dig(target, true); } catch (e) { /* cancelled dig */ }
  await sleep(1000);
  const after = buyer.blockAt(target.position);
  check('stranger cannot break blocks in claim', after && after.name === target.name && has(buyer.log.slice(s), 'protected'),
    `${target.name} -> ${after && after.name}; ${show(buyer.log.slice(s))}`);

  // ---------------------------------------------------------------- town membership
  out = await run(tester, '/dt town invite Buyer');
  check('invite sent', has(out, 'Invited Buyer'), show(out));
  out = await run(buyer, '/dt town join Oakvale');
  check('buyer joins town', has(out, 'You joined Oakvale'), show(out));
  out = await run(tester, '/dt town info');
  check('town info shows 2 members', has(out, '2/'), show(out));

  // ---------------------------------------------------------------- quests
  const qp = waitWindow(tester);
  tester.chat('/dt quests');
  win = await qp;
  check('quest GUI opens', title(win).includes('Quests'), title(win));
  if (win) {
    const st = tester.log.length;
    await tester.clickWindow(0, 0, 0);
    await sleep(1500);
    check('quest accepted', has(tester.log.slice(st), 'Quest accepted'), show(tester.log.slice(st)));
    if (tester.currentWindow) tester.closeWindow(tester.currentWindow);
  }

  // ---------------------------------------------------------------- mob scaling (natural spawns far from 0,0)
  consoleCmd('time set midnight');
  consoleCmd('difficulty normal');
  consoleCmd('tp Buyer 4000 -60 0');
  consoleCmd('gamerule doMobSpawning true');
  let named = null;
  for (let i = 0; i < 25 && !named; i++) {
    await sleep(2000);
    for (const e of Object.values(buyer.entities)) {
      const cn = e.metadata && e.metadata[2];
      const text = cn ? JSON.stringify(cn) : '';
      if (text.includes('Lv.')) { named = text; break; }
    }
  }
  check('mobs far from spawn get a level tag', !!named, named ? named.slice(0, 120) : 'no levelled mob seen in 50s');

  console.log(`\n${results.filter((r) => r.ok).length}/${results.length} checks passed`);
  tester.quit();
  buyer.quit();
  await sleep(1000);
  process.exit(0);
}

function maxHealth(bot) {
  const attrs = bot.entity.attributes || {};
  for (const [k, v] of Object.entries(attrs)) if (k.includes('max_health')) return computeAttr(v);
  return null;
}
function computeAttr(a) {
  let base = a.value;
  const mods = a.modifiers || [];
  let add = 0, scalar = 0, mult = 1;
  for (const m of mods) {
    if (m.operation === 0) add += m.amount;
    else if (m.operation === 1) scalar += m.amount;
    else mult *= 1 + m.amount;
  }
  return (base + add) * (1 + scalar) * mult;
}

main().catch((e) => { console.log('FATAL', e.message); process.exit(1); });
