package cn.liu.pets.config;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public record PetCatalog(Map<Path, YamlConfiguration> files, List<String> issues) {
    public static PetCatalog read(Path folder) {
        var files = new LinkedHashMap<Path,YamlConfiguration>();
        List<String> issues = new ArrayList<>();
        try (var paths = Files.walk(folder)) {
            for (var path : paths.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".yml")).sorted().toList()) {
                var config = new YamlConfiguration();
                try {
                    config.load(path.toFile());
                    files.put(folder.relativize(path), config);
                } catch (Exception e) {
                    issues.add(folder.relativize(path) + " · " + e.getMessage());
                }
            }
        } catch (IOException | java.io.UncheckedIOException e) {
            issues.add("读取 Pets 目录失败 " + e.getMessage());
        }
        if (files.isEmpty() && issues.isEmpty()) issues.add("Pets 目录内没有 .yml 文件");
        return new PetCatalog(files, issues);
    }

    // Material and entity lookups run on the server thread.
    public Map<String,Definition> resolve() {
        var loaded = new TreeMap<String,Definition>(String.CASE_INSENSITIVE_ORDER);
        files.forEach((path, config) -> {
            try {
                var pet = Definition.load(path.toFile(), config);
                if (loaded.putIfAbsent(pet.id(), pet) != null)
                    issues.add(path + " · 重复 ID " + pet.id());
            } catch (RuntimeException e) {
                issues.add(path + " · " + e.getMessage());
            }
        });
        return Collections.unmodifiableMap(loaded);
    }
}
