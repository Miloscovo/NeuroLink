package com.neurolink.logic;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.UUID;

/**
 * Metadata record for a neural-probe-bound mob, preserved across chunk unloads.
 */
public final class BoundMobEntry {
    private final UUID mobUuid;
    private final Identifier entityTypeId;
    private String displayName;
    private Identifier dimensionId;
    private BlockPos lastKnownPos;

    public BoundMobEntry(UUID mobUuid, Identifier entityTypeId, String displayName, Identifier dimensionId, BlockPos lastKnownPos) {
        this.mobUuid = mobUuid;
        this.entityTypeId = entityTypeId;
        this.displayName = displayName;
        this.dimensionId = dimensionId;
        this.lastKnownPos = lastKnownPos.toImmutable();
    }

    public UUID getMobUuid() {
        return mobUuid;
    }

    public Identifier getEntityTypeId() {
        return entityTypeId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public Identifier getDimensionId() {
        return dimensionId;
    }

    public void setDimensionId(Identifier dimensionId) {
        this.dimensionId = dimensionId;
    }

    public BlockPos getLastKnownPos() {
        return lastKnownPos;
    }

    public void setLastKnownPos(BlockPos lastKnownPos) {
        this.lastKnownPos = lastKnownPos.toImmutable();
    }

    public NbtCompound toNbt() {
        NbtCompound nbt = new NbtCompound();
        nbt.putUuid("MobUuid", mobUuid);
        nbt.putString("EntityType", entityTypeId.toString());
        nbt.putString("DisplayName", displayName);
        nbt.putString("Dimension", dimensionId.toString());
        nbt.putLong("LastPos", lastKnownPos.asLong());
        return nbt;
    }

    public static BoundMobEntry fromNbt(NbtCompound nbt) {
        UUID uuid = nbt.getUuid("MobUuid");
        Identifier typeId = Identifier.tryParse(nbt.getString("EntityType"));
        if (typeId == null) {
            typeId = new Identifier("minecraft", "pig");
        }
        String name = nbt.getString("DisplayName");
        Identifier dimId = Identifier.tryParse(nbt.getString("Dimension"));
        if (dimId == null) {
            dimId = new Identifier("minecraft", "overworld");
        }
        BlockPos pos = BlockPos.fromLong(nbt.getLong("LastPos"));
        return new BoundMobEntry(uuid, typeId, name, dimId, pos);
    }
}
