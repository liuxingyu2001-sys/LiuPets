package cn.liu.pets;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Logger;

final class PetItems {
    private final Logger log;
    private final Set<String> warnings = new HashSet<>();
    private Method byId, build, read;

    PetItems(Logger log) {
        this.log = log;
        var plugin = Bukkit.getPluginManager().getPlugin("CraftEngine");
        if (plugin == null || !plugin.isEnabled()) return;
        try {
            var loader = plugin.getClass().getClassLoader();
            var api = loader.loadClass("net.momirealms.craftengine.bukkit.api.CraftEngineItems");
            byId = api.getMethod("byId", String.class);
            build = byId.getReturnType().getMethod("buildBukkitItem");
            read = api.getMethod("getCustomItemId", ItemStack.class);
        } catch (ReflectiveOperationException | LinkageError ex) {
            log.warning("CraftEngine 接口不可用 " + ex);
        }
    }

    ItemStack icon(Definition pet) {
        String id = pet.customIcon();
        if (!id.isBlank()) {
            try {
                if (build != null) {
                    Object def = byId.invoke(null, id);
                    if (def != null && build.invoke(def) instanceof ItemStack item && !item.getType().isAir())
                        return item.clone();
                }
                warn(id, "未找到图标，改用 " + pet.icon());
            } catch (ReflectiveOperationException | LinkageError ex) {
                warn(id, ex.toString());
            }
        }
        var icon = new ItemStack(pet.icon());
        if (pet.modelData() != null) icon.editMeta(meta -> meta.setCustomModelData(pet.modelData()));
        return icon;
    }

    boolean matches(String food, ItemStack item) {
        if (food.isBlank() || item == null || item.getType().isAir()) return false;
        try {
            Object key = read == null ? null : read.invoke(null, item);
            if (key != null) return food.equals(key.toString());
            return !food.contains(":") && item.getType() == Material.matchMaterial(food);
        } catch (ReflectiveOperationException | LinkageError ex) {
            warn(food, ex.toString());
            return false;
        }
    }

    private void warn(String key, String reason) {
        if (warnings.add(key)) log.warning("CraftEngine " + key + " " + reason);
    }
}
