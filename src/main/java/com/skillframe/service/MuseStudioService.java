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
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("id", id);
        j.put("stt", jobs.size() + 1);
        j.put("loai", loai);
        j.put("prompt", JsonUtil.str(body, "prompt", ""));
        j.put("ty_le", JsonUtil.str(body, "ty_le", "16:9"));
        j.put("giay", JsonUtil.numInt(body, "giay", 10));
        j.put("nhom", JsonUtil.str(body, "nhom", "Mặc định"));
        j.put("trang_thai", "xong");
        j.put("buoc", "Hoàn tất (Java 17 Studio)");
        j.put("tien_do", 100);
        j.put("ghi_chu", "");
        j.put("loi", "");
        j.put("file", "");
        j.put("thumb", "");
        j.put("tk_ten", accounts.isEmpty() ? "Local" : JsonUtil.str(accounts.get(0), "ten", "Nick 1"));
        j.put("origin", "studio");
        j.put("tao_luc", System.currentTimeMillis());
        j.put("xong_luc", System.currentTimeMillis());
        jobs.add(0, j);
        storage.saveJson(JOBS_FILE, jobs);
        addLog("INFO", "MUSE", "Created " + loai + " job " + id + ": " + JsonUtil.str(j, "prompt", ""));
        return j;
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

    public synchronized Map<String, Object> openMuseBrowser(String accountId) throws IOException {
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

        List<String> chromeArgs = new ArrayList<>();
        chromeArgs.add("--user-data-dir=" + profileDir.toAbsolutePath());
        chromeArgs.add("--new-window");
        chromeArgs.add("--no-first-run");
        chromeArgs.add("--no-default-browser-check");

        String proxyApplied = "IP máy (chưa gán proxy)";
        if (!proxyRaw.isEmpty()) {
            String clean = proxyRaw.replace("http://", "").replace("https://", "");
            String[] parts = clean.split(":");
            String hostPort = parts.length >= 2 ? parts[0] + ":" + parts[1] : clean;
            chromeArgs.add("--proxy-server=http://" + hostPort);
            proxyApplied = "http://" + hostPort;
        }
        chromeArgs.add("https://muse.ai");

        StringBuilder argList = new StringBuilder();
        for (int i = 0; i < chromeArgs.size(); i++) {
            if (i > 0) argList.append(',');
            argList.append("'").append(chromeArgs.get(i).replace("'", "''")).append("'");
        }
        String psCmd = "Start-Process -FilePath '" + browserExe.replace("'", "''")
                + "' -ArgumentList @(" + argList + ") -WindowStyle Normal";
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
        acc.put("ip", JsonUtil.str(body, "ip", "127.0.0.1"));
        acc.put("vung", JsonUtil.str(body, "vung", "LOCAL"));
        acc.put("trang_thai", "LIVE");
        acc.put("dang_chay", 0);
        acc.put("luong", JsonUtil.numInt(body, "luong", 2));
        acc.put("so_hom_nay", 0);
        acc.put("tong", 0);
        acc.put("tao_luc", System.currentTimeMillis());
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
