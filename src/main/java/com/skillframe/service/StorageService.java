package com.skillframe.service;

import com.skillframe.model.Models;
import com.skillframe.util.JsonUtil;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

public class StorageService {
    private final Path rootDir;
    private final Path dataDir;
    private final Path defaultOutputDir;
    private Map<String, Object> settings;

    public StorageService(Path rootDir) throws IOException {
        this.rootDir = rootDir.toAbsolutePath().normalize();
        this.dataDir = this.rootDir.resolve("data");
        this.defaultOutputDir = this.rootDir.resolve("Video-da-xuat");
        Files.createDirectories(dataDir);
        Files.createDirectories(defaultOutputDir);
        loadSettings();
    }

    public Path getRootDir() { return rootDir; }
    public Path getDataDir() { return dataDir; }

    public synchronized Map<String, Object> getSettings() {
        return new LinkedHashMap<>(settings);
    }

    public synchronized Map<String, Object> updateSettings(Map<String, Object> patch) throws IOException {
        if (patch != null) {
            for (Map.Entry<String, Object> e : patch.entrySet()) {
                if (e.getValue() != null) {
                    settings.put(e.getKey(), e.getValue());
                }
            }
            saveJson("settings.json", settings);
        }
        return getSettings();
    }

    private void loadSettings() throws IOException {
        Path file = dataDir.resolve("settings.json");
        String ffmpeg = discoverBinary("ffmpeg.exe", "ffmpeg");
        String ffprobe = discoverBinary("ffprobe.exe", "ffprobe");
        Map<String, Object> defaults = Models.defaultSettings(defaultOutputDir.toString(), ffmpeg, ffprobe);
        if (Files.exists(file)) {
            Map<String, Object> loaded = JsonUtil.parseObject(Files.readString(file, StandardCharsets.UTF_8));
            defaults.putAll(loaded);
        }
        this.settings = defaults;
        saveJson("settings.json", this.settings);
    }

    private String discoverBinary(String winName, String unixName) {
        List<Path> candidates = List.of(
                rootDir.resolve("../ung-dung/Bo-chay/ffmpeg").resolve(winName).normalize(),
                rootDir.resolve("../ung-dung/Bo-chay/ffmpeg/bin").resolve(winName).normalize(),
                rootDir.resolve("ffmpeg").resolve(winName).normalize()
        );
        for (Path p : candidates) {
            if (Files.isRegularFile(p)) return p.toString();
        }
        return unixName;
    }

    public synchronized List<Map<String, Object>> loadList(String fileName) {
        Path p = dataDir.resolve(fileName);
        if (!Files.exists(p)) return new ArrayList<>();
        try {
            List<Object> raw = JsonUtil.parseArray(Files.readString(p, StandardCharsets.UTF_8));
            List<Map<String, Object>> out = new ArrayList<>();
            for (Object item : raw) {
                if (item instanceof Map<?, ?> m) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> cast = (Map<String, Object>) m;
                    out.add(cast);
                }
            }
            return out;
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    public synchronized Map<String, Object> loadObject(String fileName) {
        Path p = dataDir.resolve(fileName);
        if (!Files.exists(p)) return new LinkedHashMap<>();
        try {
            return JsonUtil.parseObject(Files.readString(p, StandardCharsets.UTF_8));
        } catch (IOException e) {
            return new LinkedHashMap<>();
        }
    }

    public synchronized void saveJson(String fileName, Object data) throws IOException {
        Path p = dataDir.resolve(fileName);
        Path tmp = dataDir.resolve(fileName + ".tmp");
        Files.writeString(tmp, JsonUtil.stringify(data), StandardCharsets.UTF_8);
        Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    public String getMachineFingerprint() {
        try {
            String raw = System.getProperty("os.name", "") + "|" +
                    System.getProperty("user.name", "") + "|" +
                    InetAddress.getLocalHost().getHostName();
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder("SF-");
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02X", hash[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            return "SF-LOCAL-JAVA17";
        }
    }
}
