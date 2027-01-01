# CitySwag

Open-source custom clothing, jewelry, wearable bags, pockets, wardrobe closets, storefront mannequins, and garment factory plugin for **Paper / Purpur 26.2+ (Java 25)** under **GNU AGPLv3**.

Players with the designer permission (`cityswag.design` or `cityswag.artist`) paint custom armor and 16x16 accessories in-game on a 3-map easel at any Loom, publish designs under personal or company brands, craft physical copies with fabric tiers and upgrades, and mass-produce Unlimited stock in `[Barrel] [Loom] [Barrel]` factories. All players (`cityswag.use`, enabled by default) can buy and wear custom gear, store items in Cargo Pockets and Wearable Bags, swap saved outfits in their Closet, inspect players, repair worn clothes, and melt unequipped jewelry back into raw materials.

## Requirements

- **Server:** Paper or Purpur **26.2+** (tested on `26.2` and `26.3`)
- **Java:** **Java 25**
- **Required Plugin:** **[Nexo](https://polymart.org/resource/nexo.6901)** (stages published equipment layers and 16x16 item models into `plugins/Nexo/pack/external_packs/CitySwag`)
- **Optional Plugins:** `Vault`, `WorldGuard`, `Bolt`, `MarriageMaster`, `MarriagePaper`, `WeaponMechanics`, `LiteFish`, `LiteFishSellLimit`, plus optional CityRP ecosystem soft-hooks (`CityCorp`, `Minetorio`, `CityArmory`, `CityHealth`, `CitySpices`, `CityPolice`, `CityVehicles`, `CityMines`, `CityDeath`). None of these are required to compile or run `CitySwag`.

## Core Features

### 1. In-Game 3-Map Painting Studio & 1-Click Colorways
- **Sneak + Right-Click any Loom** to open the Clothing Studio (a regular right-click still opens the vanilla Banner Loom).
- **3 Categories & Starter Templates:** Paint **Clothes** (`Hat`, `Shirt`, `Pants`, `Boots` on humanoid armor UV sheets), **Jewelry** (`Eyewear`, `Neck`, `Wrist`, `Ring`, `Pin` on zoomed `16x16` pixel grids), and **Wearable Bags** (`Backpack`, `Duffel Bag`, `Briefcase` on `16x16` pixel grids).
- **3-Map Canvas:**
  - **Left Map (`128x128`):** Front and back preview over the painter's real `64x64` Minecraft skin, `LAYERS` outfit mixer, and `TEST FIT` 3D armor stand preview.
  - **Center Map (`128x128`):** Interactive pixel canvas with brush cursor, skin alignment guides, mirror symmetry (`SYM`), brush sizes `1-4`, `DRAW / FILL / PICK / ERASE / LINE / RECT`, and `UNDO / REDO`.
  - **Right Map (`128x128`):** 128 palette swatches, custom 24-bit `#HEX` color dialog, 8 saved custom swatches, `MAKE` (publish), and `DONE`.
- **1-Click Colorway Cloning:** Press `Q` on any saved draft in `/swag drafts` to shift its main color (or all colors) to a new swatch or `#HEX` code while preserving all shading and contrast.

### 2. Publishing, Instant Temp Packs & Brand Set Bonuses
- **Instant Texture Delivery:** Published designs write directly into `plugins/Nexo/pack/external_packs/CitySwag` and are immediately served to online wearers and viewers via `CitySwag`'s built-in HTTP stacked pack server until your next `/nexo reload pack` or server restart.
- **Unlimited vs Limited Editions:** Publish Unlimited stock (`Max Copies: 0`, stackable when unequipped and un-engraved for ChestShop retail) or numbered Limited Editions (`#1/10`, hand-crafted only, patterns disabled).
- **4-Piece & 5-Piece Brand Set Bonuses:** Wearing 4 clothing items above `0%` Condition from the same `Brand + Collection` grants `+10%` to active clothing upgrade stats. Matching jewelry can act as a wildcard for 1 clothing slot, or upgrade a full 4-piece clothing set + matching jewelry to `+15%`.

### 3. Supply-Chain Tailoring, Upgrades, Pockets & Repairs
- **Quality Tiers (`Standard 45` / `Refined 72` / `Prime 95`):** Better fabrics (`Leather` -> `Rabbit Hide / White Wool` -> `Phantom Membrane / Turtle Scute`) increase max Condition durability (`150 / 300 / 500` hits), upgrade scaling, and Wearable Bag capacity (`6 / 9 / 18` slots). Dyes scale proportionally to the actual colors painted on the design.
- **7 Clothing Upgrades (Max 2 per Garment):** `Cargo Pockets` (`3 / 6 / 9` slots on Shirt/Pants), `Kevlar Lining`, `Running Soles`, `Padded Soles`, `Thermal Lining`, `Waterproof Lining`, and `Filtered Mask`.
- **Cargo Pockets & Wearable Bags (`/swag pockets`, `/swag bag`):** Persistent SQLite/MySQL-backed storage bound to each item's UUID. Containers, shulkers, bundles, and other clothes are blocked against nesting. Players must empty pockets/bags before unequipping, and dying in a `keepInventory: false` zone spills stored contents onto the ground.
- **Condition & Loom Repairs (`/swag repair`):** Custom clothes never break or vanish. At `< 50%` Condition upgrades run at half strength; at `0%` stats pause and pockets become withdraw-only until repaired at any Loom (`2x String + 1x Water Bottle`, returning the empty bottle).

### 4. 6-Material Jewelry Resource Sink (`8` to `1,728`), Weight & `85%` Melting
- **6-Slot Accessory Loadout (`/swag jewelry`) & Zero-Entity 3D Packet Riders:** Equip `Eyewear`, `Neck`, `Bag`, `Wrist`, `Ring`, and `Pin`. Up to `3` eligible slots (`Eyewear`, `Neck`, `Bag`, `Wrist`) render in 3D on the character using zero-world-entity packet `ItemDisplay` riders with an automatic crowd radius governor (`20m` normal, `11m` in `25+` player crowds, quantized `6 deg` rotation threshold, global packet cap).
- **6 Configurable Materials & 7 Strict Step Milestones:** Stat jewelry (`Eyewear`, `Neck`, `Wrist`, `Ring`) is crafted from **Lapis**, **Gold**, **Emerald**, or **Diamond** blocks, **Netherite Ingots**, or **Amethyst** blocks (configurable to any `nexo:<id>` ingot such as `Azalite` in `jewelry.yml`) across **7 strict milestones**: **`8`, `16`, `32`, `64`, `256`, `576`, and `1,728`**. Designers can craft at any milestone or add ore step-by-step in `/swag upgrades`. **Pins** are purely cosmetic (`2x Iron Ingot + 1x Dye`, `0` stats, `0` weight).
- **Duplicate Diminishing Returns & Heavy Weight Slowdown:** Wearing multiple pieces of the same material scales at `100% / 25% / 10% / 10%`. Total effective weight up to `64` units has `0%` slowdown; heavier high-tier stacks above `64` scale down to `-18%` walk speed (`0.60x` lightweight density on the 6th material, `1.25x` on Gold, `1.35x` on heavy fireproof Netherite).
- **Anti-Dupe `85%` Jewelry Melting (`/swag melt`):** Any player can melt unequipped stat jewelry near a Loom to recover `floor(invested * 0.85)` blocks or ingots (`8 -> 6`, `32 -> 27`, `1,728 -> 1,468`), with pre-checked empty slot verification and atomic item consumption.
- **Single-Primary Wedding Rings & Live Divorce Check:** Designers can craft a Matched Wedding Ring Pair (`2x` per-ring material cost) for married couples. Players can designate **one** Primary Protected Wedding Ring in `/swag jewelry` (kept on death + `0%` clothing wear within `20` blocks of their spouse). If a couple divorces in `MarriageMaster` / `MarriagePaper`, both players keep their rings and material stats, while wedding death-protection and the spouse aura end automatically.

### 5. Automated Factories, Wardrobe Closets & Storefront Mannequins
- **`[Barrel] [Loom] [Barrel]` Factories (`/swag factory`):** Place an Input Barrel and Output Barrel on opposite horizontal sides of a Loom to automate `16-Use Patterns` for Unlimited clothes, bags, pins, and base `8 / 16 / 32` jewelry while the chunk is loaded, with periodic `32`-item Tune-Ups.
- **Wardrobe Closet (`/swag closet`) & Outfit Inspection (`/swag inspect`):** Save and swap up to `5` full 10-piece outfits (4 clothes + 6 jewelry/bag slots) near a Loom outside combat, and inspect any player's equipped brands and jewelry weight.
- **Storefront Mannequins (`/swag mannequin`):** Register non-ticking Armor Stands (max `4` per chunk) to showcase outfits; customers right-click to preview the outfit on their own character in third-person (`F5`) and jump straight to the brand in `/swag lookbook`.

## Quickstart Installation

1. Install **Nexo** on a **Paper or Purpur 26.2+** server running **Java 25**.
2. Drop `CitySwag-2.0.0.jar` into `plugins/` and start the server once to generate `plugins/CitySwag/*.yml`.
3. **(Recommended for live previews before `/nexo reload`):** Open one TCP port for `temp-pack-server` in `plugins/CitySwag/config.yml` so players immediately see newly published designs and `TEST FIT` previews without reloading Nexo:
   ```yaml
   settings:
     pack-dir: "plugins/Nexo/pack/external_packs/CitySwag"
     temp-pack-server:
       enabled: true
       bind-host: "0.0.0.0"
       port: 8765
       public-url: "http://YOUR_SERVER_IP_OR_DOMAIN:8765"
   ```
4. Grant `cityswag.design` (or `cityswag.artist`) to your designer/artist LuckPerms group (`cityswag.use` and `cityswag.command.guide` are already enabled for all players by default):
   ```text
   /lp group artist permission set cityswag.design true
   ```
5. Run `/swag reload` (or restart). Whenever Nexo rebuilds `plugins/Nexo/pack/pack.zip` (on `/nexo reload pack` or server restart), `CitySwag` automatically retires temporary packs for newly synced designs.

## Commands

All commands use `/swag` (alias: `/cityswag`) and filter tab-completion and `/swag` help output by permission:

| Command | Permission | Default | Description |
| :--- | :--- | :--- | :--- |
| `/swag guide` | `cityswag.command.guide` | `true` | Open the 10-section in-game handbook dialog |
| `/swag menu` | `cityswag.use` | `true` | Open the main CitySwag menu |
| `/swag jewelry` | `cityswag.use` | `true` | Equip custom jewelry & wearable bags and toggle 3D riders |
| `/swag melt` | `cityswag.use` | `true` | Melt unequipped jewelry near a Loom for `85%` materials back |
| `/swag pockets` (`/swag bag`) | `cityswag.use` | `true` | Open storage on worn Cargo Pockets and your Wearable Bag |
| `/swag closet` | `cityswag.use` | `true` | View or swap up to 5 saved 10-slot outfits (swap near a Loom) |
| `/swag inspect [player]` | `cityswag.use` | `true` | Inspect your own or another player's 10-slot outfit & brand |
| `/swag sync` | `cityswag.command.sync` | `true` | Manually load newly published textures before the next server restart |
| `/swag repair` | `cityswag.use` | `true` | Restore worn clothing Condition to `100%` near a Loom |
| `/swag lookbook [search]` | `cityswag.use` | `true` | Browse, filter, and upvote published designs |
| `/swag presets` | `cityswag.design` | `op` | Pick a Clothing, Jewelry, or Wearable Bag template |
| `/swag drafts` | `cityswag.design` | `op` | Paint, rename, clone colorways (`Q`), or publish saved drafts |
| `/swag layers` | `cityswag.design` | `op` | Mix preview layers on your studio mannequin while painting |
| `/swag make [name]` | `cityswag.design` | `op` | Publish your active painting draft |
| `/swag tailor` | `cityswag.design` | `op` | Craft clothes, jewelry (`8..1,728`), bags, or 16-use patterns |
| `/swag upgrades` | `cityswag.design` | `op` | Add linings to clothes or step jewelry up to the next ore milestone |
| `/swag factory [list]` | `cityswag.design` | `op` | Register or manage `[Barrel] [Loom] [Barrel]` factories |
| `/swag mannequin [list]` | `cityswag.design` | `op` | Register or manage storefront Armor Stand mannequins |
| `/swag template <type>` | `cityswag.command.template` | `op` | Open a floating painting studio anywhere without a Loom |
| `/swag staff [search]` | `cityswag.command.staff` | `op` | Moderate designs (`Shift + Right-Click` reverts to plain items) |
| `/swag reload` | `cityswag.command.reload` | `op` | Reload all CitySwag YAML configuration files |

## Documentation

- [Configuration Guide (`config.yml`, `tailoring.yml`, `infusions.yml`, `jewelry.yml`, `factories.yml`, `mannequins.yml`, `guis.yml`)](docs/CONFIGURATION.md)
- [Permissions & LuckPerms Role Setup](docs/PERMISSIONS.md)
- [Required & Optional Plugin Integrations](docs/INTEGRATIONS.md)
- [Developer API & Reflection Bridge (`EffectBridge`)](docs/API.md)

## Building from Source

Requires **Java 25** and **Maven 3.9+** (zero private repositories; builds strictly against PaperMC's public Maven repository):

```bash
mvn clean test package
```

Compiled JAR: `target/CitySwag-2.0.0.jar`

## License

GNU Affero General Public License v3.0 (`AGPL-3.0`). See [LICENSE](LICENSE).
