package com.playerrenderer.config;

import com.playerrenderer.config.model.ConfigOption;
import com.playerrenderer.config.model.RangedConfigOption;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigsTest {
    /** Id, default, min, max of every option: the 1.21 version's, except the head and body yaw ranges (Look Around's). */
    private static final Object[][] EXPECTED = {
            {"playerrenderer:display_paperdoll", true, null, null},
            {"playerrenderer:rotation_mode", Configs.RotationMode.LOCK, null, null},
            {"playerrenderer:offset_x", 0.08, -0.5, 1.5},
            {"playerrenderer:offset_y", 0.23, -0.5, 2.5},
            {"playerrenderer:rotation_x", -4.96, -180.0, 180.0},
            {"playerrenderer:rotation_y", -4.96, -180.0, 180.0},
            {"playerrenderer:rotation_z", 0.0, -180.0, 180.0},
            {"playerrenderer:size", 0.1, 0.0, 2.0},
            {"playerrenderer:mirrored", true, null, null},
            {"playerrenderer:pitch", 0.0, -90.0, 90.0},
            {"playerrenderer:pitch_range", 20.0, 0.0, 90.0},
            {"playerrenderer:head_yaw", -7.5, -180.0, 180.0},
            {"playerrenderer:head_yaw_range", 60.0, 0.0, 180.0},
            {"playerrenderer:body_yaw", 0.0, -180.0, 180.0},
            {"playerrenderer:body_yaw_range", 25.0, 0.0, 180.0},
            {"playerrenderer:pose_offset_method", Configs.PoseOffsetMethod.AUTO, null, null},
            {"playerrenderer:sneak_offset_y", -0.35, -3.0, 3.0},
            {"playerrenderer:elytra_offset_y", -1.22, -3.0, 3.0},
            {"playerrenderer:hurt_flash", true, null, null},
            {"playerrenderer:swing_hands", true, null, null},
            {"playerrenderer:light_degree", 0.0, -180.0, 180.0},
            {"playerrenderer:use_world_light", true, null, null},
            {"playerrenderer:world_light_min", 2, 0, 15},
            {"playerrenderer:render_vehicle", true, null, null},
            {"playerrenderer:pause_game_on_config_screen", true, null, null},
            {"playerrenderer:visible_during_activity", false, null, null},
            {"playerrenderer:hide_under_debug", true, null, null},
            {"playerrenderer:hide_on_screen_open", false, null, null},
            {"playerrenderer:spectator_auto_switch", true, null, null},
            {"playerrenderer:player_name", "", null, null},
            {"playerrenderer:last_config_tab_idx", 0, null, null},
    };

    @Test
    void everyOptionFieldIsListedInOrder() throws Exception {
        Configs configs = new Configs();
        List<ConfigOption<?>> fields = new ArrayList<>();
        for (Field field : Configs.class.getFields()) {
            if (ConfigOption.class.isAssignableFrom(field.getType())) {
                fields.add((ConfigOption<?>) field.get(configs));
            }
        }
        assertEquals(fields.size(), configs.getOptions().size(), "an option field is missing from getOptions()");
        assertTrue(configs.getOptions().containsAll(fields));
    }

    @Test
    void idsDefaultsAndRangesMatchThe121Version() {
        Configs configs = new Configs();
        List<ConfigOption<?>> options = configs.getOptions();
        assertEquals(EXPECTED.length, options.size());
        for (int i = 0; i < EXPECTED.length; i++) {
            ConfigOption<?> option = options.get(i);
            assertEquals(EXPECTED[i][0], option.getId(), "order or id at index " + i);
            assertEquals(EXPECTED[i][1], option.getDefaultValue(), option.getId());
            assertEquals(EXPECTED[i][1], option.getValue(), option.getId());
            if (EXPECTED[i][2] != null) {
                assertTrue(option instanceof RangedConfigOption, option.getId() + " should be ranged");
                assertEquals(EXPECTED[i][2], ((RangedConfigOption<?>) option).getMin(), option.getId());
                assertEquals(EXPECTED[i][3], ((RangedConfigOption<?>) option).getMax(), option.getId());
            }
        }
    }

    @Test
    void categoriesComeInTabOrder() {
        Map<String, Integer> firstIndex = new LinkedHashMap<>();
        List<ConfigOption<?>> options = new Configs().getOptions();
        for (int i = 0; i < options.size(); i++) {
            firstIndex.putIfAbsent(options.get(i).getCategory(), i);
        }
        assertEquals(Arrays.asList(Configs.GENERAL_CATEGORY, Configs.ROTATIONS_CATEGORY, Configs.POSTURES_CATEGORY,
                Configs.DETAILS_CATEGORY, Configs.HIDDEN_CATEGORY), new ArrayList<>(firstIndex.keySet()));
    }

    @Test
    void translationKeysFollowTheOptionId() {
        Configs configs = new Configs();
        assertEquals("config.playerrenderer.option.offset_x", configs.offsetX.getNameKey());
        assertEquals("config.playerrenderer.option.offset_x.desc", configs.offsetX.getDescriptionKey());
    }

    @Test
    void enumOptionsReportTheirEnumType() {
        Configs configs = new Configs();
        assertSame(Configs.RotationMode.class, configs.rotationMode.getType());
        assertSame(Configs.PoseOffsetMethod.class, configs.poseOffsetMethod.getType());
    }

    @Test
    void rotationModesKeepTheirNamesAndOrder() {
        // The config file stores the names, and the settings screen's button steps through them in this order
        assertArrayEquals(new Configs.RotationMode[]{Configs.RotationMode.UNLOCK, Configs.RotationMode.LOCK,
                Configs.RotationMode.LOOK_AROUND}, Configs.RotationMode.values());
        assertEquals("LOOK_AROUND", Configs.RotationMode.LOOK_AROUND.name());
    }

    @Test
    void presetsSetTheirValues() {
        Configs configs = new Configs();
        configs.bottomRight.load();
        assertEquals(0.85, configs.offsetX.getValue());
        assertEquals(1.27, configs.offsetY.getValue());
        assertEquals(0.0, configs.rotationX.getValue());
        assertEquals(0.0, configs.rotationY.getValue());
        assertEquals(0.29, configs.size.getValue());
        assertFalse(configs.mirrored.getValue());

        configs.topRight.load();
        assertEquals(0.91, configs.offsetX.getValue());
        assertEquals(0.23, configs.offsetY.getValue());
        assertEquals(-4.96, configs.rotationX.getValue());
        assertEquals(0.1, configs.size.getValue());
        assertFalse(configs.mirrored.getValue());

        configs.bottomLeft.load();
        assertEquals(0.14, configs.offsetX.getValue());
        assertTrue(configs.mirrored.getValue());

        configs.topLeft.load();
        for (ConfigOption<?> option : configs.getOptions()) {
            assertTrue(option.isValueDefault(), "top left is the default layout, but " + option + " differs");
        }
    }

    @Test
    void resetAllRestoresDefaults() {
        Configs configs = new Configs();
        configs.size.setValue(1.5);
        configs.playerName.setValue("Notch");
        configs.rotationMode.setValue(Configs.RotationMode.UNLOCK);
        configs.resetAll();
        for (ConfigOption<?> option : configs.getOptions()) {
            assertTrue(option.isValueDefault(), option.toString());
        }
    }
}
