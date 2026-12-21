package com.neurolink.mixin;

import com.mojang.serialization.Lifecycle;
import com.neurolink.logic.VirtualSpaceRules;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.Identifier;
import net.minecraft.world.dimension.DimensionOptions;
import net.minecraft.world.dimension.DimensionOptionsRegistryHolder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents NeuroLink's built-in Virtual Space dimension from marking saves with Mojang's
 * "Experimental Settings" warning prompt on world creation and load, while still keeping
 * experimental warnings active for customized vanilla dimensions or other experimental datapacks.
 */
@Mixin(DimensionOptionsRegistryHolder.class)
public abstract class DimensionOptionsRegistryHolderMixin {
    @Unique
    private static final ThreadLocal<Boolean> NEUROLINK$RELAX_BASE_LIFECYCLE = ThreadLocal.withInitial(() -> false);

    @Shadow
    @Final
    private Registry<DimensionOptions> dimensions;

    @Inject(method = "getLifecycle", at = @At("HEAD"), cancellable = true)
    private static void neurolink$markVirtualSpaceStable(
            RegistryKey<DimensionOptions> key,
            DimensionOptions options,
            CallbackInfoReturnable<Lifecycle> cir
    ) {
        if (key != null && VirtualSpaceRules.DIMENSION_ID.equals(key.getValue())) {
            cir.setReturnValue(Lifecycle.stable());
        }
    }

    @Inject(method = "toConfig", at = @At("HEAD"))
    private void neurolink$captureVirtualSpacePresence(
            Registry<DimensionOptions> existingRegistry,
            CallbackInfoReturnable<DimensionOptionsRegistryHolder.DimensionsConfig> cir
    ) {
        boolean hasVirtual = neurolink$hasDimension(existingRegistry, VirtualSpaceRules.DIMENSION_ID);
        boolean hasOverworld = neurolink$hasDimension(existingRegistry, VirtualSpaceRules.OVERWORLD_ID);
        boolean hasNether = neurolink$hasDimension(existingRegistry, VirtualSpaceRules.NETHER_ID);
        boolean hasEnd = neurolink$hasDimension(existingRegistry, VirtualSpaceRules.END_ID);
        NEUROLINK$RELAX_BASE_LIFECYCLE.set(
                VirtualSpaceRules.shouldRelaxBaseLifecycle(hasVirtual, hasOverworld, hasNether, hasEnd)
        );
    }

    @ModifyArg(
            method = "toConfig",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/registry/SimpleRegistry;<init>(Lnet/minecraft/registry/RegistryKey;Lcom/mojang/serialization/Lifecycle;)V"
            ),
            index = 1
    )
    private Lifecycle neurolink$relaxBaseLifecycleForVirtualSpace(Lifecycle original) {
        return Boolean.TRUE.equals(NEUROLINK$RELAX_BASE_LIFECYCLE.get()) ? Lifecycle.stable() : original;
    }

    @Inject(method = "toConfig", at = @At("RETURN"))
    private void neurolink$clearVirtualSpacePresence(
            Registry<DimensionOptions> existingRegistry,
            CallbackInfoReturnable<DimensionOptionsRegistryHolder.DimensionsConfig> cir
    ) {
        NEUROLINK$RELAX_BASE_LIFECYCLE.remove();
    }

    @Unique
    private boolean neurolink$hasDimension(Registry<DimensionOptions> existingRegistry, Identifier id) {
        return (existingRegistry != null && existingRegistry.containsId(id))
                || (this.dimensions != null && this.dimensions.containsId(id));
    }
}
