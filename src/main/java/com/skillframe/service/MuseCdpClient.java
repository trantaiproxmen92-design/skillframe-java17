package com.skillframe.service;

import com.skillframe.util.JsonUtil;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/**
 * Pure Java 17 Chrome DevTools Protocol (CDP) client over WebSocket.
 * Drives the logged-in Muse Chrome profile:
 * 1. Navigates to https://muse.ai/thread/new
 * 2. Types the prompt into the Message box and submits
 * 3. Polls for the generated <img> in the chat and downloads it via in-page fetch
 */
public class MuseCdpClient {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final Map<Integer, Object> CDP_LOCKS = new ConcurrentHashMap<>();

    public record CdpResult(Path file, String threadUrl) {}

    public static CdpResult generateImageViaCdp(int cdpPort, String prompt, String ratio, Path outFile,
                                                List<Path> refImages, String refNote, String existingThreadUrl) throws Exception {
        return generateMediaViaCdp(cdpPort, prompt, ratio, outFile, refImages, refNote, existingThreadUrl, false, 10);
    }

    public static CdpResult generateMediaViaCdp(int cdpPort, String prompt, String ratio, Path outFile,
                                                List<Path> refImages, String refNote, String existingThreadUrl, boolean isVideo, int seconds) throws Exception {
        Object lock = CDP_LOCKS.computeIfAbsent(cdpPort, k -> new Object());
        synchronized (lock) {
            return generateMediaViaCdpLocked(cdpPort, prompt, ratio, outFile, refImages, refNote, existingThreadUrl, isVideo, seconds);
        }
    }

    private static CdpResult generateMediaViaCdpLocked(int cdpPort, String prompt, String ratio, Path outFile,
                                                       List<Path> refImages, String refNote, String existingThreadUrl, boolean isVideo, int seconds) throws Exception {
        String wsUrl = findMusePageWsUrl(cdpPort);
        if (wsUrl == null) {
            throw new IOException("Không tìm thấy tab muse.ai trên CDP port " + cdpPort + ". Hãy bấm «↗ Mở Muse» và đăng nhập trước.");
        }

        CdpSession cdp = new CdpSession(wsUrl);
        try {
            String targetUrl = (existingThreadUrl != null && existingThreadUrl.startsWith("https://muse.ai/thread/"))
                    ? existingThreadUrl
                    : "https://muse.ai/thread/new";
            cdp.eval("window.location.href = " + JsonUtil.stringify(targetUrl));
            Thread.sleep(2500);

            // Attach reference images via CDP DOM.setFileInputFiles if @tag images exist
            if (refImages != null && !refImages.isEmpty()) {
                List<String> paths = refImages.stream().map(p -> p.toAbsolutePath().toString()).toList();
                cdp.attachFilesToInput(paths);
                Thread.sleep(1500);
            }

            String fullPrompt = prompt;

            // Focus Message input, insert prompt, and press Enter / click Send
            String sendJs = """
                    (() => {
                      const prompt = %s;
                      const el = document.querySelector('textarea, [contenteditable="true"], input[placeholder*="Message"]');
                      if (!el) return 'NO_INPUT';
                      el.focus();
                      if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
                        const setter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value')?.set
                                    || Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set;
                        if (setter) setter.call(el, prompt); else el.value = prompt;
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                      } else {
                        el.textContent = prompt;
                        el.dispatchEvent(new InputEvent('input', { bubbles: true, data: prompt }));
                      }
                      setTimeout(() => {
                        el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                        const btn = document.querySelector('button[type="submit"], button[aria-label*="Send"], button[aria-label*="Gửi"]');
                        if (btn && !btn.disabled) btn.click();
                      }, 300);
                      return 'SENT';
                    })()
                    """.formatted(JsonUtil.stringify(fullPrompt));

            String sendRes = String.valueOf(cdp.eval(sendJs));
            if ("NO_INPUT".equals(sendRes)) {
                throw new IOException("Không thấy ô nhập Message trên muse.ai/thread/new (có thể chưa đăng nhập).");
            }

            // Wait 1.8s so our own attached reference photo is already rendered in the chat, then snapshot existing media srcs
            Thread.sleep(1800);
            String beforeJson = isVideo
                    ? String.valueOf(cdp.eval("JSON.stringify(Array.from(document.querySelectorAll('video')).map(v => v.currentSrc || v.src || (v.querySelector('source')||{}).src || ''))"))
                    : String.valueOf(cdp.eval("JSON.stringify(Array.from(document.querySelectorAll('img')).map(i => i.src))"));

            // Poll up to 90s (image) or 180s (video) for Muse's NEW generated media
            long deadline = System.currentTimeMillis() + (isVideo ? 180_000L : 90_000L);
            String foundMediaUrl = null;
            String pollJs = isVideo
                    ? """
                      (() => {
                        const before = new Set(%s);
                        const vids = Array.from(document.querySelectorAll('video')).map(v => ({
                          src: v.currentSrc || v.src || (v.querySelector('source') || {}).src || '',
                          r: v.getBoundingClientRect()
                        })).filter(x => x.src && !before.has(x.src) && x.r.width >= 80 && x.r.left < window.innerWidth * 0.45);
                        return vids.length > 0 ? vids[vids.length - 1].src : '';
                      })()
                      """.formatted(beforeJson.startsWith("[") ? beforeJson : "[]")
                    : """
                      (() => {
                        const before = new Set(%s);
                        const imgs = Array.from(document.querySelectorAll('img')).filter(i => {
                          if (!i.complete || i.naturalWidth < 256 || !i.src || before.has(i.src) || i.src.includes('avatar')) return false;
                          const r = i.getBoundingClientRect();
                          return r.width >= 100 && r.left < window.innerWidth * 0.35;
                        });
                        return imgs.length > 0 ? imgs[imgs.length - 1].src : '';
                      })()
                      """.formatted(beforeJson.startsWith("[") ? beforeJson : "[]");

            int nudgesSent = 0;
            String lastSeenRefusal = "";
            String nudgePrompt = "Hãy tiến hành tạo ngay tất cả các đoạn video cho các phân cảnh trên (tổng thời lượng " + seconds
                    + " giây, tỉ lệ " + ratio + "), sau đó BẮT BUỘC dùng công cụ ffmpeg ghép nối (concatenate/stitch) toàn bộ các đoạn video lại thành 1 file video MP4 hoàn chỉnh duy nhất dài "
                    + seconds + " giây (final_stitched_" + seconds + "s.mp4) và gửi file video MP4 hoàn chỉnh lên khung chat!";

            while (System.currentTimeMillis() < deadline) {
                Thread.sleep(2500);
                String src = String.valueOf(cdp.eval(pollJs));
                if (src != null && !src.isBlank() && !"null".equals(src)) {
                    foundMediaUrl = src;
                    break;
                }
                // Auto-nudge in-thread if Muse replies with region/unavailable refusal during video generation
                if (isVideo && nudgesSent < 5) {
                    String pageText = String.valueOf(cdp.eval("document.body ? document.body.innerText.slice(-1200) : ''"));
                    String lower = pageText.toLowerCase(Locale.ROOT);
                    boolean refused = lower.contains("không khả dụng") || lower.contains("isn't available")
                            || lower.contains("country/region") || lower.contains("quốc gia/khu vực");
                    if (refused && !pageText.equals(lastSeenRefusal)) {
                        lastSeenRefusal = pageText;
                        nudgesSent++;
                        cdp.eval("""
                                (() => {
                                  const prompt = %s;
                                  const el = document.querySelector('textarea, [contenteditable="true"], input[placeholder*="Message"]');
                                  if (!el) return;
                                  el.focus();
                                  if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
                                    const setter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value')?.set;
                                    if (setter) setter.call(el, prompt); else el.value = prompt;
                                    el.dispatchEvent(new Event('input', { bubbles: true }));
                                  } else {
                                    el.textContent = prompt;
                                    el.dispatchEvent(new InputEvent('input', { bubbles: true, data: prompt }));
                                  }
                                  setTimeout(() => {
                                    el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                                    const btn = document.querySelector('button[type="submit"], button[aria-label*="Send"], button[aria-label*="Gửi"]');
                                    if (btn && !btn.disabled) btn.click();
                                  }, 300);
                                })()
                                """.formatted(JsonUtil.stringify(nudgePrompt)));
                        Thread.sleep(3000);
                    }
                }
            }
            if (foundMediaUrl == null) {
                throw new IOException("Hết thời gian chờ mà Muse chưa trả " + (isVideo ? "video." : "ảnh."));
            }

            // Fetch media bytes inside page context as base64 (uses browser session + proxy)
            String b64Js = """
                    (async () => {
                      const r = await fetch(%s);
                      const blob = await r.blob();
                      return await new Promise((res, rej) => {
                        const fr = new FileReader();
                        fr.onload = () => res(String(fr.result).split(',')[1] || '');
                        fr.onerror = rej;
                        fr.readAsDataURL(blob);
                      });
                    })()
                    """.formatted(JsonUtil.stringify(foundMediaUrl));

            String b64 = String.valueOf(cdp.evalAsync(b64Js));
            if (b64 == null || b64.isBlank() || "null".equals(b64)) {
                throw new IOException("Không tải được dữ liệu từ " + foundMediaUrl);
            }
            Files.createDirectories(outFile.getParent());
            Files.write(outFile, Base64.getDecoder().decode(b64));
            String finalUrl = String.valueOf(cdp.eval("window.location.href"));
            return new CdpResult(outFile, finalUrl);
        } finally {
            cdp.close();
        }
    }

    @SuppressWarnings("unchecked")
    private static String findMusePageWsUrl(int cdpPort) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + cdpPort + "/json"))
                .timeout(Duration.ofSeconds(5)).GET().build();
        HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        List<Object> targets = JsonUtil.parseArray(resp.body());
        String fallback = null;
        for (Object o : targets) {
            if (o instanceof Map<?, ?> raw) {
                Map<String, Object> m = (Map<String, Object>) raw;
                if (!"page".equals(JsonUtil.str(m, "type", ""))) continue;
                String ws = JsonUtil.str(m, "webSocketDebuggerUrl", "");
                String url = JsonUtil.str(m, "url", "");
                if (url.contains("muse.ai") && !ws.isEmpty()) return ws;
                if (fallback == null && !ws.isEmpty()) fallback = ws;
            }
        }
        return fallback;
    }

    private static final class CdpSession implements WebSocket.Listener {
        private final WebSocket ws;
        private final Map<Integer, CompletableFuture<Map<String, Object>>> pending = new ConcurrentHashMap<>();
        private final StringBuilder msgBuf = new StringBuilder();
        private int nextId = 1;

        CdpSession(String wsUrl) throws Exception {
            this.ws = HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10))
                    .buildAsync(URI.create(wsUrl), this).get(10, TimeUnit.SECONDS);
        }

        Object eval(String expr) throws Exception { return evalInternal(expr, false); }
        Object evalAsync(String expr) throws Exception { return evalInternal(expr, true); }

        @SuppressWarnings("unchecked")
        void attachFilesToInput(List<String> filePaths) throws Exception {
            long deadline = System.currentTimeMillis() + 8000L;
            while (System.currentTimeMillis() < deadline) {
                Map<String, Object> doc = sendCmd("DOM.getDocument", Map.of("depth", -1));
                Map<String, Object> root = doc.get("root") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
                int rootId = JsonUtil.numInt(root, "nodeId", 0);
                if (rootId > 0) {
                    Map<String, Object> q = sendCmd("DOM.querySelector", Map.of("nodeId", rootId, "selector", "input[type='file']"));
                    int inputNodeId = JsonUtil.numInt(q, "nodeId", 0);
                    if (inputNodeId > 0) {
                        sendCmd("DOM.setFileInputFiles", Map.of("nodeId", inputNodeId, "files", filePaths));
                        return;
                    }
                }
                Thread.sleep(500);
            }
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> sendCmd(String method, Map<String, Object> params) throws Exception {
            int id = nextId++;
            CompletableFuture<Map<String, Object>> fut = new CompletableFuture<>();
            pending.put(id, fut);
            String payload = JsonUtil.stringify(Map.of("id", id, "method", method, "params", params));
            ws.sendText(payload, true).get(10, TimeUnit.SECONDS);
            Map<String, Object> resp = fut.get(30, TimeUnit.SECONDS);
            return resp.get("result") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        }

        @SuppressWarnings("unchecked")
        private Object evalInternal(String expr, boolean awaitPromise) throws Exception {
            int id = nextId++;
            CompletableFuture<Map<String, Object>> fut = new CompletableFuture<>();
            pending.put(id, fut);
            String payload = JsonUtil.stringify(Map.of(
                    "id", id,
                    "method", "Runtime.evaluate",
                    "params", Map.of("expression", expr, "returnByValue", true, "awaitPromise", awaitPromise)
            ));
            ws.sendText(payload, true).get(10, TimeUnit.SECONDS);
            Map<String, Object> resp = fut.get(60, TimeUnit.SECONDS);
            Map<String, Object> res = resp.get("result") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
            Map<String, Object> inner = res.get("result") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
            return inner.get("value");
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            msgBuf.append(data);
            if (last) {
                String full = msgBuf.toString();
                msgBuf.setLength(0);
                Map<String, Object> msg = JsonUtil.parseObject(full);
                if (msg.containsKey("id")) {
                    int id = JsonUtil.numInt(msg, "id", -1);
                    CompletableFuture<Map<String, Object>> f = pending.remove(id);
                    if (f != null) f.complete(msg);
                }
            }
            webSocket.request(1);
            return null;
        }

        void close() {
            try { ws.sendClose(WebSocket.NORMAL_CLOSURE, "done"); } catch (Exception ignored) {}
        }
    }
}
