package cn.liu.pets.config;

import org.bukkit.configuration.ConfigurationSection;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** No world scans. Only recent, successful combat events can supply a target. */
public record Combat(boolean enabled, boolean defend, double damage, double range, int cooldown, Pvp pvp,
                     double preferredDistance) {
    public enum Pvp { OFF, DEFEND, ASSIST }

    /** Combat is opt-out so a newly installed companion immediately assists its owner. */
    public static final Combat DEFAULTS = new Combat(true, true, 2, 12, 30, Pvp.ASSIST, 6);

    public Combat(boolean enabled, boolean defend, double damage, double range, int cooldown) {
        this(enabled, defend, damage, range, cooldown, Pvp.ASSIST, 6);
    }

    public Combat(boolean enabled, boolean defend, double damage, double range, int cooldown, Pvp pvp) {
        this(enabled, defend, damage, range, cooldown, pvp, 6);
    }

    public static Combat load(ConfigurationSection y) {
        if (!y.contains("Combat")) return DEFAULTS;
        if (!y.isConfigurationSection("Combat"))
            throw new IllegalArgumentException("Combat 应为配置段，请检查缩进");
        var section = y.getConfigurationSection("Combat");
        Set<String> fields = Set.of("Enabled", "Defend", "Damage", "Range", "Cooldown", "Pvp", "PreferredDistance");
        for (String field : section.getKeys(false)) {
            if (!fields.contains(field))
                throw new IllegalArgumentException("未知 Combat 字段 " + field);
            if (section.isConfigurationSection(field))
                throw new IllegalArgumentException("Combat." + field + " 应为单个值");
        }
        for (String field : List.of("Enabled", "Defend")) {
            if (section.contains(field) && !section.isBoolean(field))
                throw new IllegalArgumentException("Combat." + field + " 应为 true 或 false");
        }
        for (String field : List.of("Damage", "Range", "Cooldown", "PreferredDistance")) {
            if (section.contains(field) && !(section.get(field) instanceof Number))
                throw new IllegalArgumentException("Combat." + field + " 应为数字，请移除引号");
        }
        if (section.contains("Cooldown") && !section.isInt("Cooldown"))
            throw new IllegalArgumentException("Combat.Cooldown 应为整数 tick");
        double damage = section.getDouble("Damage", 2);
        double range = section.getDouble("Range", 12);
        int cooldown = section.getInt("Cooldown", 30);
        double preferred = section.getDouble("PreferredDistance", 6);
        if (!(damage > 0 && damage <= 1024 && range >= 2 && range <= 48 && cooldown >= 5
                && preferred >= 2 && preferred <= 32))
            throw new IllegalArgumentException("Combat 伤害须在 (0,1024]，距离在 2 至 48/32，冷却至少 5 tick");
        Pvp pvp;
        try {
            Object raw = section.get("Pvp", "ASSIST");
            // SnakeYAML 1.1 reads unquoted OFF as boolean false; accept that spelling too.
            if (raw instanceof Boolean value) pvp = value ? null : Pvp.OFF;
            else pvp = Pvp.valueOf(raw.toString().trim().toUpperCase(Locale.ROOT));
            if (pvp == null) throw new IllegalArgumentException("Pvp true 无意义");
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Combat.Pvp 只能是 OFF、DEFEND 或 ASSIST");
        }
        return new Combat(section.getBoolean("Enabled", true), section.getBoolean("Defend", true),
                damage, range, cooldown, pvp, preferred);
    }
}
