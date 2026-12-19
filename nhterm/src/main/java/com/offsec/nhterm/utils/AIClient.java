package com.offsec.nhterm.utils;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * OpenAI 兼容的聊天客户端喵。
 *
 * 支持两种用法喵：
 *   1. 老的纯聊天：sendMessage(...) —— 「询问 AI」解释终端输出用喵
 *   2. 新的工具调用：chat(...) —— AI Agent 用，模型可以返回 tool_calls 喵
 */
public class AIClient {
    private static final String TAG = "AIClient";
    private static final ExecutorService executor = Executors.newCachedThreadPool();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    // ==================== 老接口（保持兼容）喵 ====================

    public interface AIResponseListener {
        void onNext(String chunk);
        void onSuccess(String fullResponse);
        void onError(String error);
    }

    public static void sendMessage(String systemPrompt, String userMessage, String apiKey,
                                   String baseUrl, String modelName, AIResponseListener listener) {
        executor.execute(() -> {
            try {
                JSONArray messages = new JSONArray();
                messages.put(new JSONObject().put("role", "system").put("content", systemPrompt));
                messages.put(new JSONObject().put("role", "user").put("content", userMessage));

                JSONObject payload = new JSONObject();
                payload.put("model", model(modelName));
                payload.put("stream", true);
                payload.put("messages", messages);

                streamRequest(apiKey, baseUrl, payload, new StreamCallback() {
                    @Override public void onDelta(String chunk) {
                        mainHandler.post(() -> listener.onNext(chunk));
                    }
                    @Override public void onDone(String full) {
                        mainHandler.post(() -> listener.onSuccess(full));
                    }
                    @Override public void onError(String err) {
                        mainHandler.post(() -> listener.onError(err));
                    }
                });
            } catch (Throwable t) {
                String msg = t.getMessage() == null ? t.toString() : t.getMessage();
                mainHandler.post(() -> listener.onError(msg));
            }
        });
    }

    // ==================== 新接口：工具调用喵 ====================

    /** 工具调用请求的结果喵 */
    public static class ChatResult {
        /** 模型说的话（可能为空，比如它直接调工具）喵 */
        public String content = "";
        /** 模型要调的工具（为空表示这一轮结束）喵 */
        public JSONArray toolCalls;
        /** 原始 assistant message，必须原样回传给下一轮喵 */
        public JSONObject assistantMessage;
        /** 内容是否已经在流式过程中通过 onDelta 吐过了（避免 UI 重复追加）喵 */
        public boolean streamed = false;
        /** 服务端给的全部工具调用，后面要逐个执行喵 */
        public boolean hasToolCalls() {
            return toolCalls != null && toolCalls.length() > 0;
        }
    }

    /** 流式增量回调喵 */
    public interface StreamListener {
        /** 文本增量喵 */
        void onDelta(String chunk);
        /** 模型开始调某个工具（用于 UI 显示「正在调 xxx」）喵 */
        default void onToolCallStart(String name) { }
    }

    /**
     * 一轮带工具的对话喵。
     *
     * 注意喵：这里**不用流式**，因为 tool_calls 的增量拼装很脆，
     * 各家实现细节不一致（OpenAI / DeepSeek / 第三方兼容层都有差异）喵。
     * Agent 场景下响应通常很快，等完整 JSON 更可靠喵。
     *
     * @param messages 完整对话历史（含 system）喵
     * @param toolsJson 工具表（null 表示这一轮不给工具）喵
     */
    public static void chat(String apiKey, String baseUrl, String modelName,
                            JSONArray messages, JSONArray toolsJson,
                            ChatCallback callback) {
        executor.execute(() -> {
            try {
                JSONObject payload = new JSONObject();
                payload.put("model", model(modelName));
                payload.put("stream", false);
                payload.put("messages", messages);
                if (toolsJson != null && toolsJson.length() > 0) {
                    payload.put("tools", toolsJson);
                    payload.put("tool_choice", "auto");
                }

                JSONObject resp = postJson(apiKey, baseUrl, payload);

                // 有些兼容层会把错误塞在 200 里喵
                if (resp.has("error")) {
                    JSONObject e = resp.optJSONObject("error");
                    String msg = e != null ? e.optString("message", e.toString())
                            : resp.optString("error");
                    mainHandler.post(() -> callback.onError(msg));
                    return;
                }

                JSONArray choices = resp.optJSONArray("choices");
                if (choices == null || choices.length() == 0) {
                    mainHandler.post(() -> callback.onError("服务端没有返回 choices"));
                    return;
                }
                JSONObject choice = choices.getJSONObject(0);
                JSONObject msg = choice.optJSONObject("message");
                if (msg == null) {
                    mainHandler.post(() -> callback.onError("服务端没有返回 message"));
                    return;
                }

                ChatResult r = new ChatResult();
                r.content = msg.optString("content", "");
                r.toolCalls = msg.optJSONArray("tool_calls");
                r.assistantMessage = msg;

                final ChatResult fr = r;
                mainHandler.post(() -> callback.onSuccess(fr));

            } catch (Throwable t) {
                String msg = t.getMessage() == null ? t.toString() : t.getMessage();
                mainHandler.post(() -> callback.onError(msg));
            }
        });
    }

    public interface ChatCallback {
        void onSuccess(ChatResult result);
        void onError(String error);
    }

    // ==================== 流式工具调用喵 ====================

    /** 可取消的请求句柄喵 */
    public static class ChatHandle {
        private volatile boolean cancelled;
        private volatile HttpURLConnection conn;

        void attach(HttpURLConnection c) { conn = c; }
        boolean isCancelled() { return cancelled; }

        public void cancel() {
            cancelled = true;
            HttpURLConnection c = conn;
            if (c != null) {
                try { c.disconnect(); } catch (Throwable ignore) { }
            }
        }
    }

    /** 流式工具调用回调喵 */
    public interface ChatStreamCallback {
        /** 文本增量喵 */
        void onDelta(String chunk);
        /** 思考过程增量（reasoning_content）喵 */
        default void onReasoning(String chunk) { }
        /** 一轮结束（含完整 content 与 tool_calls）喵 */
        void onSuccess(ChatResult result);
        /** 出错喵 */
        void onError(String error);
        /** 被取消喵 */
        default void onCancelled() { onError("已取消"); }
    }

    private static class ToolCallAcc {
        String id = "";
        final StringBuilder name = new StringBuilder();
        final StringBuilder args = new StringBuilder();
    }

    /**
     * 流式的一轮工具对话喵。
     *
     * 与 chat() 的区别喵：
     *   - 文本内容边生成边回调 onDelta，UI 可以逐字显示喵
     *   - tool_calls 的增量按 index 累积，流结束后拼成完整 JSON 喵
     *   - 返回 ChatHandle 供取消喵
     */
    public static ChatHandle chatStream(String apiKey, String baseUrl, String modelName,
                                        JSONArray messages, JSONArray toolsJson,
                                        ChatStreamCallback callback) {
        ChatHandle handle = new ChatHandle();
        executor.execute(() -> {
            try {
                JSONObject payload = new JSONObject();
                payload.put("model", model(modelName));
                payload.put("stream", true);
                payload.put("messages", messages);
                if (toolsJson != null && toolsJson.length() > 0) {
                    payload.put("tools", toolsJson);
                    payload.put("tool_choice", "auto");
                }
                runStreamedChat(apiKey, baseUrl, payload, handle, callback);
            } catch (Throwable t) {
                if (handle.isCancelled()) {
                    mainHandler.post(callback::onCancelled);
                    return;
                }
                final String msg = t.getMessage() == null ? t.toString() : t.getMessage();
                mainHandler.post(() -> callback.onError(msg));
            }
        });
        return handle;
    }

    private static void runStreamedChat(String apiKey, String baseUrl, JSONObject payload,
                                        ChatHandle handle, ChatStreamCallback cb) {
        HttpURLConnection conn = null;
        StringBuilder content = new StringBuilder();
        java.util.Map<Integer, ToolCallAcc> calls = new java.util.TreeMap<>();
        try {
            conn = open(apiKey, baseUrl);
            // 关键喵：SSE 长连接必须显式关掉 keep-alive 复用。
            // Android 的 HttpURLConnection 会从连接池拿一条已被服务端关掉的旧连接，
            // 结果就是读流时抛 `unexpected end of stream` 喵。
            conn.setRequestProperty("Accept", "text/event-stream");
            conn.setRequestProperty("Cache-Control", "no-cache");
            conn.setRequestProperty("Connection", "close");
            handle.attach(conn);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                java.io.InputStream es = conn.getErrorStream();
                StringBuilder eb = new StringBuilder();
                if (es != null) {
                    try (BufferedReader br = new BufferedReader(new InputStreamReader(es, StandardCharsets.UTF_8))) {
                        String l;
                        while ((l = br.readLine()) != null) eb.append(l);
                    }
                }
                final String err = "HTTP " + code + ": " + clip(eb.toString(), 300);
                mainHandler.post(() -> cb.onError(err));
                return;
            }

            // 有的兼容层忽略 stream=true，直接回整包 JSON 喵
            String ctype = conn.getContentType();
            if (ctype != null && ctype.toLowerCase().contains("application/json")) {
                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String l;
                    while ((l = br.readLine()) != null) sb.append(l);
                }
                ChatResult r = parseMessage(new JSONObject(sb.toString()));
                final ChatResult fr = r;
                mainHandler.post(() -> cb.onSuccess(fr));
                return;
            }

            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (handle.isCancelled()) {
                        mainHandler.post(cb::onCancelled);
                        return;
                    }
                    if (!line.startsWith("data:")) continue;
                    String data = line.substring(5).trim();
                    if (data.isEmpty() || "[DONE]".equals(data)) continue;
                    JSONObject obj;
                    try { obj = new JSONObject(data); } catch (Exception ignore) { continue; }
                    if (obj.has("error")) {
                        JSONObject e = obj.optJSONObject("error");
                        final String msg = e != null ? e.optString("message", e.toString()) : obj.optString("error");
                        mainHandler.post(() -> cb.onError(msg));
                        return;
                    }
                    JSONArray choices = obj.optJSONArray("choices");
                    if (choices == null || choices.length() == 0) continue;
                    JSONObject delta = choices.getJSONObject(0).optJSONObject("delta");
                    if (delta == null) continue;

                    String piece = delta.isNull("content") ? "" : delta.optString("content", "");
                    if (!piece.isEmpty()) {
                        content.append(piece);
                        final String p = piece;
                        mainHandler.post(() -> cb.onDelta(p));
                    }
                    String think = delta.isNull("reasoning_content") ? "" : delta.optString("reasoning_content", "");
                    if (!think.isEmpty()) {
                        final String th = think;
                        mainHandler.post(() -> cb.onReasoning(th));
                    }
                    JSONArray tcs = delta.optJSONArray("tool_calls");
                    if (tcs != null) {
                        for (int i = 0; i < tcs.length(); i++) {
                            JSONObject t = tcs.optJSONObject(i);
                            if (t == null) continue;
                            int index = t.optInt("index", i);
                            ToolCallAcc acc = calls.get(index);
                            if (acc == null) { acc = new ToolCallAcc(); calls.put(index, acc); }
                            String id = t.isNull("id") ? "" : t.optString("id", "");
                            if (!id.isEmpty()) acc.id = id;
                            JSONObject fn = t.optJSONObject("function");
                            if (fn != null) {
                                String nm = fn.isNull("name") ? "" : fn.optString("name", "");
                                if (!nm.isEmpty()) {
                                    if (acc.name.length() == 0) acc.name.append(nm);
                                    else if (!acc.name.toString().endsWith(nm)) acc.name.append(nm);
                                }
                                String arg = fn.isNull("arguments") ? "" : fn.optString("arguments", "");
                                if (!arg.isEmpty()) acc.args.append(arg);
                            }
                        }
                    }
                }
            }

            if (handle.isCancelled()) {
                mainHandler.post(cb::onCancelled);
                return;
            }

            ChatResult r = new ChatResult();
            r.content = content.toString();
            r.streamed = true;
            JSONObject msg = buildAssistantMessage(r.content, calls);
            r.toolCalls = msg.optJSONArray("tool_calls");
            r.assistantMessage = msg;
            final ChatResult fr = r;
            mainHandler.post(() -> cb.onSuccess(fr));
        } catch (Throwable t) {
            if (handle.isCancelled()) {
                mainHandler.post(cb::onCancelled);
                return;
            }
            // 容错喵：流中途断掉但已经收到内容/工具调用 → 当作部分结果交回去，
            // 不把已经显示给用户的回答再打成一条报错喵。
            if (content.length() > 0 || !calls.isEmpty()) {
                try {
                    ChatResult r = new ChatResult();
                    r.content = content.toString();
                    r.streamed = true;
                    JSONObject msg = buildAssistantMessage(r.content, calls);
                    r.toolCalls = msg.optJSONArray("tool_calls");
                    r.assistantMessage = msg;
                    final ChatResult fr = r;
                    mainHandler.post(() -> cb.onSuccess(fr));
                    return;
                } catch (Throwable ignore) { }
            }
            final String msg = t.getMessage() == null ? t.toString() : t.getMessage();
            mainHandler.post(() -> cb.onError(msg));
        } finally {
            handle.attach(null);
            if (conn != null) conn.disconnect();
        }
    }

    /** 把累积的内容和工具调用拼成 assistant message 喵 */
    private static JSONObject buildAssistantMessage(String content,
            java.util.Map<Integer, ToolCallAcc> calls) throws Exception {
        JSONObject msg = new JSONObject();
        msg.put("role", "assistant");
        msg.put("content", content);
        if (calls != null && !calls.isEmpty()) {
            JSONArray arr = new JSONArray();
            int n = 0;
            for (java.util.Map.Entry<Integer, ToolCallAcc> e : calls.entrySet()) {
                ToolCallAcc a = e.getValue();
                String id = a.id.isEmpty() ? ("call_" + n) : a.id;
                String args = a.args.toString();
                if (args.trim().isEmpty()) args = "{}";
                arr.put(new JSONObject()
                    .put("id", id)
                    .put("type", "function")
                    .put("function", new JSONObject()
                        .put("name", a.name.toString())
                        .put("arguments", args)));
                n++;
            }
            msg.put("tool_calls", arr);
        }
        return msg;
    }

    /** 从完整的 chat/completions 响应里取 assistant message 喵 */
    private static ChatResult parseMessage(JSONObject resp) throws Exception {
        if (resp.has("error")) {
            JSONObject e = resp.optJSONObject("error");
            String msg = e != null ? e.optString("message", e.toString()) : resp.optString("error");
            throw new Exception(msg);
        }
        JSONArray choices = resp.optJSONArray("choices");
        if (choices == null || choices.length() == 0) throw new Exception("服务端没有返回 choices");
        JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
        if (msg == null) throw new Exception("服务端没有返回 message");
        ChatResult r = new ChatResult();
        r.content = msg.optString("content", "");
        r.toolCalls = msg.optJSONArray("tool_calls");
        r.assistantMessage = msg;
        return r;
    }

    // ==================== 内部实现喵 ====================

    private interface StreamCallback {
        void onDelta(String chunk);
        void onDone(String full);
        void onError(String err);
    }

    /** 模型名兜底喵 */
    private static String model(String name) {
        return (name != null && !name.trim().isEmpty()) ? name.trim() : "auto";
    }

    /** 拼 endpoint 喵 */
    private static String endpoint(String baseUrl) {
        String e = baseUrl == null ? "" : baseUrl.trim();
        if (e.isEmpty()) e = "https://pro.cowmc.net/v1";
        while (e.endsWith("/")) e = e.substring(0, e.length() - 1);
        if (!e.endsWith("chat/completions")) e += "/chat/completions";
        return e;
    }

    /** 非流式请求喵 */
    private static JSONObject postJson(String apiKey, String baseUrl, JSONObject payload) throws Exception {
        HttpURLConnection conn = open(apiKey, baseUrl);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = conn.getResponseCode();
        java.io.InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
        }
        String body = sb.toString();
        if (code < 200 || code >= 300) {
            throw new Exception("HTTP " + code + ": " + clip(body, 300));
        }
        return new JSONObject(body);
    }

    /** 流式请求喵 */
    private static void streamRequest(String apiKey, String baseUrl, JSONObject payload,
                                      StreamCallback cb) {
        HttpURLConnection conn = null;
        try {
            conn = open(apiKey, baseUrl);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                java.io.InputStream es = conn.getErrorStream();
                StringBuilder eb = new StringBuilder();
                if (es != null) {
                    try (BufferedReader br = new BufferedReader(new InputStreamReader(es, StandardCharsets.UTF_8))) {
                        String l;
                        while ((l = br.readLine()) != null) eb.append(l);
                    }
                }
                cb.onError("HTTP " + code + ": " + clip(eb.toString(), 300));
                return;
            }

            StringBuilder full = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (!line.startsWith("data:")) continue;
                    String data = line.substring(5).trim();
                    if (data.isEmpty() || "[DONE]".equals(data)) continue;
                    try {
                        JSONObject obj = new JSONObject(data);
                        JSONArray choices = obj.optJSONArray("choices");
                        if (choices == null || choices.length() == 0) continue;
                        JSONObject delta = choices.getJSONObject(0).optJSONObject("delta");
                        if (delta == null) continue;
                        String piece = delta.isNull("content") ? "" : delta.optString("content", "");
                        if (!piece.isEmpty()) {
                            full.append(piece);
                            cb.onDelta(piece);
                        }
                    } catch (Exception ignore) {
                        // 单行解析失败不影响整体喵
                    }
                }
            }
            cb.onDone(full.toString());
        } catch (Throwable t) {
            cb.onError(t.getMessage() == null ? t.toString() : t.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static HttpURLConnection open(String apiKey, String baseUrl) throws Exception {
        URL url = new URL(endpoint(baseUrl));
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + apiKey.trim());
        }
        conn.setDoOutput(true);
        conn.setConnectTimeout(30000);
        // Agent 一轮可能要跑很久（模型思考 + 多工具），读超时给足喵
        conn.setReadTimeout(180000);
        return conn;
    }

    private static String clip(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }
}
