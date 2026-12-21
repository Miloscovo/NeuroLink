package com.neurolink.logic.aibuild;

import com.google.gson.*;
import com.neurolink.config.NeuroLinkConfig;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class DesignWorkflowTest {
    private static final String HOUSE="""
        {"style":"modern","buildings":[{"id":"hall","use":"library","roof":"flat","floors":2}]}
        """;

    @Test void loopbackReviewAppliesAPatchAndPreservesFirstCandidate() throws Exception {
        var requests=new CopyOnWriteArrayList<String>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/v1/chat/completions",exchange->{
            try (exchange) {
                requests.add(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
                String answer=requests.size()==1 ? HOUSE : "{\"part\":0,\"changes\":{\"roof\":\"hip\"}}";
                String payload=new Gson().toJson(Map.of("choices",List.of(Map.of("message",Map.of("content",answer)))));
                byte[] response=payload.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type","application/json");
                exchange.sendResponseHeaders(200,response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.start();
        try {
            var cfg=new NeuroLinkConfig.AiBuilderConfig(true,"http://127.0.0.1:"+server.getAddress().getPort()+"/v1",
                    "","mock",15,24,80,12000,32,10,80,200,128,4,0,true,"",0);
            var result=DesignSession.generate(cfg,"Design variation 72/100. test","现代两层图书馆",
                    DesignSession.Quality.DETAIL,24,List.of(),Map.of(),()->true).get(10,TimeUnit.SECONDS);
            assertTrue(result.isSuccess(),result.errorMessage());
            var choices=DesignSession.candidates(result.content(),3);
            assertTrue(choices.stream().anyMatch(s->s.contains("\"hip\"")));
            assertTrue(choices.stream().anyMatch(s->s.contains("\"flat\"")));
            assertTrue(requests.size()>=2 && requests.size()<=4);
            assertTrue(requests.get(0).contains("\"temperature\":0.72"));
            assertTrue(requests.get(1).contains("image_url"));
        } finally { server.stop(0); }
    }

    @Test void variantsRespectMainHouseAndAddRequestedUse() {
        var base=JsonParser.parseString(HOUSE).getAsJsonObject().getAsJsonArray("buildings").get(0);
        for (int i=0;i<2;i++) {
            String recipe=DesignIntent.annex(HOUSE,Set.of("kitchen"),i);
            var rooms=JsonParser.parseString(recipe).getAsJsonObject().getAsJsonArray("buildings");
            assertEquals(base,rooms.get(0));
            assertEquals("kitchen",rooms.get(1).getAsJsonObject().get("use").getAsString());
            assertFalse(AiBuildDslParser.parse(recipe,24,80).isEmpty());
        }
    }

    @Test void upstairsFurnishingsAreIndependent() {
        String recipe=HOUSE.replace("\"library\"","\"tavern\",\"upperUse\":\"home\"");
        var plan=AiBuildDslParser.parse(LocalBlueprint.sanitize(recipe),24,80);
        var beds=plan.primitives().stream().filter(op->op instanceof AiBuildPlan.Fill f &&
                f.block().contains("_bed[")).map(op->((AiBuildPlan.Fill)op).from().y()).toList();
        assertEquals(List.of(6,6),beds);
    }

    @Test void preferencesAreBoundedIsolatedAndPersistent() {
        var journal=new PrintJournal(new NbtCompound());
        var owner=UUID.randomUUID();
        for (int i=0;i<12;i++) journal.rate(owner,HOUSE,1);
        var copy=new PrintJournal(journal.writeNbt(new NbtCompound()));
        assertEquals(4,copy.ratings(owner).get("modern"));
        assertTrue(copy.ratings(UUID.randomUUID()).isEmpty());
        var geometry=new DesignReview(65,1,"",new int[0][],new int[0][]);
        var needs=DesignIntent.needs("现代双层图书馆");
        var hit=DesignIntent.rank(geometry,HOUSE,needs,copy.ratings(owner));
        var miss=DesignIntent.rank(geometry,"{\"buildings\":[{}]}",needs,Map.of());
        assertTrue(hit.score()>miss.score());
        assertTrue(hit.summary().contains("missing requirements=[]"));
        copy.archive(owner,3,new AiSceneSummarizer.SceneSummary(7,7,7,false,1,null,List.of(),List.of(),List.of()));
        assertFalse(copy.precedent(owner,"#reference 4\nnew house").isBlank());
        assertEquals("",copy.precedent(owner,"new house"));
        assertEquals("",copy.precedent(UUID.randomUUID(),"#reference 4"));
    }

    @Test void scopedEditIsolatesNeighborAndDoesNotMoveTheHouse() {
        String raw="{\"style\":\"gothic\",\"buildings\":[{\"id\":\"east\",\"x\":3},{\"id\":\"west\"}]}";
        String response="{\"style\":\"modern\",\"buildings\":[{\"id\":\"west\",\"roof\":\"hip\"},{\"id\":\"east\",\"x\":7,\"roof\":\"flat\"}]}";
        var merged=JsonParser.parseString(LocalBlueprint.mergePart(raw,response,0)).getAsJsonObject();
        assertEquals("gothic",merged.get("style").getAsString());
        var parts=merged.getAsJsonArray("buildings");
        assertEquals(3,parts.get(0).getAsJsonObject().get("x").getAsInt());
        assertEquals("flat",parts.get(0).getAsJsonObject().get("roof").getAsString());
        assertFalse(parts.get(1).getAsJsonObject().has("roof"));
        assertEquals("",LocalBlueprint.mergePart(raw,response,5));
    }

    @Test void expansionIsClampedAndSynced() {
        var config=NeuroLinkConfig.parseJson("{\"abilities\":{\"virtualSpaceRadius\":500}}").config();
        var buf=new net.minecraft.network.PacketByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            config.toServerSyncSnapshot().writeToBuf(buf);
            assertEquals(224,NeuroLinkConfig.ServerSyncSnapshot.readFromBuf(buf).abilities().virtualSpaceRadius());
            assertEquals(0,buf.readableBytes());
        } finally { buf.release(); }
    }

    @Test void builtinsAndCustomModulesStayInBounds() {
        for (String name:List.of("apothecary","study","bakery","weaver","chapel","cartographer")) {
            assertFalse(Furnishings.forUse(name).isEmpty());
            var plan=AiBuildDslParser.parse(HOUSE.replace("library",name),24,80);
            assertFalse(plan.isEmpty(),name);
        }
        assertThrows(IllegalArgumentException.class,()->Furnishings.parse(JsonParser.parseString("[[0,0,0,\"tnt\"]]").getAsJsonArray()));
        assertThrows(IllegalArgumentException.class,()->Furnishings.parse(JsonParser.parseString("[[0,0,3,\"stone\"]]").getAsJsonArray()));
        assertTrue(Furnishings.describeMaterials(Set.of("test:oak_chair")).contains("furniture"));
    }

    @Test void concurrentProjectsAreDeterministicAndRespectBudget() throws Exception {
        var pool=Executors.newFixedThreadPool(4);
        try {
            var jobs=new ArrayList<Future<Integer>>();
            for (int i=0;i<16;i++) {
                int seed=i%4;
                jobs.add(pool.submit(()->{
                    var plan=AiBuildDslParser.parse("{\"layoutType\":\"village\",\"count\":64,\"seed\":"+seed+"}",128,80);
                    assertFalse(plan.isEmpty());
                    var report=DesignReview.evaluate(plan,128,65536);
                    assertNotNull(report);
                    assertTrue(report.writes()>12000);
                    assertNull(DesignReview.evaluate(plan,128,12000));
                    return plan.primitives().hashCode();
                }));
            }
            for (int i=0;i<jobs.size();i++) assertEquals(jobs.get(i%4).get(),jobs.get(i).get());
        } finally { pool.shutdownNow(); }
    }
}
