# CitySwag

Custom clothing studio, tailoring, and garment production plugin for CityRP (`Paper 26.2+`, `Java 25`, `Nexo`).

## Phase 1 Studio Workflow
1. **Sneak + Right-Click any `Loom`** in the world to open the **Clothing Atelier** *(normal Right-Click remains the vanilla Banner Loom)*.
2. Pick a starter silhouette (**Beanie, Baseball Cap, Bucket Hat, T-Shirt, Pullover Hoodie, Varsity Jacket, Street Shorts, Denim Jeans, Cargo Pants, Low-Top Sneakers, Retro High-Tops, Combat Boots**, or **Clear Canvas**) or resume one of your named drafts.
3. Paint across the private **3-Map Floating Studio**:
   - **Left Map (`128×128`):** Live Front + Back full-body preview of your real `64×64` Minecraft skin wearing your active garment + matching outfit pieces, plus clickable **`OUTFIT:ON`** and **`TEST FIT`** buttons.
   - **Center Map (`128×128`):** Multi-panel UV sheet with faint player-skin alignment guides inside transparent areas, live brush cursor highlight, and rubber-band shape previews.
   - **Right Map (`128×128`):** 128 map swatches, **`#HEX`** custom 24-bit RGB color picker + 8 recent color slots, **`DRAW` / `FILL` / `PICK` / `ERASE` / `LINE` / `RECT`**, Mirror Symmetry (**`SYM`**), Brush Size (**`SZ 1–4`**), **`UNDO` / `REDO`**, **`MAKE`** (Publish), and **`DONE`** (Save draft & close).

## Commands
| Command | Permission | Description |
| --- | --- | --- |
| `/swag drafts` | `cityswag.design` | Manage, rename, group into Collections, or resume saved drafts |
| `/swag presets` | `cityswag.design` | Start a new draft from a starter silhouette |
| `/swag make <name>` | `cityswag.design` | Publish your active painting as a wearable design |
| `/swag designs [designer]` | `cityswag.design` | Browse published clothing designs |
| `/swag template [type]` | `cityswag.command.template` | Open a floating studio anywhere without a Loom (staff/testing) |
| `/swag staff [designer]` | `cityswag.command.staff` | Moderate designs (`Shift + Right-Click` reverts items to plain leather) |
| `/swag reload` | `cityswag.command.reload` | Reload `config.yml` and `guis.yml` |

## Build
```bash
mvn clean test package
```
