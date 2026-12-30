# PrismPDF Studio

A native, 100% offline **Windows 11 desktop & Android PDF viewer, editor, and converter**.

- **Windows Desktop (`prism_pdf/`):** Built with **PySide6 (Qt WebEngine)**, **PyMuPDF**, **fontTools**, **RapidOCR (ONNX)**, an emerald-accented neutral design system, collapsible 4-view hub (`Home`, `All tools`, `My files`, `History`), 8-category searchable Settings, and **Windows 11 Fluent Design**.
- **Android Mobile & Tablet (`android/`):** Native **Kotlin + Jetpack Compose** app with an action-first 4-tab UI (`Home`, `Tools`, `Files`, `History`), system-wide custom theme & accent personalization, **Haze 2.3.0** tiered frosted & liquid glass overlays, **PdfRenderer**, **PdfBox-Android**, bundled offline **ML Kit OCR**, and pure-Kotlin OOXML/CSV writers.

Both platforms share the complete **43-tool PDF suite** (inspired by Sejda's workflows), inline text editing, off-thread cancellable search, memory-bounded rendering, and optional **GitHub Releases** updates.

---

## Download & Install (Windows 10/11 x64)

- **Latest Release:** [PrismPDF Studio v1.5.3](https://github.com/Mansoor9635/prism-pdf-studio/releases/tag/v1.5.3)
- **Direct Installer Download:** [PrismPDFStudio_Setup_1.5.3.exe](https://github.com/Mansoor9635/prism-pdf-studio/releases/download/v1.5.3/PrismPDFStudio_Setup_1.5.3.exe) (`~368 MB` · per-user install, no admin required)
- **SHA-256 Checksum:** [PrismPDFStudio_Setup_1.5.3.exe.sha256](https://github.com/Mansoor9635/prism-pdf-studio/releases/download/v1.5.3/PrismPDFStudio_Setup_1.5.3.exe.sha256)
- **Verify locally (optional):**
  ```powershell
  (Get-FileHash .\PrismPDFStudio_Setup_1.5.3.exe -Algorithm SHA256).Hash.ToLower()
  ```
- **In-place upgrades:** Running a newer installer upgrades directly over your existing installation without uninstalling first, keeping settings, history, and saved signatures intact.

---

## Android App (Standalone APK — Android 7.0+ / API 24–37)

- **Latest Release:** [PrismPDF Studio v1.5.3](https://github.com/Mansoor9635/prism-pdf-studio/releases/tag/v1.5.3)
- **Universal / Combined APK (all phones & tablets):** [PrismPDFStudio-1.5.3-universal.apk](https://github.com/Mansoor9635/prism-pdf-studio/releases/download/v1.5.3/PrismPDFStudio-1.5.3-universal.apk) (`50.85 MB` · [SHA-256](https://github.com/Mansoor9635/prism-pdf-studio/releases/download/v1.5.3/PrismPDFStudio-1.5.3-universal.apk.sha256))
- **Smaller ABI-specific APKs:**
  - Modern 64-bit phones (`arm64-v8a`): [PrismPDFStudio-1.5.3-arm64-v8a.apk](https://github.com/Mansoor9635/prism-pdf-studio/releases/download/v1.5.3/PrismPDFStudio-1.5.3-arm64-v8a.apk) (`22.21 MB` · [SHA-256](https://github.com/Mansoor9635/prism-pdf-studio/releases/download/v1.5.3/PrismPDFStudio-1.5.3-arm64-v8a.apk.sha256))
  - Older 32-bit phones (`armeabi-v7a`): [PrismPDFStudio-1.5.3-armeabi-v7a.apk](https://github.com/Mansoor9635/prism-pdf-studio/releases/download/v1.5.3/PrismPDFStudio-1.5.3-armeabi-v7a.apk) (`18.12 MB` · [SHA-256](https://github.com/Mansoor9635/prism-pdf-studio/releases/download/v1.5.3/PrismPDFStudio-1.5.3-armeabi-v7a.apk.sha256))

Native Kotlin + Jetpack Compose port located in [`android/`](android/) supporting **Android 7.0 (API 24) through Android 17 (API 37)** across phones, foldables, and tablets.

### Key Highlights
- **Tiered Frosted & Liquid Glass (Haze 2.3.0, Apache 2.0, zero Apple assets):** Glass is restricted strictly to floating chrome (top bar, search pill, standalone icon buttons, morphing bottom dock) — never over body text being read and never glass-on-glass.
  - **`FULL_GLASS`** (API 33+, `>= 4608 MB` RAM, Battery Saver off, Reduce Transparency off): backdrop blur + adaptive tint + specular highlight + refraction on small circular icon controls only.
  - **`FROSTED_BLUR`** (API 31–32 or 3–4 GB mid-range devices): backdrop blur without refraction shader (prevents mid-range jank/ANRs).
  - **`SOLID_FAST`** (API 24–30, `< 3 GB` RAM, `isLowRamDevice`, Battery Saver, or user's **Reduce Transparency** toggle): zero GPU blur passes, fast translucent solid surfaces.
- **Action-First Redesign & 4-Tab Navigation (v1.3.0):** Compact Home header (`Open a PDF` + `Create blank PDF`), up to 3 compact Recent file rows with real metadata and overflow menu (`Open`, `Rename`, `Share`, `Details`, `Remove from recent`), customizable 4-column Quick tools grid (7 pins + `More tools`), persistent `Home` / `Tools` / `Files` / `History` bottom bar, dedicated 43-tool hub with categories/favorites/pins, and instant local **Universal Search** with synonym matching (e.g., `"Reduce size"` → `Compress`).
- **System-Wide Custom Theme & Personalization (v1.3.0):** Dedicated **Appearance** screen with `System` / `Light` / `Dark` modes, **12 curated accent presets** (default **Prism Blue `#509CF8`**), native Compose **Custom Color Picker** (2D HSV saturation/value pad + rainbow hue bar + validated hex input + live WCAG contrast readout), optional Android 12+ dynamic wallpaper accent, live preview card, and **Reset appearance**. Contrast-safe tonal variants are applied across screens, dialogs, toolbars, and editor selection outlines without altering PDF content.
- **Design & Accessibility:** Material Icons Rounded (Apache 2.0), `48dp` minimum touch targets, non-color selection indicators, Reduce Motion support, TalkBack labels, Predictive Back, and tablet/foldable adaptive layout.
- **Reader & Inline Editor:** Edge-to-edge scrolling with auto-hiding chrome, pinch/pan/double-tap zoom, morphing bottom dock (`Annotate`, `Edit`, `Pages`, `Sign`, `Share`), Sejda-style tap-to-edit text blocks with font/color detection and background sampling, draggable sheets (`Pages`, `Bookmarks`, `Search`, `Comments`), reusable Signature Pad, Undo/Redo, and SAF Save As / Share.
- **Complete 43 Offline PDF Tools:** Exact parity with `prism_pdf/catalog.py` using Apache-2.0 `PdfRenderer`, `PdfBox-Android 2.0.27.0` (`MemoryUsageSetting.setupTempFileOnly()`), bundled offline **ML Kit Text Recognition 16.0.1**, pure-Kotlin `.docx`/`.xlsx`/`.pptx`/`.csv`/`.txt` writers (no Apache POI bloat), and offline Android `WebView` HTML-to-PDF.
- **Memory & Crash Safety:** Heap-bounded `LruCache` (`min(12% heap, 48 MB)` normally / `min(10% heap, 24 MB)` low-RAM) with `RGB_565` conversion for thumbnails & low-RAM pages, plus an atomic JSON **`EditJournal`** persisting unsaved edits across rotation and process death.

### Build, Test & Standalone Release APKs (`android/`)
Requires Android Studio JDK (`jbr`, JDK 17–25) and Android SDK Platform `37.1` (auto-accepted via Gradle):
```powershell
cd android
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "C:\Users\akhte\AppData\Local\Android\Sdk"
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

Verified R8-shrunk + resource-shrunk Release APK outputs (`android/app/build/outputs/apk/release/`, `20/20` unit tests passing; currently debug-signed for direct sideloading & in-place updates):

| APK Variant | Size | SHA-256 |
|---|---|---|
| `app-armeabi-v7a-release.apk` | **18.12 MB** | `934e6063a07d012715c9c2f0e66696b352e9e8e686f7cb18ef1ae6bcefc91251` |
| `app-arm64-v8a-release.apk` | **22.21 MB** | `399a1f852c386774cbd7950a2a14ca74df99d82a47f9c264ff8fabd35a36cfd9` |
| `app-universal-release.apk` | **50.85 MB** | `6306a03c04cb5a3d1571944c8407d2fc42def7ab1775b1e7b6f409c56cad8eef` |

### Android Emulator Measurements (`Medium_Phone_API_37.0`, Android 17 / API 37, software SwiftShader GPU)
- **Launch times:** Cold `2069–2270 ms` · Warm `1389–1466 ms`.
- **Home scroll `dumpsys gfxinfo` (blur ON vs OFF):**
  - `FROSTED_BLUR`: `p50=57 ms`, `p90=101 ms`, `p95=113 ms`, `p99=200 ms` (`72/83` janky on software CPU renderer).
  - `SOLID_FAST` (Reduce Transparency ON): `p50=53 ms`, `p90=81 ms`, `p95=85 ms`, `p99=101 ms` (`58/73` janky — ~50% lower `p99` tail latency).
- *Note:* Hardware 60/120 Hz frame pacing, physical 7-year-old Android 7–11 low-RAM devices, TalkBack walkthrough, and physical foldable/tablet resizing have not yet been tested on real hardware.

---

## Key Features

### Android Pinch-to-Zoom Fix (v1.5.3)
- **Reliable 2-finger pinch-in / pinch-out across all modes (`ReaderScreen.kt`):** Replaced `Main`-pass `detectTransformGestures` (which `LazyColumn` and `PdfPageCard` intercepted before pinch could run) with `awaitEachGesture` on `PointerEventPass.Initial` supporting `100%–500%` focal-point-anchored pinch zoom in every tool mode, cancelling stray ink strokes/taps on multi-touch, and preserving smooth 1-finger scrolling at `100%` and 1-finger panning while zoomed.
- **Bounds clipping & zoom indicator:** Added `.clipToBounds()` on the reader viewport so zoomed pages stay framed between the header and bottom bar, plus a subtle fading zoom pill (e.g., `220%`, tap to reset to `100%`).

### Android Reader & Inline Text Editor Fixes (v1.5.2)
- **Reliable text-layer detection (`PdfSearchEngine.kt`):** Ensured `PrismPdfApp.ensurePdfBoxInitialized()` runs before text detection, bookmarks, and annotations; wrapped color-operator registration safely with a plain `PDFTextStripper` fallback; logged extraction failures instead of swallowing them; and stopped permanently caching failed results.
- **Crisp outlines & keyboard-aware inline editing (`EditorOverlays.kt`, `ReaderScreen.kt`):** Scaled dashed text-block outlines to display density (`1.dp`), added `WindowInsets.ime` bottom padding and automatic scrolling so even bottom lines on 1-page PDFs stay visible above the keyboard, added a `"Type text…"` placeholder and high-contrast focus ring, and switched the formatting bar to a single non-clipping row with an expandable 8-color swatch bar.
- **Cleaner reader chrome & transitions (`ReaderScreen.kt`, `WorkspaceChrome.kt`):** Used a sequential exit-then-enter `DockMode` transition to eliminate overlapping bottom bars, replaced the floating tool pill (and `"VIEW — tap page to place"` exit flash) with a docked status strip showing live text-layer feedback, added a `statusBars` spacer in immersive mode, showed the floating `X / Y` page pill only on multi-page PDFs, prevented tap-to-hide chrome while in an active tool dock, and kept `SaveStatusIndicator` single-line (`• Unsaved`).

### Unified Android Workspace, Contrast Fix & Spacing Grid (v1.5.1)
- **Home-matched flat reader & workspace chrome (`WorkspaceChrome.kt`):** Replaced oversized floating top/bottom glass capsules in the Android reader, sheets, signature pad, and tool screens with integrated flat `WorkspaceHeader`, `WorkspaceBottomBar`, inline `WorkspaceSearchBar`, tap-title document info dialog, conditional prominent `Save` button, overflow menu, and contextual `ANNOTATE` / `EDIT` / `PAGES` / `SIGN` bars.
- **Sharp PDF fidelity:** Kept PDF pages strictly rectangular (`0dp` corner radius) with clean `4dp` margins and zero theme tinting over document content, paired with auto-fading contextual page pills.
- **Dark-theme tool text contrast fix:** Set `LocalContentColor` to `prismColors.textPrimary` in `PrismPdfTheme` and `PrismCard`, and applied explicit shared theme-aware colors (`prismTextFieldColors()`, `prismCheckboxColors()`, `prismSliderColors()`, `PrismFilterChip`) across tool workspaces, sheets, dialogs, and controls so text stays legible across dark, light, and custom accent themes.
- **Normalized `4dp / 8dp` spacing grid (`PrismSpacing`):** Standardized `20dp` horizontal gutters, `8dp` header vertical padding, `48dp` search bar height, `52dp` secondary buttons, compact `8dp` Recent Files rhythm, `12/12/12/4dp` document rows, and consistent gaps across Home, Tools, Files, History, Appearance, Settings, Reader, and Editor overlays.

### Unified Cross-Platform Motion & Micro-Interactions (v1.5.0)
- **Shared motion token system** mirrored across Windows (`design-tokens.css`) and Android (`Tokens.kt`): `90/140/180/220/260/320 ms` durations, `enter`/`exit`/`move`/`linear` easing curves, subtle reveal distance (`6px`/`6dp`), and restrained press/pop scales (`0.97`/`0.98`).
- **3 signature interactions on both platforms:** **Save-State Transformation** (`Unsaved` → `Saving…` spinner → `Saved` check confirmation), **Ink-to-Tool Color Echo** (smooth 2 px underline on Windows toolbar / tinted pill bar on Android morphing dock matching active ink/highlight color), and **Document-to-Workspace Continuity** (subtle workspace settle on tab/route transitions).
- **Platform polish & gestures:** Windows cursor/center-anchored `Ctrl+Wheel` zoom, tab drag-reordering (Home pinned), undo/redo echo pill, compositor `scaleX` progress fills, stack-depth page drag cues, and chrome-only theme crossfade; Android focal-point pinch zoom, smooth double-tap zoom, `PredictiveBackHandler` swipe-back scaling (`Reader`, `ToolWorkspace`, `Appearance`), `animateItem()` list reflow (`Files`, `History`, `Tools`), bottom-tab `Crossfade`, and a **Haptic feedback** toggle in Settings.
- **Accessibility:** Strict `reducedMotion` / `prefers-reduced-motion` parity across transitions, scroll jumps, swatch animations, and progress fills; `role`/`aria-live` announcements on Windows toasts.

### Windows Desktop Workspace & Design System (v1.4.0)
- **Emerald-First Neutral Design System:** Layered dark foundation (`#101216` / `#111318` / `#14171C` / `#181C22` / `#20252D` / `#242A33`, canvas `#0C0E11`, borders `#2A313A`/`#3B4653`) paired with controlled **Emerald (`#20BF91`)** accents, plus a purpose-built warm-neutral **Light theme**, **High Contrast**, `Comfortable`/`Compact` density, and **8 curated accent presets** (`Emerald`, `Blue`, `Periwinkle`, `Violet`, `Rose`, `Amber`, `Teal`, `Slate`), Windows DWM accent detection, and a native `<canvas>` HSV + hex custom color picker.
- **Collapsible Shell & Action-First Home:** `40px` tabbed titlebar (search/settings auto-hide on Hub to avoid duplication), collapsible sidebar (`236px` ↔ `64px`, auto-collapses ≤ `940px`, down to `800×600` minimum window size), one dominant Open/Drop surface (`Create new PDF Ctrl+N` + `Browse files Ctrl+O`), 6 scannable Quick Action cards, and rich Recent Files rows with smart middle-truncation, parent folder, pin/unpin, and full overflow menu.
- **43-Tool Hub, My Files & Date-Grouped History:** 8 intention-based tool categories, Grid/List toggles (persisted), `Recently used` strip, format pills, file-type filters, date-grouped History (`Today` / `Yesterday` / `Earlier this week` / `Older`), per-entry removal, and **natural-language `Ctrl+K` Command Palette**.
- **8-Category Searchable Settings & Refined Workflows:** Full inline Settings (`General`, `Appearance`, `Editor`, `Files and storage`, `Keyboard shortcuts`, `Privacy`, `Accessibility`, `About and updates`), `Home › All tools › Tool` breadcrumbs, Compress quality presets (`High quality` / `Balanced` / `Smaller file`) with collapsible `Advanced settings`, plain-language error cards with expandable details, editor **`Saved`/`Unsaved` status pill**, and **Distraction-free Reading Mode** (`Esc` to exit).
- **117+ offline Microsoft Fluent System Icons** bundled locally (`prism_pdf/web/assets/fluent-icons.js`, MIT licensed) plus matching inline icons.
- **Slim 36px Tabbed Titlebar:** Open multiple PDFs side-by-side in tabs (`Ctrl+Tab`, `Ctrl+W`, middle-click close, deduplicated reopen) with per-tab scroll/zoom/undo preservation and unsaved-changes indicators & close guards.
- **Compact Grouped Responsive Toolbar:** `View`, `Annotate`, `Edit`, `Organise pages`, and `Sign` groups with pinned `Save` (`Ctrl+S`) and `⋯` overflow menu so controls remain reachable even at `1024×680`.
- **Collapsible Left Panel:** `Thumbnails` (lazy virtualized), `Bookmarks`, `Search` (off-thread cancellable with bounding-box highlights), `Comments` (existing PDF annotations + pending comments with jump/delete), and `Attachments`.
- **Contextual Right Panel:** Hidden when reading; automatically opens only when an object, shape, form field, or whiteout is selected.
- **Native Windows Integration:** Frameless DWM Mica chrome, active/inactive titlebar states, drag-and-drop from File Explorer, native `QPrintDialog` (`Ctrl+P`), and custom right-click context menus.

### Sejda-Style Inline Text Editor & Font Engine
- Click any existing PDF text span directly to edit it in place — automatically detects **font family, font size, bold, italic, and color**.
- Extracts embedded PDF fonts as live `@font-face` rules (when a usable `cmap` table exists) and indexes local Windows fonts via **fontTools** for exact visual fidelity.
- Samples surrounding background pixels via `.text-cover` so editing text over colored banners preserves the background cleanly.
- Applies in-place edits using PyMuPDF **`fill=None` text redaction** (removing only targeted glyphs while preserving vector shapes and adjacent lines), with automatic fallback to `seguisym.ttf` for Unicode symbols such as `✓`.

### Complete 43-Tool Catalog
| Category | Included Tools |
|---|---|
| **Edit & Sign (4)** | PDF Editor, Fill & Sign, Create Forms (with Auto-Detect Fields), Delete Pages |
| **Merge & Organize (3)** | Merge (Files/Pages view, duplex padding, TOC, bookmarks, form merging), Alternate & Mix, Organize |
| **Split & Extract (6)** | Split by Pages (4 modes incl. visual scissors), Extract Pages, Split by Bookmarks, Split in Half (vertical/horizontal, RTL), Split by Size, Split by Text (region/regex) |
| **Compress & Scans (3)** | Compress (quality, PPI, grayscale, font subsetting), Deskew (auto angle correction), Offline Neural OCR (RapidOCR ONNX → searchable PDF + `.txt`) |
| **Security (4)** | Protect (AES-256/128 + permissions), Unlock, Watermark (text/image/tiled + live preview), Flatten (vector / print-and-scan) |
| **Convert from PDF (5)** | PDF to Word (`.docx`), PDF to Excel (`.xlsx`/`.csv` with table preview), PDF to PPT (`.pptx`), PDF to JPG / PNG / WebP / TIFF, PDF to Text (`.txt`) |
| **Convert to PDF (3)** | HTML to PDF (Chromium print engine), JPG / Images to PDF, Word to PDF (MS Word COM or offline fallback) |
| **Page & Others (15)** | Bates Numbering, Create Bookmarks (+ heading auto-detect), Crop (+ auto-trim), Edit Metadata, Extract Images, Flip, Grayscale, Header & Footer (6 zones), N-up, Page Numbers, Rename, Repair, Resize, Rotate, Remove Annotations |

---

## Keyboard Shortcuts

| Shortcut | Action |
|---|---|
| `Ctrl+O` | Open PDF document in a new tab |
| `Ctrl+K` | Open quick command & tool palette |
| `Ctrl+Tab` / `Ctrl+Shift+Tab` | Cycle open tabs |
| `Ctrl+W` | Close active tab (prompts if unsaved) |
| `Ctrl+S` | Save edits to PDF |
| `Ctrl+Shift+S` | Save As… |
| `Ctrl+P` | Print active PDF (native Windows print dialog) |
| `Ctrl+F` | Open Search panel (async background search) |
| `Ctrl+Z` / `Ctrl+Y` (`Ctrl+Shift+Z`) | Undo / Redo |
| `Ctrl+=` / `Ctrl+-` / `Ctrl+0` | Zoom in / Zoom out / Reset 100% |
| `Arrow` / `Shift+Arrow` | Nudge selected object by 1 pt / 10 pt |
| `Delete` / `Backspace` | Remove selected object |
| `Esc` | Dismiss dialog, popover, or active inline text edit |

---

## Architecture

```text
PrismPDF Studio/
├── run_app.py                     # PyInstaller entry point
├── prism_pdf/
│   ├── __init__.py                # APP_NAME, APP_VERSION, DEFAULT_GITHUB_REPO
│   ├── main.py                    # QApplication bootstrap & HiDPI config
│   ├── shell_window.py            # Frameless DWM window, prism:// scheme, drop filter, HTML->PDF printer
│   ├── bridge.py                  # QWebChannel RPC bridge (lazy imports, async search/jobs, print)
│   ├── catalog.py                 # Authoritative 43-tool catalog
│   ├── updater.py                 # GitHub Releases updater (semver, SHA-256, silent Inno Setup upgrade)
│   ├── win_glass.py               # Windows 11 DWM Mica / rounded corners / dark frame sync
│   ├── engine/
│   │   ├── common.py              # Pooled DocumentCache, 64 MB LRU, render seq cancel, AppDataStore
│   │   ├── dispatcher.py          # Lazy-importing unified dispatcher for all 43 tools
│   │   ├── editor_engine.py       # Span extraction, redaction edits, forms, find & replace
│   │   ├── font_manager.py        # Embedded PDF font extraction + Windows font registry
│   │   ├── merge_split.py         # Merge, mix, organize, delete, extract, all split modes
│   │   ├── compress_scan.py       # Compress, OpenCV deskew, RapidOCR neural OCR
│   │   ├── security.py            # Encrypt, unlock, watermark, flatten
│   │   ├── convert_from.py        # PDF -> DOCX / XLSX / CSV / PPTX / images / TXT
│   │   ├── convert_to.py          # Images / Word -> PDF
│   │   └── page_tools.py          # Bates, bookmarks, crop, metadata, flip, gray, HF, N-up, rename, repair, resize, rotate, annots
│   └── web/
│       ├── index.html             # Tabbed titlebar, viewport, dialogs, context menu
│       ├── assets/fluent-icons.js # Bundled offline Microsoft Fluent System Icons subset (MIT)
│       ├── styles/                # design-tokens.css, shell.css, workspace.css
│       └── js/                    # app.js, bridge-client.js, catalog-data.js, pdf-editor.js, visual-tools.js, tool-runner.js
├── installer/
│   ├── make_icons.py              # Generates prism_pdf.ico & prism_pdf.png
│   ├── prism_pdf.spec             # PyInstaller bundle spec
│   ├── prism_pdf.iss              # Inno Setup 6 in-place upgrade installer
│   └── build.ps1                  # One-command build helper
├── tests/
│   ├── test_all_43_tools.py       # End-to-end tests across all 43 PDF tools
│   ├── test_text_editor_fonts.py  # Windows font registry & embedded PDF font tests
│   └── test_updater.py            # Updater semver, asset picker, mock API & SHA-256 tests
├── android/                       # Native Kotlin + Jetpack Compose Android app (API 24-37)
│   ├── README.md                  # Android-specific build & architecture notes
│   ├── gradle/libs.versions.toml  # AGP 9.5.3, Kotlin 2.4.21, Compose BOM 2026.12, Haze 2.3.0
│   └── app/src/main/java/com/prismpdf/studio/
│       ├── core/glass/            # 3-tier fallback engine & floating liquid glass components
│       ├── core/theme/            # Centralized color, spacing, shape & motion tokens
│       ├── data/                  # 43-tool catalog, atomic preferences, EditJournal, APK updater
│       ├── pdf/                   # PdfRenderEngine, PdfBoxEngine, Search, ML Kit OCR, OOXML, HTML->PDF
│       └── ui/                    # HomeScreen, ReaderScreen, ReaderSheets, SignaturePad, ToolWorkspace
└── .github/workflows/release.yml  # Tag-triggered CI build + Inno Setup + SHA-256 GitHub Release
```

---

## Performance Summary (v1.2.0 Measured Benchmarks)

- **Cold start (installed `.exe` → `HWND` + title):** `3.57 s` (v1.1.0) → **`2.34 s`** (v1.2.0) via lazy engine imports.
- **`dispatch` module import:** `1,828.9 ms` → **`225.7 ms`** (8× faster).
- **500-page PDF (`457 KB`, 10 TOC chapters):**
  - `inspect_pdf()`: `40.9 ms`
  - Engine first-page render (115 DPI): `35.0 ms`
  - Live WebEngine DOM virtualization: **`2 / 500`** canvas images & **`4 / 500`** thumbnails hydrated
  - Full-document search: async off-thread with progress % and `Cancel` button
  - Full save (`garbage=3, deflate=True`): `62.3 ms`
- **250-page PDF memory release:** Peak `69.1 MB` → **`53.0 MB`** after closing (`0` retained cache items).

---

## Getting Started (From Source)

### Prerequisites
- Windows 10 / 11 (x64)
- Python 3.11+ (tested on Python 3.14)
- Optional: [Inno Setup 6](https://jrsoftware.org/isinfo.php) (to build the Windows installer)
- Optional: Microsoft Word (used automatically for `.docx` → PDF when installed; offline fallback otherwise)

### Setup & Run
```powershell
git clone https://github.com/Mansoor9635/prism-pdf-studio.git
cd prism-pdf-studio
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install PySide6 pymupdf pillow pypdf python-docx python-pptx openpyxl pdfplumber mammoth rapidocr onnxruntime opencv-python-headless numpy shapely pyclipper fonttools requests packaging psutil comtypes pyinstaller pytest

.\.venv\Scripts\python.exe run_app.py
```

### Run Tests
```powershell
.\.venv\Scripts\python.exe -m pytest -v tests\
```
> **Note:** On headless/sandboxed Windows job objects where Chromium sandboxing is restricted, set `$env:QTWEBENGINE_DISABLE_SANDBOX = "1"` (or `$env:PRISM_NO_SANDBOX = "1"` for the built `.exe`). Normal desktop launches require no environment flags.

---

## Building the Windows Installer

```powershell
.\installer\build.ps1
```
Or manually:
```powershell
.\.venv\Scripts\pyinstaller.exe --noconfirm --clean .\installer\prism_pdf.spec
& "C:\Program Files (x86)\Inno Setup 6\ISCC.exe" .\installer\prism_pdf.iss
```
Outputs:
- Standalone app bundle: `dist\PrismPDFStudio\PrismPDFStudio.exe`
- Local Windows installer: `dist_installer\PrismPDFStudio_Setup_1.2.0.exe`

---

## In-App GitHub Releases Auto-Updater

PrismPDF Studio can update itself **in place** without uninstalling or reinstalling:

1. Push a version tag to GitHub:
   ```powershell
   git tag v1.2.1
   git push origin v1.2.1
   ```
2. GitHub Actions ([.github/workflows/release.yml](.github/workflows/release.yml)) automatically runs `pytest`, syncs the version from the tag into `prism_pdf/__init__.py` and `installer/prism_pdf.iss`, builds the PyInstaller bundle, compiles the Inno Setup installer, computes its `.sha256`, and publishes a GitHub Release.
3. Open **PrismPDF Studio → Settings & Updates**. Future builds pre-fill `Mansoor9635/prism-pdf-studio` automatically via `DEFAULT_GITHUB_REPO` (on the initial `v1.2.0` installer, enter `Mansoor9635/prism-pdf-studio` once), add an optional personal access token only if the repo is private, and click **Check**.
4. When a newer release appears, click **Download & Verify**, then **Install & Restart**. Inno Setup silently upgrades the existing install directory using the shared `AppId` (`{7E4C9A82-1D44-4B9E-8F20-91A2B3C4D5E6}`) and relaunches the app.

---

## Privacy & Offline Guarantee
- **Zero cloud uploads:** All PDF editing, OCR, conversion, and rendering run locally on your machine.
- **No analytics or telemetry:** Network access occurs only if you click **Check** / enable startup checks for GitHub Releases, or convert an explicit web URL with **HTML to PDF**.

## License & Third-Party Notices
- **Windows UI icons:** Local subset of **Microsoft Fluent System Icons** (MIT License).
- **Android UI icons & glass:** **Material Icons Rounded** and **Haze 2.3.0** (Apache License 2.0).
- **Windows PDF & OCR stack:** **PyMuPDF**, **Qt / PySide6**, **fontTools**, **RapidOCR / ONNX Runtime**, **OpenCV**, **Pillow**, **python-docx**, **python-pptx**, **openpyxl**, **pdfplumber**, and **pypdf**.
- **Android PDF & OCR stack:** Android **`PdfRenderer`**, **PdfBox-Android 2.0.27.0** (Apache 2.0), bundled offline **ML Kit Text Recognition 16.0.1**, and pure-Kotlin OOXML/CSV writers (zero AGPL dependencies).
