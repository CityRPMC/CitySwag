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
 * Compiles approved CitySwag clothing designs into Nexo's external_packs directory
 * using Minecraft 26.3+ equipment assets. Never auto-reloads Nexo on publish.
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
        if (!root.exists()) root.mkdirs();
        File mcmeta = new File(root, "pack.mcmeta");
        if (!mcmeta.exists()) {
            String json = """
                    {
                      "pack": {
                        "pack_format": 55,
                        "supported_formats": [46, 99],
                        "description": "CitySwag Clothing Assets"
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
            plugin.getLogger().severe("Failed to export Nexo assets for " + id + ": " + e.getMessage());
            return false;
        }
    }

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

    public int exportAllApproved() {
        ensurePackScaffold();
        int count = 0;
        for (ClothingDesign design : plugin.getDatabaseManager().getAllDesigns()) {
            if (design.isApproved() && exportDesign(design)) {
                count++;
            }
        }
        return count;
    }

    public void triggerSync() {
        ensurePackScaffold();
        String cmd = plugin.getConfig().getString("nexo.sync-command", "nexo reload pack");
        if (cmd != null && !cmd.isBlank()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                plugin.getLogger().info("Syncing CitySwag clothing pack via: /" + cmd);
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                plugin.getDatabaseManager().markAllApprovedSynced();
                dirty.set(false);
            });
        }
    }

    public boolean isDirty() {
        return dirty.get() || plugin.getDatabaseManager().hasUnsyncedDesigns();
    }

    public static BufferedImage renderToImage(int[] pixels) {
        BufferedImage img = new BufferedImage(ClothingDesign.TEX_WIDTH, ClothingDesign.TEX_HEIGHT, BufferedImage.TYPE_INT_ARGB);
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
