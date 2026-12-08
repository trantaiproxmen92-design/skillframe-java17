package com.skillframe.service;

import com.skillframe.model.Models;
import com.skillframe.util.JsonUtil;

import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class SkillService {
    private static final String SKILLS_FILE = "skills.json";
    private static final Pattern VI_DURATION = Pattern.compile("(?i)th[ơờ]i\\s*l[ưu][ơợ]ng\\s*[:=]\\s*(\\d+)\\s*[–\\-]\\s*(\\d+)\\s*ph[uú]t");
    private static final Pattern EN_DURATION = Pattern.compile("(?i)duration_minutes\\s*[:=]\\s*(\\d+)\\s*[–\\-]\\s*(\\d+)");

    private final StorageService storage;
    private final List<Map<String, Object>> skills;

    public SkillService(StorageService storage) throws IOException {
        this.storage = storage;
        this.skills = storage.loadList(SKILLS_FILE);
        if (this.skills.isEmpty()) {
            seedDefaults();
        }
    }

    private void seedDefaults() throws IOException {
        skills.add(Models.newSkill("whatif-canvas", "What If Canvas Điện Ảnh", "whatif_canvas", "vi-VN", 360, 540, false,
                "Thời lượng: 6-9 phút\nPhong cách: Điện ảnh What-If, chia cảnh rõ ràng, có lời thoại narrator.", "builtin"));
        skills.add(Models.newSkill("ban-do-su-viet", "Bản Đồ Sử Việt", "vietnam_map", "vi-VN", 480, 720, false,
                "Thời lượng: 8-12 phút\nPhong cách: Bản đồ lịch sử Việt Nam, mũi tên chiến dịch, tư liệu thật.", "builtin"));
        skills.add(Models.newSkill("chibi-lich-su", "Chibi Lịch Sử", "chibi_history", "vi-VN", 300, 480, false,
                "Thời lượng: 5-8 phút\nPhong cách: Nhân vật Chibi nhép miệng theo speaker/people[].name.", "builtin"));
        skills.add(Models.newSkill("self-improvement-silent", "Self-Improvement Không Lời", "silent_motion", "vi-VN", 60, 180, true,
                "Thời lượng: 1-3 phút\nPhong cách: Phim không lời, chỉ nhạc nền và chữ hiển thị.", "builtin"));
        skills.add(Models.newSkill("doodle-nhat", "Teisetsu / Doodle Nhật", "doodle_jp", "ja-JP", 360, 600, false,
                "duration_minutes: 6-10\nPhong cách: Doodle Nhật, phụ đề hiển thị tách riêng lời đọc phiên âm.", "builtin"));
        skills.add(Models.newSkill("sa-ban-3d", "Sa Bàn Địa Hình Three.js", "threejs_terrain", "vi-VN", 300, 600, false,
                "Thời lượng: 5-10 phút\nPhong cách: Sa bàn 3D địa hình có tọa độ thật.", "builtin"));
        storage.saveJson(SKILLS_FILE, skills);
    }

    public synchronized List<Map<String, Object>> listSkills() {
        return new ArrayList<>(skills);
    }

    public synchronized Map<String, Object> getSkill(String id) {
        return skills.stream()
                .filter(s -> id.equals(JsonUtil.str(s, "id", "")))
                .findFirst().orElse(null);
    }

    public synchronized Map<String, Object> saveSkill(Map<String, Object> payload) throws IOException {
        String rawId = JsonUtil.str(payload, "id", "").trim();
        final String id = rawId.isEmpty() ? "skill-" + UUID.randomUUID().toString().substring(0, 8) : rawId;
        String name = JsonUtil.str(payload, "name", "Skill mới").trim();
        String content = JsonUtil.str(payload, "content", "");
        String engineType = JsonUtil.str(payload, "engineType", "whatif_canvas");
        String language = JsonUtil.str(payload, "language", "vi-VN");
        boolean silentFilm = JsonUtil.bool(payload, "silentFilm", false);
        String sourceFile = JsonUtil.str(payload, "sourceFile", "manual");

        int[] parsed = parseDurationBounds(content);
        int minSec = JsonUtil.numInt(payload, "durationMinSec", parsed[0]);
        int maxSec = JsonUtil.numInt(payload, "durationMaxSec", parsed[1]);

        Map<String, Object> skill = Models.newSkill(id, name, engineType, language, minSec, maxSec, silentFilm, content, sourceFile);
        skills.removeIf(s -> id.equals(JsonUtil.str(s, "id", "")));
        skills.add(skill);
        storage.saveJson(SKILLS_FILE, skills);
        return skill;
    }

    public synchronized boolean deleteSkill(String id) throws IOException {
        boolean removed = skills.removeIf(s -> id.equals(JsonUtil.str(s, "id", "")));
        if (removed) storage.saveJson(SKILLS_FILE, skills);
        return removed;
    }

    public int[] parseDurationBounds(String text) {
        if (text == null) return new int[]{0, 0};
        Matcher m1 = VI_DURATION.matcher(text);
        if (m1.find()) {
            return new int[]{Integer.parseInt(m1.group(1)) * 60, Integer.parseInt(m1.group(2)) * 60};
        }
        Matcher m2 = EN_DURATION.matcher(text);
        if (m2.find()) {
            return new int[]{Integer.parseInt(m2.group(1)) * 60, Integer.parseInt(m2.group(2)) * 60};
        }
        return new int[]{0, 0};
    }
}
