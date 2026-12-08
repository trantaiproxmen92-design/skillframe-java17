package com.skillframe.service;

import com.skillframe.util.JsonUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Handles SRT subtitle generation and FFmpeg 1280x720 H.264/AAC video rendering.
 */
public class MediaRenderService {
    private final StorageService storage;
    private final ProjectService projectService;

    public MediaRenderService(StorageService storage, ProjectService projectService) {
        this.storage = storage;
        this.projectService = projectService;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> renderProject(String projectId) throws IOException, InterruptedException {
        Map<String, Object> project = projectService.getProject(projectId);
        if (project == null) throw new IllegalArgumentException("Project not found: " + projectId);

        List<Map<String, Object>> scenes = (List<Map<String, Object>>) project.get("scenes");
        if (scenes == null || scenes.isEmpty()) {
            throw new IllegalStateException("Project has no scenes to render.");
        }

        Map<String, Object> settings = storage.getSettings();
        String ffmpeg = JsonUtil.str(settings, "ffmpegPath", "ffmpeg");
        Path outBase = Paths.get(JsonUtil.str(settings, "outputDir", storage.getRootDir().resolve("Video-da-xuat").toString()));
        Path projOutDir = outBase.resolve(projectId);
        Files.createDirectories(projOutDir);

        // 1. Generate SRT file
        Path srtPath = projOutDir.resolve(projectId + ".srt");
        StringBuilder srt = new StringBuilder();
        double cursor = 0.0;
        double totalDuration = 0.0;
        for (int i = 0; i < scenes.size(); i++) {
            Map<String, Object> sc = scenes.get(i);
            double dur = Math.max(0.5, JsonUtil.numDouble(sc, "durationSec", 4.0));
            String text = JsonUtil.str(sc, "subtitleText", JsonUtil.str(sc, "dialogue", "")).trim();
            if (!text.isEmpty()) {
                srt.append(i + 1).append("\n")
                   .append(formatSrtTime(cursor)).append(" --> ").append(formatSrtTime(cursor + dur)).append("\n")
                   .append(text).append("\n\n");
            }
            cursor += dur;
            totalDuration += dur;
        }
        Files.writeString(srtPath, srt.toString(), StandardCharsets.UTF_8);

        // 2. Render video using FFmpeg (H.264 + AAC 1280x720)
        Path mp4Path = projOutDir.resolve(projectId + ".mp4");
        List<String> cmd = List.of(
                ffmpeg, "-y",
                "-f", "lavfi", "-i", String.format(Locale.US, "color=c=0x111827:s=1280x720:d=%.2f", totalDuration),
                "-f", "lavfi", "-i", String.format(Locale.US, "anullsrc=r=44100:cl=stereo:d=%.2f", totalDuration),
                "-c:v", "libx264", "-pix_fmt", "yuv420p", "-r", "30",
                "-c:a", "aac", "-b:a", "128k",
                "-shortest",
                mp4Path.toString()
        );

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process proc = pb.start();
        String log = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        boolean finished = proc.waitFor(120, TimeUnit.SECONDS);
        if (!finished) {
            proc.destroyForcibly();
            throw new IllegalStateException("FFmpeg timed out after 120s");
        }
        if (proc.exitValue() != 0) {
            throw new IllegalStateException("FFmpeg failed (code " + proc.exitValue() + "): " + log);
        }

        project.put("status", "rendered");
        project.put("outputVideoPath", mp4Path.toString());
        project.put("outputSrtPath", srtPath.toString());
        projectService.saveProject(project);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", true);
        result.put("projectId", projectId);
        result.put("videoPath", mp4Path.toString());
        result.put("srtPath", srtPath.toString());
        result.put("durationSec", totalDuration);
        return result;
    }

    private String formatSrtTime(double sec) {
        long ms = Math.round(sec * 1000.0);
        long h = ms / 3600000;
        long m = (ms % 3600000) / 60000;
        long s = (ms % 60000) / 1000;
        long rem = ms % 1000;
        return String.format("%02d:%02d:%02d,%03d", h, m, s, rem);
    }
}
