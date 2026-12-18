package cn.liu.pets.runtime;

import cn.liu.pets.config.Definition;
import cn.liu.pets.integration.MythicSkills;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

/** Compiled once per definition and shared by its active companions. */
final class SkillPlan {
    @FunctionalInterface
    interface Action {
        void execute(Mob mob, Player owner, LivingEntity target) throws ReflectiveOperationException;
    }

    private record Timer(int period, List<Action> actions, int cooldown, int unlockLevel) {}

    private final Map<String,List<Action>> events = new HashMap<>();
    private final Map<String,Integer> cooldowns = new HashMap<>();
    private final Map<String,Integer> unlockLevels = new HashMap<>();
    private final List<Timer> timers = new ArrayList<>();
    private final Set<String> failures = new HashSet<>();
    private boolean cancelRequested;
    private final Logger log;
    private final MythicSkills mythic;
    private final String petId;

    SkillPlan(Definition pet, MythicSkills mythic, Logger log) {
        this.log = log;
        this.mythic = mythic;
        petId = pet.id();
        pet.skills().forEach((key, skill) -> {
            events.put(key, compile(skill.actions()));
            cooldowns.put(key, skill.hasExplicitCooldown() ? skill.cooldown() : (key.startsWith("Signals.") ? 20 : 0));
            unlockLevels.put(key, skill.unlockLevel());
        });
        pet.timers().forEach((period, skill) -> {
            var actions = compile(skill.actions());
            if (!actions.isEmpty()) timers.add(new Timer(period, actions,
                    skill.hasExplicitCooldown() ? skill.cooldown() : period, skill.unlockLevel()));
        });
    }

    static void hearts(Mob mob) {
        mob.getWorld().spawnParticle(Particle.HEART, mob.getEyeLocation(), 4, .25, .25, .25);
    }

    private List<Action> compile(List<String> names) {
        List<Action> actions = new ArrayList<>();
        for (String name : names) {
            if (name.equals("hearts")) actions.add((mob, owner, target) -> hearts(mob));
            else if (name.startsWith("heal:")) {
                double amount = Double.parseDouble(name.substring(5));
                actions.add((mob, owner, target) -> {
                    if (!owner.isDead()) owner.setHealth(Math.min(owner.getMaxHealth(), owner.getHealth() + amount));
                });
            } else if (name.startsWith("random:")) {
                var branches = Arrays.stream(name.substring(7).split(","))
                        .map(String::trim).filter(branch -> !branch.isEmpty())
                        .map(branch -> compile(List.of(branch))).filter(branch -> !branch.isEmpty()).toList();
                if (!branches.isEmpty()) {
                    actions.add((mob, owner, target) -> {
                        var branch = branches.get(ThreadLocalRandom.current().nextInt(branches.size()));
                        for (Action action : branch) action.execute(mob, owner, target);
                    });
                }
            } else if (mythic.available()) {
                String id = name.startsWith("mm:") ? name.substring(3) : name;
                actions.add((mob, owner, target) -> {
                    var result = mythic.cast(mob, id, target, owner);
                    if (result.cancelled()) cancelRequested = true;
                    if (!result.accepted() && failures.add(id))
                        log.warning(petId + " 未施放技能 " + id);
                });
            }
        }
        return List.copyOf(actions);
    }

    boolean enabled(String key) { return !events.getOrDefault(key,List.of()).isEmpty(); }
    int cooldown(String key) { return cooldowns.getOrDefault(key, 0); }
    int unlockLevel(String key) { return unlockLevels.getOrDefault(key, 1); }
    boolean unlocked(String key, int level) { return level >= unlockLevel(key); }
    boolean hasTimers() { return !timers.isEmpty(); }

    void tick(long age, Mob mob, Player owner, LivingEntity target, int level,
              Map<String,Long> timerCooldownUntil, long now) {
        for (var timer : timers) {
            if (level < timer.unlockLevel || age % timer.period != 0) continue;
            String key = timerCooldownKey(timer.period);
            if (timerCooldownUntil.getOrDefault(key, 0L) > now) continue;
            run(timer.actions, mob, owner, target);
            if (timer.cooldown > 0) timerCooldownUntil.put(key, now + timer.cooldown);
        }
    }

    static String timerCooldownKey(int period) {
        return "#timer:" + period;
    }

    void fire(String key, Mob mob, Player owner, LivingEntity target) {
        run(events.getOrDefault(key, List.of()), mob, owner, target);
    }

    boolean fireCancellable(String key, Mob mob, Player owner, LivingEntity target) {
        boolean previous = cancelRequested;
        cancelRequested = false;
        try {
            fire(key, mob, owner, target);
            return cancelRequested;
        } finally {
            cancelRequested = previous;
        }
    }

    private void run(List<Action> actions, Mob mob, Player owner, LivingEntity target) {
        for (Action action : actions) {
            if (!mob.isValid()) break;
            try {
                action.execute(mob, owner, target);
            } catch (RuntimeException | ReflectiveOperationException | LinkageError e) {
                if (failures.add(e.toString())) log.warning(petId + " 技能执行失败 " + e);
            }
        }
    }
}
