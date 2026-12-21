package com.neurolink.logic.aibuild;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.neurolink.config.NeuroLinkConfig.AiBuilderConfig;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

/**
 * Dependency-free OpenAI-compatible {@code /v1/chat/completions} async client built on
 * Java 17 {@link HttpClient} and Gson. Never blocks the Minecraft server thread and never logs API keys.
 */
public final class AiBuilderHttpClient {
    public enum Status {
        SUCCESS,
        HTTP_ERROR,
        TIMEOUT,
        CANCELLED,
        NETWORK_ERROR,
        BAD_RESPONSE
    }

    public record ApiResult(Status status, int httpCode, String content, String errorMessage) {
        public boolean isSuccess() {
            return status == Status.SUCCESS;
        }
    }

    public record ModelsResult(Status status, int httpCode, List<String> models, String errorMessage) {
        public boolean isSuccess() {
            return status == Status.SUCCESS && models != null && !models.isEmpty();
        }
    }

    private static final int MAX_RETRIES = 2;
    private static final long[] RETRY_BACKOFF_MS = {1500L, 3000L};

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "neurolink-ai-builder");
        thread.setDaemon(true);
        return thread;
    });

    private static final ScheduledExecutorService SCHEDULER = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "neurolink-ai-builder-retry");
        thread.setDaemon(true);
        return thread;
    });

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(15))
            .executor(EXECUTOR)
            .build();

    private AiBuilderHttpClient() {
    }

    public static CompletableFuture<ApiResult> requestPlanAsync(
            AiBuilderConfig config,
            String systemPrompt,
            String userPrompt
    ) {
        return requestPlanAsync(config,systemPrompt,userPrompt,List.of());
    }

    public static CompletableFuture<ApiResult> requestPlanAsync(
            AiBuilderConfig config, String systemPrompt, String userPrompt,List<byte[]> images) {
        if (config == null) {
            return CompletableFuture.completedFuture(new ApiResult(Status.BAD_RESPONSE, 0, "", "Missing configuration"));
        }
        URI uri;
        try {
            uri = URI.create(config.resolvedCompletionsUrl());
        } catch (Exception ex) {
            return CompletableFuture.completedFuture(new ApiResult(Status.BAD_RESPONSE, 0, "", "Invalid API URL"));
        }

        String requestBody = buildRequestJson(config.model(), systemPrompt, userPrompt, true,config.allowVision() ? images : List.of());
        HttpRequest.Builder reqBuilder = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(config.timeoutSeconds()))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "text/event-stream, application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8));
        if (!config.apiKey().isBlank()) {
            reqBuilder.header("Authorization", "Bearer " + config.apiKey());
        }
        HttpRequest request = reqBuilder.build();

        CompletableFuture<ApiResult> resultFuture = new CompletableFuture<>();
        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicReference<CompletableFuture<?>> inFlightRef = new AtomicReference<>();

        resultFuture.whenComplete((r, err) -> {
            if (resultFuture.isCancelled()) {
                cancelled.set(true);
                CompletableFuture<?> current = inFlightRef.get();
                if (current != null) {
                    current.cancel(true);
                }
            }
        });

        executePlanAttempt(request, 0, resultFuture, cancelled, inFlightRef);
        return resultFuture;
    }

    private static void executePlanAttempt(
            HttpRequest request,
            int attempt,
            CompletableFuture<ApiResult> resultFuture,
            AtomicBoolean cancelled,
            AtomicReference<CompletableFuture<?>> inFlightRef
    ) {
        if (cancelled.get() || resultFuture.isDone()) {
            return;
        }
        CompletableFuture<HttpResponse<Stream<String>>> httpFuture = HTTP_CLIENT.sendAsync(
                request,
                HttpResponse.BodyHandlers.ofLines()
        );
        inFlightRef.set(httpFuture);

        httpFuture.whenCompleteAsync((resp, err) -> {
            if (cancelled.get() || resultFuture.isDone()) {
                closeStreamQuietly(resp);
                return;
            }
            if (err != null) {
                Throwable cause = err instanceof CompletionException && err.getCause() != null ? err.getCause() : err;
                if (cause instanceof CancellationException) {
                    resultFuture.complete(new ApiResult(Status.CANCELLED, 0, "", "Cancelled"));
                    return;
                }
                if (cause instanceof HttpTimeoutException) {
                    resultFuture.complete(new ApiResult(Status.TIMEOUT, 0, "", "Request timed out"));
                    return;
                }
                resultFuture.complete(new ApiResult(Status.NETWORK_ERROR, 0, "", sanitizeError(cause.getMessage())));
                return;
            }

            int code = resp.statusCode();
            String contentType = resp.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
            String content;
            String rawBody = "";
            try (Stream<String> lines = resp.body()) {
                if (code < 200 || code >= 300) {
                    StringBuilder sb = new StringBuilder();
                    lines.forEach(l -> {
                        if (sb.length() < 1024) {
                            sb.append(l).append('\n');
                        }
                    });
                    rawBody = sb.toString();
                    content = null;
                } else if (contentType.contains("text/event-stream")) {
                    content = extractSseContent(lines);
                } else {
                    StringBuilder sb = new StringBuilder();
                    lines.forEach(l -> sb.append(l).append('\n'));
                    rawBody = sb.toString();
                    content = extractMessageContent(rawBody);
                }
            } catch (Exception ex) {
                if (cancelled.get()) {
                    resultFuture.complete(new ApiResult(Status.CANCELLED, 0, "", "Cancelled"));
                    return;
                }
                if (ex instanceof HttpTimeoutException) {
                    resultFuture.complete(new ApiResult(Status.TIMEOUT, 0, "", "Request timed out"));
                    return;
                }
                resultFuture.complete(new ApiResult(Status.NETWORK_ERROR, 0, "", sanitizeError(ex.getMessage())));
                return;
            }

            if (code < 200 || code >= 300) {
                String errMsg = extractApiErrorMessage(rawBody, code);
                if (attempt < MAX_RETRIES && isRetryableHttpError(code, rawBody)) {
                    long delayMs = RETRY_BACKOFF_MS[Math.min(attempt, RETRY_BACKOFF_MS.length - 1)];
                    SCHEDULER.schedule(
                            () -> executePlanAttempt(request, attempt + 1, resultFuture, cancelled, inFlightRef),
                            delayMs,
                            TimeUnit.MILLISECONDS
                    );
                    return;
                }
                resultFuture.complete(new ApiResult(Status.HTTP_ERROR, code, "", errMsg));
                return;
            }

            if (content == null || content.isBlank()) {
                resultFuture.complete(new ApiResult(Status.BAD_RESPONSE, code, "", "Empty assistant response"));
                return;
            }
            resultFuture.complete(new ApiResult(Status.SUCCESS, code, content, ""));
        }, EXECUTOR);
    }

    private static void closeStreamQuietly(HttpResponse<Stream<String>> resp) {
        if (resp != null && resp.body() != null) {
            try {
                resp.body().close();
            } catch (Exception ignored) {
            }
        }
    }

    static boolean isRetryableHttpError(int statusCode, String body) {
        if (statusCode == 429 || statusCode == 502 || statusCode == 503 || statusCode == 504) {
            return true;
        }
        if (statusCode == 401 && body != null) {
            return body.toLowerCase(Locale.ROOT).contains("upstream request failed");
        }
        return false;
    }

    static String extractSseContent(Stream<String> lines) {
        if (lines == null) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        lines.forEach(rawLine -> {
            if (rawLine == null) {
                return;
            }
            String line = rawLine.trim();
            if (!line.startsWith("data:")) {
                return;
            }
            String payload = line.substring(5).trim();
            if (payload.isEmpty() || payload.equals("[DONE]")) {
                return;
            }
            try {
                JsonElement rootEl = JsonParser.parseString(payload);
                if (!rootEl.isJsonObject()) {
                    return;
                }
                JsonArray choices = rootEl.getAsJsonObject().getAsJsonArray("choices");
                if (choices == null || choices.isEmpty()) {
                    return;
                }
                JsonObject first = choices.get(0).getAsJsonObject();
                JsonObject delta = first.getAsJsonObject("delta");
                if (delta != null && delta.has("content") && delta.get("content").isJsonPrimitive()) {
                    out.append(delta.get("content").getAsString());
                } else {
                    JsonObject msg = first.getAsJsonObject("message");
                    if (msg != null && msg.has("content") && msg.get("content").isJsonPrimitive()) {
                        out.append(msg.get("content").getAsString());
                    }
                }
            } catch (Exception ignored) {
            }
        });
        return out.toString();
    }

    public static CompletableFuture<ModelsResult> requestModelsAsync(String apiBaseUrl, String apiKey) {
        AiBuilderConfig tempCfg = new AiBuilderConfig(
                true, apiBaseUrl, apiKey, AiBuilderConfig.DEFAULT_MODEL,
                15, 24, 80, 12000, 32, 10, 80
        );
        URI uri;
        try {
            uri = URI.create(tempCfg.resolvedModelsUrl());
        } catch (Exception ex) {
            return CompletableFuture.completedFuture(new ModelsResult(Status.BAD_RESPONSE, 0, List.of(), "Invalid API URL"));
        }

        HttpRequest.Builder reqBuilder = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/json")
                .GET();
        if (!tempCfg.apiKey().isBlank()) {
            reqBuilder.header("Authorization", "Bearer " + tempCfg.apiKey());
        }

        CompletableFuture<HttpResponse<String>> httpFuture = HTTP_CLIENT.sendAsync(
                reqBuilder.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
        );
        return httpFuture.handleAsync((resp, err) -> {
            if (err != null) {
                Throwable cause = err instanceof CompletionException && err.getCause() != null ? err.getCause() : err;
                if (cause instanceof CancellationException) {
                    return new ModelsResult(Status.CANCELLED, 0, List.of(), "Cancelled");
                }
                if (cause instanceof HttpTimeoutException) {
                    return new ModelsResult(Status.TIMEOUT, 0, List.of(), "Request timed out");
                }
                return new ModelsResult(Status.NETWORK_ERROR, 0, List.of(), sanitizeError(cause.getMessage()));
            }
            int code = resp.statusCode();
            String body = resp.body();
            if (code < 200 || code >= 300) {
                return new ModelsResult(Status.HTTP_ERROR, code, List.of(), extractApiErrorMessage(body, code));
            }
            List<String> models = extractModelIds(body);
            if (models.isEmpty()) {
                return new ModelsResult(Status.BAD_RESPONSE, code, List.of(), "No models returned");
            }
            return new ModelsResult(Status.SUCCESS, code, models, "");
        }, EXECUTOR);
    }

    /**
     * Parses OpenAI-compatible {@code {"data":[{"id":"..."}]}} and Ollama {@code {"models":[{"name":"..."}]}}
     * (or raw string arrays) into a deduplicated, alphabetically sorted list of model IDs.
     */
    static List<String> extractModelIds(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return List.of();
        }
        TreeSet<String> unique = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        try {
            JsonElement rootEl = JsonParser.parseString(responseBody);
            if (rootEl.isJsonObject()) {
                JsonObject root = rootEl.getAsJsonObject();
                collectModelArray(root.get("data"), "id", unique);
                collectModelArray(root.get("models"), "name", unique);
            } else if (rootEl.isJsonArray()) {
                collectModelArray(rootEl, "id", unique);
            }
        } catch (Exception ex) {
            return List.of();
        }
        return unique.isEmpty() ? List.of() : new ArrayList<>(unique);
    }

    private static void collectModelArray(JsonElement arrayEl, String primaryKey, TreeSet<String> out) {
        if (arrayEl == null || !arrayEl.isJsonArray()) {
            return;
        }
        for (JsonElement item : arrayEl.getAsJsonArray()) {
            if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
                String s = item.getAsString().trim();
                if (!s.isEmpty()) {
                    out.add(s);
                }
            } else if (item.isJsonObject()) {
                JsonObject obj = item.getAsJsonObject();
                String id = readModelString(obj, primaryKey);
                if (id == null) {
                    id = readModelString(obj, primaryKey.equals("id") ? "name" : "id");
                }
                if (id == null) {
                    id = readModelString(obj, "model");
                }
                if (id != null && !id.isEmpty()) {
                    out.add(id);
                }
            }
        }
    }

    private static String readModelString(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            String trimmed = el.getAsString().trim();
            return trimmed.isEmpty() ? null : trimmed;
        }
        return null;
    }

    static String buildRequestJson(String model, String systemPrompt, String userPrompt) {
        return buildRequestJson(model, systemPrompt, userPrompt, false);
    }

    static String buildRequestJson(String model, String systemPrompt, String userPrompt, boolean stream) {
        return buildRequestJson(model,systemPrompt,userPrompt,stream,List.of());
    }

    static String buildRequestJson(String model,String systemPrompt,String userPrompt,boolean stream,List<byte[]> images) {
        JsonObject root = new JsonObject();
        root.addProperty("model", model);
        double temperature=0.4;
        if (systemPrompt!=null && systemPrompt.startsWith("Design variation ")) {
            var variation=java.util.regex.Pattern.compile("^Design variation ([0-9]{1,3})/100").matcher(systemPrompt);
            if (variation.find()) temperature=Math.min(1.0,Integer.parseInt(variation.group(1))/100.0);
        }
        root.addProperty("temperature", temperature);
        if (stream) {
            root.addProperty("stream", true);
        }
        JsonArray messages = new JsonArray();

        JsonObject sys = new JsonObject();
        sys.addProperty("role", "system");
        sys.addProperty("content", systemPrompt == null ? "" : systemPrompt);
        messages.add(sys);

        JsonObject usr = new JsonObject();
        usr.addProperty("role", "user");
        usr.addProperty("content", userPrompt == null ? "" : userPrompt);
        if (!images.isEmpty()) {
            JsonArray parts=new JsonArray();
            JsonObject text=new JsonObject();
            text.addProperty("type","text");
            text.addProperty("text",userPrompt);
            parts.add(text);
            for (byte[] bytes:images) {
                JsonObject part=new JsonObject(), source=new JsonObject();
                source.addProperty("url","data:image/jpeg;base64,"+java.util.Base64.getEncoder().encodeToString(bytes));
                part.addProperty("type","image_url");
                part.add("image_url",source);
                parts.add(part);
            }
            usr.add("content",parts);
        }
        messages.add(usr);

        root.add("messages", messages);
        return root.toString();
    }

    static String extractMessageContent(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return null;
        }
        try {
            JsonElement rootEl = JsonParser.parseString(responseBody);
            if (!rootEl.isJsonObject()) {
                return null;
            }
            JsonArray choices = rootEl.getAsJsonObject().getAsJsonArray("choices");
            if (choices == null || choices.isEmpty()) {
                return null;
            }
            JsonObject first = choices.get(0).getAsJsonObject();
            JsonObject message = first.getAsJsonObject("message");
            if (message == null || !message.has("content")) {
                return null;
            }
            JsonElement contentEl = message.get("content");
            if (contentEl.isJsonPrimitive() && contentEl.getAsJsonPrimitive().isString()) {
                return contentEl.getAsString();
            }
            if (contentEl.isJsonArray()) {
                StringBuilder sb = new StringBuilder();
                for (JsonElement part : contentEl.getAsJsonArray()) {
                    if (part.isJsonObject() && part.getAsJsonObject().has("text")) {
                        sb.append(part.getAsJsonObject().get("text").getAsString());
                    }
                }
                return sb.toString();
            }
            return null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static String extractApiErrorMessage(String body, int code) {
        try {
            if (body != null && !body.isBlank()) {
                JsonElement el = JsonParser.parseString(body);
                if (el.isJsonObject() && el.getAsJsonObject().has("error")) {
                    JsonElement errEl = el.getAsJsonObject().get("error");
                    if (errEl.isJsonObject() && errEl.getAsJsonObject().has("message")) {
                        return "HTTP " + code + ": " + sanitizeError(errEl.getAsJsonObject().get("message").getAsString());
                    }
                    if (errEl.isJsonPrimitive()) {
                        return "HTTP " + code + ": " + sanitizeError(errEl.getAsString());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "HTTP " + code;
    }

    private static String sanitizeError(String msg) {
        if (msg == null || msg.isBlank()) {
            return "Unknown error";
        }
        String single = msg.replace('\r', ' ').replace('\n', ' ').trim();
        return single.length() > 140 ? single.substring(0, 140) : single;
    }
}
