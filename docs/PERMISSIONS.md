# Permissions

`cityswag.use` is enabled for everyone by default so all players can wear custom items, use pockets and bags, manage their Closet, repair clothes, and melt jewelry. Painting, publishing, crafting, upgrading, mannequins, and factories require `cityswag.design` (or `cityswag.artist`), which defaults to `op`.

---

## Permission Nodes

| Node | Default | What It Allows |
| :--- | :--- | :--- |
| `cityswag.command.guide` | `true` | Open `/swag guide` |
| `cityswag.command.sync` | `true` | Run `/swag sync` to load designs published since the last server restart |
| `cityswag.use` | `true` | Use `/swag menu`, `/swag sync`, `/swag jewelry`, `/swag pockets`, `/swag bag`, `/swag closet`, `/swag inspect`, `/swag repair`, `/swag melt`, `/swag lookbook`, and mannequin previews |
| `cityswag.design` | `op` | Paint designs at a Loom, manage `/swag drafts`, publish (`/swag make`), craft clothes/bags/patterns and jewelry (`/swag tailor`), add upgrades or ore (`/swag upgrades`), set up `/swag mannequin`, and run `/swag factory` (includes `cityswag.use`) |
| `cityswag.artist` | `op` | Alias for `cityswag.design` + `cityswag.use` |
| `cityswag.drafts.<N>` | `false` | Set a player's draft limit up to `settings.max-draft-slots` (for example `cityswag.drafts.10`) |
| `cityswag.bypass.limits` | `false` | Ignore the 15% paint coverage minimum, publish cooldown, design/factory/mannequin caps, and registration fees |
| `cityswag.command.template` | `op` | Open a canvas anywhere via `/swag template <type>` (`/swag paint <type>`) and skip nearby-Loom checks |
| `cityswag.command.copy` | `op` | `Shift + Left-Click` in `/swag lookbook` to spawn 0-invested admin test copies (cannot be melted) |
| `cityswag.command.staff` | `op` | Open `/swag staff [search]` and `Shift + Right-Click` to remove designs |
| `cityswag.command.reload` | `op` | Reload YAML configs with `/swag reload` |

---

## LuckPerms Examples

### Default Players
Already enabled by default. Only needed if your server negates default Bukkit permissions:
```text
/lp group default permission set cityswag.use true
```

### Artists / Designers
Grant `cityswag.design` to whichever group should be able to paint, craft, and run factories:
```text
/lp group artist permission set cityswag.design true
/lp group artist permission set cityswag.drafts.10 true
```
*(If you want every player on the server to design and craft, grant `cityswag.design` to `default` instead.)*

### Moderators
```text
/lp group moderator permission set cityswag.command.staff true
```

### Admins
```text
/lp group admin permission set cityswag.design true
/lp group admin permission set cityswag.command.staff true
/lp group admin permission set cityswag.command.template true
/lp group admin permission set cityswag.command.copy true
/lp group admin permission set cityswag.command.reload true
/lp group admin permission set cityswag.bypass.limits true
```

---

## Optional `/corp` Permissions (`CityCorp`)

When `CityCorp` is installed, CitySwag registers three role permissions inside `/corp`:

- **`Tailor Garments`** (`cityswag_tailor`): Craft copies of company designs at a Loom (requires `cityswag.design`).
- **`Print Patterns`** (`cityswag_patterns`): Print `16-Use Patterns` for the company's Unlimited designs.
- **`Manage Factories`** (`cityswag_factories`): Register, load, tune up, and edit company Factories and Mannequins.

Without `CityCorp`, all designs are published as `Independent` under the creator's own name and can still be shared through `16-Use Patterns`.
