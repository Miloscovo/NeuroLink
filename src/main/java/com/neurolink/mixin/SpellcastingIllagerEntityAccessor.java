package com.neurolink.mixin;

import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.mob.SpellcastingIllagerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes SpellcastingIllagerEntity spell tracker and timer for Evoker fang casting poses.
 */
@Mixin(SpellcastingIllagerEntity.class)
public interface SpellcastingIllagerEntityAccessor {
    @Accessor("SPELL")
    static TrackedData<Byte> neurolink$getSpellData() {
        throw new AssertionError();
    }

    @Accessor("spellTicks")
    int neurolink$getSpellTicks();

    @Accessor("spellTicks")
    void neurolink$setSpellTicks(int spellTicks);
}
