package cn.liu.pets;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import static cn.liu.pets.PetChangeEvent.Action;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.plugin.java.JavaPlugin;
import java.nio.file.Path;
import java.util.*;
import java.util.logging.Level;

public final class LiuPets extends JavaPlugin implements Listener, LiuPetsAPI {
    private final PetMenus menus = new PetMenus(this);
    private LevelGate levels;
    private PetPlaceholders placeholders;
    private static PetInfo info(Definition d) {
        return new PetInfo(d.id(), d.name(), d.model(), d.mountable(), d.health(),
                d.skills().keySet().stream().filter(k -> k.startsWith("Signals.")).map(k -> k.substring(8)).toList());
    }

    private ActivePet snapshot(Companion c) {
        return new ActivePet(c.owner.getUniqueId(), c.mob.getUniqueId(), c.info, c.mob.getHealth(), bond(c.owner,c.pet), c.progress, c.name, c.following, c.riding(), c.fight.engaged());
    }

    public Optional<Progress> progress(Player player, String id) {
        return Optional.ofNullable(pets.get(id)).map(d -> d.growth().read(player));
    }

    public boolean grantExperience(Player player, String id, int amount) {
        var d = pets.get(id);
        if (d == null || amount <= 0) return false;
        var before = d.growth().read(player);
        if (before.nextThreshold() < 0) return false;
        d.growth().grant(player, before.experience(), amount);
        var after = d.growth().read(player);
        var c = active.get(player.getUniqueId());
        if (c != null && c.pet == d) {
            c.progress = after;
            if (after.level() > before.level() && c.mob.isValid()) {
                double ratio = c.mob.getHealth() / c.mob.getMaxHealth();
                c.mob.setMaxHealth(after.maxHealth());
                c.mob.setHealth(Math.min(c.mob.getMaxHealth(), ratio * c.mob.getMaxHealth()));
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

    public List<PetInfo> catalog() { return pets.values().stream().map(LiuPets::info).toList(); }
    public Optional<ActivePet> active(UUID owner) { return Optional.ofNullable(active.get(owner)).map(this::snapshot); }
    public Optional<ActivePet> fromEntity(UUID id) { return Optional.ofNullable(entities.get(id)).map(this::snapshot); }

    private final Set<UUID> spawning = new HashSet<>();
    private boolean clearing;

    private void publish(Player owner, Action action, Definition pet, UUID entity, String detail) {
        Bukkit.getPluginManager().callEvent(new PetChangeEvent(owner, action, pet.id(), entity, detail));
    }

    public boolean granted(Player player, String id) {
        var d = pets.get(id);
        return d != null && PetRewards.granted(player,d);
    }

    public boolean owned(Player player, String id) {
        var d = pets.get(id);
        return d != null && (d.allowed(player) || PetRewards.granted(player,d));
    }

    public boolean unlock(Player player, String id) {
        var d = pets.get(id);
        if (d == null || PetRewards.granted(player,d)) return false;
        player.getPersistentDataContainer().set(PetRewards.key(d), org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
        player.sendMessage("§6✦ 新伙伴已解锁  §f" + d.name() + "  §7使用 /pets 查看");
        publish(player,Action.UNLOCK,d,null,"");
        return true;
    }

    public boolean lock(Player player, String id) {
        var d = pets.get(id);
        if (d == null || !PetRewards.granted(player,d)) return false;
        player.getPersistentDataContainer().remove(PetRewards.key(d));
        var current = active.get(player.getUniqueId());
        if (current != null && current.pet == d && !owned(player,id)) remove(player,"LOCK");
        publish(player,Action.LOCK,d,null,"");
        return true;
    }

    String requirement(Player player, Definition d) {
        if (!owned(player, d.id())) return "§7需要权限 §f" + d.permission();
        if (d.level() == 0) return "§a已解锁";
        int value = levels.current(player, d.skill());
        if (value < 0) return "§cmcMMO 等级暂不可用";
        return (value >= d.level() ? "§a✓ " : "§e需提升 ") + d.skill() + " " + value + " / " + d.level();
    }

    public boolean available(Player player, String id) {
        var d = pets.get(id);
        return d != null && player.hasPermission("liupets.use") && owned(player,id)
                && levels.allows(player,d.skill(),d.level());
    }

    public boolean spawn(Player player, String id) {
        return summon(player, pets.get(id));
    }

    private NamespacedKey nameKey(Definition pet) {
        return new NamespacedKey(this, "name_" + pet.growth().key().getKey());
    }

    public String displayName(Player player, String id) {
        var d = pets.get(id);
        if (d == null) return "";
        return player.getPersistentDataContainer().getOrDefault(nameKey(d),
                org.bukkit.persistence.PersistentDataType.STRING, d.name());
    }

    public boolean rename(Player player, String id, String name) {
        if (name == null || !available(player,id)) return false;
        var d = pets.get(id);
        var data = player.getPersistentDataContainer();
        if (name.isEmpty()) data.remove(nameKey(d));
        else {
            if (name.isBlank() || name.codePointCount(0, name.length()) > 16
                    || name.codePoints().anyMatch(ch -> ch == '§' || Character.isISOControl(ch)
                    || Character.getType(ch) == Character.FORMAT)) return false;
            data.set(nameKey(d), org.bukkit.persistence.PersistentDataType.STRING, name.strip());
        }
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
        c.nextRecall = tick + 40;
        return follow(player,true);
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
        if (c == null || tick < c.nextCast || c.casting || !c.plan.enabled("Signals." + signal)
                || !available(player,c.pet.id())) return false;
        c.nextCast = tick + 20;
        c.fire("Signals." + signal);
        publish(player,Action.SKILL,c.pet,null,signal);
        return true;
    }

    public int affinity(Player player, String id) {
        return pets.containsKey(id) ? bond(player,pets.get(id)) : 0;
    }

    public boolean setAffinity(Player player, String id, int value) {
        if (!pets.containsKey(id) || value < 0 || value > 100) return false;
        player.getPersistentDataContainer().set(bondKey(pets.get(id)), org.bukkit.persistence.PersistentDataType.INTEGER, value);
        var c = active.get(player.getUniqueId());
        if (placeholders != null && c != null && c.pet == pets.get(id)) placeholders.publish(snapshot(c));
        return true;
    }

    private NamespacedKey favoriteKey(Definition d) {
        return new NamespacedKey(this, "favorite_" + d.growth().key().getKey());
    }

    public boolean favorite(Player player, String id) {
        var d = pets.get(id);
        return d != null && player.getPersistentDataContainer().has(favoriteKey(d),
                org.bukkit.persistence.PersistentDataType.BYTE);
    }

    public boolean setFavorite(Player player, String id, boolean enabled) {
        var d = pets.get(id);
        if (d == null || (enabled && !owned(player,id)) || favorite(player,id) == enabled) return false;
        var data = player.getPersistentDataContainer();
        if (enabled) data.set(favoriteKey(d), org.bukkit.persistence.PersistentDataType.BYTE, (byte)1);
        else data.remove(favoriteKey(d));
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


    private Map<String,Definition> pets = Map.of();
    private final Map<UUID,Companion> active = new HashMap<>();
    private final Map<UUID,Companion> entities = new HashMap<>();
    private Map<String,SkillPlan> plans = Map.of();
    private PetItems items;
    private List<Companion> roster = List.of();
    private boolean rosterChanged;
    private long tick;

    private final class Companion {
        final Player owner;
        final Definition pet;
        final PetInfo info;
        Progress progress;
        final Mob mob;
        final long start = tick;
        PetModel model = PetModel.NONE;

        boolean riding() {
            return pet.mountable() && model.riding(owner);
        }
        String name;
        boolean following = true;
        long nextRecall;
        long nextCast;
        long nextInteract;
        SkillPlan plan;
        boolean casting;
        final Combat.Fight fight = new Combat.Fight();
        final FollowKeeper follow = new FollowKeeper();

        Companion(Player owner, Definition pet, Mob mob) {
            this.owner = owner;
            this.pet = pet;
            plan = plans.get(pet.id());
            name = displayName(owner,pet.id());
            info = info(pet);
            progress = pet.growth().read(owner);
            this.mob = mob;
        }

        void fire(String key) {
            if (casting || !plan.enabled(key)) return;
            casting = true;
            try {
                plan.fire(key, mob, owner);
            } finally {
                casting = false;
            }
        }

        void update() {
            if (!mob.isValid() || !owner.isOnline() || (tick % 20 == 0 && !available(owner,pet.id()))) {
                remove(owner, "UNAVAILABLE");
                return;
            }
            if (placeholders != null && tick % 10 == 0) placeholders.publish(snapshot(this));
            if (owner.isDead()) {
                fight.stop(mob);
                follow.stop(mob);
                return;
            }
            if (tick % 20 == 0 && !pet.mountPermission().isBlank()
                    && !owner.hasPermission(pet.mountPermission()) && riding()) model.dismount(owner);
            if ((tick - start) % 20 == 0) {
                double regen = pet.growth().stages().get(progress.level() - 1).regeneration();
                if (regen > 0 && mob.getHealth() < mob.getMaxHealth())
                    mob.setHealth(Math.min(mob.getMaxHealth(), mob.getHealth() + regen));
            }
            boolean fighting = false;
            if (!following || riding() || !pet.combat().enabled()) fight.stop(mob);
            else fighting = fight.advance(mob, owner, pet.combat(), 1.0, tick);
            if (following && !riding() && !fighting) follow.tick(mob, owner, pet, tick);
            else follow.suspend();
            if (plan.hasTimers() && !casting) {
                casting = true;
                try {
                    plan.tick(tick - start, mob, owner);
                } finally {
                    casting = false;
                }
            }
        }
    }

    public void onEnable() {
        if (!getDataFolder().toPath().resolve("Pets").toFile().exists()) {
            saveResource("Pets/fox.yml", false);
        }
        applyCatalog(PetCatalog.read(petsFolder()), null, false);
        Bukkit.getServicesManager().register(LiuPetsAPI.class,this,this,org.bukkit.plugin.ServicePriority.Normal);
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            var expansion = new PetPlaceholders();
            if (expansion.register()) placeholders = expansion;
        }
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(menus, this);
        Bukkit.getScheduler().runTaskTimer(this, () -> {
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

    private boolean reading;


    private Path petsFolder() {
        return getDataFolder().toPath().resolve("Pets");
    }

    private void readCatalog(CommandSender sender, boolean validate) {
        if (reading) {
            sender.sendMessage("§e正在读取宠物配置，请稍候");
            return;
        }
        reading = true;
        Path folder = petsFolder();
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            PetCatalog result;
            try {
                result = PetCatalog.read(folder);
            } catch (RuntimeException e) {
                result = new PetCatalog(Map.of(), List.of("加载失败 " + e.getMessage()));
            }
            PetCatalog catalog = result;
            if (!isEnabled()) return;
            Bukkit.getScheduler().runTask(this, () -> {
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
        if (!catalog.issues().isEmpty()) {
            catalog.issues().forEach(issue -> getLogger().warning(issue));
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
        var mythic = new MythicSkills(getLogger());
        Map<String,SkillPlan> compiled = new HashMap<>();
        loaded.forEach((id,d) -> compiled.put(id,new SkillPlan(d,mythic,getLogger())));
        plans = Map.copyOf(compiled);
        for (var c : active.values()) c.plan = plans.get(c.pet.id());
        levels = new LevelGate(getLogger());
        items = new PetItems(getLogger());
        pets = loaded;
        menus.refresh(pets, items);

        getLogger().info("已加载 " + pets.size() + " 只宠物");
        if (sender != null) sender.sendMessage("§a已重载 " + pets.size() + " 只宠物");
    }

    public void onDisable() {
        clearPets();
        roster = List.of();
        if (placeholders != null) placeholders.unregister();
        Bukkit.getServicesManager().unregisterAll(this);
    }

    private void clearPets() {
        clearing = true;
        try {
            for (var c : List.copyOf(active.values())) remove(c.owner, "CLEAR");
        } finally {
            clearing = false;
        }
    }

    private void remove(Player p, String reason) {
        var c = active.remove(p.getUniqueId());
        if (c == null) return;
        rosterChanged = true;
        entities.remove(c.mob.getUniqueId());
        if (placeholders != null) placeholders.forget(p.getUniqueId());
        if ("REVOKE".equals(reason)) c.fire("Despawn");
        c.fight.stop(c.mob);
        try { c.model.close(); }
        catch (RuntimeException | LinkageError e) { getLogger().warning(e.toString()); }
        finally { if (!c.mob.isDead()) c.mob.remove(); }
        publish(p,Action.REMOVE,c.pet,c.mob.getUniqueId(),reason);
    }

    private boolean summon(Player p, Definition d) {
        if (clearing || !isEnabled() || !p.isOnline() || !spawning.add(p.getUniqueId())) return false;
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
        double hp = d.growth().read(p).maxHealth();
        Mob mob = null;
        try {
            mob = p.getWorld().spawn(p.getLocation(), d.type(), m -> {
                m.setPersistent(false);
                m.setRemoveWhenFarAway(false);
                m.setCanPickupItems(false);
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
            var c = new Companion(p, d, mob);
            if (!d.model().isBlank()) {
                if (!Bukkit.getPluginManager().isPluginEnabled("ModelEngine"))
                    throw new IllegalStateException("模型需要 ModelEngine");
                c.model = Models.attach(mob, d);
            }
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
            c.fire("Spawn");
            p.sendMessage("§a已召唤 " + c.name);
            return true;
        } catch (RuntimeException | LinkageError e) {
            if (mob != null) mob.remove();
            getLogger().log(Level.WARNING, d.id() + " 召唤失败", e);
            p.sendMessage("§c召唤失败，请检查实体和模型配置");
            return false;
        }
    }

    private NamespacedKey bondKey(Definition pet) {
        return new NamespacedKey(this, "bond_" + UUID.nameUUIDFromBytes(pet.id().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    private int bond(Player p, Definition d) {
        return p.getPersistentDataContainer().getOrDefault(bondKey(d), org.bukkit.persistence.PersistentDataType.INTEGER, 0);
    }

    @EventHandler public void quit(PlayerQuitEvent e) { remove(e.getPlayer(), "QUIT"); }

    private NamespacedKey respawnKey(Definition pet) {
        return new NamespacedKey(this, "respawn_" + pet.growth().key().getKey());
    }

    long respawnAt(Player p, Definition pet) {
        return p.getPersistentDataContainer().getOrDefault(respawnKey(pet), org.bukkit.persistence.PersistentDataType.LONG, 0L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void reward(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof Enemy) || entities.containsKey(e.getEntity().getUniqueId())) return;
        Companion c = null;
        var causing = e.getDamageSource().getCausingEntity();
        if (causing != null) c = entities.get(causing.getUniqueId());
        if (c == null) {
            var killer = e.getEntity().getKiller();
            if (killer != null) c = active.get(killer.getUniqueId());
        }
        if (c == null || !c.mob.isValid() || c.mob.getWorld() != c.owner.getWorld()
                || c.mob.getLocation().distanceSquared(c.owner.getLocation()) > 1024) return;
        grantExperience(c.owner, c.pet.id(), c.pet.growth().killXp());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void death(EntityDeathEvent e) {
        var c = entities.get(e.getEntity().getUniqueId());
        if (c == null) return;
        int delay = c.pet.growth().stages().get(c.progress.level()-1).respawnSeconds();
        if (delay > 0) {
            c.owner.getPersistentDataContainer().set(respawnKey(c.pet), org.bukkit.persistence.PersistentDataType.LONG,
                    System.currentTimeMillis() + delay * 1000L);
            c.owner.sendMessage("§e" + c.pet.name() + " 需要休息 " + delay + " 秒");
        }
        e.getDrops().clear();
        e.setDroppedExp(0);
        remove(c.owner, "DEATH");
    }

    @EventHandler public void interact(PlayerInteractEntityEvent e) {
        var c = entities.get(e.getRightClicked().getUniqueId());
        if (c == null) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND || c.owner != e.getPlayer() || tick < c.nextInteract) return;
        c.nextInteract = tick + 5;
        var hand = c.owner.getInventory().getItemInMainHand();
        if (c.owner.isSneaking() && items.matches(c.pet.food(), hand)) {
            feed(c.owner);
            return;
        }
        c.fire("Interact");
        if (active.get(c.owner.getUniqueId()) == c) menus.companion(c.owner, c.pet.id(), 0);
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
            player.sendMessage("§7背包里没有 §f" + c.pet.food() + " §7，无法喂食");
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
        level = Math.min(100, level + 5);
        setAffinity(player, c.pet.id(), level);
        c.mob.setHealth(Math.min(c.mob.getMaxHealth(), c.mob.getHealth() + 4));
        SkillPlan.hearts(c.mob);
        publish(player, Action.FEED, c.pet, null, Integer.toString(level));
        grantExperience(player, c.pet.id(), c.pet.growth().feedXp());
        player.sendMessage("§d♥ 亲密度 " + level + " / 100  §7· §a生命已恢复");
        return true;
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

    private Entity combatant(Entity damager) {
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter)
            return shooter;
        return damager;
    }

    private boolean validEnemy(Entity candidate, Player owner) {
        return candidate instanceof Enemy enemy && enemy.isValid() && !enemy.isDead()
                && !enemy.isInvulnerable() && enemy.getWorld() == owner.getWorld()
                && !entities.containsKey(enemy.getUniqueId());
    }

    private void engage(Companion c, Entity candidate) {
        if (c == null || !c.pet.combat().enabled() || !c.following || c.riding() || !c.mob.isValid()
                || !validEnemy(candidate, c.owner)) return;
        var enemy = (LivingEntity) candidate;
        double range = c.pet.combat().range();
        if (enemy.getLocation().distanceSquared(c.owner.getLocation()) > range * range) return;
        c.fight.focus(enemy, tick);
    }

    @EventHandler(ignoreCancelled = true) public void damage(EntityDamageEvent e) {
        var victimPet = entities.get(e.getEntity().getUniqueId());
        if (victimPet != null) victimPet.fire("Damaged");
        if (!(e instanceof EntityDamageByEntityEvent hit)) return;
        var source = combatant(hit.getDamager());
        if (victimPet != null && victimPet.pet.combat().defend()) engage(victimPet, source);
        if (e.getEntity() instanceof Player owner) {
            var c = active.get(owner.getUniqueId());
            if (c != null && c.pet.combat().defend()) engage(c, source);
        }
        if (source instanceof Player p) {
            var attacker = active.get(p.getUniqueId());
            if (attacker != null && attacker != victimPet && victimPet == null) {
                engage(attacker, e.getEntity());
                attacker.fire("Attack");
            }
        }
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 0 || args.length > 3) return List.of();
        boolean admin = sender.hasPermission("liupets.admin");
        List<String> choices = new ArrayList<>();
        if (args.length == 1) {
            choices.addAll(List.of("help","info","favorites","mount","dismount","spawn","revoke","skill","name","stay","follow","recall"));
            if (admin) {
                choices.add("reload");
                choices.add("validate");
                choices.addAll(PetRewards.COMMANDS);
            }
        } else if (admin && PetRewards.COMMANDS.contains(args[0].toLowerCase(Locale.ROOT))) {
            if (args.length == 2) {
                for (Player target : Bukkit.getOnlinePlayers())
                    if (!(sender instanceof Player viewer) || viewer.canSee(target)) choices.add(target.getName());
            } else choices.addAll(pets.keySet());
        } else if (!(sender instanceof Player p) || args.length != 2) {
            return List.of();
        } else if ("info".equalsIgnoreCase(args[0])) {
            choices.addAll(pets.keySet());
        } else if ("spawn".equalsIgnoreCase(args[0])) {
            for (var d : pets.values()) if (owned(p,d.id())) choices.add(d.id());
        } else if ("skill".equalsIgnoreCase(args[0])) {
            var c = active.get(p.getUniqueId());
            if (c != null) choices.addAll(c.info.signals());
        }
        String prefix = args[args.length-1];
        return choices.stream().filter(s -> s.regionMatches(true,0,prefix,0,prefix.length())).toList();
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("§3✦ §bLiuPets 指令");
        sender.sendMessage("§b/pets §7· 打开伙伴图鉴");
        sender.sendMessage("§b/pets spawn <ID> §7· 召唤伙伴  §b/pets revoke §7· 收回");
        sender.sendMessage("§b/pets stay §7· 原地待命  §b/pets follow §7· 恢复跟随  §b/pets recall §7· 召回");
        sender.sendMessage("§b/pets mount §7· 骑乘  §b/pets dismount §7· 下坐骑");
        sender.sendMessage("§b/pets skill [名称] §7· 查看或施放伙伴技能");
        sender.sendMessage("§b/pets name <名称> §7· 改名，使用 - 恢复默认名字");
        sender.sendMessage("§b/pets info [ID] §7· 伙伴详情  §b/pets favorites §7· 我的收藏");
        if (!sender.hasPermission("liupets.admin")) return;
        sender.sendMessage("§e管理指令");
        sender.sendMessage("§b/pets validate §7· 检查配置  §b/pets reload §7· 应用配置");
        sender.sendMessage("§b/pets unlock|lock <玩家> <ID> §7· 发放或撤销直接授权");
        sender.sendMessage("§b/pets xp <玩家> <ID> <数量> §7· 发放经验");
        sender.sendMessage("§b/pets check <玩家> <ID> §7· 查看授权、条件与成长");
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (PetRewards.handle(this,sender,args)) return true;
        if (args.length == 1 && args[0].equalsIgnoreCase("help")) {
            sendHelp(sender);
        } else if (args.length == 1 && (args[0].equalsIgnoreCase("reload") || args[0].equalsIgnoreCase("validate"))
                && sender.hasPermission("liupets.admin")) {
            readCatalog(sender, args[0].equalsIgnoreCase("validate"));
        } else if (sender instanceof Player p) {
            var c = active.get(p.getUniqueId());
            if (args.length == 0) openMenu(p);
            else if (args[0].equalsIgnoreCase("favorites")) menus.favorites(p);
            else if (args[0].equalsIgnoreCase("info")) {
                String id = args.length == 2 ? args[1] : c == null ? "" : c.pet.id();
                if (!openDetails(p,id)) p.sendMessage("§e请用 /pets info <宠物 ID> 查看图鉴详情");
            }
            else if (args[0].equalsIgnoreCase("mount")) {
                if (!mount(p)) p.sendMessage("§e请靠近已召唤的坐骑，并检查驾驶座和骑乘权限");
            } else if (args[0].equalsIgnoreCase("dismount")) {
                if (!dismount(p)) p.sendMessage("§7当前没有骑乘伙伴");
            } else if (args[0].equalsIgnoreCase("revoke")) {
                p.sendMessage(revoke(p) ? "§a已收回伙伴" : "§7尚未召唤伙伴");
            } else if (args[0].equalsIgnoreCase("recall")) {
                p.sendMessage(recall(p) ? "§a伙伴已回到身边" : "§e请先召唤伙伴，召回间隔为 2 秒");
            } else if (args[0].equalsIgnoreCase("stay") || args[0].equalsIgnoreCase("follow")) {
                boolean enabled = args[0].equalsIgnoreCase("follow");
                p.sendMessage(follow(p,enabled) ? (enabled ? "§a伙伴已开始跟随" : "§e伙伴将原地待命") : "§7尚未召唤伙伴");
            } else if (args[0].equalsIgnoreCase("name")) {
                if (c == null) p.sendMessage("§e请先召唤伙伴");
                else if (args.length < 2) p.sendMessage("§e/pets name <新名字>  §7用 - 恢复默认名字");
                else {
                    String name = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                    p.sendMessage(rename(p,c.pet.id(),name.equals("-") ? "" : name)
                            ? "§a伙伴名字已改为 " + c.name : "§c名字限 1 至 16 个字符，不支持颜色代码和控制字符");
                }
            } else if (args.length == 2 && args[0].equalsIgnoreCase("spawn")) summon(p, pets.get(args[1]));
            else if (args[0].equalsIgnoreCase("skill")) {
                if (c == null) p.sendMessage("§e请先召唤伙伴");
                else if (args.length != 2 || !c.pet.skills().containsKey("Signals." + args[1]))
                    p.sendMessage("可用技能 " + c.pet.skills().keySet().stream().filter(k -> k.startsWith("Signals.")).map(k -> k.substring(8)).toList());
                else if (!cast(p,args[1])) p.sendMessage("§e技能冷却中或暂不可用");
            } else p.sendMessage("§e未知指令，输入 §b/pets help §e查看用法");
        }
        return true;
    }
}
