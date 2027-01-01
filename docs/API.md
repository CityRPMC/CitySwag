# Developer API & Reflection Bridge

Third-party plugins can read a player's active custom clothing and jewelry modifiers, identify `CitySwag` items, and inspect worn pocket/bag storage through `com.cityswag.api.EffectBridge` (exposed via `CitySwag#getEffectManager()`), without needing to shade or hard-depend on `CitySwag`.

---

## 1. `EffectBridge` & `ActiveFit` Snapshot

When `CitySwag` is enabled, `Bukkit.getPluginManager().getPlugin("CitySwag")` exposes:

```java
EffectBridge bridge = ((CitySwag) plugin).getEffectManager();
EffectBridge.ActiveFit fit = bridge.getActiveFit(player.getUniqueId());
```

`getActiveFit(UUID)` is an `O(1)` lock-free `ConcurrentHashMap` read (recalculated only when equipment, jewelry, or Condition changes, so it is safe to call on high-frequency combat or physics ticks).

### `ActiveFit` Record Fields

| Accessor | Type | Range | Source & Meaning |
| :--- | :--- | :--- | :--- |
| `projectileBonus()` | `double` | `0.0 .. 0.65` | Bullet & projectile damage reduction (Kevlar Lining + Diamond / 6th-Material Jewelry, scaled by Condition & Brand Set Bonus) |
| `impactBonus()` | `double` | `0.0 .. 0.65` | Explosion & blast damage reduction (Kevlar/Padded Soles + Diamond & Netherite Jewelry) |
| `headshotReduction()` | `double` | `0.0 .. 0.50` | Extra headshot damage reduction (Kevlar Hat + 6th-Material Jewelry) |
| `smokeBlindImmune()` | `boolean` | `true/false` | `true` when wearing a Prime (`>= 55%` filter) Filtered Mask above `0%` Condition |
| `fallInjuryReduction()` | `double` | `0.0 .. 0.75` | Fall fracture / leg injury probability reduction (Padded Soles) |
| `bleedInjuryReduction()` | `double` | `0.0 .. 0.80` | Bleeding / laceration probability reduction (Kevlar Lining + Diamond Jewelry) |
| `maskFilterReduction()` | `double` | `0.0 .. 0.80` | Airborne illness & chemical/fume exposure reduction (Filtered Mask) |
| `hasChestGarment()` | `boolean` | `true/false` | `true` when the player has a custom `CitySwag` Shirt equipped in `EquipmentSlot.CHEST` |
| `steadyHandsBonus()` | `double` | `0.0 .. 0.40` | Precision / timing-window bonus (Lapis Jewelry) |
| `watchPrecisionBonus()` | `double` | `0.0 .. 0.40` | Reserved crafting / factory speed bonus |
| `glareShieldReduction()` | `double` | `0.0 .. 0.75` | Flashbang, Blindness, Darkness, and Nausea duration reduction (Lapis Jewelry) |
| `gunRecoilReduction()` | `double` | `0.0 .. 0.35` | Firearm recoil kick reduction (Lapis Jewelry) |
| `vehicleRepairBonus()` | `double` | `0.0 .. 0.35` | Reserved vehicle / mechanical repair speed bonus |
| `crashTraumaReduction()` | `double` | `0.0 .. 0.55` | Vehicle collision trauma probability reduction (Diamond Jewelry) |

---

## 2. Pocket, Item & Pickpocket Methods on `EffectBridge`

| Method | Description |
| :--- | :--- |
| `boolean isGarment(ItemStack stack)` | Returns `true` if `stack` is a `CitySwag` clothing item, jewelry piece, or wearable bag |
| `String getGarmentUuid(ItemStack stack)` | Returns the item's persistent UUID (present on items with pockets, limited editions, wedding rings, or engravings), or `null` if stackable |
| `String ensureGarmentUuid(ItemStack stack)` | Assigns and writes a new UUID to `stack` if not yet present and returns it |
| `boolean hasNonEmptyPockets(ItemStack stack)` | Returns `true` if `stack` currently has items stored in its Cargo Pockets or Wearable Bag inventory |
| `void closeOpenPockets(Player player)` | Safely flushes and closes any open `/swag pockets` GUI for `player` |
| `List<ItemStack> extractMatchingFromWornPockets(Player player, Predicate<ItemStack> filter)` | Atomically removes and returns all items matching `filter` across worn Shirt pockets, Pants pockets, and equipped Wearable Bag (used by police frisk systems) |
| `List<ItemStack> returnItemsToWornPockets(Player player, List<ItemStack> items)` | Places items back into `player`'s worn pockets/bag and returns any overflow leftovers |
| `boolean isClothingPickpocketAllowed()` | Reads `pickpocketing.allow-clothing-theft` in `jewelry.yml` (default `false`) |
| `boolean isJewelryPickpocketAllowed()` | Reads `pickpocketing.allow-jewelry-theft` in `jewelry.yml` (default `false`) |
| `ItemStack stealRandomEquippedJewelry(Player victim)` | Removes and returns one random eligible equipped jewelry piece (`FACE`, `NECK`, `WRIST`, or `PIN`, never Wedding Rings or Bags) when `isJewelryPickpocketAllowed()` is `true` |
| `void refreshPlayerFit(Player player)` | Forces an immediate attribute & `ActiveFit` recalculation on `player` |

---

## 3. PersistentDataContainer (PDC) Item Keys

All `CitySwag` items store lightweight tags under the `cityswag` namespace:

- `cityswag:design_id` (`STRING`): Published design ID (for example `shirt_a1b2c3d4`, `neck_9f8e7d6c`). Present on every `CitySwag` clothing, jewelry, and bag item.
- `cityswag:slot_type` (`STRING`): `Garment` enum name (`HAT`, `SHIRT`, `PANTS`, `BOOTS`, `FACE`, `NECK`, `BACK`, `WRIST`, `FINGER`, `PIN`).
- `cityswag:design_name` (`STRING`): Display name of the design.
- `cityswag:brand_name` (`STRING`) & `cityswag:collection_name` (`STRING`): Brand and collection identifiers.
- `cityswag:quality_tier` (`STRING`): `STANDARD`, `REFINED`, or `PRIME`.
- `cityswag:garment_uuid` (`STRING`): Unique instance UUID for non-stackable items (pockets, bags, wedding rings, limited editions).
- `cityswag:jewelry_material` (`STRING`) & `cityswag:jewelry_invested` (`INTEGER`): Material key (`LAPIS`, `GOLD`, `EMERALD`, `DIAMOND`, `NETHERITE`, `AZALITE`) and invested ore/ingot count (`8..1728`, or `0` on unmeltable admin copies).
- `cityswag:pattern_design_id` (`STRING`) & `cityswag:pattern_uses` (`INTEGER`): Present on `16-Use Pattern` items (`isGarment` returns `false` for patterns).

---

## 4. Zero-Dependency PlugMan-Safe Reflection Example

Use this pattern in external plugins (`softdepend: [CitySwag]`) so your plugin compiles with zero `CitySwag` dependency and automatically re-binds if an admin reloads `CitySwag`:

```java
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;

public final class CitySwagHook {

    private static volatile Plugin cachedPlugin;
    private static volatile Object cachedBridge;
    private static volatile Method getActiveFitMethod;

    public static double getBulletResistance(UUID playerId) {
        Object fit = resolveFit(playerId);
        if (fit == null) return 0.0;
        try {
            Object val = fit.getClass().getMethod("projectileBonus").invoke(fit);
            return val instanceof Number n ? n.doubleValue() : 0.0;
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    private static Object resolveFit(UUID playerId) {
        if (playerId == null) return null;
        Plugin swag = Bukkit.getPluginManager().getPlugin("CitySwag");
        if (swag == null || !swag.isEnabled()) {
            cachedPlugin = null;
            cachedBridge = null;
            return null;
        }
        try {
            if (swag != cachedPlugin || cachedBridge == null || getActiveFitMethod == null) {
                Object bridge = swag.getClass().getMethod("getEffectManager").invoke(swag);
                if (bridge == null) return null;
                getActiveFitMethod = bridge.getClass().getMethod("getActiveFit", UUID.class);
                cachedBridge = bridge;
                cachedPlugin = swag;
            }
            return getActiveFitMethod.invoke(cachedBridge, playerId);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
```
