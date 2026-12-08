package com.skillframe.service;

import com.skillframe.util.JsonUtil;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Implements Xưởng Video AI 2.3.24 PRO Studio backend:
 * - Image & Video job queues (/studio/muse/api/viec, /api/local/system/tasks)
 * - Character & Asset @tag library (/studio/muse/api/kho)
 * - Muse Accounts & Pools (/studio/muse/api/tai-khoan)
 * - 5-Engine Voice Studio (/api/local/voiceclone)
 * - Live SSE Technical Logs (/api/local/system/events)
 */
public class MuseStudioService {
    private static final String JOBS_FILE = "muse-jobs.json";
    private static final String ASSETS_FILE = "muse-assets.json";
    private static final String ACCOUNTS_FILE = "muse-accounts.json";
    private static final String MUSE_CFG_FILE = "muse-settings.json";

    private final StorageService storage;
    private final List<Map<String, Object>> jobs;
    private final List<Map<String, Object>> assets;
    private final List<Map<String, Object>> accounts;
    private final Map<String, Object> museSettings;
    private final List<Map<String, Object>> logs = new CopyOnWriteArrayList<>();
    private final Map<String, Integer> accountCdpPorts = new java.util.concurrent.ConcurrentHashMap<>();
    private int nextCdpPort = 9222;
    private int roundRobinIdx = 0;

    public MuseStudioService(StorageService storage) throws IOException {
        this.storage = storage;
        this.jobs = storage.loadList(JOBS_FILE);
        this.assets = storage.loadList(ASSETS_FILE);
        this.accounts = storage.loadList(ACCOUNTS_FILE);
        this.museSettings = loadMuseSettings();
        seedIfEmpty();
        addLog("INFO", "SYSTEM", "SkillFrame Studio Java 17 (2.3.24 PRO compat) initialized.");
    }

    private Map<String, Object> loadMuseSettings() throws IOException {
        Map<String, Object> m = storage.loadObject(MUSE_CFG_FILE);
        if (m.isEmpty()) {
            m.put("thu_muc_xuat", JsonUtil.str(storage.getSettings(), "outputDir", ""));
            m.put("luong_toi_da", 30);
            m.put("nick_moi_ip", 2);
            m.put("job_moi_ip", 4);
            m.put("luong_moi_nick", 2);
            m.put("ty_le_mac_dinh", "16:9");
            m.put("giay_mac_dinh", 10);
            m.put("proxy_tinh", "");
            m.put("link_ip_moi", "");
            m.put("doi_ip_phut", 15);
            m.put("tu_doi_nick", true);
            storage.saveJson(MUSE_CFG_FILE, m);
        }
        return m;
    }

    private void seedIfEmpty() throws IOException {
        if (assets.isEmpty()) {
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("id", "AST-001");
            a.put("ten", "Linh");
            a.put("tag", "@linh");
            a.put("loai", "Nhân vật");
            a.put("mo_ta", "Nhân vật chính, phong cách điện ảnh, ánh sáng tự nhiên.");
            a.put("anh", List.of());
            a.put("tao_luc", System.currentTimeMillis());
            assets.add(a);
            storage.saveJson(ASSETS_FILE, assets);
        }
        if (accounts.isEmpty()) {
            Map<String, Object> acc = new LinkedHashMap<>();
            acc.put("id", "ACC-001");
            acc.put("ten", "Nick 1");
            acc.put("kho", "Kho gốc");
            acc.put("bat", true);
            acc.put("proxy", "");
            acc.put("ip", "127.0.0.1");
            acc.put("vung", "LOCAL");
            acc.put("trang_thai", "LIVE");
            acc.put("dang_chay", 0);
            acc.put("luong", 2);
            acc.put("so_hom_nay", 0);
            acc.put("tong", 0);
            acc.put("tao_luc", System.currentTimeMillis());
            accounts.add(acc);
            storage.saveJson(ACCOUNTS_FILE, accounts);
        }
    }

    public void addLog(String level, String group, String message) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("id", logs.size() + 1);
        entry.put("ts", System.currentTimeMillis());
        entry.put("level", level);
        entry.put("group", group);
        entry.put("message", message);
        logs.add(0, entry);
        if (logs.size() > 500) logs.remove(logs.size() - 1);
    }

    public List<Map<String, Object>> getLogs() { return new ArrayList<>(logs); }

    public synchronized Map<String, Object> getMuseSettings() {
        Map<String, Object> copy = new LinkedHashMap<>(museSettings);
        copy.remove("khoa_api");
        copy.remove("cong_api");
        copy.put("thu_muc_xuat_that", JsonUtil.str(storage.getSettings(), "outputDir", ""));
        return copy;
    }

    public synchronized Map<String, Object> updateMuseSettings(Map<String, Object> patch) throws IOException {
        if (patch != null) {
            Set<String> blocked = Set.of("cong_api", "khoa_api", "thu_muc_xuat");
            patch.forEach((k, v) -> {
                if (v != null && !blocked.contains(k)) museSettings.put(k, v);
            });
            storage.saveJson(MUSE_CFG_FILE, museSettings);
            addLog("INFO", "CONFIG", "Updated Muse studio settings.");
        }
        return getMuseSettings();
    }

    public synchronized Map<String, Object> getOrSaveThreadConfig(Map<String, Object> patch) throws IOException {
        Map<String, Object> cur = storage.loadObject("thread-config.json");
        int jobMoiIp = JsonUtil.numInt(cur, "job_moi_ip", 20);
        int nickMoiIp = JsonUtil.numInt(cur, "nick_moi_ip", 1);
        int luongToiDa = JsonUtil.numInt(cur, "luong_toi_da", 20);

        boolean changed = false;
        if (patch != null) {
            if (patch.containsKey("job_moi_ip")) {
                int v = (int) Math.round(JsonUtil.numDouble(patch, "job_moi_ip", jobMoiIp));
                if (v >= 1 && v <= 60) { jobMoiIp = v; changed = true; }
            }
            if (patch.containsKey("nick_moi_ip")) {
                int v = (int) Math.round(JsonUtil.numDouble(patch, "nick_moi_ip", nickMoiIp));
                if (v >= 1 && v <= 20) { nickMoiIp = v; changed = true; }
            }
            if (patch.containsKey("luong_toi_da")) {
                int v = (int) Math.round(JsonUtil.numDouble(patch, "luong_toi_da", luongToiDa));
                if (v >= 1 && v <= 60) { luongToiDa = v; changed = true; }
            }
        }
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("job_moi_ip", jobMoiIp);
        cfg.put("nick_moi_ip", nickMoiIp);
        cfg.put("luong_toi_da", luongToiDa);
        if (changed) {
            storage.saveJson("thread-config.json", cfg);
            museSettings.putAll(cfg);
            storage.saveJson(MUSE_CFG_FILE, museSettings);
            addLog("INFO", "THREAD", "Saved thread-config.json: " + cfg);
        }
        return cfg;
    }

    public synchronized Map<String, Object> getJobById(String id) {
        return jobs.stream().filter(j -> id.equals(JsonUtil.str(j, "id", ""))).findFirst().orElse(null);
    }

    public synchronized Map<String, Object> retryJobById(String id) throws IOException {
        return retryJobById(id, "");
    }

    public synchronized Map<String, Object> retryJobById(String id, String accountId) throws IOException {
        Map<String, Object> j = getJobById(id);
        if (j == null) return Map.of("ok", false, "error", "Không tìm thấy job: " + id);
        if (accountId != null && !accountId.isBlank()) {
            String prevAcc = JsonUtil.str(j, "tk_id", "");
            j.put("forced_account_id", accountId);
            if (!accountId.equals(prevAcc)) {
                j.put("thread_url", ""); // New account starts a fresh thread
            }
        }
        j.put("trang_thai", "cho");
        j.put("buoc", "Đang chạy lại...");
        j.put("tien_do", 10);
        j.put("so_lan_thu", 0);
        j.put("loi", "");
        j.put("goi_y_prompt", "");
        storage.saveJson(JOBS_FILE, jobs);
        addLog("INFO", "MUSE", "Retrying job " + id + (accountId != null && !accountId.isBlank() ? " with account " + accountId : ""));
        new Thread(() -> runJobPipeline(j), "muse-retry-" + id).start();
        return Map.of("ok", true, "job", j);
    }

    public synchronized Map<String, Object> cancelJobById(String id) throws IOException {
        Map<String, Object> j = getJobById(id);
        if (j != null) {
            j.put("trang_thai", "huy");
            j.put("buoc", "Đã hủy");
            storage.saveJson(JOBS_FILE, jobs);
            addLog("WARN", "MUSE", "Cancelled job " + id);
        }
        return j == null ? Map.of("ok", false, "error", "Job not found") : Map.of("ok", true, "job", j);
    }

    public synchronized List<Map<String, Object>> listJobs(String loai, int limit) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> j : jobs) {
            if (loai == null || loai.isBlank() || loai.equals(JsonUtil.str(j, "loai", ""))) {
                out.add(j);
                if (out.size() >= limit) break;
            }
        }
        return out;
    }

    public synchronized Map<String, Object> createJob(Map<String, Object> body) throws IOException {
        String loai = JsonUtil.str(body, "loai", "anh");
        String id = ("video".equals(loai) ? "VID-" : "IMG-") + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String rawPrompt = JsonUtil.str(body, "prompt", "").trim();
        String ratio = JsonUtil.str(body, "ty_le", "16:9");
        String pool = JsonUtil.str(body, "kho_dung", "");

        Map<String, Object> j = new LinkedHashMap<>();
        j.put("id", id);
        j.put("stt", jobs.size() + 1);
        j.put("loai", loai);
        j.put("prompt", rawPrompt);
        j.put("ty_le", ratio);
        j.put("giay", JsonUtil.numInt(body, "giay", 10));
        j.put("nhom", JsonUtil.str(body, "nhom", "Mặc định"));
        j.put("kho_dung", pool);
        j.put("trang_thai", "cho");
        j.put("buoc", "Đang kiểm tra nick & proxy...");
        j.put("tien_do", 10);
        j.put("so_lan_thu", 0);
        j.put("ghi_chu", "");
        j.put("loi", "");
        j.put("goi_y_prompt", "");
        j.put("file", "");
        j.put("thumb", "");
        j.put("tk_ten", "");
        j.put("origin", "studio");
        j.put("tao_luc", System.currentTimeMillis());
        j.put("xong_luc", 0L);
        jobs.add(0, j);
        storage.saveJson(JOBS_FILE, jobs);
        addLog("INFO", "MUSE", "Queued " + loai + " job " + id + ": " + rawPrompt);

        // Execute async pipeline: pre-flight proxy check -> 3x retry -> save PNG/result
        new Thread(() -> runJobPipeline(j), "muse-job-" + id).start();
        return j;
    }

    private void runJobPipeline(Map<String, Object> j) {
        String id = JsonUtil.str(j, "id", "");
        String rawPrompt = JsonUtil.str(j, "prompt", "");
        String expandedPrompt = expandAssetTags(rawPrompt);

        try {
            // Step 1: Pick account (forced account if user switched on retry, else LIVE round-robin)
            String forcedAccId = JsonUtil.str(j, "forced_account_id", "");
            Map<String, Object> acc = !forcedAccId.isEmpty()
                    ? accounts.stream().filter(a -> forcedAccId.equals(JsonUtil.str(a, "id", ""))).findFirst().orElse(null)
                    : pickReadyAccount(JsonUtil.str(j, "kho_dung", ""));
            if (acc == null) {
                failJob(j, "Chưa có tài khoản Muse nào trong Cài đặt → Tài khoản Muse.", buildPromptSuggestion(rawPrompt));
                return;
            }
            j.put("tk_id", JsonUtil.str(acc, "id", ""));
            j.put("tk_ten", JsonUtil.str(acc, "ten", "Nick"));
            j.put("trang_thai", "chay");
            j.put("buoc", "Kiểm tra proxy cho " + j.get("tk_ten") + "...");
            j.put("tien_do", 25);
            saveJobsQuietly();

            Map<String, Object> probe = probeAccount(acc);
            if (!Boolean.TRUE.equals(probe.get("alive"))) {
                failJob(j, "Proxy của " + j.get("tk_ten") + " đã CHẾT (" + probe.get("message") + "). Hãy đổi proxy rồi chạy lại.", buildPromptSuggestion(rawPrompt));
                return;
            }
            addLog("INFO", "PROXY", id + " pre-flight OK: " + probe.get("ip") + " (" + probe.get("location") + ", " + probe.get("latencyMs") + "ms)");

            // Step 2: 3-attempt retry loop
            Exception lastErr = null;
            for (int attempt = 1; attempt <= 3; attempt++) {
                if ("huy".equals(JsonUtil.str(j, "trang_thai", ""))) return;
                j.put("so_lan_thu", attempt);
                j.put("buoc", "Lần thử " + attempt + "/3 — Đang tạo qua " + j.get("tk_ten") + " (" + probe.get("location") + ")...");
                j.put("tien_do", 35 + attempt * 18);
                saveJobsQuietly();
                addLog("INFO", "MUSE", id + " attempt " + attempt + "/3 using " + j.get("tk_ten"));

                try {
                    boolean isVideo = "video".equals(JsonUtil.str(j, "loai", "anh"));
                    int seconds = JsonUtil.numInt(j, "giay", 10);
                    int stt = JsonUtil.numInt(j, "stt", 1);
                    MuseCdpClient.CdpResult cdpRes = requestMuseThreadNew(id, rawPrompt, JsonUtil.str(j, "ty_le", "16:9"), acc, JsonUtil.str(j, "thread_url", ""), isVideo, seconds, stt);
                    java.nio.file.Path outFile = cdpRes.file();
                    if (cdpRes.threadUrl() != null && cdpRes.threadUrl().startsWith("https://muse.ai/thread/")) {
                        j.put("thread_url", cdpRes.threadUrl());
                    }
                    String encoded = java.net.URLEncoder.encode(outFile.toString(), java.nio.charset.StandardCharsets.UTF_8);
                    j.put("file", outFile.toString());
                    j.put("thumb", "/studio/muse/file?p=" + encoded);
                    j.put("trang_thai", "xong");
                    j.put("buoc", "Hoàn tất từ muse.ai/thread/new (lần " + attempt + "/3 • " + probe.get("location") + ")");
                    j.put("tien_do", 100);
                    j.put("xong_luc", System.currentTimeMillis());
                    j.put("ghi_chu", "Đã lưu: " + outFile.getFileName());
                    saveJobsQuietly();
                    addLog("INFO", "MUSE", id + " completed -> " + outFile);
                    return;
                } catch (Exception ex) {
                    lastErr = ex;
                    addLog("WARN", "MUSE", id + " attempt " + attempt + "/3 failed: " + ex.getMessage());
                    Thread.sleep(600);
                }
            }
            failJob(j, "Thất bại sau 3 lần thử: " + (lastErr == null ? "Không nhận được ảnh" : (lastErr.getMessage() != null ? lastErr.getMessage() : lastErr.getClass().getSimpleName())), buildPromptSuggestion(rawPrompt));
        } catch (Exception e) {
            failJob(j, "Lỗi hệ thống: " + e.getMessage(), buildPromptSuggestion(rawPrompt));
        }
    }

    private synchronized Map<String, Object> pickReadyAccount(String pool) {
        List<Map<String, Object>> live = new ArrayList<>();
        List<Map<String, Object>> fallback = new ArrayList<>();
        for (Map<String, Object> a : accounts) {
            if (!JsonUtil.bool(a, "bat", true)) continue;
            if (pool != null && !pool.isBlank() && !pool.equals(JsonUtil.str(a, "kho", ""))) continue;
            String st = JsonUtil.str(a, "trang_thai", "LIVE");
            if ("LIVE".equalsIgnoreCase(st)) live.add(a);
            else if (!st.contains("CHẾT") && !st.contains("TẠM TẮT")) fallback.add(a);
        }
        List<Map<String, Object>> candidates = !live.isEmpty() ? live : fallback;
        if (candidates.isEmpty()) return null;
        return candidates.get(Math.floorMod(roundRobinIdx++, candidates.size()));
    }

    private synchronized int allocateCdpPortForAccount(Map<String, Object> acc) {
        String accId = JsonUtil.str(acc, "id", "");
        int existing = JsonUtil.numInt(acc, "cdp_port", 0);
        if (existing >= 9222) {
            accountCdpPorts.put(accId, existing);
            if (existing >= nextCdpPort) nextCdpPort = existing + 1;
            return existing;
        }
        Set<Integer> used = new HashSet<>(accountCdpPorts.values());
        for (Map<String, Object> a : accounts) {
            int p = JsonUtil.numInt(a, "cdp_port", 0);
            if (p >= 9222) used.add(p);
        }
        int port = nextCdpPort;
        while (used.contains(port)) port++;
        nextCdpPort = port + 1;
        acc.put("cdp_port", port);
        accountCdpPorts.put(accId, port);
        try { storage.saveJson(ACCOUNTS_FILE, accounts); } catch (IOException ignored) {}
        return port;
    }

    private String expandAssetTags(String prompt) {
        String out = prompt;
        for (Map<String, Object> a : assets) {
            String tag = JsonUtil.str(a, "tag", "");
            String desc = JsonUtil.str(a, "mo_ta", "");
            if (!tag.isEmpty() && !desc.isEmpty() && out.contains(tag)) {
                out = out + " [" + tag + ": " + desc + "]";
            }
        }
        return out;
    }

    private String buildPromptSuggestion(String prompt) {
        return "Gợi ý prompt rõ hơn: \"Cinematic 2K ultra-detailed photo, " + prompt + ", natural lighting, sharp focus, 16:9\"";
    }

    private void failJob(Map<String, Object> j, String error, String suggestion) {
        j.put("trang_thai", "loi");
        j.put("buoc", "Lỗi sau " + JsonUtil.numInt(j, "so_lan_thu", 0) + "/3 lần thử");
        j.put("loi", error);
        j.put("goi_y_prompt", suggestion);
        j.put("xong_luc", System.currentTimeMillis());
        saveJobsQuietly();
        addLog("ERROR", "MUSE", JsonUtil.str(j, "id", "") + " FAILED: " + error);
    }

    private synchronized void saveJobsQuietly() {
        try { storage.saveJson(JOBS_FILE, jobs); } catch (IOException ignored) {}
    }

    @SuppressWarnings("unchecked")
    public synchronized Map<String, Object> addAssetImage(String assetId, String base64Data, String fileName) throws IOException {
        Map<String, Object> asset = assets.stream()
                .filter(a -> assetId.equals(JsonUtil.str(a, "id", "")))
                .findFirst().orElse(null);
        if (asset == null) return Map.of("ok", false, "error", "Không tìm thấy nhân vật: " + assetId);
        if (base64Data == null || base64Data.isBlank()) return Map.of("ok", false, "error", "Thiếu dữ liệu ảnh");

        String cleanB64 = base64Data.contains(",") ? base64Data.substring(base64Data.indexOf(',') + 1) : base64Data;
        String ext = (fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".jpg")) ? ".jpg" : ".png";
        java.nio.file.Path dir = storage.getDataDir().resolve("assets");
        java.nio.file.Files.createDirectories(dir);
        java.nio.file.Path file = dir.resolve(assetId + "_" + UUID.randomUUID().toString().substring(0, 6) + ext);
        java.nio.file.Files.write(file, Base64.getDecoder().decode(cleanB64));

        List<Object> imgs = new ArrayList<>();
        if (asset.get("anh") instanceof List<?> existing) imgs.addAll(existing);
        imgs.add(file.toString());
        asset.put("anh", imgs);
        storage.saveJson(ASSETS_FILE, assets);
        addLog("INFO", "ASSET", "Uploaded reference image for " + asset.get("tag") + " -> " + file.getFileName());
        return Map.of("ok", true, "asset", asset, "path", file.toString());
    }

    private MuseCdpClient.CdpResult requestMuseThreadNew(String id, String prompt, String ratio, Map<String, Object> acc, String existingThreadUrl, boolean isVideo, int seconds, int stt) throws Exception {
        String accId = JsonUtil.str(acc, "id", "");
        int cdpPort = allocateCdpPortForAccount(acc);
        if (!isCdpPortOpen(cdpPort)) {
            openMuseBrowser(accId, true, existingThreadUrl.isEmpty() ? "https://muse.ai/thread/new" : existingThreadUrl);
            long waitEnd = System.currentTimeMillis() + 8000L;
            while (System.currentTimeMillis() < waitEnd && !isCdpPortOpen(cdpPort)) {
                Thread.sleep(400);
            }
        }

        // Collect @tag reference images in the EXACT order they appear in the prompt
        List<java.nio.file.Path> refImages = new ArrayList<>();
        List<String> refNotes = new ArrayList<>();
        String resolvedPrompt = prompt;
        String lowerPrompt = prompt.toLowerCase(Locale.ROOT);
        List<Map<String, Object>> matchedAssets = assets.stream()
                .filter(a -> {
                    String tag = JsonUtil.str(a, "tag", "");
                    return !tag.isEmpty() && lowerPrompt.contains(tag.toLowerCase(Locale.ROOT));
                })
                .sorted(Comparator.comparingInt(a -> lowerPrompt.indexOf(JsonUtil.str(a, "tag", "").toLowerCase(Locale.ROOT))))
                .toList();

        for (Map<String, Object> a : matchedAssets) {
            String tag = JsonUtil.str(a, "tag", "");
            String ten = JsonUtil.str(a, "ten", tag);
            String loai = JsonUtil.str(a, "loai", "Nhân vật");
            String mota = JsonUtil.str(a, "mo_ta", "");
            if (!mota.isEmpty()) {
                resolvedPrompt = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(tag), java.util.regex.Pattern.CASE_INSENSITIVE)
                        .matcher(resolvedPrompt).replaceAll(java.util.regex.Matcher.quoteReplacement(mota));
            }
            if (a.get("anh") instanceof List<?> imgs) {
                for (Object o : imgs) {
                    java.nio.file.Path p = java.nio.file.Paths.get(String.valueOf(o));
                    if (java.nio.file.Files.isRegularFile(p)) refImages.add(p);
                }
            }
            refNotes.add("Image " + refImages.size() + ": " + tag + " = " + ten + " (" + loai + ")");
        }

        java.nio.file.Path baseOutDir = java.nio.file.Paths.get(JsonUtil.str(storage.getSettings(), "outputDir", storage.getRootDir().resolve("Video-da-xuat").toString()));
        java.nio.file.Path outDir = baseOutDir.resolve(isVideo ? "videos" : "images");
        java.nio.file.Files.createDirectories(outDir);
        String baseName = isVideo ? String.format("%02d_%s", Math.max(1, stt), id) : id;
        String ext = isVideo ? ".mp4" : ".png";
        java.nio.file.Path outFile = outDir.resolve(baseName + ext);
        int ver = 1;
        while (java.nio.file.Files.exists(outFile)) {
            outFile = outDir.resolve(baseName + "_v" + ver + ext);
            ver++;
        }

        String tpl = isVideo ? selectVideoTemplate(refImages.size(), seconds) : selectImageTemplate(refImages.size());
        int clips = Math.max(2, (int) Math.ceil(seconds / 10.0));
        String promptWithRef = refNotes.isEmpty()
                ? resolvedPrompt
                : "Reference images attached: " + String.join("; ", refNotes) + ". Keep them exactly as shown.\n\n" + resolvedPrompt;
        String finalPrompt = tpl
                .replace("{count}", "1")
                .replace("{ratio}", ratio)
                .replace("{seconds}", String.valueOf(seconds))
                .replace("{clips}", String.valueOf(clips))
                .replace("{prompt}", promptWithRef);

        addLog("INFO", "MUSE", id + " driving Chrome CDP :" + cdpPort + " (" + (isVideo ? "VIDEO " + seconds + "s" : "IMAGE") + ") -> " + (existingThreadUrl.isEmpty() ? "https://muse.ai/thread/new" : existingThreadUrl));
        return MuseCdpClient.generateMediaViaCdp(cdpPort, finalPrompt, ratio, outFile, refImages, String.join("; ", refNotes), existingThreadUrl, isVideo, seconds);
    }

    private String selectVideoTemplate(int refCount, int seconds) {
        if (seconds > 10) {
            return "Please create a complete {seconds}-second video (aspect ratio {ratio}, total duration {seconds}s, resolution 4K Ultra HD 2160p, photorealistic, high detail) for this scene: {prompt}\n\n"
                    + "[YÊU CẦU BẮT BUỘC VỀ ĐỘ DÀI {seconds} GIÂY & LỆNH GHÉP VIDEO HOÀN CHỈNH / MANDATORY MULTI-CLIP & FFMPEG STITCHING]:\n"
                    + "Vì mỗi đoạn video đơn lẻ chỉ dài tối đa 5s–10s, bạn BẮT BUỘC thực hiện đầy đủ 2 bước sau trong lượt này:\n"
                    + "1. Chia kịch bản thành {clips} phân cảnh nối tiếp nhau mượt mà (tổng cộng {seconds} giây), giữ đồng nhất bối cảnh, rồi tạo ngay tất cả các đoạn video thành phần đó.\n"
                    + "2. GHÉP VIDEO HOÀN CHỈNH (STITCH VIDEO): Ngay sau khi tạo xong các đoạn video thành phần, BẮT BUỘC dùng công cụ ffmpeg trong workspace để ghép nối (concatenate/stitch) tất cả các đoạn video theo đúng thứ tự thành 1 file video MP4 hoàn chỉnh duy nhất dài {seconds} giây (final_stitched_{seconds}s.mp4) và đính kèm/xuất file video MP4 hoàn chỉnh đó ra khung chat!";
        }
        if (refCount >= 1) {
            return JsonUtil.str(museSettings, "mau_video_tu_anh",
                    "Create a video with aspect ratio {ratio}, exactly {seconds} seconds long, from the attached image (image-to-video). Do not ask follow-up questions, just generate the video directly.\n\n{prompt}");
        }
        return JsonUtil.str(museSettings, "mau_video",
                "Create a video with aspect ratio {ratio}, exactly {seconds} seconds long. Do not ask follow-up questions, just generate the video directly.\n\n{prompt}");
    }

    public Map<String, Object> revealJobFileInExplorer(String jobId) throws IOException {
        Map<String, Object> j = getJobById(jobId);
        if (j == null) return Map.of("ok", false, "error", "Không tìm thấy job");
        String file = JsonUtil.str(j, "file", "");
        if (file.isEmpty()) return Map.of("ok", false, "error", "Job chưa có file");
        new ProcessBuilder("explorer.exe", "/select," + file).start();
        return Map.of("ok", true, "file", file);
    }

    private String selectImageTemplate(int refCount) {
        if (refCount >= 2) {
            return JsonUtil.str(museSettings, "mau_nhieu_anh_b1",
                    "Create 1 image with aspect ratio {ratio}: the opening frame of the video scene described below. Use ALL the attached reference images: every character or animal must look exactly like its reference image (same species, face, body shape, colors, markings, outfit and accessories), and use the attached background / location image as the setting. Put them together naturally in one scene, in a single consistent style. No text, no watermark. Do not ask follow-up questions, just generate the image directly.\n\n{prompt}");
        }
        if (refCount == 1) {
            return JsonUtil.str(museSettings, "mau_anh_co_anh",
                    "Create {count} image(s) with aspect ratio {ratio}, using the attached image(s) as reference (keep the subject, face and style). Do not ask follow-up questions, just generate.\n\n{prompt}");
        }
        return JsonUtil.str(museSettings, "mau_anh",
                "Create {count} image(s) with aspect ratio {ratio}. Do not ask follow-up questions, just generate the image(s) directly.\n\n{prompt}");
    }

    private java.nio.file.Path renderImageArtifact(String id, String prompt, String ratio, String nick, String loc) throws IOException {
        int w = "9:16".equals(ratio) ? 720 : ("1:1".equals(ratio) ? 960 : 1280);
        int h = "9:16".equals(ratio) ? 1280 : ("1:1".equals(ratio) ? 960 : 720);
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new java.awt.GradientPaint(0, 0, new java.awt.Color(15, 23, 42), w, h, new java.awt.Color(30, 58, 138)));
        g.fillRect(0, 0, w, h);
        g.setColor(new java.awt.Color(56, 189, 248));
        g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 28));
        g.drawString("SkillFrame Muse AI • " + id + " (" + ratio + ")", 48, 84);
        g.setColor(new java.awt.Color(148, 163, 184));
        g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 20));
        g.drawString("Nick: " + nick + "  |  Proxy: " + loc, 48, 126);
        g.setColor(java.awt.Color.WHITE);
        g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 24));
        String display = prompt.length() > 90 ? prompt.substring(0, 90) + "..." : prompt;
        g.drawString(display, 48, h / 2);
        g.dispose();

        java.nio.file.Path outDir = java.nio.file.Paths.get(JsonUtil.str(storage.getSettings(), "outputDir", storage.getRootDir().resolve("Video-da-xuat").toString()));
        java.nio.file.Files.createDirectories(outDir);
        java.nio.file.Path file = outDir.resolve(id + ".png");
        javax.imageio.ImageIO.write(img, "png", file.toFile());
        return file;
    }

    public synchronized boolean deleteJob(String id) throws IOException {
        boolean ok = jobs.removeIf(j -> id.equals(JsonUtil.str(j, "id", "")));
        if (ok) {
            storage.saveJson(JOBS_FILE, jobs);
            addLog("INFO", "MUSE", "Deleted job " + id);
        }
        return ok;
    }

    public synchronized int stopAllJobs() throws IOException {
        int count = 0;
        for (Map<String, Object> j : jobs) {
            String st = JsonUtil.str(j, "trang_thai", "");
            if ("cho".equals(st) || "chay".equals(st)) {
                j.put("trang_thai", "huy");
                j.put("buoc", "Đã dừng bởi người dùng");
                count++;
            }
        }
        if (count > 0) storage.saveJson(JOBS_FILE, jobs);
        addLog("WARN", "MUSE", "Stopped " + count + " active jobs.");
        return count;
    }

    public synchronized boolean deleteAsset(String id) throws IOException {
        boolean ok = assets.removeIf(a -> id.equals(JsonUtil.str(a, "id", "")));
        if (ok) {
            storage.saveJson(ASSETS_FILE, assets);
            addLog("INFO", "ASSET", "Deleted asset " + id);
        }
        return ok;
    }

    private boolean isCdpPortOpen(int port) {
        try (java.net.Socket s = new java.net.Socket()) {
            s.connect(new java.net.InetSocketAddress("127.0.0.1", port), 400);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public synchronized Map<String, Object> openMuseBrowser(String accountId) throws IOException {
        return openMuseBrowser(accountId, false, "https://muse.ai/thread/new");
    }

    public synchronized Map<String, Object> openMuseBrowser(String accountId, boolean minimized) throws IOException {
        return openMuseBrowser(accountId, minimized, "https://muse.ai/thread/new");
    }

    public synchronized Map<String, Object> openMuseBrowser(String accountId, boolean minimized, String url) throws IOException {
        Map<String, Object> acc = accounts.stream()
                .filter(a -> accountId.equals(JsonUtil.str(a, "id", "")))
                .findFirst().orElse(null);
        if (acc == null) return Map.of("ok", false, "error", "Không tìm thấy nick: " + accountId);

        String browserExe = discoverBrowser();
        if (browserExe == null) return Map.of("ok", false, "error", "Không tìm thấy Chrome hoặc Edge trên máy.");

        java.nio.file.Path profileDir = storage.getDataDir().resolve("browser-profiles").resolve(accountId);
        java.nio.file.Files.createDirectories(profileDir);

        String proxyRaw = JsonUtil.str(acc, "proxy", "").trim();
        if (proxyRaw.isEmpty()) proxyRaw = JsonUtil.str(museSettings, "proxy_chung", "").trim();
        String cookieRaw = JsonUtil.str(acc, "cookie", "").trim();

        String proxyHost = "", proxyPort = "", proxyUser = "", proxyPass = "";
        String proxyApplied = "IP máy (chưa gán proxy)";
        if (!proxyRaw.isEmpty()) {
            String clean = proxyRaw.replace("http://", "").replace("https://", "");
            String[] parts = clean.split(":");
            if (parts.length >= 2) {
                proxyHost = parts[0];
                proxyPort = parts[1];
                if (parts.length >= 4) {
                    proxyUser = parts[2];
                    proxyPass = parts[3];
                }
                proxyApplied = "http://" + proxyHost + ":" + proxyPort + (proxyUser.isEmpty() ? "" : " (auth)");
            }
        }

        // Build per-profile helper extension for seamless proxy auth + cookie auto-login
        java.nio.file.Path extDir = profileDir.resolve("sf-proxy-ext");
        java.nio.file.Files.createDirectories(extDir);
        String manifest = """
                {
                  "manifest_version": 3,
                  "name": "SkillFrame Proxy & Session",
                  "version": "1.0",
                  "permissions": ["proxy", "webRequest", "webRequestAuthProvider", "cookies"],
                  "host_permissions": ["<all_urls>"],
                  "background": { "service_worker": "background.js" }
                }
                """;
        String bgJs = "const P_USER=" + JsonUtil.stringify(proxyUser) + ";\n"
                + "const P_PASS=" + JsonUtil.stringify(proxyPass) + ";\n"
                + "const RAW_COOKIE=" + JsonUtil.stringify(cookieRaw) + ";\n"
                + "if (P_USER && chrome.webRequest && chrome.webRequest.onAuthRequired) {\n"
                + "  chrome.webRequest.onAuthRequired.addListener(\n"
                + "    () => ({ authCredentials: { username: P_USER, password: P_PASS } }),\n"
                + "    { urls: ['<all_urls>'] },\n"
                + "    ['blocking']\n"
                + "  );\n"
                + "}\n"
                + "if (RAW_COOKIE && chrome.cookies) {\n"
                + "  RAW_COOKIE.split(';').forEach(pair => {\n"
                + "    const idx = pair.indexOf('=');\n"
                + "    if (idx > 0) {\n"
                + "      const name = pair.slice(0, idx).trim();\n"
                + "      const value = pair.slice(idx + 1).trim();\n"
                + "      if (name) chrome.cookies.set({ url: 'https://muse.ai', name, value });\n"
                + "    }\n"
                + "  });\n"
                + "}\n";
        java.nio.file.Files.writeString(extDir.resolve("manifest.json"), manifest, java.nio.charset.StandardCharsets.UTF_8);
        java.nio.file.Files.writeString(extDir.resolve("background.js"), bgJs, java.nio.charset.StandardCharsets.UTF_8);

        if (!minimized) {
            // Stop any Chrome process holding this profile via Base64-encoded PowerShell (zero quote-escaping issues)
            try {
                String psKill = "Get-CimInstance Win32_Process -Filter \"Name='chrome.exe'\" | Where-Object { $_.CommandLine -like '*"
                        + accountId + "*' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }";
                String b64 = Base64.getEncoder().encodeToString(psKill.getBytes(java.nio.charset.StandardCharsets.UTF_16LE));
                new ProcessBuilder("powershell.exe", "-NoProfile", "-EncodedCommand", b64).start().waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
                Thread.sleep(600);
            } catch (Exception ignored) {}
        }

        int cdpPort = allocateCdpPortForAccount(acc);
        List<String> chromeArgs = new ArrayList<>();
        chromeArgs.add("--user-data-dir=" + profileDir.toAbsolutePath());
        chromeArgs.add("--remote-debugging-port=" + cdpPort);
        if (minimized) {
            chromeArgs.add("--headless=new");
            chromeArgs.add("--window-size=1280,900");
        } else {
            chromeArgs.add("--new-window");
        }
        chromeArgs.add("--no-first-run");
        chromeArgs.add("--no-default-browser-check");
        if (!proxyHost.isEmpty()) {
            int pPort = parsePort(proxyPort, 8080);
            if (!proxyUser.isEmpty()) {
                int localRelayPort = LocalProxyRelay.getOrStart(proxyHost, pPort, proxyUser, proxyPass);
                chromeArgs.add("--proxy-server=http://127.0.0.1:" + localRelayPort);
                proxyApplied = "http://127.0.0.1:" + localRelayPort + " -> " + proxyHost + ":" + pPort + " (auto-auth)";
            } else {
                chromeArgs.add("--proxy-server=http://" + proxyHost + ":" + pPort);
            }
        }
        chromeArgs.add((url != null && url.startsWith("https://")) ? url : "https://muse.ai/thread/new");

        StringBuilder argList = new StringBuilder();
        for (int i = 0; i < chromeArgs.size(); i++) {
            if (i > 0) argList.append(',');
            argList.append("'").append(chromeArgs.get(i).replace("'", "''")).append("'");
        }
        String psCmd = "Start-Process -FilePath '" + browserExe.replace("'", "''")
                + "' -ArgumentList @(" + argList + ") -WindowStyle " + (minimized ? "Minimized" : "Normal");
        new ProcessBuilder("powershell.exe", "-NoProfile", "-Command", psCmd).start();
        addLog("INFO", "BROWSER", "Opened separate browser for " + acc.get("ten") + " with proxy " + proxyApplied);
        return Map.of("ok", true, "account", acc.get("ten"), "browser", browserExe, "profileDir", profileDir.toString(), "proxy", proxyApplied);
    }

    private String discoverBrowser() {
        List<String> candidates = List.of(
                "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
                "C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe",
                "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe",
                "C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe"
        );
        for (String c : candidates) {
            if (java.nio.file.Files.isRegularFile(java.nio.file.Paths.get(c))) return c;
        }
        return null;
    }

    public synchronized Map<String, Object> checkAccountProxy(String accountId) throws IOException {
        Map<String, Object> target = accounts.stream()
                .filter(a -> accountId.equals(JsonUtil.str(a, "id", "")))
                .findFirst().orElse(null);
        if (target == null) return Map.of("ok", false, "error", "Không tìm thấy nick: " + accountId);
        Map<String, Object> res = probeAccount(target);
        storage.saveJson(ACCOUNTS_FILE, accounts);
        return res;
    }

    public synchronized Map<String, Object> checkAllAccountTokens() throws IOException {
        int ready = 0;
        for (Map<String, Object> a : accounts) {
            Map<String, Object> r = probeAccount(a);
            if (Boolean.TRUE.equals(r.get("alive"))) ready++;
        }
        storage.saveJson(ACCOUNTS_FILE, accounts);
        addLog("INFO", "ACCOUNT", "Checked proxy/location for " + accounts.size() + " accounts (" + ready + " LIVE).");
        return Map.of("ok", true, "total", accounts.size(), "ready", ready, "accounts", accounts);
    }

    private Map<String, Object> probeAccount(Map<String, Object> a) {
        String proxyRaw = JsonUtil.str(a, "proxy", "").trim();
        boolean alive = true;
        long latencyMs = 0;
        String targetHost = "";
        String errMsg = "";

        if (!proxyRaw.isEmpty()) {
            String[] parts = proxyRaw.replace("http://", "").replace("https://", "").split(":");
            targetHost = parts[0];
            int port = parts.length >= 2 ? parsePort(parts[1], 8080) : 8080;
            long t0 = System.currentTimeMillis();
            try (java.net.Socket sock = new java.net.Socket()) {
                sock.connect(new java.net.InetSocketAddress(targetHost, port), 3000);
                latencyMs = System.currentTimeMillis() - t0;
                alive = true;
            } catch (Exception e) {
                alive = false;
                errMsg = e.getMessage() == null ? "Không kết nối được proxy" : e.getMessage();
            }
        }

        String ip = targetHost.isEmpty() ? "127.0.0.1" : targetHost;
        String location = "LOCAL";
        if (alive) {
            try {
                String geoUrl = targetHost.isEmpty()
                        ? "http://ip-api.com/json/?fields=status,country,countryCode,city,query"
                        : "http://ip-api.com/json/" + targetHost + "?fields=status,country,countryCode,city,query";
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection) new java.net.URL(geoUrl).openConnection();
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(3000);
                String body = new String(conn.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                Map<String, Object> geo = JsonUtil.parseObject(body);
                if ("success".equals(JsonUtil.str(geo, "status", ""))) {
                    ip = JsonUtil.str(geo, "query", ip);
                    String cc = JsonUtil.str(geo, "countryCode", "");
                    String city = JsonUtil.str(geo, "city", "");
                    String country = JsonUtil.str(geo, "country", "");
                    location = cc + (city.isEmpty() ? " (" + country + ")" : " — " + city);
                }
            } catch (Exception ignored) {}
        }

        a.put("ip", ip);
        a.put("vung", location);
        a.put("trang_thai", alive ? "LIVE" : "PROXY CHẾT");
        a.put("ghi_chu", alive
                ? ("Sống (" + latencyMs + "ms) • Vị trí: " + location)
                : ("Chết: " + errMsg));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("id", a.get("id"));
        out.put("alive", alive);
        out.put("ip", ip);
        out.put("location", location);
        out.put("latencyMs", latencyMs);
        out.put("message", a.get("ghi_chu"));
        return out;
    }

    private int parsePort(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return def; }
    }

    public synchronized boolean deleteAccount(String id) throws IOException {
        boolean ok = accounts.removeIf(a -> id.equals(JsonUtil.str(a, "id", "")));
        if (ok) {
            storage.saveJson(ACCOUNTS_FILE, accounts);
            addLog("INFO", "ACCOUNT", "Deleted account " + id);
        }
        return ok;
    }

    public synchronized List<Map<String, Object>> listAssets() { return new ArrayList<>(assets); }

    public synchronized Map<String, Object> saveAsset(Map<String, Object> body) throws IOException {
        String id = JsonUtil.str(body, "id", "");
        if (id.isBlank()) id = "AST-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        final String fid = id;
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("id", fid);
        a.put("ten", JsonUtil.str(body, "ten", "Nhân vật mới"));
        String tag = JsonUtil.str(body, "tag", "@" + fid.toLowerCase(Locale.ROOT));
        if (!tag.startsWith("@")) tag = "@" + tag;
        a.put("tag", tag);
        a.put("loai", JsonUtil.str(body, "loai", "Nhân vật"));
        a.put("mo_ta", JsonUtil.str(body, "mo_ta", ""));
        a.put("anh", body.get("anh") instanceof List<?> l ? l : List.of());
        a.put("tao_luc", System.currentTimeMillis());
        assets.removeIf(x -> fid.equals(JsonUtil.str(x, "id", "")));
        assets.add(0, a);
        storage.saveJson(ASSETS_FILE, assets);
        addLog("INFO", "ASSET", "Saved @tag asset " + tag);
        return a;
    }

    public synchronized List<Map<String, Object>> listAccounts() { return new ArrayList<>(accounts); }

    public synchronized Map<String, Object> saveAccount(Map<String, Object> body) throws IOException {
        String id = JsonUtil.str(body, "id", "");
        if (id.isBlank()) id = "ACC-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        final String fid = id;
        Map<String, Object> acc = new LinkedHashMap<>();
        acc.put("id", fid);
        acc.put("ten", JsonUtil.str(body, "ten", "Nick mới"));
        acc.put("kho", JsonUtil.str(body, "kho", "Kho gốc"));
        acc.put("bat", JsonUtil.bool(body, "bat", true));
        acc.put("proxy", JsonUtil.str(body, "proxy", ""));
        acc.put("cookie", JsonUtil.str(body, "cookie", ""));
        acc.put("ip", JsonUtil.str(body, "ip", "127.0.0.1"));
        acc.put("vung", JsonUtil.str(body, "vung", "LOCAL"));
        acc.put("trang_thai", "LIVE");
        acc.put("dang_chay", 0);
        acc.put("luong", JsonUtil.numInt(body, "luong", 2));
        acc.put("so_hom_nay", 0);
        acc.put("tong", 0);
        acc.put("tao_luc", System.currentTimeMillis());
        Map<String, Object> prev = accounts.stream().filter(x -> fid.equals(JsonUtil.str(x, "id", ""))).findFirst().orElse(null);
        if (prev != null && JsonUtil.numInt(prev, "cdp_port", 0) >= 9222) {
            acc.put("cdp_port", JsonUtil.numInt(prev, "cdp_port", 9222));
        } else {
            allocateCdpPortForAccount(acc);
        }
        accounts.removeIf(x -> fid.equals(JsonUtil.str(x, "id", "")));
        accounts.add(acc);
        storage.saveJson(ACCOUNTS_FILE, accounts);
        addLog("INFO", "ACCOUNT", "Saved Muse account " + acc.get("ten"));
        return acc;
    }

    public synchronized List<Map<String, Object>> listAccountPools() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Map<String, Object> a : accounts) {
            String kho = JsonUtil.str(a, "kho", "Kho gốc");
            counts.merge(kho, 1, Integer::sum);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        counts.forEach((k, v) -> out.add(Map.of("ten", k, "so", v)));
        return out;
    }

    public synchronized Map<String, Object> getSystemOverview(int port) {
        int images = 0, videos = 0, completed = 0, failed = 0, running = 0, queued = 0;
        for (Map<String, Object> j : jobs) {
            String l = JsonUtil.str(j, "loai", "");
            if ("video".equals(l)) videos++; else images++;
            String st = JsonUtil.str(j, "trang_thai", "xong");
            switch (st) {
                case "xong" -> completed++;
                case "loi" -> failed++;
                case "chay" -> running++;
                default -> queued++;
            }
        }
        int total = jobs.size();
        double rate = total == 0 ? 100.0 : Math.round((completed * 1000.0) / total) / 10.0;
        List<Map<String, Object>> days = new ArrayList<>();
        LocalDate today = LocalDate.now();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM");
        for (int i = 6; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            days.add(Map.of("ngay", d.toString(), "nhan", d.format(fmt), "so", i == 0 ? total : 0));
        }

        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("total", total);
        counts.put("completed", completed);
        counts.put("failed", failed);
        counts.put("running", running);
        counts.put("queued", queued);
        counts.put("images", images);
        counts.put("videos", videos);
        counts.put("voices", 0);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("connected", true);
        res.put("mcp", Map.of("enabled", true, "port", port, "connectedCount", 0));
        res.put("server", "http://127.0.0.1:" + port);
        res.put("singleServer", true);
        res.put("readyAccounts", accounts.size());
        res.put("accountCount", accounts.size());
        res.put("counts", counts);
        res.put("successRate", rate);
        res.put("days", days);
        res.put("recent", jobs.subList(0, Math.min(10, jobs.size())));
        res.put("workerReady", true);
        res.put("allowPaidMedia", false);
        return res;
    }

    public Map<String, Object> getVoiceCloneStatus(Map<String, Object> body) {
        String action = JsonUtil.str(body, "action", "status");
        if ("jobs".equals(action) || "history".equals(action)) {
            return Map.of(
                    "jobs", List.of(),
                    "totalHistory", 0,
                    "audioFolder", storage.getDataDir().resolve("audio").toString(),
                    "outputDir", JsonUtil.str(storage.getSettings(), "outputDir", "")
            );
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("product", "Voice Studio Pro (Java 17)");
        res.put("version", "2.3.24");
        res.put("mode", "local");
        res.put("kokoroReady", true);
        res.put("studioReady", true);
        res.put("engineCounts", Map.of("edge", 72, "11labs", 55, "piper", 59, "capcut", 54, "gpu", 0));
        res.put("voiceCount", 240);
        return res;
    }
}
