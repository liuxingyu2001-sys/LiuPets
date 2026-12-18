package cn.liu.pets.command;

import cn.liu.pets.api.LiuPetsAPI;
import cn.liu.pets.runtime.PetService;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Parses `/pets` commands and delegates all game actions to the runtime service. */
public final class PetCommand implements TabExecutor {
    private final PetService service;
    private final LiuPetsAPI api;

    public PetCommand(PetService service) {
        this.service = service;
        this.api = service;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (RewardCommand.handle(api, sender, args)) return true;
        if (args.length == 1 && args[0].equalsIgnoreCase("help")) {
            sendHelp(sender);
        } else if (args.length == 1 && (args[0].equalsIgnoreCase("reload") || args[0].equalsIgnoreCase("validate"))
                && sender.hasPermission("liupets.admin")) {
            service.reloadConfig(sender, args[0].equalsIgnoreCase("validate"));
        } else if (args.length == 1 && args[0].equalsIgnoreCase("doctor") && sender.hasPermission("liupets.admin")) {
            service.doctor(sender);
        } else if (sender instanceof Player player) {
            var active = api.active(player.getUniqueId()).orElse(null);
            if (args.length == 0) api.openMenu(player);
            else if (args[0].equalsIgnoreCase("favorites")) service.openFavorites(player);
            else if (args[0].equalsIgnoreCase("info")) {
                String id = args.length == 2 ? args[1] : active == null ? "" : active.pet().id();
                if (!api.openDetails(player, id)) player.sendMessage("§e请用 /pets info <宠物 ID> 查看图鉴详情");
            } else if (args[0].equalsIgnoreCase("mount")) {
                if (!api.mount(player)) player.sendMessage("§e请靠近已召唤的坐骑，并检查驾驶座和骑乘权限");
            } else if (args[0].equalsIgnoreCase("dismount")) {
                if (!api.dismount(player)) player.sendMessage("§7当前没有骑乘伙伴");
            } else if (args[0].equalsIgnoreCase("revoke")) {
                player.sendMessage(api.revoke(player) ? "§a已收回伙伴" : "§7尚未召唤伙伴");
            } else if (args[0].equalsIgnoreCase("recall")) {
                player.sendMessage(api.recall(player) ? "§a伙伴已回到身边" : "§e请先召唤伙伴，召回间隔为 2 秒");
            } else if (args[0].equalsIgnoreCase("stay") || args[0].equalsIgnoreCase("follow")) {
                boolean enabled = args[0].equalsIgnoreCase("follow");
                player.sendMessage(api.follow(player, enabled)
                        ? (enabled ? "§a伙伴已开始跟随" : "§e伙伴将原地待命") : "§7尚未召唤伙伴");
            } else if (args[0].equalsIgnoreCase("name")) {
                if (active == null) player.sendMessage("§e请先召唤伙伴");
                else if (args.length < 2) player.sendMessage("§e/pets name <新名字>  §7用 - 恢复默认名字");
                else {
                    String name = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                    boolean renamed = api.rename(player, active.pet().id(), name.equals("-") ? "" : name);
                    player.sendMessage(renamed ? "§a伙伴名字已改为 " + api.displayName(player, active.pet().id())
                            : "§c名字限 1 至 16 个字符，不支持颜色代码和控制字符");
                }
            } else if (args.length == 2 && args[0].equalsIgnoreCase("spawn")) {
                api.spawn(player, args[1]);
            } else if (args[0].equalsIgnoreCase("skill")) {
                if (active == null) player.sendMessage("§e请先召唤伙伴");
                else if (args.length != 2 || !active.pet().signals().contains(args[1]))
                    player.sendMessage(active.pet().signals().isEmpty() ? "§7该伙伴没有手动技能"
                            : "§e可用技能 §f" + String.join("§7、§f", active.pet().signals()));
                else api.cast(player, args[1]);
            } else player.sendMessage("§e未知指令，输入 §b/pets help §e查看用法");
        }
        return true;
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("§3✦ §bLiuPets 指令");
        sender.sendMessage("§b/pets §7· 打开伙伴图鉴");
        sender.sendMessage("§b右键伙伴 §7· 打开专属交互面板");
        sender.sendMessage("§b左键 / 潜行右键伙伴 §7· 触发互动技能  §8潜行并手持食物右键 · 快速喂食");
        sender.sendMessage("§b手持原版盔甲右键伙伴 §7· 快速穿戴  §8在伙伴面板中管理装备");
        sender.sendMessage("§b/pets spawn <ID> §7· 召唤伙伴  §b/pets revoke §7· 收回");
        sender.sendMessage("§b/pets stay §7· 原地待命  §b/pets follow §7· 恢复跟随  §b/pets recall §7· 召回");
        sender.sendMessage("§b/pets mount §7· 骑乘  §b/pets dismount §7· 下坐骑");
        sender.sendMessage("§b/pets skill [名称] §7· 查看或施放伙伴技能");
        sender.sendMessage("§b/pets name <名称> §7· 改名，使用 - 恢复默认名字");
        sender.sendMessage("§b/pets info [ID] §7· 伙伴详情  §b/pets favorites §7· 我的收藏");
        if (!sender.hasPermission("liupets.admin")) return;
        sender.sendMessage("§e管理指令");
        sender.sendMessage("§b/pets validate §7· 检查配置  §b/pets reload §7· 应用配置");
        sender.sendMessage("§b/pets doctor §7· 诊断配置、联动插件与存储状态");
        sender.sendMessage("§b/pets unlock|lock <玩家> <ID> §7· 发放或撤销直接授权");
        sender.sendMessage("§b/pets xp <玩家> <ID> <数量> §7· 发放经验");
        sender.sendMessage("§b/pets check <玩家> <ID> §7· 查看授权、条件与成长");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 0 || args.length > 3) return List.of();
        boolean admin = sender.hasPermission("liupets.admin");
        List<String> choices = new ArrayList<>();
        if (args.length == 1) {
            choices.addAll(List.of("help", "info", "favorites", "mount", "dismount", "spawn",
                    "revoke", "skill", "name", "stay", "follow", "recall"));
            if (admin) {
                choices.add("reload");
                choices.add("validate");
                choices.add("doctor");
                choices.addAll(RewardCommand.COMMANDS);
            }
        } else if (admin && RewardCommand.COMMANDS.contains(args[0].toLowerCase(Locale.ROOT))) {
            if (args.length == 2) {
                for (Player target : Bukkit.getOnlinePlayers())
                    if (!(sender instanceof Player viewer) || viewer.canSee(target)) choices.add(target.getName());
            } else choices.addAll(service.petIds());
        } else if (!(sender instanceof Player player) || args.length != 2) {
            return List.of();
        } else if ("info".equalsIgnoreCase(args[0])) {
            choices.addAll(service.petIds());
        } else if ("spawn".equalsIgnoreCase(args[0])) {
            for (var pet : api.catalog()) if (api.owned(player, pet.id())) choices.add(pet.id());
        } else if ("skill".equalsIgnoreCase(args[0])) {
            api.active(player.getUniqueId()).ifPresent(state -> choices.addAll(state.pet().signals()));
        }
        String prefix = args[args.length - 1];
        return choices.stream().filter(s -> s.regionMatches(true, 0, prefix, 0, prefix.length())).toList();
    }
}
