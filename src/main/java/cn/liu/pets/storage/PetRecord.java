package cn.liu.pets.storage;

import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.EnumMap;
import java.util.Map;

/** One player's mutable data for one configured pet. */
final class PetRecord {
    int xp;
    int bond;
    boolean favorite;
    boolean granted;
    long respawnAt;
    long revision;
    String displayName;
    final Map<EquipmentSlot, ItemStack> armor = new EnumMap<>(EquipmentSlot.class);

    ItemStack armor(EquipmentSlot slot) {
        var item = armor.get(slot);
        return item == null || item.getType().isAir() ? null : item.clone();
    }

    void armor(EquipmentSlot slot, ItemStack item) {
        if (item == null || item.getType().isAir()) armor.remove(slot);
        else armor.put(slot, item.asOne());
    }

    boolean hasData() {
        return xp != 0 || bond != 0 || favorite || granted || respawnAt != 0
                || displayName != null || !armor.isEmpty();
    }
}
