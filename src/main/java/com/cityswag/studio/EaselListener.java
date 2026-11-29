package com.cityswag.studio;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.DrawTool;
import com.cityswag.storage.DatabaseManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Handles placing/breaking Design Easels, painting on the MapCanvas,
 * studio hotbar tool actions, and crash-safe inventory recovery.
 */
public class EaselListener implements Listener {
    private final CitySwagPlugin plugin;

    public EaselListener(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlaceEasel(HangingPlaceEvent event) {
        if (!(event.getEntity() instanceof ItemFrame frame)) return;
        Player player = event.getPlayer();
        if (player == null) return;

        ItemStack used = event.getItemStack();
        if (!plugin.getItemFactory().isEaselItem(used)) return;

        if (!player.hasPermission("cityswag.designer")) {
            event.setCancelled(true);
            player.sendMessage(Component.text("You don't have permission to place a CitySwag Design Easel.", NamedTextColor.RED));
            return;
        }

        frame.setVisible(true);
        frame.setFixed(false);
        Location loc = frame.getLocation();
        plugin.getDatabaseManager().saveEasel(new DatabaseManager.PlacedEasel(
                frame.getUniqueId(),
                loc.getWorld().getName(),
                loc.getBlockX(),
                loc.getBlockY(),
                loc.getBlockZ(),
                frame.getFacing(),
                player.getUniqueId()
        ));
        player.sendMessage(Component.text("Placed CitySwag Design Easel! Right-click it to open the studio.", NamedTextColor.GREEN));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreakEasel(HangingBreakEvent event) {
        if (!(event.getEntity() instanceof ItemFrame frame)) return;
        if (!plugin.getDatabaseManager().isEasel(frame.getUniqueId())) return;

        StudioSession active = plugin.getStudioManager().getSessionByEasel(frame.getUniqueId());
        if (active != null) {
            event.setCancelled(true);
            return;
        }

        plugin.getDatabaseManager().deleteEasel(frame.getUniqueId());
        event.setCancelled(true);
        frame.setItem(null, false);
        frame.remove();
        frame.getWorld().dropItemNaturally(frame.getLocation(), plugin.getItemFactory().createEaselItem());

        if (event instanceof HangingBreakByEntityEvent byEntity && byEntity.getRemover() instanceof Player p) {
            p.sendMessage(Component.text("Picked up CitySwag Design Easel.", NamedTextColor.YELLOW));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEasel(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof ItemFrame frame)) return;
        if (!plugin.getDatabaseManager().isEasel(frame.getUniqueId())) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        StudioManager studio = plugin.getStudioManager();

        StudioSession session = studio.getSession(player.getUniqueId());
        if (session != null && session.getEaselFrame().getUniqueId().equals(frame.getUniqueId())) {
            handleCanvasClick(player, session, false);
            return;
        }

        if (!player.hasPermission("cityswag.designer")) {
            player.sendMessage(Component.text("Only whitelisted designers can use the CitySwag Studio.", NamedTextColor.RED));
            return;
        }

        studio.setPendingEasel(player, frame);
        plugin.getMenuManager().openTemplatePicker(player);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPunchEasel(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof ItemFrame frame)) return;
        if (!plugin.getDatabaseManager().isEasel(frame.getUniqueId())) return;
        if (!(event.getDamager() instanceof Player player)) return;

        StudioSession session = plugin.getStudioManager().getSession(player.getUniqueId());
        if (session != null && session.getEaselFrame().getUniqueId().equals(frame.getUniqueId())) {
            event.setCancelled(true);
            // Left-click on easel = eyedropper!
            handleCanvasClick(player, session, true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onStudioToolUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        StudioSession session = plugin.getStudioManager().getSession(player.getUniqueId());
        if (session == null) return;

        String toolId = plugin.getItemFactory().getStudioToolId(event.getItem());
        if (toolId == null) return;

        event.setCancelled(true);
        boolean rightClick = event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK;
        boolean leftClick = event.getAction() == Action.LEFT_CLICK_AIR || event.getAction() == Action.LEFT_CLICK_BLOCK;

        // If holding a drawing tool and aiming at the easel, paint directly!
        if ((toolId.equals("brush_1") || toolId.equals("brush_2") || toolId.equals("fill") || toolId.equals("eraser"))) {
            DrawTool mapped = switch (toolId) {
                case "brush_2" -> DrawTool.BRUSH_2;
                case "fill" -> DrawTool.FILL;
                case "eraser" -> DrawTool.ERASER;
                default -> DrawTool.BRUSH_1;
            };
            if (session.getActiveTool() != mapped) {
                session.setActiveTool(mapped);
            }
            if (rightClick || leftClick) {
                handleCanvasClick(player, session, leftClick);
            }
            return;
        }

        switch (toolId) {
            case "palette" -> {
                if (rightClick || leftClick) {
                    plugin.getMenuManager().openColorPalette(player);
                }
            }
            case "mirror" -> {
                if (rightClick) {
                    session.toggleMirror();
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, session.isMirrorEnabled() ? 1.4f : 0.9f);
                    player.sendMessage(Component.text("Mirror Symmetry: ", NamedTextColor.GRAY)
                            .append(Component.text(session.isMirrorEnabled() ? "ON" : "OFF",
                                    session.isMirrorEnabled() ? NamedTextColor.GREEN : NamedTextColor.RED)));
                } else if (leftClick && session.getMannequinPreview() != null) {
                    session.getMannequinPreview().rotate(45f);
                    player.playSound(player.getLocation(), Sound.ENTITY_ARMOR_STAND_PLACE, 0.5f, 1.3f);
                }
            }
            case "undo_redo" -> {
                if (rightClick) {
                    if (session.undo()) {
                        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.8f);
                    } else {
                        player.sendMessage(Component.text("Nothing to undo.", NamedTextColor.GRAY));
                    }
                } else if (leftClick) {
                    if (session.redo()) {
                        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                    } else {
                        player.sendMessage(Component.text("Nothing to redo.", NamedTextColor.GRAY));
                    }
                }
            }
            case "web_preview" -> {
                if (rightClick || leftClick) {
                    String url = plugin.getWebPreviewServer().createPreviewUrl(session.getDesign());
                    if (url == null) {
                        player.sendMessage(Component.text("Web 3D Preview server is disabled in config.yml.", NamedTextColor.RED));
                    } else {
                        player.sendMessage(Component.text("Live 3D Web Preview: ", NamedTextColor.GREEN)
                                .append(Component.text("[Click to Open in Browser]", NamedTextColor.AQUA)
                                        .decorate(TextDecoration.UNDERLINED)
                                        .clickEvent(ClickEvent.openUrl(url))));
                    }
                }
            }
            case "publish_exit" -> {
                if (rightClick) {
                    plugin.getMenuManager().openPublishMenu(player, session.getDesign());
                } else if (leftClick) {
                    plugin.getStudioManager().endSession(player.getUniqueId(), true);
                    player.sendMessage(Component.text("Saved draft and exited CitySwag Studio.", NamedTextColor.GREEN));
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
        }
    }

    private void handleCanvasClick(Player player, StudioSession session, boolean forceEyedropper) {
        int[] canvasPt = session.raycastCanvas(player);
        if (canvasPt == null) return;

        boolean changed = session.applyToolAtCanvas(canvasPt[0], canvasPt[1], forceEyedropper);
        if (changed) {
            if (forceEyedropper || session.getActiveTool() == DrawTool.EYEDROPPER) {
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5f, 1.5f);
                player.sendMessage(Component.text("Picked color: " + PaletteUtil.toHex(session.getActiveColorRgb()), NamedTextColor.AQUA));
            } else {
                player.playSound(player.getLocation(), Sound.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 0.25f, 1.8f);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDropInStudio(PlayerDropItemEvent event) {
        if (plugin.getStudioManager().isInStudio(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwapOffhandInStudio(PlayerSwapHandItemsEvent event) {
        if (plugin.getStudioManager().isInStudio(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryClickInStudio(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!plugin.getStudioManager().isInStudio(player.getUniqueId())) return;
        // Allow clicking inside CitySwag custom GUIs, block moving studio tools in player's own inventory
        if (event.getClickedInventory() != null && event.getClickedInventory().equals(player.getInventory())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.getStudioManager().endSession(event.getPlayer().getUniqueId(), true);
    }

    @EventHandler
    public void onJoinCrashRecovery(PlayerJoinEvent event) {
        plugin.getStudioManager().restoreInventoryIfPresent(event.getPlayer());
    }
}
