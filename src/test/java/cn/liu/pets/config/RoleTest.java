package cn.liu.pets.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RoleTest {
    @Test
    void parsesRolesCaseInsensitively() {
        assertEquals(Role.HUNTER, Role.parse("hunter"));
        assertEquals(Role.RANGER, Role.parse(" RANGER "));
        assertEquals(Role.GUARD, Role.parse("Guard"));
    }

    @Test
    void rejectsUnknownRole() {
        assertThrows(IllegalArgumentException.class, () -> Role.parse("TANK"));
    }

    @Test
    void supportAndMountAreNonCombatRoles() {
        org.junit.jupiter.api.Assertions.assertTrue(Role.GUARD.combatant());
        org.junit.jupiter.api.Assertions.assertTrue(Role.HUNTER.combatant());
        org.junit.jupiter.api.Assertions.assertTrue(Role.RANGER.combatant());
        org.junit.jupiter.api.Assertions.assertFalse(Role.SUPPORT.combatant());
        org.junit.jupiter.api.Assertions.assertFalse(Role.MOUNT.combatant());
    }
}
