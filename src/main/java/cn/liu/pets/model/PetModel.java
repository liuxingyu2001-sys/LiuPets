package cn.liu.pets.model;

import org.bukkit.entity.Player;

/** Optional renderer. The base implementation has no model or seat. */
public interface PetModel {
    PetModel NONE = new PetModel() {};
    default boolean riding(Player player) { return false; }
    default boolean mount(Player player) { return false; }
    default boolean dismount(Player player) { return false; }
    default void close() {}
}
