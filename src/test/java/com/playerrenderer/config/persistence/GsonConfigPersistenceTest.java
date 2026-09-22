package com.playerrenderer.config.persistence;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.playerrenderer.config.Configs;
import com.playerrenderer.config.model.ConfigOption;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GsonConfigPersistenceTest {
    @TempDir
    Path dir;

    private static void write(Path file, String json) throws IOException {
        Files.write(file, json.getBytes(StandardCharsets.UTF_8));
    }

    private static Configs changedConfigs() {
        Configs configs = new Configs();
        configs.displayPaperDoll.setValue(false);
        configs.rotationMode.setValue(Configs.RotationMode.LOOK_AROUND);
        configs.offsetX.setValue(0.5);
        configs.size.setValue(1.25);
        configs.mirrored.setValue(false);
        configs.poseOffsetMethod.setValue(Configs.PoseOffsetMethod.FORCE_STANDING);
        configs.worldLightMin.setValue(7);
        configs.playerName.setValue("Жора_42");
        configs.lastConfigTabIdx.setValue(3);
        return configs;
    }

    @Test
    void roundTripKeepsEveryValue() {
        Path file = dir.resolve("playerrenderer.json");
        Configs saved = changedConfigs();
        assertTrue(new GsonConfigPersistence(file).save(saved.getOptions()));

        Configs loaded = new Configs();
        assertTrue(new GsonConfigPersistence(file).load(loaded.getOptions()));
        for (int i = 0; i < saved.getOptions().size(); i++) {
            assertEquals(saved.getOptions().get(i).getValue(), loaded.getOptions().get(i).getValue(),
                    saved.getOptions().get(i).getId());
        }
    }

    @Test
    void layoutIsCategoryThenOption() throws IOException {
        Path file = dir.resolve("playerrenderer.json");
        new GsonConfigPersistence(file).save(changedConfigs().getOptions());
        JsonObject root = new JsonParser().parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject general = root.getAsJsonObject("playerrenderer:general");
        assertEquals(1.25, general.get("playerrenderer:size").getAsDouble());
        assertEquals("LOOK_AROUND", general.get("playerrenderer:rotation_mode").getAsString());
        assertFalse(general.get("playerrenderer:display_paperdoll").getAsBoolean());
        assertEquals(7, root.getAsJsonObject("playerrenderer:details").get("playerrenderer:world_light_min").getAsInt());
        assertEquals(3, root.getAsJsonObject("playerrenderer:hidden").get("playerrenderer:last_config_tab_idx").getAsInt());
    }

    @Test
    void saveLeavesNoTemporaryFile() throws IOException {
        Path file = dir.resolve("playerrenderer.json");
        GsonConfigPersistence persistence = new GsonConfigPersistence(file);
        assertTrue(persistence.save(new Configs().getOptions()));
        assertTrue(persistence.save(changedConfigs().getOptions()));
        try (Stream<Path> files = Files.list(dir)) {
            assertEquals("playerrenderer.json", files.map(p -> p.getFileName().toString()).collect(Collectors.joining(",")));
        }
    }

    @Test
    void saveCreatesMissingDirectories() {
        Path file = dir.resolve("a").resolve("b").resolve("playerrenderer.json");
        assertTrue(new GsonConfigPersistence(file).save(new Configs().getOptions()));
        assertTrue(Files.isRegularFile(file));
    }

    @Test
    void missingFileKeepsDefaults() {
        Configs configs = new Configs();
        assertFalse(new GsonConfigPersistence(dir.resolve("none.json")).load(configs.getOptions()));
        assertAllDefault(configs);
    }

    @Test
    void brokenJsonKeepsDefaults() throws IOException {
        Path file = dir.resolve("broken.json");
        write(file, "{ \"playerrenderer:general\": { \"playerrenderer:size\": 1.0, ");
        Configs configs = new Configs();
        assertFalse(new GsonConfigPersistence(file).load(configs.getOptions()));
        assertAllDefault(configs);
    }

    @Test
    void nonObjectTopLevelKeepsDefaults() throws IOException {
        Path file = dir.resolve("array.json");
        write(file, "[1, 2, 3]");
        Configs configs = new Configs();
        assertFalse(new GsonConfigPersistence(file).load(configs.getOptions()));
        assertAllDefault(configs);
    }

    @Test
    void unknownKeysAreSkippedNotFatal() throws IOException {
        Path file = dir.resolve("mixed.json");
        write(file, "{"
                + "\"playerrenderer:general\": {"
                + "  \"playerrenderer:old_option\": 5,"
                + "  \"playerrenderer:size\": 0.5"
                + "},"
                + "\"playerrenderer:gone\": { \"x\": 1 },"
                + "\"playerrenderer:details\": { \"playerrenderer:player_name\": \"Alex\" }"
                + "}");
        Configs configs = new Configs();
        assertFalse(new GsonConfigPersistence(file).load(configs.getOptions()), "an unclean load reports false");
        assertEquals(0.5, configs.size.getValue(), "options after the unknown one still load");
        assertEquals("Alex", configs.playerName.getValue(), "categories after the unknown one still load");
    }

    @Test
    void wrongTypesAndBadValuesAreSkipped() throws IOException {
        Path file = dir.resolve("types.json");
        write(file, "{"
                + "\"playerrenderer:general\": {"
                + "  \"playerrenderer:display_paperdoll\": \"yes\","
                + "  \"playerrenderer:rotation_mode\": \"SIDEWAYS\","
                + "  \"playerrenderer:size\": 7.0,"
                + "  \"playerrenderer:offset_x\": [1],"
                + "  \"playerrenderer:mirrored\": false"
                + "},"
                + "\"playerrenderer:details\": {"
                + "  \"playerrenderer:world_light_min\": 2.5,"
                + "  \"playerrenderer:player_name\": 12"
                + "}"
                + "}");
        Configs configs = new Configs();
        new GsonConfigPersistence(file).load(configs.getOptions());
        assertTrue(configs.displayPaperDoll.getValue());
        assertEquals(Configs.RotationMode.LOCK, configs.rotationMode.getValue());
        assertEquals(0.1, configs.size.getValue(), "out of range is refused by the option");
        assertEquals(0.08, configs.offsetX.getValue());
        assertEquals(2, configs.worldLightMin.getValue(), "a fraction is not an integer");
        assertEquals("", configs.playerName.getValue());
        assertFalse(configs.mirrored.getValue(), "the valid value in the same category still loads");
    }

    private static void assertAllDefault(Configs configs) {
        for (ConfigOption<?> option : configs.getOptions()) {
            assertTrue(option.isValueDefault(), option.toString());
        }
    }
}
