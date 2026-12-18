package cn.liu.pets.runtime;

import cn.liu.pets.api.LiuPetsAPI.Progress;
import cn.liu.pets.config.Definition;
import cn.liu.pets.model.PetModel;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;

/** Mutable state for one player's currently summoned companion. */
final class Companion {
    private final PetService service;
    final Player owner;
    final Definition pet;
    final cn.liu.pets.api.LiuPetsAPI.PetInfo info;
    Progress progress;
    final Mob mob;
    final long start;
    PetModel model = PetModel.NONE;
    String modelId = "";
    String name;
    boolean following = true;
    long nextRecall;
    long nextInteract;
    SkillPlan plan;
    boolean casting;
    boolean mythicAttached;
    LivingEntity mythicTarget;
    private final Map<String,Long> cooldownUntil = new HashMap<>();
    final CompanionCombat fight = new CompanionCombat();
    final FollowKeeper follow = new FollowKeeper();

    Companion(PetService service, Player owner, Definition pet, Mob mob) {
        this.service = service;
        this.owner = owner;
        this.pet = pet;
        this.mob = mob;
        this.start = service.tick;
        plan = service.plans.get(pet.id());
        name = service.displayName(owner, pet.id());
        info = PetService.info(pet);
        progress = service.data.progress(owner, pet);
    }

    boolean riding() {
        return pet.mountable() && model.riding(owner);
    }

    long cooldownRemaining(String key) {
        return Math.max(0L, cooldownUntil.getOrDefault(key, 0L) - service.tick);
    }

    double effectiveDamage() {
        return pet.combat().damage()
                * pet.growth().stages().get(progress.level() - 1).damageMultiplier();
    }

    boolean fire(String key) {
        if (casting || !plan.enabled(key) || !plan.unlocked(key, progress.level()) || cooldownRemaining(key) > 0)
            return false;
        int cooldown = plan.cooldown(key);
        if (cooldown > 0) cooldownUntil.put(key, service.tick + cooldown);
        casting = true;
        try {
            plan.fire(key, mob, owner, fight.target());
        } finally {
            casting = false;
        }
        return true;
    }

    /** Fires the Damaged trigger and reports whether a skill requested cancellation of that event. */
    boolean fireDamaged() {
        if (casting || !plan.enabled("Damaged") || cooldownRemaining("Damaged") > 0) return false;
        if (!plan.unlocked("Damaged", progress.level())) return false;
        int cooldown = plan.cooldown("Damaged");
        if (cooldown > 0) cooldownUntil.put("Damaged", service.tick + cooldown);
        casting = true;
        try {
            return plan.fireCancellable("Damaged", mob, owner, fight.target());
        } finally {
            casting = false;
        }
    }

    void update() {
        long tick = service.tick;
        if (!mob.isValid() || !owner.isOnline() || (tick % 20 == 0 && !service.available(owner, pet.id()))) {
            service.remove(owner, "UNAVAILABLE");
            return;
        }
        if (service.placeholders != null && tick % 10 == 0) service.placeholders.publish(service.snapshot(this));
        if (owner.isDead()) {
            fight.stop(mob);
            follow.stop(mob);
            return;
        }
        if (tick % 20 == 0 && !pet.mountPermission().isBlank()
                && !owner.hasPermission(pet.mountPermission()) && riding()) model.dismount(owner);
        if ((tick - start) % 20 == 0) {
            double regen = pet.growth().stages().get(progress.level() - 1).regeneration();
            if (regen > 0 && mob.getHealth() < mob.getMaxHealth())
                mob.setHealth(Math.min(mob.getMaxHealth(), mob.getHealth() + regen));
        }
        boolean fighting = false;
        if (!following || riding() || !pet.combat().enabled()) fight.stop(mob);
        else fighting = fight.advance(this, tick);
        if (following && !riding() && !fighting) follow.tick(mob, owner, pet, tick);
        else follow.suspend();
        if (mythicAttached) service.syncMythicTarget(this);
        if (plan.hasTimers() && !casting) {
            casting = true;
            try {
                plan.tick(tick - start, mob, owner, fight.target(), progress.level(), cooldownUntil, tick);
            } finally {
                casting = false;
            }
        }
    }
}
