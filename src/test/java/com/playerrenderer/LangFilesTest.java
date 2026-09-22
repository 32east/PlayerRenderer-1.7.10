package com.playerrenderer;

import com.playerrenderer.config.Configs;
import com.playerrenderer.config.gui.TextUtil;
import com.playerrenderer.config.model.ConfigOption;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/** Every key the code asks for exists in every language, and the files parse the way 1.7.10 reads them. */
class LangFilesTest {
    private static final List<String> LANGUAGES = Arrays.asList("en_US", "ru_RU", "zh_CN", "zh_TW");

    /** Parses like 1.7.10's {@code LanguageMap}: one key=value per line, split at the first '='. */
    private static Map<String, String> load(String language) throws IOException {
        String path = "/assets/playerrenderer/lang/" + language + ".lang";
        InputStream in = LangFilesTest.class.getResourceAsStream(path);
        assertNotNull(in, path + " is missing");
        Map<String, String> map = new LinkedHashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            int number = 0;
            while ((line = reader.readLine()) != null) {
                number++;
                if (line.isEmpty() || line.startsWith("#")) continue;
                int eq = line.indexOf('=');
                if (eq <= 0) fail(language + ":" + number + " is not key=value: " + line);
                String key = line.substring(0, eq);
                if (map.put(key, line.substring(eq + 1)) != null) fail(language + ": duplicate key " + key);
            }
        }
        return map;
    }

    private static List<String> requiredKeys() {
        List<String> keys = new ArrayList<>();
        Configs configs = new Configs();
        for (ConfigOption<?> option : configs.getOptions()) {
            if (option.getCategory().equals(Configs.HIDDEN_CATEGORY)) continue;
            keys.add(option.getNameKey());
            keys.add(option.getDescriptionKey());
            if (option.getType().isEnum()) {
                for (Object constant : option.getType().getEnumConstants()) {
                    Enum<?> e = (Enum<?>) constant;
                    keys.add("config.playerrenderer.enum." + e.getDeclaringClass().getSimpleName() + "." + e.name());
                }
            }
        }
        for (String category : Arrays.asList("general", "rotations", "postures", "details")) {
            keys.add("config.playerrenderer.category." + category);
        }
        for (String preset : Arrays.asList("top_left", "top_right", "bottom_left", "bottom_right")) {
            keys.add("config.playerrenderer.presets." + preset);
        }
        keys.addAll(Arrays.asList(
                "config.playerrenderer.on", "config.playerrenderer.off", "config.playerrenderer.reset",
                "config.playerrenderer.option.presets", "config.playerrenderer.option.presets.desc",
                "config.playerrenderer.button.visual_config_editor",
                "config.playerrenderer.option.visual_config_editor.desc",
                "config.playerrenderer.option.visual_config_editor_not_available.desc",
                "key.playerrenderer.category", "key.playerrenderer.showPaperDoll", "key.playerrenderer.openConfigGui"));
        return keys;
    }

    @Test
    void everyLanguageHasEveryKeyTheCodeUses() throws IOException {
        for (String language : LANGUAGES) {
            Map<String, String> map = load(language);
            for (String key : requiredKeys()) {
                assertTrue(map.containsKey(key), language + " lacks " + key);
                assertFalse(map.get(key).trim().isEmpty(), language + " has an empty " + key);
            }
        }
    }

    @Test
    void languagesHaveTheSameKeys() throws IOException {
        Map<String, String> english = load("en_US");
        for (String language : LANGUAGES) {
            assertEquals(english.keySet(), load(language).keySet(), language);
        }
    }

    @Test
    void noStaleKeys() throws IOException {
        List<String> required = requiredKeys();
        for (String language : LANGUAGES) {
            for (Map.Entry<String, String> entry : load(language).entrySet()) {
                assertTrue(required.contains(entry.getKey()), language + " has a key nothing uses: " + entry.getKey());
            }
        }
    }

    @Test
    void formattingCodesAreValid() throws IOException {
        for (String language : LANGUAGES) {
            for (Map.Entry<String, String> entry : load(language).entrySet()) {
                String value = entry.getValue();
                for (int i = value.indexOf('§'); i >= 0; i = value.indexOf('§', i + 1)) {
                    assertTrue(i + 1 < value.length() && "0123456789abcdefklmnor".indexOf(value.charAt(i + 1)) >= 0,
                            language + " " + entry.getKey() + ": bad formatting code");
                }
            }
        }
    }

    @Test
    void tooltipsSplitOnTheLiteralEscape() throws IOException {
        String desc = load("en_US").get("config.playerrenderer.option.visual_config_editor.desc");
        List<String> parts = TextUtil.splitLiteralNewlines(desc);
        assertEquals(5, parts.size(), parts.toString());
        assertEquals("", parts.get(1));
        assertTrue(parts.get(2).startsWith("§eLeft Click§r"));
    }

    @Test
    void theOldNameIsGone() throws IOException {
        for (String language : LANGUAGES) {
            for (Map.Entry<String, String> entry : load(language).entrySet()) {
                String line = (entry.getKey() + "=" + entry.getValue()).toLowerCase();
                assertFalse(line.contains("ayame"), language + ": " + line);
            }
        }
    }
}
