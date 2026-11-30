package com.cityswag.studio;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.DrawTool;
import com.cityswag.storage.DatabaseManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles standing Design Easel placement/pickup, seated TextDisplay painting,
 * panel switching, Shift-to-dismount, Q-key quick undo, and moderator preview dismissal.
 */
public class EaselListener implements Listener {
    private static final long SIDE_SWITCH_COOLDOWN_MS = 220L;
    private static final long TEST_FIT_COOLDOWN_MS = 2500L;
    private final CitySwagPlugin plugin;
    private final Map<UUID, Long> lastSideSwitchMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastTestFitMs = new ConcurrentHashMap<>();

    public EaselListener(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlaceOrOpenEasel(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();

        // 1. If already seated in studio, route to studio tool handler (must run even on RIGHT_CLICK_AIR!)
        StudioSession active = plugin.getStudioManager().getSession(player.getUniqueId());
        if (active != null) {
            handleStudioToolUse(event, player, active);
            return;
        }

        if (event.useInteractedBlock() == org.bukkit.event.Event.Result.DENY) return;

        // 2. Placing a new Design Easel on the ground
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && plugin.getItemFactory().isEaselItem(event.getItem())) {
            event.setCancelled(true);
            if (!player.hasPermission("cityswag.draw")) {
                player.sendMessage(Component.text("You don't have permission to place a Design Easel.", NamedTextColor.RED));
                return;
            }
            if (event.getBlockFace() != BlockFace.UP) {
                player.sendMessage(Component.text("Right-click the top of a floor block to set up the easel.", NamedTextColor.YELLOW));
                return;
            }
            Block clicked = event.getClickedBlock();
            if (clicked != null && plugin.getStudioManager().spawnStandingEasel(player, clicked)) {
                if (player.getGameMode() != GameMode.CREATIVE && event.getItem() != null) {
                    event.getItem().setAmount(event.getItem().getAmount() - 1);
                }
                player.playSound(clicked.getLocation(), Sound.BLOCK_WOOD_PLACE, 0.8f, 1.0f);
                player.sendMessage(Component.text("Design Easel placed. Right-click it to open the studio.", NamedTextColor.GREEN));
            }
            return;
        }

        // 3. Interacting with an existing Design Easel block
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            DatabaseManager.PlacedEasel easel = plugin.getStudioManager().findEaselAtBlock(event.getClickedBlock());
            if (easel != null) {
                event.setCancelled(true);
                if (!player.hasPermission("cityswag.draw")) {
                    player.sendMessage(Component.text("You don't have permission to use a Design Easel.", NamedTextColor.RED));
                    return;
                }
                plugin.getStudioManager().setPendingEasel(player, easel);
                plugin.getMenuManager().openTemplatePicker(player);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreakEaselBlock(BlockBreakEvent event) {
        DatabaseManager.PlacedEasel easel = plugin.getStudioManager().findEaselAtBlock(event.getBlock());
        if (easel == null) return;
        event.setCancelled(true);

        Player player = event.getPlayer();
        if (plugin.getStudioManager().removeStandingEasel(easel)) {
            player.playSound(event.getBlock().getLocation(), Sound.BLOCK_WOOD_BREAK, 0.8f, 1.0f);
            player.sendMessage(Component.text("Picked up Design Easel.", NamedTextColor.GRAY));
        } else {
            player.sendMessage(Component.text("Someone is currently painting at this easel.", NamedTextColor.RED));
        }
    }

    private void handleStudioToolUse(PlayerInteractEvent event, Player player, StudioSession session) {
        String toolId = plugin.getItemFactory().getStudioToolId(event.getItem());
        if (toolId == null) return;

        event.setCancelled(true);
        boolean rightClick = event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK;
        boolean leftClick = event.getAction() == Action.LEFT_CLICK_AIR || event.getAction() == Action.LEFT_CLICK_BLOCK;

        if (toolId.equals("brush_1") || toolId.equals("brush_2") || toolId.equals("fill") || toolId.equals("eraser")) {
            DrawTool mapped = switch (toolId) {
                case "brush_2" -> DrawTool.BRUSH_2;
                case "fill" -> DrawTool.FILL;
                case "eraser" -> DrawTool.ERASER;
                default -> DrawTool.BRUSH_1;
            };
            if (session.getActiveTool() != mapped) session.setActiveTool(mapped);
            if (rightClick || leftClick) applyCanvasPaint(player, session, leftClick);
            return;
        }

        if (toolId.equals("shapes")) {
            if (leftClick) {
                DrawTool next = switch (session.getActiveTool()) {
                    case LINE -> DrawTool.RECT;
                    case RECT -> DrawTool.FILLED_RECT;
                    default -> DrawTool.LINE;
                };
                session.setActiveTool(next);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.3f);
                return;
            }
            if (session.getActiveTool() != DrawTool.LINE
                    && session.getActiveTool() != DrawTool.RECT
                    && session.getActiveTool() != DrawTool.FILLED_RECT) {
                session.setActiveTool(DrawTool.LINE);
            }
            if (rightClick) applyCanvasPaint(player, session, false);
            return;
        }

        switch (toolId) {
            case "palette" -> {
                if (rightClick || leftClick) plugin.getMenuManager().openColorPalette(player);
            }
            case "switch_side" -> {
                long now = System.currentTimeMillis();
                long prev = lastSideSwitchMs.getOrDefault(player.getUniqueId(), 0L);
                if (now - prev < SIDE_SWITCH_COOLDOWN_MS) return;
                lastSideSwitchMs.put(player.getUniqueId(), now);

                if (rightClick) {
                    session.cycleRegion(1);
                    player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.1f);
                } else if (leftClick) {
                    session.getBoard().rotateMannequin(45f);
                    player.playSound(player.getLocation(), Sound.ENTITY_ARMOR_STAND_PLACE, 0.5f, 1.3f);
                }
            }
            case "mirror_underlay" -> {
                if (rightClick) {
                    session.toggleMirror();
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, session.isMirrorEnabled() ? 1.4f : 0.9f);
                } else if (leftClick) {
                    boolean on = session.getBoard().toggleLeatherUnderlay(session.getDesign());
                    player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.7f, on ? 1.2f : 0.8f);
                    player.sendActionBar(Component.text("Leather Armor Underlay: " + (on ? "ON" : "OFF (Bare Mannequin)"), NamedTextColor.GOLD));
                }
            }
            case "publish_exit" -> {
                if (rightClick) {
                    plugin.getMenuManager().openPublishMenu(player, session.getDesign());
                } else if (leftClick) {
                    plugin.getStudioManager().endSession(player.getUniqueId(), true);
                    player.sendMessage(Component.text("Draft saved.", NamedTextColor.GREEN));
                }
            }
        }
    }

    private void applyCanvasPaint(Player player, StudioSession session, boolean forceEyedropper) {
        boolean changed = session.applyTool(player, forceEyedropper);
        if (changed) {
            if (forceEyedropper || session.getActiveTool() == DrawTool.EYEDROPPER) {
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.4f, 1.5f);
                player.sendActionBar(Component.text("Picked " + PaletteUtil.toHex(session.getActiveColorRgb()), NamedTextColor.AQUA));
            } else if (session.hasShapeAnchor()) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.6f);
                player.sendActionBar(Component.text("Anchor set. Right-click second pixel to draw.", NamedTextColor.AQUA));
            } else {
                player.playSound(player.getLocation(), Sound.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 0.2f, 1.8f);
            }
        }
    }

    @EventHandler
    public void onHotbarSwitch(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        StudioSession session = plugin.getStudioManager().getSession(player.getUniqueId());
        if (session == null) return;
        ItemStack next = player.getInventory().getItem(event.getNewSlot());
        String toolId = plugin.getItemFactory().getStudioToolId(next);
        if (toolId == null) return;
        switch (toolId) {
            case "brush_1" -> session.setActiveTool(DrawTool.BRUSH_1);
            case "brush_2" -> session.setActiveTool(DrawTool.BRUSH_2);
            case "fill" -> session.setActiveTool(DrawTool.FILL);
            case "eraser" -> session.setActiveTool(DrawTool.ERASER);
            case "shapes" -> {
                if (session.getActiveTool() != DrawTool.LINE
                        && session.getActiveTool() != DrawTool.RECT
                        && session.getActiveTool() != DrawTool.FILLED_RECT) {
                    session.setActiveTool(DrawTool.LINE);
                }
            }
        }
    }

    @EventHandler
    public void onStandUpFromEasel(EntityDismountEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        StudioSession session = plugin.getStudioManager().getSession(player.getUniqueId());
        if (session == null) return;
        if (session.getSeatEntity() != null && session.getSeatEntity().getUniqueId().equals(event.getDismounted().getUniqueId())) {
            plugin.getStudioManager().endSession(player.getUniqueId(), true);
            player.sendMessage(Component.text("Saved draft and stepped away from easel.", NamedTextColor.GREEN));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onQuickUndoDrop(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        StudioSession session = plugin.getStudioManager().getSession(player.getUniqueId());
        if (session == null) return;
        event.setCancelled(true);
        if (session.undo()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.85f);
            player.sendActionBar(Component.text("Rolled back last action.", NamedTextColor.YELLOW));
        } else {
            player.sendActionBar(Component.text("Nothing left to undo.", NamedTextColor.GRAY));
        }
    }

    @EventHandler
    public void onModeratorSneakDismiss(PlayerToggleSneakEvent event) {
        if (event.isSneaking() && plugin.getStudioManager().dismissModeratorPreview(event.getPlayer())) {
            plugin.getMenuManager().openModerationMenu(event.getPlayer(), 0);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwapOffhand(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        if (plugin.getStudioManager().isInStudio(player.getUniqueId())) {
            event.setCancelled(true);
            long now = System.currentTimeMillis();
            long prev = lastTestFitMs.getOrDefault(player.getUniqueId(), 0L);
            if (now - prev < TEST_FIT_COOLDOWN_MS) return;
            lastTestFitMs.put(player.getUniqueId(), now);
            plugin.getStudioManager().triggerTestFit(player);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryClickInStudio(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!plugin.getStudioManager().isInStudio(player.getUniqueId())) return;
        if (event.getClickedInventory() != null && event.getClickedInventory().equals(player.getInventory())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(b -> plugin.getStudioManager().findEaselAtBlock(b) != null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(b -> plugin.getStudioManager().findEaselAtBlock(b) != null);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        lastSideSwitchMs.remove(player.getUniqueId());
        lastTestFitMs.remove(player.getUniqueId());
        plugin.getMenuManager().clearPrompt(player.getUniqueId());
        plugin.getStudioManager().endSession(player.getUniqueId(), true);
        plugin.getStudioManager().dismissModeratorPreview(player);
    }

    @EventHandler
    public void onJoinCrashRecovery(PlayerJoinEvent event) {
        plugin.getStudioManager().restoreInventoryIfPresent(event.getPlayer());
    }
}
