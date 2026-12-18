package cn.liu.pets.command;

import cn.liu.pets.api.LiuPetsAPI;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

public final class RewardCommand {
    public static final List<String> COMMANDS = List.of("unlock", "lock", "xp", "check");

    private RewardCommand() {}

    public static boolean handle(LiuPetsAPI api, CommandSender sender, String[] args) {
        if (args.length == 0) return false;
        String operation = args[0].toLowerCase(Locale.ROOT);
        if (!COMMANDS.contains(operation)) return false;
        if (!sender.hasPermission("liupets.admin")) {
            sender.sendMessage("§c没有管理权限");
            return true;
        }
        boolean xp = operation.equals("xp");
        if (args.length != (xp ? 4 : 3)) {
            sender.sendMessage("§e/pets " + operation + " <在线玩家> <宠物ID>" + (xp ? " <经验值>" : ""));
            return true;
        }
        var player = Bukkit.getPlayerExact(args[1]);
        if (player == null) {
            sender.sendMessage("§c找不到在线玩家 " + args[1]);
            return true;
        }
        String id = args[2];
        var progress = api.progress(player, id);
        if (progress.isEmpty()) {
            sender.sendMessage("§c找不到宠物 " + id);
            return true;
        }
        String result = switch (operation) {
            case "unlock" -> api.unlock(player, id) ? "已永久授权" : "已有永久授权";
            case "lock" -> {
                if (!api.lock(player, id)) yield "没有单独发放的授权";
                yield api.owned(player,id) ? "已撤销授权，公开配置或权限仍允许使用" : "已撤销授权";
            }
            case "xp" -> {
                try {
                    int amount = Integer.parseInt(args[3]);
                    if (amount <= 0) yield "经验必须为正整数";
                    yield api.grantExperience(player,id,amount)
                            ? "当前累计经验 " + api.progress(player,id).orElseThrow().experience() : "已达到最高等级";
                } catch (NumberFormatException e) {
                    yield "经验必须为正整数";
                }
            }
            default -> {
                var active = api.active(player.getUniqueId()).orElse(null);
                boolean here = active != null && active.pet().id().equals(id);
                String model = here ? api.currentModel(active.entity()) : "";
                yield "永久授权 " + (api.granted(player,id) ? "有" : "无")
                        + "  归属 " + (api.owned(player,id) ? "已解锁" : "未解锁")
                        + "  召唤条件 " + (api.available(player,id) ? "满足" : "未满足")
                        + "  Lv." + progress.get().level() + "  经验 " + progress.get().experience()
                        + "  亲密度 " + api.affinity(player,id)
                        + "  外观 " + (here ? (model.isBlank() ? "原版" : model) : "未召唤")
                        + "  战斗 " + (here && active.fighting() ? "是" : "否");
            }
        };
        sender.sendMessage("§b" + player.getName() + " §7· §f" + id + " §7· §e" + result);
        return true;
    }
}
