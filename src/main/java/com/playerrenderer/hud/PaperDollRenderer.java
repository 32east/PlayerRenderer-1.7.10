package com.playerrenderer.hud;

import com.playerrenderer.ModInfo;
import com.playerrenderer.compat.AngelicaHurtFlash;
import com.playerrenderer.compat.EtFuturumCompat;
import com.playerrenderer.config.Configs;
import com.playerrenderer.config.Configs.PoseOffsetMethod;
import com.playerrenderer.config.Configs.RotationMode;
import com.playerrenderer.hud.DataBackup.DataBackupEntry;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityBoat;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.lang.reflect.Field;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import static com.playerrenderer.PlayerRenderer.CONFIGS;

/**
 * Draws the doll.
 *
 * <p>The transform chain is the 1.21 one, rebuilt from the model-view stack and pose stack it used there into
 * plain GL calls. The GUI space of both versions is the same (x right, y down, z towards the viewer), so the
 * doll lands on the same spot, at the same size, and turns the same way for the same settings.</p>
 */
public class PaperDollRenderer {
    /** 1.21's {@code Lighting.INVENTORY_DIFFUSE_LIGHT_0/1}, the lights an entity in an inventory screen gets. */
    private static final float[] LIGHT_0 = normalize(0.2F, -1.0F, 1.0F);
    private static final float[] LIGHT_1 = normalize(-0.2F, -1.0F, 0.0F);
    /** Depth range of the doll's own projection; the 1.21 GUI had the same, 1.7.10's HUD only has ±1000. */
    private static final double DEPTH = 10000;

    private static final Field SLEEPING = ReflectionHelper.findField(EntityPlayer.class, "sleeping", "field_71083_bS");

    private static final List<DataBackupEntry<EntityLivingBase, ?>> LIVINGENTITY_BACKUP_ENTRIES = Arrays.asList(
            new DataBackupEntry<EntityLivingBase, Boolean>(PaperDollRenderer::isSneakingRaw, PaperDollRenderer::setSneaking),
            new DataBackupEntry<EntityLivingBase, Boolean>(PaperDollRenderer::isSleeping, PaperDollRenderer::setSleeping),
            new DataBackupEntry<EntityLivingBase, Entity>(e -> e.ridingEntity, (e, vehicle) -> e.ridingEntity = vehicle),
            new DataBackupEntry<EntityLivingBase, Boolean>(EtFuturumCompat::isElytraFlying, EtFuturumCompat::setElytraFlying),

            new DataBackupEntry<EntityLivingBase, Float>(e -> e.prevRenderYawOffset, (e, yaw) -> e.prevRenderYawOffset = yaw),
            new DataBackupEntry<EntityLivingBase, Float>(e -> e.renderYawOffset, (e, yaw) -> e.renderYawOffset = yaw),
            new DataBackupEntry<EntityLivingBase, Float>(e -> e.prevRotationYawHead, (e, yaw) -> e.prevRotationYawHead = yaw),
            new DataBackupEntry<EntityLivingBase, Float>(e -> e.rotationYawHead, (e, yaw) -> e.rotationYawHead = yaw),
            new DataBackupEntry<EntityLivingBase, Float>(e -> e.prevRotationPitch, (e, pitch) -> e.prevRotationPitch = pitch),
            new DataBackupEntry<EntityLivingBase, Float>(e -> e.rotationPitch, (e, pitch) -> e.rotationPitch = pitch),

            new DataBackupEntry<EntityLivingBase, Float>(e -> e.swingProgress, (e, prog) -> e.swingProgress = prog),
            new DataBackupEntry<EntityLivingBase, Float>(e -> e.prevSwingProgress, (e, prog) -> e.prevSwingProgress = prog),
            new DataBackupEntry<EntityLivingBase, Integer>(e -> e.hurtTime, (e, time) -> e.hurtTime = time)
    );

    private static final PaperDollRenderer INSTANCE = new PaperDollRenderer();

    /** Test hook: leaves the doll's depth in the buffer after drawing, so the in-game test can read it back. */
    public static boolean keepDepthForTest;

    private final Minecraft minecraft = Minecraft.getMinecraft();
    private final FloatBuffer lightBuffer = BufferUtils.createFloatBuffer(4);
    private final LastRender lastRender = new LastRender();
    /**
     * Where each drawn entity's doll rests in Look Around, following its body with a delay; see PaperDollMath.rotations.
     * Kept up in every mode, so switching to Look Around does not swing the doll round.
     */
    private final Map<Entity, Anchor> anchors = new WeakHashMap<>();
    private boolean rendering;
    private AngelicaHurtFlash activeHurtFlash;
    /** Set while a mirrored doll is drawn, whose triangles are wound clockwise on screen. */
    private boolean mirroredWinding;
    private int failures;
    private long renderCount;

    private PaperDollRenderer() {
    }

    public static PaperDollRenderer getInstance() {
        return INSTANCE;
    }

    private static float[] normalize(float x, float y, float z) {
        float len = (float) Math.sqrt(x * x + y * y + z * z);
        return new float[]{x / len, y / len, z / len};
    }

    // --- entity state the doll bends for one frame ---------------------------------------------------------------

    /** The sneak state as the renderer reads it; the local player's comes from its movement input, not a flag. */
    private static boolean isSneakingRaw(EntityLivingBase e) {
        if (e instanceof EntityPlayerSP) {
            EntityPlayerSP player = (EntityPlayerSP) e;
            return player.movementInput != null && player.movementInput.sneak;
        }
        return e.isSneaking();
    }

    private static void setSneaking(EntityLivingBase e, boolean sneaking) {
        if (e instanceof EntityPlayerSP) {
            EntityPlayerSP player = (EntityPlayerSP) e;
            if (player.movementInput != null) player.movementInput.sneak = sneaking;
        } else if (e.isSneaking() != sneaking) {
            e.setSneaking(sneaking);
        }
    }

    private static boolean isSleeping(EntityLivingBase e) {
        return e instanceof EntityPlayer && ((EntityPlayer) e).isPlayerSleeping();
    }

    private static void setSleeping(EntityLivingBase e, boolean sleeping) {
        if (!(e instanceof EntityPlayer)) return;
        try {
            SLEEPING.setBoolean(e, sleeping);
        } catch (IllegalAccessException ignored) {
        }
    }

    private static int getLight(Entity entity, float partialTicks) {
        World world = entity.worldObj;
        double feetY = entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * partialTicks - entity.yOffset;
        double eyeY = feetY + (entity instanceof EntityPlayer ? PaperDollMath.DEFAULT_EYE_HEIGHT : entity.getEyeHeight());
        int x = MathHelper.floor_double(entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * partialTicks);
        int y = MathHelper.floor_double(eyeY);
        int z = MathHelper.floor_double(entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * partialTicks);
        int min = CONFIGS.worldLightMin.getValue();
        int block = MathHelper.clamp_int(world.getSavedLightValue(EnumSkyBlock.Block, x, y, z), min, 15);
        int sky = MathHelper.clamp_int(world.getSavedLightValue(EnumSkyBlock.Sky, x, y, z), min, 15);
        return sky << 20 | block << 4;
    }

    public LastRender getLastRender() {
        return lastRender;
    }

    private static final class Anchor {
        float yaw;
        long nanos;

        Anchor(float yaw, long nanos) {
            this.yaw = yaw;
            this.nanos = nanos;
        }
    }

    /** The resting yaw for this entity's doll this frame. A doll unseen for a second starts again at rest. */
    private float anchorFor(EntityLivingBase entity, float bodyLerp) {
        long now = System.nanoTime();
        Anchor anchor = anchors.get(entity);
        if (anchor == null || now - anchor.nanos > 1_000_000_000L) {
            anchors.put(entity, new Anchor(bodyLerp, now));
            return bodyLerp;
        }
        anchor.yaw = PaperDollMath.followAnchor(anchor.yaw, bodyLerp, (now - anchor.nanos) / 1e9F);
        anchor.nanos = now;
        return anchor.yaw;
    }

    /** Puts every doll at rest where its body faces now, as if nothing had turned lately. For the in-game test. */
    public void settle() {
        anchors.clear();
    }

    /** How many times a renderer threw while drawing the doll. */
    public int getFailureCount() {
        return failures;
    }

    /** How many dolls have been drawn since the game started. */
    public long getRenderCount() {
        return renderCount;
    }

    // --- the doll ------------------------------------------------------------------------------------------------

    /** The entity the doll shows: the local player, the named player, or what a spectator is watching. */
    private EntityLivingBase findTarget() {
        EntityLivingBase target = minecraft.thePlayer;
        String name = CONFIGS.playerName.getValue();
        if (!name.isEmpty()) {
            for (Object o : minecraft.theWorld.playerEntities) {
                EntityPlayer player = (EntityPlayer) o;
                if (name.equals(player.getCommandSenderName())) {
                    target = player;
                    break;
                }
            }
        }
        if (CONFIGS.spectatorAutoSwitch.getValue() && EtFuturumCompat.isSpectator(minecraft.thePlayer)) {
            Entity camera = EtFuturumCompat.getSpectatedEntity(minecraft.thePlayer);
            if (camera == null) camera = minecraft.renderViewEntity;
            if (camera instanceof EntityLivingBase) {
                target = (EntityLivingBase) camera;
            } else if (camera != null) {
                return null;
            }
        }
        return target;
    }

    /**
     * Draws the doll where the settings put it. Call from a GUI pass (HUD or screen) of the main render thread; the
     * projection and model-view matrices are saved and restored, depth is cleared before and after.
     */
    public void render(float partialTicks) {
        lastRender.drawn = false;
        lastRender.vehicle = null;
        if (rendering || minecraft.theWorld == null || minecraft.thePlayer == null || !CONFIGS.displayPaperDoll.getValue()) {
            return;
        }
        EntityLivingBase targetEntity = findTarget();
        if (targetEntity == null) return;

        rendering = true;
        // One depth buffer for the whole doll: the mount and the rider have to hide each other where they overlap
        clearDepth();
        ScaledResolution resolution = new ScaledResolution(minecraft, minecraft.displayWidth, minecraft.displayHeight);
        int scaledWidth = resolution.getScaledWidth();
        int scaledHeight = resolution.getScaledHeight();
        PoseOffsetMethod poseOffsetMethod = CONFIGS.poseOffsetMethod.getValue();

        DataBackup<EntityLivingBase> backup = new DataBackup<>(targetEntity, LIVINGENTITY_BACKUP_ENTRIES);
        DataBackup<EntityLivingBase> vehicleBackup = null;
        backup.save();
        try {
            transformEntity(targetEntity, partialTicks, poseOffsetMethod == PoseOffsetMethod.FORCE_STANDING);
            // Forced standing has just taken the rider off its mount, so this is null then
            Entity vehicle = targetEntity.ridingEntity;
            if (vehicle instanceof EntityLivingBase) {
                vehicleBackup = new DataBackup<>((EntityLivingBase) vehicle, LIVINGENTITY_BACKUP_ENTRIES);
                vehicleBackup.save();
            }
            if (vehicle != null) {
                drawVehicle(targetEntity, vehicle, partialTicks, resolution, CONFIGS.renderVehicle.getValue());
            }

            double poseOffsetY = getPoseOffsetY(targetEntity, poseOffsetMethod);
            lastRender.poseOffsetY = poseOffsetY;
            // 1.7.10 renderers take the entity's raw position, which for players sits yOffset above the feet;
            // the doll's origin is the feet, so the raw position goes yOffset higher
            performRendering(targetEntity,
                    CONFIGS.offsetX.getValue() * scaledWidth,
                    CONFIGS.offsetY.getValue() * scaledHeight,
                    CONFIGS.size.getValue() * scaledHeight,
                    CONFIGS.mirrored.getValue(),
                    0, targetEntity.yOffset + poseOffsetY, 0,
                    CONFIGS.rotationMode.getValue() == RotationMode.UNLOCK ? targetEntity.rotationYaw : 0.0F,
                    CONFIGS.lightDegree.getValue(),
                    partialTicks, resolution);

            lastRender.drawn = true;
            renderCount++;
            lastRender.target = targetEntity;
            lastRender.posX = CONFIGS.offsetX.getValue() * scaledWidth;
            lastRender.posY = CONFIGS.offsetY.getValue() * scaledHeight;
            lastRender.size = CONFIGS.size.getValue() * scaledHeight;
            lastRender.headYaw = targetEntity.rotationYawHead;
            lastRender.bodyYaw = targetEntity.renderYawOffset;
            lastRender.pitch = targetEntity.rotationPitch;
        } finally {
            if (vehicleBackup != null) vehicleBackup.restore();
            backup.restore();
            // Whatever the HUD or the screen draws next starts from a clean depth buffer, as it would without a doll
            if (!keepDepthForTest) clearDepth();
            rendering = false;
        }
    }

    private static void clearDepth() {
        // glClear honours the depth write mask, so the mask has to be on for the clear to do anything
        GL11.glDepthMask(true);
        GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
    }

    /**
     * Poses the mount and, if asked, draws it under the rider.
     *
     * <p>A rider on a living mount takes its body yaw from the mount, so a living mount is posed even when it is
     * not drawn; the 1.21 version only posed it when drawing it, and the locked doll then spun with the mount.</p>
     *
     * <p>Where the mount sits relative to the rider is turned from world space into the doll's frame. When the doll
     * is locked, that turn is whatever brings the mount's heading to the heading it is drawn with (the 1.21 version
     * turned by the mount's yaw alone, which leaves it facing the other way; no 1.21 mount seats its rider off
     * centre, so nobody saw it). Boats get the same treatment through their heading: the 1.7.10 boat seats its rider
     * 0.4 blocks forward and points along (cos yaw, sin yaw), 90 degrees off an entity's usual heading; Et Futurum's
     * 1.9-style boat points the usual way and seats a lone rider in the middle.</p>
     */
    private void drawVehicle(EntityLivingBase target, Entity vehicle, float partialTicks, ScaledResolution resolution, boolean draw) {
        // Look Around pins the yaws as Lock does
        final boolean lock = CONFIGS.rotationMode.getValue() != RotationMode.UNLOCK;
        Entity seatBoat = EtFuturumCompat.boatOfSeat(vehicle);
        if (seatBoat != null) vehicle = seatBoat;
        final float vehicleYaw = vehicle.prevRotationYaw + (vehicle.rotationYaw - vehicle.prevRotationYaw) * partialTicks;
        final float boatHeading = vehicle instanceof EntityBoat ? -90 : (EtFuturumCompat.isNewBoat(vehicle) ? 0 : Float.NaN);
        double turn;
        float renderYaw;
        if (vehicle instanceof EntityLivingBase) {
            EntityLivingBase mount = (EntityLivingBase) vehicle;
            float worldBody = PaperDollMath.lerp(partialTicks, mount.prevRenderYawOffset, mount.renderYawOffset);
            transformEntity(mount, partialTicks, false);
            turn = lock ? worldBody - mount.renderYawOffset : 0;
            renderYaw = lock ? 0 : vehicleYaw;
        } else if (!Float.isNaN(boatHeading)) {
            // The rider's body yaw is already pinned here; the boat is drawn pointing the same way
            turn = lock ? (vehicleYaw + boatHeading) - target.renderYawOffset : 0;
            renderYaw = lock ? target.renderYawOffset - boatHeading : vehicleYaw;
        } else {
            // Minecarts take their heading from the rails, whatever they are told; left as the 1.21 version had it
            turn = lock ? vehicleYaw : 0;
            renderYaw = lock ? 0 : vehicleYaw;
        }
        if (!draw) return;

        double dx = lerp(partialTicks, vehicle.lastTickPosX, vehicle.posX) - lerp(partialTicks, target.lastTickPosX, target.posX);
        double dy = lerp(partialTicks, vehicle.lastTickPosY, vehicle.posY) - lerp(partialTicks, target.lastTickPosY, target.posY);
        double dz = lerp(partialTicks, vehicle.lastTickPosZ, vehicle.posZ) - lerp(partialTicks, target.lastTickPosZ, target.posZ);
        // Vec3.rotateAroundY: turning by an entity's yaw brings its heading to yaw 0
        double a = Math.toRadians(turn);
        double cos = Math.cos(a), sin = Math.sin(a);
        double rx = dx * cos + dz * sin;
        double rz = dz * cos - dx * sin;
        lastRender.vehicle = vehicle;
        lastRender.vehicleOffsetX = rx;
        lastRender.vehicleOffsetZ = rz;
        int scaledWidth = resolution.getScaledWidth(), scaledHeight = resolution.getScaledHeight();
        performRendering(vehicle,
                CONFIGS.offsetX.getValue() * scaledWidth,
                CONFIGS.offsetY.getValue() * scaledHeight,
                CONFIGS.size.getValue() * scaledHeight,
                CONFIGS.mirrored.getValue(),
                rx, dy + target.yOffset, rz,
                renderYaw,
                CONFIGS.lightDegree.getValue(),
                partialTicks, resolution);
    }

    private static double lerp(float delta, double start, double end) {
        return start + (end - start) * delta;
    }

    private static PaperDollMath.PoseState poseState(EntityLivingBase entity) {
        PaperDollMath.PoseState state = new PaperDollMath.PoseState();
        state.fallFlying = EtFuturumCompat.isElytraFlying(entity);
        state.fallFlyingTicks = EtFuturumCompat.getElytraFlyingTicks(entity);
        state.sneaking = entity.isSneaking();
        state.player = entity instanceof EntityPlayer;
        state.localPlayer = entity instanceof EntityPlayerSP;
        state.eyeHeight = entity.getEyeHeight();
        return state;
    }

    private double getPoseOffsetY(EntityLivingBase entity, PoseOffsetMethod method) {
        return PaperDollMath.poseOffsetY(method, poseState(entity),
                CONFIGS.sneakOffsetY.getValue(), CONFIGS.elytraOffsetY.getValue());
    }

    private void transformEntity(EntityLivingBase targetEntity, float partialTicks, boolean forceStanding) {
        // The 1.21 version resets the pose to standing or crouching unless the entity glides; that also takes a
        // sleeper out of bed, so the doll stands instead of lying across the corner of the screen
        if (!EtFuturumCompat.isElytraFlying(targetEntity)) {
            setSleeping(targetEntity, false);
        }

        if (forceStanding) {
            setSneaking(targetEntity, false);
            targetEntity.ridingEntity = null;
            EtFuturumCompat.setElytraFlying(targetEntity, false);
        }

        final float bodyLerp = PaperDollMath.lerp(partialTicks, targetEntity.prevRenderYawOffset, targetEntity.renderYawOffset);
        PaperDollMath.Rotations rotations = PaperDollMath.rotations(partialTicks,
                targetEntity.prevRotationYawHead, targetEntity.rotationYawHead,
                targetEntity.prevRenderYawOffset, targetEntity.renderYawOffset,
                targetEntity.prevRotationPitch, targetEntity.rotationPitch,
                CONFIGS.headYaw.getValue(), CONFIGS.headYawRange.getValue(),
                CONFIGS.bodyYaw.getValue(), CONFIGS.bodyYawRange.getValue(),
                CONFIGS.pitch.getValue(), CONFIGS.pitchRange.getValue(),
                CONFIGS.rotationMode.getValue(),
                anchorFor(targetEntity, bodyLerp), CONFIGS.mirrored.getValue());
        if (rotations.locked) {
            targetEntity.rotationYawHead = targetEntity.prevRotationYawHead = rotations.headYaw;
            targetEntity.renderYawOffset = targetEntity.prevRenderYawOffset = rotations.bodyYaw;
        }
        targetEntity.rotationPitch = targetEntity.prevRotationPitch = rotations.pitch;

        if (!CONFIGS.swingHands.getValue()) {
            targetEntity.swingProgress = 0;
            targetEntity.prevSwingProgress = 0;
        }

        if (!CONFIGS.hurtFlash.getValue()) {
            targetEntity.hurtTime = 0;
        }
        // Burning is not drawn at all: the fire comes from Render.doRenderShadowAndFire, which the doll never calls
    }

    private void setupLights() {
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_LIGHT0);
        GL11.glEnable(GL11.GL_LIGHT1);
        GL11.glEnable(GL11.GL_COLOR_MATERIAL);
        GL11.glColorMaterial(GL11.GL_FRONT_AND_BACK, GL11.GL_AMBIENT_AND_DIFFUSE);
        // Same terms as the 1.21 entity shader: 0.4 ambient plus 0.6 per light
        GL11.glLight(GL11.GL_LIGHT0, GL11.GL_POSITION, buffer(LIGHT_0[0], LIGHT_0[1], LIGHT_0[2], 0));
        GL11.glLight(GL11.GL_LIGHT0, GL11.GL_DIFFUSE, buffer(0.6F, 0.6F, 0.6F, 1));
        GL11.glLight(GL11.GL_LIGHT0, GL11.GL_AMBIENT, buffer(0, 0, 0, 1));
        GL11.glLight(GL11.GL_LIGHT0, GL11.GL_SPECULAR, buffer(0, 0, 0, 1));
        GL11.glLight(GL11.GL_LIGHT1, GL11.GL_POSITION, buffer(LIGHT_1[0], LIGHT_1[1], LIGHT_1[2], 0));
        GL11.glLight(GL11.GL_LIGHT1, GL11.GL_DIFFUSE, buffer(0.6F, 0.6F, 0.6F, 1));
        GL11.glLight(GL11.GL_LIGHT1, GL11.GL_AMBIENT, buffer(0, 0, 0, 1));
        GL11.glLight(GL11.GL_LIGHT1, GL11.GL_SPECULAR, buffer(0, 0, 0, 1));
        GL11.glShadeModel(GL11.GL_FLAT);
        GL11.glLightModel(GL11.GL_LIGHT_MODEL_AMBIENT, buffer(0.4F, 0.4F, 0.4F, 1));
    }

    private FloatBuffer buffer(float a, float b, float c, float d) {
        lightBuffer.clear();
        lightBuffer.put(a).put(b).put(c).put(d);
        lightBuffer.flip();
        return lightBuffer;
    }

    private void performRendering(Entity targetEntity, double posX, double posY, double size, boolean mirror,
                                  double offsetX, double offsetY, double offsetZ, float renderYaw, double lightDegree,
                                  float partialTicks, ScaledResolution resolution) {
        RenderManager renderManager = RenderManager.instance;
        Render render = renderManager.getEntityRenderObject(targetEntity);
        if (render == null || renderManager.renderEngine == null) return;

        final boolean fogWas = GL11.glIsEnabled(GL11.GL_FOG);
        final boolean blendWas = GL11.glIsEnabled(GL11.GL_BLEND);
        final float brightnessX = OpenGlHelper.lastBrightnessX;
        final float brightnessY = OpenGlHelper.lastBrightnessY;
        final float viewX = renderManager.playerViewX;
        final float viewY = renderManager.playerViewY;
        final int projectionDepth = GL11.glGetInteger(GL11.GL_PROJECTION_STACK_DEPTH);
        final int modelViewDepth = GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH);

        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glOrtho(0.0D, resolution.getScaledWidth_double(), resolution.getScaledHeight_double(), 0.0D, -DEPTH, DEPTH);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        try {
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(true);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            GL11.glEnable(GL12.GL_RESCALE_NORMAL);
            // A mirrored doll has its triangles wound the other way round; whatever culls must know that
            GL11.glFrontFace(mirror ? GL11.GL_CW : GL11.GL_CCW);
            mirroredWinding = mirror;

            // 1.21: model-view scale(m, 1, -1) and rotateY(light + 180), pose stack rotateY(-light - 180) first.
            // Geometry sees the two rotations cancel; the lights are set in between, so only they turn.
            GL11.glTranslated(posX, posY, 0);
            GL11.glScalef(mirror ? -1 : 1, 1, -1);
            GL11.glRotated(lightDegree + 180, 0, 1, 0);
            setupLights();
            GL11.glRotated(-lightDegree - 180, 0, 1, 0);
            GL11.glScaled(size, size, size);
            GL11.glRotatef(180.0F, 0.0F, 0.0F, 1.0F);
            final double rotationX = CONFIGS.rotationX.getValue();
            final double rotationY = CONFIGS.rotationY.getValue();
            GL11.glRotated(rotationX, 1, 0, 0);
            GL11.glRotated(rotationY, 0, 1, 0);
            GL11.glRotated(CONFIGS.rotationZ.getValue(), 0, 0, 1);

            // Name tags and other billboards face the screen rather than the world camera
            renderManager.playerViewY = (float) (mirror ? rotationY + 180 : rotationY);
            renderManager.playerViewX = (float) (mirror ? rotationX : -rotationX);

            if (CONFIGS.useWorldLight.getValue()) {
                minecraft.entityRenderer.enableLightmap(partialTicks);
                int light = getLight(targetEntity, partialTicks);
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, light % 65536, light / 65536);
            } else {
                minecraft.entityRenderer.disableLightmap(partialTicks);
            }

            // doRender, not RenderManager.renderEntityWithPosYaw: that one also casts the shadow onto whatever blocks
            // are under the real player, sets the entity on fire and draws F3+B hitboxes, all of which the 1.21
            // version switches off for the doll. The yaw only matters to renderers of things that are not alive.
            if (targetEntity instanceof EntityPlayer) {
                activeHurtFlash = AngelicaHurtFlash.begin((EntityPlayer) targetEntity);
            }
            render.doRender(targetEntity, offsetX, offsetY, offsetZ, renderYaw, partialTicks);
        } catch (Throwable t) {
            // A doll is not worth a crash. Mod layers on the player renderer do not always expect a GUI context.
            if (failures++ < 3) {
                ModInfo.LOGGER.error("Could not render the paper doll for " + targetEntity, t);
            }
        } finally {
            if (activeHurtFlash != null) {
                activeHurtFlash.restore();
                activeHurtFlash = null;
            }
            mirroredWinding = false;
            RenderHelper.disableStandardItemLighting();
            GL11.glDisable(GL12.GL_RESCALE_NORMAL);
            GL11.glFrontFace(GL11.GL_CCW);
            minecraft.entityRenderer.disableLightmap(partialTicks);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, brightnessX, brightnessY);
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            GL11.glEnable(GL11.GL_CULL_FACE);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDepthMask(true);
            if (blendWas) GL11.glEnable(GL11.GL_BLEND);
            else GL11.glDisable(GL11.GL_BLEND);
            if (fogWas) GL11.glEnable(GL11.GL_FOG);
            renderManager.playerViewX = viewX;
            renderManager.playerViewY = viewY;

            // Unwind whatever a failed renderer left pushed, then our own two matrices
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            while (GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH) > modelViewDepth + 1) GL11.glPopMatrix();
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            while (GL11.glGetInteger(GL11.GL_PROJECTION_STACK_DEPTH) > projectionDepth + 1) GL11.glPopMatrix();
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
        }
    }

    /**
     * Name tags. The doll turns the tag to face the screen and keeps its text the right way round even when the doll
     * is mirrored, so the tag is the one thing in a mirrored doll that is wound counter-clockwise; vanilla draws it
     * with culling back on, and with the doll's clockwise front face it would vanish. The Specials events bracket
     * exactly the tag drawing, so the winding is switched back for the tag alone.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onNameTagPre(RenderLivingEvent.Specials.Pre event) {
        if (rendering && mirroredWinding) GL11.glFrontFace(GL11.GL_CCW);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onNameTagPost(RenderLivingEvent.Specials.Post event) {
        if (rendering && mirroredWinding) GL11.glFrontFace(GL11.GL_CW);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void onPlayerEquipmentPre(RenderPlayerEvent.Specials.Pre event) {
        // The player model and its armor are already drawn. Held items and extra layers such as
        // Female Gender Mod's chest have their own rendering passes.
        if (activeHurtFlash != null) activeHurtFlash.beforeEquipment(event.entityPlayer);
    }

    /** What the last call drew, for the in-game test. */
    public static final class LastRender {
        public boolean drawn;
        public Entity target;
        public Entity vehicle;
        public double posX, posY, size, poseOffsetY;
        public double vehicleOffsetX, vehicleOffsetZ;
        public float headYaw, bodyYaw, pitch;
    }
}
