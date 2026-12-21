package com.neurolink.logic.aibuild;

import com.google.gson.*;
import com.neurolink.config.NeuroLinkConfig.AiBuilderConfig;
import com.neurolink.logic.aibuild.AiBuilderHttpClient.ApiResult;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/** One cancellable logical generation, including bounded follow-up reviews. */
public final class DesignSession {
    private static final ScheduledThreadPoolExecutor TIMEOUTS=new ScheduledThreadPoolExecutor(1,task->{
        Thread thread=new Thread(task,"NeuroLink design timeout");
        thread.setDaemon(true);
        return thread;
    });
    static { TIMEOUTS.setRemoveOnCancelPolicy(true); }
    public enum Quality {
        QUICK(1,60), STANDARD(2,150), DETAIL(4,300);
        public final int calls, seconds;
        Quality(int calls,int seconds) { this.calls=calls; this.seconds=seconds; }
        public static Quality from(int value) {
            return value>=0 && value<values().length ? values()[value] : STANDARD;
        }
        public int choices() { return ordinal()+1; }
    }

    public static List<String> candidates(String response, int limit) {
        try {
            JsonElement root=JsonParser.parseString(AiBuildDslParser.extractJsonPayload(response));
            if (root.isJsonObject() && root.getAsJsonObject().has("candidates")) {
                List<String> plans=new ArrayList<>();
                for (var plan:root.getAsJsonObject().getAsJsonArray("candidates")) {
                    if (plans.size()>=limit) break;
                    if (plan.isJsonObject()) plans.add(plan.toString());
                }
                return plans;
            }
            return List.of(root.toString());
        } catch (RuntimeException malformed) {
            return List.of();
        }
    }

    static CompletableFuture<ApiResult> generate(AiBuilderConfig config, String system, String user,
                                                  Quality quality, int size, List<byte[]> images, Map<String,Integer> ratings,java.util.function.BooleanSupplier takeCall) {
        boolean vary=user.startsWith("Build request:") && !user.contains("Revise the selected draft")
                && !user.split("\\n(?:Recent layout|Suggested seed|Player's earlier project)",2)[0].toLowerCase(Locale.ROOT).matches("(?s).*(单体|独栋|不要侧翼|极简|仅|严格|single|only|minimal|\\d+\\s*[x×*]\\s*\\d+).*")
                && !system.contains("Follow the brief literally");
        String instruction=system+(quality.choices()>1 ?
                "\nReturn {\"candidates\":[...]} containing "+quality.choices()+
                " complete alternatives. Vary floor plans and rooflines, not just blocks. Budget per design: "+
                config.maxBlocksPerBuild()+" block writes.":"");
        return run(quality,size,config.maxPrimitivesPerRequest(),config.maxBlocksPerBuild(),user,ratings,vary,(prompt,review)->{
            if (!takeCall.getAsBoolean()) return CompletableFuture.completedFuture(
                    new ApiResult(AiBuilderHttpClient.Status.HTTP_ERROR,429,"","Daily limit"));
            List<byte[]> context=new ArrayList<>(images);
            if (quality==Quality.DETAIL && config.allowVision() && review!=null) {
                byte[] map=review.diagram();
                if (map.length>0) {
                    context.add(map);
                    prompt+="\nLast image shows top heights (left) and south depths (right); brighter is higher/nearer.";
                }
            }
            return AiBuilderHttpClient.requestPlanAsync(config,instruction,prompt,context);
        });
    }

    static CompletableFuture<ApiResult> run(Quality quality,int size,int max,String user,
                                            Function<String,CompletableFuture<ApiResult>> api) {
        return run(quality,size,max,65536,user,Map.of(),false,(prompt,review)->api.apply(prompt));
    }

    private static CompletableFuture<ApiResult> run(Quality quality,int size,int max,int cap,String user,Map<String,Integer> ratings,boolean vary,
            java.util.function.BiFunction<String,DesignReview,CompletableFuture<ApiResult>> api) {
        CompletableFuture<ApiResult> result=new CompletableFuture<>();
        AtomicReference<CompletableFuture<ApiResult>> current=new AtomicReference<>();
        var needs=DesignIntent.needs(user);
        List<String> accepted=new ArrayList<>();
        Map<String,DesignReview> reports=new HashMap<>();
        result.whenComplete((ignored,error)->{
            var request=current.get();
            if (request!=null) request.cancel(true);
        });
        class Round {
            synchronized void finish(ApiResult fallback) {
                if (result.isDone()) return;
                if (accepted.isEmpty()) { result.complete(fallback); return; }
                if (vary && size>=20 && accepted.size()<quality.choices()) {
                    for (int i=0;i<2 && accepted.size()<quality.choices();i++) {
                        String extra=DesignIntent.annex(accepted.get(0),needs,i);
                        if (extra.isBlank() || accepted.contains(extra)) continue;
                        var plan=AiBuildDslParser.parse(extra,size,max);
                        if (!plan.isEmpty() && DesignReview.evaluate(plan,size,cap)!=null) accepted.add(extra);
                    }
                }
                JsonArray array=new JsonArray();
                for (String plan:accepted) array.add(JsonParser.parseString(plan));
                result.complete(new ApiResult(AiBuilderHttpClient.Status.SUCCESS,200,
                        "{\"candidates\":"+array+"}",""));
            }
            synchronized void send(int n,String prompt) {
                if (result.isDone()) return;
                try {
                    var request=api.apply(prompt,accepted.isEmpty()?null:reports.get(accepted.get(0)));
                    current.set(request);
                    if (result.isDone()) request.cancel(true);
                    request.whenCompleteAsync((response,err)->receive(n,response,err));
                } catch (RuntimeException error) { receive(n,null,error); }
            }
            synchronized void receive(int n,ApiResult response,Throwable error) {
                if (result.isDone()) return;
                if (error!=null || response==null) {
                    finish(new ApiResult(AiBuilderHttpClient.Status.NETWORK_ERROR,0,"","Generation interrupted"));
                    return;
                }
                if (!response.isSuccess()) { finish(response); return; }
                for (String json:candidates(response.content(),quality.choices())) {
                    if (n>1 && !accepted.isEmpty()) {
                        var edit=JsonParser.parseString(json);
                        if (edit.isJsonObject() && edit.getAsJsonObject().has("changes"))
                            json=DesignIntent.patch(accepted.get(0),edit.getAsJsonObject());
                    }
                    if (json.isBlank() || json.length()>24000 || accepted.contains(json)) continue;
                    try {
                        var plan=AiBuildDslParser.parse(json,size,max);
                        if (plan.isEmpty() || plan.truncatedPrimitives()!=0 || plan.skippedPrimitives()!=0) continue;
                        var report=DesignReview.evaluate(plan,size,cap);
                        if (report==null) continue;
                        reports.put(json,DesignIntent.rank(report,json,needs,ratings));
                        accepted.add(json);
                    } catch (RuntimeException malformed) {
                        // Another candidate may be usable.
                    }
                }
                accepted.sort(Comparator.comparingInt((String key)->reports.get(key).score()).reversed());
                int best=accepted.isEmpty() ? 0 : reports.get(accepted.get(0)).score();
                boolean good=quality==Quality.STANDARD ? best>=80 : n>=2 && best>=90;
                if (n>=quality.calls || good) {
                    finish(response);
                } else {
                    String feedback=accepted.isEmpty() ?
                            "Invalid geometry or schema. Check the size, height, offsets and IDs. Simplify and regenerate." :
                            "Review the following plan for circulation, facade depth and silhouette. Supply improved complete alternatives. For targeted v2 repairs you may instead return {\"part\":0,\"changes\":{\"roof\":\"hip\"}} with a zero-based building index and only roof, use, upperUse, width, depth, floors or offset.\n"+reports.get(accepted.get(0)).report()+"\n"+accepted.get(0);
                    send(n+1,user+"\n"+feedback);
                }
            }
        }
        Round round=new Round();
        var timeout=TIMEOUTS.schedule(()->
                round.finish(new ApiResult(AiBuilderHttpClient.Status.TIMEOUT,0,"","Generation timeout")),
                quality.seconds,TimeUnit.SECONDS);
        result.whenComplete((response,error)->timeout.cancel(false));
        round.send(1,user);
        return result;
    }
}
