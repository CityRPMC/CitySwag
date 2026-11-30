package com.cityswag.studio;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.DrawTool;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/**
 * Handles standing 2-panel ArtMap easel placement/pickup, seated painting,
 * Shift-to-dismount, Q-key quick undo, and held-map moderator preview dismissal.
 */
public class EaselListener implements Listener {
    private final CitySwagPlugin plugin;

    public EaselListener(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlaceStandingEasel(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack held = event.getItem();
        if (!plugin.getItemFactory().isEaselItem(held)) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!player.hasPermission("cityswag.draw")) {
            player.sendMessage(Component.text("You don't have permission to place a Design Easel.", NamedTextColor.RED));
            return;
        }
        if (event.getBlockFace() != BlockFace.UP) {
            player.sendMessage(Component.text("Right-click the top of a floor block to set up the standing easel.", NamedTextColor.YELLOW));
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null) return;

        if (plugin.getStudioManager().spawnStandingEasel(player, clicked)) {
            if (player.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                held.setAmount(held.getAmount() - 1);
            }
            player.playSound(clicked.getLocation(), Sound.BLOCK_WOOD_PLACE, 0.8f, 1.0f);
            player.sendMessage(Component.text("Studio Easel set up. Right-click either panel to sit and paint.", NamedTextColor.GREEN));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreakEaselHanging(HangingBreakEvent event) {
        ItemFrame canvas = plugin.getStudioManager().resolveCanvasFrame(event.getEntity());
        if (canvas == null) return;
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEasel(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        ItemFrame canvas = plugin.getStudioManager().resolveCanvasFrame(event.getRightClicked());
        if (canvas == null) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        StudioManager studio = plugin.getStudioManager();

        StudioSession session = studio.getSession(player.getUniqueId());
        if (session != null && session.getEaselFrame().getUniqueId().equals(canvas.getUniqueId())) {
            handleCanvasClick(player, session, false);
            return;
        }

        if (!player.hasPermission("cityswag.draw")) {
            player.sendMessage(Component.text("You don't have permission to use a Design Easel.", NamedTextColor.RED));
            return;
        }

        studio.setPendingEasel(player, canvas);
        plugin.getMenuManager().openTemplatePicker(player);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPunchEasel(EntityDamageByEntityEvent event) {
        ItemFrame canvas = plugin.getStudioManager().resolveCanvasFrame(event.getEntity());
        if (canvas == null) return;
        event.setCancelled(true);

        if (!(event.getDamager() instanceof Player player)) return;
        StudioSession session = plugin.getStudioManager().getSession(player.getUniqueId());
        if (session != null && session.getEaselFrame().getUniqueId().equals(canvas.getUniqueId())) {
            handleCanvasClick(player, session, true);
            return;
        }

        // Outside a session: sneak-left-click picks up the standing easel
        if (player.isSneaking()) {
            if (plugin.getStudioManager().removeStandingEasel(canvas)) {
                player.playSound(canvas.getLocation(), Sound.BLOCK_WOOD_BREAK, 0.8f, 1.0f);
                player.sendMessage(Component.text("Picked up Design Easel.", NamedTextColor.GRAY));
            } else {
                player.sendMessage(Component.text("Someone is currently painting at this easel.", NamedTextColor.RED));
            }
        } else {
            player.sendMessage(Component.text("Sneak + left-click to pick up this Design Easel.", NamedTextColor.GRAY));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onStudioToolUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();

        // Dismiss held-map moderator preview on right-click
        if (plugin.getStudioManager().isModeratorPreviewing(player.getUniqueId())) {
            event.setCancelled(true);
            plugin.getStudioManager().dismissModeratorPreview(player);
            plugin.getMenuManager().openModerationMenu(player, 0);
            return;
        }

        StudioSession session = plugin.getStudioManager().getSession(player.getUniqueId());
        if (session == null) return;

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
            if (rightClick || leftClick) handleCanvasClick(player, session, leftClick);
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
                player.sendActionBar(Component.text("Shape mode: " + next.getDisplayName(), NamedTextColor.GOLD));
                return;
            }
            if (session.getActiveTool() != DrawTool.LINE
                    && session.getActiveTool() != DrawTool.RECT
                    && session.getActiveTool() != DrawTool.FILLED_RECT) {
                session.setActiveTool(DrawTool.LINE);
            }
            if (rightClick) handleCanvasClick(player, session, false);
            return;
        }

        switch (toolId) {
            case "palette" -> {
                if (rightClick || leftClick) plugin.getMenuManager().openColorPalette(player);
            }
            case "mirror" -> {
                if (rightClick || leftClick) {
                    session.toggleMirror();
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, session.isMirrorEnabled() ? 1.4f : 0.9f);
                    player.sendActionBar(Component.text("Symmetry: " + (session.isMirrorEnabled() ? "ON" : "OFF"),
                            session.isMirrorEnabled() ? NamedTextColor.GREEN : NamedTextColor.GRAY));
                }
            }
            case "web_preview" -> {
                if (rightClick) {
                    String url = plugin.getWebPreviewServer().createPreviewUrl(session.getDesign());
                    if (url == null) {
                        player.sendMessage(Component.text("Web preview is disabled on this server.", NamedTextColor.RED));
                    } else {
                        player.sendMessage(Component.text("Web 3D Preview: ", NamedTextColor.GRAY)
                                .append(Component.text("[Open in Browser]", NamedTextColor.AQUA)
                                        .decorate(TextDecoration.UNDERLINED)
                                        .clickEvent(ClickEvent.openUrl(url))));
                    }
                } else if (leftClick) {
                    if (session.redo()) {
                        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                        player.sendActionBar(Component.text("Redid stroke.", NamedTextColor.AQUA));
                    } else {
                        player.sendActionBar(Component.text("Nothing to redo.", NamedTextColor.GRAY));
                    }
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

    private void handleCanvasClick(Player player, StudioSession session, boolean forceEyedropper) {
        int[] canvasPt = session.raycastCanvas(player);
        if (canvasPt == null) return;

        boolean changed = session.applyToolAtCanvas(canvasPt[0], canvasPt[1], forceEyedropper);
        if (changed) {
            if (forceEyedropper || session.getActiveTool() == DrawTool.EYEDROPPER) {
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.4f, 1.5f);
                player.sendActionBar(Component.text("Picked " + PaletteUtil.toHex(session.getActiveColorRgb()), NamedTextColor.AQUA));
            } else if (session.getShapeAnchorUv() != null) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.6f);
                player.sendActionBar(Component.text("Anchor set. Click second point in the same panel.", NamedTextColor.AQUA));
            } else {
                player.playSound(player.getLocation(), Sound.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 0.2f, 1.8f);
            }
        }
    }

    /**
     * Pressing Shift dismounts the ArtMap easel seat, saving the draft and restoring inventory.
     */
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
        if (plugin.getStudioManager().isModeratorPreviewing(player.getUniqueId())) {
            event.setCancelled(true);
            plugin.getStudioManager().dismissModeratorPreview(player);
            plugin.getMenuManager().openModerationMenu(player, 0);
            return;
        }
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

    @EventHandler(ignoreCancelled = true)
    public void onSwapOffhandInStudio(PlayerSwapHandItemsEvent event) {
        UUID u = event.getPlayer().getUniqueId();
        if (plugin.getStudioManager().isInStudio(u) || plugin.getStudioManager().isModeratorPreviewing(u)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryClickInStudio(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        UUID u = player.getUniqueId();
        if (!plugin.getStudioManager().isInStudio(u) && !plugin.getStudioManager().isModeratorPreviewing(u)) return;
        if (event.getClickedInventory() != null && event.getClickedInventory().equals(player.getInventory())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        plugin.getStudioManager().endSession(player.getUniqueId(), true);
        plugin.getStudioManager().dismissModeratorPreview(player);
    }

    @EventHandler
    public void onJoinCrashRecovery(PlayerJoinEvent event) {
        plugin.getStudioManager().restoreInventoryIfPresent(event.getPlayer());
    }
}
