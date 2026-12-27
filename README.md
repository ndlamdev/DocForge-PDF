# DocForge PDF

Bộ công cụ xử lý tài liệu PDF toàn diện cho Android, xây dựng bằng **Kotlin** và **Jetpack Compose**, hoạt động **100% ngoại tuyến (offline)**. Mọi thao tác quét, đọc, chỉnh sửa, chuyển đổi, tách, gộp và sắp xếp trang đều xử lý cục bộ trên thiết bị (`applicationId: website.lamnd.docforgepdf`).

## Tính năng chính

Ứng dụng gồm 8 màn hình chính được điều hướng từ `NavRoutes`:

- **Quét tài liệu thông minh (Scanner)**
  - Quét trực tiếp bằng **CameraX** kết hợp bộ nhận diện khung tài liệu lai (`HybridRectangleDetector`): mô hình ONNX `lcnet100_h_e_bifpn_256_fp32.onnx` chạy trên ONNX Runtime và tự động dự phòng sang OpenCV (`EnhancedOpenCvDetector`).
  - Tự động chụp khi khung giấy ổn định (`AutoCaptureTracker`).
  - Cắt chỉnh 4 góc phối cảnh kèm kính lúp (`QuadCropView`, `PerspectiveTransformHelper`).
  - Bộ lọc ảnh tài liệu OpenCV (`AUTO_SCAN`, `MAGIC_COLOR`, `BW_DOCUMENT`, `GRAYSCALE`, `BRIGHTEN`, `ORIGINAL`) cùng thanh chỉnh độ sáng/tương phản và xuất PDF nhiều trang (`ImageToPdfEngine`).

- **Đọc PDF hiệu năng cao (Reader)**
  - Nạp và render trang theo yêu cầu với bộ nhớ đệm LRU (`PdfDocumentSession`) giúp mở mượt các tệp PDF dung lượng lớn.
  - Phóng to/thu nhỏ kèm render ô ảnh sắc nét (`ReaderZoomableViewport`, `CrispZoomTileOverlay`).
  - Hỗ trợ 3 chế độ đọc (cuộn dọc, lật ngang, điều hướng nút), xoay trang, nhảy nhanh tới trang chỉ định và thanh HUD tự động ẩn/hiện.
  - Đăng ký `intent-filter` `ACTION_VIEW` (`application/pdf`) để mở trực tiếp tệp PDF từ ứng dụng khác.

- **Chỉnh sửa & Ký số PDF (Editor)**
  - Hệ thống chú thích tọa độ chuẩn hóa (`PdfAnnotation`): bút vẽ tự do, bút dạ quang, 9 loại hình khối, chèn chữ tùy chỉnh căn lề/kiểu chữ, che thông tin nhạy cảm (`Redaction`), vẽ & lưu chữ ký tái sử dụng (`SignatureStore`), đóng dấu mẫu/tùy chỉnh (`APPROVED`, `CONFIDENTIAL`, `DRAFT`, `URGENT`, `SIGNED`, `CUSTOM`), chèn ảnh.
  - Tẩy từng phần (`PARTIAL`) hoặc theo đối tượng (`OBJECT`), hoàn tác/làm lại (`Undo`/`Redo`) theo từng trang (`EditorHistoryManager`).
  - Hỗ trợ 2 chế độ xuất: `VECTOR_OVERLAY` (giữ lớp vector) và `FLATTENED_SECURE` (làm phẳng bảo mật).

- **Chuyển đổi đa định dạng sang PDF (Converter)**
  - `UniversalToPdfConverter` hỗ trợ: Hình ảnh, Văn bản thuần (TXT), Markdown, CSV, HTML, Word (`DOCX`), Excel (`XLSX`), PowerPoint (`PPTX`).
  - Kiểm tra định dạng trước khi chuyển đổi (`FileFormatInspector`), tùy chỉnh khổ giấy/hướng/lề/chất lượng ảnh, nhúng bộ font `NotoSans` hỗ trợ đầy đủ tiếng Việt.
  - Hậu kiểm trang đầu ra (`PdfOutputVerifier`) và hiển thị báo cáo mức độ tương thích/cảnh báo chi tiết.

- **Tách PDF (Split)**
  - Tách theo điểm cắt tùy chọn hoặc chế độ nhanh (mỗi trang, mỗi 2 trang, chia đôi) thông qua `PdfSplitMergeEngine`.

- **Gộp PDF (Merge)**
  - Chọn nhiều tệp PDF, chuyển đổi chế độ xem lưới/danh sách, sắp xếp theo tên/ngày/dung lượng, xem thông tin chi tiết tệp và gộp thành một tệp duy nhất.

- **Sắp xếp trang (Organizer)**
  - Đảo thứ tự, xoay, nhân bản hoặc xóa từng trang PDF thông qua `PdfOrganizerEngine`.

- **Tiện ích & Chia sẻ**
  - Lưu lịch sử tệp gần đây bằng **Room** (`DocForgeDatabase`).
  - Chuyển đổi giao diện Sáng / Tối / Theo hệ thống (`ThemeState`).
  - Chia sẻ nhanh tệp PDF hoặc nén ZIP thư mục kết quả qua `FileProvider` (`ProjectShareEngine`).

## Kiến trúc & Cấu trúc dự án

Dự án theo mô hình **MVVM**, tách bạch rõ giữa tầng xử lý nghiệp vụ (`core/`) và giao diện Jetpack Compose (`ui/`). Các màn hình đọc, chỉnh sửa, tách và sắp xếp dùng chung `PdfDocumentSession` và `LazyPdfPageImage` cho pipeline tải và render PDF dung lượng lớn.

```text
app/src/
├── main/
│   ├── assets/
│   │   ├── fonts/                   # Bộ font NotoSans (Regular/Bold/Italic/BoldItalic) hỗ trợ tiếng Việt
│   │   └── models/                  # Mô hình ONNX (lcnet100_h_e_bifpn_256_fp32.onnx)
│   └── java/website/lamnd/docforgepdf/
│       ├── MainActivity.kt          # Entry point, xử lý intent mở PDF ngoài & quyền lưu trữ
│       ├── core/
│       │   ├── data/local/
│       │   │   ├── db/              # Room database (DocForgeDatabase, RecentFileDao, RecentFileEntity)
│       │   │   └── saf/             # SafUriManager (giải quyết URI an toàn từ Storage Access Framework)
│       │   ├── detector/            # Nhận diện khung tài liệu lai (ONNX + OpenCV fallback)
│       │   ├── image/               # Biến đổi phối cảnh & bộ lọc tài liệu (OpenCV + ColorMatrix fallback)
│       │   ├── pdf/
│       │   │   ├── converter/       # UniversalToPdfConverter, OoxmlParsers, TextDocumentParsers, Renderer
│       │   │   ├── editor/          # Mô hình chú thích, SharedCanvasRenderer, SignatureStore, Exporter
│       │   │   ├── ImageToPdfEngine.kt
│       │   │   ├── PdfDocumentSession.kt
│       │   │   ├── PdfOrganizerEngine.kt
│       │   │   └── PdfSplitMergeEngine.kt
│       │   ├── share/               # ProjectShareEngine (chia sẻ PDF / nén ZIP qua FileProvider)
│       │   └── ui/
│       │       ├── navigation/      # NavRoutes, NavigationScaffold, RightDrawerMenu
│       │       └── theme/           # Color, Type, FeatureTheme, Theme (Light/Dark/System)
│       ├── ui/
│       │   ├── common/              # Button, Dialog, EmptyState, LazyPdfPageImage dùng chung
│       │   ├── converter/           # Màn hình chuyển đổi tài liệu sang PDF
│       │   ├── editor/              # Trình chỉnh sửa, thanh công cụ & ký số PDF
│       │   ├── help/                # Hộp thoại hướng dẫn, đặt tên tệp, giới thiệu
│       │   ├── home/                # Màn hình chính
│       │   ├── merge/               # Gộp PDF
│       │   ├── organizer/           # Sắp xếp trang PDF
│       │   ├── reader/              # Trình đọc PDF (zoom tile, overlay, viewport math)
│       │   ├── scanner/             # CameraX, khung cắt phối cảnh, chỉnh sửa ảnh quét
│       │   ├── share/               # ProjectShareViewModel & dialog tiến trình nén/chia sẻ
│       │   └── split/               # Tách PDF
│       └── utils/helper/            # FileHelper (thư mục đầu ra & cache chia sẻ)
└── test/java/website/lamnd/docforgepdf/
    ├── core/detector/               # Unit tests cho HeatmapDecoder, HybridRectangleDetector, QuadGeometry
    ├── core/image/                  # Unit tests cho ImageFilterHelper
    ├── core/pdf/                    # Unit tests cho PdfDocumentSession, converter, editor
    └── ui/                          # Unit tests cho ReaderViewportMath, AutoCaptureTracker
```

## Công nghệ sử dụng

| Nhóm | Công nghệ / Thư viện | Phiên bản |
|---|---|---|
| Ngôn ngữ & Build | Kotlin / AGP / Gradle / JVM Target | `2.5.0` / `9.5.3` / `9.9.4` / `17` |
| Android SDK | `minSdk` / `compileSdk` | `29` (Android 10+) / `37` |
| UI & Navigation | Jetpack Compose BOM / Material 3 / Navigation Compose / Navigation 3 / Coil | `2026.09.00` / `1.5.0` / `2.10.2` / `1.2.2` / `2.7.0` |
| Xử lý PDF & Tài liệu | `pdfbox-android` / Apache POI OOXML | `2.0.27.0` / `6.0.1` |
| Camera & Thị giác máy tính | CameraX / ONNX Runtime Android / OpenCV | `1.7.0` / `1.32.0` / `5.1.0` |
| Lưu trữ & Bất đồng bộ | Room (KSP) / DataStore Preferences / Kotlin Coroutines | `2.8.5` / `1.3.0` / `1.11.0` |

## Yêu cầu môi trường & Hướng dẫn Build

### Yêu cầu

- **Android Studio** hỗ trợ AGP `9.5.3`
- **JDK 17**
- **Android SDK Platform 37**

### Build & chạy Debug

```bash
./gradlew assembleDebug
./gradlew installDebug
```

### Chạy Unit Tests

```bash
./gradlew testDebugUnitTest
```

Bộ unit test bao phủ các module chính: `core/detector`, `core/image`, `core/pdf`, `core/pdf/converter`, `core/pdf/editor`, `ui/reader` và `ui/scanner/camera`.

### Build Release (ký số)

Bản release bật sẵn R8 (`isMinifyEnabled = true`) và thu gọn tài nguyên (`isShrinkResources = true`). Tạo tệp `keystore.properties` ở thư mục gốc dự án với 4 khóa sau trước khi build:

```properties
storeFile=path/to/your-release.jks
storePassword=your_store_password
keyAlias=your_key_alias
keyPassword=your_key_password
```

Sau đó chạy:

```bash
./gradlew assembleRelease
```

## Quyền truy cập & Lưu trữ

- **`CAMERA`** (`required="false"`): dùng cho tính năng quét tài liệu qua CameraX.
- **`MANAGE_EXTERNAL_STORAGE`**: dùng để đọc/ghi tệp PDF tại thư mục `<Bộ nhớ ngoài>/DocForgePDF/` (được quản lý qua `FileHelper.getDocForgeOutputDir()`).
- **`INTERNET`**: được khai báo trong `AndroidManifest.xml`; toàn bộ chức năng xử lý PDF cốt lõi chạy hoàn toàn ngoại tuyến trên thiết bị.
