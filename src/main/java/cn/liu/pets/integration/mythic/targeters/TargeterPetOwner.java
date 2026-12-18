package cn.liu.pets.integration.mythic.targeters;

import cn.liu.pets.api.LiuPetsAPI;
import io.lumine.mythic.api.adapters.AbstractEntity;
import io.lumine.mythic.api.skills.SkillMetadata;
import io.lumine.mythic.bukkit.BukkitAdapter;
import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.bukkit.events.MythicTargeterLoadEvent;
import io.lumine.mythic.core.skills.targeters.IEntitySelector;
import io.lumine.mythic.core.utils.annotations.MythicTargeter;
import org.bukkit.Bukkit;

import java.util.Collection;
import java.util.Collections;

/** Hana's legacy skills target the pet owner through @PetOwner. */
@MythicTargeter(name = "petOwner")
public final class TargeterPetOwner extends IEntitySelector {
    public TargeterPetOwner(MythicTargeterLoadEvent event) {
        super(MythicBukkit.inst().getSkillManager(), event.getConfig());
    }

    @Override
    public Collection<AbstractEntity> getEntities(SkillMetadata metadata) {
        if (metadata.getCaster() == null || metadata.getCaster().getEntity() == null) return Collections.emptySet();
        var entity = metadata.getCaster().getEntity().getBukkitEntity();
        if (entity == null) return Collections.emptySet();
        var api = Bukkit.getServicesManager().load(LiuPetsAPI.class);
        if (api == null) return Collections.emptySet();
        var pet = api.fromEntity(entity.getUniqueId()).orElse(null);
        if (pet == null) return Collections.emptySet();
        var owner = Bukkit.getPlayer(pet.owner());
        if (owner == null) return Collections.emptySet();
        return Collections.singleton(BukkitAdapter.adapt(owner));
    }
}
