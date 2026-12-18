package cn.liu.pets.storage;

import cn.liu.pets.api.LiuPetsAPI;
import cn.liu.pets.config.Definition;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Player pet data facade. PDC is the standalone fallback and migration source;
 * when storage.yml selects MySQL, records are cached per online player and written through.
 */
public final class PetDataStore {
    private final Plugin plugin;
    private final Map<UUID, Map<String, PetRecord>> profiles = new HashMap<>();
    private MySqlPetStore shared;
    private long lastWriteWarning;
    private String configuredType = "pdc";
    private String lastIssue = "";

    public PetDataStore(Plugin plugin) {
        this.plugin = plugin;
        reloadStorage();
    }

    /** Re-reads storage.yml. On a MySQL error the previous backend is kept. */
    public synchronized boolean reloadStorage() {
        File file = new File(plugin.getDataFolder(), "storage.yml");
        if (!file.isFile()) {
            try {
                plugin.saveResource("storage.yml", false);
            } catch (RuntimeException e) {
                plugin.getLogger().warning("无法生成 storage.yml: " + e.getMessage());
            }
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        String type = config.getString("storage.type", "pdc").trim().toLowerCase(Locale.ROOT);
        configuredType = type;
        lastIssue = "";
        if (type.equals("pdc")) {
            closeShared();
            profiles.clear();
            return true;
        }
        if (!type.equals("mysql")) {
            lastIssue = "storage.type 只能是 pdc 或 mysql，当前为 " + type;
            plugin.getLogger().warning("storage.type 只能是 pdc 或 mysql，当前为 " + type + "，保留原存储方式");
            return false;
        }
        String prefix = config.getString("storage.mysql.table-prefix", "liupets_").trim();
        try {
            var next = new MySqlPetStore(
                    config.getString("storage.mysql.host", "127.0.0.1"),
                    config.getInt("storage.mysql.port", 3306),
                    config.getString("storage.mysql.database", "liupets"),
                    config.getString("storage.mysql.username", "root"),
                    config.getString("storage.mysql.password", ""),
                    prefix,
                    config.getInt("storage.mysql.connect-timeout-seconds", 5),
                    plugin.getLogger());
            closeShared();
            shared = next;
            profiles.clear();
            plugin.getLogger().info("已启用 MySQL 共享伙伴数据");
            return true;
        } catch (SQLException e) {
            lastIssue = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            plugin.getLogger().warning("MySQL 共享存储不可用，保留原存储方式: " + e.getMessage());
            return false;
        }
    }

    public String backendName() {
        return shared == null ? "PDC" : "MySQL";
    }

    public String configuredType() {
        return configuredType;
    }

    public String lastIssue() {
        return lastIssue == null ? "" : lastIssue;
    }

    /** Loads a joining player's cloud profile, importing existing PDC values on first use. */
    public void load(Player player, Map<String, Definition> definitions) {
        if (shared == null) return;
        UUID uuid = player.getUniqueId();
        Map<String, PetRecord> records;
        try {
            records = shared.load(uuid);
        } catch (SQLException e) {
            plugin.getLogger().warning("读取共享宠物数据失败，本次使用空档案直到重载: " + e.getMessage());
            records = new HashMap<>();
        }
        if (records.isEmpty()) {
            records = new HashMap<>();
            int imported = 0;
            for (var definition : definitions.values()) {
                PetRecord record = pdcRecord(player, definition);
                if (!record.hasData()) continue;
                records.put(definition.id(), record);
                try {
                    shared.save(uuid, definition.id(), record);
                    imported++;
                } catch (SQLException e) {
                    warnWrite("导入本地伙伴数据失败: " + e.getMessage());
                }
            }
            if (imported > 0) plugin.getLogger().info("已将 " + imported + " 条本地伙伴数据迁移到共享存储");
        }
        profiles.put(uuid, records);
    }

    public void unload(Player player) {
        profiles.remove(player.getUniqueId());
    }

    public void close() {
        profiles.clear();
        closeShared();
    }

    private void closeShared() {
        if (shared != null) {
            shared.close();
            shared = null;
        }
    }

    private Map<String, PetRecord> profile(Player player) {
        return profiles.computeIfAbsent(player.getUniqueId(), ignored -> new HashMap<>());
    }

    private PetRecord record(Player player, Definition pet) {
        return profile(player).computeIfAbsent(pet.id(), ignored -> new PetRecord());
    }

    private void save(Player player, Definition pet, PetRecord record) {
        if (shared == null) return;
        try {
            shared.save(player.getUniqueId(), pet.id(), record);
        } catch (SQLException e) {
            warnWrite("写入共享宠物数据失败: " + e.getMessage());
        }
    }

    private void warnWrite(String message) {
        long now = System.currentTimeMillis();
        if (now - lastWriteWarning >= 30_000L) {
            lastWriteWarning = now;
            plugin.getLogger().warning(message);
        }
    }

    public LiuPetsAPI.Progress progress(Player player, Definition pet) {
        int xp = shared == null
                ? player.getPersistentDataContainer().getOrDefault(xpKey(pet), PersistentDataType.INTEGER, 0)
                : record(player, pet).xp;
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
        if (shared == null) {
            if (result > current)
                player.getPersistentDataContainer().set(xpKey(pet), PersistentDataType.INTEGER, result);
            return;
        }
        var record = record(player, pet);
        if (result > record.xp) {
            record.xp = result;
            save(player, pet, record);
        }
    }

    public String displayName(Player player, Definition pet) {
        if (shared == null) {
            return player.getPersistentDataContainer().getOrDefault(nameKey(pet), PersistentDataType.STRING, pet.name());
        }
        String name = record(player, pet).displayName;
        return name == null ? pet.name() : name;
    }

    public void rename(Player player, Definition pet, String name) {
        if (shared == null) {
            var data = player.getPersistentDataContainer();
            if (name.isEmpty()) data.remove(nameKey(pet));
            else data.set(nameKey(pet), PersistentDataType.STRING, name.strip());
            return;
        }
        var record = record(player, pet);
        record.displayName = name.isEmpty() ? null : name.strip();
        save(player, pet, record);
    }

    public int bond(Player player, Definition pet) {
        return shared == null
                ? player.getPersistentDataContainer().getOrDefault(bondKey(pet), PersistentDataType.INTEGER, 0)
                : record(player, pet).bond;
    }

    public void setBond(Player player, Definition pet, int value) {
        if (shared == null) {
            player.getPersistentDataContainer().set(bondKey(pet), PersistentDataType.INTEGER, value);
            return;
        }
        var record = record(player, pet);
        record.bond = value;
        save(player, pet, record);
    }

    public boolean favorite(Player player, Definition pet) {
        return shared == null
                ? player.getPersistentDataContainer().has(favoriteKey(pet), PersistentDataType.BYTE)
                : record(player, pet).favorite;
    }

    public void setFavorite(Player player, Definition pet, boolean enabled) {
        if (shared == null) {
            if (enabled) player.getPersistentDataContainer().set(favoriteKey(pet), PersistentDataType.BYTE, (byte) 1);
            else player.getPersistentDataContainer().remove(favoriteKey(pet));
            return;
        }
        var record = record(player, pet);
        record.favorite = enabled;
        save(player, pet, record);
    }

    public boolean granted(Player player, Definition pet) {
        return shared == null
                ? player.getPersistentDataContainer().has(grantKey(pet), PersistentDataType.BYTE)
                : record(player, pet).granted;
    }

    public void setGranted(Player player, Definition pet) {
        if (shared == null) {
            player.getPersistentDataContainer().set(grantKey(pet), PersistentDataType.BYTE, (byte) 1);
            return;
        }
        var record = record(player, pet);
        record.granted = true;
        save(player, pet, record);
    }

    public void clearGranted(Player player, Definition pet) {
        if (shared == null) {
            player.getPersistentDataContainer().remove(grantKey(pet));
            return;
        }
        var record = record(player, pet);
        record.granted = false;
        save(player, pet, record);
    }

    public long respawnAt(Player player, Definition pet) {
        return shared == null
                ? player.getPersistentDataContainer().getOrDefault(respawnKey(pet), PersistentDataType.LONG, 0L)
                : record(player, pet).respawnAt;
    }

    public void setRespawnAt(Player player, Definition pet, long timestamp) {
        if (shared == null) {
            player.getPersistentDataContainer().set(respawnKey(pet), PersistentDataType.LONG, timestamp);
            return;
        }
        var record = record(player, pet);
        record.respawnAt = timestamp;
        save(player, pet, record);
    }

    public ItemStack armor(Player player, Definition pet, EquipmentSlot slot) {
        if (shared == null) return pdcArmor(player, pet, slot);
        return record(player, pet).armor(slot);
    }

    public void setArmor(Player player, Definition pet, EquipmentSlot slot, ItemStack item) {
        if (shared == null) {
            var container = player.getPersistentDataContainer();
            var key = armorKey(slot, pet);
            if (item == null || item.getType().isAir()) container.remove(key);
            else container.set(key, PersistentDataType.BYTE_ARRAY, item.asOne().serializeAsBytes());
            return;
        }
        var record = record(player, pet);
        record.armor(slot, item);
        save(player, pet, record);
    }

    private PetRecord pdcRecord(Player player, Definition pet) {
        PetRecord record = new PetRecord();
        var container = player.getPersistentDataContainer();
        record.xp = container.getOrDefault(xpKey(pet), PersistentDataType.INTEGER, 0);
        record.bond = container.getOrDefault(bondKey(pet), PersistentDataType.INTEGER, 0);
        record.favorite = container.has(favoriteKey(pet), PersistentDataType.BYTE);
        record.granted = container.has(grantKey(pet), PersistentDataType.BYTE);
        record.respawnAt = container.getOrDefault(respawnKey(pet), PersistentDataType.LONG, 0L);
        record.displayName = container.get(nameKey(pet), PersistentDataType.STRING);
        for (var slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            record.armor(slot, pdcArmor(player, pet, slot));
        }
        return record;
    }

    private ItemStack pdcArmor(Player player, Definition pet, EquipmentSlot slot) {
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
