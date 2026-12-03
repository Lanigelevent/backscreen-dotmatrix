package com.amoo.backscreen;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Pure-Java JSON-RPC-over-HTTP mock of the on-device MCP back-screen channel.
 * Lets the real {@link McpClient} be exercised on a PC (no device, no Android).
 *
 * Modes:
 *   NORMAL      -> 200 with a success result; records frames pushed to set_back_screen_frame
 *   RATE_LIMIT  -> HTTP 429 on every authenticated request
 *   BIZ_FAIL    -> 200 but result.success=false / errorCode=7
 * Auth is enforced: any request without "Bearer <expectedKey>" gets 401.
 */
public final class MockMcpServer {

    public enum Mode { NORMAL, RATE_LIMIT, BIZ_FAIL, SSE, SLOW }

    private final HttpServer srv;
    private final String expectedKey;
    private volatile Mode mode = Mode.NORMAL;
    private final AtomicInteger requestCount = new AtomicInteger();
    private final AtomicReference<List<Integer>> lastFrame = new AtomicReference<>();
    private final AtomicBoolean lastAuthOk = new AtomicBoolean(true);

    public MockMcpServer(int port, String expectedKey) throws IOException {
        this.expectedKey = expectedKey;
        srv = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        srv.createContext("/mcp", this::handle);
        srv.setExecutor(null);
        srv.start();
    }

    public void setMode(Mode m) { this.mode = m; }
    public int getRequestCount() { return requestCount.get(); }
    public List<Integer> getLastFrame() { return lastFrame.get(); }
    public boolean isLastAuthOk() { return lastAuthOk.get(); }
    public void stop() { srv.stop(0); }

    private void handle(HttpExchange ex) throws IOException {
        requestCount.incrementAndGet();
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        boolean authOk = auth != null && auth.equals("Bearer " + expectedKey);
        lastAuthOk.set(authOk);

        // SLOW 模式：故意早于响应前睡眠，使客户端读超时(8s)先触发 —— 验证客户端不会卡死
        if (mode == Mode.SLOW) {
            try { Thread.sleep(9000); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
        }

        byte[] body = readAll(ex.getRequestBody());
        JSONObject req = new JSONObject(new String(body, StandardCharsets.UTF_8));
        String method = req.optString("method");
        int id = req.optInt("id", 1);

        int code;
        String out;
        if (!authOk) { code = 401; out = jsonErr(id, "unauthorized"); }
        else if (mode == Mode.RATE_LIMIT) { code = 429; out = jsonErr(id, "rate limited"); }
        else if ("initialize".equals(method)) {
            code = 200; out = "{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"result\":{\"protocolVersion\":\"2024-11-05\"}}";
        }
        else if ("notifications/initialized".equals(method)) {
            code = 200; out = "{}";
        }
        else {
            // tools/call
            JSONObject params = req.optJSONObject("params");
            String name = params == null ? "" : params.optString("name");
            JSONObject args = params == null ? new JSONObject() : params.optJSONObject("arguments");
            if (mode == Mode.BIZ_FAIL) {
                code = 200; out = "{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"result\":{\"success\":false,\"errorCode\":7,\"errorMsg\":\"boom\"}}";
            } else {
                if ("set_back_screen_frame".equals(name) && args != null) {
                    JSONArray arr = args.optJSONArray("frame");
                    List<Integer> f = new ArrayList<>();
                    if (arr != null) for (int i = 0; i < arr.length(); i++) f.add(arr.optInt(i));
                    lastFrame.set(f);
                }
                code = 200; out = "{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"result\":{\"success\":true,\"content\":\"ok\"}}";
            }
        }
        send(ex, code, out);
    }

    private void send(HttpExchange ex, int code, String body) throws IOException {
        String payload = body;
        String ctype = "application/json";
        if (mode == Mode.SSE) {
            // 标准 SSE 回包：一个事件含 event: 行 + data: 行（末尾双换行结束事件）
            // 客户端必须能从 data: 载荷行正确提取 JSON —— 这是本版本要验证的稳健性点
            payload = "event: message\ndata: " + body + "\n\n";
            ctype = "text/event-stream";
        }
        byte[] b = payload.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", ctype);
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(b); }
    }

    private static byte[] readAll(InputStream is) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    private static String jsonErr(int id, String msg) {
        return "{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"error\":{\"message\":\"" + msg + "\"}}";
    }
}
