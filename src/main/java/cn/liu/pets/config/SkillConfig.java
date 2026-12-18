package cn.liu.pets.config;

import java.util.List;

/** One configured trigger or timer: its actions and optional per-skill settings. */
public record SkillConfig(List<String> actions, int cooldown, String animation, int unlockLevel) {
    /** cooldown == -1 means the default is supplied by the runtime (legacy manual signals use 20 tick). */
    public boolean hasExplicitCooldown() {
        return cooldown >= 0;
    }

    public boolean unlocked(int level) {
        return level >= unlockLevel;
    }
}
