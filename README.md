# CitySwag

Custom clothing studio, `CityCorp` fashion brands, tailoring, and garment production plugin for CityRP (`Paper 26.2+`, `Java 25`, `Nexo`, `Vault`, `CityCorp`).

## Studio & Publishing Workflow (Phases 1 & 2)
1. **Sneak + Right-Click any `Loom`** to open the **Clothing Atelier** *(normal Right-Click remains the vanilla Banner Loom)*.
2. Start from one of **16 starter silhouettes** (*Beanie, Cap, Bucket Hat, T-Shirt, Hoodie, Varsity Jacket, Shorts, Jeans, Cargo Pants, Sneakers, High-Tops, Combat Boots*, or *Clear Canvas*) or resume a saved draft.
3. Paint across the private **3-Map Floating Studio**:
   - **Left Map (`128×128`):** Live Front + Back full-body preview of your real `64×64` Minecraft skin wearing your active garment + any selected **`LAYERS`** (other saved drafts, published pieces, or worn items), plus **`TEST FIT`** real 3D armor stand preview.
   - **Center Map (`128×128`):** Multi-panel UV sheet with faint player-skin alignment guides, live brush cursor highlight, and rubber-band shape previews.
   - **Right Map (`128×128`):** 128 map swatches, **`#HEX`** custom 24-bit RGB color picker + 8 custom slots, **`DRAW` / `FILL` / `PICK` / `ERASE` / `LINE` / `RECT`**, Mirror Symmetry (**`SYM`**), Brush Size (**`SZ 1–4`**), **`UNDO` / `REDO`**, **`MAKE`** (Publish), and **`DONE`**.
4. Click **`MAKE`** (or run `/swag make [name]`) to configure your **Name**, **Brand** (`Independent` or any **`CityCorp`** business you belong to), **Collection**, and **Edition Cap** (`Unlimited` vs `Limited Edition #1 of N`), with instant staging to Nexo, automatic temporary stacked pack delivery for unsynced items, and optional Discord webhook PNG audit cards.

## Commands
| Command | Permission | Description |
| --- | --- | --- |
| `/swag drafts` | `cityswag.design` | Manage, rename, group into Collections, or publish saved drafts |
| `/swag layers` | `cityswag.design` | Mix saved drafts & published designs on your live preview mannequin |
| `/swag presets` | `cityswag.design` | Start a new draft from a starter silhouette |
| `/swag make [name]` | `cityswag.design` | Open the Publish Blueprint menu for your active painting |
| `/swag lookbook [filter]` | `cityswag.design` | Browse, search by Brand/Designer, sort, and upvote published designs |
| `/swag template [type]` | `cityswag.command.template` | Open a floating studio anywhere without a Loom (staff/testing) |
| `/swag staff [filter]` | `cityswag.command.staff` | Moderate designs (`Shift + Right-Click` reverts items to plain leather) |
| `/swag sync` | `cityswag.command.sync` | Trigger global Nexo pack reload and mark staged designs synced |
| `/swag reload` | `cityswag.command.reload` | Reload `config.yml` and `guis.yml` |

## Build
```bash
mvn clean test package
```
