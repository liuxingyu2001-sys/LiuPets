package cn.liu.pets.storage;

import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/** MySQL-backed player pet data shared by every server on the same database. */
final class MySqlPetStore implements AutoCloseable {
    private static final Pattern TABLE_PREFIX = Pattern.compile("[A-Za-z0-9_]*");
    private static final EquipmentSlot[] ARMOR = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private final Logger log;
    private final String url;
    private final String user;
    private final String password;
    private final String table;
    private final int loginTimeout;
    private Connection connection;

    MySqlPetStore(String host, int port, String database, String user, String password,
                  String tablePrefix, int loginTimeout, Logger log) throws SQLException {
        if (!TABLE_PREFIX.matcher(tablePrefix).matches())
            throw new SQLException("storage.mysql.table-prefix 只能包含字母、数字和下划线");
        this.log = log;
        this.user = user;
        this.password = password;
        this.loginTimeout = Math.max(1, Math.min(loginTimeout, 60));
        this.table = "`" + tablePrefix + "player_pets`";
        this.url = "jdbc:mysql://" + host + ":" + port + "/" + database
                + "?useUnicode=true&characterEncoding=utf8&useSSL=false&allowPublicKeyRetrieval=true"
                + "&serverTimezone=Asia/Shanghai&connectTimeout=" + (this.loginTimeout * 1000)
                + "&socketTimeout=" + (this.loginTimeout * 2000);
        connect();
    }

    private void connect() throws SQLException {
        close();
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            throw new SQLException("缺少 MySQL JDBC 驱动", e);
        }
        DriverManager.setLoginTimeout(loginTimeout);
        connection = DriverManager.getConnection(url, user, password);
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + table + " ("
                    + "player_uuid CHAR(36) NOT NULL,"
                    + "pet_id VARCHAR(191) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,"
                    + "xp INT NOT NULL DEFAULT 0,"
                    + "bond INT NOT NULL DEFAULT 0,"
                    + "favorite TINYINT(1) NOT NULL DEFAULT 0,"
                    + "granted TINYINT(1) NOT NULL DEFAULT 0,"
                    + "respawn_at BIGINT NOT NULL DEFAULT 0,"
                    + "display_name VARCHAR(64) NULL,"
                    + "armor_head LONGBLOB NULL,"
                    + "armor_chest LONGBLOB NULL,"
                    + "armor_legs LONGBLOB NULL,"
                    + "armor_feet LONGBLOB NULL,"
                    + "revision BIGINT NOT NULL DEFAULT 1,"
                    + "updated_at BIGINT NOT NULL,"
                    + "PRIMARY KEY (player_uuid, pet_id)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci");
        }
    }

    private Connection connection() throws SQLException {
        if (connection != null && !connection.isClosed() && connection.isValid(loginTimeout)) return connection;
        connect();
        return connection;
    }

    synchronized Map<String, PetRecord> load(UUID player) throws SQLException {
        var result = new LinkedHashMap<String, PetRecord>();
        String sql = "SELECT pet_id, xp, bond, favorite, granted, respawn_at, display_name,"
                + " armor_head, armor_chest, armor_legs, armor_feet FROM " + table + " WHERE player_uuid = ?";
        try (PreparedStatement statement = connection().prepareStatement(sql)) {
            statement.setString(1, player.toString());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    PetRecord record = new PetRecord();
                    String petId = rows.getString(1);
                    record.xp = rows.getInt(2);
                    record.bond = rows.getInt(3);
                    record.favorite = rows.getBoolean(4);
                    record.granted = rows.getBoolean(5);
                    record.respawnAt = rows.getLong(6);
                    record.displayName = rows.getString(7);
                    for (int i = 0; i < ARMOR.length; i++) {
                        var item = decode(rows.getBytes(8 + i), player, petId, ARMOR[i]);
                        if (item != null) record.armor.put(ARMOR[i], item);
                    }
                    result.put(petId, record);
                }
            }
        }
        return result;
    }

    synchronized void save(UUID player, String petId, PetRecord record) throws SQLException {
        String sql = "INSERT INTO " + table + " (player_uuid, pet_id, xp, bond, favorite, granted,"
                + " respawn_at, display_name, armor_head, armor_chest, armor_legs, armor_feet, revision, updated_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?)"
                + " ON DUPLICATE KEY UPDATE xp=VALUES(xp), bond=VALUES(bond), favorite=VALUES(favorite),"
                + " granted=VALUES(granted), respawn_at=VALUES(respawn_at), display_name=VALUES(display_name),"
                + " armor_head=VALUES(armor_head), armor_chest=VALUES(armor_chest), armor_legs=VALUES(armor_legs),"
                + " armor_feet=VALUES(armor_feet), revision=revision+1, updated_at=VALUES(updated_at)";
        try (PreparedStatement statement = connection().prepareStatement(sql)) {
            statement.setString(1, player.toString());
            statement.setString(2, petId);
            statement.setInt(3, record.xp);
            statement.setInt(4, record.bond);
            statement.setBoolean(5, record.favorite);
            statement.setBoolean(6, record.granted);
            statement.setLong(7, record.respawnAt);
            if (record.displayName == null) statement.setNull(8, Types.VARCHAR);
            else statement.setString(8, record.displayName);
            for (int i = 0; i < ARMOR.length; i++) {
                byte[] bytes = encode(record.armor.get(ARMOR[i]), player, petId, ARMOR[i]);
                if (bytes == null) statement.setNull(9 + i, Types.BLOB);
                else statement.setBytes(9 + i, bytes);
            }
            statement.setLong(13, System.currentTimeMillis());
            statement.executeUpdate();
        }
    }

    private byte[] encode(ItemStack item, UUID player, String petId, EquipmentSlot slot) {
        if (item == null || item.getType().isAir()) return null;
        try {
            return item.asOne().serializeAsBytes();
        } catch (RuntimeException e) {
            log.warning("无法保存伙伴装备 " + player + " / " + petId + " / " + slot + ": " + e.getMessage());
            return null;
        }
    }

    private ItemStack decode(byte[] bytes, UUID player, String petId, EquipmentSlot slot) {
        if (bytes == null || bytes.length == 0) return null;
        try {
            ItemStack item = ItemStack.deserializeBytes(bytes);
            return item.getType().isAir() ? null : item;
        } catch (RuntimeException e) {
            log.warning("无法读取伙伴装备 " + player + " / " + petId + " / " + slot + ": " + e.getMessage());
            return null;
        }
    }

    @Override
    public synchronized void close() {
        if (connection == null) return;
        try {
            connection.close();
        } catch (SQLException ignored) {
            // The connection is being discarded either way.
        } finally {
            connection = null;
        }
    }
}
