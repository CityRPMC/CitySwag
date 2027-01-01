# Permissions & LuckPerms Guide

`CitySwag` separates **everyday player wear & utility** (`cityswag.use`, enabled for everyone by default) from **designing, crafting, upgrading, and manufacturing** (`cityswag.design` / `cityswag.artist`, gated to `op` by default so servers can assign it to an Artist, Tailor, or Designer permission group).

---

## Permission Nodes

| Permission Node | Default | Grants |
| :--- | :--- | :--- |
| `cityswag.command.guide` | `true` | Open the 10-page `/swag guide` handbook dialog |
| `cityswag.command.sync` | `true` | Run `/swag sync` to manually load custom designs published since the last server restart |
| `cityswag.use` | `true` | Open `/swag menu`, run `/swag sync`, equip `/swag jewelry`, open `/swag pockets` & `/swag bag`, store/swap outfits in `/swag closet`, inspect outfits with `/swag inspect`, repair clothes via `/swag repair`, melt unequipped jewelry (`85%`) via `/swag melt`, browse/upvote in `/swag lookbook`, and preview Storefront Mannequins |
| `cityswag.design` | `op` | Full Designer / Tailor access (includes `cityswag.use`): open the 3-Map Painting Studio at a Loom, save/clone colorways in `/swag drafts`, publish designs (`/swag make`), craft clothes/bags/patterns & `8..1,728` jewelry (`/swag tailor`), add clothing upgrades or incremental jewelry ore (`/swag upgrades`), register Storefront Mannequins (`/swag mannequin`), and build/run Factories (`/swag factory`) |
| `cityswag.artist` | `op` | Role alias with children `cityswag.design: true` and `cityswag.use: true` (convenient for servers with an `artist` role) |
| `cityswag.drafts.<N>` | `false` | Overrides a designer's maximum saved draft slots up to `settings.max-draft-slots` (for example `cityswag.drafts.10` or `cityswag.drafts.20`) |
| `cityswag.bypass.limits` | `false` | Bypass minimum `15%` UV paint coverage, publish cooldowns, per-player/per-corp design caps, factory/mannequin caps, and registration fees |
| `cityswag.command.template` | `op` | Run `/swag template <type>` (`/swag paint <type>`) to open a floating painting studio anywhere without standing near a Loom, and bypass nearby-Loom checks on Loom commands |
| `cityswag.command.copy` | `op` | `Shift + Left-Click` designs in `/swag lookbook` to spawn `0`-invested admin test copies (marked unmeltable to prevent resource duplication) |
| `cityswag.command.staff` | `op` | Open `/swag staff [search]` to audit designs across all brands and `Shift + Right-Click` to remove rule-breaking designs |
| `cityswag.command.reload` | `op` | Run `/swag reload` to reload YAML configuration files and refresh the unsynced pack bundle |

---

## Recommended LuckPerms Setup

### 1. Default Players (`default` group)
No extra LuckPerms command is required unless your server strips default Bukkit permissions. Both `cityswag.use` and `cityswag.command.guide` default to `true`:
```text
/lp group default permission set cityswag.use true
```

### 2. Artists / Designers (`artist` group)
Grant `cityswag.design` (or `cityswag.artist`) strictly to the permission group(s) allowed to paint, publish, craft, upgrade, and run factories:
```text
/lp group artist permission set cityswag.design true
/lp group artist permission set cityswag.drafts.10 true
```
*(Want every player on a creative or casual survival server to paint and craft? Run `/lp group default permission set cityswag.design true`.)*

### 3. Moderators (`moderator` group)
Allow moderators to audit and remove rule-breaking designs without granting free item spawning:
```text
/lp group moderator permission set cityswag.command.staff true
```

### 4. Administrators (`admin` group)
```text
/lp group admin permission set cityswag.design true
/lp group admin permission set cityswag.command.staff true
/lp group admin permission set cityswag.command.template true
/lp group admin permission set cityswag.command.copy true
/lp group admin permission set cityswag.command.reload true
/lp group admin permission set cityswag.bypass.limits true
```

---

## Optional `/corp` Company Role Permissions (`CityCorp`)

If the optional **`CityCorp`** plugin is installed on your server, `CitySwag` automatically registers three company-internal permissions inside `/corp` role management:

1. **`Tailor Garments`** (`cityswag_tailor`): Allows company employees (who also hold `cityswag.design`) to craft copies of designs published under that company's brand at a Loom.
2. **`Print Patterns`** (`cityswag_patterns`): Allows company managers to print `16-Use Patterns` for the company's Unlimited designs.
3. **`Manage Factories`** (`cityswag_factories`): Allows company employees to register, load, tune up, and edit company-owned Factories and Storefront Mannequins.

When `CityCorp` is **not** installed, all designs operate cleanly as `Independent` personal brands owned by their creator (and sharable with anyone via physical `16-Use Patterns`).
