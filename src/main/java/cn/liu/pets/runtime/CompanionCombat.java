package cn.liu.pets.runtime;

import cn.liu.pets.config.Combat;
import cn.liu.pets.config.Role;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** Event-fed target controller for one active companion, driven by its configured Role. */
final class CompanionCombat {
    private static final double REACH = 2.5;
    static final double GUARD_RANGE = 6.0;

    private LivingEntity target;
    private long expires;
    private long nextHit;

    void focus(LivingEntity enemy, long tick) {
        target = enemy;
        expires = tick + 160;
    }

    boolean engaged() { return target != null; }
    LivingEntity target() { return target; }

    /** Hostile mobs always qualify; players only while PvP is enabled and the pet policy is not OFF. */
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

    boolean advance(Companion companion, long tick) {
        if (target == null) return false;
        Mob pet = companion.mob;
        Player owner = companion.owner;
        Combat settings = companion.pet.combat();
        if (!eligibleTarget(target, owner, settings) || tick >= expires
                || target.getWorld() != owner.getWorld() || pet.getWorld() != owner.getWorld()
                || target.getLocation().distanceSquared(owner.getLocation()) > settings.range() * settings.range()) {
            stop(pet);
            return false;
        }
        if (companion.pet.role() == Role.GUARD
                && target.getLocation().distanceSquared(owner.getLocation()) > GUARD_RANGE * GUARD_RANGE) {
            stop(pet);
            return false;
        }
        if (companion.pet.role() == Role.RANGER) return advanceRanger(companion, tick);
        return advanceMelee(companion, tick);
    }

    private boolean advanceMelee(Companion companion, long tick) {
        Mob pet = companion.mob;
        Combat settings = companion.pet.combat();
        if (pet.getLocation().distanceSquared(target.getLocation()) > REACH * REACH || !pet.hasLineOfSight(target)) {
            pet.getPathfinder().moveTo(target);
        } else {
            pet.getPathfinder().stopPathfinding();
            if (tick >= nextHit && target.getNoDamageTicks() <= target.getMaximumNoDamageTicks() / 2) {
                nextHit = tick + settings.cooldown();
                pet.swingMainHand();
                target.damage(companion.effectiveDamage(), pet);
                expires = tick + 160;
            }
        }
        return true;
    }

    private boolean advanceRanger(Companion companion, long tick) {
        Mob pet = companion.mob;
        Player owner = companion.owner;
        Combat settings = companion.pet.combat();
        double distanceSquared = pet.getLocation().distanceSquared(target.getLocation());
        double wanted = settings.preferredDistance();
        double nearest = Math.max(2.0, wanted - 1.25);
        double farthest = wanted + 1.0;

        if (distanceSquared > farthest * farthest || !pet.hasLineOfSight(target)) {
            pet.getPathfinder().moveTo(target);
        } else if (distanceSquared < nearest * nearest) {
            Vector away = pet.getLocation().toVector().subtract(target.getLocation().toVector());
            away.setY(0);
            if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
            Location retreat = pet.getLocation().clone().add(away.normalize().multiply(2.5));
            if (retreat.distanceSquared(owner.getLocation()) <= settings.range() * settings.range()) {
                pet.getPathfinder().moveTo(retreat);
            } else {
                pet.getPathfinder().stopPathfinding();
            }
        } else {
            pet.getPathfinder().stopPathfinding();
        }

        if (tick >= nextHit && target.getNoDamageTicks() <= target.getMaximumNoDamageTicks() / 2) {
            if (companion.plan.enabled("RangedAttack")) {
                if (companion.fire("RangedAttack")) {
                    nextHit = tick + settings.cooldown();
                    expires = tick + 160;
                } else {
                    nextHit = tick + 5;
                }
            } else {
                pet.swingMainHand();
                target.damage(companion.effectiveDamage(), pet);
                nextHit = tick + settings.cooldown();
                expires = tick + 160;
            }
        }
        return true;
    }
}
