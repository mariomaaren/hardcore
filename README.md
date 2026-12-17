# SSoggySouls

![SSoggySouls Banner](https://cdn.modrinth.com/data/Pb03qu6T/images/48a03bf24103dde408dbbcad653a3936b5f5255a.png)

[![Auto Bump, Build, and Release](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/actions/workflows/auto-release.yml/badge.svg)](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/actions/workflows/auto-release.yml)
[![Continuous Integration](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/actions/workflows/ci.yml/badge.svg)](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/actions/workflows/ci.yml)

**Version 4.6.25** | [Modrinth](https://modrinth.com/project/Pb03qu6T) | [GitHub](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore)

A hardcore lives system mod/plugin for Minecraft 26.X (Supports Spigot, Paper, Purpur, Fabric, Forge, and NeoForge). 1.21.X servers need an older release. When you die enough times, you get exiled to a Limbo server or stuck in spectator mode until your teammates bring you back.

> **Note:** Fabric, Forge, and NeoForge versions are currently in an early testing phase. Expect frequent updates and please report any bugs you find!
>
> **[Complete Documentation Wiki →](https://ssoggysouls.ssoggy.me/)** - Installation guides, configuration reference, commands, troubleshooting, and more!

## Features

- **Lives System** - start with 2 lives (configurable), max out at 5
- **Death Handling** - SQLite keeps dead players in spectator; MySQL/proxy setups can use instant Limbo exile or hybrid timeout
- **Multiple Revival Methods** - ritual structures, Revive Skull item, or admin commands
- **Grace Period** - new players get some breathing room to learn the ropes (only counts online time)
- **Extra Life Items** - craft items to gain more lives (fully customizable recipe)
- **Cross-Server Setup** - MySQL syncs everything between Main and Limbo servers
- **Single Server Mode** - works standalone with SQLite, no proxy or Limbo server needed
- **Auto Transfer** - dead players go to Limbo, revived players come back to Main
- **Limbo Visiting** - living players can visit Limbo to hang with dead teammates
- **Tunable Limbo** - extra commands dead players may run in Limbo (`limbo.allowed-commands`) and a configurable revive-reminder interval (`limbo.reminder-interval-seconds`, `0` = off)
- **In-Game Feedback** - big center-screen titles on death/revive, a periodic action-bar reminder while waiting in Limbo, a live boss-bar countdown during the hybrid revive window, your own lives counter in the tab-list footer (Paper: `main.tab-lives-footer`), and a persistent death counter in `/pstatus` / `/psadmin info` (all customizable in the messages config)
- **First-Join Welcome** - new players are greeted with their starting lives and a `/pstatus` hint (`main.welcome-message`, message key `first-join-welcome`)

## How It Works

SSoggySouls supports two setups:

- **Single-server (SQLite):** Everything runs on one server. Dead players enter spectator mode. No proxy, no extra servers, no MySQL — just drop the plugin in and go.
- **Dual-server (MySQL):** Runs on two servers behind a Velocity proxy: **Main** (where you play) and **Limbo** (where you go when dead). You set up one MySQL database and put the same connection details in both server configs so they share player data.

**Basic flow:**

1. Start with 2 lives (configurable)
2. Each death = -1 life
3. Grace period protects newbies (only ticks down while online)
4. At 0 lives, what happens depends on your death mode (see below)
5. Teammates can revive you with:
   - Ritual structure (3x3x3 beacon with player head)
   - Revive Skull menu (craftable item to pick dead players)
   - `/revive <player>` command (needs permission)
   - Admin commands (`/psadmin revive`)
6. When revived, you auto-teleport back to Main with 1 life (configurable)
7. Revive cooldown (default 30 seconds) stops you from immediately dying again
8. Living players can `/limbo` to visit and `/leavelimbo` to return

## Death Modes

Pick the one that fits your server's vibe:

| Mode | What happens | Good for |
| --- | --- | --- |
| **`hybrid`** | Dead players chill in spectator on Main for 5 minutes. Team has that long to revive them or they get yeeted to Limbo. If they log out and back in, they skip spectator and go straight to Limbo. | Dual-server MySQL setups that want some tension - race against the clock vibes |
| **`spectator`** | Dead players stay on Main as spectators forever until revived. Never get sent to Limbo. | SQLite single-server setups and servers where you want dead people watching their team 24/7 |
| **`limbo`** | Dead? Straight to Limbo. No spectator time. | Hardcore servers that want complete separation |

All modes work with all revival methods:

- HRM ritual structures
- Revive Skull item menu
- `/revive <player>` command
- Admin commands (`/psadmin revive`)

## Built-in HRM (Hardcore Revive Mode)

> **Credit:** The basic revival mechanics (player head drops, ritual structures, and the Revive Skull) are adapted from the excellent [Hardcore Revive Mod by JakeCCz](https://modrinth.com/plugin/hardcore-revive-mod). The advanced Limbo features, obituary tracking, ghost mode, and highly customizable revival rules were ported from the **RevivalPlus DLC by Cera and Jakeccz**.

Comes with a full revival system and an advanced configuration suite (`/revivalconfig`):

### Player Head Drops

- When you lose all your lives, your head spawns where you died
- You get coords in chat so your team knows where to look
- Heads are needed for the revival ritual
- Can disable this in `config.yml` (`hrm.drop-heads: false`)

**Head placement modes** (`hrm.head-place-as-block`):

- **Block mode (default):** Head is placed as a permanent skull block. Scans upward from the death spot to find the first accessible air pocket above solid ground, so dying in lava places the head *above* the lava surface. Can't burn or despawn. Break the block to pick up the skull item, then use it in the revival structure as normal.
- **Item entity mode:** Head drops as a normal item. Use `head-no-despawn: true` to prevent the 5-minute despawn and `head-fireproof: true` to make it survive lava/fire.

**On revival** the plugin automatically removes all copies of the head from the world.

### Revival Ritual Structure

Build a 3x3x3 beacon-ish structure to bring people back:

**How to build:**

- **Bottom (3x3):**
  - 4 Soul Sand at corners
  - 4 Stairs at edges (any stairs)
  - 1 beacon-base block in the middle (Gold/Iron/Diamond/Emerald/Netherite block, or a Beacon)
- **Middle:**
  - 4 Wither Roses on the Soul Sand corners
  - 1 Fence on the ore block
- **Top:**
  - Stick the dead player's head on the fence = revival triggered

**Features:**

- Auto-detects when done (saves to database)
- Can keep or destroy the structure after (`hrm.leave-structure-base`)
- Every part of the structure is configurable via the `hrm.*-blocktag` lists in `config.yml` (or in-game with `/revivalconfig structure`)
- Shows feedback when it works

Can disable in `config.yml` (`hrm.structure-revive: false`)

### Craftable Items

#### Revive Skull

Makes getting dead player heads way easier.

**Recipe (shaped):**

| | | |
| --- | --- | --- |
| Obsidian | Ghast Tear | Obsidian |
| Totem of Undying | Any Skull/Head | Totem of Undying |
| Obsidian | Ghast Tear | Obsidian |

**How to use:**

- Right-click to open a menu
- Shows all dead players
- Click one to get their head
- Use it in the revival ritual

Can disable in `config.yml` (`hrm.revive-skull-recipe: false`)

#### Extra Life Item

Craft to get +1 life (respects max cap).

**Default recipe:**

| | | |
| --- | --- | --- |
| Diamond Block | Emerald Block | Diamond Block |
| Netherite Ingot | Nether Star | Netherite Ingot |
| Gold Block | Emerald Block | Gold Block |

**How to use:**

- Right-click to eat it and gain a life
- Can't use while dead
- Won't go over max lives (default 5)
- Shows success/failure message

**Fully customizable:**

```yaml
extra-life:
  enabled: true
  item-material: "NETHER_STAR"  # Icon displayed in menus
  recipe:
    row1: "DED"  # D = Diamond Block, E = Emerald Block
    row2: "INI"  # I = Netherite Ingot, N = Nether Star
    row3: "GEG"  # G = Gold Block
    ingredients:
      G: "GOLD_BLOCK"
      E: "EMERALD_BLOCK"
      N: "NETHER_STAR"
      D: "DIAMOND_BLOCK"
      I: "NETHERITE_INGOT"
```

Change letters in `row1/row2/row3` and define your own materials in `ingredients`. All Minecraft material names work.

### Head Wearing Effects

- Wear a dead player's head = get Slowness, Health Boost V and Resistance
- Handy for running to revival structures
- Can disable in `config.yml` (`hrm.head-wearing-effects: false`)

## Grace Period

New players get some time to learn before deaths start counting.

**How it works:**

- Configurable grace time (default `"0"` = disabled; set e.g. `"24h"` to protect new players)
- Only counts when online (pauses when offline)
- Deaths during grace don't cost lives
- Shows remaining time in messages
- Admins can set custom grace with `/psadmin grace set <player> <time>` (e.g. `24h`, `1h30m`); if the player already has an active grace period you'll be asked to overwrite, stack, or cancel via `/psadmin confirm`

**Formats:**

- `"24h"` = 24 hours
- `"2h30m"` = 2 hours 30 minutes
- `"90m"` = 90 minutes
- `"0"` = disabled

**Example:** Player with 24h grace plays for 3 hours, logs off, comes back = 21h remaining.

## Limbo Visiting

Living players can check out Limbo using `/limbo`.

**How it works:**

- `/limbo` - teleport to Limbo (needs `ssoggysouls.visit` permission)
- `/leavelimbo` (or `/hub`) - come back to Main
- Living players can go whenever
- Dead players are stuck until revived
- Different welcome messages for visitors vs dead people

## Requirements

- **Minecraft:** 26.X (Spigot, Paper, Purpur, Fabric, Forge, or NeoForge)
- **Proxy:** Velocity (BungeeCord/Waterfall might work but not tested)
- **Database:** SQLite (built-in, for single server) OR MySQL 5.7+ / MariaDB 10.2+ (for 2-server setup)
- **Java:** 25+
- **Servers:** One server (single-server mode) OR two backend servers behind a Velocity proxy (Main + Limbo)

### Backward Compatibility

- **Supported Minecraft Versions:** Minecraft 26.X (including 26.1, 26.2, 26.3, 26.4) across all loaders (Spigot, Paper, Purpur, Fabric, Forge, and NeoForge).
- **Legacy 1.21.x Releases:** If you are running a 1.21.X server, prior releases remain available on [Modrinth Version History](https://modrinth.com/project/Pb03qu6T/versions) and [GitHub Releases](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/releases).

> **Important:** Do NOT enable `hardcore=true` in `server.properties` on either server. Keep it `false`. The plugin handles hardcore stuff internally - if you turn on actual hardcore mode it'll break things. If you already did, either delete your world or look up how to edit the game files.
>
> **Cosmetic Hearts:** The plugin can display hardcore-style hearts on clients (`hardcore-hearts: true` in config) without enabling actual hardcore mode.
>
> **This is inspired by <https://github.com/cerus-mc/hardcore-hearts>.**

## Run Locally

This project uses Gradle with separate platform modules. Use Java 25, then build or run the platform you are working on.

```bash
# Clone and enter the repo
git clone https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore.git
cd SSoggySouls-for-Hardcore

# Build one platform
./gradlew -DonlyPlatform=paper :paper:build
./gradlew -DonlyPlatform=fabric :fabric:build
./gradlew -DonlyPlatform=neoforge :neoforge:build

# Run local dev servers where supported
./gradlew -DonlyPlatform=fabric :fabric:runServer
./gradlew -DonlyPlatform=neoforge :neoforge:runServer

# Run tests for one platform
./gradlew -DonlyPlatform=paper :paper:test
./gradlew -DonlyPlatform=fabric :fabric:test
./gradlew -DonlyPlatform=neoforge :neoforge:test
```

Built JARs are written to each platform's `build/libs/` folder. For Paper, copy `paper/build/libs/*.jar` into a local Paper server's `plugins/` folder and start the server. For Fabric or NeoForge, copy the matching JAR into a local server's `mods/` folder.

Use `-DonlyPlatform=<platform>` when running Gradle locally. It keeps platform-specific Gradle plugins isolated from each other. All four platforms (paper, fabric, forge, neoforge) build on macOS, Linux, and Windows.

## Proxy / Backend Setup

### Important stuff

**Don't install on proxy:**

- This is NOT a proxy plugin
- Only put it on backend servers (Main and Limbo)
- Don't put it in Velocity/BungeeCord/Waterfall plugins folder

**Put it on both servers:**

- Main server (where you play)
- Limbo server (where dead people go)

### Player Info Forwarding

Your proxy needs to forward player info so UUIDs and IPs stay consistent:

**For Velocity:**

```toml
# in velocity.toml
player-info-forwarding-mode = "modern"
```

**For BungeeCord/Waterfall:**

- Enable IP forwarding in BungeeCord's `config.yml`
- Set `bungeecord: true` in `spigot.yml` on both servers
- Configure Paper forwarding if using Paper

### Network Setup

1. Set up one MySQL database (or use an existing one)
2. Put the same database credentials in both server configs
3. Server names in config (`main-server-name` and `limbo-server-name`) must match your proxy config
4. Make sure firewalls let servers talk to database

### Testing

After setup, test everything:

1. Join Main with a test account
2. Die enough to lose all lives
3. Check that you got sent to Limbo
4. Run `/psadmin revive <player>` from Main console
5. Check that you got sent back to Main

> **Note:** BungeeCord/Waterfall not tested but might work. Let us know if you try it! [Open an issue](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/issues)

## Installation

### Step 1: Download

Download the latest release (`SSoggySouls-Paper-4.6.25.jar`) from the [Releases page](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/releases).

### Step 2: Install Plugin

Place `SSoggySouls-Paper-4.6.25.jar` in the `plugins/` folder of **both** servers:

- Main server: `/plugins/SSoggySouls-Paper-4.6.25.jar`
- Limbo server: `/plugins/SSoggySouls-Paper-4.6.25.jar`

### Step 3: Generate Config

Start both servers to generate default `config.yml` files. Stop them after generation.

### Step 4: Configure Database

**Option A: Single Server (SQLite)**
If you are only running one server, just set the database type to `sqlite` in your `config.yml`. No other setup is required!
```yaml
database:
  type: "sqlite"
```

**Option B: 2-Server Setup (MySQL)**
If you are running the Main + Limbo network setup, you need one MySQL database. Set it up once, then put the same connection details in `config.yml` on **both servers**:
```yaml
database:
  type: "mysql"
  host: "localhost"
  port: 3306
  name: "ssoggysouls"        # Your database name
  username: "root"           # Your MySQL username
  password: "your_password"  # Your MySQL password
  pool-size: 5
  table-name: "hardcore_players"
```

**For Pterodactyl users:**

1. Go to your panel → Databases tab
2. Create a new database
3. Use the provided host, port, username, and password in config

### Step 5: Configure Server Roles (2-Server Only)

If you're using a single server with SQLite, skip this step — leave the defaults.

**On Main server (`config.yml`):**

```yaml
is-limbo-server: false
main-server-name: "main"    # Must match your Velocity config
limbo-server-name: "limbo"  # Must match your Velocity config
```

**On Limbo server (`config.yml`):**

```yaml
is-limbo-server: true
main-server-name: "main"    # Must match your Velocity config
limbo-server-name: "limbo"  # Must match your Velocity config
```

### Step 6: Set Limbo Spawn

1. Start the Limbo server
2. Join the Limbo server in-game
3. Stand where you want dead players to spawn
4. Run `/setlimbospawn`
5. Verify spawn location is saved in config

### Step 7: Restart & Test

1. Restart both servers
2. Check console for successful database connection
3. Test the complete death → Limbo → revival flow
4. Check console for any version mismatch warnings

### Step 8: Customize (Optional)

Adjust settings in `config.yml` to match your server's needs:

- Lives settings (`default`, `max-lives`, `on-revive`)
- Death mode (`limbo`, `spectator`, or `hybrid`)
- Grace period duration
- Extra Life recipe
- Messages and colors

The `config.yml` includes detailed comments explaining each setting. If you need help, feel free to reach out via [GitHub Issues](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/issues).

## Config

Highly customizable. Check the generated `config.yml` for everything.

### Important sections

#### Server role

```yaml
# super important - set this right!
is-limbo-server: false    # false on Main, true on Limbo

# must match your proxy config
main-server-name: "main"
limbo-server-name: "limbo"
```

#### Security

```yaml
# Block Limbo OPs from using admin commands (recommended: true)
limbo-op-security-check: true
```

Prevents OP users on the Limbo server from abusing `/revive` and `/psadmin` commands. OPs need the `ssoggysouls.bypass-limbo-op-security` permission to use admin commands on Limbo. See [Permissions](#permissions) for details.

#### Database

For single server, just set `type: "sqlite"` and ignore the rest.

For 2-server setup, set up one MySQL database and copy the same credentials to both configs:

```yaml
database:
  type: "mysql"             # "sqlite" for single server
  host: "localhost"
  port: 3306
  name: "ssoggysouls"
  username: "root"
  password: "CHANGE_ME_SECURE_PASSWORD"              # CHANGE THIS!
  pool-size: 5
  table-name: "hardcore_players"
```

#### Lives System

```yaml
lives:
  default: 2                      # Starting lives for new players
  max-lives: 5                    # Maximum lives cap
  on-revive: 1                    # Lives restored on revival
  grace-period: "0"              # New player protection ("24h", "2h30m", "90m"; "0" disables)
  revive-cooldown-seconds: 30     # Post-revival death protection
```

#### Death Mode

```yaml
main:
  death-mode: "spectator"         # SQLite uses spectator; MySQL can use hybrid | spectator | limbo
  hybrid-timeout-seconds: 300     # Timeout for hybrid mode (5 min)
  spectator-on-death: false       # Put in spectator before Limbo
  detect-hrm-revive: true         # Auto-detect ritual structure revivals
  send-to-limbo-delay-ticks: 20   # Delay before Limbo transfer (1 sec)
```

#### HRM Features

```yaml
hrm:
  enabled: true                   # Master HRM toggle
  drop-heads: true                # Drop player heads on death
  death-location-message: true    # Send death coords to player
  structure-revive: true          # Enable 3x3x3 ritual structures
  leave-structure-base: true      # Don't destroy structure after revive
  head-wearing-effects: true      # Slowness/Health Boost/Resistance when wearing heads
  revive-skull-recipe: true       # Enable Revive Skull crafting
```

#### Extra Life Item

```yaml
extra-life:
  enabled: true
  item-material: "NETHER_STAR"    # Icon in menus
  recipe:
    row1: "DED"                   # D=Diamond, E=Emerald, D=Diamond
    row2: "INI"                   # I=Netherite, N=Nether Star, I=Netherite
    row3: "GEG"                   # G=Gold, E=Emerald, G=Gold
    ingredients:
      G: "GOLD_BLOCK"
      E: "EMERALD_BLOCK"
      N: "NETHER_STAR"
      D: "DIAMOND_BLOCK"
      I: "NETHERITE_INGOT"
```

**To customize:** Change letters in rows and define materials in ingredients. All Minecraft material names work!

#### Limbo Spawn

```yaml
limbo:
  check-interval-seconds: 3       # How often to check for revivals
  spawn:
    world: "world"
    x: 0.5
    y: 65.0
    z: 0.5
    yaw: 0.0
    pitch: 0.0
```

Use `/setlimbospawn` in-game to set this automatically.

#### Additional Options

```yaml
check-for-updates: true          # Check for new versions (GitHub releases)
hardcore-hearts: true            # Display hardcore hearts cosmetically
debug: false                     # Enable debug logging (dev only)
```

### Messages Customization

All messages support Minecraft color codes (`&a`, `&c`, `&l`, etc.):

```yaml
messages:
  prefix: "&8[&4☠&8] &r"
  death-life-lost: "&cYou lost a life! &7Remaining: &e%lives%"
  death-last-life: "&c&l⚠ FINAL WARNING! &cYou are on your last life. Be careful!"
  revive-success: "&a&l✦ REVIVED! &aReturning to the world of the living..."
  # ... many more customizable messages
```

Variables you can use:

- `%lives%` - Player's current lives
- `%player%` - Player name
- `%timeout%` - Timeout duration (hybrid mode)
- `%time_remaining%` - Grace period remaining
- `%max%` - Maximum lives

## Commands

### Player Commands

| Command | Description | Permission | Aliases |
| --- | --- | --- | --- |
| `/pstatus [player]` | Check your or another player's lives, death status, and grace period | `ssoggysouls.status` (default: true) | - |
| `/revive <player>` | Revive a dead player and return them from Limbo | `ssoggysouls.revive` (default: op) | - |
| `/limbo` | Visit the Limbo server as a living player | `ssoggysouls.visit` (default: true) | `/visitlimbo` |
| `/leavelimbo` | Return from Limbo to Main (visitors only) | `ssoggysouls.visit` (default: true) | `/hub` |

### Admin Commands

| Command | Description | Permission |
| --- | --- | --- |
| `/psadmin lives <player> <amount>` | Set a player's life count | `ssoggysouls.admin` |
| `/psadmin revive <player>` | Revive a dead player (same as `/revive`) | `ssoggysouls.admin` |
| `/psadmin kill <player>` | Force-kill a player (sets lives to 0; final-death mode applies) | `ssoggysouls.admin` |
| `/psadmin grace set <player> <time>` | Set custom grace period (e.g. `1h30m`, `24h`) | `ssoggysouls.admin` |
| `/psadmin grace remove <player>` | Remove a player's grace period | `ssoggysouls.admin` |
| `/psadmin reset <player>` | Reset player to defaults (default lives, clear grace, zero deaths) | `ssoggysouls.admin` |
| `/psadmin info <player>` | View detailed player data (UUID, lives, status, online, grace, first join, last death) | `ssoggysouls.admin` |
| `/psadmin reload` | Reload configuration from disk | `ssoggysouls.admin` |
| `/psadmin debug [on|off]` | Toggle debug logging (persisted, admin-logged) | `ssoggysouls.admin` |
| `/psadmin version` | Show plugin version, server mode, database type, debug state | `ssoggysouls.admin` |
| `/psadmin help` | Show the admin command list | `ssoggysouls.admin` |
| `/psadmin confirm <overwrite|stack|cancel>` | Answer a pending grace-period confirmation | `ssoggysouls.admin` |
| `/psetlives <player> <amount>` | Legacy command - set player's lives (use `/psadmin lives` instead) | `ssoggysouls.admin` |
| `/revivalconfig` | Configure DLC revival mechanics in-game (structure/gamerule/timer) | `revivalplus.commands` |
| `/adminlog [lines]` | View the admin action log (default last 15 lines) | `ssoggysouls.adminlog` or `admin-log` whitelist |
| `/trust <action> [player]` | Manage who can see your death location | `ssoggysouls.trust` (default: true) |
| `/deathlist [player]` | Show public death locations (alias: `/obituaries`) | `ssoggysouls.deathlist` (default: true) |
| `/ghostmode [player]` | Toggle ghost mode for dead players | `revivalplus.commands` |
| `/setlimbospawn` | Set Limbo spawn to your current location | `ssoggysouls.admin` |

**Aliases:** `/psadmin` can also be used as `/psa`

### Command Examples

```bash
# Check a player's status
/pstatus YourUsername
# Output: You have 2 lives remaining (3 deaths).

# Revive a dead player
/revive YourUsername
# or
/psadmin revive YourUsername

# Give a player extra lives
/psadmin lives set YourUsername 5

# Set a 48-hour grace period
/psadmin grace set NewPlayer 48h

# Force-kill a player for testing
/psadmin kill TestPlayer

# View detailed player information
/psadmin info YourUsername
# Shows: UUID, username, lives, death status, join time, grace period, last seen

# Reset a player's data
/psadmin reset YourUsername
# Resets to default lives, clears grace period

# Reload configuration
/psadmin reload
```

## Permissions

| Permission | Description | Default |
| --- | --- | --- |
| `ssoggysouls.admin` | Full admin access | op |
| `ssoggysouls.revive` | Can revive dead players | op |
| `ssoggysouls.status` | Can check player status | true |
| `ssoggysouls.visit` | Can visit Limbo as a living player | true |
| `ssoggysouls.bypass` | Bypass all death mechanics | false |
| `ssoggysouls.adminlog` | View the admin action log | op |
| `ssoggysouls.trust` | Manage trust list for death locations | true |
| `ssoggysouls.deathlist` | View public death locations | true |
| `revivalplus.commands` | Use `/revivalconfig` and `/ghostmode` | op |
| `ssoggysouls.bypass-limbo-op-security` | Allow OPs to use admin commands on Limbo server | false |

### Limbo OP Security

**Important:** By default, OP users on the Limbo server are blocked from using `/revive` and `/psadmin` commands to prevent abuse. This stops someone who only has OP on the Limbo server from messing with player data.

**How it works:**

- **Main server:** Admin commands work normally (OP or explicit permissions)
- **Limbo server:** OP users are blocked unless they're whitelisted or have bypass permission
- **Console:** Always works on both servers

**To allow an OP to use admin commands on Limbo (choose one):**

**Option 1: Whitelist (Easiest - no permissions plugin needed)**

```yaml
# In config.yml
limbo-trusted-admins:
  - "069a79f4-44e9-4726-a5be-fca90e38aaf5"  # Your UUID (recommended)
  - "YourUsername"                           # Or username
```

Then run `/psadmin reload` from the **console** or an already whitelisted/bypass-enabled admin, or restart the server, to apply changes.

**Option 2: Using LuckPerms**

```bash
/lp user <player> permission set ssoggysouls.bypass-limbo-op-security true
```

**Option 3: Remove OP and use explicit permissions**

```bash
/deop <player>
/lp user <player> permission set ssoggysouls.admin true
```

This security check can be disabled with `limbo-op-security-check: false` in config (not recommended).

## Troubleshooting

### Players aren't being transferred to Limbo

- Check that `is-limbo-server` is set correctly on both servers (false on Main, true on Limbo)
- Verify both servers use identical database credentials
- Confirm `main-server-name` and `limbo-server-name` match your proxy config
- Check Velocity/proxy player forwarding is enabled
- Look for errors in console related to database connection or BungeeCord messaging

### Revivals aren't working

- Ensure HRM is enabled: `hrm.enabled: true` and `hrm.structure-revive: true`
- Check revival structure is built correctly (see structure guide above)
- Verify `detect-hrm-revive: true` in Main server config
- Try manual revival with `/revive <player>` to test database connectivity
- Check both servers can access the shared MySQL database

### Players lose lives during grace period

- Check grace period is configured: `grace-period: "24h"` (not `"0"`)
- Grace period counts only online time - verify with `/pstatus <player>`
- If player joined before enabling grace, use `/psadmin grace set <player> <time>` to set manually

### Admin commands not working on Limbo server

- This is normal security behavior! OPs are blocked on Limbo by default
- Grant bypass permission: `/lp user <player> permission set ssoggysouls.bypass-limbo-op-security true`
- Or disable the security check: `limbo-op-security-check: false` in config (not recommended)
- Console commands always work
- See [Permissions](#permissions) section for full details

### Version mismatch warnings

- Both servers MUST run the same SSoggySouls version
- Download the same `.jar` file for both Main and Limbo
- Check console logs for version numbers
- Update both servers simultaneously

### Database connection errors

- Verify MySQL/MariaDB is running and accessible
- Test database credentials with MySQL client
- Check firewall rules allow backend servers to reach database
- For Pterodactyl: Use the database host from the panel, not "localhost"
- Ensure database exists (create it if needed)

### Players reconnecting go straight to Limbo (hybrid mode)

- This is intended behavior! In hybrid mode, disconnecting while dead skips spectator timeout
- If you want dead players to stay as spectators forever, use `death-mode: "spectator"`

### Extra Life items not working

- Confirm `extra-life.enabled: true`
- Check recipe is valid (all material names must be correct)
- Verify player doesn't have max lives already
- Can't use while dead, player must be alive

### Hardcore hearts not showing

- Enable in config: `hardcore-hearts: true`
- Requires client mod support or resource pack (cosmetic only)
- Does not affect gameplay - lives system works regardless

### Getting help

If issues persist:

1. Enable debug mode: `debug: true` in config
2. Restart servers and reproduce the issue
3. Check console logs for errors
4. [Open an issue](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/issues) with:
   - SSoggySouls version
   - Minecraft version
   - Proxy type (Velocity/BungeeCord)
   - Relevant config sections
   - Console errors/logs

## Update Checking

SSoggySouls includes automatic update checking via the GitHub releases API (downloads stay on Modrinth):

- Checks for new versions on startup and re-checks every 6 hours (no restart needed)
- Displays update notifications in console and in-game to OPs/admins on join
- Can be disabled: `check-for-updates: false`
- Does not auto-update - manual download required

## Changelog

### v4.6.26

**What's Changed:**

- **Minecraft 26.4 support** - All four platforms now target Minecraft 26.4. The new serializable command graph required migrating loader commands to `StringArgument`/`IntegerArgument`, serializable suggestion providers (`SuggestLiteralString` plus server-only suggestions for dynamic player/config lists), and `Commands.hasPermission(PermissionCheck)` predicates. Minecraft 26.4 also removed `SharedSuggestionProvider`, moved its command pipeline to `ParseBox.Result` (updating the Fabric limbo command mixin and the Forge/NeoForge `CommandEvent` listeners), changed the `Slot` constructor in tests, and removed Forge's global `MinecraftForge.EVENT_BUS` (Forge listeners now register on each event's EventBus 7 bus). NeoForge pickup handling now listens on `ItemEntityPickupEvent.Post`, and NeoForge 26.4 mod metadata uses `iconFile`.
- **Loader packaging & runtime fixes** - NeoForge jars now actually include the shared `common` classes, the Forge fat jar no longer shades HikariCP's `module-info.class` or `slf4j-api` (which caused a module-layer split-package crash on startup), MySQL connections set the driver class explicitly, and `/revivalconfig <group>` without a key returns the missing-args message instead of throwing on loaders.
- **Full cross-platform message parity** - Every remaining hardcoded player-facing string (admin commands, admin log, DLC `/trust` `/deathlist` `/ghostmode` `/revivalconfig`, ritual errors, Limbo security blocks, usage hints, item lore, skull-menu titles) is now a configurable message key on Paper, Fabric, Forge and NeoForge, guarded by an expanded cross-platform parity test (495 tests green).
- **`/psadmin` polish on all platforms** - New `version` and `help` subcommands, clickable usage output, `/psadmin info` parity (online status, grace state, first join, last death with identical field order and timestamp format), `/deathlist [player]` filter on loaders, a clear invalid-time message for `grace set`, a click-to-copy UUID line, a full `/psadmin help` panel with per-subcommand descriptions, and duration suggestions for `grace set <time>`.
- **First-join welcome + join status reminder** - `main.welcome-message` (default on) greets new players with their starting lives and a `/pstatus` hint on all platforms; opt-in `main.join-status-message` reminds returning players of their lives/grace/dead status on every join.
- **Death/revive feedback parity** - Dead players rejoining or being exiled to Limbo now get the YOU HAVE FALLEN title + sound on every platform; loaders post click-to-copy death coordinates on every death (not just final death); revive-skull menus show head lore and play the pickup sound on loaders too.
- **Hybrid revive window UX (Paper)** - Live action-bar countdown plus a real-time boss-bar countdown (`main.hybrid-bossbar: true`, color via `main.hybrid-bossbar-color`, `hybrid-bossbar-title` message).
- **Lives in the tab list (Paper)** - Each player sees their own lives count (or "Dead — waiting for a revive") in the tab-list footer via `main.tab-lives-footer`, customizable through the `tab-footer-alive` / `tab-footer-dead` messages; updated on join, death, revive and admin life changes.
- **Death counter** - every death increments a persistent `deaths` column (auto-migrated on existing databases), shown as `(%deaths% deaths)` in `/pstatus` output and `/psadmin info` on all platforms; `/psadmin reset` zeroes it.
- **`/psadmin info` also shows post-revive protection** - a "Revive protection: X remaining" line appears for living players with an active cooldown (new `admin-info-cooldown` message), on all platforms.
- **`/pstatus` shows post-revive protection** - checking yourself while the revive cooldown is active adds a "Revive protection: X remaining" line (new `status-self-cooldown` message) on all four platforms.
- **`/pstatus` self vs other wording** - First-person "You have X lives" when checking yourself, third-person for other players, on all platforms; the dead-status line no longer hardcodes "(Limbo)" when your death mode is spectator/hybrid.
- **`/revive` tab-completion parity (loaders)** - Fabric/Forge/NeoForge now suggest dead (spectator) players first, then everyone else alphabetically, matching Paper.
- **Sorted tab-completion on loaders** - player-name suggestions in `/revive`, `/psetlives`, `/psadmin`, `/trust`, `/deathlist` and `/ghostmode` on Fabric/Forge/NeoForge are now sorted case-insensitively, matching Paper.
- **Background DB tasks never fail silently (loaders)** - last-seen writes, respawn death checks and both revive-skull DB lookups on Fabric/Forge/NeoForge now log failures with context instead of dropping them.
- **Background DB tasks never fail silently (Paper)** - periodic Limbo/main revive checks, join/move death checks and the ritual revive check now log failures with context instead of dropping them.
- **No more silent command failures** - if the database errors while handling a command on any platform, the sender now gets the configurable `command-error-database` message (and the console gets a stack trace) instead of the command quietly doing nothing.
- **Security & audit** - Blocked Limbo OP command attempts are now written to `admin.log` (viewable in-game via `/adminlog`); `/psadmin reload` and `/revivalconfig reload` also reload the message map; command denial messages are configurable (`no-permission`) for every command — Paper now checks `pstatus`/`limbo`/`leavelimbo`/`revivalconfig`/`trust`/`deathlist`/`ghostmode` in code instead of hardcoded `plugin.yml` permission messages.
- **Dependency refresh** - Paper API 26.4.build.71-alpha (the latest 26.4 build; Paper has not shipped a 26.4 stable build yet), Fabric API 0.169.4+26.4, Fabric Loader 0.20.1, Loom 1.20.2, Mod Menu 22.0.0-rc.1, fabric-permissions-api 0.7.2, Forge 67.0.6, NeoForge 26.4.0.34-beta, ForgeGradle 7.0.42, ModDev 2.0.150 — all verified with full builds and tests.
- **Performance** - Username index on the players table (SQLite and MySQL), `DeathStatusCache` eviction capped at 10k entries, DLC file persistence moved off the main thread, no main-thread `sendMessage` or blocking Mojang lookups in command/tab paths.
- **Loader config screen (Fabric modmenu)** - the in-game config screen now also toggles Drop Heads, Head Place As Block, Death/Revive Sounds, Ghost Mode Particles, Update Checks, Welcome Message and Join Status Reminder (new `setDeathSound`/`setReviveSound`/`setWelcomeMessage`/`setJoinStatusMessage` accessors on all loader ConfigManagers). The screen also cycles the revive-reminder interval (OFF/5s/15s/30s/60s).
- **Bug fixes** - Paper's ghost-mode leash now throttles its sound/chat feedback to 1x per 2s (like the loaders) while still pulling the player back every tick — no more chat spam while out of range; loader death-screen relog no longer leaves a stale pending-death marker; atomic guarded life decrement so a concurrent Limbo revive can't be clobbered by a stale death write; existing `config.yml` files auto-merge new keys on upgrade; player/world names escaped before MiniMessage rendering; loaders now close the database pool on server shutdown (SQLite WAL checkpointed cleanly); Paper clears hybrid revive-window boss bars on plugin disable/reload and re-shows them after a mid-window relog; Paper admin `/revive` and ritual-structure revives now grant the post-revive protection cooldown like the loaders and the spectator-detect path.
- **Release readiness** - Modrinth changelog is auto-generated from `git log` since the last tag; Forge/NeoForge jars embed the mod icon; plugin.yml and loader mod metadata carry Modrinth/GitHub links; the docs site (commands, configuration, FAQ, troubleshooting) is updated to match.
- **Grace-period confirmation on loaders** - `/psadmin grace set` on a player with an active grace period now asks first (clickable `[Overwrite] [Stack] [Cancel]` buttons + `/psadmin confirm <overwrite|stack|cancel>`, 2-minute expiry) instead of silently overwriting, matching Paper; `grace remove` says when no grace is active; bare `/psadmin grace` and `grace set <player>` now show clickable usage lines.
- **Configurable item names** - Extra Life / Revive Skull / player-head item names are now message keys (`extralife-name`, `skull-item-name`, `head-item-name`) on all four platforms.
- **Lives config sanity checks** - negative `lives.default`/`lives.on-revive` are clamped to 0, `lives.max-lives` below 1 is raised to 1, and `default > max` logs a warning, on all four platforms.
- **MySQL config clamps** - `database.port` outside 1-65535 falls back to 3306 and `database.pool-size` below 1 falls back to 1 (with a logged warning), via testable `clampPort`/`clampPoolSize` helpers.
- **Shared version comparison** - the update checker's `isNewerVersion` logic moved from four duplicated copies into common `VersionUtil`, now unit-tested once for all platforms.
- **Limbo OP bypass parity** - Forge and NeoForge now honor the `ssoggysouls.bypass-limbo-op-security` permission node (via a vanilla `Permission.Atom`) like Fabric and Paper already did, and the block hint's click-to-copy now copies the permission node instead of the config key.
- **Admin log parity + rotation everywhere** - sanitizing, entry formatting, and the 5 MB rotation to `admin.log.1` moved into common `AdminLog` (unit-tested); Fabric/Forge/NeoForge previously grew `admin.log` without bound.
- **`/adminlog` sees rotated history** - when `admin.log` has fewer lines than requested, the rest is read from the `admin.log.1` backup, on all platforms.
- **Startup warning for blank proxy server names** - in dual-server mode, a blank `main-server-name`/`limbo-server-name` (loaders: `mainServerName`/`limboServerName`) now logs a clear warning on all four platforms instead of failing transfers silently.
- **Dead-player revive reminder everywhere** - the `limbo.reminder-interval-seconds` action-bar reminder now also reaches dead spectators on Main (Paper) and ghost-mode players on Main (Fabric/Forge/NeoForge), not just Limbo exiles.
- **Configurable Limbo reminder interval** - `limbo.reminder-interval-seconds` (loaders: `"limboReminderIntervalSeconds"`) sets how often dead players see the action-bar revive reminder; `0` disables it, on all four platforms.
- **Configurable Limbo command whitelist** - `limbo.allowed-commands` (loaders: `"limboAllowedCommands"`) lets dead players run extra commands in Limbo (e.g. `/home`, `/deathlist`) on top of the built-in list, on all four platforms; applies on `/psadmin reload`.
- **`/psadmin help` on Paper** - the full help panel is now also reachable via `/psadmin help`, matching the loaders.
- **Wrong-server guards (Paper)** - `/limbo` on Limbo and `/leavelimbo` on Main now report `limbo-not-in-limbo` instead of transferring, matching the loaders.
- **Friendly wrong-server errors (Paper)** - `/limbo`, `/leavelimbo` and `/setlimbospawn` are registered on both server roles, so the wrong server gets a clear message instead of a silent no-op.
- **`/setlimbospawn` is Limbo-only on all platforms** - running it on Main is rejected (`not-limbo-server`) instead of writing Main's world into `limbo.spawn`.

**Full Changelog:** [v4.6.25...v4.6.26](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/compare/v4.6.25...v4.6.26)

### v4.6.25

**What's Changed:**

- **Crash fix** - Shutting down a Limbo server no longer throws `ExceptionInInitializerError`: the DLC ghost-mode enum no longer builds its storage from a null client, and `RevivalPlus.disable()` is hardened so one failing shutdown can't abort the rest.
- **Death/revive titles** - Big center-screen titles on all platforms: `LIFE LOST` (with lives left), `FINAL WARNING`, `YOU HAVE FALLEN` on death, and `REVIVED` on every revive path. New configurable `title-*` message keys.
- **Limbo UX** - Dead players in Limbo now get a periodic action-bar reminder (`limbo-reminder`) so the wait doesn't feel like a soft-lock.
- **Sounds & death coords** - Configurable `death-sound` / `revive-sound` (Paper: `hrm.*`, loaders: `deathSound`/`reviveSound`) play a dramatic wither sound on final death and a level-up sound on revive.
- **Loaders parity** - Fabric/Forge/NeoForge now also post click-to-copy death coordinates on final death (`deathLocationMessage` config, default on).
- **Config** - Removed the dead duplicate `hrm.head-effects` key (the live option is `hrm.head-wearing-effects`); the ritual "structure incomplete" message is now configurable on Paper too and explains the expected layout.
- **Mod icons** - Forge and NeoForge jars now embed the mod icon (`logoFile`), matching Fabric.
- **First-join welcome** - New players get a configurable welcome with their starting lives and a `/pstatus` hint on all platforms (`main.welcome-message` / `first-join-welcome`); loaders also now show the grace-period notice on first join, matching Paper.
- **Richer `/pstatus`** - dead-player status now includes when they died, and loaders tell you when *you* are dead instead of just showing 0 lives.
- **Revive-skull menu parity** - loader GUIs now show the same head lore (status, death time, click hint) and pickup sound as Paper.
- **Periodic update checks** - all platforms re-check for new releases every 6h (not just at startup), so OPs get the in-game update notice without a restart.
- **Hybrid countdown** - in hybrid death mode, Paper shows a live action-bar countdown of the remaining revive window (configurable `hybrid-countdown`).
- **Configurable DLC commands** - the loaders' `/trust`, `/deathlist`, `/ghostmode` and `/revivalconfig` output now goes through the message map too (`trust-*`, `deathlist-*`, `ghostmode-*`, `config-*` keys), via a small provider hook in common; the same keys exist on Paper.
- **More loader parity** - `/psadmin info` shows online/grace/first-join, `/pstatus` shows grace and death time, `/psadmin kill` plays the final-death title+sound, dead players get the full LIMBO welcome banner.
- **Configurable item lore** - dropped heads, Revive Skull and Extra Life lore are message keys on all platforms (`head-lore-*`, `skull-item-lore-*`, `extralife-lore-*`).
- **Perf & fixes** - username index on the players table (SQLite/MySQL); `/deathlist <player>` header shows the player name instead of the UUID.
- **Join status reminder** - opt-in `main.join-status-message` shows returning players their lives/grace/dead status on every join (all platforms).
- **`/psadmin version`** - quick version/mode/database/debug report on all platforms (handy for bug reports).
- **Smarter ritual feedback** - an incomplete revival structure now lists exactly which parts are missing (all platforms, `revival-structure-missing`).
- **Limbo welcome parity** - loaders now show the same detailed multi-line "LIMBO" welcome as Paper when a dead player arrives.
- **Configurable messages** - All remaining hardcoded admin/ritual/permission strings on every platform are now message keys (e.g. `admin-info-*`, `admin-debug-*`, `adminlog-*`, `no-permission`, `security-limbo-op-*`, `death-location`, `revive-broadcast`); a new cross-platform parity test fails the build if a used key is missing from a platform's defaults.

**Full Changelog:** [v4.6.24...v4.6.25](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/compare/v4.6.24...v4.6.25)

### v4.6.24

**What's Changed:**

- **Cross-server race fix** - Life loss is now an atomic guarded DB update, so a revive done on the Limbo server can no longer be clobbered by a death resolving on Main (and vice versa).
- **Performance** - Admin log writes, DLC `deaths.yml`/`social.yml`/`stats` persistence, and loader properties saves no longer do file I/O on the main/server thread; ghost-leash chat/sound feedback is throttled instead of spamming every tick.
- **Thread safety** - Command feedback messages are always sent on the main thread (Paper) and limbo command blocking no longer double-prints on Fabric.
- **UX** - OPs/admins now get an in-game update notification with a clickable Modrinth link on join (all platforms); `/ghostmode` and `/deathlist` report the exact player that wasn't found; revive-skull heads drop at your feet instead of vanishing when your inventory is full; player names are escaped before chat rendering.
- **Fixes** - `DeathStatusCache` no longer grows unbounded; corrupt stored stat values repair to 0 instead of poisoning stats; null-safe limbo join checks; existing `config.yml` files now automatically gain new default keys on upgrade (previously new message/option keys stayed missing).

**Full Changelog:** [v4.6.23...v4.6.24](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/compare/v4.6.23...v4.6.24)

### v4.6.23

**What's Changed:**

- **Head drop config options** - Added `head-place-as-block`, `head-no-despawn`, and `head-fireproof` to `config.yml` so you can control exactly how heads behave on death. See [Head Mechanics](#player-head-drops) for details.
- **SQLite support** - You can now run the plugin without MySQL. Set `database.type: "sqlite"` and it uses a local database file instead. MySQL still works for the two-server networked setup, SQLite is just for single-server.
- **Admin Abuse Logging** - Admin command usage gets logged to a file now. Use `/adminlog` to view it in-game. Access via the `config.yml` whitelist or `ssoggysouls.adminlog` permission.
- **Auto-build workflow** - GitHub Actions now builds the JAR automatically on every push.
- **Rename: PolarSouls to SSoggySouls** - Finished renaming everything internally. No config changes needed.

**Full Changelog:** [v1...v4.6.25](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/compare/v1...v4.6.25)

## Credits

- **Revival mechanics** forked from [JakeCCz's Hardcore Revive Mod](https://modrinth.com/plugin/hardcore-revive-mod)
- **Author:** SSoggyTacoMan and GitHub Copilot for some bug fixes
- **License:** GPL-3.0

## Contributing

Issues, suggestions, and pull requests are welcome!

- Report bugs: [GitHub Issues](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/issues)
- Feature requests: [GitHub Issues](https://github.com/SSoggyTacoMan/SSoggySouls-for-Hardcore/issues)

## License

This project is licensed under the GNU General Public License v3.0 (GPL-3.0).

See the [LICENSE](LICENSE) file for full details.

(note: if you’re wondering why most commits are from one day, I rewrote the history cuz it was terrible)
