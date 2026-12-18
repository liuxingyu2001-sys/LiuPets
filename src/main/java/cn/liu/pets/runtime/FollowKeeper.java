package cn.liu.pets.runtime;

import cn.liu.pets.config.Definition;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

/**
 * Keeps a companion close to its owner with a small hysteresis band, faster
 * path recalculation while catching up, and a teleport fallback when truly stuck.
 */
final class FollowKeeper {
    private static final int THINK_INTERVAL = 5;
    private static final int PROGRESS_INTERVAL = 20;
    private static final int MAX_STALLED_CHECKS = 3;

    private long nextThink;
    private long nextProgressCheck;
    private double bestDistance = Double.MAX_VALUE;
    private boolean travelling;
    private int stalledChecks;

    void suspend() {
        travelling = false;
        bestDistance = Double.MAX_VALUE;
        stalledChecks = 0;
        nextThink = 0;
        nextProgressCheck = 0;
    }

    void stop(Mob mob) {
        if (mob.isValid()) mob.getPathfinder().stopPathfinding();
        suspend();
    }

    void tick(Mob mob, Player owner, Definition pet, long tick) {
        if (!mob.isValid() || !owner.isOnline()) return;
        Location destination = owner.getLocation();
        double distanceSquared = mob.getWorld() == owner.getWorld()
                ? mob.getLocation().distanceSquared(destination) : Double.MAX_VALUE;
        double teleportDistance = pet.teleport();
        if (distanceSquared > teleportDistance * teleportDistance) {
            catchUp(mob, owner);
            return;
        }

        double distance = Math.sqrt(distanceSquared);
        double stopDistance = Math.min(2.5, Math.max(1.25, pet.distance() * 0.5));
        double startDistance = Math.max(pet.distance(), stopDistance + 1.0);
        if (distance <= stopDistance) {
            if (travelling) stop(mob);
            return;
        }
        if (!travelling && distance <= startDistance) return;

        if (!travelling) {
            travelling = true;
            bestDistance = distance;
            stalledChecks = 0;
            nextProgressCheck = tick + PROGRESS_INTERVAL;
            nextThink = 0;
        }
        if (tick >= nextProgressCheck) {
            if (bestDistance - distance < 0.4) stalledChecks++;
            else stalledChecks = 0;
            bestDistance = distance;
            nextProgressCheck = tick + PROGRESS_INTERVAL;
            if (stalledChecks >= MAX_STALLED_CHECKS) {
                catchUp(mob, owner);
                return;
            }
        }
        if (tick >= nextThink) {
            double speed = distance > pet.distance() * 2 ? 1.55 : 1.25;
            mob.getPathfinder().moveTo(destination, speed);
            nextThink = tick + THINK_INTERVAL;
        }
    }

    private void catchUp(Mob mob, Player owner) {
        if (!mob.isValid()) return;
        Location from = mob.getLocation();
        if (mob.teleport(owner.getLocation())) {
            from.getWorld().spawnParticle(Particle.PORTAL, from.clone().add(0, 0.6, 0),
                    12, 0.3, 0.5, 0.3, 0.08);
            owner.playSound(owner.getLocation(), "entity.enderman.teleport", 0.35f, 1.5f);
        }
        suspend();
    }
}
