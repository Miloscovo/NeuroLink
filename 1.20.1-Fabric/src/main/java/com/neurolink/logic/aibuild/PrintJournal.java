package com.neurolink.logic.aibuild;

import com.neurolink.logic.VirtualSpaceState.ActiveBuildData;
import com.neurolink.logic.aibuild.AiBuildRasterizer.BlockOp;
import com.neurolink.logic.aibuild.AiUndoStack.Snapshot;
import net.minecraft.block.BlockState;
import net.minecraft.nbt.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;
import java.util.*;

/** Server-owned checkpoint data. No API parameters, response text or client-provided NBT. */
final class PrintJournal extends PersistentState {
    record Entry(AiBuildMode mode, int x, int y, int z, int cost, int next,
                 ActiveBuildData expected, List<BlockOp<BlockState>> operations,
                 Snapshot<BlockState> before, int baselineHash,EditRegion region) {}
    private final NbtCompound projects;

    PrintJournal(NbtCompound projects) { this.projects=projects; }

    static PrintJournal get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(PrintJournal::new,
                ()->new PrintJournal(new NbtCompound()),"neurolink_print_journal");
    }

    @Override public NbtCompound writeNbt(NbtCompound nbt) {
        return nbt.copyFrom(projects.copy());
    }

    String recent(UUID player) { return projects.getString("recent-"+player); }

    Map<String,Integer> ratings(UUID id) {
        var nbt=projects.getCompound("ratings-"+id);
        var result=new HashMap<String,Integer>();
        for (String key:nbt.getKeys()) result.put(key,nbt.getInt(key));
        return Map.copyOf(result);
    }

    void rate(UUID id,String recipe,int change) {
        var nbt=projects.getCompound("ratings-"+id);
        for (String key:DesignIntent.features(recipe)) {
            if (nbt.getSize()<128 || nbt.contains(key))
                nbt.putInt(key,Math.max(-4,Math.min(4,nbt.getInt(key)+Integer.signum(change))));
        }
        projects.put("ratings-"+id,nbt);
        markDirty();
    }

    void archive(UUID id,int index,AiSceneSummarizer.SceneSummary summary) {
        String key="reference-"+id+"-"+index;
        if (summary.totalNonAir()==0) projects.remove(key);
        else {
            String text=summary.toPromptText();
            projects.putString(key,text.substring(0,Math.min(2048,text.length())));
        }
        markDirty();
    }

    String precedent(UUID id,String request) {
        var match=java.util.regex.Pattern.compile("(?m)^#reference ([1-6])(?:\\s|$)").matcher(request);
        if (!match.find()) return "";
        String summary=projects.getString("reference-"+id+"-"+(Integer.parseInt(match.group(1))-1));
        return summary.isEmpty() ? "" : "\nPlayer's earlier project, use its proportions and palette as a precedent:\n"+summary;
    }

    void remember(UUID player,String recipe) {
        var parts=com.google.gson.JsonParser.parseString(recipe).getAsJsonObject().getAsJsonArray("buildings");
        StringJoiner key=new StringJoiner("+");
        for (var part:parts) {
            var obj=part.getAsJsonObject();
            int fallback=obj.has("attachTo")?7:11;
            key.add((obj.has("width") ? obj.get("width").getAsBigDecimal().intValue() : fallback)+"x"+
                    (obj.has("depth") ? obj.get("depth").getAsBigDecimal().intValue() : fallback)+"x"+
                    (obj.has("floors") ? obj.get("floors").getAsBigDecimal().intValue() : 1));
        }
        String previous=recent(player);
        String result=key+(previous.isEmpty() ? "" : "; "+previous);
        projects.putString("recent-"+player,result.substring(0,Math.min(350,result.length())));
        markDirty();
    }

    void remove(UUID player) { projects.remove(player.toString()); markDirty(); }
    boolean has(UUID player) { return projects.contains(player.toString()); }
    void advance(UUID player,int next,int baseline) {
        projects.getCompound(player.toString()).putInt("baseline",baseline);
        projects.getCompound(player.toString()).putInt("next",next);
        markDirty();
    }

    void save(UUID player,Entry entry) {
        NbtCompound n=new NbtCompound();
        n.putString("mode",entry.mode.name());
        n.putString("region",entry.region.directives());
        n.putIntArray("origin",new int[]{entry.x,entry.y,entry.z});
        n.putInt("cost",entry.cost);
        n.putInt("next",entry.next);
        n.putInt("baseline",entry.baselineHash);
        var a=entry.expected;
        n.putIntArray("active",new int[]{a.renderedVersion(),a.originX(),a.originY(),a.originZ(),a.width(),a.height(),a.depth()});

        var old=entry.before;
        n.putIntArray("old",new int[]{old.hadActiveBuild()?1:0,old.renderedVersion(),old.activeOriginX(),
                old.activeOriginY(),old.activeOriginZ(),old.activeWidth(),old.activeHeight(),old.activeDepth(),
                old.originX(),old.originY(),old.originZ(),old.width(),old.height(),old.depth()});
        n.putIntArray("indices",old.indices());
        NbtCompound entities=new NbtCompound();
        old.entities().forEach((i,v)->entities.put(i.toString(),v.copy()));
        n.put("entities",entities);

        Map<BlockState,Integer> ids=new LinkedHashMap<>();
        for (BlockState block:old.palette()) ids.put(block,ids.size());
        int[] ops=new int[entry.operations.size()*2];
        int i=0;
        for (var op:entry.operations) {
            ops[i++]=op.x()<<16 | op.y()<<8 | op.z();
            ops[i++]=ids.computeIfAbsent(op.state(),state->ids.size());
        }
        n.putIntArray("writes",ops);
        NbtList palette=new NbtList();
        for (BlockState state:ids.keySet()) palette.add(NbtHelper.fromBlockState(state));
        n.put("palette",palette);
        projects.put(player.toString(),n);
        markDirty();
    }

    Entry read(UUID player) {
        if (!projects.contains(player.toString())) return null;
        NbtCompound n=projects.getCompound(player.toString());
        int[] a=n.getIntArray("active"), b=n.getIntArray("old"), origin=n.getIntArray("origin");
        var active=new ActiveBuildData(a[0],a[1],a[2],a[3],a[4],a[5],a[6],true);
        List<BlockState> palette=new ArrayList<>();
        NbtList entries=n.getList("palette",NbtElement.COMPOUND_TYPE);
        for (int i=0;i<entries.size();i++)
            palette.add(NbtHelper.toBlockState(Registries.BLOCK.getReadOnlyWrapper(),entries.getCompound(i)));
        NbtCompound entities=n.getCompound("entities");
        Map<Integer,NbtCompound> data=new HashMap<>();
        for (String key:entities.getKeys()) data.put(Integer.parseInt(key),entities.getCompound(key).copy());
        var before=new Snapshot<>(b[0]!=0,b[1],b[2],b[3],b[4],b[5],b[6],b[7],b[8],b[9],b[10],b[11],b[12],b[13],
                palette,n.getIntArray("indices"),List.of(),data);
        int[] ops=n.getIntArray("writes");
        List<BlockOp<BlockState>> writes=new ArrayList<>();
        for (int i=0;i<ops.length;i+=2)
            writes.add(new BlockOp<>(ops[i]>>>16,(ops[i]>>>8)&255,ops[i]&255,palette.get(ops[i+1])));
        return new Entry(AiBuildMode.valueOf(n.getString("mode")),origin[0],origin[1],origin[2],
                n.getInt("cost"),n.getInt("next"),active,writes,before,n.getInt("baseline"),EditRegion.parse(n.getString("region"),48));
    }
}
