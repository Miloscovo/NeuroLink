package com.neurolink.logic.aibuild;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

/** Per-save UTC daily logical calls, including AI reviews. Network retries are accounted separately by the HTTP client. */
final class DesignUsage extends PersistentState {
    private NbtCompound counts=new NbtCompound();
    private long day;

    static DesignUsage get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(nbt->{
            DesignUsage state=new DesignUsage();
            state.day=nbt.getLong("day");
            state.counts=nbt.getCompound("counts");
            return state;
        },DesignUsage::new,"neurolink_design_usage");
    }

    synchronized boolean take(UUID player,int limit) {
        long today=LocalDate.now(ZoneOffset.UTC).toEpochDay();
        if (today!=day) {
            counts=new NbtCompound();
            day=today;
        }
        String key=player.toString();
        int n=counts.getInt(key);
        if (limit>0 && n>=limit) return false;
        counts.putInt(key,n+1);
        return true;
    }

    @Override public synchronized NbtCompound writeNbt(NbtCompound nbt) {
        nbt.putLong("day",day);
        nbt.put("counts",counts.copy());
        return nbt;
    }
}
