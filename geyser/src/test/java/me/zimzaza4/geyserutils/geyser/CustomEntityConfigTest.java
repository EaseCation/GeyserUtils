package me.zimzaza4.geyserutils.geyser;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CustomEntityConfigTest {
    private static InputStream json(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test void bundledDefaultHasTheOrnamentAndPetIdsAndTheFourPlayerProperties() throws IOException {
        List<String> warnings = new ArrayList<>();
        CustomEntityConfig config;
        try (InputStream in = CustomEntityConfig.bundled()) {
            config = CustomEntityConfig.parse(in, warnings::add);
        }
        assertEquals(List.of(), warnings);
        assertEquals(20, config.entities().stream().filter(id -> id.startsWith("easecation:ornament_")).count());
        assertEquals(96, config.entities().stream().filter(id -> id.startsWith("easecation:pet_")).count());
        assertEquals(5, config.entities().stream().filter(id -> id.startsWith("easecation:") && !id.startsWith("easecation:ornament_") && !id.startsWith("easecation:pet_")).count());
        assertTrue(config.entities().contains("easecation:pet_hd_binglu"));
        assertEquals(List.of("easecation:custom", "easecation:custom_spectator", "easecation:custom_armor_status",
                        "easecation:defense"),
                config.playerProperties().stream().map(CustomEntityConfig.PlayerProperty::identifier).toList());
        config.playerProperties().forEach(p -> {
            assertEquals(CustomEntityConfig.PropertyKind.BOOL, p.kind());
            assertEquals(false, p.defaultValue());
        });
    }

    @Test void skipsInvalidAndDuplicateEntries() throws IOException {
        List<String> warnings = new ArrayList<>();
        CustomEntityConfig config = CustomEntityConfig.parse(json("""
                {
                  // comments and trailing commas are tolerated
                  "entities": ["a:b", "a:b", "NoNamespace", 3, " c:d ",],
                  "playerProperties": [
                    "x:flag",
                    {"identifier": "x:flag"},
                    {"identifier": "minecraft:vanilla"},
                    {"identifier": "x:level", "type": "int", "min": 0, "max": 3, "default": 1},
                    {"identifier": "x:bad_range", "type": "int", "min": 5, "max": 3},
                    {"identifier": "x:speed", "type": "float", "min": -1.5, "max": 2},
                    {"identifier": "x:bad_default", "type": "bool", "default": "yes"},
                    {"identifier": "x:what", "type": "string"}
                  ],
                  "unknownKey": 1
                }
                """), warnings::add);
        assertEquals(List.of("a:b", "c:d"), config.entities());
        assertEquals(List.of("x:flag", "x:level", "x:speed"),
                config.playerProperties().stream().map(CustomEntityConfig.PlayerProperty::identifier).toList());
        var level = config.playerProperties().get(1);
        assertEquals(CustomEntityConfig.PropertyKind.INT, level.kind());
        assertEquals(1, level.defaultValue());
        var speed = config.playerProperties().get(2);
        assertEquals(-1.5f, speed.min());
        assertEquals(-1.5f, speed.defaultValue());
        assertEquals(8, warnings.size(), warnings.toString());
    }

    @Test void capsPlayerPropertiesAt32() throws IOException {
        StringBuilder props = new StringBuilder();
        for (int i = 0; i < 40; i++) props.append(i == 0 ? "" : ",").append("\"x:p").append(i).append('"');
        List<String> warnings = new ArrayList<>();
        var config = CustomEntityConfig.parse(json("{\"playerProperties\": [" + props + "]}"), warnings::add);
        assertEquals(32, config.playerProperties().size());
        assertEquals(8, warnings.size());
    }

    @Test void rejectsWrongShapes() {
        assertThrows(IOException.class, () -> CustomEntityConfig.parse(json("[]"), w -> { }));
        assertThrows(IOException.class, () -> CustomEntityConfig.parse(json("{\"entities\": \"a:b\"}"), w -> { }));
        assertThrows(IOException.class, () -> CustomEntityConfig.parse(json("{\"entities\": ["), w -> { }));
    }

    @Test void writesTheDefaultOnceAndFallsBackWhenTheFileIsBroken(@TempDir Path dir) throws IOException {
        List<String> info = new ArrayList<>(), warn = new ArrayList<>();
        Path folder = dir.resolve("geyserutils");
        var first = CustomEntityConfig.load(folder, info::add, warn::add);
        assertTrue(Files.exists(folder.resolve(CustomEntityConfig.FILE_NAME)));
        assertEquals(121, first.entities().size());
        assertEquals(List.of(), warn);

        Files.writeString(folder.resolve(CustomEntityConfig.FILE_NAME), "{\"entities\": [\"only:one\"]}");
        assertEquals(List.of("only:one"), CustomEntityConfig.load(folder, info::add, warn::add).entities());

        Files.writeString(folder.resolve(CustomEntityConfig.FILE_NAME), "{ not json");
        var fallback = CustomEntityConfig.load(folder, info::add, warn::add);
        assertEquals(121, fallback.entities().size());
        assertEquals(1, warn.size());
        assertEquals("{ not json", Files.readString(folder.resolve(CustomEntityConfig.FILE_NAME)), "user file kept");
    }
}
