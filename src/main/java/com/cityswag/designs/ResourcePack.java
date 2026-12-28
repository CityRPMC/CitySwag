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
        Path png = texture(design);
        Files.createDirectories(png.getParent());
        ImageIO.write(texture, "png", png.toFile());
        equipment(design, "{\"texture\":\"" + NAMESPACE + ":" + design.getId() + "\"}");

        Path meta = root.resolve("pack.mcmeta");
        if (Files.notExists(meta)) {
            Files.writeString(meta,
                    "{\"pack\":{\"pack_format\":55,\"supported_formats\":[46,99],\"description\":\"CitySwag clothing\"}}");
        }
    }

    /** Reads a design's 64x32 ARGB pixels back from disk (used to composite currently worn outfits), or null. */
    public int[] readPixels(Design design) {
        if (design == null || design.isRemoved()) return null;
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

    /** Points the design at vanilla leather so items already in the world don't show a missing texture. */
    public void revertToLeather(Design design) throws IOException {
        equipment(design, "{\"texture\":\"minecraft:leather\",\"dyeable\":{\"color_when_undyed\":-6265536}},"
                + "{\"texture\":\"minecraft:leather_overlay\"}");
        Files.deleteIfExists(texture(design));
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
