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
                  double teleport, boolean invulnerable, Combat combat, Growth growth,
                  Map<String,List<String>> skills, Map<Integer,List<String>> timers) {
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
        for (String field : List.of("Mountable","Invulnerable")) {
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
        var skills = new LinkedHashMap<String,List<String>>();
        var timers = new TreeMap<Integer,List<String>>();
        var section = y.getConfigurationSection("Skills");
        if (section != null) for (String key : section.getKeys(true)) {
            if (section.isConfigurationSection(key)) continue;
            var actions = section.isList(key) ? section.getStringList(key) : List.of(section.getString(key, ""));
            if (actions.isEmpty() || (section.isList(key) && section.getList(key).size() != actions.size()))
                throw new IllegalArgumentException("Skills." + key + " 需要填写技能名或技能列表");
            for (String action : actions) {
                if (action.isBlank() || action.equals("mm:") || !action.equals(action.strip()))
                    throw new IllegalArgumentException("Skills." + key + " 技能名为空或有多余空格");
                if (action.startsWith("heal:")) {
                    try {
                        double amount = Double.parseDouble(action.substring(5));
                        if (!(amount > 0 && Double.isFinite(amount))) throw new NumberFormatException();
                    } catch (NumberFormatException ex) {
                        throw new IllegalArgumentException("Skills." + key + " 治疗量必须为正数");
                    }
                }
            }
            if (key.startsWith("Timer.")) {
                int period = Integer.parseInt(key.substring(6));
                if (period < 1 || timers.containsKey(period)) throw new IllegalArgumentException("无效或重复的定时周期 " + key);
                timers.put(period, actions);
            } else if (Set.of("Spawn","Interact","Attack","Damaged","Despawn","LevelUp").contains(key)
                    || key.startsWith("Signals.")) skills.put(key, actions);
            else throw new IllegalArgumentException("未知技能触发方式 " + key);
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
                y.getBoolean("Invulnerable"), Combat.load(y), Growth.load(y,health), skills, timers);
    }

    public boolean allowed(Player player) {
        return permission.isBlank() || player.hasPermission(permission);
    }
}
