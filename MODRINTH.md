# SSoggySouls

<img src="https://cdn.modrinth.com/data/Pb03qu6T/images/70ce5f45786d4716bb6d47d242ee3238a2b4ec4a.jpeg" alt="SSoggySouls Banner">
**Version 4.6.26** | Minecraft 26.X | Spigot/Paper/Purpur/Fabric/Forge/NeoForge

A hardcore lives system plugin. When you die enough times, you get exiled to a Limbo server (multi-server) or enter spectator mode (single-server) until your teammates revive you.
> **Note:** Fabric, Forge, and NeoForge versions are currently in an early testing phase. Expect frequent updates and please report any bugs you find!

> **[Read the Full Documentation Wiki →](https://ssoggysouls.ssoggy.me/)** - Complete installation guides, configuration reference, troubleshooting, and more!

---

## What's new in 4.6.26

- **Minecraft 26.4 support** - Paper, Fabric, Forge and NeoForge builds are updated to Minecraft 26.4 (Fabric API 0.169.4+26.4, Forge 67.0.6, NeoForge 26.4.0.34-beta, Paper API 26.4). Commands now use 26.4's serializable argument types, suggestion providers and `Commands.hasPermission` predicates; Forge listeners use per-event EventBus 7 buses; the Fabric limbo command guard targets 26.4's new static `performCommand` signature; NeoForge pickup handling listens on `ItemEntityPickupEvent.Post`.
- **Loader packaging & runtime fixes** - NeoForge jars now include the shared `common` classes, Forge no longer shades HikariCP's `module-info.class` or `slf4j-api` (fixing a module-layer crash at startup), MySQL connections set the driver class explicitly, and `/revivalconfig <group>` without a key reports the missing-args usage instead of throwing on loaders.
- **Every message is configurable, on every platform** - admin commands, admin log, DLC commands (`/trust`, `/deathlist`, `/ghostmode`, `/revivalconfig`), ritual errors, security blocks, item lore and menu titles all use message keys on Paper, Fabric, Forge and NeoForge, enforced by a cross-platform parity test.
- **Lives config sanity checks** - negative `lives.default`/`lives.on-revive` are clamped to 0, `lives.max-lives` below 1 is raised to 1, and `default > max` logs a warning, on all four platforms.
- **MySQL config clamps** - `database.port` outside 1-65535 falls back to 3306 and `database.pool-size` below 1 falls back to 1 (with a logged warning), via testable `clampPort`/`clampPoolSize` helpers.
- **Shared version comparison** - the update checker's `isNewerVersion` logic moved from four duplicated copies into common `VersionUtil`, now unit-tested once for all platforms.
- **Limbo OP bypass parity** - Forge and NeoForge now honor the `ssoggysouls.bypass-limbo-op-security` permission node (via a vanilla `Permission.Atom`) like Fabric and Paper already did, and the block hint's click-to-copy now copies the permission node instead of the config key.
- **Admin log parity + rotation everywhere** - sanitizing, entry formatting, and the 5 MB rotation to `admin.log.1` moved into common `AdminLog` (unit-tested); Fabric/Forge/NeoForge previously grew `admin.log` without bound.
- **`/adminlog` sees rotated history** - when `admin.log` has fewer lines than requested, the rest is read from the `admin.log.1` backup, on all platforms.
- **Startup warning for blank proxy server names** - in dual-server mode, a blank `main-server-name`/`limbo-server-name` (loaders: `mainServerName`/`limboServerName`) now logs a clear warning on all four platforms instead of failing transfers silently.
- **Dead-player revive reminder everywhere** - the action-bar "waiting for a revive" reminder now also shows to dead spectators/ghosts on the main server (all platforms), not just in Limbo; interval via `limbo.reminder-interval-seconds`, `0` = off.
- **`/psadmin` upgrades everywhere** - new `version` and `help` subcommands, clickable usage, and full `/psadmin info` parity (online status, grace, first join, last death) across all platforms; `/deathlist [player]` filter on loaders.
- **First-join welcome** - new players are greeted with their starting lives and a `/pstatus` hint (`main.welcome-message`), plus an opt-in join status reminder (`main.join-status-message`).
- **Death counter** - a persistent per-player death count (auto-migrated `deaths` column) now shows in `/pstatus` and `/psadmin info` on every platform.
- **`/psadmin info` shows post-revive protection** too (new `admin-info-cooldown` line while the cooldown is active).
- **`/pstatus` shows post-revive protection** - self-checks now include a "Revive protection: X remaining" line while the cooldown is active, on all platforms.
- **Better `/pstatus`** - checking yourself now says "You have X lives" (first person) on all platforms, and the dead status no longer claims "(Limbo)" when you're in spectator/hybrid mode.
- **Hybrid mode boss bar (Paper)** - in addition to the action-bar countdown, a boss bar now counts down the revive window in real time (`main.hybrid-bossbar`, color via `main.hybrid-bossbar-color`).
- **Lives in the tab list (Paper)** - your own lives count (or "Dead — waiting for a revive") shows in the tab-list footer (`main.tab-lives-footer`, customizable `tab-footer-*` messages).
- **`/revive` tab-completion parity (loaders)** - dead players are suggested first on Fabric/Forge/NeoForge, matching Paper.
- **Sorted tab-completion on loaders** - player-name suggestions are sorted case-insensitively on Fabric/Forge/NeoForge, matching Paper.
- **Background DB tasks never fail silently (loaders)** - last-seen writes, respawn checks and revive-skull lookups on Fabric/Forge/NeoForge log failures with context.
- **Background DB tasks never fail silently (Paper)** - revive/join checks log failures with context instead of dropping them.
- **No more silent command failures** - a database error while running a command now tells the sender (`command-error-database`) and logs the stack trace, on Paper, Fabric, Forge and NeoForge, instead of the command quietly doing nothing.
- **Security audit trail** - Limbo OP security blocks are recorded in `admin.log` and viewable via `/adminlog`.
- **Ghost-mode leash fix (Paper)** - the pull-back still runs every tick, but the sound/chat warning is now throttled to once per 2s (matching the loaders) instead of spamming every move.
- **Performance & fixes** - username DB index, bounded status cache, off-thread file writes, atomic life decrement (no more revive/death race), config auto-merge on upgrade, loaders now close the database pool on shutdown, Paper clears/re-shows hybrid boss bars correctly across disable/reload/relog, Paper admin revive and ritual-structure revives grant the protection cooldown like the loaders, and 500+ green tests.
- **Fabric modmenu config screen** also toggles Drop Heads, Head Place As Block, Death/Revive sounds, Ghost Mode particles, update checks, Welcome Message and Join Status Reminder, and has a Revive Reminder interval cycler (OFF/5s/15s/30s/60s).
- **Grace-period confirmation on loaders (Fabric/Forge/NeoForge)** - `/psadmin grace set` on a player who already has an active grace period no longer overwrites it silently: it now offers clickable `[Overwrite] [Stack] [Cancel]` chat buttons plus the new `/psadmin confirm <overwrite|stack|cancel>` subcommand (2-minute expiry), matching Paper; `grace remove` reports when no grace period is active.
- **Configurable item names** - the Extra Life item, Revive Skull and player-head names are now message keys (`extralife-name`, `skull-item-name`, `head-item-name`) on all four platforms instead of hardcoded English.
- **Configurable Limbo reminder interval** - `limbo.reminder-interval-seconds` (loaders: `"limboReminderIntervalSeconds"`) controls how often dead players see the action-bar revive reminder; `0` disables it, on all four platforms.
- **Configurable Limbo command whitelist** - dead players in Limbo can now run extra commands you choose via `limbo.allowed-commands` (loaders: `"limboAllowedCommands"`), on top of the built-in list, on all four platforms.
- **`/psadmin help` on Paper** - the help panel is now reachable via `/psadmin help`, matching the loaders.
- **`/setlimbospawn` is now Limbo-only on every platform** - running it on Main is rejected (`not-limbo-server`) instead of writing Main's world name into `limbo.spawn`.
- **Friendly wrong-server errors (Paper)** - `/limbo`, `/leavelimbo` and `/setlimbospawn` are now registered on both server roles, so using one on the wrong server gets the clear `limbo-not-in-limbo` / `not-limbo-server` message instead of a silent no-op.
- **Wrong-server guards (Paper)** - `/limbo` on Limbo and `/leavelimbo` on Main now say so (`limbo-not-in-limbo`) instead of firing a pointless transfer, matching the loaders.
- **Configurable permission denials (Paper)** - `pstatus`, `limbo`, `leavelimbo`, `revivalconfig`, `trust`, `deathlist` and `ghostmode` now check their permission in code, so the denial text comes from the configurable `no-permission` message instead of a hardcoded `plugin.yml` string.

---

## What's new in 4.6.25

- **Crash fix:** Limbo servers no longer crash on shutdown (DLC ghost-mode storage no longer initializes from a null client).
- **Death/revive titles:** big center-screen titles on all platforms — LIFE LOST, FINAL WARNING, YOU HAVE FALLEN on death, REVIVED on revive (configurable `title-*` messages).
- **Limbo UX:** periodic action-bar reminder while waiting for a revive in Limbo (`limbo-reminder`).
- **Loaders parity:** Fabric/Forge/NeoForge now post click-to-copy death coordinates on final death (like Paper).
- **Sounds:** configurable wither sound on final death and level-up sound on revive (`hrm.death-sound`/`hrm.revive-sound` on Paper, `deathSound`/`reviveSound` on loaders).
- **Config cleanup:** removed a dead duplicate config key; the ritual "structure incomplete" message is now configurable and explains the expected layout.
- **Mod icons:** Forge/NeoForge jars now embed the mod icon (like Fabric).
- **Configurable messages:** all admin/ritual/permission chat output is now customizable message keys on every platform, guarded by a new cross-platform parity test.
- **First-join welcome:** new players are greeted with their starting lives and a `/pstatus` hint on all platforms (`main.welcome-message`, `first-join-welcome` message); loaders now also show the grace-period notice on first join.
- **Richer `/pstatus`:** dead-player status includes the death time on all platforms; loaders now report "you are dead" for your own status.
- **Revive-skull menu parity:** loader GUIs show the same head lore (status, death time, click hint) and pickup sound as Paper.
- **Periodic update checks:** all platforms re-check for new releases every 6h, so the in-game update notice appears without a restart.
- **Hybrid countdown:** Paper shows a live action-bar countdown of the remaining revive window in hybrid death mode (`hybrid-countdown` message).
- **Configurable DLC commands:** `/trust`, `/deathlist`, `/ghostmode` and `/revivalconfig` output is customizable on every platform (`trust-*`, `deathlist-*`, `ghostmode-*`, `config-*` keys).
- **More loader parity:** `/psadmin info` shows online/grace/first-join, `/pstatus` shows grace remaining and death time, `/psadmin kill` plays the final-death title + sound, and dead players get the full LIMBO welcome banner.
- **Configurable item lore:** dropped heads, Revive Skull and Extra Life lore are message keys on all platforms.
- **Perf & fixes:** username index on the players table; `/deathlist <player>` shows the name instead of a UUID.
- **Join status reminder:** opt-in `main.join-status-message` shows returning players their lives/grace/dead status on every join, on all platforms.
- **`/psadmin version`:** quick version/mode/database report on all platforms.
- **Smarter ritual feedback:** an incomplete revival structure now lists the missing parts by name (`revival-structure-missing` message).

---

## Features

- **Lives System** - Start with 2 lives (configurable), max 5.
- **Death Handling** - SQLite keeps dead players as spectators; MySQL/proxy setups can use instant Limbo or hybrid timeout.
- **Multiple Revival Methods** - Ritual structures, Revive Skull, or admin commands.
- **Grace Period** - Newbies get protected time (only counts online time).
- **Extra Life Items** - Craftable items for more lives (fully customizable).
- **Flexible Database** - Use built-in SQLite for a single server, or MySQL to sync between Main and Limbo.
- **Limbo Visiting** - Living players can visit dead teammates.
- **In-Game Feedback** - Center-screen titles on death/revive, action-bar reminders in Limbo, a hybrid-mode boss bar countdown and your own lives counter in the tab-list footer (Paper), plus configurable death/revive sounds.

---

## Built-in Revival System

> **Credit:** The revival mechanics—including player head drops, ritual structures, and the Revive Skull are forked from the [Hardcore Revive Mod by JakeCCz](https://modrinth.com/plugin/hardcore-revive-mod).

**Player Head Drops:** When you lose all your lives, your head drops where you died and your coordinates are posted in chat.

**Revival Ritual:**
Build a 3x3x3 beacon-like structure:

- **Bottom:** 4 Soul Sand corners, 4 Stairs at edges, 1 beacon-base block in the center (Gold/Iron/Diamond/Emerald/Netherite block or Beacon). All parts are configurable via the `hrm.*-blocktag` lists in the config.
- **Middle:** 4 Wither Roses on the Soul Sand, 1 Fence on the ore.
- **Top:** Place the dead player's head on the fence to trigger a revival.

**Craftable Items:**

- **Revive Skull:** Right-click to open a GUI menu of dead players and receive their head for rituals.
- **Extra Life:** Right-click to gain +1 life (max cap applies). The recipe is fully customizable.

**Head Effects:**
Wearing a dead player's head grants Health Boost V and Resistance (at the cost of Slowness) to help you deliver it to a ritual safely.

---

## Requirements

- **Minecraft:** 26.X (Spigot, Paper, Purpur, Fabric, Forge, or NeoForge)
- **Java:** 25+
- **Database:** SQLite (built-in, zero setup) OR MySQL/MariaDB (required for multi-server)
- *(Optional)* **Proxy:** Velocity with two backend servers

### Backward Compatibility

- **Supported Versions:** Minecraft 26.X (including 26.1, 26.2, 26.3, 26.4) across Paper/Spigot, Fabric, Forge, and NeoForge.
- **Older Versions:** For Minecraft 1.21.x and earlier, grab previous versions from the [Modrinth Version History](https://modrinth.com/project/Pb03qu6T/versions).

> **Important:** Do NOT enable `hardcore=true` in `server.properties`. Keep it `false` - the plugin natively handles these mechanics.

---

## Quick Start Summary

1. **Download** the plugin and place it in your `plugins/` folder.
2. **Start your server** to generate the `config.yml`.
3. **Select your database:**
   - *Single server:* Set `type: "sqlite"`. Done — ignore the MySQL fields.
   - *Two servers:* Set up one MySQL database, then set `type: "mysql"` and copy the same connection details into both server configs.
4. **If using two servers**, set `is-limbo-server: false` on Main and `true` on Limbo.
5. **Restart and test!**

For the full, detailed step-by-step setup (including proxy configuration and Limbo spawn setting), refer to our **[Quick Start Guide on the Wiki!](https://ssoggysouls.ssoggy.me/quick-start) This is also where you can find other detailed guides about installing, configurating, troubleshooting, and more.**

---

## Complete Documentation

To save space and avoid cluttering this page, the full configuration files, installation steps, and command lists have been moved to our comprehensive wiki.

Please visit the **[SSoggySouls Wiki](https://ssoggysouls.ssoggy.me/)** for:

- [Quick Start Guide](https://ssoggysouls.ssoggy.me/quick-start)
- [Configuration Reference](https://ssoggysouls.ssoggy.me/configuration)
- [Commands & Permissions](https://ssoggysouls.ssoggy.me/commands)
- [Troubleshooting & FAQ](https://ssoggysouls.ssoggy.me/faq)

---

## Credits

- Revival mechanics heavily inspired by and adapted from the [Hardcore Revive Mod](https://modrinth.com/plugin/hardcore-revive-mod) by JakeCCz.
- Author: SSoggyTacoMan
- GitHub: [SSoggyTacoMan/SSoggySouls-for-Hardcore](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore)
