package com.neurolink.logic.aibuild;

import com.neurolink.logic.aibuild.AiBuildPlan.*;
import com.neurolink.logic.aibuild.ArchitectPlan.Room;
import java.util.*;

/** Occupancy check for v2 houses. Nodes are floor blocks with two clear cells above them. */
final class RoomAccess {
    private static final int[][] DIRS={{-1,0},{1,0},{0,1},{0,-1}};

    static boolean connected(Collection<Room> rooms,List<Primitive> primitives,int size) {
        Set<String> doors=new HashSet<>();
        for (Room r:rooms) if (r.parent().isEmpty()) doors.add(r.id());
        return connected(rooms,primitives,size,doors);
    }

    private static boolean interactive(String block) {
        return block.contains("_bed[part=foot") || block.contains("crafting_table") || block.contains("blast_furnace")
                || block.contains("smoker") || block.endsWith(":barrel") || block.contains("brewing_stand")
                || block.endsWith(":cartography_table") || block.endsWith(":loom");
    }

    static boolean connected(Collection<Room> rooms, List<Primitive> primitives, int size, Set<String> entrances) {
        byte[][][] grid=new byte[size][size+2][size];
        for (Primitive op:primitives) {
            if (op instanceof Fill fill) {
                LocalPos a=fill.from(), b=fill.to();
                byte state=fill.block().equals("minecraft:air") ? (byte)0 :
                        fill.block().contains("_stairs[") ? (byte)2 : interactive(fill.block()) ? (byte)3 : (byte)1;
                for (int x=a.x();x<=b.x();x++)
                    for (int y=a.y();y<=b.y();y++)
                        Arrays.fill(grid[x][y],a.z(),b.z()+1,state);
            } else if (op instanceof HollowBox box) {
                LocalPos a=box.from(),b=box.to();
                for (int y=a.y();y<=b.y();y++) {
                    for (int x=a.x();x<=b.x();x++) grid[x][y][a.z()]=grid[x][y][b.z()]=1;
                    for (int z=a.z();z<=b.z();z++) grid[a.x()][y][z]=grid[b.x()][y][z]=1;
                }
            } else if (op instanceof Door door) {
                LocalPos p=door.pos();
                grid[p.x()][p.y()][p.z()]=grid[p.x()][p.y()+1][p.z()]=0;
            }
        }
        Set<LocalPos> seen=new HashSet<>();
        ArrayDeque<LocalPos> queue=new ArrayDeque<>();
        for (Room r:rooms) {
            if (!entrances.contains(r.id())) continue;
            LocalPos start=new LocalPos(r.mid(),0,r.south()+1);
            if (!clear(grid,start)) return false;
            seen.add(start);
            queue.add(start);
        }
        while (!queue.isEmpty()) {
            LocalPos p=queue.remove();
            for (int[] dir:DIRS) for (int dy=-1;dy<=1;dy++) {
                int x=p.x()+dir[0], y=p.y()+dy, z=p.z()+dir[1];
                if (x<0 || x>=size || y<0 || y>=size || z<0 || z>=size) continue;
                if (dy>0 && grid[x][y][z]!=2) continue;
                if (dy<0 && grid[p.x()][p.y()][p.z()]!=2) continue;
                LocalPos next=new LocalPos(x,y,z);
                if (clear(grid,next) && seen.add(next)) queue.add(next);
            }
        }
        for (Room r:rooms) for (int y=0;y<r.top();y+=5) {
            if (!seen.contains(new LocalPos(r.mid(),y,r.z()+r.d()/2))) return false;
            for (int x=r.x()+1;x<r.east();x++) for (int z=r.z()+1;z<r.south();z++) {
                if (grid[x][y+1][z]!=3) continue;
                boolean reachable=false;
                for (int dx=-1;dx<=1;dx++) for (int dz=-1;dz<=1;dz++)
                    reachable|=seen.contains(new LocalPos(x+dx,y,z+dz));
                if (!reachable) return false;
            }
        }
        return true;
    }

    private static boolean clear(byte[][][] grid,LocalPos pos) {
        int x=pos.x(),y=pos.y(),z=pos.z();
        return grid[x][y][z]!=0 && grid[x][y+1][z]==0 && grid[x][y+2][z]==0;
    }
}
