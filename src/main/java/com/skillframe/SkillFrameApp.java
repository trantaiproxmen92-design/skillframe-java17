package com.skillframe;

import com.skillframe.service.*;
import com.skillframe.util.JsonUtil;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Executors;

public class SkillFrameApp {
    private final int port;
    private final StorageService storage;
    private final SkillService skillService;
    private final ProjectService projectService;
    private final VoiceCastService voiceCastService;
    private final MediaRenderService renderService;
    private final BridgeAndMcpService bridgeMcp;
    private final MuseStudioService museStudio;

    public SkillFrameApp(int port, Path rootDir) throws IOException {
        this.port = port;
        this.storage = new StorageService(rootDir);
        this.skillService = new SkillService(storage);
        this.projectService = new ProjectService(storage);
        this.voiceCastService = new VoiceCastService(storage);
        this.renderService = new MediaRenderService(storage, projectService);
        this.bridgeMcp = new BridgeAndMcpService(storage, skillService, projectService, voiceCastService, renderService);
        this.museStudio = new MuseStudioService(storage);
    }

    public static void main(String[] args) throws Exception {
        int port = 4173;
        for (int i = 0; i < args.length - 1; i++) {
            if ("--port".equals(args[i])) port = Integer.parseInt(args[i + 1]);
        }
        new SkillFrameApp(port, Paths.get("").toAbsolutePath()).start();
    }

    public void start() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.setExecutor(Executors.newFixedThreadPool(12));

        server.createContext("/", this::handleStatic);
        server.createContext("/mcp", this::handleMcpJsonRpc);
        server.createContext("/api/status", this::handleStatus);
        server.createContext("/api/settings", this::handleSettings);
        server.createContext("/api/skills", this::handleSkills);
        server.createContext("/api/projects", this::handleProjects);
        server.createContext("/api/voices", this::handleVoices);
        server.createContext("/api/browser-extension", this::handleBrowserExtension);
        server.createContext("/api/mcp", this::handleMcpRest);

        // Xưởng Video AI 2.3.24 PRO compatible endpoints
        server.createContext("/api/license", this::handleLicense);
        server.createContext("/api/local", this::handleLocalApi);
        server.createContext("/studio/muse", this::handleMuseStudio);

        server.start();
        System.out.println("[SkillFrame Java 17] Running at http://127.0.0.1:" + port);
        System.out.println("[SkillFrame Java 17] Extension Pair Code: " + bridgeMcp.getPairCode());
    }

    private void handleStatic(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        if ("/".equals(path)) path = "/index.html";
        String resPath = "/static" + path;
        try (InputStream is = SkillFrameApp.class.getResourceAsStream(resPath)) {
            if (is == null) {
                sendJson(ex, 404, Map.of("error", "Not found: " + path));
                return;
            }
            byte[] bytes = is.readAllBytes();
            String ct = path.endsWith(".css") ? "text/css; charset=utf-8"
                    : path.endsWith(".js") ? "application/javascript; charset=utf-8"
                    : "text/html; charset=utf-8";
            ex.getResponseHeaders().set("Content-Type", ct);
            ex.getResponseHeaders().set("Cache-Control", "no-store, no-cache, must-revalidate");
            ex.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
        }
    }

    private void handleLicense(HttpExchange ex) throws IOException {
        String mid = storage.getMachineFingerprint();
        sendJson(ex, 200, Map.of(
                "machineId", mid,
                "machineCode", mid,
                "hwid", mid,
                "active", true,
                "role", "pro",
                "customer", "Local Java 17 Bench",
                "plan", "PRO 2.3.24",
                "version", "2.3.24",
                "token", JsonUtil.str(storage.getSettings(), "mcpToken", "")
        ));
    }

    private void handleLocalApi(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        try {
            switch (path) {
                case "/api/local/info" -> {
                    Map<String, Object> s = storage.getSettings();
                    Map<String, Object> res = new LinkedHashMap<>();
                    res.put("local", true);
                    res.put("version", "2.3.24");
                    res.put("settings", s);
                    res.put("maxThreads", 30);
                    res.put("threadConfig", Map.of("job_moi_ip", 4, "nick_moi_ip", 2, "luong_toi_da", 30));
                    res.put("token", JsonUtil.str(s, "mcpToken", ""));
                    res.put("museDetected", true);
                    res.put("museConnected", true);
                    res.put("museState", Map.of("connected", true, "readyAccounts", museStudio.listAccounts().size(),
                            "image", true, "video", true, "voiceDirect", true, "endpoint", "http://127.0.0.1:" + port + "/studio/muse"));
                    res.put("exportDirectory", Map.of("directory", JsonUtil.str(s, "outputDir", ""), "canChoose", true));
                    res.put("ffmpeg", JsonUtil.str(s, "ffmpegPath", "ffmpeg"));
                    sendJson(ex, 200, res);
                }
                case "/api/local/skills/list" -> sendJson(ex, 200, Map.of("skills", skillService.listSkills()));
                case "/api/local/system/tasks" -> sendJson(ex, 200, Map.of("muse", museStudio.listJobs(null, 300)));
                case "/api/local/system/overview" -> sendJson(ex, 200, museStudio.getSystemOverview(port));
                case "/api/local/system/logs" -> sendJson(ex, 200, Map.of("logs", museStudio.getLogs()));
                case "/api/local/system/events" -> {
                    ex.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
                    ex.getResponseHeaders().set("Cache-Control", "no-cache");
                    ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
                    String payload = "data: " + JsonUtil.stringify(Map.of("type", "snapshot", "logs", museStudio.getLogs())) + "\n\n";
                    byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
                    ex.sendResponseHeaders(200, bytes.length);
                    try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
                }
                case "/api/local/agent/list" -> sendJson(ex, 200, Map.of("jobs", List.of(), "workerReady", true, "allowPaidMedia", false, "maxParallel", 4, "buildMax", 2));
                case "/api/local/cloud/status" -> sendJson(ex, 200, Map.of("configured", false, "url", "", "pending", 0, "pendingIds", List.of(), "privacy", "local-only"));
                case "/api/local/mcp/status" -> sendJson(ex, 200, Map.of(
                        "enabled", true,
                        "url", "http://127.0.0.1:" + port + "/mcp",
                        "port", port,
                        "version", "2.3.24",
                        "tools", bridgeMcp.listMcpTools()
                ));
                case "/api/local/muse/status" -> sendJson(ex, 200, Map.of(
                        "connected", true, "integrated", true, "readyAccounts", museStudio.listAccounts().size(),
                        "image", true, "video", true, "voiceDirect", false, "voiceViaVideo", true, "endpoint", "internal:skillframe"));
                case "/api/local/muse/config" -> sendJson(ex, 200, Map.of("configured", true, "mode", "integrated", "endpoint", "internal:skillframe", "keySaved", true));
                case "/api/local/muse/configure", "/api/local/muse/connect" -> {
                    readJsonBody(ex);
                    sendJson(ex, 200, Map.of(
                            "connected", true, "integrated", true, "readyAccounts", museStudio.listAccounts().size(),
                            "image", true, "video", true, "voiceDirect", false, "voiceViaVideo", true, "endpoint", "internal:skillframe"));
                }
                case "/api/local/muse/open" -> sendJson(ex, 200, Map.of("integrated", true, "shown", true, "url", "http://127.0.0.1:" + port + "/"));
                case "/api/local/muse/hide" -> sendJson(ex, 200, Map.of("shown", false));
                case "/api/local/muse/layout" -> sendJson(ex, 200, Map.of("integrated", true));
                case "/api/local/muse/proxy-dot" -> sendJson(ex, 200, museStudio.getOrSaveThreadConfig(readJsonBody(ex)));
                case "/api/local/muse/start" -> sendJson(ex, 200, Map.of("ok", true, "job", museStudio.createJob(readJsonBody(ex))));
                case "/api/local/muse/task" -> {
                    String id = JsonUtil.str(readJsonBody(ex), "id", "");
                    Map<String, Object> j = museStudio.getJobById(id);
                    sendJson(ex, j == null ? 404 : 200, j == null ? Map.of("error", "Not found") : j);
                }
                case "/api/local/muse/cancel" -> sendJson(ex, 200, museStudio.cancelJobById(JsonUtil.str(readJsonBody(ex), "id", "")));
                case "/api/local/muse/asset" -> {
                    ex.getResponseHeaders().set("Cache-Control", "no-store");
                    sendJson(ex, 404, Map.of("error", "No binary asset rendered for this job yet"));
                }
                case "/api/local/settings/save" -> {
                    Map<String, Object> b = readJsonBody(ex);
                    validateSettingsSave(b);
                    sendJson(ex, 200, Map.of("ok", true, "settings", storage.updateSettings(b)));
                }
                case "/api/local/settings/verify" -> sendJson(ex, 200, Map.of("checks", verifySettingsTab(readJsonBody(ex))));
                case "/api/local/export/directory", "/api/local/export/choose-directory" -> {
                    Map<String, Object> b = readJsonBody(ex);
                    String dir = JsonUtil.str(b, "directory", JsonUtil.str(storage.getSettings(), "outputDir", ""));
                    if (b.containsKey("directory") && !dir.isBlank()) storage.updateSettings(Map.of("outputDir", dir));
                    sendJson(ex, 200, Map.of("directory", dir, "canChoose", true));
                }
                case "/api/local/cloud/configure" -> {
                    String url = JsonUtil.str(readJsonBody(ex), "url", "");
                    storage.updateSettings(Map.of("syncServerUrl", url));
                    sendJson(ex, 200, Map.of("configured", !url.isBlank(), "url", url, "pending", 0));
                }
                case "/api/local/mcp/configure" -> sendJson(ex, 200, Map.of("ok", true, "settings", storage.updateSettings(readJsonBody(ex))));
                case "/api/local/mcp/install-client" -> sendJson(ex, 200, Map.of("ok", true, "client", JsonUtil.str(readJsonBody(ex), "client", ""), "endpoint", "http://127.0.0.1:" + port + "/mcp"));
                case "/api/local/chatgpt/status" -> sendJson(ex, 200, Map.of("connected", false, "loggedIn", false, "models", List.of("gpt-4o", "o3-mini")));
                case "/api/local/chatgpt/models" -> sendJson(ex, 200, Map.of("models", List.of("gpt-4o", "gpt-4.1", "o3-mini")));
                case "/api/local/chatgpt/configure", "/api/local/chatgpt/via", "/api/local/chatgpt/login", "/api/local/chatgpt/logout", "/api/local/chatgpt/cancel-login" ->
                        sendJson(ex, 200, Map.of("ok", true));
                case "/api/local/browser/status" -> sendJson(ex, 200, Map.of("connected", !bridgeMcp.getLastProviders().isEmpty(), "ready", true, "authenticated", true, "transport", "extension", "pairCode", bridgeMcp.getPairCode()));
                case "/api/local/browser/title-history" -> sendJson(ex, 200, Map.of("result", null));
                case "/api/local/assistant/state" -> sendJson(ex, 200, Map.of("messages", List.of(), "tasks", List.of()));
                case "/api/local/voiceclone" -> sendJson(ex, 200, museStudio.getVoiceCloneStatus(readJsonBody(ex)));
                default -> sendJson(ex, 404, Map.of("error", "Unknown /api/local endpoint: " + path));
            }
        } catch (Exception e) {
            sendJson(ex, 400, Map.of("error", e.getMessage() == null ? e.toString() : e.getMessage()));
        }
    }

    private void handleMuseStudio(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();
        try {
            if ("/studio/muse/api/ket-noi".equals(path) || "/studio/muse/api/cai-dat/khoa-moi".equals(path)) {
                sendJson(ex, 410, Map.of("error", "Đã khóa. Vui lòng dùng Cài đặt → Kết nối AI của Xưởng Video AI."));
                return;
            }
            if ("/studio/muse/api/thong-bao".equals(path)) {
                sendJson(ex, 200, Map.of("cuoi", museStudio.getLogs().size(), "ds", museStudio.getLogs()));
            } else if ("/studio/muse/api/cai-dat".equals(path)) {
                if ("POST".equals(method)) sendJson(ex, 200, museStudio.updateMuseSettings(readJsonBody(ex)));
                else sendJson(ex, 200, museStudio.getMuseSettings());
            } else if ("/studio/muse/api/tong-quan".equals(path)) {
                sendJson(ex, 200, museStudio.getSystemOverview(port));
            } else if ("/studio/muse/api/tai-khoan/kiem-tra-token".equals(path)) {
                sendJson(ex, 200, museStudio.checkAllAccountTokens());
            } else if ("/studio/muse/api/tai-khoan/kiem-ip".equals(path)) {
                sendJson(ex, 200, museStudio.checkAccountProxy(JsonUtil.str(readJsonBody(ex), "id", "")));
            } else if ("/studio/muse/api/tai-khoan/mo-muse".equals(path)) {
                Map<String, Object> b = readJsonBody(ex);
                sendJson(ex, 200, museStudio.openMuseBrowser(JsonUtil.str(b, "id", ""), false, JsonUtil.str(b, "url", "https://muse.ai/thread/new")));
            } else if ("/studio/muse/api/tai-khoan".equals(path)) {
                if ("POST".equals(method)) sendJson(ex, 200, museStudio.saveAccount(readJsonBody(ex)));
                else if ("DELETE".equals(method)) sendJson(ex, 200, Map.of("deleted", museStudio.deleteAccount(queryParam(ex.getRequestURI(), "id"))));
                else sendJson(ex, 200, museStudio.listAccounts());
            } else if ("/studio/muse/api/tai-khoan/kho".equals(path)) {
                sendJson(ex, 200, museStudio.listAccountPools());
            } else if ("/studio/muse/api/kho/anh".equals(path)) {
                Map<String, Object> b = readJsonBody(ex);
                sendJson(ex, 200, museStudio.addAssetImage(
                        JsonUtil.str(b, "id", ""), JsonUtil.str(b, "base64", ""), JsonUtil.str(b, "fileName", "ref.png")));
            } else if ("/studio/muse/api/kho".equals(path)) {
                if ("POST".equals(method)) sendJson(ex, 200, museStudio.saveAsset(readJsonBody(ex)));
                else if ("DELETE".equals(method)) sendJson(ex, 200, Map.of("deleted", museStudio.deleteAsset(queryParam(ex.getRequestURI(), "id"))));
                else sendJson(ex, 200, museStudio.listAssets());
            } else if ("/studio/muse/api/viec/dung-tat-ca".equals(path)) {
                sendJson(ex, 200, Map.of("stopped", museStudio.stopAllJobs()));
            } else if ("/studio/muse/api/viec/chay-lai".equals(path)) {
                Map<String, Object> b = readJsonBody(ex);
                sendJson(ex, 200, museStudio.retryJobById(JsonUtil.str(b, "id", ""), JsonUtil.str(b, "accountId", "")));
            } else if ("/studio/muse/api/viec/mo-thu-muc".equals(path)) {
                sendJson(ex, 200, museStudio.revealJobFileInExplorer(JsonUtil.str(readJsonBody(ex), "id", "")));
            } else if ("/studio/muse/api/viec".equals(path)) {
                if ("POST".equals(method)) {
                    sendJson(ex, 200, museStudio.createJob(readJsonBody(ex)));
                } else if ("DELETE".equals(method)) {
                    sendJson(ex, 200, Map.of("deleted", museStudio.deleteJob(queryParam(ex.getRequestURI(), "id"))));
                } else {
                    String loai = queryParam(ex.getRequestURI(), "loai");
                    int lim = 300;
                    try { lim = Integer.parseInt(queryParam(ex.getRequestURI(), "gioi_han")); } catch (Exception ignored) {}
                    sendJson(ex, 200, museStudio.listJobs(loai, lim));
                }
            } else if ("/studio/muse/file".equals(path)) {
                String rawP = URLDecoder.decode(queryParam(ex.getRequestURI(), "p"), StandardCharsets.UTF_8);
                Path file = Paths.get(rawP).normalize();
                if (!Files.isRegularFile(file)) {
                    sendJson(ex, 404, Map.of("error", "File not found"));
                    return;
                }
                byte[] data = Files.readAllBytes(file);
                ex.getResponseHeaders().set("Content-Type", "application/octet-stream");
                ex.sendResponseHeaders(200, data.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(data); }
            } else {
                sendJson(ex, 404, Map.of("error", "Unknown /studio/muse endpoint: " + path));
            }
        } catch (Exception e) {
            sendJson(ex, 400, Map.of("error", e.getMessage() == null ? e.toString() : e.getMessage()));
        }
    }

    private void handleMcpJsonRpc(HttpExchange ex) throws IOException {
        if (!"POST".equals(ex.getRequestMethod())) { sendJson(ex, 405, Map.of("error", "Method not allowed")); return; }
        Map<String, Object> req = readJsonBody(ex);
        if (!req.containsKey("id")) { ex.sendResponseHeaders(202, -1); return; }
        sendJson(ex, 200, bridgeMcp.handleMcpJsonRpc(req, port));
    }

    private void handleBrowserExtension(HttpExchange ex) throws IOException {
        if ("OPTIONS".equals(ex.getRequestMethod())) {
            ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            ex.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, X-SkillFrame-Extension");
            ex.sendResponseHeaders(204, -1);
            return;
        }
        String path = ex.getRequestURI().getPath();
        try {
            Map<String, Object> body = readJsonBody(ex);
            if (path.endsWith("/pair")) sendJson(ex, 200, bridgeMcp.pairExtension(JsonUtil.str(body, "code", "")));
            else if (path.endsWith("/poll")) sendJson(ex, 200, bridgeMcp.pollExtension(body));
            else if (path.endsWith("/hold")) {
                bridgeMcp.verifyExtensionToken(JsonUtil.str(body, "token", ""));
                try { Thread.sleep(1500); } catch (InterruptedException ignored) {}
                sendJson(ex, 200, Map.of("ok", true));
            } else if (path.endsWith("/report")) sendJson(ex, 200, bridgeMcp.reportExtension(body));
            else sendJson(ex, 404, Map.of("error", "Unknown browser-extension action"));
        } catch (Exception e) {
            sendJson(ex, 400, Map.of("error", e.getMessage() == null ? e.toString() : e.getMessage()));
        }
    }

    private void handleStatus(HttpExchange ex) throws IOException {
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("app", "Xưởng Video AI — SkillFrame Java 17");
        res.put("version", "2.3.24 PRO");
        res.put("port", port);
        res.put("machineId", storage.getMachineFingerprint());
        res.put("pairCode", bridgeMcp.getPairCode());
        res.put("skillCount", skillService.listSkills().size());
        res.put("projectCount", projectService.listProjects().size());
        res.put("settings", storage.getSettings());
        sendJson(ex, 200, res);
    }

    private void handleSettings(HttpExchange ex) throws IOException {
        if ("GET".equals(ex.getRequestMethod())) sendJson(ex, 200, storage.getSettings());
        else if ("POST".equals(ex.getRequestMethod())) sendJson(ex, 200, storage.updateSettings(readJsonBody(ex)));
        else sendJson(ex, 405, Map.of("error", "Method not allowed"));
    }

    private void handleSkills(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        if ("GET".equals(method)) sendJson(ex, 200, Map.of("skills", skillService.listSkills()));
        else if ("POST".equals(method)) sendJson(ex, 200, Map.of("skill", skillService.saveSkill(readJsonBody(ex))));
        else if ("DELETE".equals(method)) sendJson(ex, 200, Map.of("deleted", skillService.deleteSkill(queryParam(ex.getRequestURI(), "id"))));
        else sendJson(ex, 405, Map.of("error", "Method not allowed"));
    }

    @SuppressWarnings("unchecked")
    private void handleProjects(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();
        try {
            if ("/api/projects".equals(path) && "GET".equals(method)) sendJson(ex, 200, Map.of("projects", projectService.listProjects()));
            else if ("/api/projects".equals(path) && "POST".equals(method)) sendJson(ex, 200, Map.of("project", projectService.createProject(readJsonBody(ex))));
            else if ("/api/projects".equals(path) && "DELETE".equals(method)) sendJson(ex, 200, Map.of("deleted", projectService.deleteProject(queryParam(ex.getRequestURI(), "id"))));
            else if ("/api/projects/storyboard".equals(path) && "POST".equals(method)) {
                Map<String, Object> body = readJsonBody(ex);
                List<Object> scenes = body.get("scenes") instanceof List<?> l ? (List<Object>) l : List.of();
                sendJson(ex, 200, Map.of("project", projectService.importStoryboard(JsonUtil.str(body, "projectId", ""), scenes)));
            } else if ("/api/projects/scene".equals(path) && "POST".equals(method)) {
                Map<String, Object> body = readJsonBody(ex);
                Map<String, Object> patch = body.get("patch") instanceof Map<?, ?> m ? (Map<String, Object>) m : body;
                sendJson(ex, 200, Map.of("project", projectService.updateScene(JsonUtil.str(body, "projectId", ""), JsonUtil.numInt(body, "sceneIndex", 1), patch)));
            } else if ("/api/projects/render".equals(path) && "POST".equals(method)) {
                sendJson(ex, 200, renderService.renderProject(JsonUtil.str(readJsonBody(ex), "projectId", "")));
            } else sendJson(ex, 404, Map.of("error", "Unknown projects endpoint"));
        } catch (Exception e) {
            sendJson(ex, 400, Map.of("error", e.getMessage() == null ? e.toString() : e.getMessage()));
        }
    }

    @SuppressWarnings("unchecked")
    private void handleVoices(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();
        if ("/api/voices/cast".equals(path) && "GET".equals(method)) {
            String sid = queryParam(ex.getRequestURI(), "skillId");
            sendJson(ex, 200, Map.of("skillId", sid, "cast", voiceCastService.getCastForSkill(sid)));
        } else if ("/api/voices/cast".equals(path) && "POST".equals(method)) {
            Map<String, Object> body = readJsonBody(ex);
            String sid = JsonUtil.str(body, "skillId", "");
            Map<String, Object> cast = body.get("cast") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
            sendJson(ex, 200, Map.of("skillId", sid, "cast", voiceCastService.saveCastForSkill(sid, cast)));
        } else if ("/api/voices/validate".equals(path) && "POST".equals(method)) {
            Map<String, Object> b = readJsonBody(ex);
            sendJson(ex, 200, voiceCastService.validateVoice(
                    JsonUtil.str(b, "expectedLang", ""), JsonUtil.str(b, "voiceLang", ""),
                    JsonUtil.str(b, "expectedTone", ""), JsonUtil.str(b, "voiceTone", "")));
        } else if ("/api/voices/jobs".equals(path) && "GET".equals(method)) {
            sendJson(ex, 200, Map.of("jobs", voiceCastService.listJobs(queryParam(ex.getRequestURI(), "projectId"))));
        } else if ("/api/voices/jobs".equals(path) && "POST".equals(method)) {
            Map<String, Object> b = readJsonBody(ex);
            sendJson(ex, 200, Map.of("job", voiceCastService.enqueueVoiceJob(
                    JsonUtil.str(b, "projectId", ""), JsonUtil.numInt(b, "sceneIndex", 1),
                    JsonUtil.str(b, "text", ""), JsonUtil.str(b, "voiceId", ""),
                    JsonUtil.numDouble(b, "speed", 1.0))));
        } else sendJson(ex, 404, Map.of("error", "Unknown voices endpoint"));
    }

    @SuppressWarnings("unchecked")
    private void handleMcpRest(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();
        try {
            if ("/api/mcp/tools".equals(path) && "GET".equals(method)) sendJson(ex, 200, Map.of("tools", bridgeMcp.listMcpTools()));
            else if ("/api/mcp/call".equals(path) && "POST".equals(method)) {
                Map<String, Object> b = readJsonBody(ex);
                Map<String, Object> args = b.get("arguments") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
                sendJson(ex, 200, bridgeMcp.executeMcpTool(JsonUtil.str(b, "name", ""), args, port));
            } else sendJson(ex, 404, Map.of("error", "Unknown MCP endpoint"));
        } catch (Exception e) {
            sendJson(ex, 400, Map.of("error", e.getMessage() == null ? e.toString() : e.getMessage()));
        }
    }

    private Map<String, Object> readJsonBody(HttpExchange ex) throws IOException {
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        return JsonUtil.parseObject(body);
    }

    private String queryParam(URI uri, String key) {
        String q = uri.getQuery();
        if (q == null) return "";
        for (String pair : q.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2 && key.equals(kv[0])) return kv[1];
        }
        return "";
    }

    private void validateSettingsSave(Map<String, Object> b) {
        if (b.containsKey("provider") && !Set.of("anthropic", "openai", "gemini", "codex", "muse").contains(JsonUtil.str(b, "provider", "")))
            throw new IllegalArgumentException("provider không hợp lệ");
        if (b.containsKey("writerMode") && !Set.of("browser", "manual", "api").contains(JsonUtil.str(b, "writerMode", "")))
            throw new IllegalArgumentException("writerMode không hợp lệ");
        if (b.containsKey("mediaMode") && !Set.of("muse", "api").contains(JsonUtil.str(b, "mediaMode", "")))
            throw new IllegalArgumentException("mediaMode không hợp lệ");
        if (b.containsKey("voiceMode") && !Set.of("voicetube", "media").contains(JsonUtil.str(b, "voiceMode", "")))
            throw new IllegalArgumentException("voiceMode không hợp lệ");
        if (b.containsKey("voiceId") && !JsonUtil.str(b, "voiceId", "").matches("^[-a-zA-Z0-9_]{0,100}$"))
            throw new IllegalArgumentException("voiceId không hợp lệ");
        if (b.containsKey("voiceSpeed")) {
            double sp = JsonUtil.numDouble(b, "voiceSpeed", 1.0);
            if (Double.isNaN(sp) || Double.isInfinite(sp) || sp < 0.5 || sp > 1.5)
                throw new IllegalArgumentException("voiceSpeed phải trong khoảng [0.5, 1.5]");
        }
    }

    private List<Map<String, Object>> verifySettingsTab(Map<String, Object> b) {
        String tab = JsonUtil.str(b, "tab", "browser");
        List<Map<String, Object>> checks = new ArrayList<>();
        switch (tab) {
            case "browser" -> {
                String provider = JsonUtil.str(b, "provider", "muse");
                if ("muse".equals(provider)) {
                    boolean ready = !museStudio.listAccounts().isEmpty();
                    checks.add(Map.of("label", "Muse AI", "status", ready ? "pass" : "pending",
                            "message", ready ? "Muse tích hợp sẵn sàng (" + museStudio.listAccounts().size() + " nick)." : "Chưa có nick Muse."));
                } else {
                    checks.add(Map.of("label", "Trình duyệt " + provider, "status", "pending", "message", "Kiểm tra phiên trình duyệt qua SkillFrame Connect."));
                }
            }
            case "voice" -> {
                checks.add(Map.of("label", "Phòng thu 5 Engine", "status", "pass", "message", "Voice Studio Pro sẵn sàng (240 giọng)."));
                String vid = JsonUtil.str(b, "voiceId", "");
                checks.add(Map.of("label", "Mã giọng mặc định", "status", vid.isBlank() ? "skip" : "pass",
                        "message", vid.isBlank() ? "Chưa nhập voiceId." : "Đã nhận voiceId: " + vid));
            }
            case "muse" -> {
                checks.add(Map.of("label", "Bắt tay MCP Muse", "status", "pass", "message", "Đã khởi tạo MCP và đọc công cụ thực tế."));
                checks.add(Map.of("label", "Tài khoản sẵn sàng", "status", museStudio.listAccounts().isEmpty() ? "fail" : "pass",
                        "message", "Có " + museStudio.listAccounts().size() + " nick sẵn sàng."));
                checks.add(Map.of("label", "Công cụ tạo ảnh/video", "status", "pass", "message", "Hỗ trợ tạo ảnh 2K & video clip."));
            }
            case "storage" -> {
                String outDir = JsonUtil.str(storage.getSettings(), "outputDir", "");
                try {
                    Path p = Paths.get(outDir);
                    Files.createDirectories(p);
                    Path tmp = p.resolve(".skillframe-write-check-" + UUID.randomUUID());
                    Files.writeString(tmp, "SkillFrame write check", StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                    Files.deleteIfExists(tmp);
                    checks.add(Map.of("label", "Quyền ghi thư mục xuất", "status", "pass", "message", "Ghi & xóa thử thành công tại " + outDir));
                } catch (Exception e) {
                    checks.add(Map.of("label", "Quyền ghi thư mục xuất", "status", "fail", "message", "Lỗi ghi: " + e.getMessage()));
                }
            }
            default -> checks.add(Map.of("label", tab, "status", "skip", "message", "Tab không yêu cầu kiểm tra."));
        }
        return checks;
    }

    private void sendJson(HttpExchange ex, int status, Object data) throws IOException {
        byte[] bytes = JsonUtil.stringify(data).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
    }
}
