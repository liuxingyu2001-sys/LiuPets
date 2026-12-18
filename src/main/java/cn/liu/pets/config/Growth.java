package cn.liu.pets.config;

import org.bukkit.configuration.ConfigurationSection;

import java.util.List;
import java.util.LinkedHashSet;
import java.util.TreeMap;

/** Immutable level thresholds and rewards; player data is handled by the storage layer. */
public record Growth(List<Stage> stages, int killXp, int feedXp) {
    public record Stage(String name, int threshold, double health, double regeneration, int respawnSeconds,
                        double damageMultiplier, String model) {}

    public static Growth load(ConfigurationSection config, double health) {
        var ordered = new TreeMap<Integer, Stage>();
        var levels = config.getConfigurationSection("Levels");
        if (levels != null) for (String name : levels.getKeys(false)) {
            var level = levels.getConfigurationSection(name);
            if (level == null || !level.isInt("ExperienceThreshold"))
                throw new IllegalArgumentException("等级缺少整数经验门槛 " + name);
            int xp = level.getInt("ExperienceThreshold");
            double hp = level.getDouble("MaxHealth", health);
            double regen = level.getDouble("Regeneration", 0);
            int seconds = level.getInt("Cooldowns.Respawn", 0);
            double damageMultiplier = level.getDouble("DamageMultiplier", 1.0);
            String model = "";
            if (level.contains("Model")) {
                if (!level.isString("Model") || level.getString("Model", "").isBlank())
                    throw new IllegalArgumentException("等级配置错误: " + name + ".Model 应为非空文本");
                model = level.getString("Model", "").trim();
            }
            if (xp < 0 || ordered.containsKey(xp) || !(hp > 0 && hp <= 1024 && regen >= 0 && regen <= hp)
                    || seconds < 0 || !(damageMultiplier >= 0.1 && damageMultiplier <= 100))
                throw new IllegalArgumentException("等级配置错误或经验门槛重复 " + name);
            ordered.put(xp, new Stage(level.getString("Name", name), xp, hp, regen, seconds, damageMultiplier, model));
        }
        if (ordered.isEmpty()) ordered.put(0, new Stage("初识", 0, health, 0, 0, 1.0, ""));
        if (ordered.firstKey() != 0) throw new IllegalArgumentException("首个等级经验必须为 0");
        int kill = config.getInt("Experience.Kill", 10);
        int feed = config.getInt("Experience.Feed", 5);
        if (kill < 0 || feed < 0) throw new IllegalArgumentException("经验奖励不能为负数");
        return new Growth(List.copyOf(ordered.values()), kill, feed);
    }

    /** Model for a stage, inheriting the last configured stage model and then the pet's base Model. */
    public String modelAt(int level, String baseModel) {
        String model = baseModel == null ? "" : baseModel;
        for (int i = 0; i < stages.size() && i < Math.max(0, level); i++) {
            if (!stages.get(i).model().isBlank()) model = stages.get(i).model();
        }
        return model;
    }

    /** Distinct appearance variants unlocked up to a level, starting with the base appearance. */
    public List<String> unlockedModels(int level, String baseModel) {
        var models = new LinkedHashSet<String>();
        models.add(baseModel == null ? "" : baseModel);
        for (int i = 0; i < stages.size() && i < Math.max(0, level); i++) {
            if (!stages.get(i).model().isBlank()) models.add(stages.get(i).model());
        }
        return List.copyOf(models);
    }
}
