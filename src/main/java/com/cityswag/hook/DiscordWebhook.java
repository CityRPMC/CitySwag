package com.cityswag.hook;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Non-blocking Discord webhook announcer for newly approved clothing drops.
 */
public class DiscordWebhook {
    private final CitySwagPlugin plugin;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public DiscordWebhook(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    public void announceApprovedDesign(ClothingDesign design) {
        if (!plugin.getConfig().getBoolean("discord.webhook-enabled", false)) return;
        String url = plugin.getConfig().getString("discord.webhook-url", "").trim();
        if (url.isEmpty()) return;

        String supply = design.isLimitedEdition()
                ? ("Limited Edition (" + design.getMaxEditions() + " max)")
                : "Open Run";

        String payload = """
                {
                  "embeds": [
                    {
                      "title": "New Drop: %s",
                      "description": "**Brand:** %s · %s\\n**Designer:** %s\\n**Slot:** %s\\n**Supply:** %s",
                      "color": %d
                    }
                  ]
                }
                """.formatted(
                escape(design.getName()),
                escape(design.getBrand()),
                escape(design.getCollection()),
                escape(design.getDesignerName()),
                escape(design.getSlot().getDisplayName()),
                supply,
                design.getPrimaryColorRgb() & 0xFFFFFF
        );

        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            httpClient.sendAsync(req, HttpResponse.BodyHandlers.discarding());
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Invalid Discord webhook URL in config.yml: " + e.getMessage());
        }
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
