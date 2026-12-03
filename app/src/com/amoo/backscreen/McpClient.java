package com.amoo.backscreen;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;

/**
 * 本机能能力通道客户端：JSON-RPC over HTTP。
 *
 * 系统把背屏能力挂在 127.0.0.1 的 MCP 服务上，只认 Authorization: Bearer <api key>。
 * 这个类不猜协议、不绕过鉴权：有 key 就按规范调用，没 key 就明确失败。
 */
public final class McpClient {

    public static final String DEF_ENDPOINT = "http://127.0.0.1:8765/mcp";

    public static class Result {
        public final boolean ok;
        public final String text;

        Result(boolean ok, String text) {
            this.ok = ok;
            this.text = text;
        }
    }

    private final String endpoint;
    private final String key;
    private int seq = 1;

    public McpClient(String endpoint, String key) {
        this.endpoint = (endpoint == null || endpoint.trim().isEmpty()) ? DEF_ENDPOINT : endpoint.trim();
        this.key = key == null ? "" : key.trim();
    }

    private Result rpc(String method, JSONObject params) {
        HttpURLConnection c = null;
        try {
            JSONObject body = new JSONObject();
            body.put("jsonrpc", "2.0");
            body.put("id", seq++);
            body.put("method", method);
            if (params != null) body.put("params", params);

            c = (HttpURLConnection) new URL(endpoint).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(4000);
            c.setReadTimeout(8000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Accept", "application/json, text/event-stream");
            if (!key.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + key);

            OutputStream os = c.getOutputStream();
            os.write(body.toString().getBytes(Charset.forName("UTF-8")));
            os.close();

            int code = c.getResponseCode();
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            StringBuilder sb = new StringBuilder();
            if (is != null) {
                BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
                String line;
                boolean sawData = false;
                while ((line = br.readLine()) != null) {
                    String t = line.trim();
                    if (t.isEmpty() || t.startsWith(":")) continue;   // 空行(SSE事件分隔) / 注释行
                    if (t.startsWith("data:")) {
                        // SSE 载荷行：只收集 data: 之后的内容，多个 data 行(分片)用换行拼接
                        String payload = t.substring(5).trim();
                        if (sawData) sb.append('\n');
                        sb.append(payload);
                        sawData = true;
                    } else if (!sawData
                            && !t.startsWith("event:") && !t.startsWith("id:")
                            && !t.startsWith("retry:")) {
                        // 未见到 data: 前，且不是 SSE 控制行 -> 视为纯 JSON 逐行拼接(兼容老行为)
                        sb.append(t);
                    }
                    // 其余 SSE 控制行(event:/id:/retry:)在已见 data: 后一律忽略，不污染 JSON
                }
                br.close();
            }
            String text = sb.toString();
            if (code == 401) return new Result(false, "通道拒绝：401 未授权（key 失效或作品包启动过之前的状态）");
            if (code >= 400) return new Result(false, "HTTP " + code + "：" + shortText(text));

            JSONObject o = new JSONObject(text);
            if (o.has("error") && !o.isNull("error")) {
                JSONObject e = o.optJSONObject("error");
                String msg = e == null ? o.optString("error") : e.optString("message");
                return new Result(false, "通道报错：" + msg);
            }
            // 业务层失败（success=false 或 errorCode 非 0）也要算失败，不能当成成功
            JSONObject res = o.optJSONObject("result");
            if (res != null) {
                int ec = res.optInt("errorCode", 0);
                boolean okFlag = res.optBoolean("success", true);
                if (ec != 0 || !okFlag) {
                    String em = res.optString("errorMsg", "");
                    if (em == null || em.isEmpty()) em = res.optString("content", "");
                    return new Result(false, "能力返回失败(" + ec + ")：" + shortText(em));
                }
            }
            return new Result(true, text);
        } catch (Throwable t) {
            return new Result(false, "连不上本机通道（" + t.getClass().getSimpleName() + "）");
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private String shortText(String s) {
        if (s == null) return "";
        String t = s.replace('\n', ' ').trim();
        return t.length() > 120 ? t.substring(0, 120) : t;
    }

    /** 握手：MCP initialize */
    public Result initialize() {
        try {
            JSONObject p = new JSONObject();
            // 协议版本：按 MCP 规范由客户端申报自己支持的版本，服务端回它选定的版本。
            // 本机服务端实测返回 2025-06-18；旧值 2024-11-05 已过期（v9.61 对齐）。
            p.put("protocolVersion", "2025-06-18");
            p.put("capabilities", new JSONObject());
            JSONObject info = new JSONObject();
            // 更名后客户端标识同步为 backscreen-native；version 必须与 AndroidManifest
            // 的 versionName 一致（tools/verify.ps1 有门禁，不一致即 FAIL）。
            info.put("name", "backscreen-native");
            info.put("version", "9.76");
            p.put("clientInfo", info);
            Result r = rpc("initialize", p);
            if (!r.ok) return r;
            // 有些实现需要补一个 initialized 通知，失败不影响后续调用
            rpc("notifications/initialized", null);
            return r;
        } catch (Throwable t) {
            return new Result(false, "握手失败：" + t.getMessage());
        }
    }

    /** 列出能力名 */
    public Result listTools() {
        return rpc("tools/list", new JSONObject());
    }

    /** 调一个能力 */
    public Result callTool(String name, JSONObject args) {
        try {
            JSONObject p = new JSONObject();
            p.put("name", name);
            p.put("arguments", args == null ? new JSONObject() : args);
            return rpc("tools/call", p);
        } catch (Throwable t) {
            return new Result(false, "调用失败：" + t.getMessage());
        }
    }

    /** 推一帧：frame 必须是 391 个 0-255 的整数 */
    public Result pushFrame(int[] frame) {
        try {
            JSONArray arr = new JSONArray();
            for (int v : frame) arr.put(v);
            JSONObject args = new JSONObject();
            args.put("frame", arr);
            return callTool("set_back_screen_frame", args);
        } catch (Throwable t) {
            return new Result(false, "组装帧失败：" + t.getMessage());
        }
    }

    /** 读背屏状态 */
    public Result displayInfo() {
        return callTool("get_back_screen_display_info", new JSONObject());
    }
}
