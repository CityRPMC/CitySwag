package com.cityswag.managers;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.Draft;
import com.cityswag.designs.Garment;
import com.cityswag.designs.Preset;
import com.cityswag.designs.PublishForm;
import com.cityswag.painting.Board;
import com.cityswag.painting.Brush;
import com.cityswag.painting.PaintSession;
import com.cityswag.painting.Painting;
import com.cityswag.painting.SkinCache;
import com.cityswag.utils.Configuration;
import com.cityswag.utils.Text;
import io.papermc.paper.event.player.AsyncChatEvent;
import lombok.Getter;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.map.MapView;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Manages Loom Atelier interactions, multi-slot clothing drafts, 3-map studio sessions,
 * Publish Blueprint setup forms, recycled MapView ID pooling, and RoseChat-safe chat prompts.
 */
public class PaintManager extends Manager implements Listener {

    private enum PromptType {
        HEX_COLOR,
        RENAME_DRAFT,
        SET_COLLECTION,
        PUBLISH_NAME,
        PUBLISH_COLLECTION,
        PUBLISH_EDITIONS,
        LOOKBOOK_FILTER
    }

    private record ChatPrompt(PromptType type, String draftId, boolean sortByVotes) {}
    public record StudioPlacement(Location leftBlock, BlockFace facing) {}
    public record OutfitLayer(Garment slot, String sourceKey, String label, String subtitle, int dominantRgb, int[] pixels) {}

    private final Map<UUID, PaintSession> sessions = new HashMap<>();
    private final Map<UUID, PublishForm> publishForms = new ConcurrentHashMap<>();
    private final Map<UUID, Location> activeLooms = new ConcurrentHashMap<>();
    private final Map<UUID, ChatPrompt> prompts = new ConcurrentHashMap<>();
    private final Deque<Integer> freeMaps = new ArrayDeque<>();
    private final List<Integer> allMaps = new ArrayList<>();
    private final File mapsFile;

    @Getter
    private final SkinCache skinCache;

    public PaintManager(CitySwag plugin) {
        super(plugin);
        this.mapsFile = new File(plugin.getDataFolder(), "maps.yml");
        this.skinCache = new SkinCache(plugin);
    }

    @Override
    public void setup() {
        allMaps.addAll(YamlConfiguration.loadConfiguration(mapsFile).getIntegerList("maps"));
        freeMaps.addAll(allMaps);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public PaintSession getSession(UUID playerUuid) {
        return sessions.get(playerUuid);
    }

    public PublishForm getPublishForm(UUID playerUuid) {
        return publishForms.get(playerUuid);
    }

    public int getMaxDraftSlots(Player player) {
        int base = Configuration.getConfig().getInt("settings.default-draft-slots", 5);
        int cap = Configuration.getConfig().getInt("settings.max-draft-slots", 20);
        for (int n = cap; n > base; n--) {
            if (player.hasPermission("cityswag.drafts." + n)) return n;
        }
        return base;
    }

    public void setRememberedLoom(Player player, Block loom) {
        if (loom == null) activeLooms.remove(player.getUniqueId());
        else activeLooms.put(player.getUniqueId(), loom.getLocation());
    }

    public Block getNearbyRememberedLoom(Player player) {
        Location loc = activeLooms.get(player.getUniqueId());
        if (loc != null && loc.getWorld() != null && loc.getWorld().equals(player.getWorld())
                && loc.distanceSquared(player.getLocation()) <= 36.0
                && loc.getBlock().getType() == Material.LOOM) {
            return loc.getBlock();
        }
        Block center = player.getLocation().getBlock();
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    Block b = center.getRelative(dx, dy, dz);
                    if (b.getType() == Material.LOOM) return b;
                }
            }
        }
        return null;
    }

    /** Creates a new draft from a starter Preset and opens it immediately on the 3-map studio board. */
    public void createAndOpenPreset(Player player, Preset preset, boolean allowFloatingWithoutLoom) {
        List<Draft> existing = CitySwag.getDatabaseManager().getDrafts(player.getUniqueId());
        int maxSlots = getMaxDraftSlots(player);
        if (existing.size() >= maxSlots) {
            Text.send(player, "draft-limit", "%max%", String.valueOf(maxSlots));
            return;
        }

        Block loom = getNearbyRememberedLoom(player);
        if (loom == null && !allowFloatingWithoutLoom) {
            Text.send(player, "loom-required");
            return;
        }

        StudioPlacement placement = findPlacement(player, loom);
        if (placement == null) {
            Text.send(player, "no-space");
            return;
        }

        String id = UUID.randomUUID().toString().substring(0, 8);
        Draft draft = new Draft(id, player.getUniqueId(), preset.title(), "Core",
                preset.garment(), new Painting(preset), System.currentTimeMillis());
        CitySwag.getDatabaseManager().saveDraft(draft);
        openDraftAt(player, draft, placement);
    }

    /** Resumes an existing saved Draft on the 3-map studio board. */
    public void openDraft(Player player, Draft draft, boolean allowFloatingWithoutLoom) {
        Block loom = getNearbyRememberedLoom(player);
        if (loom == null && !allowFloatingWithoutLoom) {
            Text.send(player, "loom-required");
            return;
        }
        StudioPlacement placement = findPlacement(player, loom);
        if (placement == null) {
            Text.send(player, "no-space");
            return;
        }
        openDraftAt(player, draft, placement);
    }

    public void openOrStartByType(Player player, Garment garment, boolean allowFloatingWithoutLoom) {
        Optional<Draft> latest = CitySwag.getDatabaseManager().getDrafts(player.getUniqueId()).stream()
                .filter(d -> d.getGarment() == garment)
                .findFirst();
        if (latest.isPresent()) {
            openDraft(player, latest.get(), allowFloatingWithoutLoom);
        } else {
            createAndOpenPreset(player, Preset.defaultFor(garment), allowFloatingWithoutLoom);
        }
    }

    private void openDraftAt(Player player, Draft draft, StudioPlacement placement) {
        PaintSession current = sessions.get(player.getUniqueId());
        if (current != null) {
            closeSession(current, true);
        }
        prompts.remove(player.getUniqueId());

        List<MapView> maps = List.of(
                takeMap(player.getWorld()),
                takeMap(player.getWorld()),
                takeMap(player.getWorld())
        );
        int[] initialSkin = skinCache.getOrDefault(player.getUniqueId());
        Map<Garment, OutfitLayer> outfit = resolveDefaultOutfit(player, draft);

        PaintSession session = new PaintSession(player, draft, placement.leftBlock(), placement.facing(),
                maps, initialSkin, outfit);
        sessions.put(player.getUniqueId(), session);

        skinCache.loadAsync(player, skinPixels -> {
            PaintSession live = sessions.get(player.getUniqueId());
            if (live == session) {
                live.updatePlayerSkin(skinPixels);
            }
        });
        Text.send(player, "painting");
    }

    public StudioPlacement findPlacement(Player player, Block loom) {
        if (loom != null) {
            BlockFace facing = cardinalFacingFrom(loom.getLocation().add(0.5, 0.5, 0.5), player.getLocation());
            Vector right = Board.rightOf(facing);
            List<Block> centers = List.of(
                    loom.getRelative(BlockFace.UP),
                    loom.getRelative(BlockFace.UP).getRelative(facing),
                    loom.getRelative(BlockFace.UP, 2)
            );
            for (Block center : centers) {
                Location left = center.getLocation().subtract(right);
                if (isSpanPassable(left, right)) {
                    return new StudioPlacement(left, facing);
                }
            }
        } else {
            BlockFace towardsBoard = player.getFacing();
            BlockFace facing = towardsBoard.getOppositeFace();
            if (!isCardinal(facing)) facing = BlockFace.SOUTH;
            Vector right = Board.rightOf(facing);
            Block eye = player.getEyeLocation().getBlock();
            for (int dist = 1; dist <= 2; dist++) {
                Block center = eye.getRelative(facing.getOppositeFace(), dist);
                Location left = center.getLocation().subtract(right);
                if (isSpanPassable(left, right)) {
                    return new StudioPlacement(left, facing);
                }
            }
        }
        return null;
    }

    private static boolean isSpanPassable(Location left, Vector right) {
        for (int i = 0; i < Board.MAPS; i++) {
            Block b = left.clone().add(right.clone().multiply(i)).getBlock();
            if (!b.isPassable()) return false;
        }
        return true;
    }

    private static BlockFace cardinalFacingFrom(Location boardCenter, Location viewer) {
        double dx = viewer.getX() - boardCenter.getX();
        double dz = viewer.getZ() - boardCenter.getZ();
        if (Math.abs(dx) > Math.abs(dz)) {
            return dx >= 0 ? BlockFace.EAST : BlockFace.WEST;
        }
        return dz >= 0 ? BlockFace.SOUTH : BlockFace.NORTH;
    }

    private static boolean isCardinal(BlockFace face) {
        return face == BlockFace.NORTH || face == BlockFace.SOUTH || face == BlockFace.EAST || face == BlockFace.WEST;
    }

    public List<OutfitLayer> listAvailableLayers(Player player, Garment slot) {
        List<OutfitLayer> result = new ArrayList<>();
        Set<String> seenDesignIds = new HashSet<>();
        NamespacedKey idKey = new NamespacedKey(plugin, "design_id");

        ItemStack worn = player.getInventory().getItem(slot.equipmentSlot);
        if (worn != null && worn.hasItemMeta()) {
            String designId = worn.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
            if (designId != null) {
                Design d = CitySwag.getDatabaseManager().getDesign(designId);
                int[] px = CitySwag.getDesignManager().readDesignPixels(d);
                if (d != null && px != null) {
                    seenDesignIds.add(d.getId());
                    result.add(new OutfitLayer(slot, "design:" + d.getId(), d.getName(),
                            "Currently Worn", d.getDominantRgb(), px));
                }
            }
        }

        for (Draft d : CitySwag.getDatabaseManager().getDrafts(player.getUniqueId())) {
            if (d.getGarment() != slot) continue;
            result.add(new OutfitLayer(slot, "draft:" + d.getId(), d.getName(),
                    "Saved Draft · " + d.getCollection(), d.getPainting().dominantRgb(),
                    d.getPainting().rawPixels().clone()));
        }

        for (Design d : CitySwag.getDatabaseManager().getDesigns()) {
            if (d.getType() != slot || !d.getDesignerUuid().equals(player.getUniqueId())) continue;
            if (!seenDesignIds.add(d.getId())) continue;
            int[] px = CitySwag.getDesignManager().readDesignPixels(d);
            if (px != null) {
                result.add(new OutfitLayer(slot, "design:" + d.getId(), d.getName(),
                        "Published · " + d.getBrandName(), d.getDominantRgb(), px));
            }
        }
        return result;
    }

    public Map<Garment, OutfitLayer> resolveDefaultOutfit(Player player, Draft activeDraft) {
        Map<Garment, OutfitLayer> map = new EnumMap<>(Garment.class);
        NamespacedKey idKey = new NamespacedKey(plugin, "design_id");

        for (Garment slot : Garment.values()) {
            if (slot == activeDraft.getGarment()) continue;

            ItemStack worn = player.getInventory().getItem(slot.equipmentSlot);
            if (worn != null && worn.hasItemMeta()) {
                String designId = worn.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
                if (designId != null) {
                    Design d = CitySwag.getDatabaseManager().getDesign(designId);
                    int[] px = CitySwag.getDesignManager().readDesignPixels(d);
                    if (d != null && px != null) {
                        map.put(slot, new OutfitLayer(slot, "design:" + d.getId(), d.getName(),
                                "Currently Worn", d.getDominantRgb(), px));
                        continue;
                    }
                }
            }

            List<Draft> playerDrafts = CitySwag.getDatabaseManager().getDrafts(player.getUniqueId());
            Optional<Draft> pickedDraft = playerDrafts.stream()
                    .filter(d -> d.getGarment() == slot && d.getCollection().equalsIgnoreCase(activeDraft.getCollection()))
                    .findFirst()
                    .or(() -> playerDrafts.stream().filter(d -> d.getGarment() == slot).findFirst());
            if (pickedDraft.isPresent()) {
                Draft d = pickedDraft.get();
                map.put(slot, new OutfitLayer(slot, "draft:" + d.getId(), d.getName(),
                        "Saved Draft · " + d.getCollection(), d.getPainting().dominantRgb(),
                        d.getPainting().rawPixels().clone()));
                continue;
            }

            for (Design d : CitySwag.getDatabaseManager().getDesigns()) {
                if (d.getType() == slot && d.getDesignerUuid().equals(player.getUniqueId())) {
                    int[] px = CitySwag.getDesignManager().readDesignPixels(d);
                    if (px != null) {
                        map.put(slot, new OutfitLayer(slot, "design:" + d.getId(), d.getName(),
                                "Published · " + d.getBrandName(), d.getDominantRgb(), px));
                        break;
                    }
                }
            }
        }
        return map;
    }

    /** Opens the Phase 2 Publish Blueprint menu for the active studio painting (or newest saved draft). */
    public void beginPublishFlow(Player player, String optionalInitialName) {
        PaintSession session = sessions.get(player.getUniqueId());
        Draft draft;
        if (session != null) {
            session.getBrush().release();
            draft = session.getDraft();
            CitySwag.getDatabaseManager().saveDraft(draft);
        } else {
            List<Draft> drafts = CitySwag.getDatabaseManager().getDrafts(player.getUniqueId());
            if (drafts.isEmpty()) {
                Text.send(player, "no-drafts");
                return;
            }
            draft = drafts.getFirst();
        }

        PublishForm form = publishForms.get(player.getUniqueId());
        if (form == null || !form.getDraft().getId().equals(draft.getId())) {
            form = new PublishForm(draft, optionalInitialName);
            publishForms.put(player.getUniqueId(), form);
        } else if (optionalInitialName != null && !optionalInitialName.isBlank()) {
            form.setName(optionalInitialName.trim());
        }
        CitySwag.getMenuManager().openPublish(player, form);
    }

    /** Called by MenuManager when Confirm & Publish succeeds: closes any open studio session without re-saving deleted draft. */
    public void completePublish(Player player) {
        publishForms.remove(player.getUniqueId());
        PaintSession session = sessions.get(player.getUniqueId());
        if (session != null) {
            closeSession(session, false);
        }
    }

    // ---- Prompt Helpers ----

    public void promptRenameDraft(Player player, Draft draft) {
        player.closeInventory();
        prompts.put(player.getUniqueId(), new ChatPrompt(PromptType.RENAME_DRAFT, draft.getId(), false));
        Text.send(player, "prompt-rename");
    }

    public void promptDraftCollection(Player player, Draft draft) {
        player.closeInventory();
        prompts.put(player.getUniqueId(), new ChatPrompt(PromptType.SET_COLLECTION, draft.getId(), false));
        Text.send(player, "prompt-collection");
    }

    public void promptPublishName(Player player) {
        PaintSession s = sessions.get(player.getUniqueId());
        if (s != null) s.setAwaitingChatPrompt(true);
        player.closeInventory();
        prompts.put(player.getUniqueId(), new ChatPrompt(PromptType.PUBLISH_NAME, null, false));
        int max = Configuration.getConfig().getInt("settings.max-name-length", 32);
        Text.send(player, "prompt-publish", "%max%", String.valueOf(max));
    }

    public void promptPublishCollection(Player player) {
        PaintSession s = sessions.get(player.getUniqueId());
        if (s != null) s.setAwaitingChatPrompt(true);
        player.closeInventory();
        prompts.put(player.getUniqueId(), new ChatPrompt(PromptType.PUBLISH_COLLECTION, null, false));
        Text.send(player, "prompt-collection");
    }

    public void promptPublishEditions(Player player) {
        PaintSession s = sessions.get(player.getUniqueId());
        if (s != null) s.setAwaitingChatPrompt(true);
        player.closeInventory();
        prompts.put(player.getUniqueId(), new ChatPrompt(PromptType.PUBLISH_EDITIONS, null, false));
        int maxCap = Configuration.getConfig().getInt("settings.publishing.max-limited-editions", 500);
        Text.send(player, "prompt-editions", "%max%", String.valueOf(maxCap));
    }

    public void promptLookbookFilter(Player player, boolean sortByVotes) {
        player.closeInventory();
        prompts.put(player.getUniqueId(), new ChatPrompt(PromptType.LOOKBOOK_FILTER, null, sortByVotes));
        Text.send(player, "prompt-filter");
    }

    private void tick() {
        int releaseTicks = Configuration.getConfig().getInt("settings.release-ticks", 6);
        double maxDist = Configuration.getConfig().getDouble("settings.studio-max-distance", 6.0);

        for (PaintSession session : List.copyOf(sessions.values())) {
            boolean keepOpen = session.tick(releaseTicks, maxDist);
            handleBrushAction(session, session.getBrush().pollAction());
            if (!keepOpen && sessions.containsValue(session)) {
                closeSession(session, true);
                Text.send(session.getPlayer(), "draft-saved",
                        "%name%", session.getDraft().getName(),
                        "%type%", session.getDraft().getGarment().id());
            }
        }
    }

    private void handleBrushAction(PaintSession session, Brush.Action action) {
        if (action == Brush.Action.NONE) return;
        Player player = session.getPlayer();
        switch (action) {
            case TEST_FIT -> session.triggerTestFit();
            case OPEN_LAYERS -> {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                CitySwag.getMenuManager().openOutfitLayers(player, session);
            }
            case PROMPT_HEX -> {
                session.setAwaitingChatPrompt(true);
                prompts.put(player.getUniqueId(), new ChatPrompt(PromptType.HEX_COLOR, session.getDraft().getId(), false));
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
                Text.send(player, "prompt-hex");
            }
            case PUBLISH -> {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                beginPublishFlow(player, null);
            }
            default -> {}
        }
    }

    private void closeSession(PaintSession session, boolean saveDraft) {
        if (!sessions.remove(session.getPlayer().getUniqueId(), session)) return;
        session.close();
        session.getMaps().forEach(map -> freeMaps.add(map.getId()));
        if (saveDraft) {
            CitySwag.getDatabaseManager().saveDraft(session.getDraft());
        }
    }

    @SuppressWarnings("deprecation")
    private MapView takeMap(World world) {
        while (!freeMaps.isEmpty()) {
            MapView map = Bukkit.getMap(freeMaps.poll());
            if (map != null) return map;
        }
        MapView map = Bukkit.createMap(world);
        allMaps.add(map.getId());
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("maps", allMaps);
        try {
            yaml.save(mapsFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Could not save maps.yml", ex);
        }
        return map;
    }

    // ---- Sneak + Right-Click Loom Atelier Entry + Studio Board Clicks ----

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClickFrame(PlayerInteractEntityEvent event) {
        PaintSession session = sessions.get(event.getPlayer().getUniqueId());
        if (session == null || !session.owns(event.getRightClicked())) return;

        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND) session.getBrush().click();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        PaintSession session = sessions.get(player.getUniqueId());
        if (session != null && event.getAction().isRightClick() && session.aim() != null) {
            event.setCancelled(true);
            if (event.getHand() == EquipmentSlot.HAND) session.getBrush().click();
            return;
        }

        if (event.getHand() == EquipmentSlot.HAND
                && event.getAction() == Action.RIGHT_CLICK_BLOCK
                && player.isSneaking()
                && event.getClickedBlock() != null
                && event.getClickedBlock().getType() == Material.LOOM) {
            event.setCancelled(true);
            if (!player.hasPermission("cityswag.design")) {
                Text.send(player, "no-permission");
                return;
            }
            if (session != null) {
                closeSession(session, true);
            }
            setRememberedLoom(player, event.getClickedBlock());
            CitySwag.getMenuManager().openAtelier(player);
        }
    }

    // ---- RoseChat-Safe Chat Prompt Interception ----

    @EventHandler(priority = EventPriority.LOWEST)
    @SuppressWarnings("deprecation")
    public void onLegacyChatPrompt(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        ChatPrompt prompt = prompts.remove(player.getUniqueId());
        if (prompt == null) return;

        event.setCancelled(true);
        event.getRecipients().clear();
        consumeChatPrompt(player, prompt, event.getMessage().trim());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onModernChatPrompt(AsyncChatEvent event) {
        Player player = event.getPlayer();
        ChatPrompt prompt = prompts.remove(player.getUniqueId());
        if (prompt == null) return;

        event.setCancelled(true);
        event.viewers().clear();
        String msg = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        consumeChatPrompt(player, prompt, msg);
    }

    private void consumeChatPrompt(Player player, ChatPrompt prompt, String msg) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            PaintSession session = sessions.get(player.getUniqueId());

            if (msg.equalsIgnoreCase("cancel")) {
                if (session != null) session.setAwaitingChatPrompt(false);
                Text.send(player, "prompt-cancelled");
                PublishForm form = publishForms.get(player.getUniqueId());
                if (form != null && (prompt.type() == PromptType.PUBLISH_NAME
                        || prompt.type() == PromptType.PUBLISH_COLLECTION
                        || prompt.type() == PromptType.PUBLISH_EDITIONS)) {
                    CitySwag.getMenuManager().openPublish(player, form);
                }
                return;
            }

            switch (prompt.type()) {
                case HEX_COLOR -> {
                    Integer argb = Text.parseHexArgb(msg);
                    if (argb == null) {
                        prompts.put(player.getUniqueId(), prompt);
                        Text.send(player, "invalid-hex");
                        return;
                    }
                    if (session != null) {
                        session.setAwaitingChatPrompt(false);
                        session.getBrush().selectCustomColor(argb);
                        session.draw();
                    }
                    Text.send(player, "hex-picked", "%hex%", Text.toHex(argb));
                }
                case PUBLISH_NAME -> {
                    int max = Configuration.getConfig().getInt("settings.max-name-length", 32);
                    if (msg.isEmpty() || msg.length() > max) {
                        prompts.put(player.getUniqueId(), prompt);
                        Text.send(player, "name-too-long", "%max%", String.valueOf(max));
                        return;
                    }
                    if (session != null) session.setAwaitingChatPrompt(false);
                    PublishForm form = publishForms.get(player.getUniqueId());
                    if (form != null) {
                        form.setName(msg);
                        CitySwag.getMenuManager().openPublish(player, form);
                    }
                }
                case PUBLISH_COLLECTION -> {
                    if (session != null) session.setAwaitingChatPrompt(false);
                    PublishForm form = publishForms.get(player.getUniqueId());
                    if (form != null && !msg.isEmpty()) {
                        form.setCollection(msg.length() > 24 ? msg.substring(0, 24) : msg);
                        CitySwag.getMenuManager().openPublish(player, form);
                    }
                }
                case PUBLISH_EDITIONS -> {
                    int maxCap = Configuration.getConfig().getInt("settings.publishing.max-limited-editions", 500);
                    int parsed;
                    try {
                        parsed = Integer.parseInt(msg);
                    } catch (NumberFormatException ex) {
                        parsed = -1;
                    }
                    if (parsed < 0 || parsed > maxCap) {
                        prompts.put(player.getUniqueId(), prompt);
                        Text.send(player, "invalid-editions", "%max%", String.valueOf(maxCap));
                        return;
                    }
                    if (session != null) session.setAwaitingChatPrompt(false);
                    PublishForm form = publishForms.get(player.getUniqueId());
                    if (form != null) {
                        form.setMaxEditions(parsed);
                        CitySwag.getMenuManager().openPublish(player, form);
                    }
                }
                case RENAME_DRAFT -> {
                    if (session != null) session.setAwaitingChatPrompt(false);
                    Draft d = CitySwag.getDatabaseManager().getDraft(player.getUniqueId(), prompt.draftId());
                    if (d != null && !msg.isEmpty()) {
                        int max = Configuration.getConfig().getInt("settings.max-name-length", 32);
                        d.setName(msg.length() > max ? msg.substring(0, max) : msg);
                        CitySwag.getDatabaseManager().saveDraft(d);
                        Text.send(player, "draft-renamed", "%name%", d.getName());
                        CitySwag.getMenuManager().openDrafts(player);
                    }
                }
                case SET_COLLECTION -> {
                    if (session != null) session.setAwaitingChatPrompt(false);
                    Draft d = CitySwag.getDatabaseManager().getDraft(player.getUniqueId(), prompt.draftId());
                    if (d != null && !msg.isEmpty()) {
                        d.setCollection(msg.length() > 24 ? msg.substring(0, 24) : msg);
                        CitySwag.getDatabaseManager().saveDraft(d);
                        Text.send(player, "collection-updated", "%collection%", d.getCollection());
                        CitySwag.getMenuManager().openDrafts(player);
                    }
                }
                case LOOKBOOK_FILTER -> {
                    String filter = msg.equalsIgnoreCase("all") ? null : msg;
                    CitySwag.getMenuManager().openLookbook(player, filter, prompt.sortByVotes(), 0);
                }
            }
        });
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        protect(event.getEntity(), event);
    }

    @EventHandler
    public void onBreak(HangingBreakEvent event) {
        protect(event.getEntity(), event);
    }

    private void protect(Entity entity, Cancellable event) {
        if (sessions.values().stream().anyMatch(s -> s.owns(entity))) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        prompts.remove(uuid);
        publishForms.remove(uuid);
        activeLooms.remove(uuid);
        PaintSession session = sessions.get(uuid);
        if (session != null) closeSession(session, true);
    }

    @Override
    public void close() {
        List.copyOf(sessions.values()).forEach(s -> closeSession(s, true));
        prompts.clear();
        publishForms.clear();
        activeLooms.clear();
    }
}
