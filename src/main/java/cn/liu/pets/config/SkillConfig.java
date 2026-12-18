package cn.liu.pets.config;

import java.util.List;

/** One configured trigger or timer: its actions and optional per-skill settings. */
public record SkillConfig(List<String> actions, int cooldown, String animation) {
    /** cooldown == -1 means the default is supplied by the runtime (legacy manual signals use 20 tick). */
    public boolean hasExplicitCooldown() {
        return cooldown >= 0;
    }
}
