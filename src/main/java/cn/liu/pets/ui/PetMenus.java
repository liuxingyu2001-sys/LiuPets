package cn.liu.pets.ui;

import cn.liu.pets.api.LiuPetsAPI;
import cn.liu.pets.config.Combat;
import cn.liu.pets.config.Definition;
import cn.liu.pets.config.Role;
import cn.liu.pets.integration.CraftEngineItems;
import cn.liu.pets.runtime.PetService;
import cn.liu.pets.util.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import java.util.*;

public final class PetMenus implements Listener {
    private final PetService plugin;
    private Map<String,Definition> pets = Map.of();
    private CraftEngineItems items;

    public PetMenus(PetService plugin) { this.plugin = plugin; }

    public void refresh(Map<String,Definition> pets, CraftEngineItems items) {
        this.pets = pets;
        this.items = items;
    }

    private boolean stillActive(Player p, LiuPetsAPI.ActivePet expected) {
        return expected != null && plugin.active(p.getUniqueId())
                .map(state -> state.entity().equals(expected.entity())).orElse(false);
    }

    private enum Filter {
        ALL("全部伙伴", Material.BOOK, 2),
        FAVORITES("我的收藏", Material.NETHER_STAR, 4),
        MOUNTS("我的坐骑", Material.SADDLE, 6);

        final String title;
        final Material icon;
        final int slot;

        Filter(String title, Material icon, int slot) {
            this.title = title;
            this.icon = icon;
            this.slot = slot;
        }
    }

    private record ArmorView(EquipmentSlot slot, int menuSlot, Material placeholder, String label) {}

    private static final List<ArmorView> ARMOR_VIEWS = List.of(
            new ArmorView(EquipmentSlot.HEAD, 19, Material.IRON_HELMET, "头盔"),
            new ArmorView(EquipmentSlot.CHEST, 21, Material.IRON_CHESTPLATE, "胸甲"),
            new ArmorView(EquipmentSlot.LEGS, 23, Material.IRON_LEGGINGS, "护腿"),
            new ArmorView(EquipmentSlot.FEET, 25, Material.IRON_BOOTS, "靴子"));

    public void open(Player p, int page) { open(p, page, Filter.ALL); }

    public void favorites(Player p) { open(p, 0, Filter.FAVORITES); }

    public void showDetails(Player player, Definition pet) { details(player, pet, 0, 0, Filter.ALL); }

    public void companion(Player p, String petId) {
        var c = plugin.active(p.getUniqueId()).orElse(null);
        var d = pets.get(petId);
        if (c == null || d == null || !c.pet().id().equals(petId)) {
            open(p, 0);
            return;
        }
        var menu = new PetMenu("§3§l伙伴交互  §8·  §b" + c.displayName(), pets);
        var progress = c.progress();
        int filled = progress.nextThreshold() < 0 ? 10 : (int) (10L * (progress.experience() - progress.threshold())
                / (progress.nextThreshold() - progress.threshold()));
        String meter = Text.progressBar(filled, 10);
        String state = c.riding() ? "§b骑乘中" : c.fighting() ? "§c战斗中" : c.following() ? "§a正在跟随" : "§e原地待命";

        menu.button(11, new ItemStack(Material.EXPERIENCE_BOTTLE), "§a✦ 伙伴成长", () -> growth(p, petId),
                "§eLv." + progress.level() + "  " + progress.name(),
                meter,
                progress.nextThreshold() < 0 ? "§a已满级" : "§7经验 §f" + progress.experience() + " / " + progress.nextThreshold(),
                "§e点击查看成长详情");

        var petLore = new ArrayList<>(d.description());
        if (!petLore.isEmpty()) petLore.add("");
        if (!d.name().equals(c.displayName())) petLore.add("§7伙伴种类 §f" + d.name());
        petLore.add("§c♥ 生命 §f" + (int) Math.ceil(c.health()) + " §7/ §f" + (int) progress.maxHealth());
        petLore.add("§d❤ 亲密度 §f" + c.bond() + " §7/ §f100");
        petLore.add("§7跟随距离 §f" + Text.number(d.distance()) + " 格");
        petLore.add("§7外观 §f" + (d.model().isBlank() ? "原版模型" : d.model()));
        petLore.add("");
        petLore.add("§7右键伙伴 §f打开这个面板");
        petLore.add("§7左键或潜行右键 §f触发互动技能");
        menu.button(13, items.icon(d.customIcon(), d.icon(), d.modelData()), "§b" + c.displayName(), null, petLore.toArray(String[]::new));

        menu.button(15, new ItemStack(Material.CLOCK), "§b当前状态", null,
                state,
                d.combat().enabled() ? "§c战斗协助 §f伤害 " + Text.number(d.combat().damage()) + " §7· §f范围 " + Text.number(d.combat().range()) + " 格"
                        : "§7战斗协助 §8未启用",
                "§7定位 §f" + roleLabel(d.role()) + " §7· §fPvP " + pvpLabel(d.combat().pvp()),
                "§7待在主人身边时会持续跟随");

        if (plugin.supportsArmor(p)) {
            int armorCount = 0;
            for (var view : ARMOR_VIEWS) if (plugin.armor(p, view.slot()) != null) armorCount++;
            menu.button(16, new ItemStack(Material.IRON_CHESTPLATE), "§b伙伴装备", () -> equipment(p, petId),
                    "§7为伙伴穿戴原版盔甲",
                    armorCount == 0 ? "§8当前未装备盔甲" : "§7当前已装备 §f" + armorCount + " §7件盔甲",
                    "§e点击管理装备",
                    "§8手持盔甲右键伙伴可快速穿戴");
        } else {
            menu.button(16, new ItemStack(Material.GRAY_DYE), "§8原版形态不支持盔甲", null,
                    "§7这只伙伴的实体不能穿戴原版盔甲");
        }

        menu.button(20, new ItemStack(c.following() ? Material.OAK_FENCE : Material.FEATHER),
                c.following() ? "§e原地待命" : "§a恢复跟随", () -> {
                    if (stillActive(p, c)) plugin.follow(p, !c.following());
                    reopenCompanion(p, petId);
                }, c.following() ? "§7点击后伙伴留在原地等待" : "§7点击后伙伴回到主人身边跟随");

        if (d.food().isBlank()) {
            menu.button(22, new ItemStack(Material.COOKIE), "§8无需喂食", null, "§7这只伙伴不需要食物");
        } else {
            ItemStack foodIcon = items.resolve(d.food());
            if (foodIcon == null) foodIcon = new ItemStack(Material.COOKIE);
            var feedLore = new ArrayList<Component>();
            feedLore.add(PetMenu.legacy("§7消耗背包中的 ").append(items.displayName(d.food()))
                    .append(PetMenu.legacy(" §7×1")));
            feedLore.add(PetMenu.legacy("§7恢复 §a" + plugin.feedHealing(c.bond()) + " 点生命 §7与 §d5 点亲密度"));
            feedLore.add(PetMenu.legacy("§8亲密度达到25/50/75会提高喂食治疗量"));
            feedLore.add(PetMenu.legacy("§8潜行并手持食物右键可快速喂食"));
            menu.buttonComponents(22, foodIcon, "§d喂食伙伴", () -> {
                    if (stillActive(p, c)) plugin.feed(p);
                    reopenCompanion(p, petId);
                }, feedLore);
        }

        menu.button(24, new ItemStack(Material.ENDER_PEARL), "§b召回身边", () -> {
                if (stillActive(p, c) && plugin.recall(p)) companion(p, petId);
                else {
                    p.sendMessage("§e暂时无法召回，请稍后再试");
                    reopenCompanion(p, petId);
                }
            }, "§7将伙伴传送到你身边并恢复跟随",
                    "§7冷却时间 §f" + Text.number(plugin.recallCooldown(c.bond()) / 20.0) + " 秒");

        if (d.mountable()) {
            menu.button(38, new ItemStack(Material.SADDLE), c.riding() ? "§e离开坐骑" : "§a骑乘伙伴", () -> {
                    if (!stillActive(p, c)) {
                        open(p, 0);
                        return;
                    }
                    if (c.riding()) {
                        if (!plugin.dismount(p)) p.sendMessage("§e暂时无法离开坐骑");
                        companion(p, petId);
                    } else {
                        p.closeInventory();
                        if (!plugin.mount(p)) {
                            p.sendMessage("§e请靠近伙伴，并检查驾驶座和骑乘权限");
                            companion(p, petId);
                        }
                    }
                }, c.riding() ? "§7从伙伴背上下来" : "§7请在伙伴 5 格内操作", "§7需要模型提供驾驶座");
        }

        menu.button(40, new ItemStack(Material.NAME_TAG), "§e修改伙伴名字", () -> {
                p.closeInventory();
                p.sendMessage(net.kyori.adventure.text.Component.text("点击这里输入新的伙伴名，输入 - 可恢复默认名字")
                        .clickEvent(net.kyori.adventure.text.event.ClickEvent.suggestCommand("/pets name ")));
            }, "§7当前名字 §f" + c.displayName(), "§7点击后在聊天栏输入，最多 16 个字符");

        menu.button(42, new ItemStack(Material.LEAD), "§c收回伙伴", () -> {
                p.closeInventory();
                if (stillActive(p, c)) plugin.revoke(p);
            }, "§7收回后伙伴将休息", "§7可在图鉴中再次召唤");

        if (d.skills().containsKey("Interact")) {
            long remaining = plugin.interactCooldownRemaining(p);
            int totalCooldown = plugin.interactCooldownTicks(p);
            menu.button(30, new ItemStack(Material.AMETHYST_SHARD), "§d✦ 互动技能", () -> {
                if (!stillActive(p, c)) {
                    open(p, 0);
                    return;
                }
                if (plugin.interact(p)) {
                    p.closeInventory();
                    p.playSound(p.getLocation(), "entity.experience_orb.pickup", 0.7f, 1.3f);
                } else {
                    companion(p, petId);
                }
            }, "§7左键或潜行右键也可触发", cooldownLine(remaining, totalCooldown));
        }

        int signalCount = (int) d.skills().keySet().stream().filter(k -> k.startsWith("Signals.")).count();
        menu.button(46, new ItemStack(Material.AMETHYST_SHARD), "§b伙伴技能", () -> skills(p, petId, 0),
                "§7主动技能 §f" + signalCount + " §7个",
                d.skills().containsKey("Interact") ? "§7互动技能 §f已配置" : "§8互动技能未配置",
                "§e点击查看与施放");
        menu.button(48, new ItemStack(Material.BOOK), "§b完整图鉴详情",
                () -> details(p, d, 0, 0, Filter.ALL), "§7查看介绍、成长与全部技能");
        menu.button(49, new ItemStack(Material.BARRIER), "§c关闭面板", p::closeInventory);
        p.openInventory(menu.inv);
    }

    public void growth(Player p, String petId) {
        var c = plugin.active(p.getUniqueId()).orElse(null);
        var d = pets.get(petId);
        if (c == null || d == null || !c.pet().id().equals(petId)) {
            open(p, 0);
            return;
        }
        var menu = new PetMenu("§3§l伙伴成长  §8·  §b" + c.displayName(), pets);
        var progress = c.progress();
        var stages = d.growth().stages();
        var stage = stages.get(progress.level() - 1);
        var stageModel = d.growth().modelAt(progress.level(), d.model());
        int filled = progress.nextThreshold() < 0 ? 10 : (int) (10L * (progress.experience() - progress.threshold())
                / (progress.nextThreshold() - progress.threshold()));

        menu.button(11, new ItemStack(Material.EXPERIENCE_BOTTLE), "§eLv." + progress.level() + "  " + progress.name(), null,
                Text.progressBar(filled, 10),
                progress.nextThreshold() < 0 ? "§a已满级" : "§7经验 §f" + progress.experience() + " / " + progress.nextThreshold(),
                "§7当前阶段 §f" + stage.name(),
                "§7击败敌怪 §a+" + d.growth().killXp() + " §7经验",
                "§7成功喂食 §a+" + d.growth().feedXp() + " §7经验");

        menu.button(13, items.icon(d.customIcon(), d.icon(), d.modelData()), "§b" + c.displayName(), null,
                "§7伙伴种类 §f" + d.name(),
                "§7战斗定位 §f" + roleLabel(d.role()),
                "§c♥ 生命上限 §f" + Text.number(stage.health()),
                "§a✚ 每秒回复 §f" + Text.number(stage.regeneration()),
                "§7休养时间 §f" + stage.respawnSeconds() + " 秒",
                "§c⚔ 伤害倍率 §f" + Text.number(stage.damageMultiplier()) + "x",
                "§d✧ 当前外观 §f" + (stageModel.isBlank() ? "原版" : stageModel),
                "§d❤ 亲密度 §f" + c.bond() + " §7/ §f100");

        if (progress.nextThreshold() >= 0 && progress.level() < stages.size()) {
            var next = stages.get(progress.level());
            var nextModel = d.growth().modelAt(progress.level() + 1, d.model());
            menu.button(15, new ItemStack(Material.NETHER_STAR), "§b下一阶段", null,
                    "§f" + next.name(),
                    "§7经验门槛 §f" + next.threshold(),
                    "§c♥ 生命上限 §f" + Text.number(next.health()),
                    "§a✚ 每秒回复 §f" + Text.number(next.regeneration()),
                    "§7休养时间 §f" + next.respawnSeconds() + " 秒",
                    "§c⚔ 伤害倍率 §f" + Text.number(next.damageMultiplier()) + "x",
                    "§d✧ 外观进化 §f" + (nextModel.isBlank() ? "原版" : nextModel));
        } else {
            menu.button(15, new ItemStack(Material.NETHER_STAR), "§a已达最高阶段", null,
                    "§7当前已是最高等级");
        }
        menu.button(22, new ItemStack(Material.HEART_OF_THE_SEA), "§d亲密度", null,
                "§7当前 §f" + c.bond() + " §7/ §f100",
                "§7喂食可提升亲密度",
                "§7信任收益 · 召回冷却 §f" + Text.number(plugin.recallCooldown(c.bond()) / 20.0) + " §7秒",
                "§8亲密度达到25/50/75时缩短召回冷却");
        menu.button(48, new ItemStack(Material.ARROW), "§b返回伙伴面板", () -> companion(p, petId),
                "§7返回伙伴交互面板");
        menu.button(49, new ItemStack(Material.BARRIER), "§c关闭面板", p::closeInventory);
        p.openInventory(menu.inv);
    }

    public void skills(Player p, String petId, int skillsPage) {
        var c = plugin.active(p.getUniqueId()).orElse(null);
        var d = pets.get(petId);
        if (c == null || d == null || !c.pet().id().equals(petId)) {
            open(p, 0);
            return;
        }
        var signals = d.skills().keySet().stream().filter(k -> k.startsWith("Signals.")).toList();
        int pages = Math.max(1, (signals.size() + 6) / 7);
        int page = Math.min(Math.max(0, skillsPage), pages - 1);
        var menu = new PetMenu("§3§l伙伴技能  §8·  §b" + c.displayName(), pets);
        menu.button(11, new ItemStack(Material.AMETHYST_SHARD), "§d✦ 主动技能", null,
                "§7共 §f" + signals.size() + " §7个手动技能",
                "§7点击技能即可施放",
                "§8所有入口共享该技能冷却");
        for (int i = 0; i < 7 && i + page * 7 < signals.size(); i++) {
            String key = signals.get(i + page * 7);
            String signal = key.substring(8);
            int unlockLevel = d.skills().get(key).unlockLevel();
            boolean locked = c.progress().level() < unlockLevel;
            long remaining = plugin.skillCooldownRemaining(p, signal);
            int totalCooldown = plugin.skillCooldownTicks(p, signal);
            menu.button(28 + i, new ItemStack(Material.AMETHYST_SHARD), (locked ? "§8" : "§d") + "✦ " + signal, () -> {
                if (!stillActive(p, c)) {
                    open(p, 0);
                    return;
                }
                if (plugin.cast(p, signal)) {
                    p.closeInventory();
                    p.playSound(p.getLocation(), "entity.experience_orb.pickup", 0.7f, 1.3f);
                } else {
                    skills(p, petId, page);
                }
            }, locked ? "§c需要 Lv." + unlockLevel + " 解锁" : "§e点击施放",
                    locked ? "§8达到对应成长阶段后自动解锁" : cooldownLine(remaining, totalCooldown));
        }
        if (signals.isEmpty()) menu.button(31, new ItemStack(Material.GRAY_DYE), "§8暂无手动技能", null,
                "§7可在伙伴配置的 Skills.Signals 中添加");
        if (page > 0) menu.button(46, new ItemStack(Material.ARROW), "§b上一组技能", () -> skills(p, petId, page - 1));
        if (page + 1 < pages) menu.button(52, new ItemStack(Material.ARROW), "§b下一组技能", () -> skills(p, petId, page + 1));
        menu.button(48, new ItemStack(Material.ARROW), "§b返回伙伴面板", () -> companion(p, petId),
                "§7返回伙伴交互面板");
        menu.button(49, new ItemStack(Material.BARRIER), "§c关闭面板", p::closeInventory);
        p.openInventory(menu.inv);
    }

    private String cooldownLine(long remaining, int totalCooldown) {
        if (remaining > 0) return "§c冷却中 · 剩余 §f" + Text.number(remaining / 20.0) + " §c秒";
        return totalCooldown > 0 ? "§7冷却 §f" + Text.number(totalCooldown / 20.0) + " §7秒" : "§7无冷却";
    }

    private String roleLabel(Role role) {
        return switch (role) {
            case GUARD -> "守护";
            case HUNTER -> "猎手";
            case RANGER -> "射手";
            case SUPPORT -> "辅助";
            case MOUNT -> "坐骑";
        };
    }

    private String pvpLabel(Combat.Pvp pvp) {
        return switch (pvp) {
            case OFF -> "关闭";
            case DEFEND -> "仅反击";
            case ASSIST -> "协战";
        };
    }

    public void equipment(Player p, String petId) {
        var c = plugin.active(p.getUniqueId()).orElse(null);
        var d = pets.get(petId);
        if (c == null || d == null || !c.pet().id().equals(petId) || !plugin.supportsArmor(p)) {
            reopenCompanion(p, petId);
            return;
        }
        var menu = new PetMenu("§3§l伙伴装备  §8·  §b" + c.displayName(), pets);
        menu.button(11, new ItemStack(Material.ARMOR_STAND), "§b穿戴原版盔甲", null,
                "§7点击空槽，从背包自动装备对应护甲",
                "§7点击已装备的护甲可卸下",
                "§8手持护甲右键伙伴也可直接穿戴");
        int equippedCount = 0;
        for (var view : ARMOR_VIEWS) {
            var item = plugin.armor(p, view.slot());
            if (item != null) {
                equippedCount++;
                var shown = item.clone();
                shown.editMeta(meta -> {
                    var lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<Component>();
                    if (!lore.isEmpty()) lore.add(Component.empty());
                    lore.add(PetMenu.legacy("§e点击卸下" + view.label()));
                    meta.lore(lore);
                });
                menu.inv.setItem(view.menuSlot(), shown);
                menu.actions.put(view.menuSlot(), () -> {
                    if (!stillActive(p, c)) {
                        open(p, 0);
                        return;
                    }
                    plugin.unequipArmor(p, view.slot());
                    equipment(p, petId);
                });
            } else {
                menu.button(view.menuSlot(), new ItemStack(view.placeholder()),
                        "§7" + view.label() + "栏 §8· §7空", () -> {
                            if (!stillActive(p, c)) {
                                open(p, 0);
                                return;
                            }
                            plugin.equipArmorFromInventory(p, view.slot());
                            equipment(p, petId);
                        }, "§7点击从背包装备" + view.label(), "§8会自动使用背包中第一件对应护甲");
            }
        }
        if (equippedCount > 0) {
            menu.button(31, new ItemStack(Material.CHEST), "§e卸下全部盔甲", () -> {
                if (!stillActive(p, c)) {
                    open(p, 0);
                    return;
                }
                for (var view : ARMOR_VIEWS) plugin.unequipArmor(p, view.slot());
                equipment(p, petId);
            }, "§7把伙伴当前穿着的 §f" + equippedCount + " §7件盔甲放回背包");
        } else {
            menu.button(31, new ItemStack(Material.GRAY_DYE), "§8尚未装备盔甲", null,
                    "§7点击上面的空槽从背包装备",
                    "§8也支持手持护甲右键伙伴快速穿戴");
        }
        menu.button(48, new ItemStack(Material.ARROW), "§b返回伙伴面板", () -> companion(p, petId),
                "§7返回伙伴交互面板");
        menu.button(49, new ItemStack(Material.BARRIER), "§c关闭面板", p::closeInventory);
        p.openInventory(menu.inv);
    }

    private void reopenCompanion(Player p, String petId) {
        if (plugin.active(p.getUniqueId()).isPresent()) companion(p, petId);
        else open(p, 0);
    }

    private void open(Player p, int page, Filter filter) {
        var list = pets.values().stream()
                .filter(d -> switch (filter) {
                    case ALL -> true;
                    case FAVORITES -> plugin.owned(p,d.id()) && plugin.favorite(p,d.id());
                    case MOUNTS -> plugin.owned(p,d.id()) && d.mountable();
                })
                .sorted(Comparator.comparing((Definition d) -> filter == Filter.ALL && !plugin.owned(p,d.id())))
                .toList();
        int pages = Math.max(1, (list.size() + 27) / 28);
        int index = Math.min(page, pages - 1);
        var menu = new PetMenu("§3§l" + filter.title + "  §8·  " + (index + 1) + " / " + pages, pets);
        var current = plugin.active(p.getUniqueId()).orElse(null);
        int ownedCount = (int) list.stream().filter(d -> plugin.owned(p,d.id())).count();
        for (var tab : Filter.values()) {
            var icon = new ItemStack(tab.icon);
            if (tab == filter) icon.editMeta(meta -> meta.setEnchantmentGlintOverride(true));
            String count = switch (tab) {
                case ALL -> "§f已拥有 " + ownedCount + " §7/ §f共 " + list.size() + " 只";
                case FAVORITES -> "§f收藏 " + list.size() + " 只";
                case MOUNTS -> "§f可用坐骑 " + list.size() + " 只";
            };
            menu.button(tab.slot, icon, (tab == filter ? "§b◆ " : "§7") + tab.title,
                    () -> open(p,0,tab), tab == filter ? count : "§e点击切换");
        }
        if (list.isEmpty()) {
            String emptyTitle;
            String emptyHint;
            Runnable emptyAction;
            switch (filter) {
                case FAVORITES -> {
                    emptyTitle = "§e还没有收藏";
                    emptyHint = "§7打开任一伙伴详情，点击星星即可收藏";
                    emptyAction = () -> open(p,0);
                }
                case MOUNTS -> {
                    emptyTitle = "§7暂无可用坐骑";
                    emptyHint = "§7解锁可骑乘伙伴后会显示在这里";
                    emptyAction = () -> open(p,0);
                }
                default -> {
                    emptyTitle = "§7暂无伙伴";
                    emptyHint = "§7请管理员在 Pets 目录添加配置";
                    emptyAction = null;
                }
            }
            menu.button(22, new ItemStack(Material.MAP), emptyTitle, emptyAction, emptyHint);
        }
        for (int i = 0; i < 28 && i + index * 28 < list.size(); i++) {
            var d = list.get(i + index * 28);
            boolean owned = plugin.owned(p,d.id());
            boolean favorite = plugin.favorite(p,d.id());
            boolean here = current != null && current.pet().id().equals(d.id());
            int slot = 10 + (i / 7) * 9 + i % 7;
            var progress = plugin.progress(p, d.id()).orElseThrow();
            var unlockedModels = d.growth().unlockedModels(progress.level(), d.model());
            int totalModels = d.growth().unlockedModels(d.growth().stages().size(), d.model()).size();
            var icon = items.icon(d.customIcon(), d.icon(), d.modelData());
            if (here) icon.editMeta(m -> m.setEnchantmentGlintOverride(true));
            var lore = new ArrayList<String>();
            lore.add(here ? (current.fighting() ? "§c战斗中" : current.riding() ? "§b骑乘中"
                    : current.following() ? "§a正在跟随" : "§e原地待命") : plugin.requirement(p,d));
            lore.add(owned ? "§c♥ §f" + (int)progress.maxHealth() + "   §eLv." + progress.level()
                    + "   §d亲密度 §f" + plugin.affinity(p,d.id())
                    : "§c基础生命 §f" + (int)progress.maxHealth() + "   §8· §7初始等级 §fLv." + progress.level());
            lore.add("§d外观收藏 §f" + unlockedModels.size() + " / " + totalModels);
            lore.add("");
            if (owned) {
                lore.add("§e左键 §7查看详情");
                lore.add("§b右键 §7" + (here ? "收回" : "召唤"));
            } else {
                lore.add("§8尚未拥有，可在详情页查看能力");
                lore.add("§e左键 §7查看图鉴");
            }
            menu.button(slot, icon, (favorite ? "§e★ " : "") + (here ? "§a◆ " : owned ? "§f" : "§7")
                    + plugin.displayName(p,d.id()), () -> details(p, d, index, 0, filter), lore.toArray(String[]::new));
            if (owned || here) menu.actions.put(slot + 54, () -> {
                p.closeInventory();
                if (stillActive(p,current) && here) plugin.revoke(p);
                else if (!here) plugin.spawn(p,d.id());
            });
        }
        if (index > 0) menu.button(46, new ItemStack(Material.ARROW), "§b上一页", () -> open(p,index-1,filter));
        if (index+1 < pages) menu.button(52, new ItemStack(Material.ARROW), "§b下一页", () -> open(p,index+1,filter));
        menu.button(49, new ItemStack(Material.BARRIER), "§c关闭", p::closeInventory);
        if (current != null) menu.button(48, new ItemStack(Material.COMPASS), "§a" + current.displayName(),
                () -> details(p,pets.get(current.pet().id()),index,0,filter), "§7管理当前伙伴");
        p.openInventory(menu.inv);
    }

    private void details(Player p, Definition d, int page, int skillsPage, Filter filter) {
        var menu = new PetMenu("§3§l伙伴详情  §8·  " + plugin.displayName(p,d.id()), pets);
        var c = plugin.active(p.getUniqueId()).orElse(null);
        boolean here = c != null && c.pet().id().equals(d.id());
        boolean owned = plugin.owned(p,d.id());
        var progress = plugin.progress(p, d.id()).orElseThrow();
        var stage = d.growth().stages().get(progress.level() - 1);
        var unlockedModels = d.growth().unlockedModels(progress.level(), d.model());
        var allModels = d.growth().unlockedModels(d.growth().stages().size(), d.model());
        long wait = Math.max(0, (plugin.respawnAt(p,d) - System.currentTimeMillis() + 999) / 1000);
        int filled = progress.nextThreshold() < 0 ? 10 : (int) (10L * (progress.experience() - progress.threshold())
                / (progress.nextThreshold() - progress.threshold()));
        String meter = Text.progressBar(filled, 10);
        String status = !owned ? "§c尚未解锁"
                : here ? (c.fighting() ? "§c正在战斗" : c.riding() ? "§b骑乘中" : c.following() ? "§a正在跟随" : "§e原地待命")
                : wait > 0 ? "§e休息中 · " + wait + " 秒" : "§7等待召唤";
        menu.button(11, new ItemStack(Material.EXPERIENCE_BOTTLE), "§eLv." + progress.level() + "  " + progress.name(), null,
                meter, progress.nextThreshold() < 0 ? "§a已满级" : "§7经验 §f" + progress.experience() + " / " + progress.nextThreshold(),
                "§7击败敌怪 §a+" + d.growth().killXp() + " §7经验");
        menu.button(15, new ItemStack(Material.CLOCK), "§b伙伴状态", null,
                status,
                plugin.requirement(p,d),
                "§7每秒恢复 §c" + stage.regeneration() + " ♥",
                d.combat().enabled() ? "§c战斗协助 §f伤害 " + Text.number(d.combat().damage() * stage.damageMultiplier())
                        + " §7· §f范围 " + Text.number(d.combat().range()) + " 格"
                        : "§7战斗协助 §8未启用");
        var lore = new ArrayList<Component>();
        for (String line : d.description()) lore.add(PetMenu.legacy(line));
        if (!lore.isEmpty()) lore.add(Component.empty());
        if (!owned) lore.add(PetMenu.legacy("§c尚未解锁"));
        lore.add(PetMenu.legacy("§c♥ §f" + (here ? Math.ceil(c.health()) + " / " : "") + progress.maxHealth()));
        lore.add(PetMenu.legacy("§d亲密度 §f" + plugin.affinity(p,d.id()) + " / 100"));
        lore.add(PetMenu.legacy("§d外观收藏 §f" + unlockedModels.size() + " / " + allModels.size() + " §7· §f"
                + String.join("、", unlockedModels.stream().map(id -> id.isBlank() ? "原版" : id).toList())));
        lore.add(PetMenu.legacy("§7跟随距离 §f" + Text.number(d.distance()) + " 格"));
        if (d.food().isBlank()) {
            lore.add(PetMenu.legacy("§7无需喂食"));
        } else {
            lore.add(PetMenu.legacy("§7右键伙伴打开面板，使用 ").append(items.displayName(d.food()))
                    .append(PetMenu.legacy(" §7喂食")));
        }
        menu.buttonComponents(13, items.icon(d.customIcon(), d.icon(), d.modelData()),
                (owned ? "§b" : "§7") + plugin.displayName(p,d.id()), null, lore);
        boolean favorite = plugin.favorite(p,d.id());
        if (owned || favorite)
            menu.button(42, new ItemStack(favorite ? Material.NETHER_STAR : Material.GLOWSTONE_DUST),
                favorite ? "§e★ 取消收藏" : "§e☆ 加入收藏", () -> {
                    if (plugin.setFavorite(p,d.id(),!favorite))
                        p.playSound(p.getLocation(), "ui.button.click", 0.5f, favorite ? 0.8f : 1.3f);
                    details(p,d,page,skillsPage,filter);
                }, owned ? "§7收藏的伙伴可在图鉴星标页找到" : "§7当前已失去使用权限，可取消收藏");
        if (owned) menu.button(22, new ItemStack(here ? Material.LEAD : Material.ENDER_PEARL),
                here ? "§6收回伙伴" : "§a召唤伙伴", () -> {
                    p.closeInventory();
                    if (!here) plugin.spawn(p,d.id());
                    else if (stillActive(p,c)) plugin.revoke(p);
                });
        else menu.button(22, new ItemStack(Material.BARRIER), "§c尚未解锁", null,
                plugin.requirement(p,d), "§7获得授权后即可召唤伙伴");
        if (here) {
            menu.button(20, new ItemStack(c.following() ? Material.OAK_FENCE : Material.FEATHER),
                    c.following() ? "§e原地待命" : "§a恢复跟随", () -> {
                        if (stillActive(p,c)) plugin.follow(p,!c.following());
                        details(p,d,page,skillsPage,filter);
                    }, "§7当前状态  " + (c.following() ? "§a跟随" : "§e待命"));
            menu.button(24, new ItemStack(Material.ENDER_PEARL), "§b回到身边", () -> {
                if (stillActive(p,c) && plugin.recall(p)) p.closeInventory();
                else p.sendMessage("§e暂时无法召回，请稍后再试");
            }, "§7传送到你身边并恢复跟随");
            if (d.mountable()) menu.button(38, new ItemStack(Material.SADDLE),
                    c.riding() ? "§e离开坐骑" : "§a骑乘伙伴", () -> {
                        p.closeInventory();
                        if (!stillActive(p,c)) return;
                        if (c.riding()) plugin.dismount(p);
                        else if (!plugin.mount(p)) p.sendMessage("§e请靠近伙伴，并检查驾驶座和骑乘权限");
                    }, "§7请在伙伴 5 格内操作");
            menu.button(40, new ItemStack(Material.NAME_TAG), "§e给伙伴起名", () -> {
                p.closeInventory();
                p.sendMessage(net.kyori.adventure.text.Component.text("点击这里输入新的伙伴名，输入 - 可恢复默认名字")
                        .clickEvent(net.kyori.adventure.text.event.ClickEvent.suggestCommand("/pets name ")));
            }, "§7点击后在聊天栏输入，最多 16 个字符");
        }
        var signals = d.skills().keySet().stream().filter(k -> k.startsWith("Signals.")).toList();
        for (int i = 0; i < 7 && i + skillsPage * 7 < signals.size(); i++) {
            String key = signals.get(i + skillsPage * 7);
            String signal = key.substring(8);
            long remaining = here ? plugin.skillCooldownRemaining(p, signal) : 0L;
            int totalCooldown = plugin.skillCooldownTicks(p, signal);
            var skillLore = new ArrayList<String>();
            if (here) {
                skillLore.add("§e点击施放");
                if (remaining > 0) skillLore.add("§c冷却中 · 剩余 §f" + Text.number(remaining / 20.0) + " §c秒");
                else skillLore.add(totalCooldown > 0
                        ? "§7冷却 §f" + Text.number(totalCooldown / 20.0) + " §7秒" : "§7无冷却");
            } else {
                skillLore.add(owned ? "§7召唤后可用" : "§c解锁后可用");
            }
            menu.button(28+i, new ItemStack(Material.AMETHYST_SHARD), "§d✦ " + key.substring(8), () -> {
                if (here && stillActive(p,c)) {
                    p.closeInventory();
                    plugin.cast(p, signal);
                } else p.sendMessage(owned ? "§e请先召唤该伙伴并等待技能冷却" : "§c该伙伴尚未解锁");
            }, skillLore.toArray(String[]::new));
        }
        if (skillsPage > 0) menu.button(46,new ItemStack(Material.ARROW),"§b上一组技能",()->details(p,d,page,skillsPage-1,filter));
        if (signals.size() > (skillsPage+1)*7) menu.button(52,new ItemStack(Material.ARROW),"§b下一组技能",()->details(p,d,page,skillsPage+1,filter));
        menu.button(49,new ItemStack(Material.BOOK),"§b返回图鉴",()->open(p,page,filter));
        p.openInventory(menu.inv);
    }

    @EventHandler public void click(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof PetMenu menu)) return;
        e.setCancelled(true);
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= 54 || !(e.isLeftClick() || e.isRightClick())) return;
        var action = menu.actions.getOrDefault(e.isRightClick() ? slot+54 : slot, menu.actions.get(slot));
        if (action == null) return;
        Player p = (Player) e.getWhoClicked();
        var snapshot = menu.catalog;
        Bukkit.getScheduler().runTask(plugin.plugin(), () -> {
            if (!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder() != menu) return;
            if (!p.hasPermission("liupets.use")) { p.closeInventory(); return; }
            if (snapshot != pets) open(p,0);
            else action.run();
        });
    }

    @EventHandler public void drag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof PetMenu) e.setCancelled(true);
    }

}
