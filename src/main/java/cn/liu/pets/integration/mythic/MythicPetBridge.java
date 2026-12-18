package cn.liu.pets.integration.mythic;

import io.lumine.mythic.core.skills.CustomComponentRegistry;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** Registers LiuPets' MythicMobs placeholders and targeters while keeping MythicMobs optional. */
public final class MythicPetBridge {
    private static CustomComponentRegistry registry;

    private MythicPetBridge() {}

    public static synchronized void register(JavaPlugin plugin) {
        if (registry != null) return;
        var next = new CustomComponentRegistry(plugin, List.of());
        next.registerCustomComponent(CustomComponentRegistry.MythicComponentType.PLACEHOLDER,
                "cn.liu.pets.integration.mythic.placeholders");
        next.registerCustomComponent(CustomComponentRegistry.MythicComponentType.TARGETER,
                "cn.liu.pets.integration.mythic.targeters");
        registry = next;
    }
}
