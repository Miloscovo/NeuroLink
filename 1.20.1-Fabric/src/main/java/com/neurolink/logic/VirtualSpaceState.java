package com.neurolink.logic;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Server-persisted Neural Network Space slot allocation and palette-compressed spatial imprints per player UUID.
 */
public class VirtualSpaceState extends PersistentState {
    private static final String STATE_KEY = "neurolink_neural_network_space";

    public record ImprintData(
            int version,
            String sourceDimension,
            int width,
            int height,
            int depth,
            int nonAirCount,
            List<BlockState> palette,
            byte[] encodedIndices
    ) {
        public int volume() {
            return width * height * depth;
        }
    }

    public record ActiveBuildData(
            int renderedVersion,
            int originX,
            int originY,
            int originZ,
            int width,
            int height,
            int depth,
            boolean currentlyPresent
    ) {
    }

    private int nextSlotIndex = 0;
    private final Map<UUID, Integer> playerSlots = new HashMap<>();
    private final Map<UUID, ImprintData> imprints = new HashMap<>();
    private final Map<UUID, ActiveBuildData> activeBuilds = new HashMap<>();

    public static final int PROJECT_COUNT=6;
    private record Project(UUID player,int index) {}
    private final Map<UUID,Integer> selected=new HashMap<>();
    private final Map<Project,Integer> parkedSlots=new HashMap<>();
    private final Map<Project,ActiveBuildData> parkedBuilds=new HashMap<>();

    public int project(UUID id) { return selected.getOrDefault(id,0); }

    /** The active slot retains the original save format. Inactive builds remain in their own chunks. */
    public synchronized int switchProject(UUID id,int index) {
        if (index<0 || index>=PROJECT_COUNT) throw new IllegalArgumentException("Unknown project");
        int old=getOrAllocateSlot(id);
        if (index==project(id)) return old;
        Project from=new Project(id,project(id)), to=new Project(id,index);
        Integer target=parkedSlots.remove(to);
        if (target==null && nextSlotIndex>=58000) throw new IllegalStateException("Virtual space full");
        int slot=target==null ? nextSlotIndex++ : target;
        parkedSlots.put(from,old);
        ActiveBuildData active=activeBuilds.remove(id);
        if (active!=null) parkedBuilds.put(from,active);
        ActiveBuildData next=parkedBuilds.remove(to);
        // A chip captured in another project must not replace a parked build on the next dive.
        int version=imprints.containsKey(id) ? imprints.get(id).version() : 0;
        if (next!=null) activeBuilds.put(id,new ActiveBuildData(version,next.originX(),next.originY(),
                next.originZ(),next.width(),next.height(),next.depth(),next.currentlyPresent()));
        else if (version!=0) activeBuilds.put(id,new ActiveBuildData(version,slot*VirtualSpaceRules.SLOT_SPACING,
                VirtualSpaceRules.SPAWN_Y,0,1,1,1,false));
        playerSlots.put(id,slot);
        selected.put(id,index);
        markDirty();
        return slot;
    }

    public VirtualSpaceState() {
    }

    public static VirtualSpaceState get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(
                VirtualSpaceState::readFromNbt,
                VirtualSpaceState::new,
                STATE_KEY
        );
    }

    public synchronized int getOrAllocateSlot(UUID playerUuid) {
        Integer existing = playerSlots.get(playerUuid);
        if (existing != null) {
            return existing;
        }
        int allocated = nextSlotIndex++;
        playerSlots.put(playerUuid, allocated);
        markDirty();
        return allocated;
    }

    public synchronized ImprintData getImprint(UUID playerUuid) {
        return imprints.get(playerUuid);
    }

    public synchronized ImprintData saveImprint(
            UUID playerUuid,
            String sourceDimension,
            int width,
            int height,
            int depth,
            int nonAirCount,
            List<BlockState> palette,
            byte[] encodedIndices
    ) {
        ImprintData prev = imprints.get(playerUuid);
        int nextVersion = prev != null ? prev.version() + 1 : 1;
        ImprintData data = new ImprintData(
                nextVersion,
                sourceDimension == null ? "" : sourceDimension,
                width,
                height,
                depth,
                nonAirCount,
                List.copyOf(palette),
                encodedIndices == null ? new byte[0] : encodedIndices.clone()
        );
        imprints.put(playerUuid, data);
        markDirty();
        return data;
    }

    public synchronized ActiveBuildData getActiveBuild(UUID playerUuid) {
        return activeBuilds.get(playerUuid);
    }

    public synchronized void setActiveBuild(UUID playerUuid, ActiveBuildData build) {
        if (build == null) {
            activeBuilds.remove(playerUuid);
        } else {
            activeBuilds.put(playerUuid, build);
        }
        markDirty();
    }

    public static VirtualSpaceState readFromNbt(NbtCompound nbt) {
        VirtualSpaceState state = new VirtualSpaceState();
        state.nextSlotIndex = Math.max(0, nbt.getInt("NextSlotIndex"));

        NbtList slotList = nbt.getList("PlayerSlots", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < slotList.size(); i++) {
            NbtCompound entry = slotList.getCompound(i);
            if (entry.containsUuid("Uuid")) {
                int slot = Math.max(0, entry.getInt("Slot"));
                UUID owner=entry.getUuid("Uuid");
                int index=entry.getInt("Project");
                if (index<0 || index>=PROJECT_COUNT) continue;
                if (entry.getBoolean("Parked")) state.parkedSlots.put(new Project(owner,index),slot);
                else {
                    state.playerSlots.put(owner,slot);
                    state.selected.put(owner,index);
                }
                if (slot >= state.nextSlotIndex) {
                    state.nextSlotIndex = slot + 1;
                }
            }
        }

        NbtList imprintList = nbt.getList("Imprints", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < imprintList.size(); i++) {
            NbtCompound entry = imprintList.getCompound(i);
            if (!entry.containsUuid("Uuid")) {
                continue;
            }
            UUID uuid = entry.getUuid("Uuid");
            int version = Math.max(1, entry.getInt("Version"));
            String sourceDim = entry.getString("SourceDim");
            int w = Math.max(1, entry.getInt("Width"));
            int h = Math.max(1, entry.getInt("Height"));
            int d = Math.max(1, entry.getInt("Depth"));
            int nonAir = Math.max(0, entry.getInt("NonAir"));

            NbtList palList = entry.getList("Palette", NbtElement.COMPOUND_TYPE);
            List<BlockState> palette = new ArrayList<>(Math.max(1, palList.size()));
            for (int p = 0; p < palList.size(); p++) {
                BlockState parsed = NbtHelper.toBlockState(Registries.BLOCK.getReadOnlyWrapper(), palList.getCompound(p));
                palette.add(parsed != null ? parsed : Blocks.AIR.getDefaultState());
            }
            if (palette.isEmpty()) {
                palette.add(Blocks.AIR.getDefaultState());
            }
            byte[] encoded = entry.getByteArray("Indices");
            state.imprints.put(uuid, new ImprintData(version, sourceDim, w, h, d, nonAir, List.copyOf(palette), encoded));
        }

        NbtList buildList = nbt.getList("ActiveBuilds", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < buildList.size(); i++) {
            NbtCompound entry = buildList.getCompound(i);
            if (!entry.containsUuid("Uuid")) {
                continue;
            }
            UUID uuid = entry.getUuid("Uuid");
            ActiveBuildData build=new ActiveBuildData(
                    entry.getInt("Version"),
                    entry.getInt("OriginX"),
                    entry.getInt("OriginY"),
                    entry.getInt("OriginZ"),
                    Math.max(1, entry.getInt("Width")),
                    Math.max(1, entry.getInt("Height")),
                    Math.max(1, entry.getInt("Depth")),
                    entry.getBoolean("Present")
            );
            if (entry.getBoolean("Parked")) state.parkedBuilds.put(new Project(uuid,entry.getInt("Project")),build);
            else state.activeBuilds.put(uuid,build);
        }
        return state;
    }

    @Override
    public synchronized NbtCompound writeNbt(NbtCompound nbt) {
        nbt.putInt("NextSlotIndex", nextSlotIndex);

        NbtList slotList = new NbtList();
        for (Map.Entry<UUID, Integer> e : playerSlots.entrySet()) {
            NbtCompound entry = new NbtCompound();
            entry.putUuid("Uuid", e.getKey());
            entry.putInt("Slot", e.getValue());
            entry.putInt("Project",project(e.getKey()));
            slotList.add(entry);
        }
        parkedSlots.forEach((key,slot)->{
            NbtCompound entry=new NbtCompound();
            entry.putUuid("Uuid",key.player());
            entry.putInt("Slot",slot);
            entry.putInt("Project",key.index());
            entry.putBoolean("Parked",true);
            slotList.add(entry);
        });
        nbt.put("PlayerSlots", slotList);

        NbtList imprintList = new NbtList();
        for (Map.Entry<UUID, ImprintData> e : imprints.entrySet()) {
            ImprintData data = e.getValue();
            NbtCompound entry = new NbtCompound();
            entry.putUuid("Uuid", e.getKey());
            entry.putInt("Version", data.version());
            entry.putString("SourceDim", data.sourceDimension());
            entry.putInt("Width", data.width());
            entry.putInt("Height", data.height());
            entry.putInt("Depth", data.depth());
            entry.putInt("NonAir", data.nonAirCount());

            NbtList palList = new NbtList();
            for (BlockState state : data.palette()) {
                palList.add(NbtHelper.fromBlockState(state));
            }
            entry.put("Palette", palList);
            entry.putByteArray("Indices", data.encodedIndices());
            imprintList.add(entry);
        }
        nbt.put("Imprints", imprintList);

        NbtList buildList = new NbtList();
        Map<Project,ActiveBuildData> all=new HashMap<>(parkedBuilds);
        activeBuilds.forEach((id,value)->all.put(new Project(id,project(id)),value));
        for (var e:all.entrySet()) {
            ActiveBuildData b=e.getValue();
            Project key=e.getKey();
            NbtCompound entry=new NbtCompound();
            entry.putUuid("Uuid",key.player());
            entry.putBoolean("Parked",key.index()!=project(key.player()));
            entry.putInt("Project",key.index());
            entry.putInt("Version", b.renderedVersion());
            entry.putInt("OriginX", b.originX());
            entry.putInt("OriginY", b.originY());
            entry.putInt("OriginZ", b.originZ());
            entry.putInt("Width", b.width());
            entry.putInt("Height", b.height());
            entry.putInt("Depth", b.depth());
            entry.putBoolean("Present", b.currentlyPresent());
            buildList.add(entry);
        }
        nbt.put("ActiveBuilds", buildList);
        return nbt;
    }
}
