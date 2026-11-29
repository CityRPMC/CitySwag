package com.cityswag.nexo;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import org.bukkit.Bukkit;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Compiles published CitySwag clothing designs into Nexo's external_packs directory
 * using modern Minecraft 26.3+ equipment assets (no core shaders required).
 * Never auto-reloads Nexo on publish; syncs only on manual command or scheduled cadence.
 */
public class NexoPackExporter {
    private final CitySwagPlugin plugin;
    private final AtomicBoolean dirty = new AtomicBoolean(false);

    public NexoPackExporter(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    public String getNamespace() {
        return plugin.getConfig().getString("nexo.namespace", "cityswag").toLowerCase();
    }

    public File getPackRootDir() {
        String path = plugin.getConfig().getString("nexo.external-pack-dir", "plugins/Nexo/pack/external_packs/CitySwag");
        return new File(path);
    }

    public void ensurePackScaffold() {
        File root = getPackRootDir();
        if (!root.exists()) {
            root.mkdirs();
        }
        File mcmeta = new File(root, "pack.mcmeta");
        if (!mcmeta.exists()) {
            String json = """
                    {
                      "pack": {
                        "pack_format": 55,
                        "supported_formats": [46, 99],
                        "description": "CitySwag Player-Designed Clothing Pack"
                      }
                    }
                    """;
            try {
                Files.writeString(mcmeta.toPath(), json, StandardCharsets.UTF_8);
            } catch (IOException e) {
                plugin.getLogger().warning("Could not write pack.mcmeta: " + e.getMessage());
            }
        }
    }

    /**
     * Exports a published design's 64x32 PNG texture and equipment JSON into Nexo's external pack folder.
     * Does NOT trigger a Nexo reload.
     */
    public boolean exportDesign(ClothingDesign design) {
        ensurePackScaffold();
        String ns = getNamespace();
        String layer = design.getSlot().getEquipmentLayer();
        String id = design.getId();

        File root = getPackRootDir();
        File texFile = new File(root, "assets/" + ns + "/textures/entity/equipment/" + layer + "/" + id + ".png");
        File eqFile = new File(root, "assets/" + ns + "/equipment/" + id + ".json");

        try {
            if (texFile.getParentFile() != null) texFile.getParentFile().mkdirs();
            if (eqFile.getParentFile() != null) eqFile.getParentFile().mkdirs();

            BufferedImage img = renderToImage(design.getPixels());
            ImageIO.write(img, "PNG", texFile);

            String equipmentJson = """
                    {
                      "layers": {
                        "%s": [
                          {
                            "texture": "%s:%s"
                          }
                        ]
                      }
                    }
                    """.formatted(layer, ns, id);
            Files.writeString(eqFile.toPath(), equipmentJson, StandardCharsets.UTF_8);

            dirty.set(true);
            return true;
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to export Nexo assets for design " + id + ": " + e.getMessage());
            return false;
        }
    }

    /**
     * Removes a revoked design's files from the Nexo external pack folder.
     */
    public void deleteDesignAssets(ClothingDesign design) {
        String ns = getNamespace();
        String layer = design.getSlot().getEquipmentLayer();
        String id = design.getId();
        File root = getPackRootDir();

        File texFile = new File(root, "assets/" + ns + "/textures/entity/equipment/" + layer + "/" + id + ".png");
        File eqFile = new File(root, "assets/" + ns + "/equipment/" + id + ".json");
        if (texFile.exists()) texFile.delete();
        if (eqFile.exists()) eqFile.delete();
        dirty.set(true);
    }

    /**
     * Exports all active published designs (useful on startup or full rebuild).
     */
    public int exportAllPublished() {
        ensurePackScaffold();
        int count = 0;
        for (ClothingDesign design : plugin.getDatabaseManager().getAllDesigns()) {
            if (design.isPublished() && !design.isRevoked()) {
                if (exportDesign(design)) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Dispatches the configured Nexo pack reload command from console and marks designs synced.
     */
    public void triggerSync() {
        ensurePackScaffold();
        String cmd = plugin.getConfig().getString("nexo.sync-command", "nexo reload pack");
        if (cmd != null && !cmd.isBlank()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                plugin.getLogger().info("Syncing CitySwag clothing pack via: /" + cmd);
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                plugin.getDatabaseManager().markAllPublishedSynced();
                dirty.set(false);
            });
        }
    }

    public boolean isDirty() {
        return dirty.get() || plugin.getDatabaseManager().hasUnsyncedDesigns();
    }

    public static BufferedImage renderToImage(int[] pixels) {
        BufferedImage img = new BufferedImage(
                ClothingDesign.TEX_WIDTH,
                ClothingDesign.TEX_HEIGHT,
                BufferedImage.TYPE_INT_ARGB
        );
        for (int y = 0; y < ClothingDesign.TEX_HEIGHT; y++) {
            for (int x = 0; x < ClothingDesign.TEX_WIDTH; x++) {
                img.setRGB(x, y, pixels[y * ClothingDesign.TEX_WIDTH + x]);
            }
        }
        return img;
    }

    public static byte[] renderToPngBytes(int[] pixels) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(renderToImage(pixels), "PNG", baos);
        return baos.toByteArray();
    }
}
