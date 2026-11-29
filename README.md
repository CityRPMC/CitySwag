# CitySwag

Custom clothing design, proportional dye tailoring, functional textile infusions, and automated garment factories for **Paper / Purpur 26.3+** (Java 25).

## Gameplay Loop

1. **Design Studio (`/swag easel`)**: Place an easel on a wall and paint `64×32` armor UV panels using 1px/2px brushes, flood fill, 2-click lines/boxes, symmetry, saved `#HEX` brand palettes, and `Q`-key quick undo. A per-player 3D `TextDisplay` mannequin updates beside the easel in real time.
2. **Drafts & Moderation (`/swag drafts`, `/swag moderate`)**: Pending designs wait in the staff moderation queue (with live 3D mannequin inspection and return-to-draft revision) before exporting to `plugins/Nexo/pack/external_packs/CitySwag`. Once produced, blueprints lock permanently.
3. **Dynamic 8-Dye Proportional Recipes**: Every garment requires `8` dyes apportioned in CIE `L*a*b*` perceptual space from the colors painted on its canvas. Standard dyes contribute a `60%` material grade; Loom-refined **Colorfast Pigments** contribute `95%`.
4. **Tailoring Loom (`Sneak + Right-Click Loom`)**: Run two skill checks (*Dye & Tension Valves* + *Seam Stitching*) to tailor single garments (required for Limited Editions `#1/25`) or **16-use Master Patterns** across five quality tiers: `Ruined`, `Rough`, `Standard`, `Refined`, and `Prime`.
5. **Functional Infusions (`infusions.yml`)**: Attach up to `2` Nexo or vanilla additives per recipe (such as Nexo `icefish` for `-6%` to `-15%` underwater air loss, `gemfish` swim speed, `Cargo Rigging` pockets, thermal insulation, cushioned soles, or padded inserts). Wearing 4 pieces from the same `Brand + Collection` grants a `+10%` synergy bonus.
6. **Automated Factory Lines (`/swag factory add`)**: Build horizontal `Barrel — Loom — Barrel` lines, run Tension Calibration to unlock `8` runs, and feed hoppers with a Master Pattern, leather base, string, proportional dyes, and infusion items.
7. **Non-Destructive Condition & Steaming**: Garments never shatter. Combat lowers Condition (`100% -> 0%`), scaling down bonuses below `50%` (*Worn*) and `15%` (*Tattered*) until steamed at a Loom.

## Commands

- `/swag` — Open the main hub
- `/swag guide` — Open the 9-chapter in-game Clothing Handbook
- `/swag easel` — Receive a Design Easel (`cityswag.draw`)
- `/swag drafts` — Manage saved drafts
- `/swag lookbook` — Browse and rate approved clothing
- `/swag pockets` — Open Cargo Rigging pockets on worn gear
- `/swag colors <set|remove|list>` — Manage personal `#HEX` brand colors
- `/swag brand <trust|untrust|list>` — Share blueprints & factory access with teammates
- `/swag factory <add|remove|status>` — Register or inspect `Barrel — Loom — Barrel` lines
- `/swag moderate` — Staff moderation queue (`cityswag.moderator`)
- `/swag sync | revoke <id> | reload` — Admin controls (`cityswag.admin`)

## Build & Test

Requires **JDK 25**:
```bash
gradle clean test jar
```
Output artifact (with SQLite JDBC bundled): `build/libs/CitySwag-2.0.0.jar`.
