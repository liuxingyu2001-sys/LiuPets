package cn.liu.pets.integration;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import java.lang.reflect.Method;
import java.util.logging.Logger;

public final class LevelGate {
    private final Logger log;
    private Method level;
    private boolean warned;

    public LevelGate(Logger log) {
        this.log = log;
        var plugin = Bukkit.getPluginManager().getPlugin("mcMMO");
        if (plugin == null || !plugin.isEnabled()) return;
        try {
            level = plugin.getClass().getClassLoader().loadClass("com.gmail.nossr50.api.ExperienceAPI")
                    .getMethod("getLevel", Player.class, String.class);
        } catch (ReflectiveOperationException | LinkageError ex) {
            log.warning("无法加载 mcMMO 等级接口 " + ex);
        }
    }

    public boolean allows(Player player, String skill, int required) {
        return required == 0 || current(player, skill) >= required;
    }

    public int current(Player player, String skill) {
        if (level == null) return -1;
        try {
            return (int) level.invoke(null, player, skill);
        } catch (ReflectiveOperationException | LinkageError ex) {
            if (!warned) log.warning("无法读取 mcMMO 等级 " + skill + " " + ex);
            warned = true;
            return -1;
        }
    }
}
