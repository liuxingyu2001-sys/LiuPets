package cn.liu.pets.runtime;

import cn.liu.pets.config.Combat;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Thin Bukkit event adapter; gameplay and state remain in {@link PetService}. */
public final class PetListener implements Listener {
    private final PetService service;

    public PetListener(PetService service) {
        this.service = service;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void join(PlayerJoinEvent event) {
        service.loadPlayer(event.getPlayer());
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        service.remove(event.getPlayer(), "QUIT");
        service.data.unload(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void reward(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof Enemy) || service.entities.containsKey(event.getEntity().getUniqueId())) return;
        Companion c = null;
        var causing = event.getDamageSource().getCausingEntity();
        if (causing != null) c = service.entities.get(causing.getUniqueId());
        if (c == null) {
            var killer = event.getEntity().getKiller();
            if (killer != null) c = service.active.get(killer.getUniqueId());
        }
        if (c == null || !c.mob.isValid() || c.mob.getWorld() != c.owner.getWorld()
                || c.mob.getLocation().distanceSquared(c.owner.getLocation()) > 1024) return;
        service.grantExperience(c.owner, c.pet.id(), c.pet.growth().killXp());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void death(EntityDeathEvent event) {
        var c = service.entities.get(event.getEntity().getUniqueId());
        if (c == null) return;
        event.getDrops().clear();
        event.setDroppedExp(0);
        service.downed(c);
    }

    @EventHandler
    public void interact(PlayerInteractEntityEvent event) {
        var c = service.entities.get(event.getRightClicked().getUniqueId());
        if (c == null) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND || c.owner != event.getPlayer() || service.tick < c.nextInteract) return;
        c.nextInteract = service.tick + 5;
        var hand = c.owner.getInventory().getItemInMainHand();
        if (c.owner.isSneaking() && service.items.matches(c.pet.food(), hand)) {
            service.feed(c.owner);
            return;
        }
        var armorSlot = service.armorSlot(hand);
        if (armorSlot != null && service.canWearArmor(c.owner, armorSlot)) {
            service.equipArmor(c.owner, armorSlot);
            return;
        }
        if (c.owner.isSneaking()) {
            service.useInteract(c);
            return;
        }
        if (service.active.get(c.owner.getUniqueId()) == c) service.menus.companion(c.owner, c.pet.id());
    }

    @EventHandler(ignoreCancelled = true)
    public void damage(EntityDamageEvent event) {
        var victimPet = service.entities.get(event.getEntity().getUniqueId());
        if (!(event instanceof EntityDamageByEntityEvent hit)) {
            if (victimPet != null) {
                if (victimPet.fireDamaged()) {
                    event.setCancelled(true);
                    return;
                }
                if (event.isCancelled()) return;
                if (fatal(event, victimPet)) {
                    event.setCancelled(true);
                    service.downed(victimPet);
                }
            }
            return;
        }
        var source = hit.getDamageSource().getCausingEntity();
        if (source == null) source = service.combatant(hit.getDamager());
        // MythicMobs AoE and other external effects may produce damage from a companion. Only its
        // selected, PvP-eligible player target may be hurt; bystanders and the owner stay protected.
        var damagePet = service.entities.get(hit.getDamager().getUniqueId());
        if (damagePet == null && source != null) damagePet = service.entities.get(source.getUniqueId());
        if (damagePet != null && event.getEntity() instanceof Player victim
                && (damagePet.fight.target() != victim
                || !CompanionCombat.eligibleTarget(victim, damagePet.owner, damagePet.pet.combat()))) {
            event.setCancelled(true);
            return;
        }
        // Pet health belongs to combat with enemies, not to the owner's own swings or projectiles.
        if (victimPet != null && source == victimPet.owner) {
            event.setCancelled(true);
            if (event.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                    && hit.getDamager() == victimPet.owner && service.tick >= victimPet.nextInteract) {
                victimPet.nextInteract = service.tick + 5;
                service.useInteract(victimPet);
            }
            return;
        }
        // A non-PvP world or a pet with PvP OFF must protect companions just as players are protected.
        if (victimPet != null && source instanceof Player
                && (!event.getEntity().getWorld().getPVP() || victimPet.pet.combat().pvp() == Combat.Pvp.OFF)) {
            event.setCancelled(true);
            return;
        }
        if (victimPet != null) {
            if (victimPet.fireDamaged()) {
                event.setCancelled(true);
                return;
            }
            if (event.isCancelled()) return;
            if (fatal(event, victimPet)) {
                event.setCancelled(true);
                service.downed(victimPet);
                return;
            }
        }
        if (victimPet != null && victimPet.pet.combat().defend()) service.engage(victimPet, source);
        if (event.getEntity() instanceof Player owner) {
            var c = service.active.get(owner.getUniqueId());
            if (c != null && c.pet.combat().defend()) service.engage(c, source);
        }
        if (source instanceof Player player) {
            var attacker = service.active.get(player.getUniqueId());
            if (attacker != null && attacker != victimPet && victimPet == null) {
                boolean canAssistPlayer = !(event.getEntity() instanceof Player)
                        || (event.getEntity().getWorld().getPVP()
                        && attacker.pet.combat().pvp() == Combat.Pvp.ASSIST);
                if (canAssistPlayer) {
                    service.engage(attacker, event.getEntity());
                    if (attacker.pet.role().combatant()) attacker.fire("Attack");
                }
            }
        }
    }

    private boolean fatal(EntityDamageEvent event, Companion victim) {
        return event.getFinalDamage() >= victim.mob.getHealth() - 0.0001;
    }
}
