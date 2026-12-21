package com.neurolink.logic.litematica;

import com.neurolink.logic.aibuild.AiBuildBlockFilter;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.BlockEntry;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.ExportMetadata;
import net.minecraft.nbt.*;
import java.util.*;

/** Adapt static block palettes only. Ignore attached entities, inventory, commands and extra metadata. */
public final class StructureImport {
    public static NbtCompound normalize(String name,NbtCompound raw) {
        String path=name.toLowerCase(Locale.ROOT);
        if (path.endsWith(".nbt")) return vanilla(raw);
        if (path.endsWith(".schem")) return sponge(raw.contains("Schematic") ? raw.getCompound("Schematic") : raw);
        return raw;
    }

    private static void check(boolean ok) {
        if (!ok) throw new IllegalArgumentException("Invalid or oversized structure");
    }

    private static int volume(int x,int y,int z) {
        check(x>0 && y>0 && z>0 && x<=512 && y<=512 && z<=512 && x*y*z<=262144);
        return x*y*z;
    }

    private static NbtCompound vanilla(NbtCompound raw) {
        NbtList size=raw.getList("size",NbtElement.INT_TYPE);
        check(size.size()==3);
        int w=size.getInt(0), h=size.getInt(1), d=size.getInt(2);
        int[] blocks=new int[volume(w,h,d)];
        List<BlockEntry> palette=new ArrayList<>();
        palette.add(BlockEntry.AIR);
        var entries=raw.getList("palette",NbtElement.COMPOUND_TYPE);
        check(!entries.isEmpty() && entries.size()<=65535);
        for (int i=0;i<entries.size();i++) palette.add(BlockEntry.fromNbt(entries.getCompound(i)));
        var cells=raw.getList("blocks",NbtElement.COMPOUND_TYPE);
        check(!cells.isEmpty() && cells.size()<=blocks.length);
        for (int i=0;i<cells.size();i++) {
            var cell=cells.getCompound(i);
            var pos=cell.getList("pos",NbtElement.INT_TYPE);
            check(pos.size()==3 && cell.contains("state",NbtElement.INT_TYPE));
            int x=pos.getInt(0),y=pos.getInt(1),z=pos.getInt(2),id=cell.getInt("state");
            check(x>=0 && x<w && y>=0 && y<h && z>=0 && z<d && id>=0 && id<entries.size());
            blocks[(y*d+z)*w+x]=id+1;
        }
        return LitematicaSchematicCodec.encodeV6(w,h,d,palette,blocks,
                ExportMetadata.create("Structure","","",raw.getInt("DataVersion")));
    }

    private static NbtCompound sponge(NbtCompound root) {
        int w=root.getShort("Width"),h=root.getShort("Height"),d=root.getShort("Length");
        int[] blocks=new int[volume(w,h,d)];
        boolean v3=root.contains("Blocks",NbtElement.COMPOUND_TYPE);
        var data=v3 ? root.getCompound("Blocks") : root;
        var entries=data.getCompound("Palette");
        check(!entries.isEmpty() && entries.getSize()<=65535);
        BlockEntry[] palette=new BlockEntry[entries.getSize()];
        for (String key:entries.getKeys()) {
            int index=entries.getInt(key);
            check(index>=0 && index<palette.length && palette[index]==null);
            var spec=AiBuildBlockFilter.parseBlockSpec(key);
            check(spec!=null);
            palette[index]=new BlockEntry(spec.blockId(),spec.properties());
        }
        byte[] stream=data.getByteArray(v3?"Data":"BlockData");
        int cursor=0;
        for (int i=0;i<blocks.length;i++) {
            int shift=0, value=0, b;
            do {
                check(cursor<stream.length && shift<=14);
                b=stream[cursor++]&255;
                value|=(b&127)<<shift;
                shift+=7;
            } while ((b&128)!=0);
            check(value<palette.length);
            blocks[i]=value;
        }
        check(cursor==stream.length);
        return LitematicaSchematicCodec.encodeV6(w,h,d,List.of(palette),blocks,
                ExportMetadata.create("Schematic","","",root.getInt("DataVersion")));
    }
}
