# SitakoAuction

> Zero-dupe visual Auction House for Paper 1.20.1 with Buy-It-Now, Bid Auctions, Shulker Preview, Claim Box, and SQLite WAL.

**Version:** `1.0.0` · **Platform:** `Paper 1.20+` · **Java:** `17+` · **Source Files:** `21 main / 2 test`

---

## How It Works

Provides a Vault-integrated `/ah` marketplace backed by SQLite WAL transactions. Players list items for instant Buy-It-Now or timed bidding, inspect Shulker Box contents directly inside the GUI before buying, and collect won items or expired listings safely from their Claim Box—preventing duplication across restarts or disconnects.

## Key Features

- Buy-It-Now listings and live timed Bid Auctions with Vault economy integration.
- Interactive Shulker Box preview GUI before purchasing.
- Safe Claim Box and SQLite WAL storage designed for zero-dupe item handling.
- Category filters, sorting, search, and player listing management.

## Commands

| Command | Usage | Description |
| :--- | :--- | :--- |
| `/ah` | `/ah [sell|browse|buy|search|claim|expired|my|bids|history|admin|reload]` | Open the Sitako Auction House or sell/browse/claim items |

## Permissions

| Permission Node | Default | Description |
| :--- | :---: | :--- |
| `sitakoauction.use` | `true` | Browse and buy items on the Auction House |
| `sitakoauction.sell` | `true` | List items for sale on the Auction House |
| `sitakoauction.bid` | `true` | Place bids on bid auctions |
| `sitakoauction.limit.unlimited` | `op` | Unlimited active auction listings |
| `sitakoauction.admin` | `op` | View global auction logs, force-cancel listings, and reload SitakoAuction |

## Configuration & Integrations

- SQLite (`data.db` / WAL mode)
- Vault API
- Optional integrations: `Vault`, `SitakoEssentials`, `SitakoRanks`
- `config.yml` sections: `prefix`, `economy`, `durations`, `limits`, `broadcasts`, `blacklisted-materials`

## Build & Installation

```bash
mvn clean package
```

1. Copy the compiled JAR from `target/` into your server's `plugins/` folder.
2. Restart the server to generate default configuration files.

---

*Part of the **TakoMC / Sitako** custom Minecraft plugin suite.*
