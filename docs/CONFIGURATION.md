# Configuration Guide

`CitySwag` generates seven configuration files inside `plugins/CitySwag/` on first startup (`maps.yml` is managed internally for virtual studio canvas map IDs and should not be edited by hand). Run `/swag reload` after editing YAML files to apply changes live.

---

## Ingredient Syntax (`MATERIAL`, `nexo:`, `minetorio:`)

Every recipe list across `tailoring.yml`, `infusions.yml`, `jewelry.yml`, and `factories.yml` uses the same ingredient parser:

- **Vanilla Bukkit Material:** `"LEATHER"`, `"STRING:4"`, `"DIAMOND_BLOCK:8"`, `"POTION:1"` (consuming `POTION` automatically returns an empty `GLASS_BOTTLE`). Vanilla matchers strictly reject custom Nexo items, Minetorio parts, and CitySwag garments so players never lose custom items to a vanilla recipe.
- **Custom Nexo Item:** `"nexo:cotton_bolt:4"`, `"nexo:blue_cyber_ingot:8"`.
- **Optional Minetorio Item:** `"minetorio:mt_advanced_spare_parts:2"` (if `Minetorio` is installed).

---

## 1. `config.yml` (Database, Publishing, Resource Pack & Messages)

### Database (`SQLite` or `MySQL`)
```yaml
settings:
  database:
    type: sqlite # "sqlite" (plugins/CitySwag/designs.db) or "mysql"
    mysql:
      hostname: "localhost"
      port: 3306
      database: "CitySwag"
      username: "root"
      password: ""
      arguments: "?characterEncoding=utf8&useSSL=true"
```
All schema migrations (`cityswag_designs`, `cityswag_drafts`, `cityswag_upvotes`, `cityswag_pockets`, `cityswag_factories`, `cityswag_corp_roles`, `cityswag_closet`, `cityswag_mannequins`, `cityswag_accessories`) run automatically and idempotently on startup.

### Studio & Publishing Limits
- `default-draft-slots: 5` / `max-draft-slots: 20` (override per group with `cityswag.drafts.<N>`).
- `studio-max-distance: 6.0` (auto-saves and closes the easel if the painter walks further away).
- `publishing.min-uv-coverage: 0.15` (requires at least `15%` of the template's UV area to be painted).
- `publishing.cooldown-seconds: 30`
- `publishing.registration-fee: 0.0` (charged via `Vault`, or from the company treasury when `CityCorp` is installed and publishing under a company brand).
- `publishing.max-designs-per-player: 25` / `max-designs-per-corp: 75` / `max-limited-editions: 500`.

### Nexo External Pack & Temporary HTTP Pack Server
```yaml
  pack-dir: "plugins/Nexo/pack/external_packs/CitySwag"
  pack-reload-command: "nexo reload pack"
  pack-reload-delay-seconds: 0

  temp-pack-server:
    enabled: true
    bind-host: "0.0.0.0"
    port: 8765
    public-url: "http://YOUR_SERVER_IP:8765"
```
- **Recommended Production Flow (`pack-reload-delay-seconds: 0`):** Leave automatic global Nexo reloads off so publishing never interrupts online players. Published assets are written immediately into `plugins/Nexo/pack/external_packs/CitySwag` so they compile into Nexo's main `pack.zip` automatically on the next server restart (or `/nexo reload pack`). In the meantime, `TempPackServer` hosts a lightweight stacked pack that never auto-reloads bystanders; players only load it manually when they want via `/swag sync` (or the Lookbook / Inspect `Sync New Textures` button), and `Test Fit` uses it on the studio canvas. Whenever `plugins/Nexo/pack/pack.zip` updates, `CitySwag` detects the new timestamp and retires the temporary pack entries automatically.
- **Reverse Proxy Support:** You can proxy `https://packs.example.com` to `127.0.0.1:8765` (`bind-host: "127.0.0.1"`, `public-url: "https://packs.example.com"`).

### Discord Moderation Webhook
```yaml
  discord-webhook:
    enabled: false
    url: "https://discord.com/api/webhooks/..."
    username: "CitySwag Audit"
```
When enabled, every newly published design posts an embed with designer, brand, collection, edition cap, design ID, and a rendered `320x160` front/back PNG preview card for staff review.

---

## 2. `tailoring.yml` (Clothing Scaling, Quality Tiers, Patterns & Repairs)

- `slot-scaling.<HAT|SHIRT|PANTS|BOOTS>`: Controls `fabric`, `thread`, and total proportional `dyes` per clothing slot.
- `dye-accent-threshold: 0.05`: Any painted hue covering at least `5%` of painted pixels is guaranteed at least `1` matching vanilla dye in the recipe.
- `tiers.<STANDARD|REFINED|PRIME>`: Defines display name, color tag, quality score (`45 / 72 / 95`), `max-condition-hits` (`150 / 300 / 500`), selectable `fabric-options`, `extra-ingredients`, and optional `Vault` crafting `fee`.
- `master-pattern`: Configures `uses` (`16`), item `material`, `ingredients`, and `fee` for printing Unlimited production patterns.
- `steam-repair`: Ingredients (`STRING:2`, `POTION:1`) and optional `fee` to restore damaged clothes to `100%` Condition at a Loom.

---

## 3. `infusions.yml` (Clothing Upgrades & Brand Set Synergy)

- `max-infusions-per-garment: 2` (clamped `1..4`).
- `collection-synergy`: Configures `required-pieces: 4` and `bonus-multiplier: 1.10` (`+10%` stats when wearing 4 pieces above `0%` Condition from the same `Brand + Collection`).
- `infusions.<id>`: Configure `name`, `icon`, `allowed-slots`, `ingredients`, and `slots-by-tier` or `value-by-tier` for all 7 built-in upgrade types (`POCKETS`, `ARMOR`, `SPEED`, `FALL_REDUCTION`, `THERMAL_REDUCTION`, `HYDRO`, `MASK_FILTER`).

---

## 4. `jewelry.yml` (3D Rider Governor, 6 Materials `8..1,728`, Melting, Bags & Rings)

### Crowd-Proof 3D Packet Rider Governor
```yaml
rider-renderer:
  enabled: true
  max-visible-per-player: 3
  normal-view-radius: 20.0
  crowd-threshold-players: 25
  crowd-view-radius: 11.0
  rotation-interval-ticks: 4
  min-yaw-delta-degrees: 6.0
  max-packets-per-tick: 160
  show-riders-to-self: false
```
- Uses zero world entities (`0` server tick cost, `0` chunk save bloat).
- Automatically shrinks view radius from `20m` to `11m` when `25+` players gather in one area, sends `0` packets while standing still (`< 6.0 deg` yaw change), and caps global rotation packets per tick.

### Customizing the 6 Jewelry Materials (`8 -> 1,728`)
Out of the box, `jewelry.yml` uses pure vanilla materials (`LAPIS_BLOCK`, `GOLD_BLOCK`, `EMERALD_BLOCK`, `DIAMOND_BLOCK`, `NETHERITE_INGOT`, and `AMETHYST_BLOCK`). Any of the 6 slots can be renamed and pointed at a custom `nexo:<id>` item:

```yaml
materials:
  AZALITE:
    display-name: "Azalite"
    unit-label: "Azalite Ingot"
    color: "<#5B6CFF>"
    icon: "LIGHT_BLUE_DYE"
    item: "nexo:blue_cyber_ingot"
    density: 0.60
```
All menus, item tooltips, `/swag melt` refunds, Factory selectors, and the in-game `/swag guide` automatically adapt to your configured `display-name`, `unit-label`, `color`, `icon`, `item`, and `density`.

### Weight Slowdown, `85%` Melting, Bags, Wedding Rings & Pickpocketing
- `weight-encumbrance`: `free-weight-units: 64.0` (`0%` speed penalty at or below `64` effective weight units), scaling smoothly up to `max-speed-penalty: 0.18` (`-18%` walk speed) at `max-weight-units: 8640.0`.
- `melting`: `enabled: true`, `return-rate: 0.85` (`floor(invested * 0.85)` returned via `/swag melt` near a Loom).
- `pins`: `iron-ingots: 2`, `dyes: 1` (purely cosmetic `0`-weight Pins).
- `bags`: Configures fabric/thread/dye counts, `slots-by-tier` (`6 / 9 / 18`), and `clasp-by-tier` ingredients for Wearable Bags.
- `wedding-rings`: `require-marriage-master-when-installed: true` and `partner-radius: 20.0`.
- `pickpocketing`: `allow-clothing-theft: false` and `allow-jewelry-theft: false` (both off by default; only consulted if `CityPolice` is installed).
- `minetorio-factory-power`: Optional `1.5x` speed and `-50%` Tune-Up wear overclock when an authorized `Minetorio` Battery sits adjacent to a Factory Loom (ignored when `Minetorio` is not installed).

---

## 5. `factories.yml`, `mannequins.yml` & `guis.yml`

- **`factories.yml`:** Configures `setup-ingredients` (defaults to `REDSTONE_BLOCK:2`, `PISTON:2`), `limits` (`max-per-player: 2`, `max-per-corp: 6`), `cycle-seconds` (`20 / 30 / 45`), and `maintenance` (`interval-items: 32`, `ingredients: ["COPPER_INGOT:2", "STRING:4"]`).
- **`mannequins.yml`:** Configures Closet `max-outfits: 5` & `combat-cooldown-seconds: 15`, plus Storefront Mannequin `max-per-chunk: 4`, `max-per-player: 4`, `max-per-corp: 8`, and `try-on-seconds: 12`.
- **`guis.yml`:** MiniMessage titles for every chest GUI and staff moderation card lore.
