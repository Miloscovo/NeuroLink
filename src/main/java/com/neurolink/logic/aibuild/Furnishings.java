package com.neurolink.logic.aibuild;

import com.google.gson.*;
import com.neurolink.NeuroLinkMod;
import com.neurolink.logic.litematica.LitematicaSchematicCodec;
import com.neurolink.logic.litematica.StructureImport;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Server-owned modules, measured inward from the north-east interior corner. */
public final class Furnishings {
    record Cell(int x,int y,int z,String block) {}
    private static volatile Map<String,List<Cell>> modules=builtins();

    private static Map<String,List<Cell>> builtins() {
        Map<String,List<Cell>> result=new TreeMap<>();
        try (var in=Furnishings.class.getResourceAsStream("/assets/neurolink/furnishings.json")) {
            if (in!=null) JsonParser.parseString(new String(in.readAllBytes(),StandardCharsets.UTF_8))
                    .getAsJsonObject().entrySet().forEach(e->result.put(e.getKey(),parse(e.getValue().getAsJsonArray())));
        } catch (IOException e) { throw new UncheckedIOException(e); }
        return Collections.unmodifiableMap(result);
    }

    static List<Cell> parse(JsonArray data) {
        if (data.isEmpty() || data.size()>18) throw new IllegalArgumentException();
        var cells=new ArrayList<Cell>();
        for (var item:data) {
            var a=item.getAsJsonArray();
            int x=a.get(0).getAsBigDecimal().intValueExact(),y=a.get(1).getAsBigDecimal().intValueExact();
            int z=a.get(2).getAsBigDecimal().intValueExact();
            var spec=AiBuildBlockFilter.parseBlockSpec(a.get(3).getAsString());
            if (x<0 || x>1 || y<0 || y>2 || z<0 || z>2 || spec==null ||
                    AiBuildBlockFilter.isBlacklistedBlockId(spec.blockId())) throw new IllegalArgumentException();
            cells.add(new Cell(x,y,z,spec.toStateString()));
        }
        return List.copyOf(cells);
    }

    static List<Cell> read(Path file) throws IOException {
        if (Files.size(file)>131072) throw new IOException();
        if (file.toString().endsWith(".json")) return parse(JsonParser.parseString(Files.readString(file)).getAsJsonArray());
        try (var in=Files.newInputStream(file)) {
            var raw=StructureImport.normalize(file.toString(),LitematicaSchematicCodec.readCompressedSafe(in));
            var model=LitematicaSchematicCodec.decode(raw,AiBuildBlockFilter::isBlacklistedBlockId,3,18).schematic();
            if (model==null || model.width()>2) throw new IOException();
            var result=new ArrayList<Cell>();
            for (int x=0;x<model.width();x++) for (int y=0;y<model.height();y++) for (int z=0;z<model.depth();z++) {
                var entry=model.entryAt(x,y,z);
                if (!AiBuildBlockFilter.isAirId(entry.id())) result.add(new Cell(model.width()-1-x,y,z,
                        new AiBuildBlockFilter.BlockSpec(entry.id(),entry.properties()).toStateString()));
            }
            if (result.isEmpty()) throw new IOException();
            return List.copyOf(result);
        }
    }

    public static void reload(Path dir) {
        var loaded=new TreeMap<>(builtins());
        if (Files.isDirectory(dir)) try (var files=Files.list(dir)) {
            var validator=AiBuildBlockFilter.minecraftValidator();
            for (Path path:files.filter(p->p.getFileName().toString().matches("[a-z0-9_]{1,32}\\.(json|nbt)"))
                    .sorted().limit(48).toList()) {
                try {
                    var cells=read(path);
                    if (cells.stream().anyMatch(c->validator.resolve(c.block)==null)) throw new IOException();
                    loaded.put(path.getFileName().toString().split("\\.")[0],cells);
                } catch (IOException | RuntimeException invalid) {
                    NeuroLinkMod.LOGGER.warn("Skipped invalid furnishing {}",path);
                }
            }
        } catch (IOException unavailable) { NeuroLinkMod.LOGGER.warn("Could not read {}",dir); }
        modules=Collections.unmodifiableMap(loaded);
    }

    static List<Cell> forUse(String use) { return modules.getOrDefault(use,List.of()); }
    static String names() { return String.join(", ",modules.keySet()); }

    static String describeMaterials(Set<String> ids) {
        Map<String,List<String>> roles=new TreeMap<>();
        for (String id:ids) {
            String path=id.substring(id.indexOf(':')+1);
            String role=path.matches(".*(light|lamp|lantern|glow).*") ? "lighting" :
                    path.matches(".*(glass|window|pane).*") ? "glazing" :
                    path.matches(".*(stairs|slab|shingle|roof).*") ? "roof and trim" :
                    path.matches(".*(seat|chair|desk|table|shelf|sofa).*") ? "furniture" :
                    path.matches(".*(brick|stone|wood|plank|log|concrete).*") ? "structure" : "other";
            roles.computeIfAbsent(role,k->new ArrayList<>()).add(id);
        }
        return roles.toString();
    }
}
