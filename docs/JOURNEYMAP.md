# JourneyMap claim-border overlay

JourneyMap is a **client-side** mod with no server API, so the overlay has two halves:

1. **Server (plugin):** `JourneyMapBridge` sends each player the claims around them on the plugin-message
   channel `definitivetowns:claims` (config: `journeymap.channel`), already coloured from that player's
   point of view.
2. **Client (addon):** `journeymap-addon/` is a NeoForge 1.21.1 client mod for **JourneyMap 6.0.0+**
   (JourneyMap API v2). It receives the packets and draws one polygon per area (with holes), using the
   colours from the server.

## Colours (config.yml `journeymap.colors`)

| Relation | Default | Meaning |
|---|---|---|
| `OWN` | green `#00FF00` | your town's land and your own claims |
| `MEMBER` | blue `#0000FF` | other players' claims inside your town |
| `KINGDOM` | yellow `#FFFF00` | towns of your kingdom - **reserved**, no kingdom system yet |
| `ENEMY` | red `#FF0000` | enemy claims - **reserved**, no relation system yet |
| `OTHER` | grey `#808080` | everything else |

A player with no claim (no town, no own claims) sees every claim grey. KINGDOM and ENEMY come from
`JourneyMapBridge.relationTo(...)`, which returns OTHER until those systems exist.

## Installing the addon

- Build: `./gradlew -p journeymap-addon build` → `journeymap-addon/build/libs/DefinitiveTowns-JourneyMap-<version>.jar`
- Put the jar in the **client's** `mods` folder next to JourneyMap 6.0.0+ (NeoForge 1.21.1). It is a
  client-only mod; the server does not need it.
- The addon sends `minecraft:register` for the channel on login, so the plugin knows this client listens
  (`journeymap.only-to-listening-clients`). The first snapshot arrives about a second later and then on every
  claim / membership change and every `update-interval-seconds`.
- In JourneyMap the polygons belong to the overlay group "Definitive Towns claims"; hovering one shows the
  town (or player) name.

## Packet format (protocol v2)

UTF-8 JSON as the whole payload; one snapshot may be split into several packets (`part` 0..`total`-1).

```json
{
  "v": 2,
  "world": "world",
  "part": 0,
  "total": 1,
  "fillOpacity": 0.25,
  "strokeOpacity": 0.9,
  "strokeWidth": 2.0,
  "areas": [
    {
      "id": "town:6f1c...:OWN",        // town:<id>:<RELATION>, town:<id>:member:<player uuid>, or player:<uuid>
      "name": "Oakvale",
      "relation": "OWN",               // OWN | MEMBER | KINGDOM | ENEMY | OTHER
      "color": "#00FF00",
      "chunks": [[10, -4], [11, -4]]   // chunk coordinates (block = chunk * 16)
    }
  ]
}
```

Client rule: `part == 0` starts a new snapshot; once all `total` parts arrived it replaces the drawn
overlays. Areas with the same `id` are merged across parts; each 4-connected group of an area's chunks
becomes one polygon (outer border + holes). The addon still reads protocol v1 packets (`towns` instead of
`areas`). Snapshots are for the player's current world; the addon clears the overlays on a dimension change.
