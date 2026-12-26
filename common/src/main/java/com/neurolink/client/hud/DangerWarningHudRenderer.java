package com.neurolink.client.hud;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.neurolink.client.ClientDangerScanState;
import com.neurolink.client.ClientDangerScanState.ScanStatus;
import com.neurolink.client.ClientProjectionState;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.DangerWarningRules;
import com.neurolink.logic.DangerWarningRules.AggregatedArc;
import com.neurolink.logic.DangerWarningRules.DirectionalThreat;
import com.neurolink.logic.DangerWarningRules.EnvironmentalHazard;
import com.neurolink.logic.DangerWarningRules.SoundCueResult;
import com.neurolink.logic.DangerWarningRules.ThreatKind;
import com.neurolink.logic.DangerWarningRules.ThreatLevel;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.registry.ModSounds;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinArmPose;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.ThrownExperienceBottle;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Passive client-only AR radar & environmental hazard indicator for the T1 Danger Warning Chip.
 * Draws compact directional threat arcs (26–32px) around the crosshair, a minimal bottom pill
 * for lava/cliff drops, and a rate-limited sculk pulse cue on rising-edge critical alerts.
 */
public final class DangerWarningHudRenderer {
    private static final long SCAN_INTERVAL_MS = 50L;
    private static final float ARC_RADIUS = 29.0f;
    private static final float WARNING_HALF_SPAN_DEG = 14.0f;
    private static final float CRITICAL_HALF_SPAN_DEG = 17.0f;
    private static final float ENV_TEXT_SCALE = 0.78f;
    private static final int ENV_OFFSET_Y = 48;
    private static final int SCAN_STATUS_OFFSET_Y_BELOW_ENV = 64;
    private static final int COLOR_BACKING = 0x99071218;
    private static final float ALERT_SOUND_PITCH = 1.35f;
    private static final float ALERT_SOUND_VOLUME = 0.28f;

    private record CachedWorldThreat(double x, double z, ThreatLevel level, double distance, ThreatKind kind) {
    }

    private static long lastScanMs = 0L;
    private static List<CachedWorldThreat> cachedThreats = List.of();
    private static EnvironmentalHazard cachedHazard = EnvironmentalHazard.NONE;
    private static boolean wasCriticalActive = false;
    private static long lastSoundMs = 0L;

    private DangerWarningHudRenderer() {
    }

    public static void reset() {
        lastScanMs = 0L;
        cachedThreats = List.of();
        cachedHazard = EnvironmentalHazard.NONE;
        wasCriticalActive = false;
        lastSoundMs = 0L;
    }

    public static void render(
            GuiGraphics context,
            Minecraft client,
            Font tr,
            ItemStack equipped,
            int width,
            int height
    ) {
        if (client == null || client.player == null || client.level == null || client.options.renderDebug) {
            reset();
            return;
        }
        boolean hasInterface = equipped != null && !equipped.isEmpty() && equipped.getItem() instanceof NeuralInterfaceItem;
        boolean hasChip = hasInterface && NeuralInterfaceItem.hasChip(equipped, NeuralChipType.DANGER_WARNING);
        int energy = hasInterface ? NeuralInterfaceItem.getEnergy(equipped) : 0;
        boolean active = DangerWarningRules.isActive(
                hasInterface,
                hasChip,
                energy,
                client.player.isSpectator(),
                ClientProjectionState.isProjecting()
        );
        long now = System.currentTimeMillis();
        int cx = width / 2;
        int cy = height / 2;
        boolean canShowScanStatus = hasInterface && hasChip && !client.player.isSpectator() && !ClientProjectionState.isProjecting();
        if (!active) {
            reset();
            if (canShowScanStatus) {
                renderScanStatusPill(context, tr, cx, cy, width, height, ENV_OFFSET_Y, now);
            }
            return;
        }

        if (lastScanMs == 0L || (now - lastScanMs) >= SCAN_INTERVAL_MS) {
            lastScanMs = now;
            scanWorld(client.level, client.player);
        }

        float playerYaw = client.player.getYRot();
        double playerX = client.player.getX();
        double playerZ = client.player.getZ();

        List<DirectionalThreat> directional = new ArrayList<>(cachedThreats.size());
        for (CachedWorldThreat t : cachedThreats) {
            double relAngle = DangerWarningRules.computeRelativeAngleDeg(playerX, playerZ, playerYaw, t.x(), t.z());
            directional.add(new DirectionalThreat(relAngle, t.level(), t.distance(), t.kind()));
        }

        List<AggregatedArc> arcs = DangerWarningRules.aggregateThreats(directional);
        boolean anyCritical = cachedHazard.isCritical();
        if (!anyCritical) {
            for (AggregatedArc arc : arcs) {
                if (arc.level() == ThreatLevel.CRITICAL) {
                    anyCritical = true;
                    break;
                }
            }
        }

        SoundCueResult soundCue = DangerWarningRules.evaluateSoundCue(anyCritical, wasCriticalActive, now, lastSoundMs);
        wasCriticalActive = soundCue.nextCriticalActive();
        lastSoundMs = soundCue.nextLastSoundMs();
        if (soundCue.playSound() && client.getSoundManager() != null) {
            client.getSoundManager().play(SimpleSoundInstance.forUI(
                    ModSounds.DANGER_WARNING.get(), ALERT_SOUND_PITCH, ALERT_SOUND_VOLUME
            ));
        }

        for (AggregatedArc arc : arcs) {
            drawThreatArc(context, cx, cy, arc, now);
        }

        if (cachedHazard != EnvironmentalHazard.NONE) {
            renderEnvironmentalPill(context, tr, cx, cy, width, height, cachedHazard, now);
            renderScanStatusPill(context, tr, cx, cy, width, height, SCAN_STATUS_OFFSET_Y_BELOW_ENV, now);
        } else {
            renderScanStatusPill(context, tr, cx, cy, width, height, ENV_OFFSET_Y, now);
        }
    }

    private static void scanWorld(ClientLevel world, Player player) {
        List<CachedWorldThreat> nextThreats = new ArrayList<>(8);
        double px = player.getX();
        double py = player.getY();
        double pz = player.getZ();
        double targetCenterY = py + player.getBbHeight() * 0.5;
        Vec3 eyePos = player.getEyePosition();
        float playerYaw = player.getYRot();
        UUID playerUuid = player.getUUID();

        double maxRadius = Math.max(DangerWarningRules.HOSTILE_SCAN_RADIUS, DangerWarningRules.PROJECTILE_SCAN_RADIUS);
        AABB scanBox = player.getBoundingBox().inflate(maxRadius);

        List<Entity> candidates = world.getEntities(player, scanBox,
                e -> e.isAlive() && (e instanceof Mob || e instanceof Projectile));

        for (Entity entity : candidates) {
            if (entity instanceof Projectile proj) {
                if (isIgnoredUtilityProjectile(proj)) {
                    continue;
                }
                if (proj.onGround()) {
                    continue;
                }
                Entity owner = proj.getOwner();
                boolean ownedByPlayer = owner != null && playerUuid.equals(owner.getUUID());
                Vec3 vel = proj.getDeltaMovement();
                if (!DangerWarningRules.isIncomingProjectile(
                        proj.getX(), proj.getY(), proj.getZ(),
                        vel.x, vel.y, vel.z,
                        px, targetCenterY, pz,
                        ownedByPlayer
                )) {
                    continue;
                }
                double dist = Math.sqrt(proj.distanceToSqr(px, targetCenterY, pz));
                nextThreats.add(new CachedWorldThreat(proj.getX(), proj.getZ(), ThreatLevel.CRITICAL, dist, ThreatKind.PROJECTILE));
            } else if (entity instanceof Mob mob) {
                if (!isPotentiallyHostile(mob)) {
                    continue;
                }
                double dist = Math.sqrt(mob.distanceToSqr(player));
                if (dist > DangerWarningRules.HOSTILE_SCAN_RADIUS) {
                    continue;
                }
                boolean isWarden = mob instanceof Warden;
                boolean isCreeper = mob instanceof Creeper;
                boolean creeperPrimed = isCreeper && isCreeperPrimed((Creeper) mob);
                boolean rangedCharging = isRangedChargingAtPlayer(mob, px, pz);
                double relAngle = DangerWarningRules.computeRelativeAngleDeg(px, pz, playerYaw, mob.getX(), mob.getZ());

                boolean needLos = !isWarden
                        && !(isCreeper && creeperPrimed && dist <= DangerWarningRules.CREEPER_PRIMED_CRITICAL_DIST)
                        && dist > DangerWarningRules.WALL_OCCLUSION_IGNORE_DIST;
                boolean losClear = !needLos || hasLineOfSight(world, player, eyePos, mob);

                ThreatLevel level = DangerWarningRules.classifyMobThreat(
                        isWarden, isCreeper, creeperPrimed, rangedCharging, dist, relAngle, losClear
                );
                if (level != null) {
                    nextThreats.add(new CachedWorldThreat(mob.getX(), mob.getZ(), level, dist, ThreatKind.HOSTILE));
                }
            }
        }

        cachedThreats = nextThreats;
        cachedHazard = scanEnvironmentalHazard(world, player);
    }

    private static boolean isPotentiallyHostile(Mob mob) {
        if (mob instanceof Enemy) {
            return true;
        }
        if (mob instanceof EnderMan enderman && enderman.isCreepy()) {
            return true;
        }
        return mob instanceof NeutralMob angerable && angerable.isAngry();
    }

    private static boolean isCreeperPrimed(Creeper creeper) {
        return creeper.isIgnited() || creeper.getSwellDir() > 0;
    }

    private static boolean isRangedChargingAtPlayer(Mob mob, double playerX, double playerZ) {
        boolean charging = mob.isUsingItem()
                || (mob instanceof Ghast ghast && ghast.isCharging())
                || (mob instanceof Blaze blaze && blaze.isOnFire())
                || (mob instanceof Pillager pillager && pillager.isChargingCrossbow())
                || (mob instanceof Piglin piglin && piglin.getArmPose() == PiglinArmPose.CROSSBOW_CHARGE);
        if (!charging) {
            return false;
        }
        return DangerWarningRules.isMobFacingPlayer(
                mob.getX(), mob.getZ(), mob.getYHeadRot(), playerX, playerZ, DangerWarningRules.RANGED_AIM_MAX_ANGLE_DEG
        );
    }

    private static boolean isIgnoredUtilityProjectile(Projectile proj) {
        return proj instanceof FishingHook
                || proj instanceof ThrownEnderpearl
                || proj instanceof ThrownExperienceBottle
                || proj instanceof FireworkRocketEntity;
    }

    private static boolean hasLineOfSight(ClientLevel world, Player player, Vec3 eyePos, LivingEntity mob) {
        HitResult hit = world.clip(new ClipContext(
                eyePos,
                mob.getEyePosition(),
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                player
        ));
        return hit.getType() == HitResult.Type.MISS;
    }

    private static EnvironmentalHazard scanEnvironmentalHazard(ClientLevel world, Player player) {
        boolean isFlying = player.getAbilities().flying || player.isFallFlying();
        boolean isSneaking = player.isShiftKeyDown();
        boolean hasFireRes = player.hasEffect(MobEffects.FIRE_RESISTANCE);
        boolean hasSlowFall = player.hasEffect(MobEffects.SLOW_FALLING);
        if (!DangerWarningRules.shouldCheckEnvironmentalHazards(isFlying, isSneaking)) {
            return EnvironmentalHazard.NONE;
        }

        Vec3 vel = player.getDeltaMovement();
        double[] dir = DangerWarningRules.resolveHazardCheckDirection(vel.x, vel.z, player.getYRot());
        int baseY = Mth.floor(player.getY());
        int prevX = Integer.MIN_VALUE;
        int prevZ = Integer.MIN_VALUE;
        boolean lavaAhead = false;
        int maxDropDepth = 0;

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int step = DangerWarningRules.HAZARD_LOOKAHEAD_MIN_BLOCKS;
             step <= DangerWarningRules.HAZARD_LOOKAHEAD_MAX_BLOCKS; step++) {
            int bx = Mth.floor(player.getX() + dir[0] * step);
            int bz = Mth.floor(player.getZ() + dir[1] * step);
            if (bx == prevX && bz == prevZ) {
                continue;
            }
            prevX = bx;
            prevZ = bz;
            if (!world.hasChunk(bx >> 4, bz >> 4)) {
                continue;
            }

            if (!lavaAhead) {
                for (int dy = 0; dy <= 2; dy++) {
                    pos.set(bx, baseY - dy, bz);
                    if (world.getFluidState(pos).is(FluidTags.LAVA)) {
                        lavaAhead = true;
                        break;
                    }
                }
            }

            int depth = 0;
            for (int dy = 1; dy <= DangerWarningRules.CLIFF_DROP_MIN_DEPTH; dy++) {
                pos.set(bx, baseY - dy, bz);
                if (pos.getY() < world.getMinBuildHeight()) {
                    depth = DangerWarningRules.CLIFF_DROP_MIN_DEPTH;
                    break;
                }
                if (world.getFluidState(pos).is(FluidTags.WATER)) {
                    break;
                }
                if (world.getBlockState(pos).getCollisionShape(world, pos).isEmpty()) {
                    depth++;
                } else {
                    break;
                }
            }
            if (depth > maxDropDepth) {
                maxDropDepth = depth;
            }
        }

        return DangerWarningRules.classifyEnvironmentalHazard(
                isFlying, isSneaking, hasFireRes, hasSlowFall, lavaAhead, maxDropDepth
        );
    }

    private static void drawThreatArc(GuiGraphics context, int cx, int cy, AggregatedArc arc, long now) {
        boolean critical = arc.level() == ThreatLevel.CRITICAL;
        float alpha = critical
                ? 0.52f + 0.48f * (float) (0.5 + 0.5 * Math.sin(now / 70.0))
                : 0.38f + 0.36f * (float) (0.5 + 0.5 * Math.sin(now / 260.0));
        int baseColor = critical ? ArDrawHelper.COLOR_RED_ALERT : ArDrawHelper.COLOR_AMBER;
        int mainColor = ArDrawHelper.withAlpha(baseColor, alpha);
        int backingColor = ArDrawHelper.withAlpha(COLOR_BACKING, alpha * 0.85f);

        float halfSpan = critical ? CRITICAL_HALF_SPAN_DEG : WARNING_HALF_SPAN_DEG;
        float thickness = critical ? 2.6f : 2.0f;
        int segments = critical ? 10 : 8;

        drawArcRibbon(context, cx, cy, ARC_RADIUS, arc.relativeAngleDeg(), halfSpan, thickness + 1.4f, segments, backingColor);
        drawArcRibbon(context, cx, cy, ARC_RADIUS, arc.relativeAngleDeg(), halfSpan, thickness, segments, mainColor);

        if (critical) {
            double rad = Math.toRadians(arc.relativeAngleDeg());
            float ux = (float) Math.sin(rad);
            float uy = (float) -Math.cos(rad);
            float tx = -uy;
            float ty = ux;
            float tipR = ARC_RADIUS + 3.6f;
            float baseR = ARC_RADIUS + 1.0f;
            float halfW = 2.6f;
            drawTriangle(
                    context,
                    cx + ux * tipR, cy + uy * tipR,
                    cx + ux * baseR - tx * halfW, cy + uy * baseR - ty * halfW,
                    cx + ux * baseR + tx * halfW, cy + uy * baseR + ty * halfW,
                    mainColor
            );
        }
    }

    private static void drawArcRibbon(
            GuiGraphics context,
            float cx,
            float cy,
            float radius,
            double centerAngleDeg,
            float halfSpanDeg,
            float thickness,
            int segments,
            int color
    ) {
        int scaled = ArDrawHelper.hudColor(color);
        int a = (scaled >>> 24) & 0xFF;
        if (a <= 0 || segments <= 0) {
            return;
        }
        int r = (scaled >>> 16) & 0xFF;
        int g = (scaled >>> 8) & 0xFF;
        int b = scaled & 0xFF;
        float innerR = radius - thickness * 0.5f;
        float outerR = radius + thickness * 0.5f;

        Matrix4f matrix = context.pose().last().pose();
        VertexConsumer vc = context.bufferSource().getBuffer(RenderType.gui());
        for (int i = 0; i < segments; i++) {
            double a0 = Math.toRadians(centerAngleDeg - halfSpanDeg + (2.0 * halfSpanDeg * i) / segments);
            double a1 = Math.toRadians(centerAngleDeg - halfSpanDeg + (2.0 * halfSpanDeg * (i + 1)) / segments);
            float ux0 = (float) Math.sin(a0);
            float uy0 = (float) -Math.cos(a0);
            float ux1 = (float) Math.sin(a1);
            float uy1 = (float) -Math.cos(a1);

            vc.vertex(matrix, cx + ux0 * outerR, cy + uy0 * outerR, 0.0f).color(r, g, b, a).endVertex();
            vc.vertex(matrix, cx + ux0 * innerR, cy + uy0 * innerR, 0.0f).color(r, g, b, a).endVertex();
            vc.vertex(matrix, cx + ux1 * innerR, cy + uy1 * innerR, 0.0f).color(r, g, b, a).endVertex();
            vc.vertex(matrix, cx + ux1 * outerR, cy + uy1 * outerR, 0.0f).color(r, g, b, a).endVertex();
        }
        context.flush();
    }

    private static void drawTriangle(
            GuiGraphics context,
            float x0, float y0,
            float x1, float y1,
            float x2, float y2,
            int color
    ) {
        int scaled = ArDrawHelper.hudColor(color);
        int a = (scaled >>> 24) & 0xFF;
        if (a <= 0) {
            return;
        }
        int r = (scaled >>> 16) & 0xFF;
        int g = (scaled >>> 8) & 0xFF;
        int b = scaled & 0xFF;

        Matrix4f matrix = context.pose().last().pose();
        VertexConsumer vc = context.bufferSource().getBuffer(RenderType.gui());
        vc.vertex(matrix, x0, y0, 0.0f).color(r, g, b, a).endVertex();
        vc.vertex(matrix, x1, y1, 0.0f).color(r, g, b, a).endVertex();
        vc.vertex(matrix, x2, y2, 0.0f).color(r, g, b, a).endVertex();
        vc.vertex(matrix, x2, y2, 0.0f).color(r, g, b, a).endVertex();
        context.flush();
    }

    private static void renderEnvironmentalPill(
            GuiGraphics context,
            Font tr,
            int cx,
            int cy,
            int width,
            int height,
            EnvironmentalHazard hazard,
            long now
    ) {
        boolean critical = hazard.isCritical();
        float pulse = critical
                ? 0.62f + 0.38f * (float) (0.5 + 0.5 * Math.sin(now / 75.0))
                : 0.62f + 0.28f * (float) (0.5 + 0.5 * Math.sin(now / 260.0));
        int accent = critical ? ArDrawHelper.COLOR_RED_ALERT : ArDrawHelper.COLOR_AMBER;
        Component label = Component.translatable(critical ? "hud.neurolink.danger_lava" : "hud.neurolink.danger_cliff");

        int tw = Math.round(tr.width(label) * ENV_TEXT_SCALE);
        int panelW = Math.max(64, tw + 12);
        int panelH = 12;
        int panelX = Mth.clamp(cx - panelW / 2, 4, Math.max(4, width - panelW - 4));
        int panelY = Math.min(height - panelH - 4, cy + ENV_OFFSET_Y);

        int fillCol = ArDrawHelper.withAlpha(ArDrawHelper.COLOR_BG_DEEP, 0.72f * pulse);
        int borderCol = ArDrawHelper.withAlpha(accent, 0.90f * pulse);
        int textCol = ArDrawHelper.withAlpha(accent, Mth.clamp(pulse + 0.1f, 0.0f, 1.0f));

        ArDrawHelper.drawPixelChamferedPanel(context, panelX, panelY, panelW, panelH, 2, 2, 2, 2, fillCol, borderCol);
        ArDrawHelper.drawScaledText(context, tr, label, panelX + (panelW - tw) * 0.5f, panelY + 3.0f, ENV_TEXT_SCALE, textCol);
    }

    private static void renderScanStatusPill(
            GuiGraphics context,
            Font tr,
            int cx,
            int cy,
            int width,
            int height,
            int offsetY,
            long now
    ) {
        ScanStatus status = ClientDangerScanState.getStatusDisplay(now);
        if (status == null || status.alpha() <= 0.02f) {
            return;
        }
        int accent;
        Component label;
        float pulse = status.alpha();
        if (status.scanning()) {
            accent = ArDrawHelper.COLOR_CYAN;
            pulse = 0.72f + 0.28f * (float) (0.5 + 0.5 * Math.sin(now / 110.0));
            label = Component.translatable("hud.neurolink.danger_scan_scanning");
        } else if (status.detectedCount() > 0) {
            accent = ArDrawHelper.COLOR_RED_ALERT;
            label = Component.translatable("hud.neurolink.danger_scan_found", status.detectedCount());
        } else {
            accent = ArDrawHelper.COLOR_CYAN;
            label = Component.translatable("hud.neurolink.danger_scan_clear");
        }

        int tw = Math.round(tr.width(label) * ENV_TEXT_SCALE);
        int panelW = Math.max(64, tw + 12);
        int panelH = 12;
        int panelX = Mth.clamp(cx - panelW / 2, 4, Math.max(4, width - panelW - 4));
        int panelY = Math.min(height - panelH - 4, cy + offsetY);

        int fillCol = ArDrawHelper.withAlpha(ArDrawHelper.COLOR_BG_DEEP, 0.72f * pulse);
        int borderCol = ArDrawHelper.withAlpha(accent, 0.86f * pulse);
        int textCol = ArDrawHelper.withAlpha(accent, Mth.clamp(pulse + 0.08f, 0.0f, 1.0f));

        ArDrawHelper.drawPixelChamferedPanel(context, panelX, panelY, panelW, panelH, 2, 2, 2, 2, fillCol, borderCol);
        ArDrawHelper.drawScaledText(context, tr, label, panelX + (panelW - tw) * 0.5f, panelY + 3.0f, ENV_TEXT_SCALE, textCol);
    }
}
