---
layout: default
title: Commands Reference
---

# Commands Reference

Complete list of all SSoggySouls commands for players and administrators, with examples and permission requirements.

> **Note:** The Fabric/Forge/NeoForge builds are in an early testing phase. They register `/pstatus`, `/revive`, `/psetlives`, `/psadmin` (`/psa`), `/adminlog`, `/limbo`, `/leavelimbo` (`/hub`), `/setlimbospawn` plus the `/trust`, `/deathlist [player]`, `/ghostmode`, `/revivalconfig` DLC commands. On the loaders, `/psadmin` also has `debug <on|off>` and the same grace confirm prompt (`/psadmin confirm overwrite|stack|cancel`) as Paper; loader death handling is fixed (instant Limbo or ghost mode, depending on config).

## Table of Contents

1. [Player Commands](#player-commands)
1. [Admin Commands](#admin-commands)
1. [Command Examples](#command-examples)
1. [Permissions](#permissions)

## Player Commands

Player commands are available to all players by default or with minimal permissions.

### `/pstatus [player]`

Check your or another player's lives, death status (including when they died), grace period remaining, and — when checking yourself — any active post-revive protection time.

**Permission:** `ssoggysouls.status` (default: true)\

**Aliases:** None

**Usage:**

```bash

# Check your own status

/pstatus

# Check another player's status

/pstatus YourUsername

```

**Output Example:**

```text

/pstatus            -> You have 2 lives remaining (3 deaths).
/pstatus Steve      -> Steve is dead (died Dec 12, 18:30). (/revive Steve)
/pstatus NewPlayer  -> NewPlayer has 2 lives (3 deaths). Grace period: 23h 45m remaining.

```

______________________________________________________________________

### `/revive <player>`

Revive a dead player and return them from Limbo to the Main server. Can be used by players with the appropriate permission or through command blocks.

**Permission:** `ssoggysouls.revive` (default: op)\

**Aliases:** None

**Usage:**

```bash
/revive YourUsername

```

**Output:**

- Success: Revived player is automatically teleported back to Main server

- Only works if the player is currently dead

______________________________________________________________________

### `/limbo`

Visit the Limbo server as a living player to interact with dead teammates. You can freely come and go.

**Permission:** `ssoggysouls.visit` (default: true)\

**Aliases:** `/visitlimbo`

**Usage:**

```bash
/limbo

```

**Features:**

- - Alive players can visit anytime

- - Can return to Main with `/leavelimbo`

- - Dead players cannot use this command

- - Dead players cannot leave Limbo until revived

- - Using it while already on Limbo (or `/leavelimbo` while not on Limbo) tells you so instead of transferring

______________________________________________________________________

### `/leavelimbo`

Return from Limbo to Main server. Only works for living players visiting Limbo. Only usable on the Limbo server.

**Permission:** `ssoggysouls.visit` (default: true)\

**Aliases:** `/hub`

**Usage:**

```bash
/leavelimbo

# or

/hub

```

______________________________________________________________________

## Admin Commands

Administrator commands require the `ssoggysouls.admin` permission (op by default).

### `/psadmin lives <set|give|take> <player> <amount>`

Set, add, or remove a player's lives.

**Permission:** `ssoggysouls.admin`\

**Aliases:** `/psa lives`

**Usage:**

```bash

# Give a player 5 lives

/psadmin lives set YourUsername 5

# Set player to 1 life

/psadmin lives set NewPlayer 1

# Reset to 0 lives (final death: spectator or Limbo, per main.death-mode)

/psadmin lives set TestPlayer 0

```

______________________________________________________________________

### `/psadmin revive <player>`

Revive a dead player and return them to the Main server with restored lives.

**Permission:** `ssoggysouls.admin`\

**Aliases:** `/psa revive`

**Usage:**

```bash
/psadmin revive YourUsername

```

**Result:**

- Player is marked as alive in database

- Lives are restored (default: 1, configurable)

- Player is automatically teleported back to Main server

- Works even if player is offline (they revive upon next login)

______________________________________________________________________

### `/psadmin kill <player>`

Force-kill a player by setting their lives to 0 and sending them to Limbo immediately.

**Permission:** `ssoggysouls.admin`\

**Aliases:** `/psa kill`

**Usage:**

```bash

# Force kill a player for testing

/psadmin kill TestPlayer

```

**Result:**

- Player's lives set to 0

- Player is marked as dead

- Player is transferred to Limbo (depending on death mode)

______________________________________________________________________

### `/psadmin grace <set|remove> <player> [time]`

Set or remove a player's grace period manually.

**Permission:** `ssoggysouls.admin`\

**Aliases:** `/psa grace`

**Usage:**

```bash

# Set a new player to have 48 hours of grace

/psadmin grace set NewPlayer 48h

# Give extended grace (72 hours = 3 days)

/psadmin grace set PlayerName 72h

# Mixed formats work too

/psadmin grace set PlayerName 1h30m

# Remove grace period

/psadmin grace remove PlayerName

```

**Format Options:**

- `"24h"`, `"2h30m"`, `"90m"`, `"30s"` — combined units

- Number only (e.g., `48`) = hours

- If the player already has an active grace period, you get a clickable
  confirm prompt (`/psadmin confirm overwrite|stack|cancel`)

______________________________________________________________________

### `/psadmin confirm <overwrite|stack|cancel>`

Answer a pending grace-period confirmation from `/psadmin grace set`.

- `overwrite` — replace the active grace period with the new duration
- `stack` — add the new duration on top of the remaining time
- `cancel` — abort the operation, keep the existing grace period

Confirmations expire after 2 minutes.

______________________________________________________________________

### `/psadmin reset <player>`

Reset a player to defaults: restore default lives count, clear any custom grace period, and zero the death counter.

**Permission:** `ssoggysouls.admin`\

**Aliases:** `/psa reset`

**Usage:**

```bash
/psadmin reset YourUsername

```

**Result:**

- Lives reset to default (configured in `config.yml`)

- Grace period cleared

- Death status reset to alive

- Revive cooldown cleared

______________________________________________________________________

### `/psadmin info <player>`

View detailed player information including UUID, lives, death state, timestamps, and grace period.

**Permission:** `ssoggysouls.admin`\

**Aliases:** `/psa info`

**Usage:**

```bash
/psadmin info YourUsername

```

**Output Example:**

```text

══ Player Info ══
Player: YourUsername
UUID: a1b2c3d4-e5f6-7890-abcd-ef1234.6.2390   (click to copy)
Lives: 2 / 5 (3 deaths)
Status: Alive
Online: SURVIVAL
Grace: 18h 45m remaining
First Join: 2024-01-10 08:15
Last Death: 2024-01-15 14:30

```

______________________________________________________________________

### `/psadmin version`

Show the plugin version, server mode (main/limbo), database type, and debug state. Useful when reporting issues.

**Permission:** `ssoggysouls.admin`\

**Usage:** `/psadmin version` (alias: `/psa version`)

______________________________________________________________________

### `/psadmin help`

Show the admin command list — a full help panel with one line per subcommand on all platforms (clickable on Paper).

**Permission:** `ssoggysouls.admin`\

**Usage:** `/psadmin help` (alias: `/psa help`)

______________________________________________________________________

### `/psadmin reload`

Reload the configuration file from disk without restarting the server.

**Permission:** `ssoggysouls.admin`\

**Aliases:** `/psa reload`

**Usage:**

```bash
/psadmin reload

```

**Result:**

- Configuration file is reloaded

- Most settings take effect immediately

- Some changes may require player rejoins

______________________________________________________________________

### `/psadmin debug [on|off]`

Toggle debug logging without editing `config.yml` or restarting. The toggle is persisted to `config.yml` and recorded in the admin log.

**Permission:** `ssoggysouls.admin`\

**Aliases:** `/psa debug`

**Usage:**

```bash
/psadmin debug        # show current state
/psadmin debug on     # enable debug logging
/psadmin debug off    # disable debug logging
```

______________________________________________________________________

### `/adminlog [lines]`

View the admin abuse action log directly in-game. By default, reads the last 15 lines. When the current `admin.log` has fewer lines than requested, the remainder is read from the rotated `admin.log.1` backup (the log rotates past 5 MB on every platform).

**Permission:** `ssoggysouls.adminlog` (default: op)\

**Aliases:** None

**Usage:**

```bash
/adminlog
/adminlog 25

```

**Result:**

- Displays recent admin actions (such as giving lives, reviving, killing).

- This command is restricted to OPs by default.

- To allow specific non-ops to view logs without giving them OP, add them to `admin-log.trusted-viewers` in the config or grant the `ssoggysouls.adminlog` permission. Set `allow-all-players: true` to make it public.

______________________________________________________________________

### `/psetlives <player> <amount>`

**Legacy Command** - Use `/psadmin lives` instead

This command still works but is deprecated in favor of the newer admin command structure.

**Permission:** `ssoggysouls.admin`

**Usage:**

```bash
/psetlives YourUsername 5

```

______________________________________________________________________

### `/setlimbospawn`

Set the Limbo server spawn location to your current position. Must be executed on the Limbo server.

**Permission:** `ssoggysouls.admin`\

**Aliases:** None

**Usage:**

```bash

# Stand at desired location, then:

/setlimbospawn

```

**Result:**

- Spawn location saved to config

- All dead players will spawn here upon transfer to Limbo

- Can be run multiple times to update location

______________________________________________________________________

### `/revivalconfig <structure|gamerule|timer|reload> ...`

Configure the built-in RevivalPlus (HRM DLC) mechanics in-game: ritual structure
block tags, gamerules, and timers. Changes are written to `config.yml` under `hrm.*`.

**Permission:** `revivalplus.commands`\

**Aliases:** None

**Usage:**

```bash

# Show the blocks in a structure tag

/revivalconfig structure soul-sand-blocktag

# Add a block to a structure tag

/revivalconfig structure soul-sand-blocktag add CRYING_OBSIDIAN

# Toggle a gamerule

/revivalconfig gamerule ritual-lightning-strike false

# Set a timer (ticks/minutes depending on the key)

/revivalconfig timer revive-resistance-ticks 200

# Reload all DLC settings from config.yml

/revivalconfig reload

```

______________________________________________________________________

### `/trust <action> [player]`

Manage who can see your death location in `/deathlist`.

**Permission:** `ssoggysouls.trust` (default: true)\

**Aliases:** None

**Usage:**

```bash

/trust add FriendName

/trust remove FriendName

/trust list

```

______________________________________________________________________

### `/deathlist [player]`

Show death locations that have become public (or visible to you via trust/friends).

**Permission:** `ssoggysouls.deathlist` (default: true)\

**Aliases:** `/obituaries`

______________________________________________________________________

### `/ghostmode [player]`

Toggle ghost mode for a dead player (lets them roam as a ghost near their death point).

**Permission:** `revivalplus.commands`\

**Aliases:** None

______________________________________________________________________

## Command Examples

### Player Status Management

```bash

# Check your own status

/pstatus
Output: You have 2 lives remaining (3 deaths).

# Check another player

/pstatus Steve
Output: Steve is dead (died Dec 12, 18:30). (/revive Steve)

# A new player with grace period

/pstatus NewPlayer
Output: NewPlayer has 2 lives (3 deaths). Grace period: 23h 45m remaining.

```

### Revival Operations

```bash

# Revive a teammate

/revive DeadPlayer

# Revive via admin command

/psadmin revive DeadPlayer

# Revive multiple players (run command multiple times)

/psadmin revive Player1
/psadmin revive Player2
/psadmin revive Player3

```

### Life Management

```bash

# Give a player extra lives

/psadmin lives set Player 5

# Give max lives

/psadmin lives set Player 5

# Set to 1 life (critical)

/psadmin lives set Player 1

# Emergency: set to 0 (final death, per main.death-mode)

/psadmin kill Player

```

### Grace Period Configuration

```bash

# Set 48-hour grace for new player

/psadmin grace set NewPlayer 48h

# Extended grace (72 hours = 3 days)

/psadmin grace set LongGrace 72h

# Remove grace period

/psadmin grace remove Player

# Check remaining grace

/pstatus Player

```

### Player Information Lookup

```bash

# Get detailed player info

/psadmin info YourUsername

# Output includes:

# - UUID

# - Current lives

# - Death status

# - Last seen timestamp

# - Join date

# - Grace period remaining

```

### Limbo Visits

```bash

# Alive player visits Limbo

/limbo

# You are teleported to Limbo server

# Return to Main

/leavelimbo

# or

/hub

# You are teleported back to Main server

# Note: Dead players cannot use /leavelimbo - only alive visitors can leave

```

### Configuration Management

```bash

# Reload config after making changes

/psadmin reload

# Set new Limbo spawn point

/setlimbospawn

```

______________________________________________________________________

## Permissions

| Permission             | Description                  | Default | Commands                                  |
| ---------------------- | ---------------------------- | ------- | ----------------------------------------- |

| `ssoggysouls.admin`    | Full admin access            | op      | All `/psadmin` commands, `/psetlives`, `/setlimbospawn` |
| `ssoggysouls.adminlog` | View admin logs              | op      | `/adminlog`                               |
| `ssoggysouls.revive`   | Revive dead players          | op      | `/revive`, `/psadmin revive`              |
| `ssoggysouls.status`   | Check player status          | true    | `/pstatus`                                |
| `ssoggysouls.visit`    | Visit Limbo as living player | true    | `/limbo`, `/leavelimbo`, `/hub`           |
| `ssoggysouls.bypass`   | Bypass all death mechanics   | false   | (Passive - no commands)                   |
| `ssoggysouls.trust`    | Manage death-location trust  | true    | `/trust`                                  |
| `ssoggysouls.deathlist` | View public death locations | true    | `/deathlist`, `/obituaries`               |
| `ssoggysouls.bypass-limbo-op-security` | Let Limbo OPs use admin commands | false | (Passive)                   |
| `revivalplus.commands`  | DLC in-game configuration    | op      | `/revivalconfig`, `/ghostmode`             |

### Setting Permissions (Example)

**Using LuckPerms:**

```bash

# Give admin permission

/lp user YourUsername permission set ssoggysouls.admin true

# Give revive permission only

/lp user ModName permission set ssoggysouls.revive true

# Remove admin permission

/lp user PlayerName permission set ssoggysouls.admin false

```

**Using PermissionsEx:**

```bash
/pex user YourUsername add ssoggysouls.admin
/pex user ModName add ssoggysouls.revive

```

______________________________________________________________________

## Tips & Tricks

### Batch Reviving Multiple Players

If you need to revive multiple dead players:

```bash
/psadmin revive Player1
/psadmin revive Player2
/psadmin revive Player3

```

Each revive will succeed independently.

### Checking Before Revival

Always check player status before reviving:

```bash
/pstatus DeadPlayer

# If the output says they are dead, they can be revived

/revive DeadPlayer

```

### Grace Period Management

Monitor new players' grace periods:

```bash
/pstatus NewPlayer

# If grace remaining, they're protected from losing lives

# Extend grace if needed

/psadmin grace set NewPlayer 48h

```

### Limbo Visiting Restrictions

- - Living players can visit Limbo anytime

- - Living players can return to Main anytime

- - Dead players cannot use `/leavelimbo`

- - Dead players cannot use `/limbo` to teleport away

- - Dead players must be revived to leave Limbo

______________________________________________________________________

## Command Help In-Game

SSoggySouls has its own built-in help panel (clickable, with per-command descriptions):

```bash
/psadmin help
# or just /psadmin with no arguments (alias: /psa help)

```

For quick help from your server's help plugin, many servers also support:

```bash
/help ssoggysouls
/help revive
/help psadmin

```

(Availability depends on your help plugin)

______________________________________________________________________

[← Back to Home](index) | [Configuration Reference →](configuration)
