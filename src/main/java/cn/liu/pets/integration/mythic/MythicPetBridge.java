package cn.liu.pets.integration.mythic;

import io.lumine.mythic.api.skills.SkillMetadata;
import io.lumine.mythic.api.skills.IParentSkill;
import io.lumine.mythic.bukkit.BukkitAdapter;
import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.api.mobs.entities.MythicEntityType;
import io.lumine.mythic.core.skills.CustomComponentRegistry;
import io.lumine.mythic.core.mobs.ActiveMob;
import io.lumine.mythic.core.mobs.DespawnMode;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;

/** Registers LiuPets' MythicMobs placeholders and targeters while keeping MythicMobs optional. */
public final class MythicPetBridge {
    private static CustomComponentRegistry registry;

    private MythicPetBridge() {}

    public static synchronized void register(JavaPlugin plugin) {
        if (registry != null) return;
        var next = new CustomComponentRegistry(plugin, List.of());
        next.registerCustomComponent(CustomComponentRegistry.MythicComponentType.PLACEHOLDER,
                "cn.liu.pets.integration.mythic.placeholders");
        next.registerCustomComponent(CustomComponentRegistry.MythicComponentType.TARGETER,
                "cn.liu.pets.integration.mythic.targeters");
        registry = next;
    }

    /** Registers an existing companion entity as a lightweight MythicMobs ActiveMob. */
    public static boolean attach(Entity entity, UUID owner) {
        var manager = MythicBukkit.inst().getMobManager();
        var abstractEntity = BukkitAdapter.adapt(entity);
        if (manager.isActiveMob(abstractEntity)) return true;
        MythicEntityType type;
        try {
            type = MythicEntityType.valueOf(entity.getType().name());
        } catch (IllegalArgumentException e) {
            return false;
        }
        var vanilla = manager.getVanillaType(type);
        if (vanilla.isEmpty()) vanilla = manager.getVanillaType(MythicEntityType.CAVE_SPIDER);
        if (vanilla.isEmpty()) vanilla = manager.getVanillaTypes().stream().findFirst();
        if (vanilla.isEmpty()) return false;
        var active = new ActiveMob(abstractEntity, vanilla.get(), 1.0);
        active.setDespawnMode(DespawnMode.NEVER);
        if (owner != null) active.setOwnerUUID(owner);
        manager.registerActiveMob(active);
        return true;
    }

    public static void setCombatTarget(Entity caster, Entity target) {
        var active = MythicBukkit.inst().getMobManager().getActiveMob(caster.getUniqueId()).orElse(null);
        if (active == null) return;
        if (target == null) {
            active.resetTarget();
            active.voidTargetChange();
        } else {
            active.setTarget(BukkitAdapter.adapt(target));
        }
    }

    public static void detach(Entity entity) {
        var manager = MythicBukkit.inst().getMobManager();
        if (manager.isActiveMob(entity.getUniqueId())) manager.unregisterActiveMob(entity.getUniqueId());
    }

    /** Attaches LiuPets' current combat target to a SkillMetadata callback used by MythicMobs. */
    public static void applySkillTarget(Object metadata, Entity target, Entity trigger) {
        applySkillTarget(metadata, target, trigger, null);
    }

    public static void applySkillTarget(Object metadata, Entity target, Entity trigger, Object cancelWatcher) {
        if (!(metadata instanceof SkillMetadata skill)) return;
        if (target != null) skill.setEntityTarget(BukkitAdapter.adapt(target));
        if (trigger != null) skill.setTrigger(BukkitAdapter.adapt(trigger));
        if (cancelWatcher instanceof IParentSkill parent) skill.setCallingEvent(parent);
        if (skill.getCaster() == null || skill.getCaster().getEntity() == null) return;
        var caster = skill.getCaster().getEntity().getBukkitEntity();
        if (caster != null) setCombatTarget(caster, target);
    }

    public static Object createCancelWatcher() {
        return new CancelWatcher();
    }

    public static boolean wasCancelled(Object metadata, Object watcher) {
        if (watcher instanceof IParentSkill parent && parent.getCancelled()) return true;
        return metadata instanceof SkillMetadata skill && skill.isParentCancelled();
    }

    private static final class CancelWatcher implements IParentSkill {
        private boolean cancelled;

        @Override
        public void setCancelled() {
            cancelled = true;
        }

        @Override
        public boolean getCancelled() {
            return cancelled;
        }
    }
}
