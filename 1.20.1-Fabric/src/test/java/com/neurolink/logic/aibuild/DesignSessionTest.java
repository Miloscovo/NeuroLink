package com.neurolink.logic.aibuild;

import com.neurolink.logic.aibuild.AiBuilderHttpClient.*;
import com.neurolink.logic.aibuild.DesignSession.Quality;
import org.junit.jupiter.api.Test;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class DesignSessionTest {
    private static final String DESIGN="{\"version\":2,\"buildings\":[{}]}";
    private static CompletableFuture<ApiResult> success(String data) {
        return CompletableFuture.completedFuture(new ApiResult(Status.SUCCESS,200,data,""));
    }

    @Test void referencesFollowRequestAndSiteSize() {
        assertTrue(AiBuildPrompts.referenceFor("建造现代别墅",24).contains("modern"));
        assertTrue(AiBuildPrompts.referenceFor("forge",24).contains("industrial"));
        assertEquals("",AiBuildPrompts.referenceFor("日式",12));
    }

    @Test void namedLayoutsArePortableAndConnected() {
        for (String key:java.util.List.of("ell","tee","tower","court","village")) {
            String request="{\"layoutType\":\""+key+"\"}";
            var plan=AiBuildDslParser.parse(request,24,80);
            assertFalse(plan.isEmpty(),key);
            assertEquals(plan,AiBuildDslParser.parse(LocalBlueprint.sanitize(request),24,80));
            assertNotNull(DesignReview.evaluate(plan,24,12000));
        }
        String large="{\"layoutType\":\"village\",\"count\":16}";
        assertTrue(AiBuildDslParser.parse(large,24,80).isEmpty());
        assertFalse(AiBuildDslParser.parse(large,48,80).isEmpty());
    }

    @Test void bundledRecipesPassAccessAndBudgetChecks() throws Exception {
        for (String file:java.util.List.of("forge","inn","villa","shrine")) {
            String raw=java.nio.file.Files.readString(java.nio.file.Path.of("examples/blueprints/"+file+".nlbuild"));
            var plan=AiBuildDslParser.parse(LocalBlueprint.sanitize(raw),24,80);
            assertFalse(plan.isEmpty(),file);
            var review=DesignReview.evaluate(plan,24,12000);
            assertNotNull(review);
            assertTrue(review.report().contains("South (depth)"));
            assertTrue(review.diagram().length>0);
            assertNull(DesignReview.evaluate(plan,24,64));
        }
    }

    @Test void blockedStairOrEntranceRejectsPlan() {
        var room=new ArchitectPlan.Room("main",1,1,9,9,2,"flat","home","");
        var raw=com.google.gson.JsonParser.parseString("""
                {"buildings":[{"x":1,"z":1,"width":9,"depth":9,"floors":2}]}
                """).getAsJsonObject();
        var ops=ArchitectPlan.compile(raw,24,80);
        assertTrue(RoomAccess.connected(java.util.List.of(room),ops,24));
        ops.removeIf(op->op instanceof AiBuildPlan.Fill fill && fill.block().contains("stairs[facing=north]"));
        assertFalse(RoomAccess.connected(java.util.List.of(room),ops,24));
    }

    @Test void failedReviewPreservesOriginal() throws Exception {
        AtomicInteger calls=new AtomicInteger();
        var result=DesignSession.run(Quality.DETAIL,24,80,"home",prompt->
                calls.incrementAndGet()==1 ? success(DESIGN) : CompletableFuture.failedFuture(new RuntimeException()));
        assertEquals(DESIGN,DesignSession.candidates(result.get(2,TimeUnit.SECONDS).content(),3).get(0));
        assertEquals(2,calls.get());
    }
    @Test void usageAndEnergyAreBounded() {
        var usage=new DesignUsage();
        var player=java.util.UUID.randomUUID();
        assertTrue(usage.take(player,1));
        assertFalse(usage.take(player,1));
        assertTrue(usage.take(java.util.UUID.randomUUID(),1));
        var config=com.neurolink.config.NeuroLinkConfig.AiBuilderConfig.DEFAULTS;
        assertEquals(80,config.costForChanges(0));
        assertEquals(81,config.costForChanges(200));
        assertEquals(82,config.costForChanges(201));
    }

    @Test void visionPartsDoNotChangeTextOnlyRequests() {
        String json=AiBuilderHttpClient.buildRequestJson("m","system","user",true,java.util.List.of(new byte[]{1,2,3}));
        var parts=com.google.gson.JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("messages")
                .get(1).getAsJsonObject().getAsJsonArray("content");
        assertEquals("user",parts.get(0).getAsJsonObject().get("text").getAsString());
        assertEquals("data:image/jpeg;base64,AQID",parts.get(1).getAsJsonObject().getAsJsonObject("image_url").get("url").getAsString());
        assertFalse(AiBuilderHttpClient.buildRequestJson("m","system","user",true).contains("image_url"));
    }

    @Test void remodelLocksOverrideSelectionsAndSurvivePersistence() {
        var lock=EditRegion.parse("#only 8 8 8 1 1 1\n#lock 2 2 2 4 4 4\nreplace the window",24);
        assertFalse(lock.allows(0,0,0));
        assertTrue(lock.allows(1,8,3));
        assertFalse(lock.allows(3,3,3));
        assertEquals(lock,EditRegion.parse(lock.directives(),24));
        assertThrows(IllegalArgumentException.class,()->EditRegion.parse("#only 1 2 3 4 5 24",24));
        assertThrows(IllegalArgumentException.class,()->EditRegion.parse("#lock 1",24));
    }

    @Test void allowlistDeclinesMalformedAndReservedBlocks() {
        assertEquals(java.util.Set.of("furniture:chair"),
                AiBuildBlockFilter.allowedIds("furniture:chair, minecraft:bedrock, A:B, neurolink:sculk_grid_block"));
    }

    @Test void largeVillagesVaryHeightAndRemainConnectedAcrossSeeds() {
        for (int n:new int[]{17,36,64}) {
            for (int seed:new int[]{0,17,98}) {
                String raw="{\"layoutType\":\"village\",\"project\":true,\"count\":"+n+",\"seed\":"+seed+"}";
                String recipe=LocalBlueprint.sanitize(raw);
                assertTrue(recipe.contains("\"floors\":4") && recipe.contains("\"floors\":1"),raw);
                assertFalse(AiBuildDslParser.parse(recipe,128,80).isEmpty(),raw);
            }
        }
    }

    @Test void projectModeComesFromServerAndSurvivesExport() {
        String raw="{\"layoutType\":\"village\",\"count\":36}";
        String exported=LocalBlueprint.sanitize(LocalBlueprint.withProjectMode(raw,true));
        assertTrue(exported.contains("\"project\":true"));
        assertFalse(AiBuildDslParser.parse(exported,96,80).isEmpty());
        assertFalse(LocalBlueprint.withProjectMode(exported,false).contains("\"project\""));
        assertEquals("[]",LocalBlueprint.withProjectMode("[]",true));
        assertTrue(LocalBlueprint.isLayout("{\"buildings\":[],\"notes\":\""+"x".repeat(9000)+"\"}"));
    }

    @Test void projectsArePartitionedAndRequireHighLevelPlans() {
        var plan=AiBuildDslParser.parse("{\"project\":true,\"layoutType\":\"village\",\"count\":36}",96,80);
        assertFalse(plan.isEmpty());
        assertNotNull(DesignReview.evaluate(plan,96,65536));
        assertTrue(AiBuildDslParser.parse("{\"primitives\":[{\"type\":\"place\",\"pos\":[0,0,0],\"block\":\"stone\"}]}",96,80).isEmpty());
        var a=new AiBuildRasterizer.BlockOp<>(18,0,0,"A");
        var b=new AiBuildRasterizer.BlockOp<>(1,1,0,"B");
        var c=new AiBuildRasterizer.BlockOp<>(3,2,0,"C");
        assertEquals(java.util.List.of(b,c,a),AiBuilderManager.constructionOrder(java.util.List.of(a,b,c),96));
    }

    @Test void invalidOutputRetriesOnlyWithinBudget() throws Exception {
        for (Quality mode:Quality.values()) {
            AtomicInteger calls=new AtomicInteger();
            DesignSession.run(mode,24,80,"house",prompt->{
                calls.incrementAndGet();
                return success("not JSON");
            }).get(2,TimeUnit.SECONDS);
            assertEquals(mode.calls,calls.get());
        }
    }
    @Test void cancellationReachesActiveRequest() {
        CompletableFuture<ApiResult> api=new CompletableFuture<>();
        var result=DesignSession.run(Quality.STANDARD,24,80,"inn",prompt->api);
        result.cancel(true);
        assertTrue(api.isCancelled());
    }
    @Test void portableRecipeExcludesMetadataAndArbitraryActions() {
        String recipe=LocalBlueprint.sanitize("""
                {"version":2,"apiKey":"secret","buildings":[{"id":"house","script":"cmd"}],"primitives":[]}
                """);
        assertFalse(recipe.contains("secret"));
        assertFalse(recipe.contains("script"));
        assertFalse(recipe.contains("primitives"));
        assertFalse(AiBuildDslParser.parse(recipe,24,80).isEmpty());
        assertEquals("",LocalBlueprint.sanitize("{\"primitives\":[]}"));
        assertEquals("",LocalBlueprint.sanitize("{\"version\":3,\"buildings\":[{}]}"));
    }
}
