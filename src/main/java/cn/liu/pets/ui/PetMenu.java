package cn.liu.pets.ui;

import cn.liu.pets.config.Definition;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** One 54-slot LiuPets inventory with slot actions and a config snapshot. */
final class PetMenu implements InventoryHolder {
    final Map<String,Definition> catalog;
    final Inventory inv;
    final Map<Integer,Runnable> actions = new HashMap<>();

    PetMenu(String title, Map<String,Definition> catalog) {
        this.catalog = catalog;
        inv = Bukkit.createInventory(this, 54, title);
        for (int i = 0; i < 54; i++) {
            if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8)
                button(i, new ItemStack(i % 9 == 0 || i % 9 == 8
                        ? Material.CYAN_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE), " ", null);
        }
    }

    @Override
    public Inventory getInventory() { return inv; }

    void button(int slot, ItemStack item, String title, Runnable action, String... lore) {
        item.editMeta(meta -> {
            meta.setDisplayName(title);
            meta.setLore(Arrays.asList(lore));
        });
        inv.setItem(slot, item);
        if (action != null) actions.put(slot, action);
    }
}
