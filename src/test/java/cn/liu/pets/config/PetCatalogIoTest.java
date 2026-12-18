package cn.liu.pets.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PetCatalogIoTest {
    @TempDir
    Path directory;

    @Test
    void readsYmlFilesRecursivelyAndIgnoresDisabledFiles() throws Exception {
        Path nested = Files.createDirectories(directory.resolve("pack"));
        Files.writeString(nested.resolve("frost.yml"), "Id: frost\nName: Frost\n");
        Files.writeString(directory.resolve("fox.yml"), "Id: fox\nName: Fox\n");
        Files.writeString(directory.resolve("off.yml.disabled"), "Id: ignored\n");
        Files.writeString(directory.resolve("notes.txt"), "not pet config");

        PetCatalog catalog = PetCatalog.read(directory);

        assertTrue(catalog.issues().isEmpty());
        assertEquals(2, catalog.files().size());
        assertEquals("Frost", catalog.files().get(Path.of("pack", "frost.yml")).getString("Name"));
        assertEquals("Fox", catalog.files().get(Path.of("fox.yml")).getString("Name"));
    }

    @Test
    void reportsMalformedYamlButKeepsOtherFiles() throws Exception {
        Files.writeString(directory.resolve("good.yml"), "Id: fox\n");
        Files.writeString(directory.resolve("broken.yml"), "Id: [not closed\n");

        PetCatalog catalog = PetCatalog.read(directory);

        assertEquals(1, catalog.files().size());
        assertEquals(1, catalog.issues().size());
        assertTrue(catalog.issues().getFirst().contains("broken.yml"));
    }

    @Test
    void reportsEmptyDirectory() {
        PetCatalog catalog = PetCatalog.read(directory);

        assertTrue(catalog.files().isEmpty());
        assertEquals(1, catalog.issues().size());
        assertTrue(catalog.issues().getFirst().contains(".yml"));
    }
}
