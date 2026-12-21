package com.neurolink.logic.aibuild;

import com.neurolink.logic.aibuild.AiBuildPlan.*;
import com.neurolink.logic.aibuild.ArchitectPlan.*;
import java.util.List;

/** Height fields above a solid ceiling. Merge contiguous equal-height tiles into strips. */
final class RoofProfiles {
    static void build(Room room, Palette p, int size, List<Primitive> out, boolean west, boolean east, boolean north, boolean south) {
        int x=room.x(), z=room.z(), a=room.east(), b=room.south(), y=room.top();
        out.add(new Fill(new LocalPos(x,y,z),new LocalPos(a,y,b),"minecraft:"+p.floor()));
        if (room.roof().equals("gable") && !north && !south) {
            if (y+(room.d()+1)/2 >= size) throw new IllegalArgumentException("Roof too tall");
            out.add(new GableRoof(new LocalPos(x,y,z-1),new LocalPos(a,y+(room.d()+1)/2,b+1),
                    "x","minecraft:"+stairs(p.roof()),"minecraft:"+p.roof(),!west && !east));
            return;
        }
        for (int k=north?z:z-1;k<=(south?b:b+1);k++) {
            int start=west ? x : x-1;
            int last=east ? a : a+1;
            while (start<=last) {
                int h=height(room,start,k);
                if (y+h>=size) throw new IllegalArgumentException("Roof too tall");
                int end=start;
                while (end<last && height(room,end+1,k)==h) end++;
                out.add(new Fill(new LocalPos(start,y,k),new LocalPos(end,y+h,k),"minecraft:"+p.roof()));
                start=end+1;
            }
        }
    }

    private static String stairs(String material) {
        return switch (material) {
            case "smooth_quartz" -> "smooth_quartz_stairs";
            case "stone_bricks" -> "stone_brick_stairs";
            case "cut_copper" -> "cut_copper_stairs";
            case "spruce_planks" -> "spruce_stairs";
            case "purpur_block" -> "purpur_stairs";
            case "cyan_concrete" -> "polished_blackstone_stairs";
            default -> "deepslate_tile_stairs";
        };
    }

    private static int height(Room r,int x,int z) {
        int u=x-r.x()+1, v=z-r.z()+1;
        int dx=Math.min(u,r.w()+1-u), dz=Math.min(v,r.d()+1-v);
        int edge=Math.min(dx,dz), radius=(Math.min(r.w(),r.d())+1)/2;
        double a=2.0*u/(r.w()+1)-1, b=2.0*v/(r.d()+1)-1;
        double dist=Math.sqrt(a*a+b*b);
        return switch (r.roof()) {
            case "gable" -> dz;
            case "flat" -> edge==0 ? 1 : 0;
            case "hip" -> edge;
            case "cross_gable" -> Math.max(dx,dz);
            case "gambrel" -> dz+Math.min(2,dz);
            case "mansard" -> Math.min(edge*2,4);
            case "pyramid" -> (int)Math.round(radius*(1-Math.max(Math.abs(a),Math.abs(b))));
            case "cone" -> (int)Math.round(radius*1.5*Math.max(0,1-dist));
            case "dome" -> (int)Math.round(radius*Math.sqrt(Math.max(0,1-dist*dist)));
            case "curved" -> dz*dz/Math.max(1,r.d()+1)+(dx==0 ? 1 : 0)+(dz==(r.d()+1)/2 ? 1 : 0);
            case "shed" -> v/2;
            case "butterfly" -> (r.d()+1)/2-dz;
            default -> throw new IllegalArgumentException("Unknown roof profile");
        };
    }
}
