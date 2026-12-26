# MunchySMP Core

A GitHub-ready Paper plugin foundation for **MunchySMP**, a Java + Bedrock semi-anarchy survival server.

## Included commands

| Command | Purpose |
|---|---|
| `/worth <item>` | Check an item's configured sell value |
| `/worth hand` | Value the held stack |
| `/worth inventory` | Total value of priced items in storage inventory |
| `/sell hand` / `/sell all` | Sell priced items |
| `/bal` | Check your balance |
| `/pay <player> <amount>` | Pay an online player |
| `/ah` | Browse active auction listings |
| `/ah sell <price>` | List the held stack |
| `/ah buy <id>` | Buy a listing |
| `/ah cancel <id>` | Cancel your own listing |
| `/bounty set <player> <amount>` | Place/increase an online player's bounty |
| `/bounty list` | View the top active bounties |
| `/sethome [name]` | Save a home |
| `/home [name]` | Teleport to a saved home |
| `/delhome [name]` | Delete a home |
| `/rtp` | Find a random safe spot in the current world |
| `/crate keys` | Count Munchy crate keys |
| `/crate open` | Open a key for a random reward |
| `/munchysmp reload` | Reload config |
| `/munchysmp setworth <item> <price>` | Change an item worth price |

## Requirements

- Paper server for Minecraft 1.21.11.
- Java 21.
- Maven 3.9+ to build from source.
- For Bedrock players, install and configure Geyser and Floodgate separately.

## Build

```bash
mvn clean package
```

The plugin JAR is written to `target/munchysmp-core-1.0.0.jar`. Put it in the server's `plugins` directory and restart.

GitHub Actions is configured to build the project on pushes and pull requests.

## Farming META

Prices are per item and configured in `src/main/resources/config.yml` (copied to `plugins/MunchySMP/config.yml` on first run). Bamboo, kelp, dried kelp, sugar cane, cactus and other crops are included as starter prices. Tune prices after measuring real farm output and server money supply.

## Data files

The plugin creates:
- `balances.yml` — player balances.
- `auction.yml` — active auction listings.
- `bounties.yml` — active bounties.
- `homes.yml` — saved player homes.
- `config.yml` — settings and item prices.

Back up the whole `plugins/MunchySMP/` folder before updating.

## Important scope notes

This is a growing original server plugin, not a full clone of DonutSMP. This build adds basic auction listings, bounties, homes, random teleport and a simple command-driven crate reward system. It does **not** yet include claims, teams, full GUI menus, custom spawners, stacked mobs, custom enchants, kits/ranks, quests, anti-cheat, cross-server databases, or a production-ready moderation suite.

The crate implementation is a deliberately simple starter. Staff can issue custom keys with `/crate give <online-player>`. Test all features on a private server before public launch.

The source has not been compiled or tested against a live server in this environment. Build with Maven and test on a staging server before deploying.
