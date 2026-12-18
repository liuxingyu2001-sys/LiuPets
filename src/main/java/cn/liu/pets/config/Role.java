package cn.liu.pets.config;

import java.util.Locale;

/** Broad combat profile; individual controllers can use additional fields such as PreferredDistance. */
public enum Role {
    GUARD, HUNTER, RANGER, SUPPORT, MOUNT;

    /** SUPPORT/MOUNT stay non-aggressive and never acquire a hostile target on their own. */
    public boolean combatant() {
        return this == GUARD || this == HUNTER || this == RANGER;
    }

    public static Role parse(String value) {
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Role 应为 GUARD、HUNTER、RANGER、SUPPORT 或 MOUNT");
        }
    }
}
