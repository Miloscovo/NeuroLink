package com.neurolink.logic.aibuild;

import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import com.neurolink.logic.aibuild.AiBuildPlan.*;

import java.util.*;

/** Bounded v2 compiler. Coordinates are inclusive. Each wing shares one wall with its parent. */
final class ArchitectPlan {
    record Palette(String wall, String post, String floor, String roof, String trim) {
        static Palette of(String style) {
            return switch (style) {
                case "modern" -> new Palette("white_concrete","gray_concrete","smooth_stone","smooth_quartz","quartz_slab");
                case "cyberpunk" -> new Palette("gray_concrete","black_concrete","polished_andesite","cyan_concrete","polished_blackstone_slab");
                case "chinese" -> new Palette("white_terracotta","red_concrete","polished_andesite","deepslate_tiles","dark_oak_slab");
                case "japanese" -> new Palette("white_terracotta","stripped_dark_oak_log","birch_planks","stone_bricks","spruce_slab");
                case "gothic" -> new Palette("stone_bricks","polished_basalt","polished_andesite","deepslate_tiles","stone_brick_slab");
                case "industrial" -> new Palette("bricks","polished_blackstone","smooth_stone","cut_copper","brick_slab");
                case "fantasy" -> new Palette("calcite","stripped_cherry_log","cherry_planks","purpur_block","cherry_slab");
                case "village" -> new Palette("white_terracotta","oak_log","oak_planks","spruce_planks","oak_slab");
                default -> new Palette("white_terracotta","stripped_spruce_log","oak_planks","deepslate_tiles","spruce_slab");
            };
        }
    }
    record Room(String id, int x, int z, int w, int d, int floors, String roof, String use, String parent) {
        int east() { return x+w-1; }
        int south() { return z+d-1; }
        int top() { return floors*5; }
        int mid() { return x+w/2; }
    }
    private final List<Primitive> ops = new ArrayList<>();
    private final Map<String, Room> rooms = new LinkedHashMap<>();
    private final int size;
    private final Palette p;
    private final boolean interior, landscape;
    private final Random rng;
    private final String style;
    private final Set<LocalPos> circulation = new HashSet<>();

    private ArchitectPlan(JsonObject root, int size) {
        this.size = size;
        style = text(root,"style","medieval");
        p = Palette.of(style);
        interior = !root.has("interior") || root.get("interior").getAsBoolean();
        landscape = !root.has("landscape") || root.get("landscape").getAsBoolean();
        rng = new Random(root.has("seed") ? root.get("seed").getAsLong() : 0L);
    }

    static List<Primitive> compile(JsonObject root, int size, int limit) {
        var design = new ArchitectPlan(root, size);
        var parts = root.getAsJsonArray("buildings");
        require(parts != null && !parts.isEmpty() && parts.size() <= Math.min(size>48?64:16, limit));
        require(design.solve(parts,0));
        for (JsonElement element:parts) {
            var obj=element.getAsJsonObject();
            if (obj.has("upperUse")) design.upperUses.put(text(obj,"id","main"),text(obj,"upperUse","home"));
        }
        for (Room room:design.rooms.values()) {
            if (!room.parent.isEmpty()) continue;
            Room entrance=room;
            for (Room child:design.rooms.values()) {
                if (child.parent.equals(entrance.id) && child.z==entrance.south()) entrance=child;
            }
            design.entrances.add(entrance.id);
        }
        long volume=0;
        for (Room r:design.rooms.values()) {
            require(r.w<=48 && r.d<=48);
            volume+=(long)(r.w+2)*(r.d+2)*(r.top()+Math.max(r.w,r.d)+1);
        }
        require(volume<=350000);
        if (design.landscape) design.paths();
        design.rooms.values().stream().sorted(Comparator.comparingInt(Room::top)).forEach(design::shell);
        for (Room room : design.rooms.values()) design.details(room);
        for (Room room : design.rooms.values()) design.connect(room);
        require(RoomAccess.connected(design.rooms.values(),design.ops,size,design.entrances));
        return design.ops;
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Invalid building geometry");
    }

    private static String text(JsonObject o, String key, String fallback) {
        return o.has(key) ? o.get(key).getAsString() : fallback;
    }

    private static int number(JsonObject o, String key, int fallback, int min, int max) {
        int n = o.has(key) ? o.get(key).getAsBigDecimal().intValueExact() : fallback;
        require(n >= min && n <= max);
        return n;
    }

    private final Map<String,String> upperUses=new HashMap<>();
    private final Set<String> entrances=new HashSet<>();
    private int attempts;

    /** Bound search cost even if mutually incompatible wings exhaust the available walls. */
    private boolean solve(com.google.gson.JsonArray parts,int index) {
        if (index==parts.size()) return true;
        JsonObject o=parts.get(index).getAsJsonObject();
        String anchor=text(o,"anchor","east");
        String[] sides=anchor.equals("auto") ? new String[]{"east","west","north","south"} : new String[]{anchor};
        boolean flexible=anchor.equals("auto") || (o.has("attachTo") && !o.has("offset"));
        for (String side:sides) {
            int start=number(o,"offset",0,-48,48);
            for (int step=0;step<(flexible?97:1);step++) {
                if (++attempts>1500) return false;
                int offset=start+(step%2==1 ? (step+1)/2 : -step/2);
                Room room;
                try { room=place(o,side,offset); }
                catch (IllegalArgumentException invalid) { continue; }
                rooms.put(room.id,room);
                if (solve(parts,index+1)) return true;
                rooms.remove(room.id);
            }
        }
        return false;
    }

    private Room place(JsonObject o,String side,int offset) {
        String id = text(o,"id","main");
        require(!id.isBlank() && id.length() <= 48 && !rooms.containsKey(id));
        String parent = text(o,"attachTo","");
        Room base = rooms.get(parent);
        require(parent.isEmpty() || base != null);
        int w = number(o,"width",base == null ? 11 : 7,7,size);
        int d = number(o,"depth",base == null ? 11 : 7,7,size);
        int floors = number(o,"floors",1,1,6);
        require(floors == 1 || (w >= 9 && d >= 9));
        int x = number(o,"x",2,1,size-1);
        int z = number(o,"z",2,1,size-1);
        if (base != null) {
            if (side.equals("east") || side.equals("west")) {
                require(offset>=5-d && offset<=base.d-5);
                x=side.equals("east") ? base.east() : base.x-w+1;
                z=base.z+offset;
            } else {
                require(side.equals("north") || side.equals("south"));
                require(offset>=5-w && offset<=base.w-5);
                z=side.equals("south") ? base.south() : base.z-d+1;
                x=base.x+offset;
            }
        }
        String defaultRoof = switch (style) {
            case "modern","cyberpunk" -> "flat";
            case "chinese","japanese" -> "curved";
            case "gothic" -> "mansard";
            default -> "gable";
        };
        Room r = new Room(id,x,z,w,d,floors,text(o,"roof",defaultRoof),text(o,"use","home"),parent);
        require(x >= 1 && z >= 1 && r.east()+1 < size && r.south()+2 < size && r.top() < size);
        for (Room other : rooms.values()) {
            if (other == base) continue;
            require(r.east()+2 < other.x || other.east()+2 < x || r.south()+2 < other.z || other.south()+2 < z);
        }
        return r;
    }

    private void fill(int x,int y,int z,int a,int b,int c,String block) {
        require(x>=0 && y>=0 && z>=0 && x<=a && y<=b && z<=c && a<size && b<size && c<size);
        ops.add(new Fill(new LocalPos(x,y,z),new LocalPos(a,b,c),block.contains(":")?block:"minecraft:"+block));
    }
    private void at(int x,int y,int z,String block) { fill(x,y,z,x,y,z,block); }

    private boolean modern() { return style.equals("modern") || style.equals("cyberpunk"); }
    private boolean eastern() { return style.equals("japanese") || style.equals("chinese"); }

    /** Project local bay coordinates onto each exterior. Keep the front door bay clear. */
    private void facade(Room r,int y,boolean alongX,int wall,int out) {
        int length=alongX ? r.w : r.d;
        boolean front=alongX && out==1 && entrances.contains(r.id);
        int start=alongX ? r.x : r.z;
        for (int i=0;i<length;i++) {
            int x=alongX ? start+i : wall, z=alongX ? wall : start+i;
            int ex=alongX ? x : x+out, ez=alongX ? z+out : z;
            boolean edge=i==0 || i==length-1;
            boolean entry=front && y==0 && Math.abs(i-length/2)<=1;
            String beam=p.post;
            if (beam.endsWith("_log")) beam+="[axis="+(alongX?"x":"z")+"]";
            at(x,y+4,z,beam);
            at(ex,y+4,ez,modern() ? p.wall : beam);
            if (edge || (eastern() && i%4==0 && !entry)) {
                fill(x,y+1,z,x,y+4,z,p.post);
                fill(ex,y+1,ez,ex,y+4,ez,p.post);
                at(ex,y,ez,modern() ? "smooth_stone" : "stone_bricks");
                continue;
            }
            if (entry) continue;
            if (modern()) {
                if (i==length-2 || i==length/2) {
                    fill(x,y+1,z,x,y+3,z,p.post);
                    if (style.equals("cyberpunk")) fill(ex,y+1,ez,ex,y+3,ez,"sea_lantern");
                } else {
                    fill(x,y+1,z,x,y+3,z,"light_blue_stained_glass");
                    at(ex,y,ez,"smooth_quartz");
                }
            } else if (eastern()) {
                at(x,y+1,z,p.post);
                fill(x,y+2,z,x,y+3,z,i%2==1 ? "birch_trapdoor[open=true,facing="+
                        (alongX?(out>0?"north":"south"):(out>0?"west":"east"))+"]" : "white_stained_glass");
                at(ex,y+1,ez,p.trim+"[type=top]");
                if (y>0) at(ex,y,ez,"deepslate_tile_slab");
            } else {
                boolean window=(front && length==7 && y==0) || i%4==2 || (i%4==3 && i<length-2);
                if (i%4==0 && i<length-2) fill(ex,y+1,ez,ex,y+3,ez,p.post);
                if (window) {
                    String glass=style.equals("gothic") ? "purple_stained_glass" : "cyan_stained_glass";
                    fill(x,y+2,z,x,y+3,z,glass);
                    at(ex,y+1,ez,p.trim+"[type=top]");
                    if (rng.nextInt(4)==0) at(ex,y+2,ez,"potted_fern");
                } else if (i%4==1 && i+1<length-1) {
                    fill(ex,y+2,ez,ex,y+3,ez,"spruce_trapdoor[open=true,facing="+
                            (alongX?(out>0?"south":"north"):(out>0?"east":"west"))+"]");
                }
                if (y==0) at(x,1,z,rng.nextInt(5)==0 ? "cobblestone" : "stone_bricks");
            }
        }
    }

    /** Walkways meet on one lane in front of the southernmost entrance. */
    private void paths() {
        var entries=rooms.values().stream().filter(room->entrances.contains(room.id)).toList();
        if (entries.size()>1) {
            connectEntries(entries);
            return;
        }
        int lane=Math.min(size-1,entries.stream().mapToInt(Room::south).max().orElse(0)+5);
        int first=size, last=0;
        for (Room room:entries) {
            int m=room.mid();
            first=Math.min(first,m);
            last=Math.max(last,m);
            for (int z=room.south()+3;z<=lane;z++) {
                for (int x=m-1;x<=m+1;x++) {
                    at(x,0,z,modern() ? "smooth_stone" : rng.nextInt(5)==0 ? "andesite" : "stone_bricks");
                }
                for (int x:new int[]{m-2,m+2}) {
                    at(x,0,z,"grass_block");
                    at(x,1,z,z==lane ? "potted_poppy" : "azalea");
                }
            }
        }
        fill(first,0,lane,last,0,lane,modern() ? "smooth_stone" : "stone_bricks");
    }

    /** Breadth-first search for a route to the nearest existing road, keeping porches and walls intact. */
    private void connectEntries(List<Room> entries) {
        boolean[] blocked=new boolean[size*size], road=new boolean[size*size];
        for (Room r:rooms.values()) {
            for (int z=r.z-1;z<=r.south()+1;z++)
                for (int x=r.x-1;x<=r.east()+1;x++) blocked[z*size+x]=true;
        }
        int[] previous=new int[size*size];
        for (Room room:entries) {
            int start=(room.south()+2)*size+room.mid();
            if (room==entries.get(0)) { road[start]=true; continue; }
            Arrays.fill(previous,-1);
            ArrayDeque<Integer> open=new ArrayDeque<>();
            open.add(start);
            previous[start]=start;
            int found=-1;
            while (!open.isEmpty()) {
                int cell=open.remove();
                if (road[cell]) { found=cell; break; }
                for (int next:new int[]{cell+1,cell-1,cell+size,cell-size}) {
                    if (next<0 || next>=blocked.length || blocked[next] || previous[next]!=-1 ||
                            Math.abs(next%size-cell%size)>1) continue;
                    previous[next]=cell;
                    open.add(next);
                }
            }
            require(found>=0);
            while (found!=start) {
                road[found]=true;
                found=previous[found];
            }
            road[start]=true;
        }
        for (int i=0;i<road.length;i++) if (road[i])
            at(i%size,0,i/size,modern() ? "smooth_stone" : rng.nextBoolean() ? "andesite" : "stone_bricks");
    }

    private void shell(Room r) {
        int x=r.x, z=r.z, a=r.east(), b=r.south();
        boolean west=false, east=false,north=false,south=false;
        for (Room other:rooms.values()) {
            if (other==r || other.east()<x || other.x>a) continue;
            north|=other.south()==z;
            south|=other.z==b;
        }
        for (Room other:rooms.values()) {
            if (other==r || other.south()<z || other.z>b) continue;
            west |= other.east()==x;
            east |= other.x==a;
        }
        fill(x,0,z,a,0,b,modern() ? "smooth_stone" : "stone_bricks");
        for (int y=0;y<r.top();y+=5) {
            fill(x+1,y,z+1,a-1,y,b-1,p.floor);
            ops.add(new HollowBox(new LocalPos(x,y+1,z),new LocalPos(a,y+4,b),"minecraft:"+p.wall,null,null));
            if (!north) facade(r,y,true,z,-1);
            if (!south) facade(r,y,true,b,1);
            if (!west) facade(r,y,false,x,-1);
            if (!east) facade(r,y,false,a,1);
            for (Room other:rooms.values()) {
                if (other==r || y<other.top()) continue;
                if (other.east()!=x && other.x!=a) continue;
                int side=other.east()==x ? x : a;
                for (int k=z+2;k<=b-2;k+=3) {
                    fill(side,y+2,k,side,y+3,k,modern() ? "light_blue_stained_glass" : "cyan_stained_glass");
                }
                fill(side,y+4,z,side,y+4,b,p.post);
            }
        }
        RoofProfiles.build(r,p,Math.min(size,48),ops,west,east,north,south);
        if ((r.use.equals("forge") || r.use.equals("tavern")) && !modern()) {
            int cap=Math.min(size-2,r.top()+5);
            if (cap>r.top()) {
                fill(x+2,r.top(),z+1,x+3,cap,z+1,"bricks");
                fill(x+2,cap+1,z+1,x+3,cap+1,z+1,"stone_brick_slab");
            }
        }
    }

    private void details(Room r) {
        int x=r.x, a=r.east(), z=r.z, b=r.south();
        for (int y=0;y<r.top();y+=5) {
            String use=y==0?r.use:upperUses.getOrDefault(r.id,r.use);
            at(r.mid(),y+4,z+2,"sea_lantern");
            if (interior) {
                String furnishing = switch (use) {
                    case "forge" -> "blast_furnace[facing=west]";
                    case "library" -> "bookshelf";
                    case "tavern" -> "barrel";
                    case "kitchen" -> "smoker[facing=west]";
                    default -> "crafting_table";
                };
                var module=Furnishings.forUse(use);
                if (module.isEmpty()) fill(a-1,y+1,z+1,a-1,y+1,z+2,furnishing);
                else for (var cell:module)
                    at(a-1-cell.x(),y+1+cell.y(),z+1+cell.z(),cell.block());
                if (module.isEmpty() && use.equals("library")) fill(a-1,y+2,z+1,a-1,y+3,z+2,"bookshelf");
                at(a-2,y+1,b-2,"oak_fence");
                at(a-2,y+2,b-2,"oak_pressure_plate");
                at(a-1,y+1,b-2,"spruce_stairs[facing=east]");
                if (use.equals("home")) {
                    at(x+(r.floors>1?3:2),y+1,z+1,"red_bed[part=foot,facing=south]");
                    at(x+(r.floors>1?3:2),y+1,z+2,"red_bed[part=head,facing=south]");
                }
            }
            if (interior && r.w>=11) {
                // Two seating bays with a clear center aisle and a two-block stair landing.
                if (Furnishings.forUse(use).isEmpty()) fill(a-3,y+1,z+1,a-2,y+2,z+1,"bookshelf");
                fill(a-3,y+1,b-1,a-2,y+1,b-1,modern() ? "quartz_stairs[facing=south]" : "spruce_stairs[facing=south]");
                at(a-3,y+1,b-2,"oak_fence");
                at(a-3,y+2,b-2,"oak_pressure_plate");
                at(a-2,y+1,b-3,"spruce_stairs[facing=north]");
                if (r.w>=13) {
                    fill(x+3,y+1,b-1,x+4,y+1,b-1,"birch_stairs[facing=south]");
                    at(x+3,y+1,b-3,"barrel");
                    at(x+3,y+2,b-3,"potted_fern");
                    at(x+4,y+1,b-2,"birch_slab");
                    fill(r.mid()+1,y+1,z+1,r.mid()+1,y+2,z+1,"bookshelf");
                    at(r.mid()+2,y+1,z+1,"barrel");
                    at(r.mid()+2,y+2,z+1,"lantern");
                }
            }
            if (interior && r.w>=11 && r.d>=11) {
                int divider=z+4;
                fill(x+2,y+1,divider,a-1,y+4,divider,p.wall);
                fill(r.mid()-1,y+1,divider,r.mid()+1,y+3,divider,"air");
                for (int col:new int[]{r.mid()-2,r.mid()+2}) fill(col,y+1,divider,col,y+4,divider,p.post);
                fill(a-2,y+1,divider+1,a-2,y+2,divider+1,"bookshelf");
                at(r.mid(),y+4,b-2,"sea_lantern");
                if (use.equals("tavern")) {
                    fill(x+3,y+1,b-3,x+3,y+1,b-1,"spruce_planks");
                    at(x+3,y+2,b-1,"lantern");
                }
            }
            if (y+5<r.top()) {
                // Keep successive flights parallel for headroom above every tread.
                for (int i=0;i<5;i++) {
                    int k=b-2-i;
                    fill(x+1,y+i+1,k,x+1,y+i+3,k,"air");
                    at(x+1,y+i+1,k,"spruce_stairs[facing=north]");
                }
            }
        }
        if (entrances.contains(r.id)) {
            int m=r.mid();
            fill(m-1,0,b+1,m+1,0,b+2,modern() ? "smooth_quartz" : "stone_bricks");
            fill(m-1,3,b+1,m+1,3,b+2,p.trim+"[type=top]");
            for (int col : new int[]{m-1,m+1}) {
                at(col,1,b+1,modern() ? p.post : "stone_bricks");
                at(col,2,b+1,modern() ? "sea_lantern" : "lantern");
            }
            if (r.floors>=2 && (modern() || r.use.equals("tavern"))) {
                String rail=modern() ? "light_gray_stained_glass" : "spruce_fence";
                fill(m-2,5,b+1,m+2,5,b+2,modern() ? "smooth_quartz" : p.floor);
                fill(m-2,6,b+2,m+2,6,b+2,rail);
                for (int col:new int[]{m-2,m+2}) at(col,6,b+1,rail);
                fill(m,6,b+1,m,7,b+1,"air");
                ops.add(new Door(new LocalPos(m,6,b),"south","minecraft:oak_door"));
            }
            if (landscape) for (int col : new int[]{x+1,a-1}) {
                at(col,0,b+2,"mossy_cobblestone");
                at(col,1,b+2,"oak_leaves[persistent=true]");
            }
        }
    }

    private void connect(Room r) {
        if (entrances.contains(r.id)) {
            ops.add(new Door(new LocalPos(r.mid(),1,r.south()),"south","minecraft:spruce_door"));
        }
        if (r.parent.isEmpty()) return;
        Room base=rooms.get(r.parent);
        if (base.south()==r.z || r.south()==base.z) {
            int wall=Math.max(base.z,r.z);
            int lo=Math.max(base.x,r.x)+2,hi=Math.min(base.east(),r.east())-2;
            int col=(lo+hi)/2;
            Room south=base.z==wall ? base : r;
            int bed=south.x+(south.floors>1?3:2);
            if (interior && south.use.equals("home") && col==bed && lo<hi) col=col<hi?col+1:col-1;
            require(circulation.add(new LocalPos(col,1,wall)));
            fill(col,1,wall-2,col,3,wall+2,"air");
            return;
        }
        int wall = Math.max(base.x,r.x);
        int k = (Math.max(base.z,r.z)+Math.min(base.south(),r.south()))/2;
        // Keep passages away from corner furniture and the stair run.
        Room right = base.x==wall ? base : r;
        Room left = right==base ? r : base;
        for (int candidate=Math.max(base.z,r.z)+1;candidate<Math.min(base.south(),r.south());candidate++) {
            if (right.floors>1 && candidate>=right.south()-6 && candidate<=right.south()-2) continue;
            if (candidate>left.z+2 && candidate!=left.south()-2) { k=candidate; break; }
        }
        require(right.floors==1 || k<right.south()-6 || k>right.south()-2);
        require(circulation.add(new LocalPos(wall,1,k)));
        fill(wall-1,1,k,wall+1,3,k,"air");
    }
}
