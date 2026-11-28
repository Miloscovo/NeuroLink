package com.neurolink.client.hud;

import com.neurolink.client.ClientOperationHandler;
import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientTelekinesisHandler;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.BoundMobEntry;
import com.neurolink.logic.MobControlExecutor;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.NeuralEnergyRules;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/**
 * Renders the 2D HUD overlay via Fabric HudRenderCallback:
 * - Equipped Neural Interface status badge
 * - Vital Scan Chip crosshair readout (24 blocks, unobstructed)
 * - Projection cockpit (mob HP, overload bar, mob ability status, >=75% cyan pulse vignette, body attack alert)
 */
public final class NeuralHudOverlay {
    private static final double VITAL_SCAN_RANGE = 24.0;

    private NeuralHudOverlay() {
    }

    public static void render(DrawContext context, float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null || client.options.hudHidden) {
            return;
        }

        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(client.player);
        ItemStack equipped = comp.getEquippedInterface();
        int width = client.getWindow().getScaledWidth();
        int height = client.getWindow().getScaledHeight();
        TextRenderer tr = client.textRenderer;

        if (!ClientProjectionState.isProjecting()) {
            int nextY = 8;
            if (!equipped.isEmpty() && equipped.getItem() instanceof NeuralInterfaceItem iface) {
                nextY = renderCompactBadge(context, tr, comp, equipped, iface) + 4;
            }
            renderActiveToolStatus(context, client, tr, comp, nextY);
            if (ClientOperationHandler.getOperationOverload() >= 75.0f) {
                renderOverloadVignette(context, width, height);
            }
        } else {
            renderProjectionCockpit(context, client, tr, width, height);
        }

        if (!equipped.isEmpty() && NeuralInterfaceItem.hasChip(equipped, NeuralChipType.VITAL_SCAN)) {
            renderVitalScan(context, client, tr, width, height, tickDelta);
        }

        if (!ClientProjectionState.isProjecting()) {
            renderTelekineticTarget(context, tr, width, height);
            renderTelekineticBlockTarget(context, tr, comp, width, height);
        }
    }

    private static int renderCompactBadge(
            DrawContext context,
            TextRenderer tr,
            PlayerNeuralComponent comp,
            ItemStack equipped,
            NeuralInterfaceItem iface
    ) {
        int used = NeuralInterfaceItem.getUsedBandwidth(equipped);
        Text badge = Text.translatable("hud.neurolink.interface_badge",
                equipped.getName(), used, iface.getMaxBandwidth());

        int energy = NeuralInterfaceItem.getEnergy(equipped);
        int maxEnergy = iface.getMaxEnergy();
        int energyColor = resolveHudEnergyColor(energy, maxEnergy);
        Text energyLine = Text.translatable("hud.neurolink.energy", energy, maxEnergy);

        BoundMobEntry selected = comp.getSelectedBoundMob();
        Text targetLine = (iface.supportsProjection() && selected != null)
                ? Text.translatable("hud.neurolink.active_target", selected.getDisplayName())
                : null;
        int cd = comp.getProjectionCooldownTicks();
        Text cdLine = cd > 0 ? Text.translatable("message.neurolink.proj_on_cooldown", Math.max(1, (cd + 19) / 20)) : null;

        int boxWidth = Math.max(96, Math.max(
                Math.max(tr.getWidth(badge), tr.getWidth(energyLine)),
                Math.max(targetLine != null ? tr.getWidth(targetLine) : 0, cdLine != null ? tr.getWidth(cdLine) : 0)) + 12);
        int extraLines = (targetLine != null ? 1 : 0) + (cdLine != null ? 1 : 0);
        int boxHeight = 33 + extraLines * 11;

        context.fill(8, 8, 8 + boxWidth, 8 + boxHeight, 0xAA0C151B);
        context.fill(8, 8, 10, 8 + boxHeight, iface.supportsProjection() ? 0xFF28C2B8 : 0xFF9C5CD1);

        int y = 12;
        context.drawText(tr, badge, 14, y, 0xFFDCF6F7, false);
        y += 11;
        context.drawText(tr, energyLine, 14, y, energyColor, false);
        y += 10;
        int barW = boxWidth - 14;
        context.fill(14, y, 14 + barW, y + 3, 0xFF1A2830);
        int fillW = Math.round(barW * NeuralEnergyRules.computeEnergyRatio(energy, maxEnergy));
        context.fill(14, y, 14 + fillW, y + 3, energyColor);
        y += 5;

        if (targetLine != null) {
            context.drawText(tr, targetLine, 14, y, 0xFF8BE8E5, false);
            y += 11;
        }
        if (cdLine != null) {
            context.drawText(tr, cdLine, 14, y, 0xFFFF7A7A, false);
        }
        return 8 + boxHeight;
    }

    private static void renderActiveToolStatus(
            DrawContext context,
            MinecraftClient client,
            TextRenderer tr,
            PlayerNeuralComponent comp,
            int y
    ) {
        if (!comp.hasActiveTool() || client.player == null) {
            return;
        }
        ItemStack toolStack = comp.getActiveToolStack();
        if (toolStack.isEmpty()) {
            return;
        }
        String durabilityStr = toolStack.isDamageable()
                ? String.valueOf(Math.max(0, toolStack.getMaxDamage() - toolStack.getDamage()))
                : "∞";

        TelekineticToolEntity liveTool = ClientOperationHandler.findClientToolEntity(client, comp);
        int dist = liveTool != null ? (int) Math.round(client.player.getEyePos().distanceTo(liveTool.getPos())) : 0;

        float ol = ClientOperationHandler.getOperationOverload();
        Text line = ol > 0.5f
                ? Text.translatable("hud.neurolink.operation_status_overload", toolStack.getName(), durabilityStr, dist, Math.round(ol))
                : Text.translatable("hud.neurolink.operation_status", toolStack.getName(), durabilityStr, dist);

        int bw = tr.getWidth(line) + 12;
        context.fill(8, y, 8 + bw, y + 16, 0xAA0C151B);
        context.fill(8, y, 10, y + 16, ol >= 75.0f ? 0xFFFF5555 : 0xFFE39A54);
        context.drawText(tr, line, 14, y + 4, 0xFFF4E6D0, false);
    }

    private static void renderOverloadVignette(DrawContext context, int width, int height) {
        double time = System.currentTimeMillis() / 220.0;
        float pulse = (float) (0.5 + 0.5 * Math.sin(time));
        int alpha = MathHelper.clamp((int) ((0.22f + 0.25f * pulse) * 255), 35, 130);
        int color = (alpha << 24) | 0x0C5B63;
        int border = 26;
        context.fill(0, 0, width, border, color);
        context.fill(0, height - border, width, height, color);
        context.fill(0, border, border, height - border, color);
        context.fill(width - border, border, width, height - border, color);
    }

    private static void renderProjectionCockpit(
            DrawContext context,
            MinecraftClient client,
            TextRenderer tr,
            int width,
            int height
    ) {
        float overload = ClientProjectionState.getOverload();

        // >= 75% overload pulsing deep-cyan neural vignette
        if (overload >= 75.0f) {
            renderOverloadVignette(context, width, height);
        }

        // Body under attack red flash & warning banner
        if (ClientProjectionState.getBodyAttackAlertTicks() > 0) {
            int flashAlpha = (ClientProjectionState.getBodyAttackAlertTicks() % 10 < 5) ? 0x60 : 0x30;
            int redColor = (flashAlpha << 24) | 0xD91E1E;
            int border = 18;
            context.fill(0, 0, width, border, redColor);
            context.fill(0, height - border, width, height, redColor);
            context.fill(0, border, border, height - border, redColor);
            context.fill(width - border, border, width, height - border, redColor);

            Text alert = Text.translatable("hud.neurolink.body_attack_warning");
            int aw = tr.getWidth(alert);
            context.fill(width / 2 - aw / 2 - 6, 36, width / 2 + aw / 2 + 6, 50, 0xCC4A0A0A);
            context.drawText(tr, alert, width / 2 - aw / 2, 39, 0xFFFF5555, true);
        }

        // Top cockpit status panel: Mob HP, Overload Bar, Mob Ability Readout, and Interface Battery
        Entity possessed = client.world.getEntityById(ClientProjectionState.getPossessedEntityId());
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(client.player);
        ItemStack equipped = comp.getEquippedInterface();
        int panelW = 190;
        int panelH = 58;
        int px = width / 2 - panelW / 2;
        int py = 8;

        context.fill(px, py, px + panelW, py + panelH, 0xBB0B141A);
        context.fill(px, py, px + panelW, py + 1, 0xFF28B5B5);
        context.fill(px, py + panelH - 1, px + panelW, py + panelH, 0xFF28B5B5);

        if (possessed instanceof LivingEntity mob) {
            String hpStr = String.format("%.1f/%.1f", mob.getHealth(), mob.getMaxHealth());
            Text title = Text.literal(mob.getDisplayName().getString() + "  [" + hpStr + " HP]");
            context.drawText(tr, title, px + 6, py + 5, 0xFFD9F7F8, false);
        }

        // Overload progress bar
        int barX = px + 6;
        int barY = py + 17;
        int barW = panelW - 12;
        context.fill(barX, barY, barX + barW, barY + 6, 0xFF1A2830);
        int fillW = MathHelper.clamp((int) ((overload / 100.0f) * barW), 0, barW);
        int barColor = overload >= 75.0f ? 0xFFFF4D4D : (overload >= 50.0f ? 0xFFF5B041 : 0xFF2CE6D8);
        context.fill(barX, barY, barX + fillW, barY + 6, barColor);
        Text olText = Text.translatable("hud.neurolink.overload", Math.round(overload));
        context.drawText(tr, olText, px + 6, py + 26, 0xFFB0DCE0, false);

        // Mob-specific ability indicator
        if (possessed instanceof CreeperEntity) {
            int pct = Math.round((ClientProjectionState.getCreeperChargeTicks() / (float) MobControlExecutor.CREEPER_CHARGE_MAX_TICKS) * 100.0f);
            Text fuse = Text.translatable("hud.neurolink.creeper_fuse", pct);
            context.drawText(tr, fuse, px + panelW - tr.getWidth(fuse) - 6, py + 26, pct > 0 ? 0xFFFF6666 : 0xFF8FB5BA, false);
        } else if (possessed instanceof IronGolemEntity) {
            int cd = ClientProjectionState.getGolemCooldownTicks();
            Text slam = cd <= 0
                    ? Text.translatable("hud.neurolink.golem_ready")
                    : Text.translatable("hud.neurolink.golem_cooldown", String.format("%.1f", cd / 20.0f));
            context.drawText(tr, slam, px + panelW - tr.getWidth(slam) - 6, py + 26, cd <= 0 ? 0xFF70F5A0 : 0xFFE5B567, false);
        } else if (possessed instanceof AllayEntity) {
            Text hint = Text.translatable("hud.neurolink.allay_hint");
            context.drawText(tr, hint, px + panelW - tr.getWidth(hint) - 6, py + 26, 0xFF7CE8FF, false);
        }

        if (!equipped.isEmpty() && equipped.getItem() instanceof NeuralInterfaceItem iface) {
            int energy = NeuralInterfaceItem.getEnergy(equipped);
            int maxEnergy = iface.getMaxEnergy();
            int energyColor = resolveHudEnergyColor(energy, maxEnergy);
            context.fill(barX, py + 38, barX + barW, py + 41, 0xFF1A2830);
            int eFillW = Math.round(barW * NeuralEnergyRules.computeEnergyRatio(energy, maxEnergy));
            context.fill(barX, py + 38, barX + eFillW, py + 41, energyColor);
            Text eText = Text.translatable("hud.neurolink.energy", energy, maxEnergy);
            context.drawText(tr, eText, px + 6, py + 44, energyColor, false);
        }
    }

    private static int resolveHudEnergyColor(int energy, int maxEnergy) {
        float ratio = NeuralEnergyRules.computeEnergyRatio(energy, maxEnergy);
        if (ratio < NeuralEnergyRules.CRITICAL_ENERGY_RATIO && (System.currentTimeMillis() / 250) % 2 == 0) {
            return 0xFFFF8C8C;
        }
        return NeuralEnergyRules.computeEnergyColorArgb(energy, maxEnergy);
    }

    private static void renderVitalScan(
            DrawContext context,
            MinecraftClient client,
            TextRenderer tr,
            int width,
            int height,
            float tickDelta
    ) {
        Entity cam = client.getCameraEntity() != null ? client.getCameraEntity() : client.player;
        if (cam == null || client.world == null) {
            return;
        }
        Vec3d start = cam.getCameraPosVec(tickDelta);
        Vec3d look = cam.getRotationVec(tickDelta);
        Vec3d end = start.add(look.multiply(VITAL_SCAN_RANGE));

        BlockHitResult blockHit = client.world.raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, cam
        ));
        double maxDistSq = VITAL_SCAN_RANGE * VITAL_SCAN_RANGE;
        if (blockHit.getType() != HitResult.Type.MISS) {
            maxDistSq = blockHit.getPos().squaredDistanceTo(start);
        }

        Vec3d clampedEnd = start.add(look.multiply(Math.sqrt(maxDistSq)));
        Box box = cam.getBoundingBox().stretch(look.multiply(VITAL_SCAN_RANGE)).expand(1.0);
        EntityHitResult entityHit = ProjectileUtil.raycast(
                cam,
                start,
                clampedEnd,
                box,
                e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e != cam && e != client.player && !(e instanceof NeuralBodyEntity),
                maxDistSq
        );

        if (entityHit == null || !(entityHit.getEntity() instanceof LivingEntity target)) {
            return;
        }

        int rx = width / 2 + 12;
        int ry = height / 2 - 14;
        Text name = target.getDisplayName();
        Text hpText = Text.translatable("hud.neurolink.vital_scan_hp",
                String.format("%.1f", target.getHealth()), String.format("%.1f", target.getMaxHealth()));
        Text armorText = Text.translatable("hud.neurolink.vital_scan_armor", target.getArmor());

        int bw = Math.max(tr.getWidth(name), Math.max(tr.getWidth(hpText), tr.getWidth(armorText))) + 10;
        context.fill(rx, ry, rx + bw, ry + 36, 0xBC0B161C);
        context.fill(rx, ry, rx + 2, ry + 36, 0xFF34E2D8);
        context.drawText(tr, name, rx + 6, ry + 4, 0xFFE6FCFC, false);
        context.drawText(tr, hpText, rx + 6, ry + 15, 0xFF77F2AA, false);
        context.drawText(tr, armorText, rx + 6, ry + 25, 0xFF9AC2E8, false);
    }

    private static void renderTelekineticTarget(
            DrawContext context,
            TextRenderer tr,
            int width,
            int height
    ) {
        ItemEntity aimed = ClientTelekinesisHandler.getAimedItemEntity();
        if (aimed == null) {
            return;
        }
        ItemStack stack = aimed.getStack();
        if (stack.isEmpty()) {
            return;
        }
        Text prompt = Text.translatable("hud.neurolink.telekinetic_target", stack.getName(), stack.getCount());
        int rx = width / 2 + 12;
        int ry = height / 2 + 10;
        int bw = tr.getWidth(prompt) + 10;
        context.fill(rx, ry, rx + bw, ry + 14, 0xBC0B161C);
        context.fill(rx, ry, rx + 2, ry + 14, 0xFF38D6C6);
        context.drawText(tr, prompt, rx + 6, ry + 3, 0xFFD9FFFF, false);
    }

    private static void renderTelekineticBlockTarget(
            DrawContext context,
            TextRenderer tr,
            PlayerNeuralComponent comp,
            int width,
            int height
    ) {
        if (ClientTelekinesisHandler.getAimedItemEntity() != null || !comp.hasActiveTool()) {
            return;
        }
        var state = ClientOperationHandler.getAimedBlockState();
        if (state == null) {
            return;
        }
        boolean optimal = ClientOperationHandler.isAimedBlockOptimal();
        Text prompt = Text.translatable("hud.neurolink.operation_target_retarget", state.getBlock().getName());
        int rx = width / 2 + 12;
        int ry = height / 2 + 10;
        int bw = tr.getWidth(prompt) + 10;
        int accent = optimal ? 0xFF38D6C6 : 0xFFF5B041;
        int textColor = optimal ? 0xFFD9FFFF : 0xFFFFE1A8;
        context.fill(rx, ry, rx + bw, ry + 14, 0xBC0B161C);
        context.fill(rx, ry, rx + 2, ry + 14, accent);
        context.drawText(tr, prompt, rx + 6, ry + 3, textColor, false);
    }
}
