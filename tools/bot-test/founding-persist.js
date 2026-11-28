// Run after founding.js and a server restart: the founded town and the half-built one survived.
const mineflayer = require('mineflayer');
const fs = require('fs');
const path = require('path');
const { Vec3 } = require('vec3');

const CONSOLE = path.join(process.env.DT_RUN_DIR || path.join(__dirname, '..', '..', 'run'), 'console.in');
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const consoleCmd = (c) => fs.appendFileSync(CONSOLE, c + '\n');
const checks = [];
const check = (n, ok, d = '') => { checks.push(ok); console.log(`${ok ? 'PASS' : 'FAIL'}  ${n}${d ? '  -> ' + d : ''}`); };

function makeBot(username) {
  const bot = mineflayer.createBot({ host: 'localhost', port: 25565, username, version: '1.21.1', auth: 'offline' });
  bot.log = [];
  bot.on('messagestr', (m) => bot.log.push(m));
  return new Promise((resolve, reject) => {
    bot.once('spawn', () => resolve(bot));
    setTimeout(() => reject(new Error(`${username} spawn timeout`)), 60000);
  });
}
async function run(bot, c, wait = 1500) {
  const s = bot.log.length; bot.chat(c); await sleep(wait);
  return bot.log.slice(s).filter((l) => !l.includes('❤'));
}
const has = (lines, t) => lines.some((l) => l.includes(t));
const show = (lines) => lines.join(' | ').slice(0, 200);
function waitWindow(bot, ms = 4000) {
  return new Promise((resolve) => {
    const t = setTimeout(() => resolve(null), ms);
    bot.once('windowOpen', (w) => { clearTimeout(t); resolve(w); });
  });
}
const title = (w) => (w ? JSON.stringify(w.title) : '');
const villagers = (bot) => Object.values(bot.entities).filter((e) => e.name === 'villager');

async function main() {
  const tester = await makeBot('Tester');
  consoleCmd('tp Tester 8 -60 8');
  await sleep(3000);
  let o = await run(tester, '/dt town info');
  check('town survived restart', has(o, 'Oakvale') && has(o, 'Claims:'), show(o));
  o = await run(tester, '/dt unclaim');
  check('town land cannot be unclaimed (even by op)', has(o, "can't be unclaimed"), show(o));
  check('exactly one Town Manager entity', villagers(tester).length === 1, `villagers=${villagers(tester).length}`);
  let p = waitWindow(tester);
  await tester.activateEntity(villagers(tester)[0]);
  let w = await p;
  check('Town Manager still opens the town menu', title(w).includes('Oakvale') && !title(w).includes('Town Manager'), title(w).slice(0, 80));
  if (w) tester.closeWindow(w);

  const buyer = await makeBot('Buyer');
  consoleCmd('tp Buyer 20 -60 20');
  await sleep(2500);
  o = await run(buyer, '/dt create');
  check('pending project survived', has(o, 'already building Riverton'), show(o));
  await sleep(1000);

  consoleCmd('tp Buyer 300 -60 300');
  await sleep(3000);
  p = waitWindow(buyer);
  const npc = buyer.nearestEntity((e) => e.name === 'villager');
  if (npc) await buyer.activateEntity(npc);
  w = await p;
  const glassBar = w && w.slots[28];
  const txt = glassBar ? JSON.stringify(glassBar.customName) : '';
  check('delivered glass survived (10/64)', txt.includes('10') && txt.includes('64'), txt.slice(0, 100));
  if (w) buyer.closeWindow(w);
  o = await run(buyer, '/dt create cancel', 2000);
  check('cancel returns materials', has(o, 'cancelled') && has(o, '10'), show(o));
  check('glass back in inventory', buyer.inventory.items().filter((i) => i.name === 'glass').reduce((a, i) => a + i.count, 0) === 10);
  await sleep(1000);
  check('Town Manager removed on cancel', !buyer.nearestEntity((e) => e.name === 'villager'));

  console.log(`\n${checks.filter(Boolean).length}/${checks.length} checks passed`);
  tester.quit(); buyer.quit();
  await sleep(800);
  process.exit(0);
}
main().catch((e) => { console.log('FATAL', e.stack || e.message); process.exit(1); });
