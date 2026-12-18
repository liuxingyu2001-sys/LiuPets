package cn.liu.pets.runtime;

import cn.liu.pets.config.Combat;
import org.bukkit.GameMode;
import org.bukkit.entity.Enemy;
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

    /** Hostile mobs always qualify; players only while PvP is enabled in the current world. */
    static boolean eligibleTarget(LivingEntity target, Player owner, Combat settings) {
        if (target == owner || !target.isValid() || target.isDead() || target.isInvulnerable()
                || target.getWorld() != owner.getWorld()) return false;
        if (target instanceof Enemy) return true;
        if (!(target instanceof Player player)) return false;
        return settings.pvp() != Combat.Pvp.OFF && owner.getWorld().getPVP()
                && player.getGameMode() != GameMode.CREATIVE
                && player.getGameMode() != GameMode.SPECTATOR;
    }

    void stop(Mob mob) {
        if (target == null) return;
        target = null;
        if (mob.isValid()) mob.getPathfinder().stopPathfinding();
    }

    boolean advance(Mob pet, Player owner, Combat settings, double modifier, long tick) {
        if (target == null) return false;
        if (!eligibleTarget(target, owner, settings) || tick >= expires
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
