package com.neurolink.client;

import com.neurolink.client.render.MobFirstPersonHandRenderer;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.ProjectionTransitionMath;
import com.neurolink.logic.ProjectionTransitionMath.TransitionKind;
import com.neurolink.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.phys.Vec3;
import java.util.Random;

/**
 * Holds client-side projection state, handles camera binding to the possessed mob,
 * emits ControlInputC2SPacket, and plays overload >= 50% auditory hallucinations.
 */
public final class ClientProjectionState {
    private static final Random RANDOM = new Random();
    private static final SoundEvent[] HALLUCINATION_SOUNDS = new SoundEvent[]{
            SoundEvents.CREEPER_PRIMED,
            SoundEvents.ZOMBIE_AMBIENT,
            SoundEvents.STONE_STEP,
            SoundEvents.SKELETON_AMBIENT
    };

    private static boolean projecting = false;
    private static int possessedEntityId = -1;
    private static Vec3 bodyPos = Vec3.ZERO;

    private static float overload = 0.0f;
    private static int creeperChargeTicks = 0;
    private static int golemCooldownTicks = 0;
    private static float signalRatio = 0.0f;
    private static int bodyAttackAlertTicks = 0;

    private static boolean pendingAttackClick = false;
    private static boolean syncedInitialLook = false;
    private static int hallucinationCountdownTicks = 100;
    private static TransitionKind transitionKind = TransitionKind.NONE;
    private static long transitionStartMs = 0L;

    private ClientProjectionState() {
    }

    public static boolean isProjecting() {
        return projecting;
    }

    public static int getPossessedEntityId() {
        return possessedEntityId;
    }

    public static Vec3 getBodyPos() {
        return bodyPos;
    }

    public static float getOverload() {
        return overload;
    }

    public static int getCreeperChargeTicks() {
        return creeperChargeTicks;
    }

    public static int getGolemCooldownTicks() {
        return golemCooldownTicks;
    }

    public static int getAbilityStateTicks() {
        return creeperChargeTicks;
    }

    public static int getAbilityCooldownTicks() {
        return golemCooldownTicks;
    }

    public static boolean isPossessingBat() {
        Minecraft client = Minecraft.getInstance();
        return projecting && client != null && client.level != null
                && client.level.getEntity(possessedEntityId) instanceof Bat;
    }

    public static boolean hasMobNightVision() {
        Minecraft client = Minecraft.getInstance();
        if (!projecting || client == null || client.level == null) {
            return false;
        }
        Entity possessed = client.level.getEntity(possessedEntityId);
        return possessed instanceof Bat
                || possessed instanceof Spider
                || possessed instanceof Phantom
                || possessed instanceof Warden;
    }

    public static float getSignalRatio() {
        return signalRatio;
    }

    public static int getBodyAttackAlertTicks() {
        return bodyAttackAlertTicks;
    }

    public static TransitionKind getActiveTransitionKind() {
        if (transitionKind == TransitionKind.NONE) {
            return TransitionKind.NONE;
        }
        long elapsed = System.currentTimeMillis() - transitionStartMs;
        if (elapsed >= transitionKind.durationMs()) {
            transitionKind = TransitionKind.NONE;
            transitionStartMs = 0L;
            return TransitionKind.NONE;
        }
        return transitionKind;
    }

    public static float getTransitionProgress() {
        TransitionKind kind = getActiveTransitionKind();
        if (kind == TransitionKind.NONE) {
            return 1.0f;
        }
        return ProjectionTransitionMath.computeProgress(kind, System.currentTimeMillis() - transitionStartMs);
    }

    public static double getTransitionFovOffset() {
        TransitionKind kind = getActiveTransitionKind();
        if (kind == TransitionKind.NONE) {
            return 0.0;
        }
        return ProjectionTransitionMath.computeFovOffsetDegrees(kind, getTransitionProgress());
    }

    public static float getTransitionRollDegrees() {
        TransitionKind kind = getActiveTransitionKind();
        if (kind == TransitionKind.NONE) {
            return 0.0f;
        }
        return ProjectionTransitionMath.computeCameraRollDegrees(kind, getTransitionProgress());
    }

    public static void triggerAttackClick() {
        pendingAttackClick = true;
    }

    public static void onProjectionStatePacket(
            boolean nextProjecting,
            int entityId,
            Vec3 bodyPosition,
            boolean forcedBacklash
    ) {
        boolean wasProjecting = projecting;
        projecting = nextProjecting;
        possessedEntityId = entityId;
        bodyPos = bodyPosition;
        syncedInitialLook = false;
        pendingAttackClick = false;

        Minecraft client = Minecraft.getInstance();
        if (nextProjecting && !wasProjecting) {
            ClientStealthState.cancelForProjectionHandoff();
            transitionKind = TransitionKind.CONNECT;
            transitionStartMs = System.currentTimeMillis();
            playClientTransitionSound(client, TransitionKind.CONNECT);
        } else if (!nextProjecting && wasProjecting) {
            transitionKind = forcedBacklash
                    ? TransitionKind.DISCONNECT_BACKLASH
                    : TransitionKind.DISCONNECT_NORMAL;
            transitionStartMs = System.currentTimeMillis();
            playClientTransitionSound(client, transitionKind);
        }

        if (!nextProjecting) {
            overload = 0.0f;
            creeperChargeTicks = 0;
            golemCooldownTicks = 0;
            signalRatio = 0.0f;
            bodyAttackAlertTicks = 0;
            MobFirstPersonHandRenderer.reset();
            if (client.player != null) {
                client.player.setNoGravity(false);
                client.setCameraEntity(client.player);
            }
        } else {
            hallucinationCountdownTicks = 80 + RANDOM.nextInt(81);
            bindCameraIfReady(client);
        }
    }

    private static void playClientTransitionSound(Minecraft client, TransitionKind kind) {
        if (client == null || client.getSoundManager() == null) {
            return;
        }
        switch (kind) {
            case CONNECT -> {
                client.getSoundManager().play(SimpleSoundInstance.forUI(
                        ModSounds.PROJECTION_TRANSITION_ENTER.get(), 1.55f, 0.45f));
                client.getSoundManager().play(SimpleSoundInstance.forUI(
                        SoundEvents.AMETHYST_BLOCK_RESONATE, 1.45f, 0.50f));
            }
            case DISCONNECT_NORMAL -> {
                client.getSoundManager().play(SimpleSoundInstance.forUI(
                        ModSounds.PROJECTION_TRANSITION_EXIT.get(), 1.25f, 0.42f));
                client.getSoundManager().play(SimpleSoundInstance.forUI(
                        SoundEvents.AMETHYST_BLOCK_CHIME, 0.85f, 0.40f));
            }
            case DISCONNECT_BACKLASH -> {
                client.getSoundManager().play(SimpleSoundInstance.forUI(
                        ModSounds.PROJECTION_TRANSITION_BACKLASH.get(), 0.75f, 0.62f));
                client.getSoundManager().play(SimpleSoundInstance.forUI(
                        SoundEvents.GLASS_BREAK, 0.70f, 0.45f));
            }
            case NONE -> {
            }
        }
    }

    public static void onTelemetryPacket(float nextOverload, int creeperCharge, int golemCooldown, float ratio) {
        overload = nextOverload;
        creeperChargeTicks = creeperCharge;
        golemCooldownTicks = golemCooldown;
        signalRatio = ratio;
    }

    public static void onBodyAttackAlertPacket(int alertTicks) {
        bodyAttackAlertTicks = alertTicks;
        Minecraft client = Minecraft.getInstance();
        if (client.level != null && client.player != null) {
            Entity cam = client.getCameraEntity() != null ? client.getCameraEntity() : client.player;
            client.level.playLocalSound(cam.getX(), cam.getY(), cam.getZ(),
                    ModSounds.PROJECTION_BODY_ALERT.get(), SoundSource.PLAYERS, 1.0f, 0.55f, false);
            String keyLabel = KeybindLabelFormatter.getActiveAbilityKeyLabel();
            client.player.displayClientMessage(Component.translatable("message.neurolink.body_under_attack", keyLabel), true);
        }
    }

    public static void reset() {
        projecting = false;
        possessedEntityId = -1;
        overload = 0.0f;
        creeperChargeTicks = 0;
        golemCooldownTicks = 0;
        signalRatio = 0.0f;
        bodyAttackAlertTicks = 0;
        pendingAttackClick = false;
        syncedInitialLook = false;
        transitionKind = TransitionKind.NONE;
        transitionStartMs = 0L;
        MobFirstPersonHandRenderer.reset();
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            client.setCameraEntity(client.player);
        }
    }

    public static void onClientTick(Minecraft client) {
        if (bodyAttackAlertTicks > 0) {
            bodyAttackAlertTicks--;
        }
        if (!projecting || client.player == null || client.level == null) {
            return;
        }

        Entity target = bindCameraIfReady(client);
        if (target instanceof Mob mob) {
            if (!syncedInitialLook) {
                initializeLookFromMob(client, mob);
            } else {
                syncLookFromPlayer(client);
            }
            client.player.setNoGravity(true);
            client.player.setDeltaMovement(Vec3.ZERO);
            client.player.setPos(mob.getX(), mob.getY(), mob.getZ());
        }

        if (overload >= 50.0f) {
            tickOverloadHallucinations(client);
        }

        // Send movement & right-click ability state every tick (RMB only; [R] is reserved for disconnect)
        boolean abilityHeld = client.screen == null && client.options.keyUse.isDown();
        boolean attackNow = pendingAttackClick;
        pendingAttackClick = false;

        sendControlInput(
                capturedForward,
                capturedStrafe,
                capturedJump,
                capturedSneak,
                client.player.getYRot(),
                client.player.getXRot(),
                abilityHeld,
                attackNow
        );
    }

    public static boolean isPossessedEntity(Entity entity) {
        return projecting
                && entity != null
                && entity.level() != null
                && entity.level().isClientSide
                && entity.getId() == possessedEntityId;
    }

    public static void syncLookFromPlayer(Minecraft client) {
        if (!projecting || client == null || client.player == null || client.level == null) {
            return;
        }
        Entity target = client.level.getEntity(possessedEntityId);
        if (target instanceof Mob mob) {
            if (!syncedInitialLook) {
                initializeLookFromMob(client, mob);
            } else {
                applyLookToMob(
                        mob,
                        client.player.getYRot(),
                        client.player.yRotO,
                        com.neurolink.logic.ProjectionRotationMath.clampPitch(client.player.getXRot()),
                        com.neurolink.logic.ProjectionRotationMath.clampPitch(client.player.xRotO)
                );
            }
        }
    }

    public static void enforceMobLookFromClient(Mob mob) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null || !syncedInitialLook || !isPossessedEntity(mob)) {
            return;
        }
        applyLookToMob(
                mob,
                client.player.getYRot(),
                client.player.yRotO,
                com.neurolink.logic.ProjectionRotationMath.clampPitch(client.player.getXRot()),
                com.neurolink.logic.ProjectionRotationMath.clampPitch(client.player.xRotO)
        );
    }

    private static void initializeLookFromMob(Minecraft client, Mob mob) {
        if (client.player == null) {
            return;
        }
        float startYaw = mob.getYHeadRot();
        float startPitch = com.neurolink.logic.ProjectionRotationMath.clampPitch(mob.getXRot());
        client.player.setYRot(startYaw);
        client.player.yRotO = startYaw;
        client.player.setYHeadRot(startYaw);
        client.player.yHeadRotO = startYaw;
        client.player.setXRot(startPitch);
        client.player.xRotO = startPitch;
        applyLookToMob(mob, startYaw, startYaw, startPitch, startPitch);
        syncedInitialLook = true;
    }

    private static void applyLookToMob(Mob mob, float yaw, float prevYaw, float pitch, float prevPitch) {
        float safePrevYaw = com.neurolink.logic.ProjectionRotationMath.normalizePrevAngleNearTarget(prevYaw, yaw);
        mob.setYRot(yaw);
        mob.yRotO = safePrevYaw;
        mob.setYHeadRot(yaw);
        mob.yHeadRotO = safePrevYaw;
        mob.setYBodyRot(yaw);
        mob.yBodyRotO = safePrevYaw;
        mob.setXRot(pitch);
        mob.xRotO = prevPitch;
    }

    private static float capturedForward = 0.0f;
    private static float capturedStrafe = 0.0f;
    private static boolean capturedJump = false;
    private static boolean capturedSneak = false;

    public static void captureMovementInput(float forward, float strafe, boolean jump, boolean sneak) {
        capturedForward = forward;
        capturedStrafe = strafe;
        capturedJump = jump;
        capturedSneak = sneak;
    }

    private static Entity bindCameraIfReady(Minecraft client) {
        if (client.level == null) {
            return null;
        }
        Entity entity = client.level.getEntity(possessedEntityId);
        if (entity instanceof LivingEntity && client.getCameraEntity() != entity) {
            client.setCameraEntity(entity);
        }
        if (entity instanceof Mob mob && !syncedInitialLook && client.player != null) {
            initializeLookFromMob(client, mob);
        }
        return entity;
    }

    private static void tickOverloadHallucinations(Minecraft client) {
        hallucinationCountdownTicks--;
        if (hallucinationCountdownTicks > 0) {
            return;
        }
        hallucinationCountdownTicks = 80 + RANDOM.nextInt(81); // 4-8 seconds
        Entity cam = client.getCameraEntity() != null ? client.getCameraEntity() : client.player;
        if (cam == null || client.level == null) {
            return;
        }
        double angle = RANDOM.nextDouble() * Math.PI * 2.0;
        double dist = 4.0 + RANDOM.nextDouble() * 6.0;
        double sx = cam.getX() + Math.cos(angle) * dist;
        double sy = cam.getY() + (RANDOM.nextDouble() - 0.5) * 2.0;
        double sz = cam.getZ() + Math.sin(angle) * dist;
        SoundEvent sound = HALLUCINATION_SOUNDS[RANDOM.nextInt(HALLUCINATION_SOUNDS.length)];
        client.level.playLocalSound(sx, sy, sz, sound, SoundSource.HOSTILE, 0.75f, 0.85f + RANDOM.nextFloat() * 0.25f, false);
    }

    private static void sendControlInput(
            float forward,
            float strafe,
            boolean jump,
            boolean sneak,
            float yaw,
            float pitch,
            boolean abilityHeld,
            boolean attackPressed
    ) {
        ClientNetworking.sendControlInput(forward, strafe, jump, sneak, yaw, pitch, abilityHeld, attackPressed);
    }
}
