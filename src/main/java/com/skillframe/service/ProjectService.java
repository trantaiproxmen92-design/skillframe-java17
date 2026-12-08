package com.skillframe.service;

import com.skillframe.model.Models;
import com.skillframe.util.JsonUtil;

import java.io.IOException;
import java.util.*;

public class ProjectService {
    private static final String PROJECTS_FILE = "projects.json";
    private final StorageService storage;
    private final List<Map<String, Object>> projects;

    public ProjectService(StorageService storage) {
        this.storage = storage;
        this.projects = storage.loadList(PROJECTS_FILE);
    }

    public synchronized List<Map<String, Object>> listProjects() {
        return new ArrayList<>(projects);
    }

    public synchronized Map<String, Object> getProject(String id) {
        return projects.stream()
                .filter(p -> id.equals(JsonUtil.str(p, "id", "")))
                .findFirst().orElse(null);
    }

    public synchronized Map<String, Object> createProject(Map<String, Object> payload) throws IOException {
        String id = "PRJ-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String title = JsonUtil.str(payload, "title", "Dự án mới").trim();
        String skillId = JsonUtil.str(payload, "skillId", "whatif-canvas");
        String topic = JsonUtil.str(payload, "topic", "");
        int targetSec = JsonUtil.numInt(payload, "targetDurationSec", 60);

        Map<String, Object> p = Models.newProject(id, title, skillId, topic, targetSec);
        projects.add(0, p);
        storage.saveJson(PROJECTS_FILE, projects);
        return p;
    }

    @SuppressWarnings("unchecked")
    public synchronized Map<String, Object> importStoryboard(String projectId, List<Object> rawScenes) throws IOException {
        Map<String, Object> p = getProject(projectId);
        if (p == null) throw new IllegalArgumentException("Project not found: " + projectId);
        List<Map<String, Object>> scenes = new ArrayList<>();
        int limit = Math.min(rawScenes.size(), Models.MAX_SCENES);
        for (int i = 0; i < limit; i++) {
            Object item = rawScenes.get(i);
            if (item instanceof Map<?, ?> m) {
                Map<String, Object> sm = (Map<String, Object>) m;
                scenes.add(Models.newScene(
                        i + 1,
                        JsonUtil.str(sm, "speaker", "narrator"),
                        JsonUtil.str(sm, "dialogue", ""),
                        JsonUtil.str(sm, "visualPrompt", ""),
                        JsonUtil.numDouble(sm, "durationSec", 5.0),
                        JsonUtil.str(sm, "mediaPath", ""),
                        JsonUtil.str(sm, "audioPath", "")
                ));
            }
        }
        p.put("scenes", scenes);
        p.put("status", "storyboard_ready");
        p.put("updatedAt", System.currentTimeMillis());
        storage.saveJson(PROJECTS_FILE, projects);
        return p;
    }

    @SuppressWarnings("unchecked")
    public synchronized Map<String, Object> updateScene(String projectId, int sceneIndex, Map<String, Object> patch) throws IOException {
        Map<String, Object> p = getProject(projectId);
        if (p == null) throw new IllegalArgumentException("Project not found: " + projectId);
        List<Map<String, Object>> scenes = (List<Map<String, Object>>) p.get("scenes");
        if (scenes == null) {
            scenes = new ArrayList<>();
            p.put("scenes", scenes);
        }
        Map<String, Object> target = null;
        for (Map<String, Object> s : scenes) {
            if (JsonUtil.numInt(s, "index", -1) == sceneIndex) {
                target = s;
                break;
            }
        }
        if (target == null) {
            if (scenes.size() >= Models.MAX_SCENES) throw new IllegalStateException("Max 1200 scenes reached");
            target = Models.newScene(sceneIndex, "narrator", "", "", 5.0, "", "");
            scenes.add(target);
        }
        for (Map.Entry<String, Object> e : patch.entrySet()) {
            if (e.getValue() != null) target.put(e.getKey(), e.getValue());
        }
        p.put("updatedAt", System.currentTimeMillis());
        storage.saveJson(PROJECTS_FILE, projects);
        return p;
    }

    public synchronized Map<String, Object> saveProject(Map<String, Object> p) throws IOException {
        p.put("updatedAt", System.currentTimeMillis());
        String id = JsonUtil.str(p, "id", "");
        projects.removeIf(x -> id.equals(JsonUtil.str(x, "id", "")));
        projects.add(0, p);
        storage.saveJson(PROJECTS_FILE, projects);
        return p;
    }

    public synchronized boolean deleteProject(String id) throws IOException {
        boolean removed = projects.removeIf(p -> id.equals(JsonUtil.str(p, "id", "")));
        if (removed) storage.saveJson(PROJECTS_FILE, projects);
        return removed;
    }
}
