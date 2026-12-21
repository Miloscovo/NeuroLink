package com.neurolink.logic.aibuild;

import java.util.ArrayList;
import java.util.List;

/** Player-owned remodel constraints. A model response cannot remove or expand them. */
public record EditRegion(List<Box> boxes) {
    public record Box(boolean locked,int x,int y,int z,int endX,int endY,int endZ) {
        boolean contains(int a,int b,int c) {
            return a>=x && a<=endX && b>=y && b<=endY && c>=z && c<=endZ;
        }
    }
    static final EditRegion ALL=new EditRegion(List.of());

    public static EditRegion parse(String prompt,int size) {
        List<Box> boxes=new ArrayList<>();
        for (String line:prompt.lines().toList()) {
            String s=line.strip();
            if (!s.startsWith("#lock") && !s.startsWith("#only")) continue;
            String[] fields=s.split("[,\\s]+");
            if (fields.length!=7 || boxes.size()>=8 || !(fields[0].equals("#lock") || fields[0].equals("#only")))
                throw new IllegalArgumentException();
            int[] v=new int[6];
            for (int i=0;i<6;i++) {
                v[i]=Integer.parseInt(fields[i+1]);
                if (v[i]<0 || v[i]>=size) throw new IllegalArgumentException();
            }
            boxes.add(new Box(fields[0].equals("#lock"),Math.min(v[0],v[3]),Math.min(v[1],v[4]),Math.min(v[2],v[5]),
                    Math.max(v[0],v[3]),Math.max(v[1],v[4]),Math.max(v[2],v[5])));
        }
        return boxes.isEmpty()?ALL:new EditRegion(List.copyOf(boxes));
    }

    boolean allows(int x,int y,int z) {
        boolean restricted=false, inside=false;
        for (var box:boxes) {
            if (box.locked()) {
                if (box.contains(x,y,z)) return false;
            } else {
                restricted=true;
                inside |= box.contains(x,y,z);
            }
        }
        return !restricted || inside;
    }

    String directives() {
        StringBuilder lines=new StringBuilder();
        for (Box box:boxes) lines.append(box.locked ? "#lock " : "#only ").append(box.x).append(' ')
                .append(box.y).append(' ').append(box.z).append(' ').append(box.endX).append(' ')
                .append(box.endY).append(' ').append(box.endZ).append('\n');
        return lines.toString();
    }
}
