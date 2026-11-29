package com.cityswag.hook;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * PlaceholderAPI expansion:
 *   %cityswag_rating%
 *   %cityswag_minted%
 *   %cityswag_drafts%
 *   %cityswag_synergy%
 *   %cityswag_top_designer_<1-10>%
 *   %cityswag_top_rating_<1-10>%
 */
public class CitySwagExpansion extends PlaceholderExpansion {
    private final CitySwagPlugin plugin;

    public CitySwagExpansion(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "cityswag";
    }

    @Override
    public @NotNull String getAuthor() {
        return "CityRPMC";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
        String p = params.toLowerCase(Locale.ROOT);
        if (p.equals("rating") && player != null) {
            return String.valueOf(plugin.getDatabaseManager().getDesignerRating(player.getUniqueId()));
        }
        if (p.equals("minted") && player != null) {
            return String.valueOf(plugin.getDatabaseManager().getDesignerMintedTotal(player.getUniqueId()));
        }
        if (p.equals("drafts") && player != null) {
            return String.valueOf(plugin.getDatabaseManager().getDraftsByPlayer(player.getUniqueId()).size());
        }
        if (p.equals("synergy") && player != null) {
            return plugin.getEffectManager().getActiveFit(player.getUniqueId()).collectionSynergy() ? "Active" : "None";
        }
        if (p.startsWith("top_designer_") || p.startsWith("top_rating_")) {
            boolean wantName = p.startsWith("top_designer_");
            String rankStr = p.substring(wantName ? "top_designer_".length() : "top_rating_".length());
            int rank;
            try {
                rank = Integer.parseInt(rankStr);
            } catch (NumberFormatException e) {
                return "-";
            }
            List<DesignerEntry> board = computeLeaderboard();
            if (rank < 1 || rank > board.size()) return "-";
            DesignerEntry entry = board.get(rank - 1);
            return wantName ? entry.name() : String.valueOf(entry.rating());
        }
        return null;
    }

    private record DesignerEntry(String name, int rating) {}

    private List<DesignerEntry> computeLeaderboard() {
        Map<UUID, Integer> scores = new HashMap<>();
        Map<UUID, String> names = new HashMap<>();
        for (ClothingDesign d : plugin.getDatabaseManager().getApprovedDesigns()) {
            scores.merge(d.getDesignerUuid(), d.getNetRating(), Integer::sum);
            names.putIfAbsent(d.getDesignerUuid(), d.getDesignerName());
        }
        return scores.entrySet().stream()
                .sorted(Map.Entry.<UUID, Integer>comparingByValue().reversed())
                .limit(10)
                .map(e -> new DesignerEntry(names.getOrDefault(e.getKey(), "Unknown"), e.getValue()))
                .toList();
    }
}
