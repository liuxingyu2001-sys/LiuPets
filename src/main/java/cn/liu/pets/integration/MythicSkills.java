package cn.liu.pets.integration;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.logging.Logger;

public final class MythicSkills {
    private final Plugin plugin;
    private final Logger logger;
    private Object helper;
    private Method cast;
    private boolean warned;

    public MythicSkills(Logger logger) {
        this.logger = logger;
        plugin = Bukkit.getPluginManager().getPlugin("MythicMobs");
        if (plugin == null || !plugin.isEnabled()) return;
        try {
            helper = plugin.getClass().getMethod("getAPIHelper").invoke(plugin);
            cast = helper.getClass().getMethod("castSkill", Entity.class, String.class);
        } catch (ReflectiveOperationException | LinkageError e) {
            logger.warning("MythicMobs 技能接口不可用 " + e);
        }
    }

    public boolean available() {
        if (cast != null && plugin.isEnabled()) return true;
        if (!warned) logger.warning("跳过 MM 技能，请启用 MythicMobs 后重载宠物");
        warned = true;
        return false;
    }

    public boolean invoke(Entity caster, String id) throws ReflectiveOperationException {
        return available() && Boolean.TRUE.equals(cast.invoke(helper, caster, id));
    }
}
