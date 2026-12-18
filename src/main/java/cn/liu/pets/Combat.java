package cn.liu.pets;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Set;

/** No world scans. Only recent, successful combat events can supply a target. */
record Combat(boolean enabled, boolean defend, double damage, double range, int cooldown) {
    /** Combat is opt-out so a newly installed companion immediately assists its owner. */
    static final Combat DEFAULTS = new Combat(true, true, 2, 12, 30);

    static Combat load(ConfigurationSection y) {
        if (!y.contains("Combat")) return DEFAULTS;
        if (!y.isConfigurationSection("Combat"))
            throw new IllegalArgumentException("Combat 应为配置段，请检查缩进");
        var section = y.getConfigurationSection("Combat");
        Set<String> fields = Set.of("Enabled", "Defend", "Damage", "Range", "Cooldown");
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
        for (String field : List.of("Damage", "Range", "Cooldown")) {
            if (section.contains(field) && !(section.get(field) instanceof Number))
                throw new IllegalArgumentException("Combat." + field + " 应为数字，请移除引号");
        }
        if (section.contains("Cooldown") && !section.isInt("Cooldown"))
            throw new IllegalArgumentException("Combat.Cooldown 应为整数 tick");
        double damage = section.getDouble("Damage", 2);
        double range = section.getDouble("Range", 12);
        int cooldown = section.getInt("Cooldown", 30);
        if (!(damage > 0 && damage <= 1024 && range >= 2 && range <= 48 && cooldown >= 5))
            throw new IllegalArgumentException("Combat 伤害须在 (0,1024]，距离在 2 至 48，冷却至少 5 tick");
        return new Combat(section.getBoolean("Enabled", true), section.getBoolean("Defend", true),
                damage, range, cooldown);
    }

    static final class Fight {
        private static final double REACH = 2.5;
        private LivingEntity target;
        private long expires;
        private long nextHit;

        void focus(LivingEntity enemy, long tick) {
            target = enemy;
            expires = tick + 160;
        }

        boolean engaged() { return target != null; }

        void stop(Mob mob) {
            if (target == null) return;
            target = null;
            if (mob.isValid()) mob.getPathfinder().stopPathfinding();
        }

        boolean advance(Mob pet, Player owner, Combat settings, double modifier, long tick) {
            if (target == null) return false;
            if (!target.isValid() || target.isDead() || target.isInvulnerable() || tick >= expires
                    || target.getWorld() != owner.getWorld() || pet.getWorld() != owner.getWorld()
                    || target.getLocation().distanceSquared(owner.getLocation()) > settings.range * settings.range) {
                stop(pet);
                return false;
            }
            if (pet.getLocation().distanceSquared(target.getLocation()) > REACH * REACH || !pet.hasLineOfSight(target)) {
                pet.getPathfinder().moveTo(target);
            } else {
                pet.getPathfinder().stopPathfinding();
                if (tick >= nextHit && target.getNoDamageTicks() <= target.getMaximumNoDamageTicks() / 2) {
                    nextHit = tick + settings.cooldown;
                    pet.swingMainHand();
                    target.damage(settings.damage * modifier, pet);
                    expires = tick + 160;
                }
            }
            return true;
        }
    }
}
