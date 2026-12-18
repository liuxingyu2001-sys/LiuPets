package cn.liu.pets.integration;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LevelGateTest {
    @Test
    void translatesKnownMcMmoSkills() {
        assertEquals("驯兽", LevelGate.skillName("TAMING"));
        assertEquals("剑术", LevelGate.skillName("swords"));
    }

    @Test
    void keepsUnknownSkillNames() {
        assertEquals("CUSTOM_SKILL", LevelGate.skillName("CUSTOM_SKILL"));
    }
}
