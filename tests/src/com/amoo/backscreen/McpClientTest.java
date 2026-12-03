package com.amoo.backscreen;

import java.util.List;

/**
 * PC integration tests for the real {@link McpClient} against {@link MockMcpServer}.
 * Exercises the full push path plus the 429 / 401 / business-failure / recovery
 * branches that the on-device channel must survive.
 */
public final class McpClientTest {

    static int passed = 0, failed = 0;

    static void check(String name, boolean cond) {
        if (cond) { passed++; System.out.println("  PASS " + name); }
        else { failed++; System.out.println("  FAIL " + name); }
    }

    static int[] makeFrame(int n) {
        int[] f = new int[n];
        for (int i = 0; i < n; i++) f[i] = (i * 7) % 256;
        return f;
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== McpClient PC integration tests ===");
        int port = 18799;
        String key = "test-key-123";
        MockMcpServer srv = new MockMcpServer(port, key);
        try {
            String ep = "http://127.0.0.1:" + port + "/mcp";

            // 1) handshake ok in NORMAL mode
            McpClient c = new McpClient(ep, key);
            McpClient.Result r = c.initialize();
            check("initialize returns ok in NORMAL mode", r.ok);

            // 2) pushFrame success records the exact frame
            int[] frame = makeFrame(391);
            r = c.pushFrame(frame);
            check("pushFrame returns ok", r.ok);
            List<Integer> got = srv.getLastFrame();
            check("server received a frame of 391 ints", got != null && got.size() == 391);
            boolean same = got != null;
            for (int i = 0; same && i < 391; i++) if (got.get(i) != frame[i]) same = false;
            check("server received the exact frame values", same);
            check("server saw >=2 requests (initialize + push)", srv.getRequestCount() >= 2);
            check("auth header was accepted", srv.isLastAuthOk());

            // 3) wrong key -> 401
            McpClient bad = new McpClient(ep, "wrong-key");
            r = bad.pushFrame(makeFrame(391));
            check("wrong key -> ok=false", !r.ok);
            check("wrong key -> message mentions 401", r.text.contains("401"));

            // 4) rate limit -> 429
            srv.setMode(MockMcpServer.Mode.RATE_LIMIT);
            r = c.pushFrame(makeFrame(391));
            check("rate limit -> ok=false", !r.ok);
            check("rate limit -> message mentions 429", r.text.contains("429"));

            // 5) business failure (success=false) -> ok=false
            srv.setMode(MockMcpServer.Mode.BIZ_FAIL);
            r = c.pushFrame(makeFrame(391));
            check("business failure -> ok=false", !r.ok);

            // 6) recovers to ok after leaving failure modes
            srv.setMode(MockMcpServer.Mode.NORMAL);
            r = c.pushFrame(makeFrame(391));
            check("recovers to ok after leaving failure modes", r.ok);

            // 7) SSE response (event: message + data: {...}) must be parsed as success
            srv.setMode(MockMcpServer.Mode.SSE);
            int[] sseFrame = makeFrame(391);
            r = c.pushFrame(sseFrame);
            check("SSE response parsed as success", r.ok);
            List<Integer> sseGot = srv.getLastFrame();
            boolean sseSame = sseGot != null && sseGot.size() == 391;
            for (int i = 0; sseSame && i < 391; i++) if (sseGot.get(i) != sseFrame[i]) sseSame = false;
            check("SSE: server received the exact frame values", sseSame);

            // 8) slow channel (server sleeps past readTimeout) -> failure, not hang
            srv.setMode(MockMcpServer.Mode.SLOW);
            long t0 = System.currentTimeMillis();
            r = c.pushFrame(makeFrame(391));
            long dt = System.currentTimeMillis() - t0;
            check("slow channel -> ok=false (read timeout)", !r.ok);
            check("slow channel did not hang (readTimeout=8s, dt in [7s,20s])", dt >= 7000 && dt < 20000);

        } finally {
            srv.stop();
        }
        System.out.println("=== RESULT: passed=" + passed + " failed=" + failed + " ===");
        if (failed > 0) System.exit(1);
    }
}
