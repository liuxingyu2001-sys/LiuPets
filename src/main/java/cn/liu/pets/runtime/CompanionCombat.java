package cn.liu.pets.runtime;

import cn.liu.pets.config.Combat;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

/** Event-fed melee target controller for one active companion. */
final class CompanionCombat {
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
                || target.getLocation().distanceSquared(owner.getLocation()) > settings.range() * settings.range()) {
            stop(pet);
            return false;
        }
        if (pet.getLocation().distanceSquared(target.getLocation()) > REACH * REACH || !pet.hasLineOfSight(target)) {
            pet.getPathfinder().moveTo(target);
        } else {
            pet.getPathfinder().stopPathfinding();
            if (tick >= nextHit && target.getNoDamageTicks() <= target.getMaximumNoDamageTicks() / 2) {
                nextHit = tick + settings.cooldown();
                pet.swingMainHand();
                target.damage(settings.damage() * modifier, pet);
                expires = tick + 160;
            }
        }
        return true;
    }
}
