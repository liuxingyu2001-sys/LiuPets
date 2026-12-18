package cn.liu.pets.api;

import org.bukkit.entity.Player;
import java.util.*;

/** Obtain through Bukkit ServicesManager. Calls require the server thread. */
public interface LiuPetsAPI {
    record PetInfo(String id, String name, String model, boolean mountable, double maxHealth, List<String> signals) {}
    /** nextThreshold is -1 at the final stage. */
    record Progress(int level, String name, int experience, int threshold, int nextThreshold, double maxHealth) {}
    Optional<Progress> progress(Player player, String id);
    boolean grantExperience(Player player, String id, int amount);
    record ActivePet(UUID owner, UUID entity, PetInfo pet, double health, int bond, Progress progress, String displayName, boolean following, boolean riding, boolean fighting) {}

    List<PetInfo> catalog();
    Optional<ActivePet> active(UUID owner);
    Optional<ActivePet> fromEntity(UUID entity);
    /** Current Combat.Damage of the active companion entity, or 0 when it is not a companion. */
    double combatDamage(UUID entity);
    /** Current stage model id of the active companion, or an empty string for vanilla appearance. */
    String currentModel(UUID entity);
    /** Explicit grant stored in player data, independent of permission providers. */
    boolean granted(Player player, String id);
    /** Public access, permission or explicit grant. Does not check skill requirements. */
    boolean owned(Player player, String id);
    /** Returns true only for a newly recorded grant. */
    boolean unlock(Player player, String id);
    /** Removes only the recorded grant. */
    boolean lock(Player player, String id);
    boolean available(Player player, String id);
    boolean spawn(Player player, String id);
    boolean revoke(Player player);
    String displayName(Player player, String id);
    /** Pass an empty string to reset the name. */
    boolean rename(Player player, String id, String name);
    boolean follow(Player player, boolean enabled);
    /** Teleport the companion to its owner and resume following. */
    boolean recall(Player player);
    boolean mount(Player player);
    boolean dismount(Player player);
    boolean cast(Player player, String signal);
    /** Feeds the active companion using a matching food stack from the player's inventory. */
    boolean feed(Player player);
    int affinity(Player player, String id);
    boolean setAffinity(Player player, String id, int value);
    boolean favorite(Player player, String id);
    boolean setFavorite(Player player, String id, boolean enabled);
    void openMenu(Player player);
    /** Opens the catalog details for a configured pet, including a locked preview. */
    boolean openDetails(Player player, String id);
}
