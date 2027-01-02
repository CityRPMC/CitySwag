# Configuration

CitySwag creates seven config files in `plugins/CitySwag/` on first startup (`maps.yml` stores internal studio map IDs and should not be edited manually). Run `/swag reload` after editing YAML files.

---

## Recipe Item Format

All ingredient lists in `tailoring.yml`, `infusions.yml`, `jewelry.yml`, and `factories.yml` accept:

- **Vanilla Materials:** `"LEATHER"`, `"STRING:4"`, `"DIAMOND_BLOCK:8"`, `"POTION:1"` (using `POTION` returns an empty `GLASS_BOTTLE`). Vanilla entries ignore custom Nexo items, Minetorio parts, and CitySwag garments so custom items are never consumed by accident.
- **Nexo Items:** `"nexo:cotton_bolt:4"`, `"nexo:blue_cyber_ingot:8"`.
- **Minetorio Items:** `"minetorio:mt_advanced_spare_parts:2"` (when `Minetorio` is installed).

---

## 1. `config.yml`

### Database (`sqlite` or `mysql`)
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
Tables are created and updated automatically on startup.

### Studio & Publishing
- `default-draft-slots: 5` / `max-draft-slots: 20` (override per group with `cityswag.drafts.<N>`).
- `studio-max-distance: 6.0` (saves and closes the canvas if the player walks away).
- `publishing.min-uv-coverage: 0.15` (minimum painted area required to publish, default 15%).
- `publishing.cooldown-seconds: 30`
- `publishing.registration-fee: 0.0` (charged through `Vault`, or from the company balance when `CityCorp` is installed).
- `publishing.max-designs-per-player: 25` / `max-designs-per-corp: 75` / `max-limited-editions: 500`.

### Nexo Pack Folder & Temp Pack Server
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
- Keep `pack-reload-delay-seconds: 0` so publishing does not reload Nexo for the whole server.
- New designs write directly to `plugins/Nexo/pack/external_packs/CitySwag`, so Nexo packs them into `plugins/Nexo/pack/pack.zip` on the next server restart (or `/nexo reload pack`).
- Before a restart, `temp-pack-server` hosts a small stacked pack for studio `TEST FIT` previews and manual `/swag sync` requests. It never pushes reloads automatically to nearby players, and it clears old entries once `pack.zip` updates.
- You can also put it behind a reverse proxy (`bind-host: "127.0.0.1"`, `public-url: "https://packs.example.com"`).

### Discord Audit Webhook
```yaml
  discord-webhook:
    enabled: false
    url: "https://discord.com/api/webhooks/..."
    username: "CitySwag Audit"
```
Posts an embed with the designer, brand, collection, edition limit, design ID, and a front/back PNG preview whenever a design is published.

---

## 2. `tailoring.yml`

- `slot-scaling.<HAT|SHIRT|PANTS|BOOTS>`: Base `fabric`, `thread`, and `dyes` counts per clothing slot.
- `dye-accent-threshold: 0.05`: Any color covering at least 5% of painted pixels adds at least 1 matching dye to the recipe.
- `tiers.<STANDARD|REFINED|PRIME>`: Display name, color tag, quality score (`45 / 72 / 95`), `max-condition-hits` (`150 / 300 / 500`), `fabric-options`, `extra-ingredients`, and optional `fee`.
- `master-pattern`: `uses` (`16`), `material`, `ingredients`, and `fee` for printing Unlimited patterns.
- `steam-repair`: `ingredients` (`STRING:2`, `POTION:1`) and optional `fee` to repair clothes to 100% Condition at a Loom.

---

## 3. `infusions.yml`

- `max-infusions-per-garment: 2` (1 to 4).
- `collection-synergy`: `required-pieces: 4` and `bonus-multiplier: 1.10` (+10% upgrade stats when wearing 4 pieces above 0% Condition from the same Brand and Collection).
- `infusions.<id>`: Name, icon, allowed slots, recipe ingredients, and per-tier values for `POCKETS`, `ARMOR`, `SPEED`, `FALL_REDUCTION`, `THERMAL_REDUCTION`, `HYDRO`, and `MASK_FILTER`.

---

## 4. `jewelry.yml`

### 3D Accessory Display Limits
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
- Renders 3D accessories with client packets rather than world entities.
- Drops view distance from 20 blocks to 11 blocks when 25+ players are nearby, skips rotation packets when players stand still (`< 6.0` degrees), and caps total packets per tick.

### Jewelry Materials (8 to 1,728)
By default, `jewelry.yml` uses vanilla materials (`LAPIS_BLOCK`, `GOLD_BLOCK`, `EMERALD_BLOCK`, `DIAMOND_BLOCK`, `NETHERITE_INGOT`, and `AMETHYST_BLOCK`). You can point any slot at a custom `nexo:<id>` item:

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
Menus, item lore, `/swag melt` refunds, Factory options, and `/swag guide` read from these fields.

### Weight, Melting, Bags, Wedding Rings & Pickpocketing
- `weight-encumbrance`: `free-weight-units: 64.0` (no slowdown at or below 64 weight units), scaling up to `max-speed-penalty: 0.18` (-18% walk speed) at `max-weight-units: 8640.0`.
- `melting`: `enabled: true`, `return-rate: 0.85` (returns `floor(invested * 0.85)` via `/swag melt` near a Loom).
- `pins`: `iron-ingots: 2`, `dyes: 1` (cosmetic Pins with 0 weight).
- `bags`: Fabric, thread, and dye counts, `slots-by-tier` (`6 / 9 / 18`), and `clasp-by-tier` ingredients.
- `wedding-rings`: `require-marriage-master-when-installed: true` and `partner-radius: 20.0`.
- `pickpocketing`: `allow-clothing-theft: false` and `allow-jewelry-theft: false` (both off by default; used only if `CityPolice` is installed).
- `minetorio-factory-power`: `1.5x` speed and 50% less Tune-Up wear when an authorized `Minetorio` Battery sits next to a Factory Loom.

---

## 5. `factories.yml`, `mannequins.yml` & `guis.yml`

- **`factories.yml`:** `setup-ingredients` (default `REDSTONE_BLOCK:2`, `PISTON:2`), `limits` (`max-per-player: 2`, `max-per-corp: 6`), `cycle-seconds` (`20 / 30 / 45`), and `maintenance` (`interval-items: 32`, `ingredients: ["COPPER_INGOT:2", "STRING:4"]`).
- **`mannequins.yml`:** Closet `max-outfits: 5` and `combat-cooldown-seconds: 15`, plus Mannequin `max-per-chunk: 4`, `max-per-player: 4`, `max-per-corp: 8`, and `try-on-seconds: 12`.
- **`guis.yml`:** MiniMessage titles for menus and staff moderation lore.
