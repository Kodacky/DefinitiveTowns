# Versioning

The version lives in one place: `gradle.properties` → `pluginVersion`. It is copied into `plugin.yml`
and the jar name at build time.

Format: `MAJOR.CONTENT.FIX`, starting at **0.0.1**.

| Change | Rule | Example |
|---|---|---|
| Bugfix, tweak, small admin / debug tool | +0.0.1 | 0.1.3 → 0.1.4 |
| New gameplay content players use (menus, upgrades, NPCs, systems) | +0.1.0 **and reset the bugfix number to 0** | 0.1.4 → 0.2.0 |
| Major milestone / breaking release | +1.0.0, reset the others | 0.9.2 → 1.0.0 |

Every version bump gets an entry in `CHANGELOG.md`.
