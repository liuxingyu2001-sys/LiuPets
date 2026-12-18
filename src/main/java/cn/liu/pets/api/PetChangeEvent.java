package cn.liu.pets.api;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

import java.util.UUID;

/** Synchronous notification after a pet change. Entity id is present only for spawn and removal. */
public final class PetChangeEvent extends PlayerEvent {
    public enum Action { UNLOCK, LOCK, SPAWN, REMOVE, LEVEL_UP, FAVORITE, FEED, RENAME, SKILL }

    private static final HandlerList HANDLERS = new HandlerList();
    private final Action action;
    private final String petId;
    private final UUID entityId;
    private final String detail;

    public PetChangeEvent(Player player, Action action, String petId, UUID entityId, String detail) {
        super(player);
        this.action = action;
        this.petId = petId;
        this.entityId = entityId;
        this.detail = detail;
    }

    public Action getAction() { return action; }
    public String getPetId() { return petId; }
    public UUID getEntityId() { return entityId; }
    /** Signal, display name, new level, new bond or removal reason, otherwise empty. */
    public String getDetail() { return detail; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
