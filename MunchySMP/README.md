# MunchySMP Core — Upgrade Project

Paper plugin source for MunchySMP. Requires Java 21 and Paper 1.21.x (Maven API target 1.21.11).

## Build

- Keep `.github/workflows/build.yml` at repository root and the `MunchySMP/` folder beside it. GitHub Actions builds with Java 21 and uploads the plugin JAR.
- Local: run `mvn clean package` inside `MunchySMP/`.
- Stop the server and back up the world and `plugins/MunchySMP/` before replacing the JAR.

## Core features

Existing economy, balances, payments, worth, selling, auction house, bounties, homes, RTP, crates and admin configuration remain in the project.

## Implemented in this update

- Purple `/shop` categories with configured buy prices.
- `/sharddrill`: 3x3 custom drill with 2,500 custom uses; skips containers and spawners.
- `/shards` balance, admin `/shards give`, and configurable random shard drops from survival block mining.
- Persistent `/setrank`, `/delrank`, `/rank` staff ranks (Owner, Admin, Moderator, Helper, Default).
- `/staffmode`, `/vanish`, `/freeze`, `/unfreeze`, `/staffchat`, `/invsee`, `/enderchest`.
- `/sus` review list and teleport/review/clear actions.
- `/ban`, `/tempban`, `/kick`, `/mute`, `/tempmute`, `/unban`, `/unmute`, `/warn`, `/history`; timed bans use the server name ban list and mutes are enforced by chat interception with persisted expiry.
- `/kit starter`, `/kit farmer`, `/kit pvp` with persisted cooldowns. PvP kit requires `munchysmp.kit.pvp`.
- `/leaderboard` for money, shards, kills and playtime.
- `/playershop create <price>`, `/playershop list`, `/playershop buy <id>`, `/playershop remove <id>`: persistent player market listings.
- `/spawner give <player> <mob> <amount>` for staff; custom spawners can stack to 10x by right-clicking a matching placed spawner with another matching spawner. Spawn output is multiplied up to 10x.
- Manual `/afk`, `/spawn`, scoreboard, hourly Common Crate key.

## External protection required

A production anti-cheat and anti-xray are not fully implemented by this plugin. Install a maintained Paper anti-cheat (e.g. GrimAC) and enable Paper's built-in anti-xray; see `ANTICHEAT-SETUP.md`. The `/sus` list is review-only and must not be treated as proof of cheating.

## Testing status

This source update has not been compiled or tested against your live server. Build it with GitHub Actions first, check the Actions log, and test on a backup/test server before installing on the live world. Verify all plugin commands against your exact Paper version.


## Player market GUI and Paper anti-xray (2.1.1)

- `/playershop` or `/playershop gui` opens the purple player-market GUI. Click a listing to buy it. `/playershop create <price>` lists the item in your hand; `/playershop remove <id>` returns your listing. The GUI displays up to 45 listings at once.
- Paper anti-xray settings are supplied in the ZIP at `server-config/paper-world-defaults.yml`. Follow `ANTICHEAT-SETUP.md` to merge them into the server-generated `config/paper-world-defaults.yml`; the plugin JAR cannot apply Paper server settings itself.
