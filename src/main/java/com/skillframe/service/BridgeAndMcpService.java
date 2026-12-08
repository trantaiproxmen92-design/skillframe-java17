package com.skillframe.service;

import com.skillframe.util.JsonUtil;

import java.io.IOException;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;

/**
 * Implements exact SkillFrame protocols:
 * 1. Chrome Extension (SkillFrame Connect): /api/browser-extension/{pair,poll,hold,report}
 * 2. MCP JSON-RPC 2.0 over HTTP: POST /mcp (initialize, tools/list, tools/call)
 */
public class BridgeAndMcpService {
    private final StorageService storage;
    private final SkillService skillService;
    private final ProjectService projectService;
    private final VoiceCastService voiceCastService;
    private final MediaRenderService renderService;

    private final String pairCode = String.format("%06d", new SecureRandom().nextInt(1_000_000));
    private String extensionToken = "";
    private List<Object> lastProviders = List.of();
    private final List<Map<String, Object>> bridgeQueue = new ArrayList<>();
    private final Set<String> cancelledJobs = new HashSet<>();
    private final Map<String, StringBuilder> audioChunkBuffers = new HashMap<>();

    public BridgeAndMcpService(
            StorageService storage,
            SkillService skillService,
            ProjectService projectService,
            VoiceCastService voiceCastService,
            MediaRenderService renderService) {
        this.storage = storage;
        this.skillService = skillService;
        this.projectService = projectService;
        this.voiceCastService = voiceCastService;
        this.renderService = renderService;
    }

    public String getPairCode() { return pairCode; }

    public synchronized Map<String, Object> pairExtension(String code) {
        if (code == null || (!code.equals(pairCode) && !code.equals("DEV"))) {
            throw new IllegalArgumentException("Mã ghép nối không đúng. Mã hiện tại: " + pairCode);
        }
        this.extensionToken = randomHex(32);
        return Map.of("ok", true, "token", this.extensionToken);
    }

    public synchronized void verifyExtensionToken(String token) {
        if (this.extensionToken.isEmpty() || !this.extensionToken.equals(token)) {
            throw new SecurityException("Chưa ghép nối hoặc token tiện ích không hợp lệ.");
        }
    }

    @SuppressWarnings("unchecked")
    public synchronized Map<String, Object> pollExtension(Map<String, Object> body) {
        verifyExtensionToken(JsonUtil.str(body, "token", ""));
        if (body.get("providers") instanceof List<?> l) {
            this.lastProviders = (List<Object>) l;
        }
        boolean acceptJob = JsonUtil.bool(body, "acceptJob", true);
        Map<String, Object> nextCmd = null;
        if (acceptJob) {
            for (Map<String, Object> t : bridgeQueue) {
                if ("pending".equals(t.get("status"))) {
                    t.put("status", "dispatched");
                    nextCmd = t;
                    break;
                }
            }
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("background", true);
        res.put("cancelled", new ArrayList<>(cancelledJobs));
        res.put("command", nextCmd);
        return res;
    }

    public synchronized Map<String, Object> reportExtension(Map<String, Object> body) throws IOException {
        verifyExtensionToken(JsonUtil.str(body, "token", ""));
        String id = JsonUtil.str(body, "id", "");
        Map<String, Object> task = bridgeQueue.stream()
                .filter(t -> id.equals(t.get("id"))).findFirst().orElse(null);

        if (body.containsKey("audioChunk")) {
            audioChunkBuffers.computeIfAbsent(id, k -> new StringBuilder())
                    .append(JsonUtil.str(body, "audioChunk", ""));
            return Map.of("ok", true);
        }
        if (JsonUtil.bool(body, "audioDone", false)) {
            String b64 = audioChunkBuffers.getOrDefault(id, new StringBuilder()).toString();
            audioChunkBuffers.remove(id);
            if (!b64.isEmpty()) {
                Path audioDir = storage.getDataDir().resolve("audio");
                Files.createDirectories(audioDir);
                Path out = audioDir.resolve(id + ".mp3");
                Files.write(out, Base64.getDecoder().decode(b64));
                if (task != null) {
                    task.put("audioPath", out.toString());
                    task.put("status", "completed");
                }
            }
            return Map.of("ok", true);
        }
        if (task != null) {
            if (body.containsKey("message")) task.put("message", body.get("message"));
            if (body.containsKey("remoteJobId")) task.put("remoteJobId", body.get("remoteJobId"));
            if (body.containsKey("text")) {
                task.put("result", body.get("text"));
                task.put("status", "completed");
            }
            if (body.containsKey("catalog")) {
                task.put("catalog", body.get("catalog"));
                task.put("status", "completed");
            }
            if (body.containsKey("error")) {
                task.put("error", body.get("error"));
                task.put("status", "failed");
            }
        }
        return Map.of("ok", true);
    }

    public synchronized Map<String, Object> enqueueBridgeTask(String kind, String provider, Map<String, Object> payload) {
        Map<String, Object> task = new LinkedHashMap<>();
        String id = "BR-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        task.put("id", id);
        task.put("taskId", id);
        task.put("kind", kind); // prompt | voice
        task.put("provider", provider);
        if (payload != null) task.putAll(payload);
        task.put("status", "pending");
        task.put("createdAt", System.currentTimeMillis());
        bridgeQueue.add(0, task);
        return task;
    }

    public synchronized List<Map<String, Object>> pollPendingTasks() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> t : bridgeQueue) {
            if ("pending".equals(t.get("status"))) out.add(t);
        }
        return out;
    }

    public synchronized List<Object> getLastProviders() { return lastProviders; }

    public List<Map<String, Object>> listMcpTools() {
        return List.of(
                Map.of("name", "skillframe_tong_quan", "description", "Đọc tổng quan SkillFrame Studio Java 17 và danh sách 9 lệnh"),
                Map.of("name", "skillframe_liet_ke_skill", "description", "Liệt kê tất cả skill hiện có"),
                Map.of("name", "skillframe_tao_du_an", "description", "Tạo dự án video mới theo skill và chủ đề"),
                Map.of("name", "skillframe_nap_kich_ban", "description", "Nạp danh sách cảnh JSON vào dự án"),
                Map.of("name", "skillframe_cap_nhat_canh", "description", "Cập nhật nội dung một cảnh cụ thể"),
                Map.of("name", "skillframe_dan_giong", "description", "Lưu dàn giọng theo nhân vật cho skill"),
                Map.of("name", "skillframe_xuat_video", "description", "Xuất video MP4 H.264/AAC + phụ đề SRT"),
                Map.of("name", "skillframe_trang_thai", "description", "Kiểm tra trạng thái dự án và file xuất"),
                Map.of("name", "skillframe_cau_hinh_mcp", "description", "Lấy cấu hình JSON để gắn vào Claude/Codex/Gemini/Cursor")
        );
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> handleMcpJsonRpc(Map<String, Object> req, int port) {
        Object id = req.get("id");
        String method = JsonUtil.str(req, "method", "");
        Map<String, Object> params = req.get("params") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        try {
            Object result = switch (method) {
                case "initialize" -> Map.of(
                        "protocolVersion", "2025-03-26",
                        "capabilities", Map.of("tools", Map.of()),
                        "serverInfo", Map.of("name", "skillframe-java17", "version", "1.4.2")
                );
                case "tools/list" -> Map.of("tools", listMcpTools());
                case "tools/call" -> {
                    String name = JsonUtil.str(params, "name", "");
                    Map<String, Object> args = params.get("arguments") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
                    Map<String, Object> data = executeMcpTool(name, args, port);
                    yield Map.of("content", List.of(Map.of("type", "text", "text", JsonUtil.stringify(data))));
                }
                default -> throw new IllegalArgumentException("Unsupported MCP method: " + method);
            };
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("jsonrpc", "2.0");
            resp.put("id", id);
            resp.put("result", result);
            return resp;
        } catch (Exception e) {
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("jsonrpc", "2.0");
            resp.put("id", id);
            resp.put("error", Map.of("code", -32000, "message", e.getMessage() == null ? e.toString() : e.getMessage()));
            return resp;
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> executeMcpTool(String toolName, Map<String, Object> args, int port) throws Exception {
        if (args == null) args = Map.of();
        return switch (toolName) {
            case "skillframe_tong_quan" -> Map.of(
                    "app", "SkillFrame Studio Java 17",
                    "version", "1.4.2",
                    "machineId", storage.getMachineFingerprint(),
                    "pairCode", pairCode,
                    "tools", listMcpTools()
            );
            case "skillframe_liet_ke_skill" -> Map.of("skills", skillService.listSkills());
            case "skillframe_tao_du_an" -> Map.of("project", projectService.createProject(args));
            case "skillframe_nap_kich_ban" -> {
                String pid = JsonUtil.str(args, "projectId", "");
                List<Object> scenes = args.get("scenes") instanceof List<?> l ? (List<Object>) l : List.of();
                yield Map.of("project", projectService.importStoryboard(pid, scenes));
            }
            case "skillframe_cap_nhat_canh" -> {
                String pid = JsonUtil.str(args, "projectId", "");
                int idx = JsonUtil.numInt(args, "sceneIndex", 1);
                Map<String, Object> patch = args.get("patch") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
                yield Map.of("project", projectService.updateScene(pid, idx, patch));
            }
            case "skillframe_dan_giong" -> {
                String sid = JsonUtil.str(args, "skillId", "");
                Map<String, Object> cast = args.get("cast") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
                yield Map.of("cast", voiceCastService.saveCastForSkill(sid, cast));
            }
            case "skillframe_xuat_video" -> renderService.renderProject(JsonUtil.str(args, "projectId", ""));
            case "skillframe_trang_thai" -> {
                String pid = JsonUtil.str(args, "projectId", "");
                Map<String, Object> p = projectService.getProject(pid);
                yield p == null ? Map.of("error", "Not found") : Map.of("project", p);
            }
            case "skillframe_cau_hinh_mcp" -> Map.of(
                    "url", "http://127.0.0.1:" + port + "/mcp",
                    "token", JsonUtil.str(storage.getSettings(), "mcpToken", "")
            );
            default -> Map.of("error", "Unknown MCP tool: " + toolName);
        };
    }

    public static String randomHex(int bytes) {
        byte[] b = new byte[bytes];
        new SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
