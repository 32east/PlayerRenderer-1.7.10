package com.playerrenderer.config;

import com.playerrenderer.ModInfo;
import com.playerrenderer.config.model.ConfigOption;
import com.playerrenderer.config.model.SimpleNumericOption;
import com.playerrenderer.config.model.SimpleOption;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Every option of the mod, in the order the config screen lists them.
 *
 * <p>Same ids, defaults and ranges as the 1.21 version of the mod, except the head and body yaw ranges: they belong to
 * the Look Around rotation mode, which is new here, and default to how far it turns. The 1.21 Lock read them too, with
 * defaults of 0; Lock here ignores them and stays as still as it was with those. Left out, because 1.7.10 has nothing
 * for them to act on:
 * the swimming/crawling offset (no swimming pose before 1.13) and the background blur toggle (1.7.10 menus do not
 * blur). The elytra offset and the spectator switch stay: GT New Horizons gets both from Et Futurum Requiem.</p>
 */
public class Configs {
    public static final String GENERAL_CATEGORY = ModInfo.path("general");
    public static final String ROTATIONS_CATEGORY = ModInfo.path("rotations");
    public static final String POSTURES_CATEGORY = ModInfo.path("postures");
    public static final String DETAILS_CATEGORY = ModInfo.path("details");
    public static final String HIDDEN_CATEGORY = ModInfo.path("hidden");

    public final SimpleOption<Boolean> displayPaperDoll = new SimpleOption<>(GENERAL_CATEGORY, ModInfo.path("display_paperdoll"), true);
    public final SimpleOption<RotationMode> rotationMode = new SimpleOption<>(GENERAL_CATEGORY, ModInfo.path("rotation_mode"), RotationMode.LOCK);
    public final SimpleNumericOption<Double> offsetX = new SimpleNumericOption<>(GENERAL_CATEGORY, ModInfo.path("offset_x"), 0.08, -0.5, 1.5);
    public final SimpleNumericOption<Double> offsetY = new SimpleNumericOption<>(GENERAL_CATEGORY, ModInfo.path("offset_y"), 0.23, -0.5, 2.5);
    public final SimpleNumericOption<Double> rotationX = new SimpleNumericOption<>(GENERAL_CATEGORY, ModInfo.path("rotation_x"), -4.96, -180D, 180D);
    public final SimpleNumericOption<Double> rotationY = new SimpleNumericOption<>(GENERAL_CATEGORY, ModInfo.path("rotation_y"), -4.96, -180D, 180D);
    public final SimpleNumericOption<Double> rotationZ = new SimpleNumericOption<>(GENERAL_CATEGORY, ModInfo.path("rotation_z"), 0D, -180D, 180D);
    public final SimpleNumericOption<Double> size = new SimpleNumericOption<>(GENERAL_CATEGORY, ModInfo.path("size"), 0.1, 0D, 2D);
    public final SimpleOption<Boolean> mirrored = new SimpleOption<>(GENERAL_CATEGORY, ModInfo.path("mirrored"), true);
    public final SimpleNumericOption<Double> pitch = new SimpleNumericOption<>(ROTATIONS_CATEGORY, ModInfo.path("pitch"), 0D, -90D, 90D);
    public final SimpleNumericOption<Double> pitchRange = new SimpleNumericOption<>(ROTATIONS_CATEGORY, ModInfo.path("pitch_range"), 20D, 0D, 90D);
    public final SimpleNumericOption<Double> headYaw = new SimpleNumericOption<>(ROTATIONS_CATEGORY, ModInfo.path("head_yaw"), -7.5D, -180D, 180D);
    public final SimpleNumericOption<Double> headYawRange = new SimpleNumericOption<>(ROTATIONS_CATEGORY, ModInfo.path("head_yaw_range"), 60D, 0D, 180D);
    public final SimpleNumericOption<Double> bodyYaw = new SimpleNumericOption<>(ROTATIONS_CATEGORY, ModInfo.path("body_yaw"), 0D, -180D, 180D);
    public final SimpleNumericOption<Double> bodyYawRange = new SimpleNumericOption<>(ROTATIONS_CATEGORY, ModInfo.path("body_yaw_range"), 25D, 0D, 180D);
    public final SimpleOption<PoseOffsetMethod> poseOffsetMethod = new SimpleOption<>(POSTURES_CATEGORY, ModInfo.path("pose_offset_method"), PoseOffsetMethod.AUTO);
    public final SimpleNumericOption<Double> sneakOffsetY = new SimpleNumericOption<>(POSTURES_CATEGORY, ModInfo.path("sneak_offset_y"), -0.35, -3D, 3D);
    public final SimpleNumericOption<Double> elytraOffsetY = new SimpleNumericOption<>(POSTURES_CATEGORY, ModInfo.path("elytra_offset_y"), -1.22, -3D, 3D);
    public final SimpleOption<Boolean> hurtFlash = new SimpleOption<>(DETAILS_CATEGORY, ModInfo.path("hurt_flash"), true);
    public final SimpleOption<Boolean> swingHands = new SimpleOption<>(DETAILS_CATEGORY, ModInfo.path("swing_hands"), true);
    public final SimpleNumericOption<Double> lightDegree = new SimpleNumericOption<>(DETAILS_CATEGORY, ModInfo.path("light_degree"), 0D, -180D, 180D);
    public final SimpleOption<Boolean> useWorldLight = new SimpleOption<>(DETAILS_CATEGORY, ModInfo.path("use_world_light"), true);
    public final SimpleNumericOption<Integer> worldLightMin = new SimpleNumericOption<>(DETAILS_CATEGORY, ModInfo.path("world_light_min"), 2, 0, 15);
    public final SimpleOption<Boolean> renderVehicle = new SimpleOption<>(DETAILS_CATEGORY, ModInfo.path("render_vehicle"), true);
    public final SimpleOption<Boolean> pauseGameOnConfigScreen = new SimpleOption<>(DETAILS_CATEGORY, ModInfo.path("pause_game_on_config_screen"), true);
    public final SimpleOption<Boolean> visibleDuringActivity = new SimpleOption<>(DETAILS_CATEGORY, ModInfo.path("visible_during_activity"), false);
    public final SimpleOption<Boolean> hideUnderDebug = new SimpleOption<>(DETAILS_CATEGORY, ModInfo.path("hide_under_debug"), true);
    public final SimpleOption<Boolean> hideOnScreenOpen = new SimpleOption<>(DETAILS_CATEGORY, ModInfo.path("hide_on_screen_open"), false);
    public final SimpleOption<Boolean> spectatorAutoSwitch = new SimpleOption<>(DETAILS_CATEGORY, ModInfo.path("spectator_auto_switch"), true);
    public final SimpleOption<String> playerName = new SimpleOption<>(DETAILS_CATEGORY, ModInfo.path("player_name"), "");
    public final SimpleOption<Integer> lastConfigTabIdx = new SimpleOption<>(HIDDEN_CATEGORY, ModInfo.path("last_config_tab_idx"), 0);

    public final Presets topLeft = new Presets.PresetsBuilder()
            .with(offsetX, 0.08)
            .with(offsetY, 0.23)
            .with(rotationX, -4.96)
            .with(rotationY, -4.96)
            .with(rotationZ, 0D)
            .with(size, 0.1)
            .with(mirrored, true)
            .build();
    public final Presets topRight = new Presets.PresetsBuilder()
            .with(offsetX, 0.91)
            .with(offsetY, 0.23)
            .with(rotationX, -4.96)
            .with(rotationY, -4.96)
            .with(rotationZ, 0D)
            .with(size, 0.1)
            .with(mirrored, false)
            .build();
    public final Presets bottomLeft = new Presets.PresetsBuilder()
            .with(offsetX, 0.14)
            .with(offsetY, 1.27)
            .with(rotationX, 0D)
            .with(rotationY, 0D)
            .with(rotationZ, 0D)
            .with(size, 0.29)
            .with(mirrored, true)
            .build();
    public final Presets bottomRight = new Presets.PresetsBuilder()
            .with(offsetX, 0.85)
            .with(offsetY, 1.27)
            .with(rotationX, 0D)
            .with(rotationY, 0D)
            .with(rotationZ, 0D)
            .with(size, 0.29)
            .with(mirrored, false)
            .build();

    private final List<ConfigOption<?>> options;

    public Configs() {
        // Listed by hand rather than found by reflection: the screen shows them in this order, and
        // Class.getFields() does not promise declaration order. A unit test checks that none is missing.
        this.options = Collections.unmodifiableList(Arrays.<ConfigOption<?>>asList(
                displayPaperDoll, rotationMode, offsetX, offsetY, rotationX, rotationY, rotationZ, size, mirrored,
                pitch, pitchRange, headYaw, headYawRange, bodyYaw, bodyYawRange,
                poseOffsetMethod, sneakOffsetY, elytraOffsetY,
                hurtFlash, swingHands, lightDegree, useWorldLight, worldLightMin, renderVehicle,
                pauseGameOnConfigScreen, visibleDuringActivity, hideUnderDebug, hideOnScreenOpen,
                spectatorAutoSwitch, playerName,
                lastConfigTabIdx));

        Set<String> unique = new HashSet<>();
        for (ConfigOption<?> option : this.options) {
            if (!unique.add(option.getCategory() + "|" + option.getId())) {
                throw new IllegalStateException("Duplicated option id: " + option.getId() + " in category " + option.getCategory());
            }
        }
    }

    public List<ConfigOption<?>> getOptions() {
        return this.options;
    }

    /** Puts every option back to its default. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void resetAll() {
        for (ConfigOption option : this.options) {
            option.setValue(option.getDefaultValue());
        }
    }

    public enum PoseOffsetMethod {
        AUTO, MANUAL, FORCE_STANDING, DISABLED
    }

    /** The config file stores the names; the settings screen's button steps through them in this order. */
    public enum RotationMode {
        UNLOCK, LOCK, LOOK_AROUND
    }

    @FunctionalInterface
    public interface Presets {
        void load();

        class PresetsBuilder {
            private final List<Runnable> presets = new ArrayList<>();

            public <T> PresetsBuilder with(ConfigOption<T> option, T value) {
                this.presets.add(() -> option.setValue(value));
                return this;
            }

            public Presets build() {
                List<Runnable> steps = new ArrayList<>(this.presets);
                return () -> steps.forEach(Runnable::run);
            }
        }
    }
}
