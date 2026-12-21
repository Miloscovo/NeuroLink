package com.neurolink.logic.aibuild;

import com.neurolink.NeuroLinkMod;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfig.AiBuilderConfig;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.logic.SpatialImprintRules;
import com.neurolink.logic.SpatialImprintRules.PlacementFootprint;
import com.neurolink.logic.VirtualSpaceManager;
import com.neurolink.logic.VirtualSpaceRules;
import com.neurolink.logic.VirtualSpaceState;
import com.neurolink.logic.VirtualSpaceState.ActiveBuildData;
import com.neurolink.logic.VirtualSpaceState.ImprintData;
import com.neurolink.logic.aibuild.AiBuildRasterizer.BlockOp;
import com.neurolink.logic.aibuild.AiBuildRasterizer.LocalBounds;
import com.neurolink.logic.aibuild.AiBuildRasterizer.RasterResult;
import com.neurolink.logic.aibuild.AiBuilderHttpClient.ApiResult;
import com.neurolink.logic.aibuild.AiSceneSummarizer.SceneSummary;
import com.neurolink.logic.aibuild.AiUndoStack.Snapshot;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModBlocks;
import com.neurolink.registry.ModDimensions;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Coordinates server-side AI construction inside Neural Network Space:
 * validates requests, summarizes existing structures, invokes the OpenAI-compatible API asynchronously,
 * snapshots undo state, prints blocks frame-by-frame, and deducts energy only on successful completion.
 */
public final class AiBuilderManager {
    public static final int MAX_PROMPT_LENGTH = 500;
    public static final byte PHASE_IDLE = 0;
    public static final byte PHASE_REQUESTING = 1;
    public static final byte PHASE_PRINTING = 2;
    public static final byte PHASE_PAUSED = 3;
    public static final byte PHASE_RESTORING = 4;

    private static final int PASTE_FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS;
    private static final AtomicLong REQUEST_IDS = new AtomicLong(1);

    private record PendingJob(
            long requestId,
            AiBuildMode mode,
            int originX,
            int originY,
            int originZ,
            int effectiveMaxSize,
            int previewCount, EditRegion region, boolean project, ActiveBuildData previous, String source,int part,Integer signature,
            CompletableFuture<ApiResult> future
    ) {
    }

    private static final class ActivePrintTask {
        final UUID playerUuid;
        final RegistryKey<World> worldKey;
        final AiBuildMode mode;
        final int originX;
        final int originY;
        final int originZ;
        final int blocksPerTick;
        final int finalEnergyCost;
        final int skippedTotal;
        final int truncatedTotal;
        final List<BlockOp<BlockState>> ops;
        final List<String> planHistory;
        int nextIndex = 0;
        int ticksElapsed = 0;
        boolean paused;
        String recipe="";
        EditRegion region=EditRegion.ALL;
        boolean allows(BlockPos pos) {
            return region.allows(pos.getX()-originX,pos.getY()-originY,pos.getZ()-originZ);
        }
        int baseline;
        final Map<BlockState,Integer> fingerprints=new HashMap<>();

        int stamp(int i,BlockState state) {
            int v=fingerprints.computeIfAbsent(state,b->b.toString().hashCode()) ^ (i*0x9e3779b9);
            v=(v^(v>>>16))*0x7feb352d;
            return v^(v>>>15);
        }

        int worldStamp(int i,ServerWorld world,BlockPos pos) {
            BlockState state=world.getBlockState(pos);
            int hash=stamp(i,state);
            if (!state.hasBlockEntity()) return hash;
            var entity=world.getBlockEntity(pos);
            return entity==null ? hash : hash^Integer.rotateLeft(entity.createNbt().hashCode(),i&31);
        }

        int fingerprint(ServerWorld world) {
            int hash=0;
            for (int i=0;i<ops.size();i++) {
                var op=ops.get(i);
                hash^=worldStamp(i,world,new BlockPos(originX+op.x(),originY+op.y(),originZ+op.z()));
            }
            return hash;
        }

        ActivePrintTask(
                UUID playerUuid,
                RegistryKey<World> worldKey,
                AiBuildMode mode,
                int originX,
                int originY,
                int originZ,
                int blocksPerTick,
                int finalEnergyCost,
                int skippedTotal,
                int truncatedTotal,
                List<BlockOp<BlockState>> ops,
                List<String> planHistory
        ) {
            this.playerUuid = playerUuid;
            this.worldKey = worldKey;
            this.mode = mode;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            this.blocksPerTick = Math.max(1, blocksPerTick);
            this.finalEnergyCost = Math.max(0, finalEnergyCost);
            this.skippedTotal = Math.max(0, skippedTotal);
            this.truncatedTotal = Math.max(0, truncatedTotal);
            this.ops = ops;
            this.planHistory = planHistory;
        }
    }

    private static final Map<UUID, Long> COOLDOWN_UNTIL_MS = new ConcurrentHashMap<>();
    private static final Map<UUID, AiUndoStack<BlockState>> UNDO_STACKS = new ConcurrentHashMap<>();
    private static final Map<UUID, AiUndoStack<BlockState>> REDO_STACKS = new ConcurrentHashMap<>();
    private static final Map<UUID, List<String>> LAST_HISTORY = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingJob> PENDING_JOBS = new ConcurrentHashMap<>();
    private static final Map<UUID, ActivePrintTask> ACTIVE_PRINTS = new ConcurrentHashMap<>();

    private record Draft(long token, long expires, List<String> choices, ActiveBuildData active, int size,
                         int originX, int originZ, boolean project,List<Integer> signatures) {}
    private static final Map<UUID,Draft> DRAFTS = new ConcurrentHashMap<>();

    private static final Map<UUID,Long> RATED=new ConcurrentHashMap<>();
    public static void rate(ServerPlayerEntity player,long token,int index,boolean liked) {
        UUID id=player.getUuid();
        var draft=DRAFTS.get(id);
        if (draft==null || draft.expires<System.currentTimeMillis() || draft.token!=token || index<0 ||
                index>=draft.choices.size() || !VirtualSpaceManager.isInVirtualSpace(player)
                || RATED.getOrDefault(id,-1L)==token || player.getServer()==null) return;
        RATED.put(id,token);
        PrintJournal.get(player.getServer()).rate(id,draft.choices.get(index),liked?1:-1);
    }

    public static void variant(ServerPlayerEntity player,String raw,long token,int index) {
        Draft draft=DRAFTS.get(player.getUuid());
        String recipe=LocalBlueprint.sanitize(raw);
        if (draft==null || draft.token!=token || draft.expires<System.currentTimeMillis()
                || index<0 || index>=draft.choices.size() || recipe.isEmpty()) return;
        request(player,AiBuildMode.SCRATCH,"variant",DesignSession.Quality.STANDARD,draft,index,recipe,List.of(),40,-1);
    }

    public static void revise(ServerPlayerEntity player,long token,int index,String edit,int part,byte[] image) {
        var draft=DRAFTS.get(player.getUuid());
        if (draft==null || draft.token!=token || index<0 || index>=draft.choices.size()
                || draft.expires<System.currentTimeMillis() || edit.isBlank()) {
            player.sendMessage(Text.translatable("message.neurolink.draft_changed"),false);
            return;
        }
        request(player,AiBuildMode.SCRATCH,edit,DesignSession.Quality.STANDARD,draft,index,null,
                image.length==0?List.of():List.of(image),40,part);
    }

    public static void choose(ServerPlayerEntity player,long token,int choice) {
        Draft draft = DRAFTS.get(player.getUuid());
        if (draft == null || draft.token != token || isBusy(player.getUuid())) return;
        DRAFTS.remove(player.getUuid());
        if (choice<0) return;
        if (choice>=draft.choices.size() || draft.expires<System.currentTimeMillis()) {
            player.sendMessage(Text.translatable("message.neurolink.draft_changed"),true);
            return;
        }
        request(player,AiBuildMode.SCRATCH,"preview",DesignSession.Quality.QUICK,draft,choice,null,List.of(),40,-1);
    }

    private static int cost(ServerPlayerEntity player,int changes) {
        var cfg=NeuroLinkConfigManager.getLocal();
        return player.isCreative() ? 0 : NeuralEnergyRules.scaleEnergyCost(
                cfg.aiBuilder().costForChanges(changes),cfg.energy().energyCostMultiplier());
    }

    private AiBuilderManager() {
    }

    private static void recover(ServerPlayerEntity player) {
        MinecraftServer server=player.getServer();
        UUID id=player.getUuid();
        if (server==null || isBusy(id) || !VirtualSpaceManager.isInVirtualSpace(player)) return;
        PrintJournal journal=PrintJournal.get(server);
        if (!journal.has(id)) return;
        var config=NeuroLinkConfigManager.getLocal().aiBuilder();
        var world=server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD);
        if (world==null) return;
        PrintJournal.Entry entry;
        try {
            entry=journal.read(id);
            if (entry==null || entry.next()<0 || entry.next()>entry.operations().size()
                    || entry.operations().size()>65536) throw new IllegalArgumentException("Invalid print cursor");
        } catch (RuntimeException invalid) {
            NeuroLinkMod.LOGGER.warn("Discarding invalid print checkpoint for {}",id,invalid);
            journal.remove(id);
            player.sendMessage(Text.translatable("message.neurolink.draft_changed"),false);
            return;
        }
        if (!entry.expected().equals(VirtualSpaceState.get(server).getActiveBuild(id))) {
            journal.remove(id);
            player.sendMessage(Text.translatable("message.neurolink.draft_changed"),false);
            return;
        }
        var task=new ActivePrintTask(id,world.getRegistryKey(),entry.mode(),entry.x(),entry.y(),entry.z(),
                config.blocksPerTick(),entry.cost(),0,0,entry.operations(),List.of());
        task.region=entry.region();
        task.nextIndex=entry.next();
        task.paused=true;
        task.baseline=entry.baselineHash();
        if (task.fingerprint(world)!=task.baseline) {
            journal.remove(id);
            player.sendMessage(Text.translatable("message.neurolink.draft_changed"),false);
            return;
        }
        UNDO_STACKS.computeIfAbsent(id,ignored->new AiUndoStack<>()).push(entry.before());
        ACTIVE_PRINTS.put(id,task);
    }

    public static void togglePause(ServerPlayerEntity player) {
        var task=ACTIVE_PRINTS.get(player.getUuid());
        if (task==null || !VirtualSpaceManager.isInVirtualSpace(player)) return;
        if (task.paused) {
            var world=player.getServer().getWorld(task.worldKey);
            var config=NeuroLinkConfigManager.getLocal().aiBuilder();
            if (world==null || !config.enabled() || task.ops.size()>config.maxBlocksPerBuild()
                    || task.fingerprint(world)!=task.baseline) {
                player.sendMessage(Text.translatable("message.neurolink.draft_changed"),true);
                return;
            }
            var item=ModComponents.PLAYER_NEURAL.get(player).getEquippedInterface();
            if (!(item.getItem() instanceof NeuralInterfaceItem) ||
                    (!player.isCreative() && NeuralInterfaceItem.getEnergy(item)<task.finalEnergyCost)) {
                player.sendMessage(Text.translatable("message.neurolink.aibuild_no_energy",task.finalEnergyCost),true);
                return;
            }
        }
        task.paused=!task.paused;
        sendStatus(player,"");
    }

    private static final Map<UUID,Integer> LAST_SWITCH=new ConcurrentHashMap<>();

    public static void moveProject(ServerPlayerEntity player,int dx,int dz) {
        var server=player.getServer();
        UUID id=player.getUuid();
        var comp=ModComponents.PLAYER_NEURAL.get(player);
        if (server==null || !VirtualSpaceManager.isInVirtualSpace(player) || VirtualSpaceManager.isPendingExit(id)
                || player.isDisconnected() || player.isSpectator() || !player.isAlive() || comp.isProjecting()
                || !comp.isDivingVirtualSpace() || !NeuroLinkConfigManager.getLocal().aiBuilder().enabled()
                || Math.abs(dx)+Math.abs(dz)>5 || dx==0 && dz==0) return;
        recover(player);
        var world=server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD);
        var store=VirtualSpaceState.get(server);
        var active=store.getActiveBuild(id);
        if (world==null || isBusy(id) || com.neurolink.logic.SpatialImprintManager.isChangingBuild(id)
                || active==null || !active.currentlyPresent() || (long)active.width()*active.height()*active.depth()>1048576) return;
        int x=active.originX()+dx,z=active.originZ()+dz,y=active.originY();
        int w=active.width(),h=active.height(),d=active.depth();
        var center=VirtualSpaceRules.computeSlotCenter(store.getOrAllocateSlot(id));
        int radius=VirtualSpaceRules.personalRadius();
        if (x<=center.getX()-radius || z<=center.getZ()-radius || x+w>center.getX()+radius
                || z+d>center.getZ()+radius || (player.getBoundingBox().intersects(x,y,z,x+w,y+h,z+d))) {
            player.sendMessage(Text.translatable("message.neurolink.virtual_space_boundary"),true);
            return;
        }
        var pos=new BlockPos.Mutable();
        for (int a=x;a<x+w;a++) for (int b=z;b<z+d;b++) {
            if (a>=active.originX() && a<active.originX()+w && b>=active.originZ() && b<active.originZ()+d) continue;
            for (int k=y;k<y+h;k++) if (!world.getBlockState(pos.set(a,k,b)).isAir()) {
                player.sendMessage(Text.translatable("message.neurolink.draft_changed"),true);
                return;
            }
        }
        var snap=captureSnapshot(world,active,active.originX(),y,active.originZ(),w,h,d,LAST_HISTORY.getOrDefault(id,List.of()));
        var target=new Snapshot<>(true,snap.renderedVersion(),x,y,z,w,h,d,x,y,z,w,h,d,snap.palette(),
                snap.indices(),snap.previousHistory(),snap.entities());
        UNDO_STACKS.computeIfAbsent(id,k->new AiUndoStack<>()).push(snap);
        REDO_STACKS.remove(id);
        DRAFTS.remove(id);
        RESTORES.put(id,new RestoreTask(player,world,active,target));
        sendStatus(player,"");
    }

    public static void switchProject(ServerPlayerEntity player,int index) {
        var server=player.getServer();
        UUID id=player.getUuid();
        var comp=ModComponents.PLAYER_NEURAL.get(player);
        if (server==null || player.isDisconnected() || player.isSpectator() || !player.isAlive()
                || !VirtualSpaceManager.isInVirtualSpace(player) || VirtualSpaceManager.isPendingExit(id)
                || !comp.isDivingVirtualSpace() || comp.isProjecting() || index<0 || index>=VirtualSpaceState.PROJECT_COUNT
                || !NeuroLinkConfigManager.getLocal().aiBuilder().enabled()) return;
        recover(player);
        if (isBusy(id) || com.neurolink.logic.SpatialImprintManager.isChangingBuild(id)
                || server.getTicks()-LAST_SWITCH.getOrDefault(id,-100)<20) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_busy"),true);
            return;
        }
        var store=VirtualSpaceState.get(server);
        if (index==store.project(id)) { sendStatus(player,""); return; }
        LAST_SWITCH.put(id,server.getTicks());
        var old=store.getActiveBuild(id);
        var world=server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD);
        if (world!=null && old!=null && old.currentlyPresent()) {
            var summary=AiSceneSummarizer.summarize(old.width(),old.height(),old.depth(),48,
                    (x,y,z)->world.getBlockState(new BlockPos(old.originX()+x,old.originY()+y,old.originZ()+z)),
                    AiBuildBlockFilter.minecraftValidator(),List.of());
            PrintJournal.get(server).archive(id,store.project(id),summary);
        }
        int slot;
        try {
            slot=store.switchProject(id,index);
        } catch (IllegalStateException full) {
            player.sendMessage(Text.translatable("message.neurolink.virtual_space_boundary"),true);
            return;
        }
        clearPlayerSession(id);
        com.neurolink.logic.litematica.LitematicaTransferManager.clearPlayer(id);
        comp.switchVirtualSlot(slot);
        comp.sync();
        var spawn=VirtualSpaceRules.computeSpawnCoord(slot);
        var build=store.getActiveBuild(id);
        boolean present=build!=null && build.currentlyPresent();
        int y=(int)spawn.y();
        if (present && spawn.x()>=build.originX()-1 && spawn.x()<=build.originX()+build.width()+1
                && spawn.z()>=build.originZ()-1 && spawn.z()<=build.originZ()+build.depth()+1)
            y=Math.min((int)VirtualSpaceRules.MAX_ALLOWED_Y,build.originY()+build.height()+1);
        player.requestTeleport(spawn.x(),y,spawn.z());
        ModNetworking.sendVirtualSpaceState(player,true,slot);
        if (present) ModNetworking.sendVirtualSpaceBuildBounds(player,true,build.originX(),build.originY(),
                build.originZ(),build.width(),build.height(),build.depth());
        else ModNetworking.sendVirtualSpaceBuildBounds(player,false,0,0,0,0,0,0);
        sendStatus(player,"");
    }

    public static void handleStatusRequest(ServerPlayerEntity player) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        recover(player);
        sendStatus(player, "");
    }

    public static void handleBuildRequest(ServerPlayerEntity player, AiBuildMode mode, String rawPrompt, int quality,List<byte[]> images,int creativity) {
        request(player,mode,rawPrompt,DesignSession.Quality.from(quality),null,-1,null,images,creativity,-1);
    }

    public static void loadBlueprint(ServerPlayerEntity player,String raw) {
        String json=LocalBlueprint.sanitize(raw);
        if (json.isBlank()) {
            player.sendMessage(Text.translatable("message.neurolink.draft_invalid"),true);
            return;
        }
        request(player,AiBuildMode.SCRATCH,"blueprint",DesignSession.Quality.STANDARD,null,-1,json,List.of(),40,-1);
    }

    private static void request(ServerPlayerEntity player,AiBuildMode mode,String rawPrompt,
                                DesignSession.Quality quality,Draft draft,int choice,String blueprint,List<byte[]> images,int creativity,int part) {
        if (player == null || player.isDisconnected() || mode == null) {
            return;
        }
        if (!VirtualSpaceManager.isInVirtualSpace(player)
                || VirtualSpaceManager.isPendingExit(player.getUuid())) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_only_virtual_space"), true);
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isProjecting() || player.isSpectator()) {
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem)) {
            player.sendMessage(Text.translatable("message.neurolink.dive_need_t2"), true);
            return;
        }

        String prompt = rawPrompt == null ? "" : rawPrompt.trim();
        if (prompt.isEmpty()) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_empty_prompt"), true);
            return;
        }
        if (prompt.length() > MAX_PROMPT_LENGTH) {
            prompt = prompt.substring(0, MAX_PROMPT_LENGTH);
        }

        NeuroLinkConfig fullCfg = NeuroLinkConfigManager.getLocal();
        AiBuilderConfig cfg = fullCfg.aiBuilder();
        if (!cfg.enabled()) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_disabled"), true);
            sendStatus(player, "");
            return;
        }
        if (!images.isEmpty() && !cfg.allowVision()) {
            player.sendMessage(Text.translatable("message.neurolink.vision_disabled"),false);
            return;
        }
        boolean revision=blueprint==null && draft!=null && quality==DesignSession.Quality.STANDARD;
        if ((draft==null || revision) && blueprint==null && !cfg.hasUsableAuth()) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_missing_key"), true);
            sendStatus(player, "");
            return;
        }

        UUID uuid = player.getUuid();
        recover(player);
        if (isBusy(uuid) || com.neurolink.logic.SpatialImprintManager.isChangingBuild(uuid)) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_busy"), true);
            sendStatus(player, "");
            return;
        }

        long now = System.currentTimeMillis();
        long cdUntil = COOLDOWN_UNTIL_MS.getOrDefault(uuid, 0L);
        if (now < cdUntil) {
            int remSec = (int) Math.ceil((cdUntil - now) / 1000.0);
            player.sendMessage(Text.translatable("message.neurolink.aibuild_cooldown", remSec), true);
            sendStatus(player, "");
            return;
        }

        int finalCost = NeuralEnergyRules.scaleEnergyCost(cfg.energyCost(), fullCfg.energy().energyCostMultiplier());
        if (!player.isCreative() && finalCost > 0 && NeuralInterfaceItem.getEnergy(equipped) < finalCost) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_no_energy", finalCost), true);
            sendStatus(player, "");
            return;
        }

        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        ServerWorld virtualWorld = server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD);
        if (virtualWorld == null) {
            return;
        }

        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        int slotIndex = comp.getVirtualSpaceSlot() >= 0
                ? comp.getVirtualSpaceSlot()
                : stateStore.getOrAllocateSlot(uuid);
        ActiveBuildData active = stateStore.getActiveBuild(uuid);
        boolean hasActive = active != null && active.currentlyPresent();

        if (mode == AiBuildMode.REMODEL && !hasActive) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_no_active_remodel"), true);
            sendStatus(player, "");
            return;
        }

        BlockPos slotCenter = VirtualSpaceRules.computeSlotCenter(slotIndex);
        int radius = (int) Math.floor(VirtualSpaceRules.personalRadius());
        int originX;
        int originY = VirtualSpaceRules.SPAWN_Y;
        int originZ;
        int effectiveMaxSize = cfg.maxBuildSize();
        boolean project=mode==AiBuildMode.SCRATCH && (prompt.startsWith("#project")
                || draft!=null && draft.project
                || blueprint!=null && blueprint.contains("\"project\":true"));
        if (project) {
            if (cfg.maxProjectSize()<=cfg.maxBuildSize()) {
                player.sendMessage(Text.translatable("message.neurolink.project_limit"),false);
                return;
            }
            effectiveMaxSize=cfg.maxProjectSize();
        }

        if (draft!=null) {
            originX=draft.originX;
            originZ=draft.originZ;
            if (originX<slotCenter.getX()-radius+1 || originZ<slotCenter.getZ()-radius+1
                    || originX+draft.size>slotCenter.getX()+radius || originZ+draft.size>slotCenter.getZ()+radius) {
                player.sendMessage(Text.translatable("message.neurolink.draft_changed"),true);
                return;
            }
            effectiveMaxSize=Math.min(draft.size,effectiveMaxSize);
        } else if (hasActive && !project) {
            originX = active.originX();
            originZ = active.originZ();
            int maxSpanX = (slotCenter.getX() + radius - 1) - originX + 1;
            int maxSpanZ = (slotCenter.getZ() + radius - 1) - originZ + 1;
            int maxSpanY = (int) Math.floor(VirtualSpaceRules.MAX_ALLOWED_Y) - originY + 1;
            effectiveMaxSize = Math.max(1, Math.min(effectiveMaxSize, Math.min(maxSpanX, Math.min(maxSpanZ, maxSpanY))));
        } else {
            int rotSteps = SpatialImprintRules.rotationStepsFromYaw(player.getYaw());
            BlockPos playerAnchor = new BlockPos(player.getBlockX(), VirtualSpaceRules.SURFACE_Y, player.getBlockZ());
            int span = Math.max(1, Math.min(effectiveMaxSize, radius * 2 - 2));
            PlacementFootprint fp = SpatialImprintRules.computeClampedForwardPlacement(
                    slotCenter, playerAnchor, span, 1, span, rotSteps, radius
            );
            originX = fp.originX();
            originZ = fp.originZ();
            effectiveMaxSize = span;
        }

        String sceneSummaryText = "";
        if (mode == AiBuildMode.REMODEL) {
            int scanW = Math.min(active.width(), effectiveMaxSize);
            int scanH = Math.min(active.height(), effectiveMaxSize);
            int scanD = Math.min(active.depth(), effectiveMaxSize);
            ensureBoxChunksLoaded(virtualWorld, originX, originZ, originX + scanW - 1, originZ + scanD - 1);
            SceneSummary summary = AiSceneSummarizer.summarize(
                    active.width(),
                    active.height(),
                    active.depth(),
                    effectiveMaxSize,
                    (lx, ly, lz) -> virtualWorld.getBlockState(new BlockPos(originX + lx, originY + ly, originZ + lz)),
                    AiBuildBlockFilter.minecraftValidator(),
                    LAST_HISTORY.getOrDefault(uuid, List.of())
            );
            if (summary.clampedToMaxBuildSize()) {
                player.sendMessage(Text.translatable("message.neurolink.aibuild_remodel_clamped", effectiveMaxSize), false);
            }
            sceneSummaryText = summary.toPromptText();
        }

        EditRegion region;
        try {
            region=EditRegion.parse(prompt,effectiveMaxSize);
            if (mode!=AiBuildMode.REMODEL && !region.boxes().isEmpty()) throw new IllegalArgumentException();
        } catch (IllegalArgumentException invalid) {
            player.sendMessage(Text.translatable("message.neurolink.region_invalid"),false);
            return;
        }
        String systemPrompt = AiBuildPrompts.buildSystemPrompt(mode, effectiveMaxSize, cfg.maxPrimitivesPerRequest());
        if (mode==AiBuildMode.SCRATCH && creativity!=40) {
            systemPrompt="Design variation "+creativity+"/100. "+(creativity>40 ?
                    "Try expressive silhouettes, unusual roof junctions and contrasting wings. " :
                    "Follow the brief literally. Use restrained materials and clear symmetry. ")+systemPrompt;
        }
        if (project) systemPrompt+="\nLarge project. Only v2, set project=true. Up to 64 parts. Prefer layoutType=village. Grid spacing 15x12 for more than 16 houses. Each part must fit 48 blocks per axis.";
        if (mode==AiBuildMode.SCRATCH) systemPrompt+="\nAdditional v2 room use values with furnished interiors: "+Furnishings.names();
        var materials=AiBuildBlockFilter.allowedIds(cfg.allowedModBlocks());
        if (!materials.isEmpty()) systemPrompt+="\nAlso permitted for freeform plans: "+Furnishings.describeMaterials(materials);
        String userPrompt = AiBuildPrompts.buildUserPrompt(mode, prompt, sceneSummaryText);
        if (mode==AiBuildMode.SCRATCH && draft==null && blueprint==null) {
            systemPrompt+=AiBuildPrompts.referenceFor(prompt,effectiveMaxSize);
            userPrompt+=PrintJournal.get(server).precedent(uuid,prompt);
            String last=PrintJournal.get(server).recent(uuid);
            if (!last.isEmpty()) userPrompt+="\nRecent layout dimensions (avoid repeating unless requested): "+last;
            userPrompt+="\nSuggested seed if unspecified: "+java.util.concurrent.ThreadLocalRandom.current().nextInt(1_000_000);
        }

        long reqId = REQUEST_IDS.getAndIncrement();
        if (draft==null) DRAFTS.remove(uuid);
        if (draft != null && (!java.util.Objects.equals(active,draft.active) || effectiveMaxSize != draft.size)) {
            player.sendMessage(Text.translatable("message.neurolink.draft_changed"),true);
            return;
        }
        boolean scratch = mode == AiBuildMode.SCRATCH;
        int previews = scratch && quality != DesignSession.Quality.QUICK ? quality.choices() : 0;
        if (revision && part>=0) userPrompt+="\nEdit ONLY buildings["+part+"]. Keep other rooms and all ids unchanged.";
        if (revision && !images.isEmpty()) userPrompt+="\nInspect the rendered preview for monotonous shapes, weak facade depth or missing interior details. Correct them within the requested scope.";
        if (revision) {
            userPrompt+="\nRevise the selected draft below. Return complete replacement plans and keep unmentioned parts, ids and materials intact.\n"+draft.choices.get(choice);
        }
        boolean remote = (draft==null || revision) && blueprint==null;
        if (remote && PENDING_JOBS.size()>=cfg.maxConcurrentRequests()) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_busy"),true);
            return;
        }
        DesignUsage usage=DesignUsage.get(server);
        if (remote && !usage.take(uuid,cfg.dailyCallLimit())) {
            player.sendMessage(Text.translatable("message.neurolink.daily_limit"),true);
            return;
        }
        if (remote) usage.markDirty();
        var firstCall=new java.util.concurrent.atomic.AtomicBoolean(true);
        CompletableFuture<ApiResult> future = blueprint != null
                ? CompletableFuture.completedFuture(new ApiResult(AiBuilderHttpClient.Status.SUCCESS,200,blueprint,""))
                : draft != null && !revision
                ? CompletableFuture.completedFuture(new ApiResult(AiBuilderHttpClient.Status.SUCCESS,200,draft.choices.get(choice),""))
                : scratch ? DesignSession.generate(cfg,systemPrompt,userPrompt,quality,effectiveMaxSize,images,PrintJournal.get(server).ratings(uuid),()-> {
                    if (firstCall.getAndSet(false)) return true;
                    if (!usage.take(uuid,cfg.dailyCallLimit())) return false;
                    server.execute(usage::markDirty);
                    return true;
                })
                : AiBuilderHttpClient.requestPlanAsync(cfg,systemPrompt,userPrompt,images);
        PendingJob job = new PendingJob(reqId, mode, originX, originY, originZ, effectiveMaxSize, previews, region, project, active,
                draft==null?"":draft.choices.get(choice),part,
                draft!=null && previews==0 ? draft.signatures.get(choice):null,future);
        PENDING_JOBS.put(uuid, job);

        sendStatus(player, "");
        player.sendMessage(Text.translatable("message.neurolink.aibuild_requesting"), true);

        final int maxPrims = cfg.maxPrimitivesPerRequest();
        final int maxBlocks = cfg.maxBlocksPerBuild();
        final int blocksPerTick = cfg.blocksPerTick();
        future.thenAccept(result -> server.execute(() -> onPlanResponse(server, uuid, reqId, result, maxPrims, maxBlocks, blocksPerTick)));
    }

    private static void onPlanResponse(
            MinecraftServer server,
            UUID uuid,
            long reqId,
            ApiResult result,
            int maxPrimitives,
            int maxBlocksPerBuild,
            int blocksPerTick
    ) {
        PendingJob job = PENDING_JOBS.get(uuid);
        if (job == null || job.requestId() != reqId) {
            return;
        }
        PENDING_JOBS.remove(uuid);

        ServerPlayerEntity player = server.getPlayerManager().getPlayer(uuid);
        if (player == null || player.isDisconnected() || !player.isAlive()
                || !VirtualSpaceManager.isInVirtualSpace(player)
                || VirtualSpaceManager.isPendingExit(uuid)) {
            return;
        }

        if (!result.isSuccess()) {
            String key = switch (result.status()) {
                case TIMEOUT -> "message.neurolink.aibuild_timeout";
                case CANCELLED -> "message.neurolink.aibuild_cancelled";
                default -> "message.neurolink.aibuild_api_error";
            };
            player.sendMessage(Text.translatable(key, result.errorMessage()), true);
            sendStatus(player, result.errorMessage());
            return;
        }

        if (!java.util.Objects.equals(job.previous(),VirtualSpaceState.get(server).getActiveBuild(uuid))) {
            player.sendMessage(Text.translatable("message.neurolink.draft_changed"),true);
            sendStatus(player,"");
            return;
        }
        List<String> choices = DesignSession.candidates(result.content(), Math.max(1,job.previewCount()))
                .stream().map(json->job.part()<0?json:LocalBlueprint.mergePart(job.source(),json,job.part()))
                .filter(json->!json.isEmpty()).map(json->LocalBlueprint.withProjectMode(json,job.project())).toList();
        if (job.previewCount()>0) {
            List<Integer> costs = new ArrayList<>();
            List<String> valid = new ArrayList<>();
            List<List<BlockOp<BlockState>>> views = new ArrayList<>();
            for (String json : choices) {
                var design = AiBuildDslParser.parse(json,job.effectiveMaxSize(),maxPrimitives);
                if (design.isEmpty() || design.skippedPrimitives()>0 || design.truncatedPrimitives()>0) continue;
                var view = AiBuildRasterizer.rasterize(design,job.effectiveMaxSize(),maxBlocksPerBuild,
                        AiBuildBlockFilter.minecraftValidator(),null);
                if (view.nonAirBounds()==null || view.truncatedBlocks()>0 || view.skippedInvalidBlocks()>0) continue;
                costs.add(cost(player,(int)view.operations().stream().filter(op->!op.state().isAir()).count()));
                valid.add(json);
                views.add(view.operations());
            }
            if (valid.isEmpty() && !job.source().isEmpty()) {
                player.sendMessage(Text.translatable("message.neurolink.draft_invalid"),true);
                var previous=AiBuildDslParser.parse(job.source(),job.effectiveMaxSize(),maxPrimitives);
                var view=AiBuildRasterizer.rasterize(previous,job.effectiveMaxSize(),maxBlocksPerBuild,
                        AiBuildBlockFilter.minecraftValidator(),null);
                if (view.nonAirBounds()!=null && view.truncatedBlocks()==0 && view.skippedInvalidBlocks()==0) {
                    valid.add(job.source());
                    costs.add(cost(player,(int)view.operations().stream().filter(op->!op.state().isAir()).count()));
                    views.add(view.operations());
                }
            }
            if (valid.isEmpty()) {
                player.sendMessage(Text.translatable("message.neurolink.draft_invalid"),true);
            } else {
                DRAFTS.put(uuid,new Draft(reqId,System.currentTimeMillis()+600000L,List.copyOf(valid),
                        job.previous(),job.effectiveMaxSize(),job.originX(),job.originZ(),job.project(),views.stream().map(List::hashCode).toList()));
                ModNetworking.sendDesigns(player,reqId,views,valid,costs);
            }
            sendStatus(player,"");
            return;
        }
        AiBuildPlan plan = AiBuildDslParser.parse(choices.isEmpty() ? "" : choices.get(0), job.effectiveMaxSize(), maxPrimitives);
        if (plan.isEmpty() || (job.mode()==AiBuildMode.REMODEL && !choices.isEmpty() && LocalBlueprint.isLayout(choices.get(0)))) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_parse_empty"), true);
            sendStatus(player, "");
            return;
        }

        ServerWorld virtualWorld = server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD);
        if (virtualWorld == null) {
            sendStatus(player, "");
            return;
        }

        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        ActiveBuildData active = stateStore.getActiveBuild(uuid);
        boolean hadActive = active != null && active.currentlyPresent();
        int ox = job.originX();
        int oy = job.originY();
        int oz = job.originZ();
        int maxSize = job.effectiveMaxSize();

        if (job.mode()==AiBuildMode.REMODEL) ensureBoxChunksLoaded(virtualWorld, ox - 1, oz - 1, ox + maxSize, oz + maxSize);

        RasterResult<BlockState> raster = AiBuildRasterizer.rasterize(
                plan,
                maxSize,
                maxBlocksPerBuild,
                AiBuildBlockFilter.minecraftValidator(),
                job.mode()==AiBuildMode.SCRATCH ? null : (lx, ly, lz) -> virtualWorld.getBlockState(new BlockPos(ox + lx, oy + ly, oz + lz))
        );
        if (job.signature()!=null && raster.operations().hashCode()!=job.signature()) {
            player.sendMessage(Text.translatable("message.neurolink.draft_changed"),true);
            sendStatus(player,"");
            return;
        }
        if (plan.truncatedPrimitives() > 0 || raster.truncatedBlocks() > 0) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_over_budget",
                    plan.truncatedPrimitives(), raster.truncatedBlocks()), true);
            sendStatus(player, "");
            return;
        }
        if (raster.isEmpty() || plan.skippedPrimitives()>0 || raster.skippedInvalidBlocks()>0 ||
                (job.mode()==AiBuildMode.SCRATCH && raster.nonAirBounds()==null)) {
            player.sendMessage(Text.translatable(
                    "message.neurolink.aibuild_no_valid_blocks",
                    plan.skippedPrimitives() + raster.skippedInvalidBlocks()
            ), true);
            sendStatus(player, "");
            return;
        }

        if (!job.region().boxes().isEmpty()) {
            for (var op:raster.operations()) {
                if (!job.region().allows(op.x(),op.y(),op.z())) {
                    player.sendMessage(Text.translatable("message.neurolink.region_violation"),false);
                    sendStatus(player,"");
                    return;
                }
            }
        }
        int changes=0;
        for (BlockOp<BlockState> op:raster.operations()) {
            if (job.mode()==AiBuildMode.SCRATCH ? !op.state().isAir() :
                    !op.state().equals(virtualWorld.getBlockState(new BlockPos(ox+op.x(),oy+op.y(),oz+op.z())))) changes++;
        }
        int printCost=cost(player,changes);
        ItemStack equipped=ModComponents.PLAYER_NEURAL.get(player).getEquippedInterface();
        if (!(equipped.getItem() instanceof NeuralInterfaceItem) || NeuralInterfaceItem.getEnergy(equipped)<printCost) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_no_energy",printCost),true);
            sendStatus(player,"");
            return;
        }

        // Compute snapshot & target bounds safely
        LocalBounds nonAir = raster.nonAirBounds();
        LocalBounds written=raster.writtenBounds();
        int snapMinX=ox+written.minX()-1;
        int snapMinZ=oz+written.minZ()-1;
        int snapMaxX=ox+written.maxX()+1;
        int snapMaxZ=oz+written.maxZ()+1;
        int snapMaxY=oy+written.maxY()+1;
        if (hadActive) {
            snapMinX = Math.min(snapMinX, active.originX());
            snapMinZ = Math.min(snapMinZ, active.originZ());
            snapMaxX = Math.max(snapMaxX, active.originX() + active.width() - 1);
            snapMaxZ = Math.max(snapMaxZ, active.originZ() + active.depth() - 1);
            snapMaxY = Math.max(snapMaxY, active.originY() + active.height() - 1);
        }
        snapMaxY = Math.min(virtualWorld.getTopY() - 1, snapMaxY);

        ensureBoxChunksLoaded(virtualWorld, snapMinX - 1, snapMinZ - 1, snapMaxX + 1, snapMaxZ + 1);
        Snapshot<BlockState> snapshot = captureSnapshot(
                virtualWorld, active, snapMinX, oy, snapMinZ,
                snapMaxX - snapMinX + 1, snapMaxY - oy + 1, snapMaxZ - snapMinZ + 1,
                LAST_HISTORY.getOrDefault(uuid, List.of())
        );
        REDO_STACKS.remove(uuid);
        UNDO_STACKS.computeIfAbsent(uuid, k -> new AiUndoStack<>()).push(snapshot);

        // Compute new ActiveBuildData bounds
        ImprintData imprint = stateStore.getImprint(uuid);
        int keptVersion = imprint != null ? imprint.version() : 0;

        int nextOriginX;
        int nextOriginZ;
        int nextW;
        int nextH;
        int nextD;
        boolean nextPresent;
        if (job.mode() == AiBuildMode.SCRATCH) {
            if (hadActive) {
                clearArea(virtualWorld, active.originX(), active.originY(), active.originZ(),
                        active.originX() + active.width() - 1,
                        Math.min(virtualWorld.getTopY() - 1, active.originY() + active.height() - 1),
                        active.originZ() + active.depth() - 1);
                restoreGroundRange(virtualWorld, active.originX() - 1, active.originZ() - 1,
                        active.originX() + active.width(), active.originZ() + active.depth());
            }
            if (nonAir != null) {
                nextOriginX = ox + nonAir.minX();
                nextOriginZ = oz + nonAir.minZ();
                nextW = nonAir.width();
                nextH = Math.max(1, nonAir.maxY() + 1);
                nextD = nonAir.depth();
                nextPresent = true;
            } else {
                nextOriginX = ox;
                nextOriginZ = oz;
                nextW = 1;
                nextH = 1;
                nextD = 1;
                nextPresent = false;
            }
        } else {
            // REMODEL preserves existing blocks and expands bounds only if new blocks reach outside
            int rMinX = hadActive ? active.originX() : ox;
            int rMinZ = hadActive ? active.originZ() : oz;
            int rMaxX = hadActive ? active.originX() + active.width() - 1 : ox;
            int rMaxZ = hadActive ? active.originZ() + active.depth() - 1 : oz;
            int rMaxY = hadActive ? active.originY() + active.height() - 1 : oy;
            if (nonAir != null) {
                rMinX = Math.min(rMinX, ox + nonAir.minX());
                rMinZ = Math.min(rMinZ, oz + nonAir.minZ());
                rMaxX = Math.max(rMaxX, ox + nonAir.maxX());
                rMaxZ = Math.max(rMaxZ, oz + nonAir.maxZ());
                rMaxY = Math.max(rMaxY, oy + nonAir.maxY());
            }
            if (hadActive) {
                restoreGroundRange(virtualWorld, active.originX() - 1, active.originZ() - 1,
                        active.originX() + active.width(), active.originZ() + active.depth());
            }
            nextOriginX = rMinX;
            nextOriginZ = rMinZ;
            nextW = rMaxX - rMinX + 1;
            nextH = Math.max(1, rMaxY - oy + 1);
            nextD = rMaxZ - rMinZ + 1;
            nextPresent = true;
        }

        if (nextPresent) {
            // Large sites can straddle the slot spawn, even when placed in front of the player.
            if (job.mode()==AiBuildMode.SCRATCH && player.getBoundingBox().intersects(
                    nextOriginX,oy,nextOriginZ,nextOriginX+nextW,oy+nextH,nextOriginZ+nextD)) {
                var center=VirtualSpaceRules.computeSlotCenter(stateStore.getOrAllocateSlot(uuid));
                int outside=nextOriginZ>center.getZ() ? nextOriginZ-2 : nextOriginZ+nextD+1;
                int radius=VirtualSpaceRules.personalRadius();
                if (outside>center.getZ()+radius-2) outside=nextOriginZ-2;
                player.requestTeleport(player.getX(),oy,outside+0.5);
            }
            ensureBoxChunksLoaded(virtualWorld, nextOriginX - 1, nextOriginZ - 1,
                    nextOriginX + nextW, nextOriginZ + nextD);
            layBorderRing(virtualWorld, nextOriginX, nextOriginZ, nextW, nextD);
        }
        stateStore.setActiveBuild(uuid, new ActiveBuildData(
                keptVersion, nextOriginX, oy, nextOriginZ, nextW, nextH, nextD, nextPresent
        ));
        ModNetworking.sendVirtualSpaceBuildBounds(
                player, nextPresent, nextOriginX, oy, nextOriginZ, nextW, nextH, nextD
        );

        List<String> newHistory = new ArrayList<>();
        if (job.mode() == AiBuildMode.REMODEL) {
            newHistory.addAll(LAST_HISTORY.getOrDefault(uuid, List.of()));
        }
        for (AiBuildPlan.Primitive p : plan.primitives()) {
            newHistory.add(p.toCompactSummary());
        }
        if (newHistory.size() > AiSceneSummarizer.DEFAULT_MAX_HISTORY) {
            newHistory = new ArrayList<>(newHistory.subList(newHistory.size() - AiSceneSummarizer.DEFAULT_MAX_HISTORY, newHistory.size()));
        }

        int skippedTotal = plan.skippedPrimitives() + raster.skippedInvalidBlocks();
        int truncatedTotal = plan.truncatedPrimitives() + raster.truncatedBlocks();
        ActivePrintTask task = new ActivePrintTask(
                uuid,
                virtualWorld.getRegistryKey(),
                job.mode(),
                ox, oy, oz,
                blocksPerTick,
                printCost,
                skippedTotal,
                truncatedTotal,
                constructionOrder(raster.operations(),maxSize),
                newHistory
        );
        task.recipe=LocalBlueprint.sanitize(choices.get(0));
        task.region=job.region();
        task.baseline=task.fingerprint(virtualWorld);
        PrintJournal.get(server).save(uuid,new PrintJournal.Entry(job.mode(),ox,oy,oz,printCost,0,
                stateStore.getActiveBuild(uuid),task.ops,snapshot,task.baseline,task.region));
        ACTIVE_PRINTS.put(uuid, task);
        if (nextPresent) {
            ModNetworking.sendAiBuildMaterializeStart(player, nextOriginX, oy, nextOriginZ, nextW, nextH, nextD);
        }
        sendStatus(player, plan.summary());
    }

    /** Stable ordering preserves the original bottom-up order inside each 16x16 section. */
    static <T> List<BlockOp<T>> constructionOrder(List<BlockOp<T>> ops,int size) {
        if (size<=48) return ops;
        var sections=new ArrayList<>(ops);
        sections.sort(java.util.Comparator.comparingInt(op->(op.z()/16)*16+op.x()/16));
        return sections;
    }

    public static void tickServer(MinecraftServer server) {
        if (server == null || (ACTIVE_PRINTS.isEmpty() && RESTORES.isEmpty())) {
            return;
        }
        int total=NeuroLinkConfigManager.getLocal().aiBuilder().globalBlocksPerTick();
        if (server.getTickTime()>45) total=Math.max(1,total/4);
        if (!RESTORES.isEmpty()) {
            var restoring=List.copyOf(RESTORES.values());
            int share=ACTIVE_PRINTS.isEmpty() ? total : total/2+total%2;
            if (total==1 && !ACTIVE_PRINTS.isEmpty() && server.getTicks()%2==0) share=0;
            int start=Math.floorMod(server.getTicks(),restoring.size());
            for (int i=0;i<Math.min(share,restoring.size());i++)
                restoring.get((start+i)%restoring.size()).advance(Math.max(1,share/restoring.size()));
            total-=share;
            if (total<=0 || ACTIVE_PRINTS.isEmpty()) return;
        }
        var tasks=List.copyOf(ACTIVE_PRINTS.values());
        int allowance=Math.max(1,total/tasks.size());
        int start=Math.floorMod(server.getTicks(),tasks.size());
        for (int t=0;t<Math.min(total,tasks.size());t++) {
            ActivePrintTask task=tasks.get((start+t)%tasks.size());
            ServerWorld world = server.getWorld(task.worldKey);
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(task.playerUuid);
            if (world == null || player == null || player.isDisconnected() || !player.isAlive()
                    || !VirtualSpaceManager.isInVirtualSpace(player)
                    || VirtualSpaceManager.isPendingExit(task.playerUuid)) {
                ACTIVE_PRINTS.remove(task.playerUuid, task);
                if (player != null && !player.isDisconnected()) {
                    ModNetworking.sendAiBuildMaterializeEvent(player, AiBuildMaterializeMath.EVENT_CLEAR);
                }
                continue;
            }

            if (task.paused) continue;
            task.ticksElapsed++;
            int end = Math.min(task.ops.size(), task.nextIndex + Math.min(allowance,task.blocksPerTick));
            BlockPos.Mutable pos = new BlockPos.Mutable();
            int sampleX = task.originX;
            int sampleY = task.originY;
            int sampleZ = task.originZ;
            int maxPlacedY = task.originY;
            List<BlockPos> placedNonAir = new ArrayList<>(Math.max(1, end - task.nextIndex));

            for (int i = task.nextIndex; i < end; i++) {
                BlockOp<BlockState> op = task.ops.get(i);
                int wx = task.originX + op.x();
                int wy = task.originY + op.y();
                int wz = task.originZ + op.z();
                if (wy < VirtualSpaceRules.SPAWN_Y || wy >= world.getTopY()) {
                    continue;
                }
                pos.set(wx, wy, wz);
                task.baseline^=task.worldStamp(i,world,pos);
                world.setBlockState(pos, op.state(), PASTE_FLAGS);
                task.baseline^=task.worldStamp(i,world,pos);
                sampleX = wx;
                sampleY = wy;
                sampleZ = wz;
                if (!op.state().isAir()) {
                    placedNonAir.add(pos.toImmutable());
                    if (wy + 1 > maxPlacedY) {
                        maxPlacedY = wy + 1;
                    }
                }
            }
            task.nextIndex = end;
            PrintJournal.get(server).advance(task.playerUuid,end,task.baseline);

            if (!placedNonAir.isEmpty()) {
                ModNetworking.sendAiBuildMaterializeBatch(player, placedNonAir, maxPlacedY);
            }

            if (task.ticksElapsed % 3 == 1 && task.nextIndex < task.ops.size()) {
                float progress = (float) task.nextIndex / Math.max(1, task.ops.size());
                world.playSound(null, new BlockPos(sampleX, sampleY, sampleZ), SoundEvents.BLOCK_SCULK_PLACE,
                        SoundCategory.PLAYERS, 0.35f, 1.05f + 0.45f * progress);
            }

            if (task.nextIndex >= task.ops.size()) {
                ACTIVE_PRINTS.remove(task.playerUuid, task);
                PrintJournal.get(server).remove(task.playerUuid);
                finishPrintTask(player, world, task);
            } else if (task.ticksElapsed % 4 == 0) {
                sendStatus(player, "");
            }
        }
    }

    private static void finishPrintTask(ServerPlayerEntity player, ServerWorld world, ActivePrintTask task) {
        UUID uuid = player.getUuid();
        List<BlockPos> extraPlaced = runPostPrintPolish(world, task);
        if (!extraPlaced.isEmpty()) {
            int maxExtraY = task.originY;
            for (BlockPos p : extraPlaced) {
                if (p.getY() + 1 > maxExtraY) {
                    maxExtraY = p.getY() + 1;
                }
            }
            ModNetworking.sendAiBuildMaterializeBatch(player, extraPlaced, maxExtraY);
        }
        ModNetworking.sendAiBuildMaterializeEvent(player, AiBuildMaterializeMath.EVENT_FINISH);
        LAST_HISTORY.put(uuid, List.copyOf(task.planHistory));
        if (!task.recipe.isEmpty()) PrintJournal.get(world.getServer()).remember(uuid,task.recipe);

        AiBuilderConfig cfg = NeuroLinkConfigManager.getLocal().aiBuilder();
        if (cfg.cooldownSeconds() > 0) {
            COOLDOWN_UNTIL_MS.put(uuid, System.currentTimeMillis() + cfg.cooldownSeconds() * 1000L);
        }

        if (!player.isCreative() && task.finalEnergyCost > 0) {
            PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
            if (!NeuralInterfaceItem.tryConsumeEnergy(player, comp, task.finalEnergyCost)) {
                int current = NeuralInterfaceItem.getEnergy(comp.getEquippedInterface());
                if (current > 0) {
                    NeuralInterfaceItem.tryConsumeEnergy(player, comp, current);
                }
            }
        }

        world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_SCULK_CATALYST_BLOOM,
                SoundCategory.PLAYERS, 0.75f, 1.35f);

        int placed = task.ops.size();
        if (task.skippedTotal > 0 || task.truncatedTotal > 0) {
            player.sendMessage(Text.translatable(
                    "message.neurolink.aibuild_done_with_skips",
                    placed, task.skippedTotal, task.truncatedTotal
            ), false);
        } else {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_done", placed), true);
        }
        sendStatus(player, "");
    }

    /**
     * Completes two-block doors/plants/beds and updates neighbor-connected shapes
     * (glass panes, iron bars, fences, walls, corner stairs) without popping unsupported decor.
     */
    private static List<BlockPos> runPostPrintPolish(ServerWorld world, ActivePrintTask task) {
        if (world == null || task == null || task.ops.isEmpty()) {
            return List.of();
        }
        Set<BlockPos> touched = new HashSet<>();
        List<BlockPos> extraPlaced = new ArrayList<>();
        for (BlockOp<BlockState> op : task.ops) {
            BlockPos pos = new BlockPos(task.originX + op.x(), task.originY + op.y(), task.originZ + op.z());
            if (pos.getY() < VirtualSpaceRules.SPAWN_Y || pos.getY() >= world.getTopY()) {
                continue;
            }
            touched.add(pos);
            BlockState state = world.getBlockState(pos);
            Block block = state.getBlock();
            if (block instanceof DoorBlock && state.get(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
                BlockPos upper = pos.up();
                if (task.allows(upper) && upper.getY() < world.getTopY() && world.getBlockState(upper).isAir()) {
                    world.setBlockState(upper, state.with(DoorBlock.HALF, DoubleBlockHalf.UPPER), PASTE_FLAGS);
                    touched.add(upper);
                    extraPlaced.add(upper);
                }
            } else if (block instanceof TallPlantBlock && state.get(TallPlantBlock.HALF) == DoubleBlockHalf.LOWER) {
                BlockPos upper = pos.up();
                if (task.allows(upper) && upper.getY() < world.getTopY() && world.getBlockState(upper).isAir()) {
                    world.setBlockState(upper, state.with(TallPlantBlock.HALF, DoubleBlockHalf.UPPER), PASTE_FLAGS);
                    touched.add(upper);
                    extraPlaced.add(upper);
                }
            } else if (block instanceof BedBlock && state.get(BedBlock.PART) == BedPart.FOOT) {
                BlockPos head = pos.offset(state.get(BedBlock.FACING));
                if (task.allows(head) && head.getY() >= VirtualSpaceRules.SPAWN_Y && head.getY() < world.getTopY() && world.getBlockState(head).isAir()) {
                    world.setBlockState(head, state.with(BedBlock.PART, BedPart.HEAD), PASTE_FLAGS);
                    touched.add(head);
                    extraPlaced.add(head);
                }
            }
        }

        Set<BlockPos> updateTargets = new HashSet<>(touched.size() * 2);
        for (BlockPos p : touched) {
            updateTargets.add(p);
            for (Direction dir : Direction.values()) {
                BlockPos np = p.offset(dir);
                if (np.getY() >= VirtualSpaceRules.SPAWN_Y && np.getY() < world.getTopY()) {
                    updateTargets.add(np);
                }
            }
        }

        for (BlockPos p : updateTargets) {
            if (!task.allows(p)) continue;
            BlockState orig = world.getBlockState(p);
            if (orig.isAir()) {
                continue;
            }
            BlockState updated = orig;
            for (Direction dir : Direction.values()) {
                BlockPos np = p.offset(dir);
                BlockState candidate = updated.getStateForNeighborUpdate(dir, world.getBlockState(np), world, p, np);
                // Never delete decorative blocks (torches, lanterns, signs) during shape reconnection
                if (!candidate.isAir()) {
                    updated = candidate;
                }
            }
            if (!updated.equals(orig)) {
                world.setBlockState(p, updated, PASTE_FLAGS);
            }
        }
        return extraPlaced;
    }

    public static boolean isWriting(UUID id) {
        return RESTORES.containsKey(id) || ACTIVE_PRINTS.containsKey(id);
    }

    public static boolean isBusy(UUID uuid) {
        return uuid != null && (RESTORES.containsKey(uuid) || PENDING_JOBS.containsKey(uuid) || ACTIVE_PRINTS.containsKey(uuid));
    }

    /**
     * Pushes the player's current active reproduction-zone blocks and bounds onto the AI undo stack
     * so external overwrites (such as importing a {@code .litematic} file) can be rolled back.
     */
    public static void pushExternalUndoSnapshot(ServerWorld virtualWorld, ServerPlayerEntity player) {
        if (virtualWorld == null || player == null) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        UUID uuid = player.getUuid();
        ActiveBuildData active = VirtualSpaceState.get(server).getActiveBuild(uuid);
        int minX, minY, minZ, w, h, d;
        if (active != null && active.currentlyPresent()) {
            minX = active.originX();
            minY = active.originY();
            minZ = active.originZ();
            w = active.width();
            h = active.height();
            d = active.depth();
            ensureBoxChunksLoaded(virtualWorld, minX - 1, minZ - 1, minX + w, minZ + d);
        } else {
            minX = player.getBlockX();
            minY = VirtualSpaceRules.SPAWN_Y;
            minZ = player.getBlockZ();
            w = 1;
            h = 1;
            d = 1;
        }
        List<String> prevHistory = LAST_HISTORY.getOrDefault(uuid, List.of());
        Snapshot<BlockState> snap = captureSnapshot(virtualWorld, active, minX, minY, minZ, w, h, d, prevHistory);
        REDO_STACKS.remove(uuid);
        UNDO_STACKS.computeIfAbsent(uuid, k -> new AiUndoStack<>()).push(snap);
        LAST_HISTORY.remove(uuid);
        sendStatus(player, "");
    }

    public static void handleUndoRequest(ServerPlayerEntity player) {
        restore(player,false,true);
    }

    public static void handleRedoRequest(ServerPlayerEntity player) {
        restore(player,true,true);
    }

    private static void restore(ServerPlayerEntity player,boolean redo,boolean reversible) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        if (!VirtualSpaceManager.isInVirtualSpace(player) || VirtualSpaceManager.isPendingExit(player.getUuid())) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_only_virtual_space"), true);
            return;
        }
        UUID uuid = player.getUuid();
        if (isBusy(uuid) || com.neurolink.logic.SpatialImprintManager.isChangingBuild(uuid)) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_cancel_before_undo"), true);
            sendStatus(player, "");
            return;
        }
        AiUndoStack<BlockState> stack = (redo ? REDO_STACKS : UNDO_STACKS).get(uuid);
        Snapshot<BlockState> snapshot = stack != null ? stack.peek() : null;
        if (snapshot == null) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_undo_empty"), true);
            sendStatus(player, "");
            return;
        }
        ModNetworking.sendAiBuildMaterializeEvent(player, AiBuildMaterializeMath.EVENT_CLEAR);
        MinecraftServer server = player.getServer();
        ServerWorld virtualWorld = server != null ? server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD) : null;
        if (virtualWorld == null) {
            return;
        }
        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        ActiveBuildData currentActive = stateStore.getActiveBuild(uuid);
        if (reversible) {
            int x=snapshot.originX(), y=snapshot.originY(), z=snapshot.originZ();
            int endX=x+snapshot.width(), endY=y+snapshot.height(), endZ=z+snapshot.depth();
            if (currentActive!=null && currentActive.currentlyPresent()) {
                x=Math.min(x,currentActive.originX());
                y=Math.min(y,currentActive.originY());
                z=Math.min(z,currentActive.originZ());
                endX=Math.max(endX,currentActive.originX()+currentActive.width());
                endY=Math.max(endY,currentActive.originY()+currentActive.height());
                endZ=Math.max(endZ,currentActive.originZ()+currentActive.depth());
            }
            var reverse=captureSnapshot(virtualWorld,currentActive,x,y,z,endX-x,endY-y,endZ-z,
                    LAST_HISTORY.getOrDefault(uuid,List.of()));
            (redo ? UNDO_STACKS : REDO_STACKS).computeIfAbsent(uuid,ignored->new AiUndoStack<>()).push(reverse);
        }
        stack.pop();
        DRAFTS.remove(uuid);

        var task=new RestoreTask(player,virtualWorld,currentActive,snapshot);
        RESTORES.put(uuid,task);
        sendStatus(player,"");
    }

    private static final Map<UUID,RestoreTask> RESTORES=new ConcurrentHashMap<>();

    private static final class RestoreTask {
        final ServerPlayerEntity player;
        final ServerWorld world;
        final Snapshot<BlockState> before;
        final ActiveBuildData active;
        final int clear,total;
        int cursor;
        RestoreTask(ServerPlayerEntity player,ServerWorld world,ActiveBuildData active,Snapshot<BlockState> before) {
            this.player=player;
            this.world=world;
            this.before=before;
            this.active=active;
            clear=active!=null && active.currentlyPresent() ? active.width()*active.height()*active.depth() : 0;
            total=clear+before.width()*before.height()*before.depth();
        }
        void advance(int budget) {
            BlockPos.Mutable pos=new BlockPos.Mutable();
            int reads=0;
            while (cursor<total && budget>0 && reads++<32768) {
                int index=cursor++;
                BlockState target;
                if (index<clear) {
                    int x=active.originX()+index%active.width();
                    int y=active.originY()+index/active.width()/active.depth();
                    int z=active.originZ()+index/active.width()%active.depth();
                    if (x>=before.originX() && x<before.originX()+before.width() &&
                            y>=before.originY() && y<before.originY()+before.height() &&
                            z>=before.originZ() && z<before.originZ()+before.depth()) continue;
                    pos.set(x,y,z);
                    target=Blocks.AIR.getDefaultState();
                } else {
                    index-=clear;
                    int x=index%before.width(),z=index/before.width()%before.depth(),y=index/before.width()/before.depth();
                    pos.set(before.originX()+x,before.originY()+y,before.originZ()+z);
                    target=before.stateAt(x,y,z,Blocks.AIR.getDefaultState());
                }
                if (!world.getBlockState(pos).equals(target)) {
                    world.setBlockState(pos,target,PASTE_FLAGS);
                    budget--;
                }
                if (cursor>clear && target.hasBlockEntity()) {
                    var nbt=before.entities().get(index);
                    var entity=world.getBlockEntity(pos);
                    if (nbt!=null && entity!=null) {
                        entity.readNbt(nbt.copy());
                        entity.markDirty();
                        world.updateListeners(pos,target,target,Block.NOTIFY_LISTENERS);
                        budget--;
                    }
                }
            }
            if (cursor==total && RESTORES.remove(player.getUuid(),this)) {
                if (clear>0) restoreGroundRange(world,active.originX()-1,active.originZ()-1,
                        active.originX()+active.width(),active.originZ()+active.depth());
                finishRestore(player,world,before);
            } else if (world.getServer().getTicks()%10==0) sendStatus(player,"");
        }
    }

    private static void flushRestore(UUID id) {
        RestoreTask task=RESTORES.get(id);
        if (task!=null) while (task.cursor<task.total) task.advance(Integer.MAX_VALUE);
    }

    private static void finishRestore(ServerPlayerEntity player,ServerWorld virtualWorld,Snapshot<BlockState> snapshot) {
        var stateStore=VirtualSpaceState.get(virtualWorld.getServer());
        UUID uuid=player.getUuid();
        restoreGroundRange(virtualWorld, snapshot.originX() - 1, snapshot.originZ() - 1,
                snapshot.originX() + snapshot.width(), snapshot.originZ() + snapshot.depth());

        if (snapshot.hadActiveBuild()) {
            ensureBoxChunksLoaded(virtualWorld, snapshot.activeOriginX() - 1, snapshot.activeOriginZ() - 1,
                    snapshot.activeOriginX() + snapshot.activeWidth(), snapshot.activeOriginZ() + snapshot.activeDepth());
            layBorderRing(virtualWorld, snapshot.activeOriginX(), snapshot.activeOriginZ(),
                    snapshot.activeWidth(), snapshot.activeDepth());
            stateStore.setActiveBuild(uuid, new ActiveBuildData(
                    snapshot.renderedVersion(),
                    snapshot.activeOriginX(), snapshot.activeOriginY(), snapshot.activeOriginZ(),
                    snapshot.activeWidth(), snapshot.activeHeight(), snapshot.activeDepth(),
                    true
            ));
            ModNetworking.sendVirtualSpaceBuildBounds(
                    player, true,
                    snapshot.activeOriginX(), snapshot.activeOriginY(), snapshot.activeOriginZ(),
                    snapshot.activeWidth(), snapshot.activeHeight(), snapshot.activeDepth()
            );
        } else {
            stateStore.setActiveBuild(uuid, new ActiveBuildData(
                    snapshot.renderedVersion(),
                    snapshot.activeOriginX(), snapshot.activeOriginY(), snapshot.activeOriginZ(),
                    1, 1, 1,
                    false
            ));
            ModNetworking.sendVirtualSpaceBuildBounds(player, false, 0, 0, 0, 0, 0, 0);
        }

        if (snapshot.previousHistory().isEmpty()) {
            LAST_HISTORY.remove(uuid);
        } else {
            LAST_HISTORY.put(uuid, snapshot.previousHistory());
        }
        virtualWorld.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                SoundCategory.PLAYERS, 0.7f, 0.85f);
        player.sendMessage(Text.translatable("message.neurolink.aibuild_undo_done"), true);
        sendStatus(player, "");
    }

    public static void handleCancelRequest(ServerPlayerEntity player) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        UUID uuid = player.getUuid();
        PendingJob job = PENDING_JOBS.remove(uuid);
        if (job != null) {
            job.future().cancel(true);
            player.sendMessage(Text.translatable("message.neurolink.aibuild_cancelled"), true);
            sendStatus(player, "");
            return;
        }
        ActivePrintTask print = ACTIVE_PRINTS.remove(uuid);
        if (print != null) {
            ModNetworking.sendAiBuildMaterializeEvent(player, AiBuildMaterializeMath.EVENT_CLEAR);
            PrintJournal.get(player.getServer()).remove(uuid);
            var world=player.getServer().getWorld(print.worldKey);
            if (world!=null && print.fingerprint(world)==print.baseline) {
                restore(player,false,false);
            } else {
                player.sendMessage(Text.translatable("message.neurolink.draft_changed"),false);
            }
            sendStatus(player, "");
        }
    }

    public static void clearPlayerSession(UUID uuid) {
        if (uuid == null) {
            return;
        }
        PendingJob job = PENDING_JOBS.remove(uuid);
        if (job != null) {
            job.future().cancel(true);
        }
        RATED.remove(uuid);
        flushRestore(uuid);
        ACTIVE_PRINTS.remove(uuid);
        DRAFTS.remove(uuid);
        REDO_STACKS.remove(uuid);
        UNDO_STACKS.remove(uuid);
        LAST_HISTORY.remove(uuid);
    }

    public static void clearAllSessions() {
        List.copyOf(RESTORES.keySet()).forEach(AiBuilderManager::flushRestore);
        for (PendingJob job : PENDING_JOBS.values()) {
            try {
                job.future().cancel(true);
            } catch (Exception ex) {
                NeuroLinkMod.LOGGER.debug("Ignoring AI builder cancel error on shutdown: {}", ex.getMessage());
            }
        }
        PENDING_JOBS.clear();
        ACTIVE_PRINTS.clear();
        DRAFTS.clear();
        REDO_STACKS.clear();
        UNDO_STACKS.clear();
        LAST_HISTORY.clear();
        RATED.clear();
        LAST_SWITCH.clear();
        COOLDOWN_UNTIL_MS.clear();
    }

    private static void sendStatus(ServerPlayerEntity player, String detail) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        UUID uuid = player.getUuid();
        AiBuilderConfig cfg = NeuroLinkConfigManager.getLocal().aiBuilder();
        boolean enabled = cfg.enabled();
        boolean authReady = cfg.hasUsableAuth();
        long cdUntil = COOLDOWN_UNTIL_MS.getOrDefault(uuid, 0L);
        int cdRemaining = (int) Math.max(0, Math.ceil((cdUntil - System.currentTimeMillis()) / 1000.0));
        AiUndoStack<BlockState> stack = UNDO_STACKS.get(uuid);
        int undoDepth = stack != null ? stack.size() : 0;

        byte phase = PHASE_IDLE;
        int done = 0;
        int total = 0;
        PendingJob job = PENDING_JOBS.get(uuid);
        ActivePrintTask print = ACTIVE_PRINTS.get(uuid);
        RestoreTask restoring=RESTORES.get(uuid);
        if (restoring!=null) {
            phase=PHASE_RESTORING;
            done=restoring.cursor;
            total=restoring.total;
        } else if (job != null) {
            phase = PHASE_REQUESTING;
        } else if (print != null) {
            phase = print.paused ? PHASE_PAUSED : PHASE_PRINTING;
            done = print.nextIndex;
            total = print.ops.size();
        }
        if (player.getServer()!=null) {
            var packet=net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
            packet.writeByte(VirtualSpaceState.get(player.getServer()).project(uuid));
            packet.writeVarInt(cfg.maxBuildSize());
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player,ModNetworking.PROJECT,packet);
        }
        ModNetworking.sendAiBuildStatus(player, enabled, authReady, cdRemaining, undoDepth, phase, done, total, detail == null ? "" : detail);
    }

    private static Snapshot<BlockState> captureSnapshot(
            ServerWorld world,
            ActiveBuildData active,
            int minX,
            int minY,
            int minZ,
            int width,
            int height,
            int depth,
            List<String> history
    ) {
        List<BlockState> palette = new ArrayList<>();
        Map<BlockState, Integer> indexMap = new HashMap<>();
        BlockState air = Blocks.AIR.getDefaultState();
        palette.add(air);
        indexMap.put(air, 0);

        Map<Integer,NbtCompound> entities=new HashMap<>();
        int[] indices = new int[Math.max(0, width * height * depth)];
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int idx = 0;
        for (int dy = 0; dy < height; dy++) {
            for (int dz = 0; dz < depth; dz++) {
                for (int dx = 0; dx < width; dx++) {
                    pos.set(minX + dx, minY + dy, minZ + dz);
                    BlockState st = world.getBlockState(pos);
                    Integer palIdx = indexMap.get(st);
                    if (palIdx == null) {
                        palIdx = palette.size();
                        palette.add(st);
                        indexMap.put(st, palIdx);
                    }
                    if (st.hasBlockEntity()) {
                        var entity=world.getBlockEntity(pos);
                        if (entity!=null) entities.put(idx,entity.createNbt());
                    }
                    indices[idx++] = palIdx;
                }
            }
        }
        boolean hadActive = active != null && active.currentlyPresent();
        int ver = active != null ? active.renderedVersion() : 0;
        int aOx = hadActive ? active.originX() : minX;
        int aOy = hadActive ? active.originY() : minY;
        int aOz = hadActive ? active.originZ() : minZ;
        int aW = hadActive ? active.width() : width;
        int aH = hadActive ? active.height() : height;
        int aD = hadActive ? active.depth() : depth;
        return new Snapshot<>(hadActive, ver, aOx, aOy, aOz, aW, aH, aD, minX, minY, minZ, width, height, depth, palette, indices, history, entities);
    }

    private static void clearArea(ServerWorld world, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        BlockState air = Blocks.AIR.getDefaultState();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int y = maxY; y >= minY; y--) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    pos.set(x, y, z);
                    if (!world.getBlockState(pos).isAir()) {
                        world.setBlockState(pos, air, PASTE_FLAGS);
                    }
                }
            }
        }
    }

    private static void restoreGroundRange(ServerWorld world, int minX, int minZ, int maxX, int maxZ) {
        BlockState ground = ModBlocks.SCULK_GRID_BLOCK.getDefaultState();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                pos.set(x, VirtualSpaceRules.SURFACE_Y, z);
                if (!world.getBlockState(pos).isOf(ModBlocks.SCULK_GRID_BLOCK)) {
                    world.setBlockState(pos, ground, PASTE_FLAGS);
                }
            }
        }
    }

    private static void layBorderRing(ServerWorld world, int originX, int originZ, int width, int depth) {
        int bMinX = originX - 1;
        int bMaxX = originX + width;
        int bMinZ = originZ - 1;
        int bMaxZ = originZ + depth;
        BlockState ground = ModBlocks.SCULK_GRID_BLOCK.getDefaultState();
        BlockState border = ModBlocks.SCULK_GRID_BORDER.getDefaultState();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int z = bMinZ; z <= bMaxZ; z++) {
            for (int x = bMinX; x <= bMaxX; x++) {
                pos.set(x, VirtualSpaceRules.SURFACE_Y, z);
                boolean onPerimeter = x == bMinX || x == bMaxX || z == bMinZ || z == bMaxZ;
                world.setBlockState(pos, onPerimeter ? border : ground, PASTE_FLAGS);
            }
        }
    }

    private static void ensureBoxChunksLoaded(ServerWorld world, int minX, int minZ, int maxX, int maxZ) {
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                world.getChunk(cx, cz);
            }
        }
    }
}
