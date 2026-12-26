# MunchySMP Core

A GitHub-ready starter Paper plugin for **MunchySMP**, configured as a Java + Bedrock semi-anarchy survival server.

This first build provides a configurable farming/item worth economy:
- `/worth <item>` — check the price of one item.
- `/worth hand` — check the stack in your main hand.
- `/worth inventory` — total value of priced items in your inventory.
- `/sell hand` and `/sell all` — sell priced items.
- `/bal` — check your balance.
- `/pay <player> <amount>` — transfer money to an online player.
- `/munchysmp reload` — reload configuration.
- `/munchysmp setworth <item> <price>` — change a price without editing the file.

## Requirements

- Paper server compatible with Minecraft 1.21.11.
- Java 21.
- Maven 3.9+ to build from source.
- For Bedrock players: install and configure **Geyser** and **Floodgate** alongside Paper. This plugin is server-side and does not itself provide Bedrock networking.

## Build

From the project folder:

```bash
mvn clean package
```

The plugin JAR will be created at:

```text
target/munchysmp-core-1.0.0.jar
```

Copy that JAR into your server's `plugins` folder, then restart the server.

## Farming META prices

Starter prices are in `src/main/resources/config.yml`. Prices are paid per item and are shared by `/worth` and `/sell`.

Initial farming prices:

| Item | Starter worth |
|---|---:|
| Bamboo | $0.25 |
| Kelp | $0.35 |
| Dried Kelp | $1.20 |
| Sugar Cane | $0.50 |
| Cactus | $0.40 |
| Pumpkin | $1.50 |
| Melon Slice | $0.15 |
| Nether Wart | $0.80 |

These are example balance values, not claims about a final competitive meta. Test them with your server's farm rates and player population before opening the economy.

## Change prices in-game

```text
/munchysmp setworth bamboo 0.25
/munchysmp setworth kelp 0.35
/munchysmp setworth dried_kelp 1.20
```

Or edit `plugins/MunchySMP/config.yml` and run `/munchysmp reload`.

## Data and limitations

- Balances are stored by UUID in `plugins/MunchySMP/balances.yml`.
- Item prices are stored in `plugins/MunchySMP/config.yml`.
- This is an initial playable plugin foundation, not a complete recreation of DonutSMP.
- The economy is intentionally standalone; Vault integration, auction house, claims, crates, spawners, quests, combat systems, menus and database-backed cross-server data are not included in this first build.
- Back up `plugins/MunchySMP/` before updating or changing server versions.
- Test on a private server before deploying to a public server.

## GitHub

Create a new GitHub repository named `MunchySMP`, upload the contents of this folder, and commit `pom.xml`, `src/`, `.gitignore`, and this README.
