package cn.liu.pets;

import com.ticxo.modelengine.api.ModelEngineAPI;
import com.ticxo.modelengine.api.model.ModeledEntity;
import com.ticxo.modelengine.api.model.bone.manager.MountManager;
import com.ticxo.modelengine.api.mount.controller.MountControllerType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

final class Models implements PetModel {
    private final Mob mob;
    private final ModeledEntity entity;
    private final String controller;

    private Models(Mob mob, ModeledEntity entity, String controller) {
        this.mob = mob;
        this.entity = entity;
        this.controller = controller;
    }

    static PetModel attach(Mob mob, Definition pet) {
        var model = ModelEngineAPI.createActiveModel(pet.model());
        if (model == null) throw new IllegalArgumentException("找不到模型 " + pet.model());
        var handle = new Models(mob, ModelEngineAPI.getOrCreateModeledEntity(mob), pet.mountType());
        try {
            handle.entity.addModel(model, true);
            handle.entity.setBaseEntityVisible(false);
            var manager = handle.manager();
            if (manager != null) {
                manager.setCanDrive(pet.mountable());
                manager.setCanRide(false);
            }
            return handle;
        } catch (RuntimeException | LinkageError e) {
            handle.close();
            throw e;
        }
    }

    private MountManager manager() {
        var data = entity.getMountData();
        return data == null ? null : data.getMainMountManager();
    }

    public boolean riding(Player player) {
        var manager = manager();
        return manager != null && manager.getDriver() != null
                && player.getUniqueId().equals(manager.getDriver().getUniqueId());
    }

    public boolean mount(Player player) {
        var manager = manager();
        if (manager == null || manager.getDriver() != null || manager.getDriverBone() == null) return false;
        var type = (MountControllerType) ModelEngineAPI.getMountControllerTypeRegistry().get(controller);
        if (type == null) return false;
        manager.setCanDrive(true);
        return manager.mountDriver(player, type, control -> control.setCanDamageMount(false));
    }

    public boolean dismount(Player player) {
        if (!riding(player)) return false;
        manager().dismountDriver();
        return !riding(player);
    }

    public void close() {
        try {
            if (!entity.isDestroyed() && manager() != null) manager().dismountAll();
        } finally {
            // The ModelEngine updater owns destruction after markRemoved.
            ModelEngineAPI.removeModeledEntity(mob.getUniqueId());
        }
    }
}
