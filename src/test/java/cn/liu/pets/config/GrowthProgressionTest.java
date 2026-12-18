package cn.liu.pets.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GrowthProgressionTest {
    private static Growth load(String yaml) {
        return Growth.load(YamlConfiguration.loadConfiguration(new StringReader(yaml)), 30);
    }

    @Test
    void stagesDefaultToSingleStageAndNeutralDamageMultiplier() {
        Growth growth = load("Id: fox\n");

        assertEquals(1, growth.stages().size());
        assertEquals(30, growth.stages().getFirst().health());
        assertEquals(1.0, growth.stages().getFirst().damageMultiplier());
    }

    @Test
    void readsStageDamageMultiplier() {
        Growth growth = load("""
                Levels:
                  base:
                    Name: 初识
                    ExperienceThreshold: 0
                    MaxHealth: 30
                    DamageMultiplier: 1.0
                    Cooldowns:
                      Respawn: 15
                  elite:
                    Name: 精英
                    ExperienceThreshold: 100
                    MaxHealth: 60
                    Regeneration: 0.5
                    DamageMultiplier: 2.5
                    Model: awakened_wolf
                    Cooldowns:
                      Respawn: 10
                """);

        assertEquals(2, growth.stages().size());
        assertEquals(1.0, growth.stages().get(0).damageMultiplier());
        assertEquals(2.5, growth.stages().get(1).damageMultiplier());
        assertEquals(60, growth.stages().get(1).health());
        assertEquals("base_wolf", growth.modelAt(1, "base_wolf"));
        assertEquals("awakened_wolf", growth.modelAt(2, "base_wolf"));
        assertEquals(List.of("base_wolf"), growth.unlockedModels(1, "base_wolf"));
        assertEquals(List.of("base_wolf", "awakened_wolf"), growth.unlockedModels(2, "base_wolf"));
    }

    @Test
    void rejectsInvalidStageMultiplier() {
        for (String value : new String[]{"0.05", "101", "-1"}) {
            assertThrows(IllegalArgumentException.class, () -> load("""
                    Levels:
                      base:
                        ExperienceThreshold: 0
                        DamageMultiplier: %s
                    """.formatted(value)), value);
        }
    }

    @Test
    void rejectsBlankStageModel() {
        assertThrows(IllegalArgumentException.class, () -> load("""
                Levels:
                  base:
                    ExperienceThreshold: 0
                    Model: ''
                """));
    }

    @Test
    void skillUnlockLevelDefaultsToOneAndChecksCurrentLevel() {
        var gated = new SkillConfig(List.of("heal:2"), -1, "", 3);
        var normal = new SkillConfig(List.of("heal:2"), -1, "", 1);

        assertFalse(gated.unlocked(2));
        assertTrue(gated.unlocked(3));
        assertTrue(normal.unlocked(1));
        assertFalse(normal.unlocked(0));
    }
}
