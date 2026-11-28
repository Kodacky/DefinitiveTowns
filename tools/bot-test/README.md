# Bot smoke tests

Two [mineflayer](https://github.com/PrismarineJS/mineflayer) bots (`Tester`, `Buyer`) play through the plugin
on a local server and print PASS/FAIL per check.

## Test server (`run/`, git-ignored)
- Arclight NeoForge 1.21.1 (`arclight.jar`), `plugins/`: Vault, EssentialsX, DefinitiveTowns jar.
- `server.properties`: `online-mode=false`, flat world. `bukkit.yml`: `connection-throttle: -1`.
- Start with the console fed from a file so tests can run console commands:
  `cd run && : > console.in && tail -f console.in | java -Xmx3G -jar arclight.jar nogui > server.log 2>&1`
- Use a fresh `plugins/DefinitiveTowns/data` for `test.js` (it creates the town "Oakvale").

## Run
```
npm install
npm test          # full scenario (37 checks)
npm run persist   # after restarting the server: data survived (6 checks)
npm run founding          # town founding: /dt create, Town Manager GUI, 3x3 core (40 checks)
npm run founding-persist  # after a restart: founded + half-built towns survived, cancel refunds (9 checks)
npm run tiers             # Town Manager menu, bank, treasury limit, members, settings, Village -> Town (35 checks)
```
`test.js` uses `/dt town create Oakvale` and expects instant founding, so run it with `modules.town-founding: false`.
`founding.js` needs a fresh `plugins/DefinitiveTowns` folder (default config).
`DT_RUN_DIR` overrides where `console.in` lives (default `../../run`).
`PartialReadError` lines are mineflayer failing to parse a NeoForge-specific packet; harmless.
