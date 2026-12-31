package com.cityswag.hooks;

import com.cityswag.CitySwag;
import com.cityswag.api.EffectBridge;
import com.cityswag.jewelry.JewelryMaterial;
import com.cityswag.managers.Manager;
import com.cityswag.utils.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Zero-dependency reflection hooks connecting Phase 7 6-material Jewelry perks directly into:
 * - CityMines (bonus regenerating mine ore/resource drops; 100% immune to player-placed block duping)
 * - LiteFish & LiteFishSellLimit (Emerald fish sale bonus payout respecting daily caps)
 * - CityArmory & WeaponMechanics (Lapis gun recoil reduction & Diamond/Azalite bullet defense)
 * - CityDeath (Gold PvP trophy head bonus chance)
 * - Vanilla XP orbs (Lapis bonus XP)
 */
public final class EcosystemJewelryHooks extends Manager implements Listener {

    private static final Set<Material> NEVER_DUPLICATE_STORAGE_BLOCKS = EnumSet.of(
            Material.COPPER_BLOCK, Material.WAXED_COPPER_BLOCK,
            Material.EXPOSED_COPPER, Material.WAXED_EXPOSED_COPPER,
            Material.WEATHERED_COPPER, Material.WAXED_WEATHERED_COPPER,
            Material.OXIDIZED_COPPER, Material.WAXED_OXIDIZED_COPPER,
            Material.LAPIS_BLOCK, Material.GOLD_BLOCK, Material.EMERALD_BLOCK,
            Material.DIAMOND_BLOCK, Material.NETHERITE_BLOCK, Material.IRON_BLOCK,
            Material.COAL_BLOCK, Material.REDSTONE_BLOCK, Material.QUARTZ_BLOCK
    );

    private boolean hookedLiteFish = false;
    private boolean hookedCityArmory = false;
    private boolean hookedWeaponMechanics = false;

    // CityMines reflection cache
    private boolean cityMinesResolved = false;
    private Object cityMinesRegenMgr = null;
    private Method cityMinesHasPendingRegen = null;
    private Object cityMinesNexoHelper = null;
    private Method cityMinesGetCustomBlockId = null;

    public EcosystemJewelryHooks(CitySwag plugin) {
        super(plugin);
    }

    @Override
    public void setup() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        tryRegisterOptionalEventHooks();
    }

    @EventHandler
    public void onPluginEnable(PluginEnableEvent event) {
        String name = event.getPlugin().getName();
        if ("CityMines".equalsIgnoreCase(name)) {
            cityMinesResolved = false;
        }
        tryRegisterOptionalEventHooks();
    }

    private void tryRegisterOptionalEventHooks() {
        if (!hookedLiteFish && Bukkit.getPluginManager().isPluginEnabled("LiteFish")) {
            hookedLiteFish = registerReflectiveEvent(
                    "dev.nekomadev.liteFish.api.SellEvent",
                    EventPriority.MONITOR,
                    false,
                    this::handleLiteFishSell
            );
        }
        if (!hookedCityArmory && (Bukkit.getPluginManager().isPluginEnabled("CityArmory")
                || Bukkit.getPluginManager().isPluginEnabled("CityGuns"))) {
            hookedCityArmory = registerReflectiveEvent(
                    "com.cityguns.api.event.GunRecoilEvent",
                    EventPriority.HIGH,
                    true,
                    this::handleCityArmoryRecoil
            );
        }
        if (!hookedWeaponMechanics && Bukkit.getPluginManager().isPluginEnabled("WeaponMechanics")) {
            boolean r1 = registerReflectiveEvent(
                    "me.deecaad.weaponmechanics.weapon.weaponevents.WeaponRecoilEvent",
                    EventPriority.HIGH,
                    true,
                    this::handleWeaponMechanicsRecoil
            );
            boolean r2 = registerReflectiveEvent(
                    "me.deecaad.weaponmechanics.weapon.weaponevents.WeaponDamageEntityEvent",
                    EventPriority.HIGH,
                    true,
                    this::handleWeaponMechanicsDamage
            );
            hookedWeaponMechanics = r1 || r2;
        }
    }

    @SuppressWarnings("unchecked")
    private boolean registerReflectiveEvent(
            String className,
            EventPriority priority,
            boolean ignoreCancelled,
            Consumer<Event> handler
    ) {
        try {
            Class<? extends Event> evtClass = (Class<? extends Event>) Class.forName(className);
            EventExecutor exec = (l, event) -> {
                if (evtClass.isInstance(event)) {
                    try {
                        handler.accept(event);
                    } catch (Throwable ignored) {}
                }
            };
            Bukkit.getPluginManager().registerEvent(evtClass, this, priority, exec, plugin, ignoreCancelled);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    // ---- 1. CityMines Bonus Regenerating Ore Drop (Copper & Azalite Jewelry) ----

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCityMinesBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        JewelryMaterial.AggregatedJewelryProfile profile = CitySwag.getTailorManager().getJewelryProfile(player.getUniqueId());
        if (profile.mineDropBonus() <= 0.0) return;

        Block block = event.getBlock();
        Material mat = block.getType();
        if (mat.isAir() || mat == Material.BEDROCK || NEVER_DUPLICATE_STORAGE_BLOCKS.contains(mat)) {
            return;
        }

        // Verify CityMines actually accepted this break and queued a regenerating node (anti-dupe guarantee!)
        if (!isPendingCityMinesRegen(block.getLocation())) {
            return;
        }

        if (ThreadLocalRandom.current().nextDouble() >= profile.mineDropBonus()) {
            return;
        }

        List<ItemStack> bonusDrops = new ArrayList<>();
        String customBlockId = getCityMinesCustomBlockId(block.getLocation());
        if (customBlockId != null) {
            if ("blue_cyber_ore".equalsIgnoreCase(customBlockId)) {
                ItemStack rawAzalite = NexoHook.buildNexoItem("blue_raw_cyber", 1);
                if (rawAzalite != null) bonusDrops.add(rawAzalite);
            }
        } else {
            Collection<ItemStack> natural = block.getDrops(player.getInventory().getItemInMainHand(), player);
            for (ItemStack d : natural) {
                if (d != null && !d.getType().isAir() && !NEVER_DUPLICATE_STORAGE_BLOCKS.contains(d.getType())) {
                    ItemStack one = d.clone();
                    one.setAmount(1);
                    bonusDrops.add(one);
                    break;
                }
            }
        }

        for (ItemStack bonus : bonusDrops) {
            Map<Integer, ItemStack> over = player.getInventory().addItem(bonus);
            for (ItemStack left : over.values()) {
                block.getWorld().dropItemNaturally(block.getLocation().toCenterLocation().add(0, 0.5, 0), left);
            }
        }
    }

    private boolean isPendingCityMinesRegen(Location loc) {
        if (!resolveCityMinesIfNeeded() || cityMinesRegenMgr == null || cityMinesHasPendingRegen == null) {
            return false;
        }
        try {
            Object res = cityMinesHasPendingRegen.invoke(cityMinesRegenMgr, loc);
            return Boolean.TRUE.equals(res);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private String getCityMinesCustomBlockId(Location loc) {
        if (!resolveCityMinesIfNeeded() || cityMinesNexoHelper == null || cityMinesGetCustomBlockId == null) {
            return null;
        }
        try {
            Object res = cityMinesGetCustomBlockId.invoke(cityMinesNexoHelper, loc);
            return res instanceof String s && !s.isBlank() ? s : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private synchronized boolean resolveCityMinesIfNeeded() {
        if (cityMinesResolved) return cityMinesRegenMgr != null;
        cityMinesResolved = true;
        try {
            Plugin cm = Bukkit.getPluginManager().getPlugin("CityMines");
            if (cm == null || !cm.isEnabled()) return false;
            for (Field f : cm.getClass().getDeclaredFields()) {
                if (f.getType().getSimpleName().equals("RegenerationManager")) {
                    f.setAccessible(true);
                    cityMinesRegenMgr = f.get(cm);
                    cityMinesHasPendingRegen = cityMinesRegenMgr.getClass().getMethod("hasPendingRegeneration", Location.class);
                    break;
                }
            }
            try {
                Class<?> nhClass = Class.forName("com.homedomains.cityMines.nexo.NexoHelper");
                cityMinesNexoHelper = nhClass.getMethod("getInstance").invoke(null);
                if (cityMinesNexoHelper != null) {
                    cityMinesGetCustomBlockId = nhClass.getMethod("getCustomBlockId", Location.class);
                }
            } catch (Throwable ignored) {}
            return cityMinesRegenMgr != null;
        } catch (Throwable ignored) {
            cityMinesRegenMgr = null;
            return false;
        }
    }

    // ---- 2. LiteFish & LiteFishSellLimit Fish Sale Bonus Payout (Emerald Jewelry) ----

    private void handleLiteFishSell(Event event) {
        if (!VaultHook.isAvailable()) return;
        try {
            Object pObj = event.getClass().getMethod("get_player").invoke(event);
            if (!(pObj instanceof Player player)) return;
            JewelryMaterial.AggregatedJewelryProfile profile = CitySwag.getTailorManager().getJewelryProfile(player.getUniqueId());
            if (profile.fishSaleBonus() <= 0.0) return;

            Object moneyObj = event.getClass().getMethod("get_money").invoke(event);
            if (!(moneyObj instanceof List<?> amounts) || amounts.isEmpty()) return;

            double baseTotal = 0.0;
            for (Object elem : amounts) {
                if (elem instanceof Number n && n.doubleValue() > 0.0) {
                    baseTotal += n.doubleValue();
                }
            }
            if (baseTotal <= 0.01) return;

            double bonus = Math.round(baseTotal * profile.fishSaleBonus() * 100.0) / 100.0;
            if (bonus <= 0.01) return;

            // Respect LiteFishSellLimit daily sell cap if installed
            Plugin sellLimitPlugin = Bukkit.getPluginManager().getPlugin("LiteFishSellLimit");
            if (sellLimitPlugin != null && sellLimitPlugin.isEnabled()
                    && !player.hasPermission("litefishselllimit.bypass")) {
                try {
                    Field lmField = sellLimitPlugin.getClass().getDeclaredField("limitManager");
                    lmField.setAccessible(true);
                    Object lm = lmField.get(sellLimitPlugin);
                    if (lm != null) {
                        double rem = ((Number) lm.getClass().getMethod("getRemaining", UUID.class)
                                .invoke(lm, player.getUniqueId())).doubleValue();
                        bonus = Math.min(bonus, Math.max(0.0, rem));
                        if (bonus > 0.01) {
                            lm.getClass().getMethod("recordSale", UUID.class, double.class)
                                    .invoke(lm, player.getUniqueId(), bonus);
                        }
                    }
                } catch (Throwable ignored) {}
            }

            if (bonus <= 0.01) return;
            if (VaultHook.deposit(player, bonus)) {
                player.sendActionBar(Text.mini("<green>+" + VaultHook.format(bonus) + " <gray>(Emerald Jewelry Bonus)"));
            }
        } catch (Throwable ignored) {}
    }

    // ---- 3. CityArmory & WeaponMechanics Recoil & Ballistic Reduction (Lapis / Diamond / Azalite) ----

    private void handleCityArmoryRecoil(Event event) {
        try {
            Object sObj = event.getClass().getMethod("getShooter").invoke(event);
            if (!(sObj instanceof Player shooter)) return;
            double red = CitySwag.getTailorManager().getActiveFit(shooter.getUniqueId()).gunRecoilReduction();
            if (red <= 0.0) return;

            double scale = Math.max(0.25, 1.0 - red);
            double yaw = ((Number) event.getClass().getMethod("getKickYawDeg").invoke(event)).doubleValue();
            double pitch = ((Number) event.getClass().getMethod("getKickPitchUpDeg").invoke(event)).doubleValue();
            event.getClass().getMethod("setKickYawDeg", double.class).invoke(event, yaw * scale);
            event.getClass().getMethod("setKickPitchUpDeg", double.class).invoke(event, pitch * scale);
        } catch (Throwable ignored) {}
    }

    private void handleWeaponMechanicsRecoil(Event event) {
        try {
            Object sObj = event.getClass().getMethod("getShooter").invoke(event);
            if (!(sObj instanceof Player shooter)) return;
            double red = CitySwag.getTailorManager().getActiveFit(shooter.getUniqueId()).gunRecoilReduction();
            if (red <= 0.0) return;

            float scale = (float) Math.max(0.25, 1.0 - red);
            Class<?> cls = event.getClass();
            float meanX = ((Number) cls.getMethod("getRecoilMeanX").invoke(event)).floatValue();
            float meanY = ((Number) cls.getMethod("getRecoilMeanY").invoke(event)).floatValue();
            float varX = ((Number) cls.getMethod("getRecoilVarianceX").invoke(event)).floatValue();
            float varY = ((Number) cls.getMethod("getRecoilVarianceY").invoke(event)).floatValue();
            cls.getMethod("setRecoilMeanX", float.class).invoke(event, meanX * scale);
            cls.getMethod("setRecoilMeanY", float.class).invoke(event, meanY * scale);
            cls.getMethod("setRecoilVarianceX", float.class).invoke(event, varX * scale);
            cls.getMethod("setRecoilVarianceY", float.class).invoke(event, varY * scale);
        } catch (Throwable ignored) {}
    }

    private void handleWeaponMechanicsDamage(Event event) {
        if (Bukkit.getPluginManager().isPluginEnabled("CityArmory")
                || Bukkit.getPluginManager().isPluginEnabled("CityGuns")) {
            return;
        }
        try {
            Class<?> cls = event.getClass();
            Object vObj = cls.getMethod("getVictim").invoke(event);
            if (!(vObj instanceof Player victim)) return;

            EffectBridge.ActiveFit fit = CitySwag.getTailorManager().getActiveFit(victim.getUniqueId());
            double mult = 1.0 - Math.min(0.65, Math.max(0.0, fit.projectileBonus()));
            Object pt = cls.getMethod("getPoint").invoke(event);
            if (pt != null && "HEAD".equalsIgnoreCase(pt.toString()) && fit.headshotReduction() > 0.0) {
                mult *= (1.0 - Math.min(0.65, fit.headshotReduction()));
            }
            if (mult < 0.999) {
                double base = ((Number) cls.getMethod("getBaseDamage").invoke(event)).doubleValue();
                cls.getMethod("setBaseDamage", double.class).invoke(event, Math.max(0.1, base * mult));
            }
        } catch (Throwable ignored) {}
    }

    // ---- 4. Lapis Bonus XP & Gold CityDeath Trophy Head Chance ----

    @EventHandler(priority = EventPriority.HIGH)
    public void onExpChange(PlayerExpChangeEvent event) {
        int base = event.getAmount();
        if (base <= 0) return;
        double bonusPct = CitySwag.getTailorManager().getJewelryProfile(event.getPlayer().getUniqueId()).xpBonus();
        if (bonusPct <= 0.0) return;

        double exactExtra = base * bonusPct;
        int wholeExtra = (int) Math.floor(exactExtra);
        if (ThreadLocalRandom.current().nextDouble() < (exactExtra - wholeExtra)) {
            wholeExtra++;
        }
        if (wholeExtra > 0) {
            event.setAmount(base + wholeExtra);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPvpKillTrophyHead(PlayerDeathEvent event) {
        Plugin cityDeath = Bukkit.getPluginManager().getPlugin("CityDeath");
        if (cityDeath == null || !cityDeath.isEnabled()) return;

        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.getUniqueId().equals(victim.getUniqueId())) return;

        double headBonus = CitySwag.getTailorManager().getJewelryProfile(killer.getUniqueId()).deathHeadBonus();
        if (headBonus <= 0.0 || ThreadLocalRandom.current().nextDouble() >= headBonus) return;

        ItemStack skull = new ItemStack(Material.PLAYER_HEAD, 1);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwningPlayer(victim);
        meta.displayName(Text.mini("<red>" + Text.escape(victim.getName()) + "'s Head"));
        meta.lore(List.of(Text.mini("<gray>Killed by <red>" + Text.escape(killer.getName()))));
        meta.getPersistentDataContainer().set(new NamespacedKey(cityDeath, "citydeath"), PersistentDataType.STRING, "1");
        skull.setItemMeta(meta);

        Map<Integer, ItemStack> over = killer.getInventory().addItem(skull);
        for (ItemStack left : over.values()) {
            victim.getWorld().dropItemNaturally(victim.getLocation(), left);
        }
    }

    @Override
    public void close() {}
}
