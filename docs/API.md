# Developer API (`EffectBridge`)

Other plugins can read a player's active clothing and jewelry stats, check item tags, and inspect worn pockets through `com.cityswag.api.EffectBridge` (`CitySwag#getEffectManager()`).

---

## 1. Reading Player Stats (`ActiveFit`)

```java
EffectBridge bridge = ((CitySwag) plugin).getEffectManager();
EffectBridge.ActiveFit fit = bridge.getActiveFit(player.getUniqueId());
```

`getActiveFit(UUID)` reads a cached snapshot from a `ConcurrentHashMap` that only updates when equipment, jewelry, or Condition changes, so it is cheap to call during combat or movement events.

### `ActiveFit` Fields

| Method | Type | Range | Description |
| :--- | :--- | :--- | :--- |
| `projectileBonus()` | `double` | `0.0 .. 0.65` | Bullet and projectile damage reduction (Kevlar Lining + Diamond / 6th-material Jewelry) |
| `impactBonus()` | `double` | `0.0 .. 0.65` | Explosion damage reduction (Kevlar / Padded Soles + Diamond & Netherite Jewelry) |
| `headshotReduction()` | `double` | `0.0 .. 0.50` | Extra headshot damage reduction (Kevlar Hat + 6th-material Jewelry) |
| `smokeBlindImmune()` | `boolean` | `true/false` | `true` when wearing a Prime (`>= 55%`) Filtered Mask above 0% Condition |
| `fallInjuryReduction()` | `double` | `0.0 .. 0.75` | Fall fracture chance reduction (Padded Soles) |
| `bleedInjuryReduction()` | `double` | `0.0 .. 0.80` | Bleeding injury chance reduction (Kevlar Lining + Diamond Jewelry) |
| `maskFilterReduction()` | `double` | `0.0 .. 0.80` | Airborne illness and fume exposure reduction (Filtered Mask) |
| `hasChestGarment()` | `boolean` | `true/false` | `true` when wearing a CitySwag Shirt in `EquipmentSlot.CHEST` |
| `steadyHandsBonus()` | `double` | `0.0 .. 0.40` | Timing-window bonus (Lapis Jewelry) |
| `watchPrecisionBonus()` | `double` | `0.0 .. 0.40` | Reserved crafting speed bonus |
| `glareShieldReduction()` | `double` | `0.0 .. 0.75` | Flashbang, Blindness, Darkness, and Nausea duration reduction (Lapis Jewelry) |
| `gunRecoilReduction()` | `double` | `0.0 .. 0.35` | Gun recoil reduction (Lapis Jewelry) |
| `vehicleRepairBonus()` | `double` | `0.0 .. 0.35` | Reserved vehicle repair bonus |
| `crashTraumaReduction()` | `double` | `0.0 .. 0.55` | Vehicle crash injury reduction (Diamond Jewelry) |

---

## 2. Pocket & Item Methods on `EffectBridge`

| Method | Description |
| :--- | :--- |
| `boolean isGarment(ItemStack stack)` | `true` if `stack` is a CitySwag clothing item, jewelry piece, or wearable bag |
| `String getGarmentUuid(ItemStack stack)` | Item's unique ID (set on items with pockets, limited editions, wedding rings, or engravings), or `null` if stackable |
| `String ensureGarmentUuid(ItemStack stack)` | Assigns a UUID to `stack` if it does not have one yet and returns it |
| `boolean hasNonEmptyPockets(ItemStack stack)` | `true` if `stack` currently holds items in Cargo Pockets or a Wearable Bag |
| `void closeOpenPockets(Player player)` | Saves and closes any open `/swag pockets` menu for `player` |
| `List<ItemStack> extractMatchingFromWornPockets(Player player, Predicate<ItemStack> filter)` | Removes and returns matching items from worn Shirt pockets, Pants pockets, and equipped Bag |
| `List<ItemStack> returnItemsToWornPockets(Player player, List<ItemStack> items)` | Puts items back into `player`'s worn pockets/bag and returns any leftovers |
| `boolean isClothingPickpocketAllowed()` | Value of `pickpocketing.allow-clothing-theft` in `jewelry.yml` (default `false`) |
| `boolean isJewelryPickpocketAllowed()` | Value of `pickpocketing.allow-jewelry-theft` in `jewelry.yml` (default `false`) |
| `ItemStack stealRandomEquippedJewelry(Player victim)` | Removes and returns one random equipped jewelry item (`FACE`, `NECK`, `WRIST`, or `PIN`, never Wedding Rings or Bags) when `isJewelryPickpocketAllowed()` is `true` |
| `void refreshPlayerFit(Player player)` | Recalculates attributes and `ActiveFit` for `player` |

---

## 3. PersistentDataContainer (PDC) Keys

All item tags use the `cityswag` namespace:

- `cityswag:design_id` (`STRING`): Design ID (such as `shirt_a1b2c3d4`). Set on every CitySwag clothing, jewelry, and bag item.
- `cityswag:slot_type` (`STRING`): `HAT`, `SHIRT`, `PANTS`, `BOOTS`, `FACE`, `NECK`, `BACK`, `WRIST`, `FINGER`, or `PIN`.
- `cityswag:design_name` (`STRING`): Display name.
- `cityswag:brand_name` (`STRING`) & `cityswag:collection_name` (`STRING`): Brand and collection names.
- `cityswag:quality_tier` (`STRING`): `STANDARD`, `REFINED`, or `PRIME`.
- `cityswag:garment_uuid` (`STRING`): Instance UUID on non-stackable items.
- `cityswag:jewelry_material` (`STRING`) & `cityswag:jewelry_invested` (`INTEGER`): Material key (`LAPIS`, `GOLD`, `EMERALD`, `DIAMOND`, `NETHERITE`, `AZALITE`) and invested ore/ingot count (`8..1728`, or `0` on admin copies).
- `cityswag:pattern_design_id` (`STRING`) & `cityswag:pattern_uses` (`INTEGER`): Set on `16-Use Pattern` items (`isGarment` returns `false` for patterns).

---

## 4. Reflection Hook Example (No Compile Dependency)

If you want to read `ActiveFit` from another plugin using `softdepend: [CitySwag]` without adding CitySwag to your build file:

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
