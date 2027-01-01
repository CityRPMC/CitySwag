# Required & Optional Plugin Integrations

`CitySwag` compiles purely against the public `paper-api` with **zero** third-party plugin JARs shaded or required at build time. At runtime, **`Nexo` is the only required plugin**; every other integration below is a zero-bloat soft hook (`softdepend`) that activates automatically when installed and is cleanly skipped when absent.

---

## Required Plugin (1)

| Plugin | Purpose |
| :--- | :--- |
| **[Nexo](https://polymart.org/resource/nexo.6901)** | Compiles and serves published `cityswag` equipment armor textures (`64x32` humanoid layers) and `16x16` extruded item models (`plugins/Nexo/pack/external_packs/CitySwag`), and resolves optional `nexo:<id>` crafting ingredients. Between `/nexo reload pack` runs or restarts, `CitySwag`'s built-in `TempPackServer` pushes newly published textures as a lightweight stacked pack and automatically retires them as soon as `plugins/Nexo/pack/pack.zip` updates. |

---

## Optional Public Server Plugins

| Plugin | What It Unlocks When Installed | Behavior When Absent |
| :--- | :--- | :--- |
| **Vault** (+ any Economy provider) | Charges optional publishing (`settings.publishing.registration-fee`), crafting (`tiers.<TIER>.fee`, `master-pattern.fee`), and repair (`steam-repair.fee`) fees, and deposits Emerald Jewelry bonus fish-sale cash payouts. | All currency fees are skipped (`$0`); material costs still apply normally. |
| **WorldGuard** | Verifies build access before players can register `[Barrel] [Loom] [Barrel]` Factories or Storefront Mannequins inside protected regions. | Falls back to standard Bukkit/Paper block & entity permissions. |
| **Bolt** | Checks container lock access on both Input and Output Barrels before allowing a player to register a Factory on them. | Falls back to WorldGuard / vanilla access checks. |
| **MarriageMaster** / **MarriagePaper** | Verifies active server marriages (including multi-partner marriages) when crafting Matched Wedding Ring Pairs, and revokes wedding death-protection and the 20m spouse aura automatically if partners divorce (players keep the physical ring and its material stats). | Matched Wedding Ring Pairs can be crafted for any two selected online players without external marriage verification. |
| **WeaponMechanics** | Lapis Jewelry reduces `WeaponRecoilEvent` vertical/horizontal kick (`-4%` to `-22%`), and Kevlar Lining + Diamond/Azalite Jewelry reduce `WeaponDamageEntityEvent` bullet & headshot damage. | Vanilla attributes (`ARMOR`, `ARMOR_TOUGHNESS`, `MAX_HEALTH`) and projectile/explosion damage listeners still protect the wearer. |
| **LiteFish** & **LiteFishSellLimit** | Emerald Jewelry grants `+3%` to `+20%` bonus cash on fish sales (`SellEvent`), respecting the player's remaining daily cap in `LiteFishSellLimit` when present. | Emerald Jewelry still grants `+0.5` to `+4.0` `Attribute.LUCK` for vanilla fishing and loot tables. |

---

## Optional CityRP Ecosystem Soft-Hooks

If you run plugins from the **CityRPMC** suite alongside `CitySwag`, these cross-plugin hooks connect automatically with PlugMan-safe dynamic reflection:

| Plugin | Integration Details |
| :--- | :--- |
| **CityArmory** (`CityGuns`) | `TacticalArmorBridge` reads `EffectBridge#getActiveFit(UUID)` for Kevlar/Diamond/Azalite bullet, blast, and headshot reduction, Filtered Mask smoke blindness resistance, and chest holster back-offset; `CitySwag` also scales `GunRecoilEvent` kick (`-4%` to `-22%`) for Lapis Jewelry. |
| **CityCorp** | Lets designers publish under any `/corp` company they belong to, bills fees to the company balance, syncs `Tailor Garments` / `Print Patterns` / `Manage Factories` role permissions, and keeps Unlimited un-engraved items stack-compatible for ChestShops. |
| **Minetorio** | Supports `minetorio:<id>` items in recipes (such as `minetorio:mt_advanced_spare_parts`), and overclocks Factories placed adjacent to an authorized `Minetorio` Battery / `PowerGrid` (`1.5x` cycle speed and `50%` less Tune-Up wear). |
| **CityHealth** | Filtered Mask reduces airborne infection transmission (`-25%` to `-65%`), Kevlar Lining & Diamond Jewelry reduce bleeding injury chance, and Padded Soles reduce fall fracture risk. |
| **CitySpices** | Filtered Mask reduces spice brewing fume exposure, and Lapis Jewelry grants steadier timing windows (`+6%` to `+24%`). |
| **CityPolice** | Police frisks inspect and extract contraband hidden inside worn Cargo Pockets and Wearable Bags (returning unseized legal items cleanly), freeze pocket/closet swaps while cuffed, and respect `pickpocketing.allow-clothing-theft` / `allow-jewelry-theft` (both **off** by default). |
| **CityVehicles** | Copper Jewelry speeds up timed vehicle component repairs (`+4%` to `+18%`), and Diamond Jewelry reduces high-speed crash injury trauma probability (`-10%` to `-35%`). |
| **CityMines** | Copper (`+3%` to `+20%`) and 6th-slot (`+4%` to `+22%`) Jewelry roll bonus ore drops strictly on verified regenerating `CityMines` nodes (`hasPendingRegeneration`), preventing player-placed block duplication. |
| **CityDeath** | Gold Jewelry grants `+2%` to `+12%` bonus PvP trophy player-head drop chance on kills. |
