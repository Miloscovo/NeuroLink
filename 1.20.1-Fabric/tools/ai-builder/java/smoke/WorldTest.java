package smoke;

import com.neurolink.client.screen.AiBuildTerminalScreen;
import com.neurolink.client.screen.DesignPreviewScreen;
import com.neurolink.component.ModComponents;
import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.VirtualSpaceManager;
import com.neurolink.logic.VirtualSpaceState;
import com.neurolink.logic.aibuild.AiBuilderManager;
import com.neurolink.registry.ModItems;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.*;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;

import java.nio.file.Files;
import java.nio.file.Path;

/** Opt-in local test. Creates a unique flat world and reopens only that same world. */
public final class WorldTest implements ClientModInitializer {
    private final String name="NeuroLinkTest"+System.currentTimeMillis();
    private final long start=System.nanoTime();
    private int ticks,phase,time,origin;
    private long fingerprint;
    private volatile boolean accept,restarted;
    private volatile int reopen;

    @Override public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::clientTick);
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if (server.getPlayerManager().getPlayerList().isEmpty() || phase<0) return;
            try {
                if (++time>1200) throw new IllegalStateException("Timed out at phase "+phase);
                serverTick(server);
            } catch (Exception failure) {
                failure.printStackTrace();
                stop();
            }
        });
    }

    private void clientTick(MinecraftClient mc) {
        if ((System.nanoTime()-start)/1_000_000_000>200) { mc.scheduleStop(); return; }
        if (mc.getOverlay()!=null) return;
        if (++ticks==20) {
            mc.createIntegratedServerLoader().createAndStart(name,
                    new LevelInfo(name,GameMode.CREATIVE,false,Difficulty.PEACEFUL,true,new GameRules(),DataConfiguration.SAFE_MODE),
                    new GeneratorOptions(27,false,false),
                    r->r.get(RegistryKeys.WORLD_PRESET).get(WorldPresets.FLAT).createDimensionsRegistryHolder());
        }
        if (reopen>0 && --reopen==0) mc.createIntegratedServerLoader().start(new TitleScreen(),name);
        if (accept && mc.currentScreen instanceof DesignPreviewScreen preview) {
            accept=false;
            preview.mouseClicked(preview.width/2,preview.height-17,0);
        }
    }

    private void stop() {
        phase=-1;
        var mc=MinecraftClient.getInstance();
        mc.execute(mc::scheduleStop);
    }

    private void advance() {
        time=0;
        System.out.println("LIVE STEP "+(++phase));
    }

    private long contents(World world,VirtualSpaceState.ActiveBuildData active) {
        long hash=1;
        int nonAir=0;
        var pos=new BlockPos.Mutable();
        for (int x=0;x<active.width();x++) for (int z=0;z<active.depth();z++) for (int y=0;y<active.height();y++) {
            var state=world.getBlockState(pos.set(active.originX()+x,active.originY()+y,active.originZ()+z));
            if (!state.isAir()) nonAir++;
            hash=31*hash+state.hashCode();
        }
        if (nonAir<25000) throw new IllegalStateException("Incomplete village: "+nonAir);
        return hash;
    }

    private void serverTick(MinecraftServer server) throws Exception {
        if (!name.equals(server.getSaveProperties().getLevelName())) throw new IllegalStateException("Unexpected save");
        var player=server.getPlayerManager().getPlayerList().get(0);
        var client=MinecraftClient.getInstance();
        var state=VirtualSpaceState.get(server);
        var id=player.getUuid();
        var active=state.getActiveBuild(id);
        switch (phase) {
            case 0 -> {
                if (!player.isOnGround() || time<25) return;
                NeuroLinkConfigManager.setActiveForTesting(NeuroLinkConfig.parseJson("""
                        {"abilities":{"virtualSpaceRadius":160},"aiBuilder":{"enabled":true,"maxProjectSize":96,
                         "maxBlocksPerBuild":65536,"blocksPerTick":256,"globalBlocksPerTick":512}}
                        """).config());
                var stack=new ItemStack(ModItems.ADVANCED_NEURAL_INTERFACE);
                var chips=NeuralInterfaceItem.readChips(stack);
                chips.set(0,new ItemStack(ModItems.CHIP_NEURAL_DIVE));
                NeuralInterfaceItem.writeChips(stack,chips);
                NeuralInterfaceItem.setEnergy(stack,3000);
                ModComponents.PLAYER_NEURAL.get(player).setEquippedInterface(stack);
                VirtualSpaceManager.toggleDive(player);
            }
            case 1 -> {
                if (!VirtualSpaceManager.isInVirtualSpace(player) || time<65) return;
                client.execute(()->client.setScreen(new AiBuildTerminalScreen()));
            }
            case 2 -> {
                if (time<15) return;
                if (restarted) {
                    AiBuilderManager.handleStatusRequest(player);
                    if (!AiBuilderManager.isBusy(id)) throw new IllegalStateException("Missing checkpoint");
                    AiBuilderManager.togglePause(player);
                } else {
                    accept=true;
                    AiBuilderManager.loadBlueprint(player,Files.readString(Path.of(System.getProperty("neurolink.recipe"))));
                }
            }
            case 3 -> {
                if (!restarted && active!=null && time>14 && AiBuilderManager.isBusy(id)) {
                    AiBuilderManager.togglePause(player);
                    restarted=true;
                    phase=time=0;
                    client.execute(()->{
                        client.world.disconnect();
                        client.disconnect();
                        client.setScreen(new TitleScreen());
                        reopen=35;
                    });
                    return;
                }
                if (active==null || !active.currentlyPresent() || AiBuilderManager.isBusy(id)) return;
                origin=active.originX();
                fingerprint=contents(player.getWorld(),active);
                AiBuilderManager.moveProject(player,1,0);
            }
            case 4,5,6 -> {
                if (AiBuilderManager.isBusy(id)) return;
                if (active.originX()!=origin+(phase==5?0:1) || contents(player.getWorld(),active)!=fingerprint)
                    throw new IllegalStateException("Placement mismatch at "+phase);
                if (phase==4) AiBuilderManager.handleUndoRequest(player);
                if (phase==5) AiBuilderManager.handleRedoRequest(player);
                if (phase==6) AiBuilderManager.switchProject(player,1);
            }
            case 7 -> {
                if (time<27 || state.project(id)!=1 || active!=null) return;
                AiBuilderManager.switchProject(player,0);
            }
            case 8 -> {
                if (time<24 || state.project(id)!=0 || active==null || active.originX()!=origin+1) return;
                if (!restarted || contents(player.getWorld(),active)!=fingerprint) throw new IllegalStateException("Restore mismatch");
                Files.writeString(Path.of(System.getProperty("neurolink.result")),"passed");
                System.out.println("LIVE PASSED "+active);
                stop();
                return;
            }
        }
        advance();
    }
}
