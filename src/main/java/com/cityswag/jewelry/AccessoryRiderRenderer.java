package com.cityswag.jewelry;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.Garment;
import com.cityswag.managers.Manager;
import com.cityswag.tailoring.GarmentItem;
import com.cityswag.utils.Configuration;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Crowd-proof, zero-world-entity 3D packet rider renderer for Phase 6 Jewelry & Wearable Bags.
 *
 * <p>Architecture guarantees:
 * <ul>
 *   <li>0 real Bukkit/NMS entities added to any world or chunk (100% virtual clientbound packets).</li>
 *   <li>Mounted as passengers on the wearer so walking, sprinting, and jumping cost 0 movement packets/tick.</li>
 *   <li>Preserves real entity passengers (e.g. CityPolice handcuff carry) when sending passenger packets.</li>
 *   <li>5 Hz (4-tick) delta-only yaw updates (&gt;= 6 degrees) with 3-tick client display interpolation.</li>
 *   <li>Automatic Crowd Governor tightens view radius (20m -&gt; 11m at 25+ nearby players) and enforces a hard
 *       per-tick server-wide packet cap (default 160 packets/tick) via round-robin scheduling.</li>
 * </ul>
 */
public final class AccessoryRiderRenderer extends Manager implements Listener {

    /** Virtual rider state for one active 3D slot on one owner. */
    private static final class VirtualRider {
        final Garment slot;
        final int entityId;
        final Object nmsDisplay;
        final ItemDisplay bukkitDisplay;
        ItemStack currentItem;
        float lastBodyYaw;
        float lastHeadYaw;
        float lastHeadPitch;

        VirtualRider(Garment slot, int entityId, Object nmsDisplay, ItemDisplay bukkitDisplay, ItemStack item) {
            this.slot = slot;
            this.entityId = entityId;
            this.nmsDisplay = nmsDisplay;
            this.bukkitDisplay = bukkitDisplay;
            this.currentItem = item;
        }
    }

    /** Per-owner tracking state. */
    private static final class OwnerState {
        final UUID ownerUuid;
        final EnumMap<Garment, VirtualRider> riders = new EnumMap<>(Garment.class);
        final Set<UUID> viewers = ConcurrentHashMap.newKeySet();
        boolean sneaking;
        boolean hasChestArmor;

        OwnerState(UUID ownerUuid) {
            this.ownerUuid = ownerUuid;
        }

        int[] riderEntityIds() {
            int[] ids = new int[riders.size()];
            int i = 0;
            for (VirtualRider r : riders.values()) {
                ids[i++] = r.entityId;
            }
            return ids;
        }
    }

    private final Map<UUID, OwnerState> owners = new ConcurrentHashMap<>();
    /** Temporary studio / mirror preview riders attached to non-player ArmorStands (e.g. Test Fit). */
    private final Map<UUID, List<VirtualRider>> standRiders = new ConcurrentHashMap<>();
    private BukkitTask tickTask;
    private int roundRobinCursor = 0;

    // ---- Mojang-mapped NMS Reflection Handles (Paper / Purpur 26.2 & 26.3) ----
    private boolean nmsReady = false;
    private Method craftWorldGetHandle;
    private Method craftEntityGetHandle;
    private Field serverPlayerConnectionField;
    private Method connectionSendPacket;

    private Object nmsItemDisplayType;
    private Constructor<?> itemDisplayCtor;
    private Method nmsEntityGetId;
    private Method nmsEntityGetBukkitEntity;
    private Method nmsEntitySetPos;
    private Method nmsEntitySetYRot;
    private Method nmsEntitySetXRot;
    private Method nmsEntityGetEntityData;
    private Method synchedDataPackNonDefaults;

    private Constructor<?> addEntityCtorEntity;
    private Constructor<?> addEntityCtorFull;
    private Method blockPosContaining;
    private Object zeroVec3;

    private Constructor<?> setEntityDataCtor;
    private Constructor<?> setPassengersCtor;
    private Field setPassengersArrayField;
    private Constructor<?> moveRotCtor;
    private Constructor<?> removeEntitiesCtor;

    public AccessoryRiderRenderer(CitySwag plugin) {
        super(plugin);
    }

    @Override
    public void setup() {
        initNmsReflection();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        startLoop();
    }

    public void reloadConfigs() {
        stopLoop();
        despawnAll();
        startLoop();
    }

    private void startLoop() {
        if (!nmsReady) return;
        if (Configuration.getJewelry() != null
                && !Configuration.getJewelry().getBoolean("rider-renderer.enabled", true)) {
            return;
        }
        int interval = getRotationIntervalTicks();
        this.tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, interval, interval);
    }

    private void stopLoop() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
    }

    @Override
    public void close() {
        stopLoop();
        despawnAll();
    }

    // ---- Pure-Java Crowd Governor & Angle Helpers (Unit-Testable) ----

    public static double effectiveViewRadius(int nearbyPlayers, double normalRadius, int crowdThreshold, double crowdRadius) {
        return nearbyPlayers >= crowdThreshold ? crowdRadius : normalRadius;
    }

    public static byte angleToPacketByte(float degrees) {
        float norm = ((degrees % 360.0f) + 360.0f) % 360.0f;
        return (byte) ((int) (norm * 256.0f / 360.0f));
    }

    public static float shortestAngleDelta(float a, float b) {
        float diff = (b - a) % 360.0f;
        if (diff < -180.0f) diff += 360.0f;
        if (diff > 180.0f) diff -= 360.0f;
        return Math.abs(diff);
    }

    public static boolean exceedsYawThreshold(float lastSentDeg, float currentDeg, float minDeltaDeg) {
        return shortestAngleDelta(lastSentDeg, currentDeg) >= minDeltaDeg;
    }

    public int getMaxVisiblePerPlayer() {
        if (Configuration.getJewelry() == null) return 3;
        return Math.clamp(Configuration.getJewelry().getInt("rider-renderer.max-visible-per-player", 3), 1, 4);
    }

    public int getRotationIntervalTicks() {
        if (Configuration.getJewelry() == null) return 4;
        return Math.clamp(Configuration.getJewelry().getInt("rider-renderer.rotation-interval-ticks", 4), 2, 20);
    }

    // ---- Public Refresh Hooks ----

    /** Immediately reconciles an online player's equipped 3D riders after equipping, toggling 3D visibility, or armor change. */
    public void refreshOwner(Player owner) {
        if (!nmsReady || owner == null) return;
        if (!owner.isOnline() || !shouldRenderOwner(owner)) {
            removeOwner(owner.getUniqueId());
            return;
        }
        AccessoryLoadout loadout = CitySwag.getDatabaseManager().peekAccessoryLoadout(owner.getUniqueId());
        EnumMap<Garment, ItemStack> desired = (loadout == null)
                ? new EnumMap<>(Garment.class)
                : loadout.resolveVisibleRiders(getMaxVisiblePerPlayer());
        if (desired.isEmpty()) {
            removeOwner(owner.getUniqueId());
            return;
        }
        OwnerState state = owners.computeIfAbsent(owner.getUniqueId(), OwnerState::new);
        boolean hasChest = hasVisibleChestPiece(owner);
        boolean sneaking = owner.isSneaking();
        reconcileOwnerRiders(owner, state, desired, sneaking, hasChest, Integer.MAX_VALUE);
    }

    public void removeOwner(UUID ownerUuid) {
        if (ownerUuid == null) return;
        OwnerState removed = owners.remove(ownerUuid);
        if (removed == null || removed.riders.isEmpty()) return;
        int[] ids = removed.riderEntityIds();
        Player owner = Bukkit.getPlayer(ownerUuid);
        for (UUID viewerId : removed.viewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null && viewer.isOnline()) {
                sendRemoveEntities(viewer, ids);
                if (owner != null && owner.isOnline() && owner.getWorld().equals(viewer.getWorld())) {
                    sendMergedPassengers(viewer, owner, new int[0]);
                }
            }
        }
        removed.viewers.clear();
        removed.riders.clear();
    }

    /**
     * Attaches virtual 3D accessory riders onto a private Studio Test Fit ArmorStand for {@code viewer}.
     */
    public void showTestFitRiders(Player viewer, Entity stand, Map<Garment, ItemStack> accessories, boolean hasChest) {
        if (!nmsReady || viewer == null || !viewer.isOnline() || stand == null) return;
        clearTestFitRiders(viewer, stand);
        if (accessories == null || accessories.isEmpty()) return;

        List<VirtualRider> list = new ArrayList<>();
        float yaw = stand.getLocation().getYaw();
        for (Garment slot : AccessoryLoadout.RIDER_ELIGIBLE) {
            if (list.size() >= getMaxVisiblePerPlayer()) break;
            ItemStack item = accessories.get(slot);
            if (item == null || item.getType().isAir()) continue;
            VirtualRider vr = createVirtualRider(stand.getWorld(), stand.getLocation(), slot, item, false, hasChest, yaw, 0f);
            if (vr != null) {
                list.add(vr);
                sendSpawnRider(viewer, stand.getLocation(), vr, yaw, 0f);
            }
        }
        if (!list.isEmpty()) {
            standRiders.put(stand.getUniqueId(), list);
            int[] ids = list.stream().mapToInt(r -> r.entityId).toArray();
            sendMergedPassengers(viewer, stand, ids);
        }
    }

    public void clearTestFitRiders(Player viewer, Entity stand) {
        if (stand == null) return;
        List<VirtualRider> removed = standRiders.remove(stand.getUniqueId());
        if (removed != null && !removed.isEmpty() && viewer != null && viewer.isOnline()) {
            int[] ids = removed.stream().mapToInt(r -> r.entityId).toArray();
            sendRemoveEntities(viewer, ids);
        }
    }

    public void despawnAll() {
        for (UUID ownerId : new ArrayList<>(owners.keySet())) {
            removeOwner(ownerId);
        }
        owners.clear();
        standRiders.clear();
    }

    // ---- 5 Hz Crowd-Governed Scheduled Loop ----

    private void tick() {
        if (!nmsReady) return;
        var cfg = Configuration.getJewelry();
        if (cfg != null && !cfg.getBoolean("rider-renderer.enabled", true)) {
            if (!owners.isEmpty()) despawnAll();
            return;
        }

        double normalRadius = cfg != null ? cfg.getDouble("rider-renderer.normal-view-radius", 20.0) : 20.0;
        int crowdThreshold = cfg != null ? cfg.getInt("rider-renderer.crowd-threshold-players", 25) : 25;
        double crowdRadius = cfg != null ? cfg.getDouble("rider-renderer.crowd-view-radius", 11.0) : 11.0;
        float minYawDelta = cfg != null ? (float) cfg.getDouble("rider-renderer.min-yaw-delta-degrees", 6.0) : 6.0f;
        int budget = cfg != null ? Math.max(20, cfg.getInt("rider-renderer.max-packets-per-tick", 160)) : 160;
        boolean showSelf = cfg != null && cfg.getBoolean("rider-renderer.show-riders-to-self", false);
        int maxVisible = getMaxVisiblePerPlayer();

        // Clean up any offline/hidden owners immediately (despawns are never throttled)
        for (UUID trackedId : new ArrayList<>(owners.keySet())) {
            Player p = Bukkit.getPlayer(trackedId);
            if (p == null || !p.isOnline() || !shouldRenderOwner(p)) {
                removeOwner(trackedId);
            }
        }

        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        if (online.isEmpty()) return;

        // Collect active wearers
        List<Player> activeWearers = new ArrayList<>();
        for (Player p : online) {
            if (!shouldRenderOwner(p)) continue;
            AccessoryLoadout loadout = CitySwag.getDatabaseManager().peekAccessoryLoadout(p.getUniqueId());
            if (loadout != null && !loadout.resolveVisibleRiders(maxVisible).isEmpty()) {
                activeWearers.add(p);
            } else if (owners.containsKey(p.getUniqueId())) {
                removeOwner(p.getUniqueId());
            }
        }
        if (activeWearers.isEmpty()) return;

        double normalSq = normalRadius * normalRadius;
        int count = activeWearers.size();
        int startIdx = Math.floorMod(roundRobinCursor, count);

        for (int step = 0; step < count; step++) {
            int idx = (startIdx + step) % count;
            Player owner = activeWearers.get(idx);
            AccessoryLoadout loadout = CitySwag.getDatabaseManager().peekAccessoryLoadout(owner.getUniqueId());
            if (loadout == null) continue;
            EnumMap<Garment, ItemStack> desired = loadout.resolveVisibleRiders(maxVisible);
            if (desired.isEmpty()) {
                removeOwner(owner.getUniqueId());
                continue;
            }

            OwnerState state = owners.computeIfAbsent(owner.getUniqueId(), OwnerState::new);
            boolean hasChest = hasVisibleChestPiece(owner);
            boolean sneaking = owner.isSneaking();

            budget = reconcileOwnerRiders(owner, state, desired, sneaking, hasChest, budget);
            if (state.riders.isEmpty()) continue;

            World ownerWorld = owner.getWorld();
            Location ownerLoc = owner.getLocation();

            // Count players within normalRadius in same world for Automatic Crowd Governor
            List<Player> sameWorldPlayers = ownerWorld.getPlayers();
            int nearbyInNormal = 0;
            for (Player cand : sameWorldPlayers) {
                if (cand.getLocation().distanceSquared(ownerLoc) <= normalSq) {
                    nearbyInNormal++;
                }
            }
            double effRadius = effectiveViewRadius(nearbyInNormal, normalRadius, crowdThreshold, crowdRadius);
            double effSq = effRadius * effRadius;

            int[] riderIds = state.riderEntityIds();

            // 1. Always despawn viewers who walked out of range or switched worlds (never gated by budget)
            for (UUID viewerId : new ArrayList<>(state.viewers)) {
                Player viewer = Bukkit.getPlayer(viewerId);
                boolean keep = viewer != null
                        && viewer.isOnline()
                        && (showSelf || !viewer.getUniqueId().equals(owner.getUniqueId()))
                        && viewer.getWorld().equals(ownerWorld)
                        && viewer.canSee(owner)
                        && viewer.getLocation().distanceSquared(ownerLoc) <= effSq;
                if (!keep) {
                    state.viewers.remove(viewerId);
                    if (viewer != null && viewer.isOnline()) {
                        sendRemoveEntities(viewer, riderIds);
                    }
                }
            }

            if (budget <= 0) {
                roundRobinCursor = idx;
                return;
            }

            float bodyYaw = owner.getBodyYaw();
            float headYaw = ownerLoc.getYaw();
            float headPitch = ownerLoc.getPitch();

            // 2. Spawn riders for newly in-range viewers
            for (Player viewer : sameWorldPlayers) {
                if (!showSelf && viewer.getUniqueId().equals(owner.getUniqueId())) continue;
                if (state.viewers.contains(viewer.getUniqueId())) continue;
                if (!viewer.canSee(owner)) continue;
                if (viewer.getLocation().distanceSquared(ownerLoc) > effSq) continue;

                int neededPackets = state.riders.size() * 2 + 1;
                if (budget < neededPackets && !state.viewers.isEmpty()) {
                    roundRobinCursor = idx;
                    return;
                }

                // Ensure any unsynced custom 16x16 item textures are pushed to the viewer
                ensureViewerHasUnsyncedAccessoryTextures(viewer, desired.values());

                for (VirtualRider vr : state.riders.values()) {
                    float yaw = (vr.slot == Garment.FACE) ? headYaw : bodyYaw;
                    float pitch = (vr.slot == Garment.FACE) ? headPitch : 0f;
                    sendSpawnRider(viewer, ownerLoc, vr, yaw, pitch);
                }
                sendMergedPassengers(viewer, owner, riderIds);
                state.viewers.add(viewer.getUniqueId());
                budget -= neededPackets;
            }

            // 3. Delta-only 8-byte rotation updates for existing viewers
            if (!state.viewers.isEmpty() && budget > 0) {
                for (VirtualRider vr : state.riders.values()) {
                    float targetYaw = (vr.slot == Garment.FACE) ? headYaw : bodyYaw;
                    float targetPitch = (vr.slot == Garment.FACE) ? headPitch : 0f;
                    float prevYaw = (vr.slot == Garment.FACE) ? vr.lastHeadYaw : vr.lastBodyYaw;
                    float prevPitch = (vr.slot == Garment.FACE) ? vr.lastHeadPitch : 0f;

                    if (!exceedsYawThreshold(prevYaw, targetYaw, minYawDelta)
                            && (vr.slot != Garment.FACE || !exceedsYawThreshold(prevPitch, targetPitch, minYawDelta))) {
                        continue;
                    }

                    vr.lastBodyYaw = bodyYaw;
                    vr.lastHeadYaw = headYaw;
                    vr.lastHeadPitch = headPitch;
                    Object rotPacket = buildRotPacket(vr.entityId, targetYaw, targetPitch);
                    if (rotPacket == null) continue;

                    for (UUID viewerId : state.viewers) {
                        Player viewer = Bukkit.getPlayer(viewerId);
                        if (viewer != null && viewer.isOnline()) {
                            sendPacket(viewer, rotPacket);
                            budget--;
                        }
                    }
                    if (budget <= 0) {
                        roundRobinCursor = (idx + 1) % count;
                        return;
                    }
                }
            }
        }
        roundRobinCursor = (startIdx + 1) % count;
    }

    private int reconcileOwnerRiders(
            Player owner,
            OwnerState state,
            EnumMap<Garment, ItemStack> desired,
            boolean sneaking,
            boolean hasChest,
            int budget
    ) {
        boolean poseChanged = (state.sneaking != sneaking) || (state.hasChestArmor != hasChest);
        state.sneaking = sneaking;
        state.hasChestArmor = hasChest;

        boolean topologyChanged = false;

        // Remove slots no longer equipped or hidden
        for (Garment existingSlot : new ArrayList<>(state.riders.keySet())) {
            if (!desired.containsKey(existingSlot)) {
                VirtualRider removed = state.riders.remove(existingSlot);
                topologyChanged = true;
                if (removed != null) {
                    int[] remId = {removed.entityId};
                    for (UUID viewerId : state.viewers) {
                        Player v = Bukkit.getPlayer(viewerId);
                        if (v != null && v.isOnline()) sendRemoveEntities(v, remId);
                    }
                }
            }
        }

        float bodyYaw = owner.getBodyYaw();
        float headYaw = owner.getLocation().getYaw();
        float headPitch = owner.getLocation().getPitch();

        // Add or update desired slots
        for (Map.Entry<Garment, ItemStack> entry : desired.entrySet()) {
            Garment slot = entry.getKey();
            ItemStack item = entry.getValue();
            VirtualRider existing = state.riders.get(slot);
            float yaw = (slot == Garment.FACE) ? headYaw : bodyYaw;
            float pitch = (slot == Garment.FACE) ? headPitch : 0f;

            if (existing == null) {
                VirtualRider created = createVirtualRider(
                        owner.getWorld(), owner.getLocation(), slot, item, sneaking, hasChest, yaw, pitch);
                if (created != null) {
                    state.riders.put(slot, created);
                    topologyChanged = true;
                    for (UUID viewerId : state.viewers) {
                        Player v = Bukkit.getPlayer(viewerId);
                        if (v != null && v.isOnline()) {
                            sendSpawnRider(v, owner.getLocation(), created, yaw, pitch);
                            budget -= 2;
                        }
                    }
                }
            } else {
                boolean itemChanged = !Objects.equals(
                        GarmentItem.getDesignId(existing.currentItem),
                        GarmentItem.getDesignId(item));
                if (itemChanged || poseChanged) {
                    existing.currentItem = item.clone();
                    configureBukkitDisplay(existing.bukkitDisplay, slot, item, sneaking, hasChest);
                    Object dataPacket = buildMetadataPacket(existing);
                    if (dataPacket != null) {
                        for (UUID viewerId : state.viewers) {
                            Player v = Bukkit.getPlayer(viewerId);
                            if (v != null && v.isOnline()) {
                                sendPacket(v, dataPacket);
                                budget--;
                            }
                        }
                    }
                }
            }
        }

        if (topologyChanged && !state.viewers.isEmpty()) {
            int[] mergedRiderIds = state.riderEntityIds();
            for (UUID viewerId : state.viewers) {
                Player v = Bukkit.getPlayer(viewerId);
                if (v != null && v.isOnline()) {
                    sendMergedPassengers(v, owner, mergedRiderIds);
                    budget--;
                }
            }
        }
        return budget;
    }

    private static boolean shouldRenderOwner(Player owner) {
        if (!owner.isOnline() || owner.isDead()) return false;
        if (owner.getGameMode() == GameMode.SPECTATOR) return false;
        if (owner.isSleeping() || owner.isInvisible()) return false;
        return !owner.hasPotionEffect(PotionEffectType.INVISIBILITY);
    }

    private static boolean hasVisibleChestPiece(Player owner) {
        ItemStack chest = owner.getInventory().getChestplate();
        return chest != null && !chest.getType().isAir();
    }

    private static void ensureViewerHasUnsyncedAccessoryTextures(Player viewer, Collection<ItemStack> items) {
        var temp = CitySwag.getTempPackServer();
        if (temp == null || !temp.isRunning()) return;
        for (ItemStack it : items) {
            String designId = GarmentItem.getDesignId(it);
            if (designId == null) continue;
            Design d = CitySwag.getDatabaseManager().getDesign(designId);
            if (d != null && !d.isSyncedToNexo()) {
                temp.ensurePlayerHasUnsyncedPack(viewer);
                return;
            }
        }
    }

    // ---- 3D Local Slot Transforms (Relative to Player Passenger Mount Y = +1.80) ----

    public static Transformation computeSlotTransformation(Garment slot, boolean sneaking, boolean hasChestArmor) {
        return switch (slot) {
            case FACE -> new Transformation(
                    new Vector3f(0.0f, -0.22f, 0.285f),
                    new Quaternionf(),
                    new Vector3f(0.52f, 0.52f, 0.60f),
                    new Quaternionf()
            );
            case NECK -> {
                float dz = (hasChestArmor ? 0.185f : 0.145f) + (sneaking ? -0.05f : 0.0f);
                float dy = sneaking ? -0.51f : -0.56f;
                float tiltRad = (float) Math.toRadians(sneaking ? 18.0 : -8.0);
                yield new Transformation(
                        new Vector3f(0.0f, dy, dz),
                        new Quaternionf().rotationX(tiltRad),
                        new Vector3f(0.48f, 0.48f, 0.55f),
                        new Quaternionf()
                );
            }
            case BACK -> {
                float dz = (hasChestArmor ? -0.225f : -0.19f) + (sneaking ? -0.06f : 0.0f);
                float dy = sneaking ? -0.62f : -0.68f;
                Quaternionf rot = new Quaternionf().rotationY((float) Math.PI);
                if (sneaking) {
                    rot.rotateX((float) Math.toRadians(-22.0));
                }
                yield new Transformation(
                        new Vector3f(0.0f, dy, dz),
                        rot,
                        new Vector3f(0.62f, 0.62f, 1.35f),
                        new Quaternionf()
                );
            }
            case WRIST -> new Transformation(
                    new Vector3f(-0.45f, sneaking ? -0.87f : -0.92f, 0.02f),
                    new Quaternionf().rotationY((float) (-Math.PI / 2.0)),
                    new Vector3f(0.32f, 0.32f, 0.45f),
                    new Quaternionf()
            );
            default -> new Transformation(
                    new Vector3f(0f, -0.5f, 0.15f),
                    new Quaternionf(),
                    new Vector3f(0.4f, 0.4f, 0.4f),
                    new Quaternionf()
            );
        };
    }

    private static void configureBukkitDisplay(
            ItemDisplay display,
            Garment slot,
            ItemStack item,
            boolean sneaking,
            boolean hasChest
    ) {
        ItemStack visual = item.clone();
        visual.setAmount(1);
        display.setItemStack(visual);
        display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
        display.setBillboard(Display.Billboard.FIXED);
        display.setShadowRadius(0.0f);
        display.setShadowStrength(0.0f);
        display.setViewRange(0.45f);
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(3);
        display.setTeleportDuration(3);
        display.setTransformation(computeSlotTransformation(slot, sneaking, hasChest));
    }

    // ---- Event Listeners (Sneak, Real Passenger Merge for CityPolice Cuffs, World Change, Quit) ----

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        Player player = event.getPlayer();
        OwnerState state = owners.get(player.getUniqueId());
        if (state == null || state.riders.isEmpty()) return;
        Bukkit.getScheduler().runTask(plugin, () -> refreshOwner(player));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityMount(EntityMountEvent event) {
        if (event.getMount() instanceof Player owner) {
            resyncOwnerPassengersNextTick(owner);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDismount(EntityDismountEvent event) {
        if (event.getDismounted() instanceof Player owner) {
            resyncOwnerPassengersNextTick(owner);
        }
    }

    private void resyncOwnerPassengersNextTick(Player owner) {
        OwnerState state = owners.get(owner.getUniqueId());
        if (state == null || state.riders.isEmpty()) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            OwnerState live = owners.get(owner.getUniqueId());
            if (live == null || !owner.isOnline()) return;
            int[] riderIds = live.riderEntityIds();
            for (UUID viewerId : live.viewers) {
                Player v = Bukkit.getPlayer(viewerId);
                if (v != null && v.isOnline() && v.getWorld().equals(owner.getWorld())) {
                    sendMergedPassengers(v, owner, riderIds);
                }
            }
        });
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        removeOwner(player.getUniqueId());
        // Also strip this player from any other owner's viewer set in their previous world
        for (OwnerState st : owners.values()) {
            st.viewers.remove(player.getUniqueId());
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> refreshOwner(player), 5L);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        removeOwner(event.getEntity().getUniqueId());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> refreshOwner(event.getPlayer()), 10L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID quitting = event.getPlayer().getUniqueId();
        removeOwner(quitting);
        for (OwnerState st : owners.values()) {
            st.viewers.remove(quitting);
        }
    }

    // ---- Mojang-Mapped NMS Packet Builders & Reflection Initialization ----

    private void initNmsReflection() {
        try {
            Class<?> serverLevelClass = Class.forName("net.minecraft.server.level.ServerLevel");
            Class<?> nmsEntityClass = Class.forName("net.minecraft.world.entity.Entity");
            Class<?> entityTypeClass = Class.forName("net.minecraft.world.entity.EntityType");
            Class<?> itemDisplayClass = Class.forName("net.minecraft.world.entity.Display$ItemDisplay");
            Class<?> serverPlayerClass = Class.forName("net.minecraft.server.level.ServerPlayer");
            Class<?> packetClass = Class.forName("net.minecraft.network.protocol.Packet");
            Class<?> synchedDataClass = Class.forName("net.minecraft.network.syncher.SynchedEntityData");

            this.nmsItemDisplayType = resolveNmsItemDisplayType(entityTypeClass);
            if (this.nmsItemDisplayType == null) {
                throw new IllegalStateException("Could not resolve NMS EntityType for ITEM_DISPLAY");
            }
            this.itemDisplayCtor = itemDisplayClass.getConstructor(entityTypeClass, Class.forName("net.minecraft.world.level.Level"));

            this.nmsEntityGetId = nmsEntityClass.getMethod("getId");
            this.nmsEntityGetBukkitEntity = nmsEntityClass.getMethod("getBukkitEntity");
            this.nmsEntitySetPos = nmsEntityClass.getMethod("setPos", double.class, double.class, double.class);
            this.nmsEntitySetYRot = nmsEntityClass.getMethod("setYRot", float.class);
            this.nmsEntitySetXRot = nmsEntityClass.getMethod("setXRot", float.class);
            this.nmsEntityGetEntityData = nmsEntityClass.getMethod("getEntityData");

            try {
                this.synchedDataPackNonDefaults = synchedDataClass.getMethod("getNonDefaultValues");
            } catch (NoSuchMethodException e) {
                this.synchedDataPackNonDefaults = synchedDataClass.getMethod("packDirty");
            }

            // Locate connection field on ServerPlayer (ServerGamePacketListenerImpl / ServerCommonPacketListenerImpl)
            for (Field f : serverPlayerClass.getFields()) {
                Method sendM = findSendMethod(f.getType(), packetClass);
                if (sendM != null) {
                    this.serverPlayerConnectionField = f;
                    this.connectionSendPacket = sendM;
                    break;
                }
            }
            if (this.serverPlayerConnectionField == null) {
                for (Field f : serverPlayerClass.getDeclaredFields()) {
                    Method sendM = findSendMethod(f.getType(), packetClass);
                    if (sendM != null) {
                        f.setAccessible(true);
                        this.serverPlayerConnectionField = f;
                        this.connectionSendPacket = sendM;
                        break;
                    }
                }
            }

            Class<?> addPacketClass = Class.forName("net.minecraft.network.protocol.game.ClientboundAddEntityPacket");
            Class<?> blockPosClass = Class.forName("net.minecraft.core.BlockPos");
            Class<?> vec3Class = Class.forName("net.minecraft.world.phys.Vec3");
            this.blockPosContaining = blockPosClass.getMethod("containing", double.class, double.class, double.class);
            this.zeroVec3 = vec3Class.getField("ZERO").get(null);

            try {
                this.addEntityCtorEntity = addPacketClass.getConstructor(nmsEntityClass, int.class, blockPosClass);
            } catch (NoSuchMethodException ignored) {
                this.addEntityCtorFull = addPacketClass.getConstructor(
                        int.class, UUID.class,
                        double.class, double.class, double.class,
                        float.class, float.class,
                        entityTypeClass, int.class, vec3Class, double.class
                );
            }

            Class<?> setDataClass = Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket");
            this.setEntityDataCtor = setDataClass.getConstructor(int.class, List.class);

            Class<?> setPassengersClass = Class.forName("net.minecraft.network.protocol.game.ClientboundSetPassengersPacket");
            this.setPassengersCtor = setPassengersClass.getConstructor(nmsEntityClass);
            for (Field f : setPassengersClass.getDeclaredFields()) {
                if (f.getType() == int[].class) {
                    f.setAccessible(true);
                    this.setPassengersArrayField = f;
                    break;
                }
            }

            Class<?> moveRotClass = Class.forName("net.minecraft.network.protocol.game.ClientboundMoveEntityPacket$Rot");
            this.moveRotCtor = moveRotClass.getConstructor(int.class, byte.class, byte.class, boolean.class);

            Class<?> removeClass = Class.forName("net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket");
            this.removeEntitiesCtor = removeClass.getConstructor(int[].class);

            // Verify ServerLevel exists before marking ready
            if (serverLevelClass != null && this.serverPlayerConnectionField != null && this.setPassengersArrayField != null) {
                this.nmsReady = true;
            }
        } catch (Throwable ex) {
            this.nmsReady = false;
            plugin.getLogger().log(Level.WARNING,
                    "Packet 3D accessory riders unavailable on this server build; stats & GUIs remain active.", ex);
        }
    }

    private static Object resolveNmsItemDisplayType(Class<?> entityTypeClass) {
        try {
            Method m = entityTypeClass.getMethod("getFromBukkitType", org.bukkit.entity.EntityType.class);
            Object resolved = m.invoke(null, org.bukkit.entity.EntityType.ITEM_DISPLAY);
            if (resolved != null) return resolved;
        } catch (Throwable ignored) {}
        try {
            Class<?> craftEntityType = Class.forName("org.bukkit.craftbukkit.entity.CraftEntityType");
            Method m = craftEntityType.getMethod("bukkitToMinecraft", org.bukkit.entity.EntityType.class);
            Object resolved = m.invoke(null, org.bukkit.entity.EntityType.ITEM_DISPLAY);
            if (resolved != null) return resolved;
        } catch (Throwable ignored) {}
        try {
            Method m = entityTypeClass.getMethod("byString", String.class);
            Object opt = m.invoke(null, "minecraft:item_display");
            if (opt instanceof Optional<?> o && o.isPresent()) return o.get();
        } catch (Throwable ignored) {}
        try {
            return entityTypeClass.getField("ITEM_DISPLAY").get(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findSendMethod(Class<?> type, Class<?> packetClass) {
        try {
            return type.getMethod("send", packetClass);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    private Object getNmsWorld(World world) throws Exception {
        if (craftWorldGetHandle == null) {
            craftWorldGetHandle = world.getClass().getMethod("getHandle");
        }
        return craftWorldGetHandle.invoke(world);
    }

    private Object getNmsEntity(Entity entity) throws Exception {
        if (craftEntityGetHandle == null) {
            Method m = entity.getClass().getMethod("getHandle");
            // Resolve on CraftEntity root so Player, ArmorStand, etc. all share one cached Method
            Class<?> cur = entity.getClass();
            while (cur.getSuperclass() != null) {
                try {
                    m = cur.getSuperclass().getMethod("getHandle");
                    cur = cur.getSuperclass();
                } catch (NoSuchMethodException breakLoop) {
                    break;
                }
            }
            craftEntityGetHandle = m;
        }
        return craftEntityGetHandle.invoke(entity);
    }

    private VirtualRider createVirtualRider(
            World world,
            Location loc,
            Garment slot,
            ItemStack item,
            boolean sneaking,
            boolean hasChest,
            float yaw,
            float pitch
    ) {
        try {
            Object serverLevel = getNmsWorld(world);
            Object nmsDisplay = itemDisplayCtor.newInstance(nmsItemDisplayType, serverLevel);
            int entityId = (int) nmsEntityGetId.invoke(nmsDisplay);
            nmsEntitySetPos.invoke(nmsDisplay, loc.getX(), loc.getY() + 1.8, loc.getZ());
            nmsEntitySetYRot.invoke(nmsDisplay, yaw);
            nmsEntitySetXRot.invoke(nmsDisplay, pitch);

            ItemDisplay bukkitDisplay = (ItemDisplay) nmsEntityGetBukkitEntity.invoke(nmsDisplay);
            configureBukkitDisplay(bukkitDisplay, slot, item, sneaking, hasChest);

            VirtualRider vr = new VirtualRider(slot, entityId, nmsDisplay, bukkitDisplay, item.clone());
            vr.lastBodyYaw = yaw;
            vr.lastHeadYaw = yaw;
            vr.lastHeadPitch = pitch;
            return vr;
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.WARNING, "Failed to construct virtual 3D accessory rider", ex);
            return null;
        }
    }

    private void sendSpawnRider(Player viewer, Location ownerLoc, VirtualRider vr, float yaw, float pitch) {
        try {
            double x = ownerLoc.getX();
            double y = ownerLoc.getY() + 1.8;
            double z = ownerLoc.getZ();
            nmsEntitySetPos.invoke(vr.nmsDisplay, x, y, z);
            nmsEntitySetYRot.invoke(vr.nmsDisplay, yaw);
            nmsEntitySetXRot.invoke(vr.nmsDisplay, pitch);

            Object addPacket;
            if (addEntityCtorEntity != null) {
                Object blockPos = blockPosContaining.invoke(null, x, y, z);
                addPacket = addEntityCtorEntity.newInstance(vr.nmsDisplay, 0, blockPos);
            } else {
                addPacket = addEntityCtorFull.newInstance(
                        vr.entityId, vr.bukkitDisplay.getUniqueId(),
                        x, y, z, pitch, yaw,
                        nmsItemDisplayType, 0, zeroVec3, (double) yaw
                );
            }
            sendPacket(viewer, addPacket);

            Object dataPacket = buildMetadataPacket(vr);
            if (dataPacket != null) {
                sendPacket(viewer, dataPacket);
            }
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.WARNING, "Failed to send virtual rider spawn packet", ex);
        }
    }

    private Object buildMetadataPacket(VirtualRider vr) {
        try {
            Object synched = nmsEntityGetEntityData.invoke(vr.nmsDisplay);
            List<?> packed = (List<?>) synchedDataPackNonDefaults.invoke(synched);
            if (packed == null || packed.isEmpty()) return null;
            return setEntityDataCtor.newInstance(vr.entityId, packed);
        } catch (Throwable ex) {
            return null;
        }
    }

    private Object buildRotPacket(int entityId, float yaw, float pitch) {
        try {
            return moveRotCtor.newInstance(
                    entityId,
                    angleToPacketByte(yaw),
                    angleToPacketByte(pitch),
                    false
            );
        } catch (Throwable ex) {
            return null;
        }
    }

    private void sendMergedPassengers(Player viewer, Entity mountOwner, int[] virtualRiderIds) {
        try {
            Object nmsOwner = getNmsEntity(mountOwner);
            Object pkt = setPassengersCtor.newInstance(nmsOwner);
            List<Entity> realPassengers = mountOwner.getPassengers();
            int[] merged = new int[realPassengers.size() + virtualRiderIds.length];
            int idx = 0;
            for (Entity real : realPassengers) {
                merged[idx++] = real.getEntityId();
            }
            for (int vid : virtualRiderIds) {
                merged[idx++] = vid;
            }
            setPassengersArrayField.set(pkt, merged);
            sendPacket(viewer, pkt);
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.WARNING, "Failed to send merged passenger packet", ex);
        }
    }

    private void sendRemoveEntities(Player viewer, int[] entityIds) {
        if (entityIds == null || entityIds.length == 0) return;
        try {
            Object pkt = removeEntitiesCtor.newInstance((Object) entityIds);
            sendPacket(viewer, pkt);
        } catch (Throwable ignored) {}
    }

    private void sendPacket(Player viewer, Object packet) {
        if (viewer == null || packet == null) return;
        try {
            Object nmsViewer = getNmsEntity(viewer);
            Object connection = serverPlayerConnectionField.get(nmsViewer);
            if (connection != null) {
                connectionSendPacket.invoke(connection, packet);
            }
        } catch (Throwable ignored) {}
    }
}
