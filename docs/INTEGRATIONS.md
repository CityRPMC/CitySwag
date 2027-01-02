# Plugin Integrations

**`Nexo` is the only required plugin.** All other plugins below are optional `softdepend` hooks that turn on when present and are skipped when not installed.

---

## Required

| Plugin | Role |
| :--- | :--- |
| **[Nexo](https://polymart.org/resource/nexo.6901)** | Packs published armor textures and 16x16 item models from `plugins/Nexo/pack/external_packs/CitySwag` into `plugins/Nexo/pack/pack.zip`, and resolves `nexo:<id>` recipe items. Before a server restart or `/nexo reload pack`, players can run `/swag sync` to load brand-new designs from CitySwag's temp pack server. |

---

## Optional Public Plugins

| Plugin | When Installed | When Not Installed |
| :--- | :--- | :--- |
| **Vault** (+ Economy plugin) | Charges configured publish, craft, pattern, and repair fees, and pays Emerald Jewelry fish-sale bonuses. | Money fees are skipped; item costs still apply. |
| **WorldGuard** | Checks build permission before registering Factories or Mannequins inside regions. | Uses standard Bukkit block and entity checks. |
| **Bolt** | Checks lock access on Input and Output Barrels when registering a Factory. | Uses WorldGuard / vanilla access checks. |
| **MarriageMaster** / **MarriagePaper** | Checks active marriages for Matched Wedding Ring Pairs, and turns off wedding death protection and the 20-block spouse bonus if partners divorce (players keep the ring and its stats). | Wedding ring pairs can be crafted for any two online players. |
| **WeaponMechanics** | Lapis Jewelry lowers `WeaponRecoilEvent` kick (-4% to -22%), and Kevlar Lining + Diamond/6th-material Jewelry lower `WeaponDamageEntityEvent` bullet and headshot damage. | Vanilla armor, toughness, health, projectile, and explosion listeners still apply. |
| **LiteFish** & **LiteFishSellLimit** | Emerald Jewelry adds +3% to +20% bonus cash on fish sales (`SellEvent`), capped by the player's daily limit in `LiteFishSellLimit`. | Emerald Jewelry still grants +0.5 to +4.0 `Attribute.LUCK`. |

---

## Optional CityRP Plugins

If you run other plugins from **CityRPMC**, CitySwag connects to them through reflection:

| Plugin | What Connects |
| :--- | :--- |
| **CityArmory** (`CityGuns`) | Reads `EffectBridge#getActiveFit(UUID)` for Kevlar/Diamond/Netherite/Azalite bullet, blast, and headshot reduction, Filtered Mask smoke resistance, and chest holster offset. Lapis Jewelry also lowers `GunRecoilEvent` kick (-4% to -22%). |
| **CityCorp** | Lets players publish under `/corp` companies, charges fees to the company balance, adds `Tailor Garments` / `Print Patterns` / `Manage Factories` role permissions, and keeps unequipped Unlimited items stackable for ChestShops. |
| **Minetorio** | Supports `minetorio:<id>` items in recipes and speeds up Factories next to an authorized Minetorio Battery (`1.5x` speed, 50% less Tune-Up wear). |
| **CityHealth** | Filtered Mask lowers airborne illness risk (-25% to -65%), Kevlar Lining and Diamond Jewelry lower bleeding chance, and Padded Soles lower fall fracture chance. |
| **CitySpices** | Filtered Mask lowers spice fume exposure, and Lapis Jewelry widens timing check windows (+6% to +24%). |
| **CityPolice** | Frisks check worn Cargo Pockets and Bags for contraband (leaving legal items untouched), block pocket/closet access while cuffed, and read `pickpocketing.allow-clothing-theft` / `allow-jewelry-theft` (both off by default). |
| **CityVehicles** | Diamond Jewelry lowers car crash injury chance (-10% to -35%). |
| **CityMines** | 6th-material (`Azalite` / `Amethyst`, +4% to +22%) Jewelry rolls bonus ore drops only on regenerating `CityMines` blocks. |
| **CityDeath** | Gold Jewelry adds +2% to +12% PvP player-head drop chance. |
