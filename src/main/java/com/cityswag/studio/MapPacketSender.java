package com.cityswag.studio;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerMapData;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.map.MapPalette;
import org.bukkit.map.MapView;

import java.awt.Color;

/**
 * High-speed PacketEvents map frame pusher with an O(1) 5-bit RGB -> MapPalette byte LUT.
 * Pushes 128x128 frames straight to the player's Netty channel with zero blank-map delay,
 * falling back to Bukkit's sendMap() when PacketEvents is absent.
 */
public final class MapPacketSender {
    // 32x32x32 lookup table (32 KB) for O(1) zero-allocation RGB -> Minecraft map palette byte
    private static final byte[] RGB_LUT = new byte[32 * 32 * 32];
    private static volatile boolean lutInitialized = false;
    private static Boolean packetEventsPresent;

    private MapPacketSender() {}

    @SuppressWarnings("deprecation")
    private static void ensureLut() {
        if (lutInitialized) return;
        synchronized (RGB_LUT) {
            if (lutInitialized) return;
            for (int r = 0; r < 32; r++) {
                int r8 = (r << 3) | (r >> 2);
                for (int g = 0; g < 32; g++) {
                    int g8 = (g << 3) | (g >> 2);
                    for (int b = 0; b < 32; b++) {
                        int b8 = (b << 3) | (b >> 2);
                        RGB_LUT[(r << 10) | (g << 5) | b] = MapPalette.matchColor(r8, g8, b8);
                    }
                }
            }
            lutInitialized = true;
        }
    }

    public static byte matchColor(int r, int g, int b) {
        ensureLut();
        return RGB_LUT[((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3)];
    }

    public static byte matchColor(Color c) {
        return matchColor(c.getRed(), c.getGreen(), c.getBlue());
    }

    public static boolean isPacketEventsAvailable() {
        if (packetEventsPresent == null) {
            packetEventsPresent = Bukkit.getPluginManager() != null
                    && Bukkit.getPluginManager().isPluginEnabled("packetevents");
        }
        return packetEventsPresent;
    }

    /**
     * Pushes a complete 128x128 map color array directly to the player via PacketEvents,
     * or falls back to Bukkit's sendMap if PacketEvents is not installed.
     */
    public static void sendFrame(Player player, MapView mapView, byte[] pixels128x128) {
        if (player == null || !player.isOnline() || mapView == null || pixels128x128 == null) return;
        if (isPacketEventsAvailable()) {
            try {
                WrapperPlayServerMapData packet = new WrapperPlayServerMapData(
                        mapView.getId(),
                        (byte) 0,
                        true,
                        false,
                        null,
                        128,
                        128,
                        0,
                        0,
                        pixels128x128
                );
                PacketEvents.getAPI().getPlayerManager().sendPacket(player, packet);
                return;
            } catch (Throwable ignored) {
                // Fall back to Bukkit sendMap if PacketEvents API fails
            }
        }
        player.sendMap(mapView);
    }
}
