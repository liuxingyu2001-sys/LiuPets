package cn.liu.pets.config;

import java.util.Locale;

/** Broad combat profile; individual controllers can use additional fields such as PreferredDistance. */
public enum Role {
    GUARD, HUNTER, RANGER, SUPPORT, MOUNT;

    public static Role parse(String value) {
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Role 应为 GUARD、HUNTER、RANGER、SUPPORT 或 MOUNT");
        }
    }
}
