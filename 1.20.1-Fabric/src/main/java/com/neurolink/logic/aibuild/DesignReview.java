package com.neurolink.logic.aibuild;

import com.neurolink.logic.aibuild.AiBuildRasterizer.BlockValidator;
import java.util.*;
import java.io.ByteArrayOutputStream;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

/** Relative geometric ranking. Aesthetic and intent checks remain with the model and the player. */
record DesignReview(int score,int writes,String summary,int[][] heights,int[][] front) {
    private static final BlockValidator<String> BLOCKS=new BlockValidator<>() {
        public String resolve(String raw) {
            var spec=AiBuildBlockFilter.parseBlockSpec(raw);
            if (spec==null || AiBuildBlockFilter.isBlacklistedBlockId(spec.blockId())) return null;
            return spec.blockId();
        }
        public String air() { return "minecraft:air"; }
        public boolean isAir(String value) { return value==null || AiBuildBlockFilter.isAirId(value); }
        public String idOf(String state) { return state; }
        public boolean matchesBlockId(String state,String spec) { return Objects.equals(state,resolve(spec)); }
    };

    static DesignReview evaluate(AiBuildPlan plan,int size,int cap) {
        var raster=AiBuildRasterizer.rasterize(plan,size,cap,BLOCKS,null);
        if (raster.truncatedBlocks()!=0 || raster.skippedInvalidBlocks()!=0 || raster.nonAirBounds()==null) return null;
        int[][] heights=new int[size][size],front=new int[size][size];
        Set<String> materials=new HashSet<>();
        int windows=0,lights=0,furniture=0;
        for (var op:raster.operations()) {
            String id=op.state();
            if (BLOCKS.isAir(id)) continue;
            heights[op.z()][op.x()]=Math.max(heights[op.z()][op.x()],op.y()+1);
            front[size-op.y()-1][op.x()]=Math.max(front[size-op.y()-1][op.x()],op.z()+1);
            materials.add(id);
            if (id.contains("glass")) windows++;
            if (id.contains("lantern")) lights++;
            if (id.contains("bed") || id.contains("bookshelf") || id.contains("barrel")
                    || id.contains("table") || id.contains("furnace") || id.contains("smoker")) furniture++;
        }
        Set<Integer> peaks=new HashSet<>(),depths=new HashSet<>();
        for (int x=0;x<size;x++) {
            int peak=0;
            for (int z=0;z<size;z++) peak=Math.max(peak,heights[z][x]);
            if (peak>0) peaks.add(peak);
        }
        for (int[] row:front) for (int d:row) if (d>0) depths.add(d);
        int score=Math.min(25,peaks.size()*6)+Math.min(25,depths.size()*5)+Math.min(15,materials.size()*2)
                +Math.min(15,windows)+Math.min(10,lights*3)+Math.min(10,furniture*2);
        String summary="Writes="+raster.operations().size()+", distinct column peaks="+peaks.size()+
                ", front depths="+depths.size()+", glass="+windows+", lights="+lights+", furniture="+furniture;
        return new DesignReview(score,raster.operations().size(),summary,heights,front);
    }

    String report() {
        StringBuilder out=new StringBuilder(summary);
        for (var view:List.of(heights,front)) {
            out.append(view==heights ? "\nTop (height):\n" : "\nSouth (depth):\n");
            for (int[] row:view) {
                for (int value:row) out.append(value==0 ? '.' : Character.forDigit(Math.min(35,value),36));
                out.append('\n');
            }
        }
        return out.toString();
    }

    /** Draw only abstract height/depth maps of the proposed design. No client pixels or world data. */
    byte[] diagram() {
        int n=heights.length;
        BufferedImage image=new BufferedImage(2*n*6,n*6,BufferedImage.TYPE_INT_RGB);
        for (int y=0;y<n*6;y++) for (int x=0;x<n*12;x++) {
            int v=(x<n*6 ? heights : front)[y/6][(x/6)%n];
            int light=v==0 ? 12 : 60+190*v/n;
            image.setRGB(x,y,light*0x010101);
        }
        try (var bytes=new ByteArrayOutputStream()) {
            if (ImageIO.write(image,"jpg",bytes)) return bytes.toByteArray();
        } catch (java.io.IOException ignored) { }
        return new byte[0];
    }
}
