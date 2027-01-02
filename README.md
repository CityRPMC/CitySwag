# CitySwag

Custom clothing, jewelry, wearable bags, pockets, closets, mannequins, and factories for **Paper / Purpur 26.2+ (Java 25)**. Licensed under **GNU AGPLv3**.

Players with `cityswag.design` (or `cityswag.artist`) can paint custom clothes, jewelry, and bags on a 3-map canvas at any Loom, publish designs under personal or company brands, craft copies with upgrades, and automate Unlimited designs in `[Barrel] [Loom] [Barrel]` factories. Regular players (`cityswag.use`, enabled by default) can wear custom gear, use pockets and bags, save outfits in their Closet, inspect other players, repair worn clothes, and melt jewelry for 85% of its materials back.

## Requirements

- **Server:** Paper or Purpur **26.2+** (tested on 26.2 and 26.3)
- **Java:** **Java 25**
- **Required Plugin:** **[Nexo](https://polymart.org/resource/nexo.6901)** (published textures and models are written to `plugins/Nexo/pack/external_packs/CitySwag`)
- **Optional Plugins:** `Vault`, `WorldGuard`, `Bolt`, `MarriageMaster`, `MarriagePaper`, `WeaponMechanics`, `LiteFish`, `LiteFishSellLimit`, plus optional CityRP plugins (`CityCorp`, `Minetorio`, `CityArmory`, `CityHealth`, `CitySpices`, `CityPolice`, `CityVehicles`, `CityMines`, `CityDeath`). None of the optional plugins are needed to build or run CitySwag.

## Features

### Painting & Drafts
- **Sneak + Right-Click any Loom** to open the CitySwag menu. A normal right-click still opens vanilla banner patterns.
- **Templates:** Start blank or pick a template for **Clothes** (Hat, Shirt, Pants, Boots), **Jewelry** (Eyewear, Neck, Wrist, Ring, Pin on a 16x16 grid), or **Wearable Bags** (Backpack, Duffel Bag, Briefcase on a 16x16 grid).
- **3-Map Easel:**
  - **Left Map:** Live front/back preview over your skin, `LAYERS` to preview alongside other saved drafts, and `TEST FIT` to preview on an armor stand next to you.
  - **Center Map:** Pixel canvas with skin guides, mirror mode (`SYM`), brush sizes 1-4, `DRAW / FILL / PICK / ERASE / LINE / RECT`, and `UNDO / REDO`.
  - **Right Map:** Color palette, custom `#HEX` color input, 8 saved custom colors, `MAKE` (publish), and `DONE` (save draft).
- **Colorway Copies:** Press `Q` on a saved draft in `/swag drafts` to create a recolored copy while keeping its shading.

### Publishing, Resource Packs & Brands
- **Nexo + Manual `/swag sync`:** Published designs write straight into `plugins/Nexo/pack/external_packs/CitySwag`, so Nexo builds them into the main server pack automatically on the next restart (or `/nexo reload pack`). Before a restart, players can run `/swag sync` to load newly published textures on demand without forcing automatic reloads on nearby players.
- **Unlimited vs Limited Editions:** Publish Unlimited designs (`Max Copies: 0`, stackable for ChestShops when unequipped and un-engraved) or numbered Limited Editions (`#1/10`, hand-crafted only, no patterns).
- **Set Bonuses:** Wearing 4 clothes above 0% Condition from the same Brand and Collection gives +10% to active clothing upgrade stats. Matching jewelry can fill in for 1 missing clothing piece, or bring a full 4-piece clothing set + matching jewelry to +15%.

### Crafting Clothes, Bags, Pockets & Repairs
- **Quality Tiers:** Standard (`Leather`, 150 hits, 6-slot bag), Refined (`Rabbit Hide` or `White Wool`, 300 hits, 9-slot bag), and Prime (`Phantom Membrane` or `Turtle Scute`, 500 hits, 18-slot bag). Dye costs match the colors used on the design.
- **Clothing Upgrades (Max 2 per Piece):** `Cargo Pockets` (3 / 6 / 9 slots on Shirt or Pants), `Kevlar Lining`, `Running Soles`, `Padded Soles`, `Thermal Lining`, `Waterproof Lining`, and `Filtered Mask`.
- **Pockets & Bags (`/swag pockets`, `/swag bag`):** Storage is tied to each item's ID in SQLite or MySQL. Shulkers, bundles, and other clothes cannot be put inside. Pockets and bags must be emptied before taking them off, and dying in a drop-items area spills their contents.
- **Condition & Repairs (`/swag repair`):** Custom clothes never break. Below 50% Condition, upgrades run at half strength; at 0%, stats pause and pockets only allow taking items out until repaired at a Loom (`2x String` + `1x Water Bottle`, returning the empty bottle).

### Jewelry, Weight & Melting
- **6 Accessory Slots (`/swag jewelry`):** Equip `Eyewear`, `Neck`, `Bag`, `Wrist`, `Ring`, and `Pin`. Toggle up to 3 of `Eyewear`, `Neck`, `Bag`, and `Wrist` to display in 3D on your character using packet `ItemDisplay` riders (no world entities; view distance drops from 20 blocks to 11 blocks in crowds of 25+ players).
- **6 Materials & 7 Milestones (8 to 1,728):** Stat jewelry (`Eyewear`, `Neck`, `Wrist`, `Ring`) uses **Lapis**, **Gold**, **Emerald**, **Diamond**, **Netherite**, or **Amethyst** (configurable in `jewelry.yml` to any `nexo:<id>` item such as `Azalite`) at **8, 16, 32, 64, 256, 576, or 1,728** units. Artists can craft at any milestone or add more ore later in `/swag upgrades`. **Pins** are cosmetic (`2x Iron Ingot + 1x Dye`, 0 weight).
- **Duplicate Scaling & Weight:** Wearing multiple pieces of the same material gives 100% stats on the strongest piece, 25% on the second, and 10% on the third and fourth. Total weight up to 64 units has no speed penalty; heavier setups scale down to -18% walk speed.
- **85% Melting (`/swag melt`):** Melt unequipped jewelry near a Loom to get 85% of its blocks or ingots back, rounded down (`8 -> 6`, `32 -> 27`, `1,728 -> 1,468`).
- **Wedding Rings:** Craft a matched pair (2x per-ring material cost) for married players. Players can mark **one** ring as their Primary Wedding Ring in `/swag jewelry` so it stays protected on death and prevents clothing wear within 20 blocks of their spouse. If a couple divorces, both keep their rings and material stats, while death protection and the spouse bonus turn off.

### Factories, Closets & Mannequins
- **Factories (`/swag factory`):** Place `[Barrel] [Loom] [Barrel]` to run `16-Use Patterns` for Unlimited clothes, bags, pins, and base `8 / 16 / 32` jewelry while the chunk is loaded. Needs a quick Tune-Up every 32 wear points.
- **Closet (`/swag closet`) & Inspect (`/swag inspect`):** Save up to 5 full 10-slot outfits and swap them near a Loom outside combat. Run `/swag inspect` to view another player's outfit, brands, and jewelry weight.
- **Mannequins (`/swag mannequin`):** Turn an empty Armor Stand (up to 4 per chunk) into a shop display where players can right-click to preview the outfit on their own character for 12 seconds.

## Setup

1. Install **Nexo** on a **Paper or Purpur 26.2+** server running **Java 25**.
2. Put `CitySwag-2.0.0.jar` in `plugins/` and start the server once to generate `plugins/CitySwag/*.yml`.
3. **(Optional, for `/swag sync` and `TEST FIT` before restarts):** Open one TCP port in `plugins/CitySwag/config.yml`:
   ```yaml
   settings:
     pack-dir: "plugins/Nexo/pack/external_packs/CitySwag"
     temp-pack-server:
       enabled: true
       bind-host: "0.0.0.0"
       port: 8765
       public-url: "http://YOUR_SERVER_IP:8765"
   ```
4. Give `cityswag.design` (or `cityswag.artist`) to the group allowed to design and craft (`cityswag.use`, `cityswag.command.guide`, and `cityswag.command.sync` are already true for everyone by default):
   ```text
   /lp group artist permission set cityswag.design true
   ```
5. Run `/swag reload` or restart the server.

## Commands

Alias: `/cityswag`.

| Command | Permission | Default | Description |
| :--- | :--- | :--- | :--- |
| `/swag guide` | `cityswag.command.guide` | `true` | Open the in-game guide |
| `/swag sync` | `cityswag.command.sync` | `true` | Load designs published since the last server restart |
| `/swag menu` | `cityswag.use` | `true` | Open the main CitySwag menu |
| `/swag jewelry` | `cityswag.use` | `true` | Equip jewelry and bags, toggle 3D display, and set Primary Wedding Ring |
| `/swag melt` | `cityswag.use` | `true` | Melt unequipped jewelry near a Loom for 85% materials back |
| `/swag pockets` (`/swag bag`) | `cityswag.use` | `true` | Open worn Cargo Pockets and your equipped bag |
| `/swag closet` | `cityswag.use` | `true` | View or swap up to 5 saved outfits (swap near a Loom) |
| `/swag inspect [player]` | `cityswag.use` | `true` | Inspect your own or another player's outfit |
| `/swag repair` | `cityswag.use` | `true` | Repair worn clothes to 100% Condition near a Loom |
| `/swag lookbook [search]` | `cityswag.use` | `true` | Browse, search, and upvote published designs |
| `/swag presets` | `cityswag.design` | `op` | Pick a Clothing, Jewelry, or Bag template |
| `/swag drafts` | `cityswag.design` | `op` | Open, rename, recolor (`Q`), or publish saved drafts |
| `/swag layers` | `cityswag.design` | `op` | Mix preview layers on your studio mannequin while painting |
| `/swag make [name]` | `cityswag.design` | `op` | Publish your active draft |
| `/swag tailor` | `cityswag.design` | `op` | Craft clothes, jewelry, bags, or 16-use patterns near a Loom |
| `/swag upgrades` | `cityswag.design` | `op` | Add clothing upgrades or add ore to jewelry near a Loom |
| `/swag factory [list]` | `cityswag.design` | `op` | Set up or manage `[Barrel] [Loom] [Barrel]` factories |
| `/swag mannequin [list]` | `cityswag.design` | `op` | Set up or manage shop mannequins |
| `/swag template <type>` | `cityswag.command.template` | `op` | Open a painting canvas anywhere without a Loom |
| `/swag staff [search]` | `cityswag.command.staff` | `op` | View and remove rule-breaking designs |
| `/swag reload` | `cityswag.command.reload` | `op` | Reload CitySwag YAML configs |

## Docs

- [Configuration (`config.yml`, `tailoring.yml`, `infusions.yml`, `jewelry.yml`, `factories.yml`, `mannequins.yml`, `guis.yml`)](docs/CONFIGURATION.md)
- [Permissions & LuckPerms](docs/PERMISSIONS.md)
- [Plugin Integrations](docs/INTEGRATIONS.md)
- [Developer API (`EffectBridge`)](docs/API.md)

## Building

Requires **Java 25** and **Maven 3.9+**:

```bash
mvn clean test package
```

Output JAR: `target/CitySwag-2.0.0.jar`

## License

GNU Affero General Public License v3.0 (`AGPL-3.0`). See [LICENSE](LICENSE).
