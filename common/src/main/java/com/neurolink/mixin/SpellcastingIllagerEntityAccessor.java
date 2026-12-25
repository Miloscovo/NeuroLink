package com.neurolink.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.monster.SpellcasterIllager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes SpellcastingIllagerEntity spell tracker and timer for Evoker fang casting poses.
 */
@Mixin(SpellcasterIllager.class)
public interface SpellcastingIllagerEntityAccessor {
    @Accessor("DATA_SPELL_CASTING_ID")
    static EntityDataAccessor<Byte> neurolink$getSpellData() {
        throw new AssertionError();
    }

    @Accessor("spellCastingTickCount")
    int neurolink$getSpellTicks();

    @Accessor("spellCastingTickCount")
    void neurolink$setSpellTicks(int spellTicks);
}
