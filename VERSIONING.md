# Versioning

The version lives in one place: `gradle.properties` → `pluginVersion`. It is copied into `plugin.yml`
and the jar name at build time.

Format: `MAJOR.CONTENT.FIX`, starting at **0.0.1**.

| Change | Rule | Example |
|---|---|---|
| Bugfix, tweak, balance change, small admin / debug tool | +0.0.1 | 0.1.3 → 0.1.4 |
| **Changing or extending a feature that already exists** - new options, more items of a kind (gems, prices, drops), a redesigned layout, support for more item types, text / lore changes | +0.0.1 | 0.26.1 → 0.26.2 |
| A **brand-new** system players use that didn't exist before (a new menu / NPC / mechanic built from scratch, e.g. "selling to NPCs", "the forge") | +0.1.0 **and reset the bugfix number to 0** | 0.1.4 → 0.2.0 |
| Major milestone / breaking release | +1.0.0, reset the others | 0.9.2 → 1.0.0 |

**When in doubt it is +0.0.1.** A request that builds on the feature we are working on (follow-up wishes, "also add",
"change it so") is always +0.0.1, however much code it takes. +0.1.0 only when the user asks for a new feature.

Every version bump gets an entry in `CHANGELOG.md`.
