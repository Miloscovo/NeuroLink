package com.neurolink.logic.aibuild;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Random;

/** Expand compact site requests into explicit v2 rooms before preview and export. */
final class SiteLayouts {
    static JsonObject expand(JsonObject root,int size) {
        if (!root.has("layoutType") || root.has("buildings")) return root;
        String layout=root.get("layoutType").getAsString();
        String use=root.has("use") ? root.get("use").getAsString() : "home";
        var parts=new JsonArray();
        switch (layout) {
            case "village" -> {
                int count=root.has("count") ? root.get("count").getAsInt() : 4;
                if (count<2 || count>(size>48?64:16)) throw new IllegalArgumentException();
                int columns=(int)Math.ceil(Math.sqrt(count));
                int rows=(count+columns-1)/columns;
                if (columns*10>size || rows*12>size) throw new IllegalArgumentException();
                String[] functions={use,"forge","library","tavern","kitchen","home"};
                String[] roofs={"hip","gable","mansard","gambrel","shed"};
                Random rng=new Random(root.has("seed")?root.get("seed").getAsLong():0);
                // Keep exported layouts identical across server size limits.
                int spacing=columns==2 ? 14 : columns>4 ? 15 : 12;
                if ((columns-1)*spacing+10>size) throw new IllegalArgumentException();
                for (int i=0;i<count;i++) {
                    if (count>16) {
                        int col=i%columns,row=i/columns;
                        boolean landmark=col==columns/2 && row==rows/2;
                        boolean upstairs=landmark || (col+row*2)%4==0;
                        int width=landmark ? 11 : upstairs ? 9 : 7+2*rng.nextInt(2);
                        int depth=upstairs ? 9 : 7+rng.nextInt(2);
                        int shift=col==columns-1 ? 0 : rng.nextInt(13-width);
                        int setback=rng.nextInt(10-depth);
                        String function=landmark ? "library" : functions[(i+row+rng.nextInt(2))%functions.length];
                        var house=room("plot"+i,1+col*spacing+shift,1+row*12+setback,width,depth,
                                landmark ? 4 : upstairs ? 2+rng.nextInt(2) : 1,i==0 ? use : function);
                        house.addProperty("roof",landmark ? "cone" : roofs[rng.nextInt(roofs.length)]);
                        parts.add(house);
                        continue;
                    }
                    var part=room("plot"+i,1+i%columns*spacing,1+i/columns*12,7,7+rng.nextInt(2),1,functions[i%functions.length]);
                    part.addProperty("roof",roofs[(i+rng.nextInt(2))%roofs.length]);
                    parts.add(part);
                }
            }
            case "court" -> {
                parts.add(room("hall",7,1,9,9,2,use));
                parts.add(wing("west","west",4,11,"library"));
                parts.add(wing("east","east",4,11,"kitchen"));
            }
            case "ell","tee","tower" -> {
                boolean tower=layout.equals("tower");
                parts.add(room("hall",1,1,11,11,tower?1:2,use));
                JsonObject wing=wing("annex","east",layout.equals("ell") ? 5 : 2,
                        layout.equals("ell")?9:7,"library");
                if (tower) {
                    wing.addProperty("width",9);
                    wing.addProperty("depth",9);
                    wing.addProperty("floors",3);
                    wing.addProperty("roof","cone");
                }
                parts.add(wing);
            }
            default -> throw new IllegalArgumentException("Unsupported layout");
        }
        root.add("buildings",parts);
        return root;
    }

    private static JsonObject room(String id,int x,int z,int width,int depth,int floors,String use) {
        JsonObject part=new JsonObject();
        part.addProperty("id",id);
        part.addProperty("x",x);
        part.addProperty("z",z);
        part.addProperty("width",width);
        part.addProperty("depth",depth);
        part.addProperty("floors",floors);
        part.addProperty("use",use);
        return part;
    }

    private static JsonObject wing(String id,String side,int offset,int depth,String use) {
        JsonObject part=room(id,1,1,7,depth,1,use);
        part.remove("x");
        part.remove("z");
        part.addProperty("attachTo","hall");
        part.addProperty("anchor",side);
        part.addProperty("offset",offset);
        return part;
    }
}
