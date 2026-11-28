// After a server restart: is the town, claim, upgrade, level, market and NPC data still there?
const mineflayer = require('mineflayer');
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const bot = mineflayer.createBot({ host: 'localhost', port: 25565, username: 'Tester', version: '1.21.1', auth: 'offline' });
const log = [];
bot.on('messagestr', (m) => log.push(m));
bot.once('spawn', async () => {
  await sleep(2000);
  const run = async (c) => { const s = log.length; bot.chat(c); await sleep(1500); return log.slice(s).filter((l) => !l.includes('❤')); };
  const checks = [];
  const check = (n, ok, d) => { checks.push(ok); console.log(`${ok ? 'PASS' : 'FAIL'}  ${n}  -> ${d}`); };
  let o = await run('/dt town info');
  check('town survived restart', o.some((l) => l.includes('Oakvale')) && o.some((l) => l.includes('2/')), o.join(' | '));
  check('treasury survived restart', o.some((l) => l.includes('4,002.50')), o.join(' | '));
  o = await run('/dt claim list');
  check('claim + upgrade limit survived', o.some((l) => l.includes('(1/6)')), o.join(' | '));
  check('plugin level survived', bot.experience.level === 4, `bar level=${bot.experience.level}`);
  o = await run('/dt npc list');
  check('NPC survived', o.some((l) => l.includes('BANKER')), o.join(' | '));
  const npcs = Object.values(bot.entities).filter((e) => e.name === 'villager');
  check('exactly one NPC entity (no duplicates)', npcs.length === 1, `villagers=${npcs.length}`);
  console.log(`\n${checks.filter(Boolean).length}/${checks.length} persistence checks passed`);
  bot.quit();
  setTimeout(() => process.exit(0), 500);
});
bot.on('error', (e) => console.log('error', e.message));
setTimeout(() => { console.log('timeout'); process.exit(1); }, 60000);
