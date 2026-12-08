package com.skillframe.model;

import java.util.*;

public final class Models {
    private Models() {}

    public static final int MAX_DURATION_SEC = 120 * 60; // 120 minutes
    public static final int MAX_SCENES = 1200;

    public static Map<String, Object> newSkill(
            String id, String name, String engineType, String language,
            int durationMinSec, int durationMaxSec, boolean silentFilm,
            String content, String sourceFile) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("engineType", engineType);
        m.put("language", language);
        m.put("durationMinSec", durationMinSec);
        m.put("durationMaxSec", durationMaxSec);
        m.put("silentFilm", silentFilm);
        m.put("content", content);
        m.put("sourceFile", sourceFile);
        m.put("updatedAt", System.currentTimeMillis());
        return m;
    }

    public static Map<String, Object> newScene(
            int index, String speaker, String dialogue, String visualPrompt,
            double durationSec, String mediaPath, String audioPath) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("index", index);
        m.put("speaker", speaker == null ? "narrator" : speaker);
        m.put("dialogue", dialogue == null ? "" : dialogue);
        m.put("visualPrompt", visualPrompt == null ? "" : visualPrompt);
        m.put("durationSec", Math.max(0.5, durationSec));
        m.put("mediaPath", mediaPath == null ? "" : mediaPath);
        m.put("audioPath", audioPath == null ? "" : audioPath);
        m.put("subtitleText", dialogue == null ? "" : dialogue);
        m.put("voiceId", "");
        m.put("voiceSpeed", 1.0);
        return m;
    }

    public static Map<String, Object> newProject(
            String id, String title, String skillId, String topic, int targetDurationSec) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("title", title);
        m.put("skillId", skillId);
        m.put("topic", topic);
        m.put("targetDurationSec", Math.min(MAX_DURATION_SEC, Math.max(5, targetDurationSec)));
        m.put("status", "draft");
        m.put("scenes", new ArrayList<Map<String, Object>>());
        m.put("voiceCast", new LinkedHashMap<String, Object>());
        m.put("outputVideoPath", "");
        m.put("outputSrtPath", "");
        m.put("createdAt", System.currentTimeMillis());
        m.put("updatedAt", System.currentTimeMillis());
        return m;
    }

    public static Map<String, Object> defaultSettings(String outputDir, String ffmpegPath, String ffprobePath) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("outputDir", outputDir);
        m.put("ffmpegPath", ffmpegPath);
        m.put("ffprobePath", ffprobePath);
        m.put("aiProvider", "claude");
        m.put("museUrl", "http://127.0.0.1:3847");
        m.put("museToken", "");
        m.put("defaultVoiceId", "cmq4karh90006jw340btv6xj6");
        m.put("defaultVoiceSpeed", 1.0);
        m.put("mcpEnabled", true);
        m.put("mcpToken", UUID.randomUUID().toString().replace("-", ""));
        m.put("allowAiCredit", false);
        m.put("syncServerUrl", "");
        return m;
    }
}
