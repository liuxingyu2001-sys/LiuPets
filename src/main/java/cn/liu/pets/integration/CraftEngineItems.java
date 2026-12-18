package cn.liu.pets.integration;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Logger;

public final class CraftEngineItems {
    private final Logger log;
    private final Set<String> warnings = new HashSet<>();
    private Method byId, build, read;

    public CraftEngineItems(Logger log) {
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

    public ItemStack icon(String customIcon, Material fallback, Integer modelData) {
        String id = customIcon;
        if (!id.isBlank()) {
            try {
                if (build != null) {
                    Object def = byId.invoke(null, id);
                    if (def != null && build.invoke(def) instanceof ItemStack item && !item.getType().isAir())
                        return item.clone();
                }
                warn(id, "未找到图标，改用 " + fallback);
            } catch (ReflectiveOperationException | LinkageError ex) {
                warn(id, ex.toString());
            }
        }
        var icon = new ItemStack(fallback);
        if (modelData != null) icon.editMeta(meta -> meta.setCustomModelData(modelData));
        return icon;
    }

    /**
     * Resolves a server-side item id without touching its display name or lore.
     * CraftEngine ids are tried first, then vanilla material names.
     */
    public ItemStack resolve(String id) {
        if (id == null || id.isBlank()) return null;
        if (build != null) {
            try {
                Object def = byId.invoke(null, id);
                if (def != null && build.invoke(def) instanceof ItemStack item && !item.getType().isAir())
                    return item.clone();
            } catch (ReflectiveOperationException | LinkageError ex) {
                warn(id, ex.toString());
            }
        }
        if (id.contains(":")) return null;
        Material material = Material.matchMaterial(id);
        return material != null && material.isItem() && !material.isAir() ? new ItemStack(material) : null;
    }

    /**
     * A translatable item name. The client renders it in its own language, so
     * vanilla food displays as 甜浆果 instead of the raw SWEET_BERRIES key.
     */
    public Component displayName(String id) {
        ItemStack item = resolve(id);
        if (item != null)
            return item.displayName().color(NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false);
        return Component.text(id == null ? "" : id, NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false);
    }

    public boolean matches(String food, ItemStack item) {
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
