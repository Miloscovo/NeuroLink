package com.neurolink.client;

import com.neurolink.client.render.MobFirstPersonHandRenderer;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.ProjectionTransitionMath;
import com.neurolink.logic.ProjectionTransitionMath.TransitionKind;
import com.neurolink.network.ModNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.entity.passive.BatEntity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

/**
 * Holds client-side projection state, handles camera binding to the possessed mob,
 * emits ControlInputC2SPacket, and plays overload >= 50% auditory hallucinations.
 */
public final class ClientProjectionState {
    private static final Random RANDOM = new Random();
    private static final SoundEvent[] HALLUCINATION_SOUNDS = new SoundEvent[]{
            SoundEvents.ENTITY_CREEPER_PRIMED,
            SoundEvents.ENTITY_ZOMBIE_AMBIENT,
            SoundEvents.BLOCK_STONE_STEP,
            SoundEvents.ENTITY_SKELETON_AMBIENT
    };

    private static boolean projecting = false;
    private static int possessedEntityId = -1;
    private static Vec3d bodyPos = Vec3d.ZERO;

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

    public static Vec3d getBodyPos() {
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
        MinecraftClient client = MinecraftClient.getInstance();
        return projecting && client != null && client.world != null
                && client.world.getEntityById(possessedEntityId) instanceof BatEntity;
    }

    public static boolean hasMobNightVision() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!projecting || client == null || client.world == null) {
            return false;
        }
        Entity possessed = client.world.getEntityById(possessedEntityId);
        return possessed instanceof BatEntity
                || possessed instanceof SpiderEntity
                || possessed instanceof PhantomEntity
                || possessed instanceof WardenEntity;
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
            Vec3d bodyPosition,
            boolean forcedBacklash
    ) {
        boolean wasProjecting = projecting;
        projecting = nextProjecting;
        possessedEntityId = entityId;
        bodyPos = bodyPosition;
        syncedInitialLook = false;
        pendingAttackClick = false;

        MinecraftClient client = MinecraftClient.getInstance();
        if (nextProjecting && !wasProjecting) {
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

    private static void playClientTransitionSound(MinecraftClient client, TransitionKind kind) {
        if (client == null || client.getSoundManager() == null) {
            return;
        }
        switch (kind) {
            case CONNECT -> {
                client.getSoundManager().play(PositionedSoundInstance.master(
                        SoundEvents.BLOCK_BEACON_ACTIVATE, 1.55f, 0.45f));
                client.getSoundManager().play(PositionedSoundInstance.master(
                        SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, 1.45f, 0.50f));
            }
            case DISCONNECT_NORMAL -> {
                client.getSoundManager().play(PositionedSoundInstance.master(
                        SoundEvents.BLOCK_BEACON_DEACTIVATE, 1.25f, 0.42f));
                client.getSoundManager().play(PositionedSoundInstance.master(
                        SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 0.85f, 0.40f));
            }
            case DISCONNECT_BACKLASH -> {
                client.getSoundManager().play(PositionedSoundInstance.master(
                        SoundEvents.BLOCK_RESPAWN_ANCHOR_DEPLETE.value(), 0.75f, 0.62f));
                client.getSoundManager().play(PositionedSoundInstance.master(
                        SoundEvents.BLOCK_GLASS_BREAK, 0.70f, 0.45f));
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
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world != null && client.player != null) {
            Entity cam = client.getCameraEntity() != null ? client.getCameraEntity() : client.player;
            client.world.playSound(cam.getX(), cam.getY(), cam.getZ(),
                    SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), SoundCategory.PLAYERS, 1.0f, 0.55f, false);
            String keyLabel = ClientVirtualSpaceState.isInVirtualSpace(client)
                    ? KeybindLabelFormatter.getNeuralDiveKeyLabel()
                    : KeybindLabelFormatter.getActiveAbilityKeyLabel();
            client.player.sendMessage(Text.translatable("message.neurolink.body_under_attack", keyLabel), true);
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
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            client.setCameraEntity(client.player);
        }
    }

    public static void onClientTick(MinecraftClient client) {
        if (bodyAttackAlertTicks > 0) {
            bodyAttackAlertTicks--;
        }
        if (!projecting || client.player == null || client.world == null) {
            return;
        }

        Entity target = bindCameraIfReady(client);
        if (target instanceof MobEntity mob) {
            if (!syncedInitialLook) {
                initializeLookFromMob(client, mob);
            } else {
                syncLookFromPlayer(client);
            }
            client.player.setNoGravity(true);
            client.player.setVelocity(Vec3d.ZERO);
            client.player.setPosition(mob.getX(), mob.getY(), mob.getZ());
        }

        if (overload >= 50.0f) {
            tickOverloadHallucinations(client);
        }

        // Send movement & right-click ability state every tick (RMB only; [R] is reserved for disconnect)
        boolean abilityHeld = client.currentScreen == null && client.options.useKey.isPressed();
        boolean attackNow = pendingAttackClick;
        pendingAttackClick = false;

        sendControlInput(
                capturedForward,
                capturedStrafe,
                capturedJump,
                capturedSneak,
                client.player.getYaw(),
                client.player.getPitch(),
                abilityHeld,
                attackNow
        );
    }

    public static boolean isPossessedEntity(Entity entity) {
        return projecting
                && entity != null
                && entity.getWorld() != null
                && entity.getWorld().isClient
                && entity.getId() == possessedEntityId;
    }

    public static void syncLookFromPlayer(MinecraftClient client) {
        if (!projecting || client == null || client.player == null || client.world == null) {
            return;
        }
        Entity target = client.world.getEntityById(possessedEntityId);
        if (target instanceof MobEntity mob) {
            if (!syncedInitialLook) {
                initializeLookFromMob(client, mob);
            } else {
                applyLookToMob(
                        mob,
                        client.player.getYaw(),
                        client.player.prevYaw,
                        com.neurolink.logic.ProjectionRotationMath.clampPitch(client.player.getPitch()),
                        com.neurolink.logic.ProjectionRotationMath.clampPitch(client.player.prevPitch)
                );
            }
        }
    }

    public static void enforceMobLookFromClient(MobEntity mob) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || !syncedInitialLook || !isPossessedEntity(mob)) {
            return;
        }
        applyLookToMob(
                mob,
                client.player.getYaw(),
                client.player.prevYaw,
                com.neurolink.logic.ProjectionRotationMath.clampPitch(client.player.getPitch()),
                com.neurolink.logic.ProjectionRotationMath.clampPitch(client.player.prevPitch)
        );
    }

    private static void initializeLookFromMob(MinecraftClient client, MobEntity mob) {
        if (client.player == null) {
            return;
        }
        float startYaw = mob.getHeadYaw();
        float startPitch = com.neurolink.logic.ProjectionRotationMath.clampPitch(mob.getPitch());
        client.player.setYaw(startYaw);
        client.player.prevYaw = startYaw;
        client.player.setHeadYaw(startYaw);
        client.player.prevHeadYaw = startYaw;
        client.player.setPitch(startPitch);
        client.player.prevPitch = startPitch;
        applyLookToMob(mob, startYaw, startYaw, startPitch, startPitch);
        syncedInitialLook = true;
    }

    private static void applyLookToMob(MobEntity mob, float yaw, float prevYaw, float pitch, float prevPitch) {
        float safePrevYaw = com.neurolink.logic.ProjectionRotationMath.normalizePrevAngleNearTarget(prevYaw, yaw);
        mob.setYaw(yaw);
        mob.prevYaw = safePrevYaw;
        mob.setHeadYaw(yaw);
        mob.prevHeadYaw = safePrevYaw;
        mob.setBodyYaw(yaw);
        mob.prevBodyYaw = safePrevYaw;
        mob.setPitch(pitch);
        mob.prevPitch = prevPitch;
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

    private static Entity bindCameraIfReady(MinecraftClient client) {
        if (client.world == null) {
            return null;
        }
        Entity entity = client.world.getEntityById(possessedEntityId);
        if (entity instanceof LivingEntity && client.getCameraEntity() != entity) {
            client.setCameraEntity(entity);
        }
        if (entity instanceof MobEntity mob && !syncedInitialLook && client.player != null) {
            initializeLookFromMob(client, mob);
        }
        return entity;
    }

    private static void tickOverloadHallucinations(MinecraftClient client) {
        hallucinationCountdownTicks--;
        if (hallucinationCountdownTicks > 0) {
            return;
        }
        hallucinationCountdownTicks = 80 + RANDOM.nextInt(81); // 4-8 seconds
        Entity cam = client.getCameraEntity() != null ? client.getCameraEntity() : client.player;
        if (cam == null || client.world == null) {
            return;
        }
        double angle = RANDOM.nextDouble() * Math.PI * 2.0;
        double dist = 4.0 + RANDOM.nextDouble() * 6.0;
        double sx = cam.getX() + Math.cos(angle) * dist;
        double sy = cam.getY() + (RANDOM.nextDouble() - 0.5) * 2.0;
        double sz = cam.getZ() + Math.sin(angle) * dist;
        SoundEvent sound = HALLUCINATION_SOUNDS[RANDOM.nextInt(HALLUCINATION_SOUNDS.length)];
        client.world.playSound(sx, sy, sz, sound, SoundCategory.HOSTILE, 0.75f, 0.85f + RANDOM.nextFloat() * 0.25f, false);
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
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeFloat(forward);
        buf.writeFloat(strafe);
        buf.writeBoolean(jump);
        buf.writeBoolean(sneak);
        buf.writeFloat(yaw);
        buf.writeFloat(pitch);
        buf.writeBoolean(abilityHeld);
        buf.writeBoolean(attackPressed);
        ClientPlayNetworking.send(ModNetworking.CONTROL_INPUT_C2S, buf);
    }
}
