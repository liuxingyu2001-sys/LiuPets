package cn.liu.pets.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextTest {
    @Test
    void rendersProgressBarAndClamps() {
        assertEquals("§a▰▰▰§8▰▰▰▰▰▰▰", Text.progressBar(3, 10));
        assertEquals("§8▰▰▰▰", Text.progressBar(-5, 4));
        assertEquals("§a▰▰", Text.progressBar(99, 2));
    }

    @Test
    void rendersCompactNumbers() {
        assertEquals("4", Text.number(4.0));
        assertEquals("2.5", Text.number(2.50));
        assertEquals("0.05", Text.number(0.0500));
    }
}
