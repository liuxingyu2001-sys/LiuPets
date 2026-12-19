package cn.liu.pets.config;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import java.io.File;
import java.util.*;

public record Definition(String id, String name, String permission, Class<? extends Mob> type, Role role,
                  String model, boolean mountable, String mountType, String mountPermission,
                  Material icon, String customIcon, Integer modelData, List<String> description,
                   String food, String skill, int level, double health, double speed, double distance,
                  double teleport, boolean invulnerable, boolean silent, Combat combat, Growth growth,
                  Map<String,SkillConfig> skills, Map<Integer,SkillConfig> timers) {
    public static Definition load(File file, YamlConfiguration y) {
        for (String section : List.of("Skills","Levels","Icon","Experience","mcMMO","Combat","Skills.Timer","Skills.Signals")) {
            if (y.contains(section) && !y.isConfigurationSection(section))
                throw new IllegalArgumentException(section + " 应为配置段，请检查缩进");
        }
        for (String field : List.of("Health","Speed","Distance","TeleportDistance","Experience.Kill","Experience.Feed","mcMMO.Level")) {
            if (y.contains(field) && !(y.get(field) instanceof Number))
                throw new IllegalArgumentException(field + " 应为数字，请移除引号");
        }
        for (String field : List.of("Experience.Kill","Experience.Feed","mcMMO.Level")) {
            if (y.contains(field) && !y.isInt(field)) throw new IllegalArgumentException(field + " 应为整数");
        }
        for (String field : List.of("Mountable","Invulnerable","Silent")) {
            if (y.contains(field) && !y.isBoolean(field)) throw new IllegalArgumentException(field + " 应为 true 或 false");
        }
        String id = y.getString("Id", file.getName().replaceFirst("[.]yml$", ""));
        if (id.isBlank() || id.matches(".*\\s.*")) throw new IllegalArgumentException("Id 不能为空或包含空格");
        if (y.contains("MythicMob")) throw new IllegalArgumentException("请先迁移旧宠物");
        var type = EntityType.valueOf(y.getString("Entity", "WOLF").toUpperCase(Locale.ROOT));
        if (!type.isSpawnable() || !Mob.class.isAssignableFrom(type.getEntityClass()))
            throw new IllegalArgumentException("不支持的实体 " + type);
        if (y.contains("Role") && !y.isString("Role"))
            throw new IllegalArgumentException("Role 应为 GUARD、HUNTER、RANGER、SUPPORT 或 MOUNT");
        Role role = Role.parse(y.getString("Role", "HUNTER"));
        Material icon = Material.matchMaterial(y.getString("Icon.Material", "BONE"));
        if (icon == null || !icon.isItem() || icon.isAir()) throw new IllegalArgumentException("无效图标");
        if (y.contains("Icon.CustomModelData") && !y.isInt("Icon.CustomModelData"))
            throw new IllegalArgumentException("Icon.CustomModelData 应为整数");
        if (y.contains("Icon.Description") && !y.isList("Icon.Description"))
            throw new IllegalArgumentException("Icon.Description 应为文本列表");
        var skills = new LinkedHashMap<String,SkillConfig>();
        var timers = new TreeMap<Integer,SkillConfig>();
        var section = y.getConfigurationSection("Skills");
        if (section != null) for (String key : section.getKeys(false)) {
            if (key.equals("Timer")) {
                var timerSection = section.getConfigurationSection(key);
                if (timerSection == null) throw new IllegalArgumentException("Skills.Timer 应为配置段，请检查缩进");
                for (String rawPeriod : timerSection.getKeys(false)) {
                    int period;
                    try {
                        period = Integer.parseInt(rawPeriod);
                    } catch (NumberFormatException ex) {
                        throw new IllegalArgumentException("无效的定时周期 Timer." + rawPeriod);
                    }
                    if (period < 1 || timers.containsKey(period))
                        throw new IllegalArgumentException("无效或重复的定时周期 Timer." + rawPeriod);
                    timers.put(period, readSkill(timerSection, rawPeriod, "Skills.Timer." + rawPeriod));
                }
            } else if (key.equals("Signals")) {
                var signalSection = section.getConfigurationSection(key);
                if (signalSection == null) throw new IllegalArgumentException("Skills.Signals 应为配置段，请检查缩进");
                for (String signal : signalSection.getKeys(false)) {
                    if (signal.isBlank()) throw new IllegalArgumentException("Skills.Signals 不能包含空名称");
                    skills.put("Signals." + signal, readSkill(signalSection, signal, "Skills.Signals." + signal));
                }
            } else if (Set.of("Spawn","Interact","Attack","RangedAttack","Damaged","Despawn","LevelUp").contains(key)) {
                skills.put(key, readSkill(section, key, "Skills." + key));
            } else throw new IllegalArgumentException("未知技能触发方式 " + key);
        }
        double health = y.getDouble("Health", 20), speed = y.getDouble("Speed", .3);
        double distance = y.getDouble("Distance", 5), teleport = y.getDouble("TeleportDistance", 24);
        if (!(health > 0 && health <= 1024 && speed > 0 && speed <= 2 && distance >= 1
                && teleport > distance && teleport <= 128)) throw new IllegalArgumentException("生命、移速或距离无效");
        int level = y.getInt("mcMMO.Level", 0);
        String skill = y.getString("mcMMO.Skill", "");
        if (level < 0 || (level > 0) == skill.isBlank()) throw new IllegalArgumentException("请同时配置 mcMMO.Skill 和正整数 Level");
        return new Definition(id, y.getString("Name", y.getString("Icon.Name", id)),
                y.getString("Permission", ""), type.getEntityClass().asSubclass(Mob.class), role,
                y.getString("Model", ""), y.getBoolean("Mountable"), y.getString("MountType", "walking"),
                y.getString("MountPermission", ""), icon, y.getString("Icon.CraftEngine", ""),
                y.isInt("Icon.CustomModelData") ? y.getInt("Icon.CustomModelData") : null,
                List.copyOf(y.getStringList("Icon.Description")), y.getString("Food", ""), skill, level, health, speed, distance, teleport,
                y.getBoolean("Invulnerable"), y.getBoolean("Silent", true), Combat.load(y), Growth.load(y,health), skills, timers);
    }

    public boolean allowed(Player player) {
        return permission.isBlank() || player.hasPermission(permission);
    }

    /** True when any configured trigger or timer invokes a MythicMobs skill. */
    public boolean usesMythic() {
        for (var skill : skills.values()) {
            for (var action : skill.actions()) if (usesMythicAction(action)) return true;
        }
        for (var skill : timers.values()) {
            for (var action : skill.actions()) if (usesMythicAction(action)) return true;
        }
        return false;
    }

    private static boolean usesMythicAction(String action) {
        if (action.equals("hearts") || action.startsWith("heal:")) return false;
        if (action.startsWith("random:")) {
            return Arrays.stream(action.substring(7).split(",")).map(String::trim)
                    .anyMatch(Definition::usesMythicAction);
        }
        return true;
    }

    private static SkillConfig readSkill(org.bukkit.configuration.ConfigurationSection parent, String key, String path) {
        if (!parent.isConfigurationSection(key))
            return new SkillConfig(readActions(parent.get(key), path), -1, "", 1);
        var section = parent.getConfigurationSection(key);
        for (String field : section.getKeys(false)) {
            if (!Set.of("Actions", "Cooldown", "Animation", "UnlockLevel").contains(field))
                throw new IllegalArgumentException(path + " 包含未知字段 " + field);
        }
        if (!section.contains("Actions")) throw new IllegalArgumentException(path + " 缺少 Actions");
        int cooldown = -1;
        if (section.contains("Cooldown")) {
            if (!section.isInt("Cooldown")) throw new IllegalArgumentException(path + ".Cooldown 应为非负整数 tick");
            cooldown = section.getInt("Cooldown");
            if (cooldown < 0) throw new IllegalArgumentException(path + ".Cooldown 应为非负整数 tick");
        }
        String animation = "";
        if (section.contains("Animation")) {
            if (!section.isString("Animation")) throw new IllegalArgumentException(path + ".Animation 应为非空文本");
            animation = section.getString("Animation", "").trim();
            if (animation.isEmpty()) throw new IllegalArgumentException(path + ".Animation 应为非空文本");
        }
        int unlockLevel = 1;
        if (section.contains("UnlockLevel")) {
            if (!section.isInt("UnlockLevel") || section.getInt("UnlockLevel") < 1)
                throw new IllegalArgumentException(path + ".UnlockLevel 应为不小于 1 的整数等级");
            unlockLevel = section.getInt("UnlockLevel");
        }
        return new SkillConfig(readActions(section.get("Actions"), path + ".Actions"), cooldown, animation, unlockLevel);
    }

    private static List<String> readActions(Object raw, String path) {
        if (raw == null) throw new IllegalArgumentException(path + " 需要填写技能名或技能列表");
        var entries = raw instanceof List<?> list ? list : List.of(raw);
        if (entries.isEmpty()) throw new IllegalArgumentException(path + " 需要填写技能名或技能列表");
        var actions = new ArrayList<String>(entries.size());
        for (Object entry : entries) {
            if (!(entry instanceof String action))
                throw new IllegalArgumentException(path + " 需要填写技能名或技能列表");
            if (action.isBlank() || action.equals("mm:") || !action.equals(action.strip()))
                throw new IllegalArgumentException(path + " 技能名为空或有多余空格");
            if (action.startsWith("heal:")) {
                try {
                    double amount = Double.parseDouble(action.substring(5));
                    if (!(amount > 0 && Double.isFinite(amount))) throw new NumberFormatException();
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException(path + " 治疗量必须为正数");
                }
            }
            actions.add(action);
        }
        return List.copyOf(actions);
    }
}
