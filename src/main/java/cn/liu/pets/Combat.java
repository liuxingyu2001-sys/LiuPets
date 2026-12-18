package cn.liu.pets;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.*;

/** No world scans. Only recent, successful combat events can supply a target. */
record Combat(boolean enabled, boolean defend, double damage, double range, int cooldown) {
    static Combat load(ConfigurationSection y) {
        double damage = y.getDouble("Combat.Damage", 2);
        double range = y.getDouble("Combat.Range", 12);
        int cooldown = y.getInt("Combat.Cooldown", 30);
        if (!(damage > 0 && damage <= 1024 && range >= 2 && range <= 48 && cooldown >= 5))
            throw new IllegalArgumentException("Combat 伤害须在 (0,1024]，距离在 2 至 48，冷却至少 5 tick");
        return new Combat(y.getBoolean("Combat.Enabled"), y.getBoolean("Combat.Defend", true),
                damage, range, cooldown);
    }

    static final class Fight {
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
            if (pet.getLocation().distanceSquared(target.getLocation()) > 2.5 * 2.5 || !pet.hasLineOfSight(target)) {
                pet.getPathfinder().moveTo(target);
            } else {
                pet.getPathfinder().stopPathfinding();
                if (tick >= nextHit && target.getNoDamageTicks() <= target.getMaximumNoDamageTicks() / 2) {
                    nextHit = tick + settings.cooldown;
                    pet.swingMainHand();
                    target.damage(settings.damage * modifier, pet);
                }
            }
            return true;
        }
    }
}
