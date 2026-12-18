package cn.liu.pets.integration;

import cn.liu.pets.api.LiuPetsAPI;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class PetPlaceholders extends PlaceholderExpansion {
    private final Map<UUID, LiuPetsAPI.ActivePet> snapshots = new ConcurrentHashMap<>();

    public PetPlaceholders() {}
    public void publish(LiuPetsAPI.ActivePet pet) { snapshots.put(pet.owner(), pet); }
    public void forget(UUID id) { snapshots.remove(id); }
    public String getIdentifier() { return "liupets"; }
    public String getAuthor() { return "LiuPets"; }
    public String getVersion() { return "1.0"; }
    public boolean persist() { return true; }

    @Override public String onRequest(OfflinePlayer player, String key) {
        var state = player == null ? null : snapshots.get(player.getUniqueId());
        return switch (key.toLowerCase(Locale.ROOT)) {
            case "active" -> String.valueOf(state != null);
            case "riding" -> String.valueOf(state != null && state.riding());
            case "following" -> String.valueOf(state != null && state.following());
            case "fighting" -> String.valueOf(state != null && state.fighting());
            case "id" -> state == null ? "" : state.pet().id();
            case "name" -> state == null ? "" : state.displayName();
            case "model" -> state == null ? "" : state.pet().model();
            case "health" -> state == null ? "0" : String.valueOf(Math.ceil(state.health()));
            case "max_health" -> state == null ? "0" : String.valueOf(state.progress().maxHealth());
            case "level" -> state == null ? "0" : String.valueOf(state.progress().level());
            case "rank" -> state == null ? "" : state.progress().name();
            case "xp" -> state == null ? "0" : String.valueOf(state.progress().experience());
            case "bond" -> state == null ? "0" : String.valueOf(state.bond());
            default -> null;
        };
    }
}
