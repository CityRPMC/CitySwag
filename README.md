# CitySwag

ArtMap-style in-game custom clothing studio for **Paper / Purpur 26.3+** (Java 25), featuring a live 3D mannequin preview, Nexo `external_packs` integration, designer blueprints, and Vault economy support.

## Features
- **Placeable Design Easels:** Right-click to enter a crash-safe studio session with 1px/2px brushes, flood fill, eyedropper, eraser, horizontal mirror symmetry, undo/redo, and a 36-swatch + custom `#HEX` color palette.
- **Live 3D Mannequin Preview:** Real-time per-player 3D `TextDisplay` mannequin spawned next to the easel (visible only to the designer, rotatable in 45° steps, zero resource pack reloads).
- **Web 3D Preview Endpoint:** Optional embedded HTTP server serving live draft textures (`/preview/<token>/texture.png`) and an interactive preview page (`/preview/<token>`).
- **Nexo Pack Export (No Auto-Reload Spam):** Compiles `64×32` PNG armor textures and native 26.3+ `equipment` JSON assets into `plugins/Nexo/pack/external_packs/CitySwag`. Syncs only on `/cityswag sync`, server restart, or an optional scheduled interval.
- **Physical Designer Garments & Anti-Tamper:** Dyed leather armor with native `equippable` `asset_id`, brand/collection/edition lore, optional custom defense attributes, and protection against cauldron washing, crafting re-dyeing, anvil spoofing, and revoked designs.
- **Blueprints & Economy:** Whitelisted designers (`cityswag.designer`) save blueprints, set optional Limited Edition caps (`#1/25`), and sew physical copies using configurable leather materials + Vault currency.
- **Storage:** SQLite by default, with MySQL / MariaDB support.

## Commands & Permissions
| Command | Permission | Description |
| :--- | :--- | :--- |
| `/cityswag easel` | `cityswag.designer` | Receive a placeable Design Easel |
| `/cityswag blueprints` | `cityswag.designer` | Open your drafts, blueprints, and sewing GUI |
| `/cityswag preview` | `cityswag.designer` | Generate a live Web 3D Preview link for your active draft |
| `/cityswag sync` | `cityswag.admin` | Export all published designs and trigger Nexo pack reload |
| `/cityswag revoke <id>` | `cityswag.admin` | Revoke a design and delete its Nexo assets |
| `/cityswag reload` | `cityswag.admin` | Reload `config.yml` |

Aliases: `/swag`, `/clothes`.

## Building
Requires **JDK 25**:
```bash
gradle clean test jar
```
The compiled JAR is output to `build/libs/CitySwag-1.0.0.jar`.
