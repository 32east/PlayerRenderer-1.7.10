package com.playerrenderer.debug;

import com.mojang.authlib.GameProfile;
import com.playerrenderer.ClientSetup;
import com.playerrenderer.ModInfo;
import com.playerrenderer.PlayerRenderer;
import com.playerrenderer.compat.EtFuturumCompat;
import com.playerrenderer.config.Configs;
import com.playerrenderer.config.gui.ConfigScreen;
import com.playerrenderer.config.gui.ConfigWidgetRegistry;
import com.playerrenderer.config.gui.GuiFactory;
import com.playerrenderer.config.gui.VisualConfigEditorScreen;
import com.playerrenderer.config.gui.widget.ConfigButton;
import com.playerrenderer.config.gui.widget.ConfigList;
import com.playerrenderer.config.gui.widget.ConfigSlider;
import com.playerrenderer.config.gui.widget.ConfigTextField;
import com.playerrenderer.config.gui.widget.Widget;
import com.playerrenderer.config.model.ConfigOption;
import com.playerrenderer.config.persistence.ConfigPersistence;
import com.playerrenderer.config.persistence.GsonConfigPersistence;
import com.playerrenderer.handler.EventHandler;
import com.playerrenderer.hud.PaperDollRenderer;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityBoat;
import net.minecraft.entity.passive.EntityPig;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.client.event.RenderPlayerEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static com.playerrenderer.PlayerRenderer.CONFIGS;

/**
 * Scripted in-game test. Boots a flat world, then checks the doll by rendering it on its own into an offscreen
 * framebuffer and measuring the pixels: where it lands, how big it is, that the mirrored doll is the exact mirror
 * image, that Lock ignores where the player looks and Look Around follows it, sneaking, hurting, night light, mounts,
 * other players,
 * the screens and the key bindings, the GL state left behind, and what happens when another mod's layer throws.
 *
 * <p>Enabled with {@code -Dplayerrenderer.autotest=true} ({@code ./gradlew runClient -Pautotest}). Results go to the
 * log as {@code [autotest] PASS/FAIL} lines and to {@code playerrenderer-autotest.txt}; screenshots and doll
 * captures go to {@code screenshots/}. Afterwards the game stays open and quits by itself only after a minute
 * without any input ({@code -Dplayerrenderer.autotest.idleExitSeconds}). Settings are redirected to a scratch file, so the
 * real {@code config/playerrenderer.json} is not touched.</p>
 */
public class AutoTest {
    public static final boolean ENABLED = Boolean.getBoolean("playerrenderer.autotest");
    /** How long to wait at the menu before creating the world; big packs need longer. */
    private static final int MENU_WAIT = Integer.getInteger("playerrenderer.autotest.menuWait", 40);
    private static final String WORLD = System.getProperty("playerrenderer.autotest.world", "prtest");
    /** After the run the game stays open, and quits once nobody has touched it for this long. */
    private static final long IDLE_EXIT_MS = Long.getLong("playerrenderer.autotest.idleExitSeconds", 60) * 1000;
    /** Window size for comparable shots; GUI scale 2 makes the GUI 640x360. */
    private static final int WIDTH = 1280, HEIGHT = 720, GUI_SCALE = 2;
    private static final int STEP_TIMEOUT = 600;
    /** Runs a short named script instead of the full suite, e.g. {@code -Dplayerrenderer.autotest.scenario=boat}. */
    private static final String SCENARIO = System.getProperty("playerrenderer.autotest.scenario", "");

    private final Minecraft mc = Minecraft.getMinecraft();
    private final PaperDollRenderer renderer = PaperDollRenderer.getInstance();
    private final List<Step> steps = new ArrayList<>();
    private final List<String> report = new ArrayList<>();
    private int stepIndex = -1;
    private int ticks;
    private int passed, failed;
    private Consumer<Float> pendingProbe;
    private boolean started;

    private File configFile;
    private ConfigPersistence realPersistence;
    /** The player's own video settings, put back before quitting in case anything writes options.txt. */
    private int savedGuiScale = -1, savedThirdPerson;
    private float savedFov;
    private boolean savedPauseOnLostFocus = true;
    private EntityOtherPlayerMP dummy;
    private static final int DUMMY_ID = -424242;

    // Test hooks for the exception-safety step
    private boolean throwInRenderPlayer;
    private boolean pushBeforeThrow;

    // Frame accounting for the "drawn every frame" check
    private boolean countFrames;
    private long frames;

    private static final class Step {
        final String name;
        final int wait;
        final Runnable action;
        /** Checked every tick after the action ran; the step is done when it returns true. */
        final java.util.function.BooleanSupplier until;
        final int timeout;

        Step(String name, int wait, Runnable action, java.util.function.BooleanSupplier until, int timeout) {
            this.name = name;
            this.wait = wait;
            this.action = action;
            this.until = until;
            this.timeout = timeout;
        }
    }

    public AutoTest() {
        buildSteps();
    }

    // --- harness -------------------------------------------------------------------------------------------------

    private void step(String name, int wait, Runnable action) {
        steps.add(new Step(name, wait, action, null, STEP_TIMEOUT));
    }

    private void stepUntil(String name, int wait, Runnable action, java.util.function.BooleanSupplier until) {
        steps.add(new Step(name, wait, action, until, STEP_TIMEOUT));
    }

    /** A step whose body runs in the render thread after a full frame, with that frame's partial ticks. */
    private void probe(String name, int wait, Consumer<Float> body) {
        steps.add(new Step(name, wait, () -> pendingProbe = body, () -> pendingProbe == null, STEP_TIMEOUT));
    }

    private void check(boolean ok, String name, String detail) {
        String line = (ok ? "PASS " : "FAIL ") + name + (detail == null || detail.isEmpty() ? "" : ": " + detail);
        if (ok) passed++;
        else failed++;
        report.add(line);
        if (ok) ModInfo.LOGGER.info("[autotest] " + line);
        else ModInfo.LOGGER.error("[autotest] " + line);
    }

    private void note(String text) {
        report.add("NOTE " + text);
        ModInfo.LOGGER.info("[autotest] " + text);
    }

    private boolean waitingForStep;
    private int waitedInStep;
    private long framesRendered;
    private long framesAtStepEnd;
    private static final int MIN_FRAMES_BETWEEN_STEPS = 2;

    private boolean idleWatch;
    private long lastActivity;
    private String lastFingerprint = "";

    /** Everything a person at the keyboard changes: where the player is and looks, screens, keys, mouse. */
    private String activityFingerprint() {
        StringBuilder sb = new StringBuilder();
        if (mc.thePlayer != null) {
            sb.append(Math.round(mc.thePlayer.rotationYaw * 10)).append(',')
                    .append(Math.round(mc.thePlayer.rotationPitch * 10)).append(',')
                    .append(Math.round(mc.thePlayer.posX * 10)).append(',')
                    .append(Math.round(mc.thePlayer.posY * 10)).append(',')
                    .append(Math.round(mc.thePlayer.posZ * 10)).append(';');
        }
        sb.append(mc.currentScreen == null ? "-" : mc.currentScreen.getClass().getName()).append(';');
        for (int key = 1; key < Keyboard.KEYBOARD_SIZE; key++) {
            if (Keyboard.isKeyDown(key)) sb.append('k').append(key);
        }
        for (int button = 0; button < org.lwjgl.input.Mouse.getButtonCount(); button++) {
            if (org.lwjgl.input.Mouse.isButtonDown(button)) sb.append('b').append(button);
        }
        sb.append(';').append(org.lwjgl.input.Mouse.getX()).append(',').append(org.lwjgl.input.Mouse.getY());
        return sb.toString();
    }

    /** Quits once the game has been left alone for {@link #IDLE_EXIT_MS}; any input starts the minute again. */
    private void watchIdle() {
        long now = System.currentTimeMillis();
        String fingerprint = activityFingerprint();
        if (!fingerprint.equals(lastFingerprint)) {
            lastFingerprint = fingerprint;
            lastActivity = now;
        } else if (now - lastActivity >= IDLE_EXIT_MS) {
            idleWatch = false;
            ModInfo.LOGGER.info("[autotest] left alone for " + IDLE_EXIT_MS / 1000 + " s, shutting down");
            mc.shutdown();
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (idleWatch) {
            watchIdle();
            return;
        }
        if (stepIndex >= steps.size()) return;
        ticks++;
        if (!started) {
            started = true;
            stepIndex = 0;
            ticks = 0;
        }
        Step step = steps.get(stepIndex);
        if (!waitingForStep) {
            if (ticks < step.wait || framesRendered - framesAtStepEnd < MIN_FRAMES_BETWEEN_STEPS) return;
            try {
                step.action.run();
            } catch (Throwable t) {
                check(false, step.name, "threw " + t);
                ModInfo.LOGGER.error("[autotest] step " + step.name + " threw", t);
            }
            waitingForStep = step.until != null;
            waitedInStep = 0;
        } else {
            waitedInStep++;
        }
        if (waitingForStep) {
            boolean done;
            try {
                done = step.until.getAsBoolean();
            } catch (Throwable t) {
                check(false, step.name, "threw " + t);
                done = true;
            }
            if (!done && waitedInStep < step.timeout) return;
            if (!done) {
                check(false, step.name, "timed out");
                pendingProbe = null;
            }
            waitingForStep = false;
        }
        stepIndex++;
        ticks = 0;
        framesAtStepEnd = framesRendered;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        framesRendered++;
        if (countFrames && mc.theWorld != null && mc.currentScreen == null) frames++;
        Consumer<Float> probe = pendingProbe;
        if (probe == null || mc.theWorld == null || mc.thePlayer == null) return;
        pendingProbe = null;
        try {
            probe.accept(event.renderTickTime);
        } catch (Throwable t) {
            check(false, "probe", "threw " + t);
            ModInfo.LOGGER.error("[autotest] probe threw", t);
        } finally {
            mc.getFramebuffer().bindFramebuffer(true);
        }
    }

    private int specialsFired;

    @SubscribeEvent
    public void onSpecials(net.minecraftforge.client.event.RenderLivingEvent.Specials.Pre event) {
        if (event.entity == dummy) specialsFired++;
    }

    @SubscribeEvent
    public void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (throwInRenderPlayer) {
            if (pushBeforeThrow) GL11.glPushMatrix();
            throw new IllegalStateException("autotest: a layer that throws");
        }
    }

    /** Renders the doll alone into an offscreen framebuffer the size of the window and reads it back. */
    private DollImage capture(float partialTicks) {
        int w = mc.displayWidth, h = mc.displayHeight;
        Framebuffer fb = new Framebuffer(w, h, true);
        try {
            fb.setFramebufferColor(0, 0, 0, 0);
            fb.framebufferClear();
            fb.bindFramebuffer(true);
            renderer.render(partialTicks);
            IntBuffer buffer = BufferUtils.createIntBuffer(w * h);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glReadPixels(0, 0, w, h, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, buffer);
            int[] bottomUp = new int[w * h];
            buffer.get(bottomUp);
            int[] topDown = new int[w * h];
            for (int y = 0; y < h; y++) {
                System.arraycopy(bottomUp, (h - 1 - y) * w, topDown, y * w, w);
            }
            return new DollImage(w, h, topDown);
        } finally {
            mc.getFramebuffer().bindFramebuffer(true);
            fb.deleteFramebuffer();
        }
    }

    /** Like {@link #capture} but returns the doll's depth, top row first; 1 where nothing was drawn. */
    private float[] captureDepth(float partialTicks) {
        int w = mc.displayWidth, h = mc.displayHeight;
        Framebuffer fb = new Framebuffer(w, h, true);
        PaperDollRenderer.keepDepthForTest = true;
        try {
            fb.setFramebufferColor(0, 0, 0, 0);
            fb.framebufferClear();
            fb.bindFramebuffer(true);
            renderer.render(partialTicks);
            FloatBuffer buffer = BufferUtils.createFloatBuffer(w * h);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glReadPixels(0, 0, w, h, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, buffer);
            float[] bottomUp = new float[w * h];
            buffer.get(bottomUp);
            float[] topDown = new float[w * h];
            for (int y = 0; y < h; y++) {
                System.arraycopy(bottomUp, (h - 1 - y) * w, topDown, y * w, w);
            }
            return topDown;
        } finally {
            PaperDollRenderer.keepDepthForTest = false;
            GL11.glDepthMask(true);
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            mc.getFramebuffer().bindFramebuffer(true);
            fb.deleteFramebuffer();
        }
    }

    /**
     * Mean x of the nearest pixels among the head's rows: the edge of the face that is closest to the viewer. A head
     * turned towards the right of the screen brings its left front edge forward, and the other way round.
     */
    private int nearestHeadX(float[] depth, int[] box) {
        int w = mc.displayWidth;
        int bottom = box[1] + (box[3] - box[1]) / 8;
        float min = 1;
        for (int y = box[1]; y <= bottom; y++) {
            for (int x = box[0]; x <= box[2]; x++) min = Math.min(min, depth[y * w + x]);
        }
        long sum = 0;
        int n = 0;
        for (int y = box[1]; y <= bottom; y++) {
            for (int x = box[0]; x <= box[2]; x++) {
                if (depth[y * w + x] <= min + 1e-5F) {
                    sum += x;
                    n++;
                }
            }
        }
        return n == 0 ? -1 : (int) (sum / n);
    }

    private void saveCapture(DollImage image, String name) {
        image.save(new File(mc.mcDataDir, "screenshots/pr-probe-" + name + ".png"));
    }

    private void shot(String name) {
        try {
            ScreenShotHelper.saveScreenshot(mc.mcDataDir, "pr-" + name + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            note("shot pr-" + name + ".png");
        } catch (Throwable t) {
            ModInfo.LOGGER.error("[autotest] screenshot failed", t);
        }
    }

    private int scale() {
        return new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor();
    }

    private static String box(int[] b) {
        return b == null ? "empty" : String.format("[%d,%d..%d,%d]", b[0], b[1], b[2], b[3]);
    }

    private EntityPlayerMP serverPlayer() {
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null) return null;
        List<?> list = server.getConfigurationManager().playerEntityList;
        return list.isEmpty() ? null : (EntityPlayerMP) list.get(0);
    }

    private void setTime(long time) {
        MinecraftServer server = MinecraftServer.getServer();
        if (server != null) {
            for (WorldServer world : server.worldServers) world.setWorldTime(time);
        }
        mc.theWorld.setWorldTime(time);
    }

    /** Holds the player still, looking at the horizon, so frames compare. */
    private void holdStill(float yaw) {
        mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = yaw;
        mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = yaw;
        mc.thePlayer.renderYawOffset = mc.thePlayer.prevRenderYawOffset = yaw;
        mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = 0;
        mc.thePlayer.limbSwingAmount = mc.thePlayer.prevLimbSwingAmount = 0;
        mc.thePlayer.swingProgress = mc.thePlayer.prevSwingProgress = 0;
        mc.thePlayer.hurtTime = 0;
        // The doll rests where the body now faces, as if the player had stood like this for a while
        renderer.settle();
    }

    private static void resize(Minecraft mc, int width, int height) {
        try {
            Display.setDisplayMode(new DisplayMode(width, height));
            mc.resize(width, height);
        } catch (Exception e) {
            ModInfo.LOGGER.warn("[autotest] could not resize to " + width + "x" + height, e);
        }
    }

    // --- GL state -----------------------------------------------------------------------------------------------

    private static final class GlState {
        int modelViewDepth, projectionDepth, matrixMode, frontFace, depthFunc, activeTexture;
        boolean lighting, cull, blend, fog, depthMask, lightmapTexture, texture2d;
        final float[] modelView = new float[16], projection = new float[16];

        static GlState read() {
            GlState s = new GlState();
            s.modelViewDepth = GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH);
            s.projectionDepth = GL11.glGetInteger(GL11.GL_PROJECTION_STACK_DEPTH);
            s.matrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
            s.frontFace = GL11.glGetInteger(GL11.GL_FRONT_FACE);
            s.depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
            s.activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            s.lighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
            s.cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
            s.blend = GL11.glIsEnabled(GL11.GL_BLEND);
            s.fog = GL11.glIsEnabled(GL11.GL_FOG);
            s.texture2d = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
            s.depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
            OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
            s.lightmapTexture = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            FloatBuffer buf = BufferUtils.createFloatBuffer(16);
            GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, buf);
            buf.get(s.modelView);
            buf.clear();
            GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, buf);
            buf.get(s.projection);
            return s;
        }
    }

    private void checkGlState(String name, GlState before, GlState after) {
        List<String> problems = new ArrayList<>();
        if (after.modelViewDepth != before.modelViewDepth) problems.add("modelview depth " + before.modelViewDepth + "->" + after.modelViewDepth);
        if (after.projectionDepth != before.projectionDepth) problems.add("projection depth " + before.projectionDepth + "->" + after.projectionDepth);
        if (!Arrays.equals(after.modelView, before.modelView)) problems.add("modelview matrix changed");
        if (!Arrays.equals(after.projection, before.projection)) problems.add("projection matrix changed");
        if (after.matrixMode != GL11.GL_MODELVIEW) problems.add("matrix mode " + after.matrixMode);
        if (after.frontFace != GL11.GL_CCW) problems.add("front face CW");
        if (after.depthFunc != GL11.GL_LEQUAL) problems.add("depth func " + after.depthFunc);
        if (after.activeTexture != GL13.GL_TEXTURE0) problems.add("active texture " + after.activeTexture);
        if (after.lighting) problems.add("lighting left on");
        if (!after.cull) problems.add("culling left off");
        if (after.blend != before.blend) problems.add("blend " + before.blend + "->" + after.blend);
        if (after.fog != before.fog) problems.add("fog " + before.fog + "->" + after.fog);
        if (!after.depthMask) problems.add("depth writes left off");
        if (after.lightmapTexture) problems.add("lightmap left on");
        if (!after.texture2d) problems.add("texturing left off");
        check(problems.isEmpty(), name, problems.isEmpty() ? "" : String.join(", ", problems));
    }

    // --- the script ---------------------------------------------------------------------------------------------

    private void buildSteps() {
        steps.add(new Step("open world", MENU_WAIT, () -> {
        }, () -> {
            if (!startedWorld && mc.theWorld == null && mc.currentScreen != null) {
                startedWorld = true;
                ModInfo.LOGGER.info("[autotest] creating world " + WORLD + " (menu: " + mc.currentScreen.getClass().getName() + ")");
                WorldSettings settings = new WorldSettings(1234L, WorldSettings.GameType.CREATIVE, false, false, WorldType.FLAT);
                settings.enableCommands();
                mc.launchIntegratedServer(WORLD, WORLD, settings);
            }
            return mc.thePlayer != null && mc.theWorld != null && serverPlayer() != null;
        }, 20 * 60 * 10));

        step("settle world", 100, this::setUpWorld);
        step("wait on ground", 60, () -> check(mc.thePlayer.onGround, "player on the ground", "y=" + mc.thePlayer.posY));

        if ("boat".equals(SCENARIO)) {
            buildBoatScenario();
            step("finish", 20, this::finish);
            return;
        }

        probe("defaults: placement and size", 5, this::probeDefaults);
        probe("mirror image", 2, this::probeMirror);
        probe("size and offset", 2, this::probeSizeOffset);
        probe("rotation Y turns the doll", 2, this::probeRotationY);
        probe("lock ignores where the player faces and looks", 2, this::probeLock);
        probe("pitch range", 2, this::probePitch);
        probe("look around turns the doll", 2, this::probeLookAround);
        probe("hurt flash", 2, this::probeHurt);
        probe("hand swing", 2, this::probeSwing);
        probe("sneaking and posture offsets", 2, this::probeSneak);
        probe("sleeping player stands", 2, this::probeSleeping);
        probe("light degree", 2, this::probeLightDegree);
        probe("GL state after a normal render", 2, this::probeGlState);
        probe("a layer that throws", 2, this::probeThrowingLayer);

        step("hud frame, daylight", 5, () -> {
            CONFIGS.resetAll();
            mc.gameSettings.hideGUI = false;
            holdStill(0);
        });
        step("hud shot", 10, () -> shot("hud-default"));
        step("presets", 2, () -> {
            CONFIGS.topRight.load();
        });
        step("shot top right", 10, () -> shot("hud-top-right"));
        step("preset bottom left", 2, () -> CONFIGS.bottomLeft.load());
        step("shot bottom left", 10, () -> shot("hud-bottom-left"));
        step("preset bottom right", 2, () -> CONFIGS.bottomRight.load());
        step("shot bottom right", 10, () -> shot("hud-bottom-right"));
        step("back to defaults", 2, () -> CONFIGS.resetAll());

        step("count frames", 2, () -> {
            frames = 0;
            countFrames = true;
            countStart = renderer.getRenderCount();
        });
        step("frames counted", 60, () -> {
            countFrames = false;
            long drawn = renderer.getRenderCount() - countStart;
            check(frames > 20 && Math.abs(drawn - frames) <= 2, "doll drawn once per frame",
                    "frames=" + frames + " dolls=" + drawn);
        });

        step("visibility rules", 2, this::checkVisibilityRules);
        stepUntil("activity linger", 2, () -> {
            CONFIGS.visibleDuringActivity.setValue(true);
            mc.thePlayer.setSprinting(true);
            check(EventHandler.shouldRenderHud(mc), "shown while sprinting", "");
            mc.thePlayer.setSprinting(false);
            lingerStart = System.currentTimeMillis();
            check(EventHandler.shouldRenderHud(mc), "still shown right after sprinting stops", "");
        }, () -> System.currentTimeMillis() - lingerStart > 700);
        step("activity over", 1, () -> {
            check(!EventHandler.shouldRenderHud(mc), "hidden half a second after the activity", "");
            CONFIGS.visibleDuringActivity.setValue(false);
        });

        step("screen path", 2, () -> {
            drawnBefore = renderer.getRenderCount();
            mc.displayGuiScreen(new GuiChat());
        });
        step("screen path drawn", 10, () -> {
            check(renderer.getRenderCount() > drawnBefore, "doll drawn under an open screen", "");
            shot("hud-under-chat");
            mc.displayGuiScreen(null);
        });

        // Night: the lightmap only catches up once the world has rendered a frame at the new time
        step("night", 2, () -> setTime(18000));
        probe("world light at night", 20, this::probeNight);
        step("night shot", 2, () -> shot("hud-night"));
        step("day again", 2, () -> setTime(6000));

        step("mount a pig", 2, this::mountPig);
        stepUntil("riding", 1, () -> {
        }, () -> mc.thePlayer.ridingEntity instanceof EntityPig);
        probe("riding a pig", 10, this::probeRiding);
        step("riding shot", 2, () -> shot("hud-riding-pig"));
        step("mount a boat", 2, this::mountBoat);
        stepUntil("in the boat", 1, () -> {
        }, () -> isBoat(mc.thePlayer.ridingEntity));
        probe("riding a boat", 10, this::probeBoat);
        step("boat shot", 2, () -> shot("hud-boat"));
        step("dismount", 2, this::dismount);
        stepUntil("on foot", 1, () -> {
        }, () -> mc.thePlayer.ridingEntity == null);

        step("another player", 20, this::spawnDummy);
        probe("player name picks another player", 5, this::probeOtherPlayer);
        step("remove the other player", 2, this::removeDummy);

        step("toggle key", 2, () -> {
            CONFIGS.displayPaperDoll.setValue(true);
            KeyBinding.onTick(ClientSetup.SHOW_PAPERDOLL_KEY.getKeyCode());
        });
        step("toggle key applied", 3, () -> {
            check(!CONFIGS.displayPaperDoll.getValue(), "F8 hides the doll", "");
            check(fileHas("\"playerrenderer:display_paperdoll\": false"), "the toggle is saved", "");
            KeyBinding.onTick(ClientSetup.SHOW_PAPERDOLL_KEY.getKeyCode());
        });
        step("toggle key again", 3, () -> {
            check(CONFIGS.displayPaperDoll.getValue(), "F8 shows it again", "");
            ClientSetup.OPEN_CONFIG_GUI.setKeyCode(Keyboard.KEY_F9);
            KeyBinding.resetKeyBindingArrayAndHash();
            KeyBinding.onTick(Keyboard.KEY_F9);
        });
        step("config key", 3, () -> {
            check(mc.currentScreen instanceof ConfigScreen, "the config key opens the settings",
                    String.valueOf(mc.currentScreen));
            if (mc.currentScreen instanceof ConfigScreen) {
                ((ConfigScreen) mc.currentScreen).keyTyped((char) 0, Keyboard.KEY_F9);
            }
        });
        step("config key closes", 3, () -> {
            check(mc.currentScreen == null, "the config key closes the settings again", String.valueOf(mc.currentScreen));
            ClientSetup.OPEN_CONFIG_GUI.setKeyCode(Keyboard.KEY_NONE);
            KeyBinding.resetKeyBindingArrayAndHash();
        });

        step("gui factory", 2, () -> {
            try {
                GuiScreen screen = new GuiFactory().mainConfigGuiClass().getConstructor(GuiScreen.class).newInstance((GuiScreen) null);
                check(screen instanceof ConfigScreen, "mod list config button builds the screen", "");
            } catch (Throwable t) {
                check(false, "mod list config button builds the screen", t.toString());
            }
        });

        step("open settings", 2, () -> {
            CONFIGS.resetAll();
            mc.displayGuiScreen(new ConfigScreen(null));
        });
        step("settings: general", 5, this::testGeneralTab);
        step("settings: shot general", 3, () -> shot("config-general"));
        step("settings: preset top right", 2, this::testPresetTopRight);
        step("settings: preset top left", 3, this::testPresetTopLeft);
        step("settings: tabs", 3, () -> clickTab(1));
        step("settings: shot rotations", 3, () -> shot("config-rotations"));
        step("settings: postures", 2, () -> clickTab(2));
        step("settings: shot postures", 3, () -> shot("config-postures"));
        step("settings: details", 2, () -> clickTab(3));
        step("settings: shot details", 3, () -> shot("config-details"));
        step("settings: scroll", 2, this::scrollDetails);
        step("settings: text field", 3, this::testTextField);
        step("settings: click after scroll", 3, this::clickAfterScroll);
        step("settings: shot scrolled", 3, () -> shot("config-details-scrolled"));
        step("settings: tooltip", 2, this::testTooltip);
        step("settings: close", 2, () -> {
            clickTab(0);
            ((ConfigScreen) mc.currentScreen).keyTyped((char) 0, Keyboard.KEY_ESCAPE);
        });
        step("settings: saved", 3, () -> {
            check(mc.currentScreen == null, "Escape closes the settings", String.valueOf(mc.currentScreen));
            check(fileHas("\"playerrenderer:last_config_tab_idx\": 0"), "the tab is remembered", "");
        });

        step("editor: open", 2, () -> {
            CONFIGS.resetAll();
            mc.displayGuiScreen(new ConfigScreen(null));
        });
        step("editor: click the button", 3, () -> {
            ConfigScreen screen = (ConfigScreen) mc.currentScreen;
            Widget button = screen.getTabs().get(0).list.getEntries().get(2).children().get(0);
            click(screen, button, 0.5);
        });
        step("editor: drag", 3, this::testEditor);
        step("editor: shot", 3, () -> shot("visual-editor"));
        step("editor: close", 2, () -> ((VisualConfigEditorScreen) mc.currentScreen).keyTyped((char) 0, Keyboard.KEY_ESCAPE));
        step("editor: back in settings", 3, () -> {
            check(mc.currentScreen instanceof ConfigScreen, "Escape goes back to the settings", String.valueOf(mc.currentScreen));
            ConfigScreen screen = (ConfigScreen) mc.currentScreen;
            ConfigList.Entry sizeEntry = entryFor(screen, CONFIGS.size);
            String shown = ((ConfigSlider) ((ConfigWidgetRegistry.ConfigEntry) sizeEntry).widget).getMessage();
            check(shown.equals(String.format(java.util.Locale.ROOT, "%.2f", CONFIGS.size.getValue())),
                    "the rebuilt settings show the edited size", shown);
            check(fileHas("\"playerrenderer:rotation_y\": 25.04"), "the editor saved its changes", "");
            screen.keyTyped((char) 0, Keyboard.KEY_ESCAPE);
        });

        step("spectator (Et Futurum)", 2, this::testSpectator);
        step("spectator settle", 20, this::checkSpectator);
        step("leave spectator", 2, () -> {
            EntityPlayerMP player = serverPlayer();
            if (player != null) player.setGameType(WorldSettings.GameType.CREATIVE);
        });

        step("finish", 20, this::finish);
    }

    /** Looks at a rider in a boat from the world camera and from the doll, at several angles. */
    private void buildBoatScenario() {
        step("mount a boat", 2, this::mountBoat);
        stepUntil("in the boat", 1, () -> {
        }, () -> isBoat(mc.thePlayer.ridingEntity));
        step("face the bow", 20, () -> {
            // Look along the boat, the way a rowing player sits
            float yaw = mc.thePlayer.ridingEntity.rotationYaw - 90;
            holdStill(yaw);
            note("boat yaw " + mc.thePlayer.ridingEntity.rotationYaw + ", player yaw " + yaw
                    + ", boat y " + mc.thePlayer.ridingEntity.posY + ", player feet " + (mc.thePlayer.posY - mc.thePlayer.yOffset));
            mc.gameSettings.thirdPersonView = 2;
            mc.gameSettings.hideGUI = true;
        });
        step("world: front", 20, () -> shot("boat-world-front"));
        step("world: side", 2, () -> holdStill(mc.thePlayer.rotationYaw + 90));
        step("world: side shot", 20, () -> shot("boat-world-side"));
        step("doll views", 2, () -> {
            mc.gameSettings.thirdPersonView = 0;
            mc.gameSettings.hideGUI = false;
            holdStill(mc.thePlayer.ridingEntity.rotationYaw - 90);
        });
        probe("doll captures", 10, pt -> {
            CONFIGS.resetAll();
            CONFIGS.offsetX.setValue(0.5);
            CONFIGS.offsetY.setValue(0.8);
            CONFIGS.size.setValue(0.25);
            for (double y : new double[]{0, 45, 90, 135}) {
                CONFIGS.rotationY.setValue(y);
                saveCapture(capture(pt), "boat-doll-y" + (int) y);
            }
            CONFIGS.rotationY.setValue(0.0);
            CONFIGS.rotationX.setValue(-35.0);
            saveCapture(capture(pt), "boat-doll-from-above");
            CONFIGS.resetAll();
        });
        step("dismount", 2, this::dismount);
    }

    private boolean startedWorld;
    private long countStart, lingerStart, drawnBefore;

    private void setUpWorld() {
        if (mc.currentScreen != null) {
            // Packs open things on first join (GT New Horizons pops the quest book); get them out of the way
            note("dismissing " + mc.currentScreen.getClass().getName());
            mc.displayGuiScreen(null);
        }
        savedGuiScale = mc.gameSettings.guiScale;
        savedThirdPerson = mc.gameSettings.thirdPersonView;
        savedFov = mc.gameSettings.fovSetting;
        savedPauseOnLostFocus = mc.gameSettings.pauseOnLostFocus;
        mc.gameSettings.pauseOnLostFocus = false;
        mc.gameSettings.thirdPersonView = 0;
        mc.gameSettings.hideGUI = false;
        mc.gameSettings.showDebugInfo = false;
        mc.gameSettings.guiScale = GUI_SCALE;
        mc.gameSettings.fovSetting = 70F;
        resize(mc, WIDTH, HEIGHT);

        // Settings go to a scratch file for the run
        realPersistence = PlayerRenderer.getConfigPersistence();
        configFile = new File(mc.mcDataDir, "playerrenderer-autotest-config.json");
        configFile.delete();
        PlayerRenderer.setConfigPersistence(new GsonConfigPersistence(configFile.toPath()));
        CONFIGS.resetAll();

        MinecraftServer server = MinecraftServer.getServer();
        if (server != null) {
            server.func_147139_a(EnumDifficulty.PEACEFUL);
            for (WorldServer world : server.worldServers) {
                world.getGameRules().setOrCreateGameRule("doDaylightCycle", "false");
                world.getGameRules().setOrCreateGameRule("doMobSpawning", "false");
            }
        }
        setTime(6000);
        EntityPlayerMP player = serverPlayer();
        if (player != null) {
            // A world kept from an earlier run may have left the player in another game mode
            player.setGameType(WorldSettings.GameType.CREATIVE);
            player.inventory.clearInventory(null, -1);
            player.inventoryContainer.detectAndSendChanges();
            player.capabilities.isFlying = false;
            player.sendPlayerAbilities();
            player.setPositionAndUpdate(0.5, player.worldObj.getTopSolidOrLiquidBlock(0, 0) + 0.1, 0.5);
        }
        holdStill(0);
        note("world ready, GUI " + new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaledWidth()
                + "x" + new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaledHeight()
                + " scale " + scale() + ", renderer " + renderClass());
    }

    private String renderClass() {
        Object render = net.minecraft.client.renderer.entity.RenderManager.instance.getEntityRenderObject(mc.thePlayer);
        return render == null ? "none" : render.getClass().getName();
    }

    private boolean fileHas(String text) {
        try {
            return new String(Files.readAllBytes(configFile.toPath()), StandardCharsets.UTF_8).contains(text);
        } catch (Exception e) {
            return false;
        }
    }

    // --- probes -------------------------------------------------------------------------------------------------

    private void probeDefaults(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        DollImage image = capture(pt);
        saveCapture(image, "defaults");
        int[] b = image.bbox();
        int s = scale();
        ScaledResolution res = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        double feetX = 0.08 * res.getScaledWidth() * s, feetY = 0.23 * res.getScaledHeight() * s;
        double blockPx = 0.1 * res.getScaledHeight() * s;
        check(b != null, "the doll is drawn", "");
        if (b == null) return;
        double height = b[3] - b[1] + 1;
        check(Math.abs(b[3] + 1 - feetY) <= 3, "feet at 23% of the screen height", "bottom=" + (b[3] + 1) + " expected=" + feetY);
        check(Math.abs((b[0] + b[2] + 1) / 2.0 - feetX) <= 0.2 * blockPx, "centred on 8% of the screen width",
                "centre=" + (b[0] + b[2] + 1) / 2.0 + " expected=" + feetX);
        check(height > 1.70 * blockPx && height < 1.95 * blockPx, "a player is 1.8 blocks of 10% screen height",
                "height=" + height + "px, block=" + blockPx + "px");
        check(renderer.getLastRender().target == mc.thePlayer, "shows the local player", "");
        note("defaults bbox " + box(b) + " covered=" + image.coveredCount() + " luma=" + String.format("%.1f", image.meanLuma()));
    }

    private void probeMirror(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        // x = 0.25 of the width puts the anchor on a pixel edge, so the mirror image is pixel-exact
        CONFIGS.offsetX.setValue(0.25);
        CONFIGS.mirrored.setValue(true);
        DollImage mirrored = capture(pt);
        CONFIGS.mirrored.setValue(false);
        DollImage plain = capture(pt);
        saveCapture(mirrored, "mirrored");
        saveCapture(plain, "not-mirrored");
        int axis2 = (int) Math.round(2 * 0.25 * mc.displayWidth);
        double mismatch = DollImage.mismatch(mirrored, plain.flipAbout(axis2), 8);
        check(mismatch < 0.01, "mirrored doll is the exact mirror image", String.format("mismatch=%.4f", mismatch));
        check(DollImage.mismatch(mirrored, plain, 8) > 0.2, "and not the same picture", "");
        CONFIGS.resetAll();
    }

    private void probeSizeOffset(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        CONFIGS.offsetY.setValue(0.9);
        int[] small = capture(pt).bbox();
        CONFIGS.size.setValue(0.2);
        int[] big = capture(pt).bbox();
        if (small == null || big == null) {
            check(false, "size doubles the doll", "empty capture");
            return;
        }
        double ratio = (big[3] - big[1] + 1) / (double) (small[3] - small[1] + 1);
        check(Math.abs(ratio - 2) < 0.05, "size 0.2 is twice size 0.1", String.format("ratio=%.3f", ratio));
        check(Math.abs(big[3] - small[3]) <= 2, "growing keeps the feet in place", "bottom " + small[3] + " vs " + big[3]);

        CONFIGS.size.setValue(0.1);
        CONFIGS.offsetX.setValue(0.5);
        CONFIGS.offsetY.setValue(0.85);
        DollImage moved = capture(pt);
        int[] m = moved.bbox();
        check(m != null && Math.abs(m[3] + 1 - 0.85 * mc.displayHeight) <= 3, "offset Y moves the feet", box(m));
        check(m != null && Math.abs((m[0] + m[2] + 1) / 2.0 - 0.5 * mc.displayWidth) <= 8, "offset X moves the doll", box(m));
        CONFIGS.resetAll();
    }

    private void probeRotationY(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        CONFIGS.rotationY.setValue(0.0);
        CONFIGS.headYaw.setValue(0.0);
        int[] front = capture(pt).bbox();
        CONFIGS.rotationY.setValue(90.0);
        DollImage sideImage = capture(pt);
        saveCapture(sideImage, "side");
        int[] side = sideImage.bbox();
        if (front == null || side == null) {
            check(false, "rotation Y 90 shows the side", "empty capture");
            return;
        }
        double w0 = front[2] - front[0] + 1, w1 = side[2] - side[0] + 1;
        check(w1 < 0.75 * w0, "rotation Y 90 shows the narrow side", "width " + w0 + " -> " + w1);
        CONFIGS.resetAll();
    }

    private void probeLock(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        DollImage a = capture(pt);
        holdStill(90);
        DollImage b = capture(pt);
        check(DollImage.mismatch(a, b, 0) == 0, "locked: at rest the doll faces the viewer whatever the world yaw",
                String.format("%.4f", DollImage.mismatch(a, b, 0)));
        // Neither looking aside nor a body that has just swung round turns it; the yaw ranges, 60 and 25 by
        // default, are Look Around's and change nothing here
        holdStill(0);
        mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = 40;
        DollImage c = capture(pt);
        mc.thePlayer.renderYawOffset = mc.thePlayer.prevRenderYawOffset = 50;
        mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = 75;
        DollImage d = capture(pt);
        check(DollImage.mismatch(a, c, 0) == 0 && DollImage.mismatch(a, d, 0) == 0,
                "locked: looking aside or turning does not turn the doll",
                String.format("%.4f / %.4f", DollImage.mismatch(a, c, 0), DollImage.mismatch(a, d, 0)));
        PaperDollRenderer.LastRender lr = renderer.getLastRender();
        check(Math.abs(lr.headYaw - 187.5) < 0.01 && Math.abs(lr.bodyYaw - 180) < 0.01,
                "locked: head and body stay at their configured yaws", "head=" + lr.headYaw + " body=" + lr.bodyYaw);

        CONFIGS.rotationMode.setValue(Configs.RotationMode.UNLOCK);
        holdStill(0);
        DollImage south = capture(pt);
        holdStill(180);
        DollImage north = capture(pt);
        saveCapture(south, "unlock-yaw0");
        saveCapture(north, "unlock-yaw180");
        check(DollImage.mismatch(south, north, 8) > 0.3, "unlocked: the doll turns with the player",
                String.format("%.4f", DollImage.mismatch(south, north, 8)));
        holdStill(0);
        CONFIGS.resetAll();
    }

    private void probePitch(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = 60;
        DollImage down60 = capture(pt);
        mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = 20;
        DollImage down20 = capture(pt);
        mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = 10;
        DollImage down10 = capture(pt);
        check(DollImage.mismatch(down60, down20, 0) == 0, "pitch is clamped to the 20 degree range", "");
        check(DollImage.mismatch(down20, down10, 0) > 0, "pitch inside the range moves the head", "");
        check(Math.abs(renderer.getLastRender().pitch - 10) < 0.01, "pitch written as the player's", "pitch=" + renderer.getLastRender().pitch);
        holdStill(0);
    }

    private void probeLookAround(float pt) {
        CONFIGS.resetAll();
        CONFIGS.rotationMode.setValue(Configs.RotationMode.LOOK_AROUND);
        holdStill(0);
        DollImage rest = capture(pt);
        saveCapture(rest, "look-rest");
        CONFIGS.rotationMode.setValue(Configs.RotationMode.LOCK);
        check(DollImage.mismatch(rest, capture(pt), 0) == 0, "at rest a Look Around doll stands as a locked one", "");
        CONFIGS.rotationMode.setValue(Configs.RotationMode.LOOK_AROUND);
        mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = -40;
        saveCapture(capture(pt), "look-left");
        mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = 75;
        saveCapture(capture(pt), "look-right-far");
        mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = 0;

        // Looking 40 degrees to the right: the head follows, the shoulders a little
        mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = 40;
        DollImage looking = capture(pt);
        saveCapture(looking, "looking-right");
        PaperDollRenderer.LastRender lr = renderer.getLastRender();
        check(DollImage.mismatch(rest, looking, 0) > 0, "looking aside shows on the doll", "");
        check(Math.abs(lr.headYaw - (180 - (-7.5 - 40))) < 0.01 && Math.abs(lr.bodyYaw - (180 + 12)) < 0.01,
                "the head turns 40 and the body 30% of it", "head=" + lr.headYaw + " body=" + lr.bodyYaw);
        for (boolean mirrored : new boolean[]{true, false}) {
            CONFIGS.mirrored.setValue(mirrored);
            int[] box = capture(pt).bbox();
            mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = 40;
            int right = nearestHeadX(captureDepth(pt), box);
            mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = -40;
            int left = nearestHeadX(captureDepth(pt), box);
            check(right < left, "looking right turns the head to the right of the screen" + (mirrored ? "" : " (not mirrored)"),
                    "nearest head edge x: looking right " + right + ", looking left " + left);
        }
        mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = 0;

        // Ranges of 0 make it as still as Lock
        CONFIGS.mirrored.setValue(true);
        CONFIGS.headYawRange.setValue(0.0);
        CONFIGS.bodyYawRange.setValue(0.0);
        mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = 40;
        DollImage zero = capture(pt);
        mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = 0;
        check(DollImage.mismatch(rest, zero, 0) == 0, "yaw ranges of 0 keep a Look Around doll still", "");

        // A body swinging round shows before the doll catches up with it
        CONFIGS.resetAll();
        CONFIGS.rotationMode.setValue(Configs.RotationMode.LOOK_AROUND);
        holdStill(0);
        capture(pt);
        mc.thePlayer.renderYawOffset = mc.thePlayer.prevRenderYawOffset = 50;
        mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = 50;
        capture(pt);
        lr = renderer.getLastRender();
        check(Math.abs(lr.bodyYaw - (180 + 25)) < 0.01, "a fresh turn swings the body, up to its range", "body=" + lr.bodyYaw);
        holdStill(0);
        CONFIGS.resetAll();
    }



    private void probeHurt(float pt) {
        CONFIGS.resetAll();
        CONFIGS.useWorldLight.setValue(false);
        holdStill(0);
        DollImage normal = capture(pt);
        mc.thePlayer.hurtTime = 5;
        DollImage hurt = capture(pt);
        CONFIGS.hurtFlash.setValue(false);
        DollImage hurtOff = capture(pt);
        check(mc.thePlayer.hurtTime == 5, "HUD rendering preserves the player's hurt timer", "");
        mc.thePlayer.hurtTime = 0;
        CONFIGS.hurtFlash.setValue(true);
        DollImage recovered = capture(pt);
        saveCapture(hurt, "hurt");
        double[] n = normal.meanRgb(), h = hurt.meanRgb();
        check(h[0] - h[1] > n[0] - n[1] + 20, "hurt flash turns the doll red",
                String.format("r-g %.1f -> %.1f", n[0] - n[1], h[0] - h[1]));
        int[] box = normal.bbox();
        if (box != null) {
            String[] parts = {"head", "body", "legs"};
            int top = box[1], height = box[3] - box[1] + 1;
            for (int i = 0; i < parts.length; i++) {
                int from = top + height * i / parts.length, to = top + height * (i + 1) / parts.length;
                double before = redShift(normal, from, to), after = redShift(hurt, from, to);
                check(after > before + 10, "hurt flash turns the " + parts[i] + " red",
                        String.format("r-g %.1f -> %.1f", before, after));
            }
        }
        check(DollImage.mismatch(normal, hurtOff, 0) == 0, "hurt flash off keeps the doll as it is", "");
        check(DollImage.mismatch(normal, recovered, 0) == 0, "the next unhurt frame has its normal colors", "");
        CONFIGS.resetAll();
    }

    /** Mean of R - G over the doll's pixels in rows [top, bottom): how red that band is. */
    private static double redShift(DollImage image, int top, int bottom) {
        double sum = 0;
        int n = 0;
        for (int y = Math.max(0, top); y < Math.min(image.height, bottom); y++) {
            for (int x = 0; x < image.width; x++) {
                int v = image.argb[y * image.width + x];
                if ((v >>> 24) == 0) continue;
                sum += ((v >> 16) & 255) - ((v >> 8) & 255);
                n++;
            }
        }
        return n == 0 ? 0 : sum / n;
    }

    private void probeSwing(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        DollImage still = capture(pt);
        mc.thePlayer.swingProgress = mc.thePlayer.prevSwingProgress = 0.5F;
        DollImage swinging = capture(pt);
        CONFIGS.swingHands.setValue(false);
        DollImage swingOff = capture(pt);
        float after = mc.thePlayer.swingProgress;
        mc.thePlayer.swingProgress = mc.thePlayer.prevSwingProgress = 0;
        check(DollImage.mismatch(still, swinging, 0) > 0, "the arm swings", "");
        check(DollImage.mismatch(still, swingOff, 0) == 0, "hand swing off keeps the arm down", "");
        check(after == 0.5F, "the player's swing is restored after the doll", "swing=" + after);
        CONFIGS.resetAll();
    }

    private void probeSneak(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        DollImage standing = capture(pt);
        int[] s = standing.bbox();
        mc.thePlayer.movementInput.sneak = true;
        try {
            DollImage autoSneak = capture(pt);
            saveCapture(autoSneak, "sneak-auto");
            int[] a = autoSneak.bbox();
            CONFIGS.poseOffsetMethod.setValue(Configs.PoseOffsetMethod.DISABLED);
            int[] d = capture(pt).bbox();
            CONFIGS.poseOffsetMethod.setValue(Configs.PoseOffsetMethod.MANUAL);
            int[] m = capture(pt).bbox();
            CONFIGS.poseOffsetMethod.setValue(Configs.PoseOffsetMethod.FORCE_STANDING);
            DollImage forced = capture(pt);
            double blockPx = 0.1 * mc.displayHeight;
            check(s != null && a != null && Math.abs(a[1] - s[1]) <= 1, "AUTO keeps the head where it was",
                    "top " + (s == null ? "?" : s[1]) + " -> " + (a == null ? "?" : a[1]));
            check(s != null && d != null && d[1] - s[1] >= 3, "DISABLED lets the sneaking head drop",
                    "top " + (s == null ? "?" : s[1]) + " -> " + (d == null ? "?" : d[1]));
            double expected = 0.35 * blockPx;
            check(d != null && m != null && Math.abs((m[1] - d[1]) - expected) <= 2, "MANUAL lowers by the sneak offset",
                    "moved " + (m == null || d == null ? "?" : (m[1] - d[1])) + " expected " + expected);
            check(DollImage.mismatch(standing, forced, 0) == 0, "FORCE_STANDING draws the standing doll", "");
        } finally {
            mc.thePlayer.movementInput.sneak = false;
        }
        CONFIGS.resetAll();
    }

    private void probeSleeping(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        DollImage standing = capture(pt);
        java.lang.reflect.Field sleeping = cpw.mods.fml.relauncher.ReflectionHelper.findField(
                net.minecraft.entity.player.EntityPlayer.class, "sleeping", "field_71083_bS");
        try {
            sleeping.setBoolean(mc.thePlayer, true);
            DollImage asleep = capture(pt);
            boolean stillSleeping = mc.thePlayer.isPlayerSleeping();
            sleeping.setBoolean(mc.thePlayer, false);
            check(DollImage.mismatch(standing, asleep, 0) == 0, "a sleeping player's doll stands, as in 1.21", "");
            check(stillSleeping, "the player is still asleep after the doll", "");
        } catch (IllegalAccessException e) {
            check(false, "sleeping", e.toString());
        }
    }

    private void probeLightDegree(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        CONFIGS.useWorldLight.setValue(false);
        DollImage lit0 = capture(pt);
        CONFIGS.lightDegree.setValue(180.0);
        DollImage lit180 = capture(pt);
        saveCapture(lit0, "light-0");
        saveCapture(lit180, "light-180");
        int sameShape = 0, differentColour = 0, total = 0;
        for (int i = 0; i < lit0.argb.length; i++) {
            boolean a = (lit0.argb[i] >>> 24) > 0, b = (lit180.argb[i] >>> 24) > 0;
            if (!a && !b) continue;
            total++;
            if (a == b) sameShape++;
            if (a && b && (lit0.argb[i] & 0xFFFFFF) != (lit180.argb[i] & 0xFFFFFF)) differentColour++;
        }
        check(total > 0 && sameShape == total, "turning the light leaves the shape alone", sameShape + "/" + total);
        check(differentColour > total / 10, "turning the light changes the shading", differentColour + "/" + total);
        // Front faces: lit by light 0 from above and in front at 0 degrees, only by ambient from behind at 180
        check(lit0.meanLuma() > lit180.meanLuma(), "the default light comes from the front",
                String.format("%.1f vs %.1f", lit0.meanLuma(), lit180.meanLuma()));
        CONFIGS.resetAll();
    }

    private void probeGlState(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        GL11.glGetError();
        GlState before = GlState.read();
        renderer.render(pt);
        GlState after = GlState.read();
        int error = GL11.glGetError();
        check(error == GL11.GL_NO_ERROR, "no GL error", "error=" + error);
        checkGlState("GL state restored", before, after);

        CONFIGS.mirrored.setValue(false);
        CONFIGS.useWorldLight.setValue(false);
        before = GlState.read();
        renderer.render(pt);
        after = GlState.read();
        checkGlState("GL state restored (not mirrored, no world light)", before, after);
        CONFIGS.resetAll();
    }

    private void probeThrowingLayer(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        int failuresBefore = renderer.getFailureCount();
        GlState before = GlState.read();
        throwInRenderPlayer = true;
        pushBeforeThrow = true;
        try {
            renderer.render(pt);
        } catch (Throwable t) {
            check(false, "a throwing layer does not escape", t.toString());
        } finally {
            throwInRenderPlayer = false;
            pushBeforeThrow = false;
        }
        GlState after = GlState.read();
        check(renderer.getFailureCount() == failuresBefore + 1, "the failure is caught and counted",
                "failures " + failuresBefore + " -> " + renderer.getFailureCount());
        checkGlState("GL state restored after a throw with a matrix left pushed", before, after);
        DollImage recovered = capture(pt);
        check(recovered.bbox() != null, "the next frame draws normally", "");
    }

    private void probeNight(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        CONFIGS.useWorldLight.setValue(false);
        DollImage full = capture(pt);
        CONFIGS.useWorldLight.setValue(true);
        DollImage night = capture(pt);
        CONFIGS.worldLightMin.setValue(15);
        DollImage floor = capture(pt);
        saveCapture(night, "night");
        double ratio = night.meanLuma() / Math.max(1, full.meanLuma());
        double floorRatio = floor.meanLuma() / Math.max(1, full.meanLuma());
        check(ratio < 0.8, "world light darkens the doll at night", String.format("ratio=%.3f", ratio));
        check(floorRatio > ratio + 0.1, "minimum world light brightens it again", String.format("ratio=%.3f", floorRatio));
        CONFIGS.resetAll();
    }

    private void mountPig() {
        EntityPlayerMP player = serverPlayer();
        EntityPig pig = new EntityPig(player.worldObj);
        pig.setLocationAndAngles(player.posX, player.posY, player.posZ + 1, 0, 0);
        player.worldObj.spawnEntityInWorld(pig);
        player.mountEntity(pig);
    }

    private void probeRiding(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        Entity pig = mc.thePlayer.ridingEntity;
        DollImage withPig = capture(pt);
        check(renderer.getLastRender().vehicle == pig, "the pig is drawn under the rider", String.valueOf(renderer.getLastRender().vehicle));
        saveCapture(withPig, "riding-pig");
        CONFIGS.renderVehicle.setValue(false);
        DollImage riderOnly = capture(pt);
        check(renderer.getLastRender().vehicle == null, "render vehicle off leaves the pig out", "");
        double hidden = hiddenShare(riderOnly, withPig);
        check(hidden > 0.02, "the pig hides part of the rider (they share one depth buffer)",
                String.format("%.1f%% of the rider covered", hidden * 100));
        int[] a = withPig.bbox(), b = riderOnly.bbox();
        check(a != null && b != null && a[3] > b[3] + 5 && withPig.coveredCount() > riderOnly.coveredCount() * 1.2,
                "the pig is drawn below the rider", box(a) + " vs " + box(b) + ", pixels "
                        + withPig.coveredCount() + " vs " + riderOnly.coveredCount());
        // Once the mount has settled, the way it faces in the world does not show: neither does the rider's.
        // The whole pig turns, head and body; turning only its body would be the pig looking aside
        EntityPig mount = (EntityPig) pig;
        float body = mount.renderYawOffset, head = mount.rotationYawHead;
        for (Configs.RotationMode mode : new Configs.RotationMode[]{Configs.RotationMode.LOCK, Configs.RotationMode.LOOK_AROUND}) {
            CONFIGS.rotationMode.setValue(mode);
            renderer.settle();
            DollImage before = capture(pt);
            mount.renderYawOffset = mount.prevRenderYawOffset = body + 90;
            mount.rotationYawHead = mount.prevRotationYawHead = head + 90;
            renderer.settle();
            DollImage turned = capture(pt);
            mount.renderYawOffset = mount.prevRenderYawOffset = body;
            mount.rotationYawHead = mount.prevRotationYawHead = head;
            check(DollImage.mismatch(before, turned, 0) == 0, "a settled mount does not spin the rider (" + mode + ")", "");
        }
        renderer.settle();
        CONFIGS.resetAll();
    }

    private void mountBoat() {
        EntityPlayerMP player = serverPlayer();
        if (player.ridingEntity != null) {
            Entity old = player.ridingEntity;
            player.mountEntity(null);
            old.setDead();
        }
        Entity boat = null;
        if (cpw.mods.fml.common.Loader.isModLoaded("etfuturum")) {
            try {
                boat = (Entity) Class.forName("ganymedes01.etfuturum.entities.EntityNewBoat")
                        .getConstructor(net.minecraft.world.World.class, double.class, double.class, double.class)
                        .newInstance(player.worldObj, player.posX, player.posY, player.posZ + 2);
            } catch (Throwable t) {
                note("could not make an Et Futurum boat: " + t);
            }
        }
        if (boat == null) boat = new EntityBoat(player.worldObj, player.posX, player.posY, player.posZ + 2);
        player.worldObj.spawnEntityInWorld(boat);
        note("boat " + boat.getClass().getName());
        boat.interactFirst(player);
    }

    private static boolean isBoat(Entity entity) {
        return entity instanceof EntityBoat || EtFuturumCompat.isNewBoat(entity);
    }

    private void probeBoat(float pt) {
        CONFIGS.resetAll();
        DollImage boat = capture(pt);
        saveCapture(boat, "boat");
        PaperDollRenderer.LastRender lr = renderer.getLastRender();
        check(isBoat(lr.vehicle) && boat.bbox() != null, "a boat renders under the rider", String.valueOf(lr.vehicle));
        // 1.7.10 seats the rider 0.4 forward of the boat's centre, Et Futurum's boat in the middle; locked, the
        // centre has to come out straight behind the doll
        double expectedZ = lr.vehicle instanceof EntityBoat ? 0.4 : 0.0;
        check(Math.abs(lr.vehicleOffsetX) < 0.02 && Math.abs(lr.vehicleOffsetZ - expectedZ) < 0.02,
                "the boat lines up behind the locked rider",
                String.format("offset x=%.3f z=%.3f (expected z=%.1f)", lr.vehicleOffsetX, lr.vehicleOffsetZ, expectedZ));
        CONFIGS.renderVehicle.setValue(false);
        DollImage riderOnly = capture(pt);
        CONFIGS.renderVehicle.setValue(true);
        double hidden = hiddenShare(riderOnly, boat);
        check(hidden > 0.02, "the boat's walls hide part of the rider",
                String.format("%.1f%% of the rider covered", hidden * 100));
    }

    private void dismount() {
        EntityPlayerMP player = serverPlayer();
        if (player.ridingEntity != null) {
            Entity old = player.ridingEntity;
            player.mountEntity(null);
            old.setDead();
        }
        player.setPositionAndUpdate(0.5, player.worldObj.getTopSolidOrLiquidBlock(0, 0) + 0.1, 0.5);
    }

    private void spawnDummy() {
        dummy = new EntityOtherPlayerMP(mc.theWorld, new GameProfile(UUID.fromString("0c0ffee0-0000-3000-8000-000000000001"), "Dummy"));
        dummy.setPositionAndRotation(mc.thePlayer.posX + 2, mc.thePlayer.boundingBox.minY, mc.thePlayer.posZ + 2, 0, 0);
        dummy.lastTickPosX = dummy.posX;
        dummy.lastTickPosY = dummy.posY;
        dummy.lastTickPosZ = dummy.posZ;
        mc.theWorld.addEntityToWorld(DUMMY_ID, dummy);
    }

    private void probeOtherPlayer(float pt) {
        CONFIGS.resetAll();
        holdStill(0);
        CONFIGS.offsetX.setValue(0.25);
        CONFIGS.offsetY.setValue(0.5);
        CONFIGS.rotationX.setValue(0.0);
        CONFIGS.rotationY.setValue(0.0);
        DollImage self = capture(pt);
        CONFIGS.playerName.setValue("Nobody");
        capture(pt);
        check(renderer.getLastRender().target == mc.thePlayer, "an unknown name falls back to the local player", "");
        CONFIGS.playerName.setValue("Dummy");
        specialsFired = 0;
        DollImage other = capture(pt);
        net.minecraft.client.renderer.entity.RenderManager rm = net.minecraft.client.renderer.entity.RenderManager.instance;
        note("name tag inputs: specials=" + specialsFired + " gui=" + Minecraft.isGuiEnabled()
                + " living=" + rm.livingPlayer + " invisible=" + dummy.isInvisibleToPlayer(mc.thePlayer)
                + " dist2=" + (rm.livingPlayer == null ? -1 : dummy.getDistanceSqToEntity(rm.livingPlayer))
                + " name=" + dummy.func_145748_c_().getFormattedText());
        check(renderer.getLastRender().target == dummy, "the named player is drawn", String.valueOf(renderer.getLastRender().target));
        saveCapture(other, "other-player");
        int[] s = self.bbox(), o = other.bbox();
        check(s != null && o != null && o[1] < s[1] - 10, "another player gets a name tag above the head", box(s) + " vs " + box(o));

        // The name tag must read the same in both directions, only the body is mirrored
        CONFIGS.mirrored.setValue(false);
        DollImage plain = capture(pt);
        if (o != null) {
            int headTop = findHeadTop(other, o);
            double tagSame = DollImage.mismatchRows(other, plain, o[1], headTop - 1, 8);
            int axis2 = (int) Math.round(2 * 0.25 * mc.displayWidth);
            double tagFlipped = DollImage.mismatchRows(other, plain.flipAbout(axis2), o[1], headTop - 1, 8);
            check(tagSame < 0.05 && tagFlipped > 0.2, "the name tag is readable when mirrored",
                    String.format("same=%.3f flipped=%.3f", tagSame, tagFlipped));
        }
        CONFIGS.resetAll();
    }

    /** Share of the rider's pixels (drawn alone) that come out different once the mount is drawn too. */
    private static double hiddenShare(DollImage riderAlone, DollImage withMount) {
        int rider = 0, changed = 0;
        for (int i = 0; i < riderAlone.argb.length; i++) {
            if ((riderAlone.argb[i] >>> 24) == 0) continue;
            rider++;
            if (riderAlone.argb[i] != withMount.argb[i]) changed++;
        }
        return rider == 0 ? 0 : changed / (double) rider;
    }

    /** First row under the name tag: the tag and the head are separated by empty rows. */
    private static int findHeadTop(DollImage image, int[] box) {
        boolean inTag = true;
        for (int y = box[1]; y <= box[3]; y++) {
            boolean any = false;
            for (int x = box[0]; x <= box[2] && !any; x++) any = image.covered(x, y);
            if (inTag && !any) inTag = false;
            else if (!inTag && any) return y;
        }
        return box[1];
    }

    private void removeDummy() {
        if (dummy != null) mc.theWorld.removeEntityFromWorld(DUMMY_ID);
        dummy = null;
    }

    private void checkVisibilityRules() {
        CONFIGS.resetAll();
        check(EventHandler.shouldRenderHud(mc), "shown by default", "");
        mc.gameSettings.showDebugInfo = true;
        check(!EventHandler.shouldRenderHud(mc), "hidden under F3", "");
        CONFIGS.hideUnderDebug.setValue(false);
        check(EventHandler.shouldRenderHud(mc), "shown under F3 when asked", "");
        mc.gameSettings.showDebugInfo = false;
        CONFIGS.hideUnderDebug.setValue(true);
        mc.gameSettings.hideGUI = true;
        check(!EventHandler.shouldRenderHud(mc), "hidden with F1", "");
        mc.gameSettings.hideGUI = false;
        CONFIGS.visibleDuringActivity.setValue(true);
        check(!EventHandler.shouldRenderHud(mc), "hidden while idle in activity mode", "");
        CONFIGS.visibleDuringActivity.setValue(false);
    }

    // --- screens ------------------------------------------------------------------------------------------------

    private static void click(GuiScreen screen, Widget widget, double fractionX) {
        int x = widget.x + (int) Math.round(fractionX * (widget.width - 1));
        int y = widget.y + widget.height / 2;
        if (screen instanceof ConfigScreen) {
            ((ConfigScreen) screen).mouseClicked(x, y, 0);
            ((ConfigScreen) screen).mouseMovedOrUp(x, y, 0);
        } else if (screen instanceof VisualConfigEditorScreen) {
            ((VisualConfigEditorScreen) screen).mouseClicked(x, y, 0);
        }
    }

    private static ConfigList.Entry entryFor(ConfigScreen screen, ConfigOption<?> option) {
        for (ConfigScreen.Tab tab : screen.getTabs()) {
            for (ConfigList.Entry entry : tab.list.getEntries()) {
                if (entry instanceof ConfigWidgetRegistry.ConfigEntry && ((ConfigWidgetRegistry.ConfigEntry) entry).option == option) {
                    return entry;
                }
            }
        }
        return null;
    }

    private void clickTab(int index) {
        ConfigScreen screen = (ConfigScreen) mc.currentScreen;
        ConfigScreen.Tab tab = screen.getTabs().get(index);
        screen.mouseClicked(tab.x + tab.width / 2, 12, 0);
        check(screen.getCurrentTab() == index, "tab " + index + " opens on click", "current=" + screen.getCurrentTab());
    }

    private void testGeneralTab() {
        ConfigScreen screen = (ConfigScreen) mc.currentScreen;
        check(screen.getTabs().size() == 4, "four tabs", String.valueOf(screen.getTabs().size()));
        ConfigWidgetRegistry.ConfigEntry mirrored = (ConfigWidgetRegistry.ConfigEntry) entryFor(screen, CONFIGS.mirrored);
        click(screen, mirrored.widget, 0.5);
        check(!CONFIGS.mirrored.getValue(), "clicking On/Off flips the option", "");
        check(mirrored.reset.active, "reset lights up once changed", "");
        click(screen, mirrored.reset, 0.5);
        check(CONFIGS.mirrored.getValue() && !mirrored.reset.active, "reset puts it back", "");

        ConfigWidgetRegistry.ConfigEntry mode = (ConfigWidgetRegistry.ConfigEntry) entryFor(screen, CONFIGS.rotationMode);
        click(screen, mode.widget, 0.5);
        check(CONFIGS.rotationMode.getValue() == Configs.RotationMode.LOOK_AROUND, "the cycle button steps through the enum", "");
        String label = ((ConfigButton) mode.widget).message;
        String labelKey = ConfigWidgetRegistry.enumKey(Configs.RotationMode.LOOK_AROUND);
        check(label.equals(net.minecraft.client.resources.I18n.format(labelKey)) && !label.equals(labelKey),
                "the new mode shows its translated name", label);
        click(screen, mode.widget, 0.5);
        check(CONFIGS.rotationMode.getValue() == Configs.RotationMode.UNLOCK, "and wraps around", "");
        click(screen, mode.widget, 0.5);
        check(CONFIGS.rotationMode.getValue() == Configs.RotationMode.LOCK, "back to Lock", "");

        ConfigWidgetRegistry.ConfigEntry size = (ConfigWidgetRegistry.ConfigEntry) entryFor(screen, CONFIGS.size);
        Widget slider = size.widget;
        int x25 = slider.x + 4 + (int) Math.round((slider.width - 8) * 0.25);
        int y = slider.y + slider.height / 2;
        screen.mouseClicked(x25, y, 0);
        check(Math.abs(CONFIGS.size.getValue() - 0.5) < 0.02, "clicking a quarter along the slider sets a quarter of the range",
                "size=" + CONFIGS.size.getValue());
        int x50 = slider.x + 4 + (int) Math.round((slider.width - 8) * 0.5);
        screen.mouseClickMove(x50, y, 0, 50);
        check(Math.abs(CONFIGS.size.getValue() - 1.0) < 0.02, "dragging the slider follows the mouse", "size=" + CONFIGS.size.getValue());
        screen.mouseMovedOrUp(x50, y, 0);
        screen.mouseClickMove(slider.x + 4, y, 0, 50);
        check(Math.abs(CONFIGS.size.getValue() - 1.0) < 0.02, "the slider lets go on release", "size=" + CONFIGS.size.getValue());
        check("1.00".equals(((ConfigSlider) slider).getMessage()), "the slider shows two decimals", ((ConfigSlider) slider).getMessage());
        click(screen, size.reset, 0.5);
        check(CONFIGS.size.getValue() == 0.1, "slider reset", "size=" + CONFIGS.size.getValue());
    }

    private void testPresetTopRight() {
        ConfigScreen screen = (ConfigScreen) mc.currentScreen;
        List<Widget> buttons = screen.getTabs().get(0).list.getEntries().get(1).children();
        click(screen, buttons.get(1), 0.5);
        check(CONFIGS.offsetX.getValue() == 0.91 && !CONFIGS.mirrored.getValue(), "top right preset", "x=" + CONFIGS.offsetX.getValue());
        // The screen rebuilds its widgets after a preset; they must show the new values
        ConfigWidgetRegistry.ConfigEntry offsetX = (ConfigWidgetRegistry.ConfigEntry) entryFor(screen, CONFIGS.offsetX);
        check("0.91".equals(((ConfigSlider) offsetX.widget).getMessage()), "the rebuilt slider shows the preset",
                ((ConfigSlider) offsetX.widget).getMessage());
    }

    private void testPresetTopLeft() {
        shot("config-after-preset");
        ConfigScreen screen = (ConfigScreen) mc.currentScreen;
        List<Widget> buttons = screen.getTabs().get(0).list.getEntries().get(1).children();
        click(screen, buttons.get(0), 0.5);
        check(CONFIGS.offsetX.getValue() == 0.08 && CONFIGS.mirrored.getValue(), "top left preset", "");
    }

    private void testTextField() {
        ConfigScreen screen = (ConfigScreen) mc.currentScreen;
        ConfigWidgetRegistry.ConfigEntry name = (ConfigWidgetRegistry.ConfigEntry) entryFor(screen, CONFIGS.playerName);
        ConfigTextField field = (ConfigTextField) name.widget;
        click(screen, field, 0.1);
        check(field.isFocused(), "clicking the text field focuses it", "");
        for (char c : "Dummy".toCharArray()) screen.keyTyped(c, 0);
        check("Dummy".equals(CONFIGS.playerName.getValue()), "typing sets the player name", CONFIGS.playerName.getValue());
        for (int i = 0; i < 5; i++) screen.keyTyped((char) 8, Keyboard.KEY_BACK);
        check("".equals(CONFIGS.playerName.getValue()), "backspace clears it", CONFIGS.playerName.getValue());
        screen.keyTyped('x', Keyboard.KEY_X);
        screen.mouseClicked(5, 200, 0);
        check(!field.isFocused(), "clicking elsewhere unfocuses the field", "");
        screen.keyTyped('y', Keyboard.KEY_Y);
        check("x".equals(CONFIGS.playerName.getValue()), "keys go nowhere once unfocused", CONFIGS.playerName.getValue());
        click(screen, name.reset, 0.5);
        check("".equals(CONFIGS.playerName.getValue()), "text reset", "");
    }

    private double scrolledBy;

    private void scrollDetails() {
        ConfigScreen screen = (ConfigScreen) mc.currentScreen;
        ConfigList list = screen.currentList();
        check(list.getMaxScroll() > 0, "the details list is longer than the screen", "max=" + list.getMaxScroll());
        list.mouseScrolled(100, 100, -3);
        scrolledBy = list.getScrollAmount();
        check(scrolledBy > 0, "the wheel scrolls the list", "scroll=" + scrolledBy);
    }

    private void clickAfterScroll() {
        // A row that moved must take clicks at its new place, and only there
        ConfigScreen screen = (ConfigScreen) mc.currentScreen;
        ConfigWidgetRegistry.ConfigEntry hide = (ConfigWidgetRegistry.ConfigEntry) entryFor(screen, CONFIGS.hideOnScreenOpen);
        boolean before = CONFIGS.hideOnScreenOpen.getValue();
        click(screen, hide.widget, 0.5);
        check(CONFIGS.hideOnScreenOpen.getValue() != before, "a scrolled row takes the click", "");
        click(screen, hide.widget, 0.5);
        check(CONFIGS.hideOnScreenOpen.getValue() == before, "and toggles back", "");
    }

    private void testTooltip() {
        ConfigScreen screen = (ConfigScreen) mc.currentScreen;
        ConfigWidgetRegistry.ConfigEntry entry = (ConfigWidgetRegistry.ConfigEntry) entryFor(screen, CONFIGS.visibleDuringActivity);
        Widget tip = screen.currentList().getTooltipWidget(entry.label.x + 2, entry.label.y + 2);
        check(tip == entry.label, "the label carries the option's tooltip", String.valueOf(tip));
        List<String> lines = com.playerrenderer.config.gui.GuiDraw.tooltipLines(mc.fontRenderer, CONFIGS.poseOffsetMethod.getDescriptionKey());
        check(lines.size() >= 6, "tooltips break at the lang file's \\n", lines.size() + " lines");
    }

    private void testEditor() {
        check(mc.currentScreen instanceof VisualConfigEditorScreen, "the button opens the visual editor", String.valueOf(mc.currentScreen));
        if (!(mc.currentScreen instanceof VisualConfigEditorScreen)) return;
        VisualConfigEditorScreen editor = (VisualConfigEditorScreen) mc.currentScreen;
        ScaledResolution res = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        double x0 = CONFIGS.offsetX.getValue(), y0 = CONFIGS.offsetY.getValue();
        editor.mouseClicked(100, 100, 0);
        editor.mouseClickMove(164, 136, 0, 50);
        check(Math.abs(CONFIGS.offsetX.getValue() - (x0 + 64.0 / res.getScaledWidth())) < 1e-6
                        && Math.abs(CONFIGS.offsetY.getValue() - (y0 + 36.0 / res.getScaledHeight())) < 1e-6,
                "left drag moves the doll with the cursor", CONFIGS.offsetX.getValue() + "," + CONFIGS.offsetY.getValue());
        editor.mouseClicked(100, 100, 1);
        editor.mouseClickMove(130, 100, 1, 50);
        check(Math.abs(CONFIGS.rotationY.getValue() - 25.04) < 1e-6, "right drag turns it a degree a pixel", "y=" + CONFIGS.rotationY.getValue());
        editor.scroll(2);
        check(Math.abs(CONFIGS.size.getValue() - 0.125) < 1e-9, "two wheel notches grow it by 2/80", "size=" + CONFIGS.size.getValue());
        editor.mouseClicked(100, 100, 0);
        editor.mouseClickMove(100 - 10000, 100, 0, 50);
        check(CONFIGS.offsetX.getValue() == -0.5, "dragging past the edge stops at the minimum", "x=" + CONFIGS.offsetX.getValue());
        CONFIGS.offsetX.setValue(x0 + 64.0 / res.getScaledWidth());
    }

    private void testSpectator() {
        if (!cpw.mods.fml.common.Loader.isModLoaded("etfuturum")) {
            note("Et Futurum Requiem not loaded, spectator check skipped");
            return;
        }
        EntityPlayerMP player = serverPlayer();
        WorldSettings.GameType spectator = EtFuturumCompat.spectatorGameType();
        if (spectator == null) {
            note("Et Futurum's spectator mode is off, spectator check skipped");
            return;
        }
        player.setGameType(spectator);
    }

    private void checkSpectator() {
        if (EtFuturumCompat.spectatorGameType() == null) return;
        check(EtFuturumCompat.isSpectator(mc.thePlayer), "Et Futurum spectator mode is recognised", "");
        CONFIGS.resetAll();
        renderer.render(0);
        check(renderer.getLastRender().target == mc.thePlayer, "a free-flying spectator sees themself", "");
    }

    private void finish() {
        check(true, "frames drawn during the run", String.valueOf(framesRendered));
        String summary = "RESULT passed=" + passed + " failed=" + failed;
        report.add(summary);
        ModInfo.LOGGER.info("[autotest] " + summary);
        try (PrintWriter out = new PrintWriter(new OutputStreamWriter(
                new FileOutputStream(new File(mc.mcDataDir, "playerrenderer-autotest.txt")), StandardCharsets.UTF_8))) {
            for (String line : report) out.println(line);
        } catch (Exception e) {
            ModInfo.LOGGER.error("[autotest] could not write the report", e);
        }
        // Back to the real settings file, untouched by the run
        if (realPersistence != null) {
            PlayerRenderer.setConfigPersistence(realPersistence);
            CONFIGS.resetAll();
            realPersistence.load(CONFIGS.getOptions());
        }
        if (configFile != null) configFile.delete();
        if (savedGuiScale >= 0) {
            mc.gameSettings.guiScale = savedGuiScale;
            mc.gameSettings.thirdPersonView = savedThirdPerson;
            mc.gameSettings.fovSetting = savedFov;
            mc.gameSettings.pauseOnLostFocus = savedPauseOnLostFocus;
            mc.gameSettings.hideGUI = false;
            mc.gameSettings.showDebugInfo = false;
        }
        // The game stays open for whoever is watching; it quits by itself only when left alone
        ModInfo.LOGGER.info("[autotest] done; the game quits after " + IDLE_EXIT_MS / 1000 + " s without input");
        idleWatch = true;
        lastActivity = System.currentTimeMillis();
        lastFingerprint = activityFingerprint();
    }
}
