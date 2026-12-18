package cn.liu.pets;

import cn.liu.pets.api.LiuPetsAPI;
import cn.liu.pets.command.PetCommand;
import cn.liu.pets.integration.mythic.MythicPetBridge;
import cn.liu.pets.runtime.PetListener;
import cn.liu.pets.runtime.PetService;
import org.bukkit.Bukkit;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Plugin bootstrap. All configuration, runtime and UI work lives in focused
 * services under {@code cn.liu.pets.*}.
 */
public final class LiuPets extends JavaPlugin {
    private PetService service;

    @Override
    public void onEnable() {
        if (!getDataFolder().toPath().resolve("Pets").toFile().exists()) {
            saveResource("Pets/fox.yml", false);
        }
        service = new PetService(this);
        service.start();
        if (Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) {
            try {
                MythicPetBridge.register(this);
            } catch (RuntimeException | LinkageError e) {
                getLogger().warning("MythicMobs 宠物占位符/目标器注册失败: " + e);
            }
        }
        var executor = new PetCommand(service);
        var command = getCommand("liupets");
        if (command != null) {
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }
        Bukkit.getServicesManager().register(LiuPetsAPI.class, service, this, ServicePriority.Normal);
        Bukkit.getPluginManager().registerEvents(new PetListener(service), this);
        Bukkit.getPluginManager().registerEvents(service.menus(), this);
    }

    @Override
    public void onDisable() {
        if (service != null) {
            service.shutdown();
            service = null;
        }
        Bukkit.getServicesManager().unregisterAll(this);
    }
}
