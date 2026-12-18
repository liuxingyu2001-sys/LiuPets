package cn.liu.pets;

import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;

record Growth(NamespacedKey key, List<Stage> stages, int killXp, int feedXp) {
    record Stage(String name, int threshold, double health, double regeneration, int respawnSeconds) {}

    static Growth load(ConfigurationSection config, String id, double health) {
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
            if (xp < 0 || ordered.containsKey(xp) || !(hp > 0 && hp <= 1024 && regen >= 0 && regen <= hp) || seconds < 0)
                throw new IllegalArgumentException("等级配置错误或经验门槛重复 " + name);
            ordered.put(xp, new Stage(level.getString("Name", name), xp, hp, regen, seconds));
        }
        if (ordered.isEmpty()) ordered.put(0, new Stage("初识", 0, health, 0, 0));
        if (ordered.firstKey() != 0) throw new IllegalArgumentException("首个等级经验必须为 0");
        int kill = config.getInt("Experience.Kill", 10);
        int feed = config.getInt("Experience.Feed", 5);
        if (kill < 0 || feed < 0) throw new IllegalArgumentException("经验奖励不能为负数");
        var key = new NamespacedKey("liupets", "xp_" + UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8)));
        return new Growth(key, List.copyOf(ordered.values()), kill, feed);
    }

    LiuPetsAPI.Progress read(Player player) {
        int xp = player.getPersistentDataContainer().getOrDefault(key, PersistentDataType.INTEGER, 0);
        int i = 0;
        while (i + 1 < stages.size() && stages.get(i+1).threshold() <= xp) i++;
        var stage = stages.get(i);
        int next = i + 1 < stages.size() ? stages.get(i+1).threshold() : -1;
        return new LiuPetsAPI.Progress(i+1, stage.name(), xp, stage.threshold(), next, stage.health());
    }

    void grant(Player player, int xp, int amount) {
        int result = (int) Math.min((long) xp + amount, stages.getLast().threshold());
        if (result > xp) player.getPersistentDataContainer().set(key, PersistentDataType.INTEGER, result);
    }
}
