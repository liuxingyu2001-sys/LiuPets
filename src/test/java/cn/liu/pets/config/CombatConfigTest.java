package cn.liu.pets.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.StringReader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatConfigTest {
    private static Combat load(String yaml) {
        return Combat.load(YamlConfiguration.loadConfiguration(new StringReader(yaml)));
    }

    @Test
    void missingSectionEnablesReadyToUseDefaults() {
        Combat combat = load("Id: fox\n");

        assertTrue(combat.enabled());
        assertEquals(Combat.DEFAULTS, combat);
    }

    @Test
    void emptySectionUsesReadyToUseDefaults() {
        Combat combat = load("Combat: {}\n");

        assertTrue(combat.enabled());
        assertTrue(combat.defend());
        assertEquals(2, combat.damage());
        assertEquals(12, combat.range());
        assertEquals(30, combat.cooldown());
    }

    @Test
    void readsExplicitValues() {
        Combat combat = load("""
                Combat:
                  Enabled: true
                  Defend: false
                  Pvp: DEFEND
                  Damage: 7.5
                  Range: 20
                  Cooldown: 12
                """);

        assertEquals(new Combat(true, false, 7.5, 20, 12, Combat.Pvp.DEFEND), combat);
    }

    @Test
    void readsPvpModesCaseInsensitively() {
        assertEquals(Combat.Pvp.OFF, load("Combat: {Pvp: off}\n").pvp());
        assertEquals(Combat.Pvp.DEFEND, load("Combat: {Pvp: defend}\n").pvp());
        assertEquals(Combat.Pvp.ASSIST, load("Combat: {}\n").pvp());
    }

    @Test
    void readsRangerPreferredDistanceAndDefaults() {
        assertEquals(6, load("Combat: {}\n").preferredDistance());
        assertEquals(9.5, load("Combat: {PreferredDistance: 9.5}\n").preferredDistance());
        assertEquals(2, load("Combat: {PreferredDistance: 2}\n").preferredDistance());
        assertEquals(32, load("Combat: {PreferredDistance: 32}\n").preferredDistance());
    }

    @Test
    void acceptsBoundaryValues() {
        assertEquals(new Combat(true, true, 1024, 2, 5),
                load("Combat: {Enabled: true, Damage: 1024, Range: 2, Cooldown: 5}\n"));
        assertEquals(new Combat(false, true, 0.01, 48, 72000),
                load("Combat: {Enabled: false, Damage: 0.01, Range: 48, Cooldown: 72000}\n"));
    }

    @Test
    void rejectsMalformedTypesAndUnknownFields() {
        for (String yaml : new String[]{
                "Combat: true\n",
                "Combat: {Enabled: 'true'}\n",
                "Combat: {Defend: 1}\n",
                "Combat: {Damage: '4'}\n",
                "Combat: {Range: '12'}\n",
                "Combat: {Cooldown: '30'}\n",
                "Combat: {Cooldown: 5.5}\n",
                "Combat: {Pvp: 1}\n",
                "Combat: {Pvp: always}\n",
                "Combat: {PreferredDistance: '9'}\n",
                "Combat: {PreferredDistance: 1.9}\n",
                "Combat: {PreferredDistance: 32.1}\n",
                "Combat: {Enabled: {value: true}}\n",
                "Combat: {Damage: 4, Unknown: true}\n"
        }) {
            assertThrows(IllegalArgumentException.class, () -> load(yaml), yaml);
        }
    }

    @Test
    void rejectsOutOfRangeValuesEvenWhenDisabled() {
        for (String yaml : new String[]{
                "Combat: {Enabled: false, Damage: 0}\n",
                "Combat: {Damage: -1}\n",
                "Combat: {Damage: 1024.01}\n",
                "Combat: {Range: 1.99}\n",
                "Combat: {Range: 48.01}\n",
                "Combat: {Cooldown: 4}\n",
                "Combat: {Cooldown: -20}\n"
        }) {
            assertThrows(IllegalArgumentException.class, () -> load(yaml), yaml);
        }
    }
}
