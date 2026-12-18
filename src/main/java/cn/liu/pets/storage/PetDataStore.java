package cn.liu.pets.storage;

import cn.liu.pets.api.LiuPetsAPI;
import cn.liu.pets.config.Definition;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

/**
 * Single place for per-player pet data stored in the persistent data container.
 * Key names stay compatible with data created by earlier builds of this plugin.
 */
public final class PetDataStore {
    private final Plugin plugin;

    public PetDataStore(Plugin plugin) {
        this.plugin = plugin;
    }

    public LiuPetsAPI.Progress progress(Player player, Definition pet) {
        int xp = player.getPersistentDataContainer().getOrDefault(xpKey(pet), PersistentDataType.INTEGER, 0);
        var growth = pet.growth();
        int index = 0;
        while (index + 1 < growth.stages().size()
                && growth.stages().get(index + 1).threshold() <= xp) index++;
        var stage = growth.stages().get(index);
        int next = index + 1 < growth.stages().size() ? growth.stages().get(index + 1).threshold() : -1;
        return new LiuPetsAPI.Progress(index + 1, stage.name(), xp, stage.threshold(), next, stage.health());
    }

    public void grantExperience(Player player, Definition pet, int current, int amount) {
        int result = (int) Math.min((long) current + amount, pet.growth().stages().getLast().threshold());
        if (result > current)
            player.getPersistentDataContainer().set(xpKey(pet), PersistentDataType.INTEGER, result);
    }

    public String displayName(Player player, Definition pet) {
        return player.getPersistentDataContainer().getOrDefault(nameKey(pet),
                PersistentDataType.STRING, pet.name());
    }

    public void rename(Player player, Definition pet, String name) {
        var data = player.getPersistentDataContainer();
        if (name.isEmpty()) data.remove(nameKey(pet));
        else data.set(nameKey(pet), PersistentDataType.STRING, name.strip());
    }

    public int bond(Player player, Definition pet) {
        return player.getPersistentDataContainer().getOrDefault(bondKey(pet), PersistentDataType.INTEGER, 0);
    }

    public void setBond(Player player, Definition pet, int value) {
        player.getPersistentDataContainer().set(bondKey(pet), PersistentDataType.INTEGER, value);
    }

    public boolean favorite(Player player, Definition pet) {
        return player.getPersistentDataContainer().has(favoriteKey(pet), PersistentDataType.BYTE);
    }

    public void setFavorite(Player player, Definition pet, boolean enabled) {
        if (enabled) player.getPersistentDataContainer().set(favoriteKey(pet), PersistentDataType.BYTE, (byte) 1);
        else player.getPersistentDataContainer().remove(favoriteKey(pet));
    }

    public boolean granted(Player player, Definition pet) {
        return player.getPersistentDataContainer().has(grantKey(pet), PersistentDataType.BYTE);
    }

    public void setGranted(Player player, Definition pet) {
        player.getPersistentDataContainer().set(grantKey(pet), PersistentDataType.BYTE, (byte) 1);
    }

    public void clearGranted(Player player, Definition pet) {
        player.getPersistentDataContainer().remove(grantKey(pet));
    }

    public long respawnAt(Player player, Definition pet) {
        return player.getPersistentDataContainer().getOrDefault(respawnKey(pet), PersistentDataType.LONG, 0L);
    }

    public void setRespawnAt(Player player, Definition pet, long timestamp) {
        player.getPersistentDataContainer().set(respawnKey(pet), PersistentDataType.LONG, timestamp);
    }

    public ItemStack armor(Player player, Definition pet, EquipmentSlot slot) {
        byte[] bytes = player.getPersistentDataContainer().get(armorKey(slot, pet), PersistentDataType.BYTE_ARRAY);
        if (bytes == null) return null;
        try {
            ItemStack item = ItemStack.deserializeBytes(bytes);
            return item.getType().isAir() ? null : item;
        } catch (RuntimeException e) {
            player.getPersistentDataContainer().remove(armorKey(slot, pet));
            plugin.getLogger().warning("无法读取伙伴 " + pet.id() + " 的 " + slot.name() + " 栏装备: " + e.getMessage());
            return null;
        }
    }

    public void setArmor(Player player, Definition pet, EquipmentSlot slot, ItemStack item) {
        var container = player.getPersistentDataContainer();
        var key = armorKey(slot, pet);
        if (item == null || item.getType().isAir()) container.remove(key);
        else container.set(key, PersistentDataType.BYTE_ARRAY, item.asOne().serializeAsBytes());
    }

    private String token(Definition pet) {
        return UUID.nameUUIDFromBytes(pet.id().getBytes(StandardCharsets.UTF_8)).toString();
    }

    private NamespacedKey key(String prefix, Definition pet) {
        return new NamespacedKey(plugin, prefix + token(pet));
    }

    private NamespacedKey nameKey(Definition pet) { return key("name_xp_", pet); }
    private NamespacedKey xpKey(Definition pet) { return key("xp_", pet); }
    private NamespacedKey bondKey(Definition pet) { return key("bond_", pet); }
    private NamespacedKey favoriteKey(Definition pet) { return key("favorite_xp_", pet); }
    private NamespacedKey grantKey(Definition pet) { return key("grant_xp_", pet); }
    private NamespacedKey respawnKey(Definition pet) { return key("respawn_xp_", pet); }
    private NamespacedKey armorKey(EquipmentSlot slot, Definition pet) {
        return key("armor_" + slot.name().toLowerCase(Locale.ROOT) + "_", pet);
    }
}
