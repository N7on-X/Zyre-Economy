# AsterEconomy

Coins and points with Vault support, stored in SQLite.

## Features

- `/pay` with tax, a minimum, a confirmation for large amounts, and `/paytoggle`
- Amounts like `1.5k` and `2m`
- `/baltop` with pages and your own rank
- `/eco history` shows payments and admin changes
- A second currency, points, for shops and rewards

## Commands

| Command | Permission |
| --- | --- |
| `/money [player]` | `astereconomy.money` |
| `/pay <player> <amount>`, `/paytoggle` | `astereconomy.pay` |
| `/baltop [page]` | `astereconomy.baltop` |
| `/points [player]` | `astereconomy.points` |
| `/eco give, take, set, reset, history <player> [amount]` | `astereconomy.admin` |
| `/pointadmin give, take, set, reset, history <player> [amount]` | `astereconomy.points.admin` |

Placeholders: `%astereconomy_balance%`, `_balance_short`, `_balance_raw`, `_points`, `_rank`, `_top_name_1`, `_top_balance_1`.

## Install

Needs **Paper 26.4** or newer and **Java 25**. Install Vault (or VaultUnlocked) so other plugins can use the money. Optional: PlaceholderAPI.

1. Stop the server.
2. Put `AsterEconomy-2.0.0.jar` in `plugins`.
3. Start the server and edit `plugins/AsterEconomy/config.yml`. Then run `/eco reload`.

### Coming from ZyreEconomy

Remove the old ZyreEconomy jar first. On its first start AsterEconomy copies `plugins/ZyreEconomy` to `plugins/AsterEconomy`, with your settings and all player data. The old folder stays as a backup.

Balances from `data.yml` are imported into `economy.db` once.

Your copied config keeps its old texts and colours. To get the new look, delete the `messages` section (or the whole file) and restart: missing settings use the new defaults.

## Build

```bash
mvn clean package
```

Needs JDK 25. The jar is `target/AsterEconomy-2.0.0.jar`. GitHub Actions also builds it for every push to `main` and every pull request.
