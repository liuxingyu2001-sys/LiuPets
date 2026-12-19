package cn.liu.pets.runtime;

import cn.liu.pets.api.LiuPetsAPI;
import cn.liu.pets.api.PetChangeEvent;
import static cn.liu.pets.api.PetChangeEvent.Action;
import cn.liu.pets.config.*;
import cn.liu.pets.integration.*;
import cn.liu.pets.integration.mythic.MythicPetBridge;
import cn.liu.pets.model.*;
import cn.liu.pets.storage.PetDataStore;
import cn.liu.pets.ui.PetMenus;
import cn.liu.pets.util.Text;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.plugin.java.JavaPlugin;
import java.nio.file.Path;
import java.util.*;
import java.util.logging.*;

public final class PetService implements LiuPetsAPI {
    public static final List<EquipmentSlot> ARMOR_SLOTS = List.of(
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
    private final JavaPlugin plugin;
    private final Logger log;
    final PetMenus menus;
    final PetDataStore data;
    private LevelGate levels;
    PetPlaceholders placeholders;

    public PetService(JavaPlugin plugin) {
        this.plugin = plugin;
        this.log = plugin.getLogger();
        this.data = new PetDataStore(plugin);
        this.menus = new PetMenus(this);
    }
    static PetInfo info(Definition d) {
        return new PetInfo(d.id(), d.name(), d.model(), d.mountable(), d.health(),
                d.skills().keySet().stream().filter(k -> k.startsWith("Signals.")).map(k -> k.substring(8)).toList());
    }

    ActivePet snapshot(Companion c) {
        return new ActivePet(c.owner.getUniqueId(), c.mob.getUniqueId(), c.info, c.mob.getHealth(), bond(c.owner,c.pet), c.progress, c.name, c.following, c.riding(), c.fight.engaged());
    }

    public Optional<Progress> progress(Player player, String id) {
        return Optional.ofNullable(pets.get(id)).map(d -> data.progress(player, d));
    }

    public boolean grantExperience(Player player, String id, int amount) {
        var d = pets.get(id);
        if (d == null || amount <= 0) return false;
        var before = data.progress(player, d);
        if (before.nextThreshold() < 0) return false;
        data.grantExperience(player, d, before.experience(), amount);
        var after = data.progress(player, d);
        var c = active.get(player.getUniqueId());
        if (c != null && c.pet == d) {
            c.progress = after;
            if (after.level() > before.level() && c.mob.isValid()) {
                double ratio = c.mob.getHealth() / c.mob.getMaxHealth();
                c.mob.setMaxHealth(after.maxHealth());
                c.mob.setHealth(Math.min(c.mob.getMaxHealth(), ratio * c.mob.getMaxHealth()));
                applyStageModel(c, d.growth().modelAt(after.level(), d.model()));
                SkillPlan.hearts(c.mob);
                c.fire("LevelUp");
            }
        }
        if (after.level() > before.level()) {
            player.sendMessage("§6✦ " + d.name() + " §e成长至 " + after.name() + " §7Lv." + after.level());
            publish(player,Action.LEVEL_UP,d,null,Integer.toString(after.level()));
            player.playSound(player.getLocation(), "entity.player.levelup", 0.7f, 1.2f);
        }
        return true;
    }

    public List<PetInfo> catalog() { return pets.values().stream().map(PetService::info).toList(); }
    public Optional<ActivePet> active(UUID owner) { return Optional.ofNullable(active.get(owner)).map(this::snapshot); }
    public Optional<ActivePet> fromEntity(UUID id) { return Optional.ofNullable(entities.get(id)).map(this::snapshot); }
    public double combatDamage(UUID entity) {
        var companion = entities.get(entity);
        return companion == null ? 0 : companion.effectiveDamage();
    }
    public String currentModel(UUID entity) {
        var companion = entities.get(entity);
        return companion == null ? "" : companion.modelId;
    }

    private final Set<UUID> spawning = new HashSet<>();
    private boolean clearing;
    private boolean mythicBridgeWarned;

    private void publish(Player owner, Action action, Definition pet, UUID entity, String detail) {
        Bukkit.getPluginManager().callEvent(new PetChangeEvent(owner, action, pet.id(), entity, detail));
    }

    public boolean granted(Player player, String id) {
        var d = pets.get(id);
        return d != null && data.granted(player,d);
    }

    public boolean owned(Player player, String id) {
        var d = pets.get(id);
        return d != null && (d.allowed(player) || data.granted(player,d));
    }

    public boolean unlock(Player player, String id) {
        var d = pets.get(id);
        if (d == null || data.granted(player,d)) return false;
        data.setGranted(player,d);
        player.sendMessage("§6✦ 新伙伴已解锁  §f" + d.name() + "  §7使用 /pets 查看");
        publish(player,Action.UNLOCK,d,null,"");
        return true;
    }

    public boolean lock(Player player, String id) {
        var d = pets.get(id);
        if (d == null || !data.granted(player,d)) return false;
        data.clearGranted(player,d);
        var current = active.get(player.getUniqueId());
        if (current != null && current.pet == d && !owned(player,id)) remove(player,"LOCK");
        publish(player,Action.LOCK,d,null,"");
        return true;
    }

    public String requirement(Player player, Definition d) {
        if (!owned(player, d.id())) return "§7需要权限 §f" + d.permission();
        if (d.level() == 0) return "§a已解锁";
        int value = levels.current(player, d.skill());
        if (value < 0) return "§cmcMMO 等级暂不可用";
        return (value >= d.level() ? "§a✓ " : "§e需提升 ") + LevelGate.skillName(d.skill()) + " " + value + " / " + d.level();
    }

    public boolean available(Player player, String id) {
        var d = pets.get(id);
        return d != null && player.hasPermission("liupets.use") && owned(player,id)
                && levels.allows(player,d.skill(),d.level());
    }

    public boolean spawn(Player player, String id) {
        return summon(player, pets.get(id));
    }

    public String displayName(Player player, String id) {
        var d = pets.get(id);
        if (d == null) return "";
        return data.displayName(player, d);
    }

    public boolean rename(Player player, String id, String name) {
        if (name == null || !available(player,id)) return false;
        var d = pets.get(id);
        if (!name.isEmpty()) {
            if (name.isBlank() || name.codePointCount(0, name.length()) > 16
                    || name.codePoints().anyMatch(ch -> ch == '§' || Character.isISOControl(ch)
                    || Character.getType(ch) == Character.FORMAT)) return false;
        }
        data.rename(player, d, name);
        var c = active.get(player.getUniqueId());
        if (c != null && c.pet == d) {
            c.name = displayName(player,id);
            c.mob.setCustomName(c.name);
            if (placeholders != null) placeholders.publish(snapshot(c));
        }
        publish(player,Action.RENAME,d,null,displayName(player,id));
        return true;
    }

    public boolean follow(Player player, boolean enabled) {
        var c = active.get(player.getUniqueId());
        if (c == null || !c.mob.isValid()) return false;
        if (!enabled) {
            c.fight.stop(c.mob);
            c.follow.stop(c.mob);
        }
        c.following = enabled;
        if (placeholders != null) placeholders.publish(snapshot(c));
        return true;
    }

    public boolean recall(Player player) {
        var c = active.get(player.getUniqueId());
        if (c == null || c.riding() || player.isDead() || !c.mob.isValid() || tick < c.nextRecall) return false;
        c.fight.stop(c.mob);
        c.follow.stop(c.mob);
        if (!c.mob.teleport(player.getLocation())) return false;
        c.nextRecall = tick + recallCooldown(bond(player, c.pet));
        return follow(player,true);
    }

    /** Higher affinity shortens the trust recall cooldown (ticks). */
    public int recallCooldown(int bond) {
        if (bond >= 75) return 10;
        if (bond >= 50) return 20;
        if (bond >= 25) return 30;
        return 40;
    }

    /** Higher affinity makes a successful feeding restore more health. */
    public int feedHealing(int bond) {
        if (bond >= 75) return 12;
        if (bond >= 50) return 8;
        if (bond >= 25) return 6;
        return 4;
    }

    public boolean mount(Player player) {
        var c = active.get(player.getUniqueId());
        if (c == null || !c.pet.mountable() || !available(player,c.pet.id()) || !c.mob.isValid()
                || player.isDead() || player.isInsideVehicle() || player.getWorld() != c.mob.getWorld()
                || player.getLocation().distanceSquared(c.mob.getLocation()) > 25
                || !c.mob.getLocation().getBlock().isPassable()
                || !c.mob.getLocation().add(0,1,0).getBlock().isPassable()) return false;
        if (!c.pet.mountPermission().isBlank() && !player.hasPermission(c.pet.mountPermission())) return false;
        c.mob.getPathfinder().stopPathfinding();
        if (!c.model.mount(player)) return false;
        c.fight.stop(c.mob);
        c.follow.stop(c.mob);
        return true;
    }

    public boolean dismount(Player player) {
        var c = active.get(player.getUniqueId());
        return c != null && c.model.dismount(player);
    }

    public boolean revoke(Player player) {
        if (!active.containsKey(player.getUniqueId())) return false;
        remove(player,"REVOKE");
        return true;
    }

    public boolean cast(Player player, String signal) {
        var c = active.get(player.getUniqueId());
        if (c == null) return false;
        String key = "Signals." + signal;
        if (!c.plan.enabled(key)) return false;
        int unlockLevel = c.plan.unlockLevel(key);
        if (c.progress.level() < unlockLevel) {
            player.sendActionBar(Component.text("✦ " + signal + " 需要 Lv." + unlockLevel + " 解锁", NamedTextColor.RED));
            return false;
        }
        long remaining = c.cooldownRemaining(key);
        if (remaining > 0) {
            player.sendActionBar(Component.text("✦ " + signal + " 冷却中 · 剩余 "
                    + Text.number(remaining / 20.0) + " 秒", NamedTextColor.YELLOW));
            return false;
        }
        if (c.casting) {
            player.sendActionBar(Component.text("伙伴正在施放其他技能，请稍候", NamedTextColor.YELLOW));
            return false;
        }
        if (!available(player, c.pet.id())) {
            player.sendActionBar(Component.text("伙伴当前不可用", NamedTextColor.RED));
            return false;
        }
        if (!c.fire(key)) {
            player.sendActionBar(Component.text("技能暂时无法施放", NamedTextColor.YELLOW));
            return false;
        }
        publish(player,Action.SKILL,c.pet,null,signal);
        int cooldown = c.plan.cooldown(key);
        player.sendActionBar(cooldown > 0
                ? Component.text("✦ " + signal + " 已施放 · 冷却 " + Text.number(cooldown / 20.0) + " 秒",
                        NamedTextColor.AQUA)
                : Component.text("✦ " + signal + " 已施放", NamedTextColor.AQUA));
        return true;
    }

    public long skillCooldownRemaining(Player player, String signal) {
        var c = active.get(player.getUniqueId());
        return c == null ? 0L : c.cooldownRemaining("Signals." + signal);
    }

    public int skillCooldownTicks(Player player, String signal) {
        var c = active.get(player.getUniqueId());
        return c == null ? 0 : c.plan.cooldown("Signals." + signal);
    }

    /** Casts the configured Interact skill from a UI button. */
    public boolean interact(Player player) {
        var c = active.get(player.getUniqueId());
        return c != null && useInteract(c);
    }

    public long interactCooldownRemaining(Player player) {
        var c = active.get(player.getUniqueId());
        return c == null ? 0L : c.cooldownRemaining("Interact");
    }

    public int interactCooldownTicks(Player player) {
        var c = active.get(player.getUniqueId());
        return c == null ? 0 : c.plan.cooldown("Interact");
    }

    /** Shared path for left-click and shift-right-click interaction skills. */
    boolean useInteract(Companion c) {
        String key = "Interact";
        if (!c.plan.enabled(key)) return false;
        long remaining = c.cooldownRemaining(key);
        if (remaining > 0) {
            c.owner.sendActionBar(Component.text("✦ 互动技能冷却中 · 剩余 "
                    + Text.number(remaining / 20.0) + " 秒", NamedTextColor.YELLOW));
            return false;
        }
        return c.fire(key);
    }

    public int affinity(Player player, String id) {
        return pets.containsKey(id) ? bond(player,pets.get(id)) : 0;
    }

    public boolean setAffinity(Player player, String id, int value) {
        if (!pets.containsKey(id) || value < 0 || value > 100) return false;
        data.setBond(player, pets.get(id), value);
        var c = active.get(player.getUniqueId());
        if (placeholders != null && c != null && c.pet == pets.get(id)) placeholders.publish(snapshot(c));
        return true;
    }

    public boolean favorite(Player player, String id) {
        var d = pets.get(id);
        return d != null && data.favorite(player, d);
    }

    public boolean setFavorite(Player player, String id, boolean enabled) {
        var d = pets.get(id);
        if (d == null || (enabled && !owned(player,id)) || favorite(player,id) == enabled) return false;
        data.setFavorite(player, d, enabled);
        publish(player,Action.FAVORITE,d,null,Boolean.toString(enabled));
        return true;
    }

    public boolean openDetails(Player player, String id) {
        var d = pets.get(id);
        if (d == null || !player.hasPermission("liupets.use")) return false;
        menus.showDetails(player, d);
        return true;
    }

    public void openMenu(Player player) {
        if (player.hasPermission("liupets.use")) menus.open(player,0);
    }

    public void openFavorites(Player player) {
        if (player.hasPermission("liupets.use")) menus.favorites(player);
    }

    public Set<String> petIds() {
        return Collections.unmodifiableSet(pets.keySet());
    }


    private Map<String,Definition> pets = Map.of();
    final Map<UUID,Companion> active = new HashMap<>();
    final Map<UUID,Companion> entities = new HashMap<>();
    Map<String,SkillPlan> plans = Map.of();
    CraftEngineItems items;
    private List<String> lastConfigIssues = List.of();
    private List<Companion> roster = List.of();
    private boolean rosterChanged;
    long tick;

    public void start() {
        applyCatalog(PetCatalog.read(petsFolder()), null, false);
        for (var player : Bukkit.getOnlinePlayers()) data.load(player, pets);
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            var expansion = new PetPlaceholders();
            if (expansion.register()) placeholders = expansion;
        }
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            tick++;
            if (rosterChanged) {
                roster = List.copyOf(active.values());
                rosterChanged = false;
            }
            for (var c : roster) {
                if (active.get(c.owner.getUniqueId()) == c) c.update();
            }
        }, 1, 1);
    }

    public PetMenus menus() {
        return menus;
    }

    public org.bukkit.plugin.Plugin plugin() {
        return plugin;
    }

    private boolean reading;


    private Path petsFolder() {
        return plugin.getDataFolder().toPath().resolve("Pets");
    }

    public void reloadConfig(CommandSender sender, boolean validate) {
        if (reading) {
            sender.sendMessage("§e正在读取宠物配置，请稍候");
            return;
        }
        reading = true;
        Path folder = petsFolder();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            PetCatalog result;
            try {
                result = PetCatalog.read(folder);
            } catch (RuntimeException e) {
                result = new PetCatalog(Map.of(), List.of("加载失败 " + e.getMessage()));
            }
            PetCatalog catalog = result;
            if (!plugin.isEnabled()) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                try {
                    applyCatalog(catalog, sender, validate);
                } finally {
                    reading = false;
                }
            });
        });
    }

    private void applyCatalog(PetCatalog catalog, CommandSender sender, boolean validate) {
        var loaded = catalog.resolve();
        lastConfigIssues = List.copyOf(catalog.issues());
        if (!catalog.issues().isEmpty()) {
            catalog.issues().forEach(issue -> log.warning(issue));
            if (sender != null) {
                sender.sendMessage("§c发现 " + catalog.issues().size() + " 处配置问题，保留当前宠物。详见控制台");
                catalog.issues().stream().limit(5).forEach(issue -> sender.sendMessage("§e" + issue));
            }
            return;
        }
        if (validate) {
            sender.sendMessage("§a已检查 " + loaded.size() + " 份宠物配置，格式正确");
            return;
        }
        if (pets.equals(loaded)) {
            loaded = pets;
        } else {
            // Keep the same definition objects for running companions and their timers.
            var merged = new TreeMap<String,Definition>(String.CASE_INSENSITIVE_ORDER);
            loaded.forEach((id, next) -> {
                var previous = pets.get(id);
                merged.put(id, next.equals(previous) ? previous : next);
            });
            clearing = true;
            try {
                for (var c : List.copyOf(active.values())) {
                    if (merged.get(c.pet.id()) != c.pet) remove(c.owner,"CONFIG_CHANGED");
                }
            } finally {
                clearing = false;
            }
            loaded = Collections.unmodifiableMap(merged);
        }
        var mythic = new MythicSkills(log);
        Map<String,SkillPlan> compiled = new HashMap<>();
        loaded.forEach((id,d) -> compiled.put(id,new SkillPlan(d,mythic,log)));
        plans = Map.copyOf(compiled);
        for (var c : active.values()) c.plan = plans.get(c.pet.id());
        levels = new LevelGate(log);
        items = new CraftEngineItems(log);
        pets = loaded;
        menus.refresh(pets, items);
        if (sender != null && !data.reloadStorage()) {
            log.warning("存储配置重载失败，继续使用原存储方式");
        } else if (sender != null) {
            for (var player : Bukkit.getOnlinePlayers()) data.load(player, pets);
        }

        log.info("已加载 " + pets.size() + " 只宠物");
        if (sender != null) sender.sendMessage("§a已重载 " + pets.size() + " 只宠物");
    }

    public void shutdown() {
        clearPets();
        roster = List.of();
        if (placeholders != null) {
            placeholders.unregister();
            placeholders = null;
        }
        data.close();
    }

    private void clearPets() {
        clearing = true;
        try {
            for (var c : List.copyOf(active.values())) remove(c.owner, "CLEAR");
        } finally {
            clearing = false;
        }
    }

    public void doctor(CommandSender sender) {
        int warnings = 0;
        sender.sendMessage("§3✦ §bLiuPets Doctor §7· §f运行诊断");
        sender.sendMessage("§7宠物配置 §f" + pets.size() + " §7份 §8· §7最近检查问题 §f" + lastConfigIssues.size());
        if (pets.isEmpty()) {
            warnings++;
            sender.sendMessage("§c  - 没有加载到可用宠物配置，请检查 Pets 目录");
        }
        for (int i = 0; i < lastConfigIssues.size() && i < 3; i++) {
            warnings++;
            sender.sendMessage("§c  - 配置: " + lastConfigIssues.get(i));
        }
        if (lastConfigIssues.size() > 3) {
            warnings++;
            sender.sendMessage("§c  - 还有 " + (lastConfigIssues.size() - 3) + " 处配置问题，详见控制台");
        }
        boolean modelEngine = Bukkit.getPluginManager().isPluginEnabled("ModelEngine");
        boolean mythicMobs = Bukkit.getPluginManager().isPluginEnabled("MythicMobs");
        long modelPets = pets.values().stream()
                .filter(d -> !d.growth().modelAt(d.growth().stages().size(), d.model()).isBlank()).count();
        long mythicPets = pets.values().stream().filter(Definition::usesMythic).count();
        if (modelPets > 0 && !modelEngine) {
            warnings++;
            sender.sendMessage("§c  - " + modelPets + " 个宠物需要 ModelEngine，但插件未启用");
        }
        if (mythicPets > 0 && !mythicMobs) {
            warnings++;
            sender.sendMessage("§c  - " + mythicPets + " 个宠物调用 MythicMobs 技能，但插件未启用");
        }
        sender.sendMessage("§7联动插件 §fModelEngine " + availability(modelEngine)
                + " §8· §fMythicMobs " + availability(mythicMobs)
                + " §8· §fCraftEngine " + availability(Bukkit.getPluginManager().isPluginEnabled("CraftEngine"))
                + " §8· §fmcMMO " + availability(Bukkit.getPluginManager().isPluginEnabled("mcMMO"))
                + " §8· §fPlaceholderAPI " + availability(Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")));
        long modeled = active.values().stream().filter(c -> !c.modelId.isBlank()).count();
        long mythicActive = active.values().stream().filter(c -> c.mythicAttached).count();
        sender.sendMessage("§7运行伙伴 §f" + active.size() + " §7只 §8· §fModelEngine 外观 §f" + modeled
                + " §8· §fMythic 战斗上下文 §f" + mythicActive + " §8· §f需求模型/MM 的配置 §f"
                + modelPets + "/" + mythicPets);
        sender.sendMessage("§7存储后端 §f" + data.backendName() + " §8· §7配置类型 §f" + data.configuredType());
        if (!data.lastIssue().isBlank()) {
            warnings++;
            sender.sendMessage("§c  - 存储: " + data.lastIssue());
        } else {
            sender.sendMessage("§a  - 存储当前可用");
        }
        sender.sendMessage(warnings == 0 ? "§a诊断完成：未发现阻塞问题"
                : "§e诊断完成：发现 " + warnings + " 项需要处理");
    }

    private static String availability(boolean enabled) {
        return enabled ? "§a已启用" : "§8未启用";
    }

    void remove(Player p, String reason) {
        var c = active.remove(p.getUniqueId());
        if (c == null) return;
        rosterChanged = true;
        entities.remove(c.mob.getUniqueId());
        if (placeholders != null) placeholders.forget(p.getUniqueId());
        if ("REVOKE".equals(reason)) c.fire("Despawn");
        c.fight.stop(c.mob);
        detachMythic(c);
        captureArmor(c);
        try { c.model.close(); }
        catch (RuntimeException | LinkageError e) { log.warning(e.toString()); }
        finally { if (!c.mob.isDead()) c.mob.remove(); }
        publish(p,Action.REMOVE,c.pet,c.mob.getUniqueId(),reason);
    }

    void loadPlayer(Player player) {
        data.load(player, pets);
    }

    /** A companion is knocked out instead of dying permanently; equipment and growth are retained. */
    void downed(Companion c) {
        if (active.get(c.owner.getUniqueId()) != c) return;
        if (c.riding()) c.model.dismount(c.owner);
        int delay = c.pet.growth().stages().get(c.progress.level() - 1).respawnSeconds();
        data.setRespawnAt(c.owner, c.pet, System.currentTimeMillis() + delay * 1000L);
        c.owner.sendMessage(delay > 0
                ? "§c✦ " + c.name + " 被击倒了，需要休养 §f" + delay + " §c秒"
                : "§c✦ " + c.name + " 被击倒了，稍后可以再次召唤");
        c.owner.sendActionBar(Component.text(delay > 0 ? "伙伴休养中 · " + delay + " 秒" : "伙伴被击倒",
                NamedTextColor.RED));
        c.owner.playSound(c.owner.getLocation(), "entity.player.attack.strong", 0.55f, 0.7f);
        c.mob.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, c.mob.getLocation().add(0, 0.8, 0),
                12, 0.35, 0.35, 0.35, 0.02);
        remove(c.owner, "DOWNED");
    }

    private boolean summon(Player p, Definition d) {
        if (clearing || !plugin.isEnabled() || !p.isOnline() || !spawning.add(p.getUniqueId())) return false;
        try {
            return createCompanion(p,d);
        } finally {
            spawning.remove(p.getUniqueId());
        }
    }

    private boolean createCompanion(Player p, Definition d) {
        if (d == null || !available(p,d.id())) {
            p.sendMessage(d != null && owned(p,d.id()) && d.level() > 0 && p.hasPermission("liupets.use") ? requirement(p,d) : "§c宠物不存在或尚未解锁");
            return false; }
        long left = respawnAt(p,d) - System.currentTimeMillis();
        if (left > 0) {
            p.sendMessage("§e伙伴休息中，还需 " + ((left + 999) / 1000) + " 秒");
            return false;
        }
        var initialProgress = data.progress(p, d);
        double hp = initialProgress.maxHealth();
        Mob mob = null;
        try {
            mob = p.getWorld().spawn(p.getLocation(), d.type(), m -> {
                m.setPersistent(false);
                m.setRemoveWhenFarAway(false);
                m.setCanPickupItems(false);
                m.setSilent(d.silent());
                m.setInvulnerable(d.invulnerable());
                m.setMaxHealth(hp);
                m.setHealth(hp);
                m.setCustomName(displayName(p,d.id()));
                m.setCustomNameVisible(true);
                var speed = Registry.ATTRIBUTE.get(NamespacedKey.minecraft("movement_speed"));
                if (speed == null) speed = Registry.ATTRIBUTE.get(NamespacedKey.minecraft("generic.movement_speed"));
                if (speed != null && m.getAttribute(speed) != null) m.getAttribute(speed).setBaseValue(d.speed());
                Bukkit.getMobGoals().removeAllGoals(m);
            });
            if (!mob.isValid()) throw new IllegalStateException("生成被取消");
            protectFromSunlight(mob);
            restoreArmor(p, d, mob);
            var c = new Companion(this, p, d, mob);
            String initialModel = d.growth().modelAt(initialProgress.level(), d.model());
            if (!initialModel.isBlank()) {
                if (!Bukkit.getPluginManager().isPluginEnabled("ModelEngine"))
                    throw new IllegalStateException("模型需要 ModelEngine");
                c.model = ModelEngineModel.attach(mob, initialModel, d.mountType(), d.mountable());
            }
            c.modelId = initialModel;
            remove(p, "REPLACED");
            if (pets.get(d.id()) != d || !available(p,d.id()) || !p.isOnline()) {
                c.model.close();
                mob.remove();
                return false;
            }
            rosterChanged = true;
            active.put(p.getUniqueId(), c);
            entities.put(mob.getUniqueId(), c);
            if (placeholders != null) placeholders.publish(snapshot(c));
            publish(p,Action.SPAWN,d,mob.getUniqueId(),"");
            if (active.get(p.getUniqueId()) != c) return false;
            c.mythicAttached = d.usesMythic() && attachMythic(c);
            c.fire("Spawn");
            p.playSound(p.getLocation(), "entity.experience_orb.pickup", 0.65f, 1.35f);
            p.sendMessage("§a✦ 已召唤伙伴 §f" + c.name);
            p.sendMessage("§7它会跟随你并自动协助战斗；右键伙伴可打开专属交互面板。");
            return true;
        } catch (RuntimeException | LinkageError e) {
            if (mob != null) mob.remove();
            log.log(Level.WARNING, d.id() + " 召唤失败", e);
            p.sendMessage("§c召唤失败，请检查实体和模型配置");
            return false;
        }
    }

    private int bond(Player p, Definition d) {
        return data.bond(p, d);
    }

    public long respawnAt(Player p, Definition pet) {
        return data.respawnAt(p, pet);
    }

    /** Feeds the active companion from any matching food stack in the player's inventory. */
    public boolean feed(Player player) {
        var c = active.get(player.getUniqueId());
        if (c == null || !c.mob.isValid() || !available(player, c.pet.id())) return false;
        if (c.pet.food().isBlank()) {
            player.sendMessage("§7这只伙伴不需要喂食");
            return false;
        }
        int level = bond(player, c.pet);
        if (level == 100 && c.mob.getHealth() >= c.mob.getMaxHealth()) {
            player.sendMessage("§a伙伴已经吃饱了");
            return false;
        }
        var inventory = player.getInventory();
        int foodSlot = findFoodSlot(inventory, c.pet.food());
        if (foodSlot < 0) {
            player.sendMessage(Component.text("背包里没有 ", NamedTextColor.GRAY)
                    .append(items.displayName(c.pet.food()))
                    .append(Component.text("，无法喂食", NamedTextColor.GRAY)));
            return false;
        }
        if (player.getGameMode() != GameMode.CREATIVE) {
            var stack = inventory.getItem(foodSlot);
            if (stack == null) return false;
            stack.subtract(1);
            var remainder = stack.getAmount() > 0 ? stack : null;
            if (foodSlot == 40) inventory.setItemInOffHand(remainder);
            else inventory.setItem(foodSlot, remainder);
        }
        int healing = feedHealing(level);
        level = Math.min(100, level + 5);
        setAffinity(player, c.pet.id(), level);
        c.mob.setHealth(Math.min(c.mob.getMaxHealth(), c.mob.getHealth() + healing));
        SkillPlan.hearts(c.mob);
        publish(player, Action.FEED, c.pet, null, Integer.toString(level));
        grantExperience(player, c.pet.id(), c.pet.growth().feedXp());
        player.playSound(player.getLocation(), "entity.generic.eat", 0.55f, 1.15f);
        player.sendMessage("§d♥ 亲密度 " + level + " / 100  §7· §a生命已恢复");
        return true;
    }

    public boolean supportsArmor(Player player) {
        var c = active.get(player.getUniqueId());
        if (c == null || !armorCapable(c.mob)) return false;
        for (var slot : ARMOR_SLOTS) if (c.mob.canUseEquipmentSlot(slot)) return true;
        return false;
    }

    public boolean canWearArmor(Player player, EquipmentSlot slot) {
        var c = active.get(player.getUniqueId());
        return c != null && armorCapable(c.mob) && isArmorSlot(slot) && c.mob.canUseEquipmentSlot(slot);
    }

    public ItemStack armor(Player player, EquipmentSlot slot) {
        var c = active.get(player.getUniqueId());
        if (c == null || !isArmorSlot(slot)) return null;
        var equipment = c.mob.getEquipment();
        if (equipment == null) return null;
        var item = equipment.getItem(slot);
        return item == null || item.getType().isAir() ? null : item.clone();
    }

    /** Returns the vanilla armor slot for a wearable item, or null for anything else. */
    public EquipmentSlot armorSlot(ItemStack item) {
        if (item == null || item.getType().isAir()) return null;
        var slot = item.getType().getEquipmentSlot();
        return isArmorSlot(slot) ? slot : null;
    }

    /** Equips one matching armor item from the player's main hand. */
    public boolean equipArmor(Player player, EquipmentSlot slot) {
        var c = active.get(player.getUniqueId());
        if (c == null || !armorCapable(c.mob) || !isArmorSlot(slot) || !c.mob.isValid()
                || !c.mob.canUseEquipmentSlot(slot)) return false;
        var inventory = player.getInventory();
        return equipArmor(player, c, slot, inventory.getHeldItemSlot(), false);
    }

    /** Equips the first matching armor item from the player's backpack or off hand. */
    public boolean equipArmorFromInventory(Player player, EquipmentSlot slot) {
        var c = active.get(player.getUniqueId());
        if (c == null || !armorCapable(c.mob) || !isArmorSlot(slot) || !c.mob.isValid()
                || !c.mob.canUseEquipmentSlot(slot)) return false;
        var inventory = player.getInventory();
        for (int i = 0; i < 36; i++) {
            if (armorSlot(inventory.getItem(i)) == slot) return equipArmor(player, c, slot, i, false);
        }
        if (armorSlot(inventory.getItemInOffHand()) == slot) return equipArmor(player, c, slot, 40, true);
        player.sendMessage("§e背包里没有可装备的" + armorLabel(slot));
        return false;
    }

    public boolean unequipArmor(Player player, EquipmentSlot slot) {
        var c = active.get(player.getUniqueId());
        if (c == null || !isArmorSlot(slot) || !c.mob.isValid()) return false;
        var equipment = c.mob.getEquipment();
        if (equipment == null) return false;
        var item = equipment.getItem(slot);
        if (item == null || item.getType().isAir()) return false;
        equipment.setItem(slot, null);
        data.setArmor(player, c.pet, slot, null);
        giveOrDrop(player, item.clone());
        player.playSound(player.getLocation(), "item.armor.equip_generic", 0.55f, 0.85f);
        return true;
    }

    private boolean equipArmor(Player player, Companion c, EquipmentSlot slot, int sourceSlot, boolean offhand) {
        var inventory = player.getInventory();
        var source = offhand ? inventory.getItemInOffHand() : inventory.getItem(sourceSlot);
        if (armorSlot(source) != slot) return false;
        var equipment = c.mob.getEquipment();
        if (equipment == null) return false;
        var previous = equipment.getItem(slot);
        if (previous != null && previous.getType().isAir()) previous = null;
        var worn = source.asOne();
        if (player.getGameMode() != GameMode.CREATIVE) {
            source.subtract(1);
            var remainder = source.getAmount() > 0 ? source : null;
            if (offhand) inventory.setItemInOffHand(remainder);
            else inventory.setItem(sourceSlot, remainder);
        }
        if (previous != null) giveOrDrop(player, previous.clone());
        equipment.setItem(slot, worn);
        equipment.setDropChance(slot, 0f);
        data.setArmor(player, c.pet, slot, worn);
        player.playSound(player.getLocation(), "item.armor.equip_generic", 0.65f, 1f);
        return true;
    }

    private void restoreArmor(Player player, Definition pet, Mob mob) {
        var equipment = mob.getEquipment();
        if (equipment == null) return;
        for (var slot : ARMOR_SLOTS) {
            var item = data.armor(player, pet, slot);
            if (item == null) continue;
            if (!armorCapable(mob) || !mob.canUseEquipmentSlot(slot) || armorSlot(item) != slot) {
                data.setArmor(player, pet, slot, null);
                giveOrDrop(player, item);
                continue;
            }
            equipment.setItem(slot, item.asOne());
            equipment.setDropChance(slot, 0f);
        }
    }

    /** Saves the current entity equipment; called before removing a live or dead companion. */
    private void captureArmor(Companion c) {
        if (!c.mob.isValid() && !c.mob.isDead()) return;
        var equipment = c.mob.getEquipment();
        if (equipment == null) return;
        for (var slot : ARMOR_SLOTS) data.setArmor(c.owner, c.pet, slot, equipment.getItem(slot));
    }

    private void giveOrDrop(Player player, ItemStack item) {
        if (item == null || item.getType().isAir()) return;
        var leftovers = player.getInventory().addItem(item);
        for (var leftover : leftovers.values()) player.getWorld().dropItemNaturally(player.getLocation(), leftover);
    }

    private void protectFromSunlight(Mob mob) {
        if (mob instanceof Zombie zombie) zombie.setShouldBurnInDay(false);
        else if (mob instanceof AbstractSkeleton skeleton) skeleton.setShouldBurnInDay(false);
        else if (mob instanceof Phantom phantom) phantom.setShouldBurnInDay(false);
    }

    private boolean isArmorSlot(EquipmentSlot slot) {
        return slot == EquipmentSlot.HEAD || slot == EquipmentSlot.CHEST
                || slot == EquipmentSlot.LEGS || slot == EquipmentSlot.FEET;
    }

    /** Vanilla mobs whose humanoid armor model actually renders armor. */
    private boolean armorCapable(Mob mob) {
        return mob instanceof Zombie || mob instanceof AbstractSkeleton;
    }

    private String armorLabel(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> "头盔";
            case CHEST -> "胸甲";
            case LEGS -> "护腿";
            case FEET -> "靴子";
            default -> "盔甲";
        };
    }

    private int findFoodSlot(PlayerInventory inventory, String food) {
        int held = inventory.getHeldItemSlot();
        if (items.matches(food, inventory.getItem(held))) return held;
        for (int slot = 0; slot < 36; slot++) {
            if (items.matches(food, inventory.getItem(slot))) return slot;
        }
        if (items.matches(food, inventory.getItemInOffHand())) return 40;
        return -1;
    }

    Entity combatant(Entity damager) {
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter)
            return shooter;
        return damager;
    }

    boolean validEnemy(Entity candidate, Companion companion) {
        return candidate instanceof LivingEntity target && !entities.containsKey(target.getUniqueId())
                && CompanionCombat.eligibleTarget(target, companion.owner, companion.pet.combat());
    }

    void engage(Companion c, Entity candidate) {
        if (c == null || !c.pet.combat().enabled() || !c.following || c.riding() || !c.mob.isValid()
                || !validEnemy(candidate, c)) return;
        if (!c.pet.role().combatant()) return;
        var enemy = (LivingEntity) candidate;
        double range = c.pet.combat().range();
        if (enemy.getLocation().distanceSquared(c.owner.getLocation()) > range * range) return;
        if (c.pet.role() == Role.GUARD
                && enemy.getLocation().distanceSquared(c.owner.getLocation())
                > CompanionCombat.GUARD_RANGE * CompanionCombat.GUARD_RANGE) return;
        c.fight.focus(enemy, tick);
    }

    private void applyStageModel(Companion c, String modelId) {
        if (Objects.equals(c.modelId, modelId)) return;
        if (c.riding()) {
            c.model.dismount(c.owner);
            if (c.riding()) {
                log.warning(c.pet.id() + " 骑乘中无法切换阶段模型");
                return;
            }
        }
        if (modelId.isBlank()) {
            c.model.close();
            c.model = PetModel.NONE;
            c.modelId = "";
            return;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("ModelEngine")) {
            log.warning(c.pet.id() + " 阶段模型需要 ModelEngine，已保留原外观");
            return;
        }
        try {
            if (c.model instanceof ModelEngineModel current) {
                if (!current.switchModel(modelId, c.pet.mountType(), c.pet.mountable()))
                    throw new IllegalArgumentException("找不到或无法加载模型 " + modelId);
            } else {
                var next = ModelEngineModel.attach(c.mob, modelId, c.pet.mountType(), c.pet.mountable());
                c.model.close();
                c.model = next;
            }
            c.modelId = modelId;
            c.owner.sendMessage("§d✦ " + c.name + " 的外观进化为 §f" + modelId);
        } catch (RuntimeException | LinkageError e) {
            log.warning(c.pet.id() + " 阶段模型切换失败，保留原模型: " + e);
        }
    }

    private boolean attachMythic(Companion c) {
        if (!Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) return false;
        try {
            boolean attached = MythicPetBridge.attach(c.mob, c.owner.getUniqueId());
            if (!attached && !mythicBridgeWarned) {
                mythicBridgeWarned = true;
                log.warning("MythicMobs 宠物目标上下文不可用，已继续以普通伙伴运行");
            }
            return attached;
        } catch (RuntimeException | LinkageError e) {
            if (!mythicBridgeWarned) {
                mythicBridgeWarned = true;
                log.warning("MythicMobs 宠物目标上下文绑定失败: " + e);
            }
            return false;
        }
    }

    void syncMythicTarget(Companion c) {
        if (!c.mythicAttached || c.mythicTarget == c.fight.target()) return;
        try {
            MythicPetBridge.setCombatTarget(c.mob, c.fight.target());
            c.mythicTarget = c.fight.target();
        } catch (RuntimeException | LinkageError e) {
            c.mythicAttached = false;
            if (!mythicBridgeWarned) {
                mythicBridgeWarned = true;
                log.warning("MythicMobs 宠物目标同步失败: " + e);
            }
        }
    }

    private void detachMythic(Companion c) {
        if (!c.mythicAttached) return;
        c.mythicAttached = false;
        c.mythicTarget = null;
        try {
            MythicPetBridge.detach(c.mob);
        } catch (RuntimeException | LinkageError e) {
            if (!mythicBridgeWarned) {
                mythicBridgeWarned = true;
                log.warning("MythicMobs 宠物上下文释放失败: " + e);
            }
        }
    }
}
