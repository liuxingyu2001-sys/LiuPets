package cn.liu.pets.integration.mythic.placeholders;

import cn.liu.pets.api.LiuPetsAPI;
import io.lumine.mythic.core.skills.placeholders.PlaceholderContext;
import io.lumine.mythic.core.skills.placeholders.types.GenericPlaceholder;
import io.lumine.mythic.core.skills.placeholders.types.GenericPlaceholderTypes.DoublePlaceholder;
import io.lumine.mythic.core.utils.annotations.MythicPlaceholder;
import org.bukkit.Bukkit;

/** Restores the legacy MCPets placeholder consumed by the Hana MythicMobs skills. */
@MythicPlaceholder(placeholder = "pet.damagemodifier", version = "5.14")
public final class PetDamageModifierPlaceholder extends GenericPlaceholder<Double>
        implements DoublePlaceholder {
    public PetDamageModifierPlaceholder(GenericPlaceholderArguments arguments) {
        super(arguments);
    }

    @Override
    public Double applyWithMetaKeywords(PlaceholderContext context) {
        var metadata = context.skillMetadata();
        if (metadata == null) return 1.0;
        var caster = metadata.getCaster();
        if (caster == null) return 1.0;
        var abstractEntity = caster.getEntity();
        if (abstractEntity == null) return 1.0;
        var entity = abstractEntity.getBukkitEntity();
        if (entity == null) return 1.0;
        var api = Bukkit.getServicesManager().load(LiuPetsAPI.class);
        if (api == null) return 1.0;
        double damage = api.combatDamage(entity.getUniqueId());
        return damage > 0 ? damage : 1.0;
    }
}
