---
layout: default
title: Configuration Reference
---

# Configuration Reference

Complete guide to configuring SSoggySouls to match your server's needs.

## Table of Contents

1. [Overview](#overview)
1. [Server Role](#server-role)
1. [Security Settings](#security-settings)
1. [Database Configuration](#database-configuration)
1. [Lives System](#lives-system)
1. [Death Modes](#death-modes)
1. [Limbo Settings](#limbo-settings)
1. [HRM Features](#hrm-features)
1. [Extra Life Item](#extra-life-item)
1. [Messages & Colors](#messages--colors)
1. [Advanced Options](#advanced-options)

## Overview

SSoggySouls uses a `config.yml` file that is automatically generated when you first run the plugin. This file is highly customizable and includes detailed comments explaining each setting.

**Location:** `plugins/SSoggySouls/config.yml` on both servers

> **Upgrades:** On startup, SSoggySouls automatically adds any *new* default keys to your existing `config.yml` (your current values are never overwritten). New message/option keys introduced by an update will never be missing.

> **Important:** After editing the config file, either:
>
> - Restart both servers, or
>
> - Run `/psadmin reload` to reload without restart (some changes may require restart)

______________________________________________________________________

## Fabric Mod Configuration

The Fabric version of SSoggySouls uses a `ssoggysouls.json` file for configuration.

**Location:** `config/ssoggysouls.json`

> **Note:** Configuration options mirror the Bukkit version but use JSON format with camelCase keys — e.g. Paper's `hrm.drop-heads` is `"dropHeads": true` here, `lives.default` is `"defaultLives"`, `database.type` is `"databaseType"`. You can edit this file manually while the server is stopped.

______________________________________________________________________

## Forge & NeoForge Mod Configuration

The Forge and NeoForge versions of SSoggySouls use a `ssoggysouls.json` file for configuration.

**Location:** `config/ssoggysouls.json`

> **Note:** Configuration options are designed to be consistent across all versions (Bukkit, Fabric, Forge, and NeoForge). You can edit these files manually while the server is stopped.
>
> **Note:** Fabric, Forge, and NeoForge versions are currently in an early testing phase. Expect frequent updates and please report any bugs you find!

______________________________________________________________________

## Server Role

These settings identify what role each server plays in your network.

### Main Server Configuration

```yaml

# CRITICAL: Set this correctly!

is-limbo-server: false    # This is the Main server (survival)

# Must match your Velocity/proxy configuration

main-server-name: "main"     # Name of Main server in proxy config

limbo-server-name: "limbo"   # Name of Limbo server in proxy config

```

### Limbo Server Configuration

```yaml

# CRITICAL: Set this correctly!

is-limbo-server: true     # This is the Limbo server (purgatory)

# Must match your Velocity/proxy configuration

main-server-name: "main"     # Name of Main server in proxy config

limbo-server-name: "limbo"   # Name of Limbo server in proxy config

```

> **Tip:** The server names must exactly match the server names in your `velocity.toml` file.

______________________________________________________________________

## Security Settings

### Limbo OP Security Check

```yaml
limbo-op-security-check: true  # Prevent Limbo-only OPs from using admin commands

```

**Important Security Feature:** This setting prevents a critical security vulnerability where users with OP status **only on the Limbo server** could execute privileged commands like `/revive` and `/psadmin`.

#### Why This Matters

If you give someone OP on the Limbo server (for example, to manage the Limbo world), they could potentially:

- Revive any dead player using `/revive <player>`

- Modify player lives with `/psadmin lives`

- Force-kill players with `/psadmin kill`

- Grant grace periods with `/psadmin grace`

- Reset player data with `/psadmin reset`

#### How It Works

When enabled (recommended), this security check will:

1. **Block** all OP users on the Limbo server from executing admin/revive commands

1. **Allow** OP users with the bypass permission `ssoggysouls.bypass-limbo-op-security`

1. **Allow** non-OP users with explicit permission nodes

1. **Allow** commands on the Main server regardless of how permissions are granted

1. **Allow** console to always execute commands

#### Granting Proper Permissions

To allow a user to execute admin commands on the Limbo server, you have three options:

### Option 1: Use the Whitelist (Easiest - No permissions plugin required)

```yaml

# In config.yml

limbo-trusted-admins:
  - "069a79f4-44e9-4726-a5be-fca90e38aaf5"  # UUID format (recommended)

  - "YourUsername"                          # Username format also works

```

- UUIDs are recommended (won't break if player changes name)

- Usernames are easier to manage

- No permissions plugin required

- After editing config.yml, apply changes by running `/psadmin reload` from the server console or from an already bypassed/whitelisted account, or by restarting the server

### Option 2: Grant bypass permission (requires LuckPerms or similar)

```text

# Allows OP users to execute commands on Limbo server

/lp user <player> permission set ssoggysouls.bypass-limbo-op-security true

```

### Option 3: Grant explicit permissions without OP

```text

# Remove OP status first, then grant explicit permissions

/deop <player>

# For revival commands:

/lp user <player> permission set ssoggysouls.revive true

# For all admin commands:

/lp user <player> permission set ssoggysouls.admin true

```

> **Tip:** Use Option 1 (whitelist) if you don't have a permissions plugin installed. It's the simplest and works out-of-the-box.

#### Disabling the Security Check

```yaml
limbo-op-security-check: false  # NOT RECOMMENDED

```

Set to `false` only if:

- You trust all OPs on your Limbo server completely

- You have other security measures in place

- You're testing the plugin in a development environment

> **Security Recommendation:** Keep this enabled (`true`) in production environments.

______________________________________________________________________

## Database Configuration

This plugin supports two types of databases:

### 1. SQLite (Local - Single Server)

Ideal for standard, single-server setups. No extra setup required. Data is stored locally.

```yaml
database:
  type: "sqlite"
```

### 2. MySQL (Network - 2-Server Setup)

REQUIRED if you are using the true 2-server (Main + Limbo) functionality.
Both servers must use **identical** database credentials or player records will be split!

```yaml
database:
  type: "mysql"
  host: "localhost"              # Database host
  port: 3306                     # Database port (default: 3306)
  name: "ssoggysouls"             # Database name
  username: "root"               # MySQL username
  password: "CHANGE_ME_SECURE_PASSWORD"           # MySQL password - CHANGE THIS!
  pool-size: 5                   # Connection pool size
  ssl-mode: "VERIFY_IDENTITY"    # MySQL SSL mode (PREFERRED/VERIFY_IDENTITY etc.)
  max-pool-size: 1               # Extra emergency pool connections (usually 0-1)
  table-name: "hardcore_players" # Table name (default is fine)
```

### Pool Size Recommendations

- **Small servers (1-20 players):** 5

- **Medium servers (20-50 players):** 10

- **Large servers (50+ players):** 15-20

### For Pterodactyl Hosting

Use the database host provided by your hosting panel, not "localhost":

```yaml
database:
  host: "db-pterodactyl.c9akciq32cpl.us-east-1.rds.amazonaws.com"
  port: 3306
  name: "s123_ssoggysouls"
  username: "u123_admin"
  password: "your_secure_password"

```

______________________________________________________________________

## Lives System

Configure how the lives mechanic works.

```yaml
lives:
  default: 2                      # Starting lives for new players

  max-lives: 5                    # Maximum lives cap

  on-revive: 1                    # Lives restored when revived

  grace-period: "0"              # New player protection period ("24h", "2h30m", "90m"; "0" = disabled)

  revive-cooldown-seconds: 30     # Post-revival death protection (shown in /pstatus and /psadmin info while active)

```

### Default Lives

```yaml
default: 2

```

Starting number of lives for newly joined players. Common values:

- `1` - Hardcore (one life)

- `2` - Standard (two lives)

- `3` - Casual (three lives)

### Maximum Lives

```yaml
max-lives: 5

```

The highest number of lives a player can have. They cannot use extra life items or commands to exceed this cap.

### Lives on Revival

```yaml
on-revive: 1

```

How many lives a dead player gets back when revived. Options:

- `1` - Revived players get 1 life (requires teamwork to get more)

- `2` - Revived players get 2 lives (more forgiving)

- Set to any value that makes sense for your server

### Grace Period

```yaml
grace-period: "0"     # "0" = disabled (the default); e.g. "24h" protects new players for a day

```

New player protection that prevents losing lives during the grace period. The timer counts **only when the player is online** (pauses when offline).

**Format Options:**

- `"24h"` = 24 hours

- `"2h30m"` = 2 hours 30 minutes

- `"90m"` = 90 minutes

- `"0"` = Disabled (no grace period)

**Example:** A new player with "24h" grace who plays 3 hours, logs off, then returns will have 21 hours remaining.

### Revive Cooldown

```yaml
revive-cooldown-seconds: 30

```

After being revived, a player is protected for this duration and cannot lose lives from deaths. Gives them time to get situated.

______________________________________________________________________

## Death Modes

Choose how your server handles player death.

```yaml
main:
  death-mode: "spectator"         # SQLite uses spectator; MySQL can use hybrid | spectator | limbo

  hybrid-timeout-seconds: 300     # Timeout for hybrid mode (5 min)

  spectator-on-death: false       # Put in spectator before Limbo

  detect-hrm-revive: true         # Auto-detect ritual structure revivals

  send-to-limbo-delay-ticks: 20   # Delay before Limbo transfer (1 sec)

  welcome-message: true           # Greet first-time players with their starting lives + /pstatus hint
  join-status-message: false      # Also remind returning players of their lives/status on every join

  hybrid-bossbar: true             # Boss bar countdown during the hybrid revive window (Paper only)
  hybrid-bossbar-color: RED       # Boss bar color: BLUE, GREEN, PINK, PURPLE, RED, WHITE, YELLOW (Paper only)
  tab-lives-footer: true          # Show each player their own lives in the tab-list footer (Paper only)

```

The `tab-lives-footer` footer text is customizable via the `tab-footer-alive` / `tab-footer-dead` messages (Paper only — the loaders have no per-player tab footer). Both support `%lives%`, `%max%` and `%deaths%`.

> **SQLite single-server note:** SQLite always uses spectator mode. Use MySQL with a proxy/Limbo server for `hybrid` or `limbo`.

### Hybrid Mode (Dual-Server Recommended)

```yaml
death-mode: "hybrid"
hybrid-timeout-seconds: 300
hybrid-bossbar: true
hybrid-bossbar-color: RED        # BLUE, GREEN, PINK, PURPLE, RED, WHITE or YELLOW

```

**Behavior:**

- Player loses a life and enters spectator mode on Main

- Team has 5 minutes (configurable) to revive them

- While the window is open, the player sees a periodic action-bar countdown (every 5s) and, if `hybrid-bossbar: true`, a boss bar counting down in real time (color via `hybrid-bossbar-color`)

- If not revived within timeout, player transfers to Limbo

- If player disconnects while dead, they skip spectator and go straight to Limbo

**Best For:** Servers wanting tension and urgency - gives teams a limited rescue window.

**Timeout Options:**

- `300` = 5 minutes (default)

- `180` = 3 minutes (faster)

- `600` = 10 minutes (more generous)

### Spectator Mode

```yaml
death-mode: "spectator"
spectator-on-death: true

```

**Behavior:**

- Player loses a life and enters spectator mode

- Player stays on Main server indefinitely

- Never auto-transfers to Limbo

- Can only be sent to Limbo by dying without lives or admin command

**Best For:** Servers preferring dead players to spectate their team constantly without forced exile.

### Limbo Mode (Strict)

```yaml
death-mode: "limbo"

```

**Behavior:**

- Player loses a life

- Upon reaching 0 lives, player immediately transfers to Limbo

- No spectator window

**Best For:** Hardcore servers enforcing strict separation between living and dead.

### HRM Revival Detection

```yaml
detect-hrm-revive: true

```

When enabled, the plugin automatically detects when a ritual structure is completed and performs the revival. Leave this enabled unless troubleshooting.

### Limbo Transfer Delay

```yaml
send-to-limbo-delay-ticks: 20

```

Delay in ticks before sending a player to Limbo (20 ticks = 1 second). Gives time for other events to process. Usually no need to change.

______________________________________________________________________

## Limbo Settings

Configure the Limbo server (only applies on Limbo server).

```yaml
limbo:
  check-interval-seconds: 3       # How often to check for revivals
  allowed-commands: []             # Extra commands dead players may run in Limbo
  reminder-interval-seconds: 15   # Action-bar revive reminder for dead players, in Limbo and as spectators/ghosts on Main (0 = off)

# --- BUKKIT ONLY ---
  spawn:
    world: "world"
    x: 0.5
    y: 65.0
    z: 0.5
    yaw: 0.0
    pitch: 0.0

# --- LOADERS (Fabric/Forge/NeoForge ssoggysouls.json) ---
#  "limboAllowedCommands": [],
#  "limboReminderIntervalSeconds": 15,
#  "limboSpawnWorld": "minecraft:overworld",
#  "limboSpawnX": 0.5,
#  "limboSpawnY": 100.0,
#  "limboSpawnZ": 0.5,
#  "limboSpawnYaw": 0.0,
#  "limboSpawnPitch": 0.0
```

### Check Interval

```yaml
check-interval-seconds: 3

```

How frequently the Limbo server checks the database for revival requests. Lower = more responsive, higher = less database load.

- `1` - Very responsive (high database load)

- `3` - Balanced (default, recommended)

- `5` - Less responsive (low database load)

### Allowed Commands in Limbo

```yaml
allowed-commands: []    # e.g. ["/spawn", "/home", "/deathlist"]
```

```json
"limboAllowedCommands": []    // e.g. ["/spawn", "/home", "/deathlist"]  (loaders)
```

Dead players on Limbo can only run a built-in list of commands (`/msg`, `/tell`, `/r`, `/reply`, `/help`, `/list`, `/pstatus`, `/psadmin`, `/psa`, `/revive`, `/psetlives`). Add your own here — entries may be written with or without the leading slash. Useful for letting dead players teleport home (`/home`), see public deaths (`/deathlist`), or similar. Changes apply on `/psadmin reload` or restart.

### Revive Reminder Interval

```yaml
reminder-interval-seconds: 15   # 0 disables it (also applies to dead spectators/ghosts on Main)
```

```json
"limboReminderIntervalSeconds": 15   // 0 disables; also applies to dead players on Main (loaders)
```

How often dead players (in Limbo, and as spectators/ghosts on Main) see the action-bar "waiting for a revive" reminder. Set to `0` to turn the reminder off entirely.

### Spawn Location

```yaml
spawn:
  world: "world"    # World name

  x: 0.5            # X coordinate

  y: 65.0           # Y coordinate

  z: 0.5            # Z coordinate

  yaw: 0.0          # Horizontal rotation (0 = north)

  pitch: 0.0        # Vertical rotation (0 = level, 90 = down)

```

Set the spawn location where dead players appear on Limbo. **Use the `/setlimbospawn` command** to set this automatically:

1. Stand at desired spawn location on Limbo
1. Run `/setlimbospawn`
1. Coordinates are automatically saved

______________________________________________________________________

## HRM Features

Configure the built-in Hardcore Revive Mode system.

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

### Enable/Disable HRM

```yaml
enabled: true

```

Master toggle for all HRM features. Set to `false` to disable everything related to HRM.

### Player Head Drops

```yaml
drop-heads: true

```

When a player loses all lives, their head drops at the death location. These heads are used in ritual structures for revival.

Related options: `head-place-as-block` (place the head as a skull block instead of an item), `head-no-despawn` (heads never despawn), `head-fireproof` (heads survive fire/lava).

### Death Location Messages

```yaml
death-location-message: true

```

When a player dies, send them a message with the death coordinates to help their teammates locate their dropped head.

**Example Message:**

```text

Death coordinates: X: 1234 Y: 64 Z: -5678

```

### Structure-Based Revival

```yaml
structure-revive: true

```

Enable the 3x3x3 ritual structure revival system. When disabled, ritual structures won't trigger revivals.

### Leave Structure Base

```yaml
leave-structure-base: true

```

If true, the base structure remains after revival (only the player head is removed).\
If false, the entire structure is destroyed upon successful revival.

### Head Wearing Effects

```yaml
head-wearing-effects: true

```

When a player wears a dead player's head, they receive:

- **Slowness I** — the soul is heavy; you move slower

- **Health Boost V** — +10 hearts of max health

- **Resistance I** — take less damage

- **Nausea** for the first 10 seconds after putting it on

Slower, but much harder to kill while carrying a head to a revival structure.

### Revive Skull Recipe

```yaml
revive-skull-recipe: true

```

Enable crafting of Revive Skull items. The recipe is:

|     |     |     |
| --- | --- | --- |

| Obsidian | Ghast Tear | Obsidian |
| Totem of Undying | Any Skull/Head | Totem of Undying |
| Obsidian | Ghast Tear | Obsidian |

______________________________________________________________________

## RevivalPlus DLC Features

Configure the advanced mechanics ported from the RevivalPlus DLC. You can also configure these entirely in-game using the `/revivalconfig` command.

```yaml
# -- GAMERULES --
lose-inventory: false                 # Do players drop inventory upon hardcore death?
restrict-menu-access: true            # Can ghosts open menus?
creative-players-drop-heads: false    # Do creative players drop heads?
keep-structure-base: true             # Does structure remain after revival?
head-wearing-effects: true            # Slowness/Health Boost/Resistance when wearing heads?
head-burns-in-lava: false             # Do heads burn? (If false, placed as block)
ritual-lightning-strike: true         # Strike lightning on revival?
ritual-totem-effect: true             # Show totem animation on revival?
ghost-mode-particles: false           # Show Dragon Breath particles for ghosts?
death-sound: true                     # Dramatic sound when you lose your final life
revive-sound: true                    # Sound when you are revived

# -- TIMERS --
trusted-obituary-after: 60            # Minutes until death is visible to 'trusted' in /deathlist
friends-obituary-after: 600           # Minutes until death is visible to 'friends' in /deathlist
public-obituary-after: 3600           # Minutes until death is visible to everyone in /deathlist
spectator-headrestrict-radius: 16     # Block radius limit for ghosts
revive-resistance-ticks: 100          # Ticks of Resistance given after revive (20 = 1 sec)
revive-glowing-ticks: 100             # Ticks of Glowing given after revive

# -- STRUCTURE BLOCK TAGS --
# Customize the blocks used for the revival structure.
# Defaults (classic HRM ritual): soul sand corners, wither roses, a beacon-base
# block in the center, any fence, any stairs — see config.yml for full lists.
soul-sand-blocktag:
  - "SOUL_SAND"
  - "SOUL_SOIL"
flower-blocktag:
  - "WITHER_ROSE"
ore-blocktag:        # center block of the beacon base (see config.yml for the default list)
fence-blocktag:       # any fence works for the frame
stair-blocktag:       # any stairs work for the frame
# ... (see config.yml for full lists)
```

______________________________________________________________________

## Extra Life Item

Configure the craftable item that grants additional lives.

```yaml
extra-life:
  enabled: true
  item-material: "NETHER_STAR"    # Icon displayed in menus

  recipe:
    row1: "DED"    # Row 1: Diamond, Emerald, Diamond

    row2: "INI"    # Row 2: Netherite Ingot, Nether Star, Netherite Ingot

    row3: "GEG"    # Row 3: Gold Block, Emerald Block, Gold Block

    ingredients:
      G: "GOLD_BLOCK"
      E: "EMERALD_BLOCK"
      N: "NETHER_STAR"
      D: "DIAMOND_BLOCK"
      I: "NETHERITE_INGOT"

```

### Enable/Disable

```yaml
enabled: true

```

Set to `false` to disable extra life crafting entirely.

### Item Icon

```yaml
item-material: "NETHER_STAR"

```

The item used as the icon in menus and crafting results. Any valid Minecraft material works (common choices: `NETHER_STAR`, `GOLDEN_APPLE`, `DIAMOND`, `EMERALD`).

### Custom Recipe

To create a custom recipe:

1. Define the layout in `row1`, `row2`, `row3` using letters
1. Map each letter to a material in `ingredients`

**Example: Simple Diamond Recipe**

```yaml
recipe:
  row1: "DDD"
  row2: "DED"
  row3: "DDD"
  ingredients:
    D: "DIAMOND_BLOCK"
    E: "EMERALD_BLOCK"

```

Result: 9 Diamond Blocks with 1 Emerald Block in the center.

**Valid Material Names:**

Any Minecraft material name in SCREAMING_SNAKE_CASE:

- Blocks: `DIAMOND_BLOCK`, `GOLD_BLOCK`, `EMERALD_BLOCK`, `OBSIDIAN`, etc.

- Items: `NETHER_STAR`, `GOLDEN_APPLE`, `DRAGON_EGG`, etc.

**Finding Material Names:**

Check [Minecraft Material Constants](https://papermc.io/javadocs/paper/latest/) or look at `org.bukkit.Material` enum.

______________________________________________________________________

## Messages & Colors

Customize all player-facing messages and notification colors.

```yaml
messages:

  prefix: "&8[&4☠&8] &r"
  death-life-lost: "&cYou lost a life! &7Remaining: &e%lives%"
  death-last-life: "&c&l⚠ FINAL WARNING! &cYou are on your last life. Be careful!"
  revive-success: "&a&l✦ REVIVED! &aReturning to the world of the living..."
  extralife-name: \"&a&lExtra Life\"        # Extra Life item name
  skull-item-name: \"&d&lRevive Skull\"      # Revive Skull item name
  head-item-name: \"&e%player%'s Head\"      # Dropped player head name
  # ... many more messages

```

> **Tip:** Every player-facing string is a message key on all platforms — including item names and lore, menu titles, command output, and click hints. On Paper they live in `config.yml` under `messages:`; on Fabric/Forge/NeoForge they live in the mod config file under the `messages` map. Run `/psadmin reload` (or `/revivalconfig reload`) to apply edits without a restart.

> **MiniMessage (Paper):** messages rendered as rich text — menus, the death list, usage hints, titles — also support MiniMessage tags on Paper: `<gold>`, `<bold>`, `<click:copy_to_clipboard:'...'>`, `<click:suggest_command:'/revive '>`, `<hover:show_text:'...'>`. Placeholders like `%player%`, `%lives%`, `%time%`, `%deaths%` are substituted per message. Loaders render plain §-codes only.

### Color Codes

- `&0` = Black

- `&c` = Red

- `&a` = Green

- `&e` = Yellow

- `&9` = Blue

- `&d` = Magenta

- `&b` = Cyan

- `&f` = White

- `&7` = Gray

- `&8` = Dark Gray

### Formatting Codes

- `&l` = Bold

- `&m` = Strikethrough

- `&n` = Underline

- `&o` = Italic

- `&r` = Reset

### Available Variables

- `%lives%` - Player's current lives

- `%deaths%` - Total deaths (shown in `/pstatus` and `/psadmin info`)

- `%player%` - Player name

- `%timeout%` / `%time%` / `%duration%` - Durations and countdowns (hybrid mode, grace, revive window)

- `%time_remaining%` - Grace period remaining

- `%max%` - Maximum lives

- `%coords%`, `%x%`, `%y%`, `%z%`, `%world%`, `%namespace%` - Death/head locations

- `%uuid%` - Player UUID (click-to-copy in `/psadmin info`)

- `%input%` - Invalid user input (e.g. a bad time format)

- `%total%` - Stacked grace total remaining

- `%state%` / `%status%` - On/off/debug state values

- `%version%`, `%mode%`, `%db%` - Plugin version, server mode (main/limbo), database type (`/psadmin version`)

- `%usage%`, `%desc%` - Admin help line parts

- `%key%`, `%value%`, `%label%`, `%list%`, `%action%`, `%block%`, `%current%`, `%parts%`, `%relation%`, `%debug%`, `%age%` - DLC command output parts (`/revivalconfig`, `/deathlist`, `/trust`)

### Example: Custom Messages

```yaml
messages:
  prefix: "&8[&cDEATH&8] &r"
  death-life-lost: "&cOh no! &7You lost a life. &eRemaining: %lives%/%max%"
  death-last-life: "&c&l💀 CRITICAL! &cThis is your LAST life!"
  revive-success: "&a&l✓ &aYou have been revived! Stay alive this time!"
  grace-remaining: "&eYou are protected for &a%time_remaining%"

```

______________________________________________________________________

## Advanced Options

```yaml
check-for-updates: true          # Check for new versions (GitHub releases) at startup and every 6h; OPs also get an in-game notice on join

hardcore-hearts: true            # Display hardcore hearts cosmetically

debug: false                     # Enable debug logging (dev only)

```

### Update Checking

```yaml
check-for-updates: true

```

When enabled, the plugin checks the GitHub releases API on startup for newer versions and displays update notices in console (downloads are on Modrinth).

### Hardcore Hearts

```yaml
hardcore-hearts: true

```

Display Minecraft's hardcore-style hearts (half-hearts instead of full hearts). This is **cosmetic only** and doesn't affect gameplay.

> Requires client mod support or resource pack to display properly

### Debug Logging

```yaml
debug: false

```

Enable detailed debug logging to console. Only useful for troubleshooting. Turn on if you're having issues and need more information.

### Admin Log

```yaml
admin-log:
  allow-all-players: false   # true = anyone can run /adminlog
  trusted-viewers: []        # UUIDs or usernames allowed to run /adminlog without OP
```

Every admin action (`/psadmin …`, `/psetlives`, `/revive`, `/setlimbospawn`) — and every command blocked by the Limbo OP security check — is appended to `plugins/SSoggySouls/admin.log` (rotated to `admin.log.1` past 5 MB). Players with the `ssoggysouls.adminlog` permission (default: OP), listed in `trusted-viewers`, or — if `allow-all-players` is `true` — everyone can view it in-game with `/adminlog [lines]`.

______________________________________________________________________

## Configuration Examples

### Hardcore Server (One Life)

```yaml
lives:
  default: 1
  max-lives: 1
  on-revive: 0  # No lives on revive (need to craft extra life)

main:
  death-mode: "limbo"  # Immediate exile

```

### Casual Server (Three Lives)

```yaml
lives:
  default: 3
  max-lives: 5
  on-revive: 2
  grace-period: "48h"  # Extended grace for new players

main:
  death-mode: "hybrid"
  hybrid-timeout-seconds: 600  # 10 minute timeout

```

### Competitive Server (Spectator Focus)

```yaml
lives:
  default: 2
  max-lives: 3
  grace-period: "0"  # No grace period

main:
  death-mode: "spectator"  # Dead players watch forever

```

______________________________________________________________________

## Reloading Configuration

To reload configuration without restarting:

```bash
/psadmin reload

```

**Note:** Some changes take effect immediately, others may require:

- Player rejoin

- Server restart

- Plugin reload

______________________________________________________________________

## Need Help?

- [Installation Guide](installation)

- [Troubleshooting Guide](troubleshooting)

- 📋 [Commands Reference](commands)

- [FAQ](faq)

______________________________________________________________________

[← Commands Reference](commands) | [Back to Home](index) | [Revival System →](revival-system)
