package cn.liu.pets.integration;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

public final class LevelGate {
    private static final Map<String,String> SKILL_NAMES = Map.ofEntries(
            Map.entry("ACROBATICS", "杂技"), Map.entry("ALCHEMY", "炼金"),
            Map.entry("ARCHERY", "箭术"), Map.entry("AXES", "斧技"),
            Map.entry("CROSSBOWS", "弩术"), Map.entry("EXCAVATION", "挖掘"),
            Map.entry("FISHING", "钓鱼"), Map.entry("HERBALISM", "草药学"),
            Map.entry("MACES", "重锤"), Map.entry("MINING", "采矿"),
            Map.entry("REPAIR", "修理"), Map.entry("SALVAGE", "分解"),
            Map.entry("SMELTING", "冶炼"), Map.entry("SWORDS", "剑术"),
            Map.entry("TAMING", "驯兽"), Map.entry("UNARMED", "格斗"),
            Map.entry("WOODCUTTING", "砍树")
    );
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

    /** Chinese label for a configured mcMMO skill; unknown custom names stay unchanged. */
    public static String skillName(String skill) {
        return SKILL_NAMES.getOrDefault(skill.toUpperCase(Locale.ROOT), skill);
    }
}
