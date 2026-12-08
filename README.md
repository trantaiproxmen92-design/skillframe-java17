# SkillFrame Studio — Java 17 Web (`Xưởng Video AI 2.3.24 PRO Compat`)

Ứng dụng web thuần **Java 17** (zero external Maven dependencies, sử dụng `com.sun.net.httpserver.HttpServer`, `java.net.http.WebSocket` CDP và `FFmpeg`) mô phỏng đầy đủ kiến trúc và chức năng của **SkillFrame Studio / Xưởng Video AI 2.3.24 PRO**.

## Tính năng chính

- **Tạo ảnh AI & Video từ Prompt (Chrome DevTools Protocol):**
  - Điều khiển trình duyệt Chrome chạy ẩn (`--headless=new`) theo từng nick Muse độc lập (mỗi nick có thư mục profile `data/browser-profiles/<id>/` và cổng CDP cố định `9222+`).
  - **Local Proxy Relay (`LocalProxyRelay.java`):** tự động gắn `Proxy-Authorization: Basic` cho proxy có `user:pass` qua cổng trung gian cố định `18000..18999`, không hiện popup hỏi mật khẩu trên Chrome.
  - **Kho nhân vật `@tag`:** upload ảnh tham chiếu, tự động sắp xếp theo thứ tự xuất hiện trong prompt, đính kèm ảnh qua CDP `DOM.setFileInputFiles`, và chọn mẫu prompt (`mau_anh`, `mau_anh_co_anh`, `mau_nhieu_anh_b1`).
  - **Tạo Video đa phân cảnh (>10s):** tự động sinh prompt chia cảnh + ghép `FFmpeg` (`final_stitched_{seconds}s.mp4`), tự thúc đẩy lại trong cùng đoạn chat khi gặp phản hồi giới hạn khu vực, tự động đánh số thứ tự đầu file (`01_VID-xxx.mp4`, `02_VID-xxx.mp4`), và cho phép **đổi nick & thử lại** ngay trên từng thẻ video.
  - **Chia tải song song (round-robin):** tự động phân phối nhiều dòng prompt cho các nick đang `LIVE`, lưu `thread_url` để mở lại đúng đoạn chat (`🌐`) hoặc chạy lại (`↻`).
- **Tài khoản Muse & Cài đặt (9 sub-tab):**
  - Thêm/sửa/xóa nick inline, kiểm tra proxy sống/chết (TCP socket + latency) và tra vị trí địa lý IP (`ip-api.com`).
  - Cấu hình AI viết kịch bản, Phòng thu 5 Engine, Chia IP thông minh (`proxy-dot`), Nội dung mặc định, Lưu trữ & FFmpeg, Trợ lý nổi Miu, Kết nối MCP, Tông màu & Cỡ chữ.
- **Bàn dựng & Xuất FFmpeg:** quản lý Skill, Storyboard (tối đa 1.200 cảnh / 120 phút), xuất `.mp4` (H.264/AAC 1280×720) + phụ đề `.srt`.
- **Điều hành hệ thống:** Tiến độ trực tiếp (xem trước ảnh/video), Tổng quan hệ thống (KPI + biểu đồ 7 ngày), Nhật ký kỹ thuật (lọc theo mức độ/nhóm, xuất `.txt`).
- **Tích hợp MCP & Extension:** hỗ trợ `POST /mcp` (JSON-RPC 2.0 với 9 lệnh `skillframe_*`) và `/api/browser-extension/{pair,poll,hold,report}`.

## Yêu cầu hệ thống

- **Windows 10/11 x64**
- **JDK 17** (`C:\Program Files\Java\jdk-17\bin`)
- **Google Chrome** hoặc **Microsoft Edge**
- **FFmpeg** (tùy chọn, cho chức năng xuất video từ bàn dựng)

## Cài đặt & Chạy nhanh

```cmd
cd /d D:\Project\skillframe-java17
start.bat
```

Hoặc bằng PowerShell:

```powershell
cd D:\Project\skillframe-java17
.\build-and-run.ps1
```

Mở trình duyệt tại: **http://127.0.0.1:4173**

## Cấu trúc thư mục

```text
skillframe-java17/
├── pom.xml
├── build-and-run.ps1
├── start.bat
├── src/main/java/com/skillframe/
│   ├── SkillFrameApp.java          # HTTP Server & toàn bộ REST / MCP / Extension API
│   ├── model/Models.java           # Domain models
│   ├── util/JsonUtil.java          # Zero-dependency JSON parser/serializer
│   └── service/
│       ├── StorageService.java     # Lưu trữ JSON atomic & Machine ID
│       ├── SkillService.java       # Quản lý Skill & parse thời lượng
│       ├── ProjectService.java     # Quản lý dự án & Storyboard
│       ├── VoiceCastService.java   # Dàn giọng & kiểm tra mâu thuẫn ngôn ngữ/sắc thái
│       ├── MediaRenderService.java # Xuất MP4 H.264/AAC & SRT qua FFmpeg
│       ├── BridgeAndMcpService.java# Cầu nối Extension & 9 lệnh MCP JSON-RPC 2.0
│       ├── MuseStudioService.java  # Quản lý Job ảnh/video, Kho @tag, Nick Muse, Proxy
│       ├── MuseCdpClient.java      # Chrome DevTools Protocol (WebSocket) tự động hóa Muse
│       └── LocalProxyRelay.java    # Proxy relay nội bộ tự động xác thực user:pass
└── src/main/resources/static/
    ├── index.html
    ├── style.css
    └── app.js
```
