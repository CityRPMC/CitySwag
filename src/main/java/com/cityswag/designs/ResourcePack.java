package com.cityswag.designs;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes and reads clothing textures inside a Nexo external pack. */
public class ResourcePack {

    public static final String NAMESPACE = "cityswag";

    private final Path root;

    public ResourcePack(Path root) {
        this.root = root;
    }

    public void write(Design design, BufferedImage texture) throws IOException {
        if (design.getType().isAccessory()) {
            BufferedImage sprite16 = extract16x16(texture);
            Path png = itemTexture(design);
            Files.createDirectories(png.getParent());
            ImageIO.write(sprite16, "png", png.toFile());
            writeItemModelFiles(design.getId(), NAMESPACE + ":item/" + design.getId());
        } else {
            Path png = texture(design);
            Files.createDirectories(png.getParent());
            ImageIO.write(texture, "png", png.toFile());
            equipment(design, "{\"texture\":\"" + NAMESPACE + ":" + design.getId() + "\"}");
        }

        Path meta = root.resolve("pack.mcmeta");
        if (Files.notExists(meta)) {
            Files.writeString(meta,
                    "{\"pack\":{\"pack_format\":55,\"supported_formats\":[46,99],\"description\":\"CitySwag clothing\"}}");
        }
    }

    /** Reads a design's 64x32 ARGB pixels back from disk (for 16x16 sprites, loads into u=0..15, v=0..15), or null. */
    public int[] readPixels(Design design) {
        if (design == null || design.isRemoved()) return null;
        if (design.getType().isAccessory()) {
            Path png = itemTexture(design);
            if (Files.notExists(png)) return null;
            try {
                BufferedImage img = ImageIO.read(png.toFile());
                if (img == null || img.getWidth() < 16 || img.getHeight() < 16) return null;
                int[] out = new int[64 * 32];
                for (int y = 0; y < 16; y++) {
                    for (int x = 0; x < 16; x++) {
                        out[y * 64 + x] = img.getRGB(x, y);
                    }
                }
                return out;
            } catch (IOException ex) {
                return null;
            }
        }
        Path png = texture(design);
        if (Files.notExists(png)) return null;
        try {
            BufferedImage img = ImageIO.read(png.toFile());
            if (img == null || img.getWidth() < 64 || img.getHeight() < 32) return null;
            return img.getRGB(0, 0, 64, 32, null, 0, 64);
        } catch (IOException ex) {
            return null;
        }
    }

    /** Points the design at a safe vanilla fallback so items already in the world don't show a missing texture. */
    public void revertToLeather(Design design) throws IOException {
        if (design.getType().isAccessory()) {
            String fallbackModel = design.getType().isBag()
                    ? "minecraft:item/leather"
                    : "minecraft:item/gold_nugget";
            Path itemDef = root.resolve("assets/" + NAMESPACE + "/items/" + design.getId() + ".json");
            Files.createDirectories(itemDef.getParent());
            Files.writeString(itemDef, "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"" + fallbackModel + "\"}}");
            Files.deleteIfExists(itemTexture(design));
            Files.deleteIfExists(root.resolve("assets/" + NAMESPACE + "/models/item/" + design.getId() + ".json"));
            return;
        }
        equipment(design, "{\"texture\":\"minecraft:leather\",\"dyeable\":{\"color_when_undyed\":-6265536}},"
                + "{\"texture\":\"minecraft:leather_overlay\"}");
        Files.deleteIfExists(texture(design));
    }

    public static BufferedImage extract16x16(BufferedImage full64x32) {
        BufferedImage sprite = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        int w = Math.min(16, full64x32.getWidth());
        int h = Math.min(16, full64x32.getHeight());
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                sprite.setRGB(x, y, full64x32.getRGB(x, y));
            }
        }
        return sprite;
    }

    private void writeItemModelFiles(String designId, String modelRef) throws IOException {
        Path modelFile = root.resolve("assets/" + NAMESPACE + "/models/item/" + designId + ".json");
        Files.createDirectories(modelFile.getParent());
        Files.writeString(modelFile,
                "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\""
                        + NAMESPACE + ":item/" + designId + "\"}}");

        Path itemDef = root.resolve("assets/" + NAMESPACE + "/items/" + designId + ".json");
        Files.createDirectories(itemDef.getParent());
        Files.writeString(itemDef,
                "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"" + modelRef + "\"}}");
    }

    private Path itemTexture(Design design) {
        return root.resolve("assets/" + NAMESPACE + "/textures/item/" + design.getId() + ".png");
    }

    private void equipment(Design design, String layers) throws IOException {
        Path file = root.resolve("assets/" + NAMESPACE + "/equipment/" + design.getId() + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"layers\":{\"" + design.getType().layer + "\":[" + layers + "]}}");
    }

    private Path texture(Design design) {
        return root.resolve("assets/" + NAMESPACE + "/textures/entity/equipment/"
                + design.getType().layer + "/" + design.getId() + ".png");
    }
}
