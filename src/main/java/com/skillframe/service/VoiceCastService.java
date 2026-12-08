package com.skillframe.service;

import com.skillframe.util.JsonUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * Manages VoiceTube character casting per skill, language/tone conflict validation,
 * and idempotent voice job tracking (prevents duplicate credit spend).
 */
public class VoiceCastService {
    private static final String CAST_FILE = "voice-cast.json";
    private static final String JOBS_FILE = "voice-jobs.json";

    private final StorageService storage;
    private final Map<String, Object> skillCasts;
    private final List<Map<String, Object>> jobs;

    public VoiceCastService(StorageService storage) {
        this.storage = storage;
        this.skillCasts = storage.loadObject(CAST_FILE);
        this.jobs = storage.loadList(JOBS_FILE);
    }

    @SuppressWarnings("unchecked")
    public synchronized Map<String, Object> getCastForSkill(String skillId) {
        Object o = skillCasts.get(skillId);
        if (o instanceof Map<?, ?> m) return new LinkedHashMap<>((Map<String, Object>) m);
        return new LinkedHashMap<>();
    }

    public synchronized Map<String, Object> saveCastForSkill(String skillId, Map<String, Object> castMap) throws IOException {
        skillCasts.put(skillId, castMap);
        storage.saveJson(CAST_FILE, skillCasts);
        return getCastForSkill(skillId);
    }

    /**
     * Checks language/tone conflicts before dispatching VoiceTube jobs.
     */
    public Map<String, Object> validateVoice(String expectedLang, String voiceLang, String expectedTone, String voiceTone) {
        List<String> errors = new ArrayList<>();
        if (expectedLang != null && voiceLang != null && !expectedLang.isBlank() && !voiceLang.isBlank()) {
            String ePrefix = expectedLang.toLowerCase(Locale.ROOT).split("-")[0];
            String vPrefix = voiceLang.toLowerCase(Locale.ROOT).split("-")[0];
            if (!ePrefix.equals(vPrefix)) {
                errors.add("Mâu thuẫn ngôn ngữ: skill yêu cầu " + expectedLang + " nhưng giọng là " + voiceLang);
            }
        }
        if (expectedTone != null && voiceTone != null) {
            String et = expectedTone.toLowerCase(Locale.ROOT);
            String vt = voiceTone.toLowerCase(Locale.ROOT);
            if ((et.contains("buồn") || et.contains("sad")) && (vt.contains("vui") || vt.contains("cheerful"))) {
                errors.add("Mâu thuẫn sắc thái: kịch bản yêu cầu buồn nhưng giọng là vui");
            }
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("valid", errors.isEmpty());
        res.put("errors", errors);
        return res;
    }

    public synchronized Map<String, Object> enqueueVoiceJob(
            String projectId, int sceneIndex, String text, String voiceId, double speed) throws IOException {
        String key = hashKey(projectId + "|" + sceneIndex + "|" + text + "|" + voiceId + "|" + speed);
        for (Map<String, Object> j : jobs) {
            if (key.equals(JsonUtil.str(j, "idempotencyKey", ""))) {
                return j; // Reuse existing job to avoid double credit spend
            }
        }
        Map<String, Object> job = new LinkedHashMap<>();
        job.put("jobId", "VJ-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        job.put("idempotencyKey", key);
        job.put("projectId", projectId);
        job.put("sceneIndex", sceneIndex);
        job.put("text", text);
        job.put("voiceId", voiceId);
        job.put("speed", speed);
        job.put("status", "queued");
        job.put("audioPath", "");
        job.put("createdAt", System.currentTimeMillis());
        jobs.add(0, job);
        storage.saveJson(JOBS_FILE, jobs);
        return job;
    }

    public synchronized List<Map<String, Object>> listJobs(String projectId) {
        if (projectId == null || projectId.isBlank()) return new ArrayList<>(jobs);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> j : jobs) {
            if (projectId.equals(JsonUtil.str(j, "projectId", ""))) out.add(j);
        }
        return out;
    }

    private String hashKey(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] b = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) sb.append(String.format("%02x", b[i]));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
