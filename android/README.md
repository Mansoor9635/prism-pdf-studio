# PrismPDF Studio — Android

Native Kotlin + Jetpack Compose port of **PrismPDF Studio** engineered for both **modern 120Hz Android devices (Android 13–17)** and **older / low-RAM Android devices (7+ years old)**.

## Highlights

- **Apple-inspired frosted & liquid glass design (original assets only)**
  - Glass strictly on floating layers (top bar, morphing bottom dock, search pill, standalone icon buttons) — never over body text being read and never glass stacked on glass.
  - Powered by **Haze 2.3.0** (`haze`, `haze-blur`, `haze-glass`, Apache 2.0, `minSdk 24`): real backdrop blur, adaptive frost tint, `1dp` specular highlight border, soft shadow, and refraction limited to small pill/circle controls on Tier 3.
  - **Automatic 3-Tier Fallback (`DeviceCapabilityTier`)**:
    - `FULL_GLASS`: API 33+, `>= 4608 MB` RAM (6 GB+ devices), Battery Saver off, Reduce Transparency off → full blur + small-control refraction.
    - `FROSTED_BLUR`: API 31–32 or 3–4 GB RAM → backdrop blur without refraction shader.
    - `SOLID_FAST`: API 24–30 (Android 7.0–11), `< 3 GB RAM`, `isLowRamDevice`, Battery Saver, or user's **Reduce Transparency** toggle → zero GPU blur passes, fast translucent solid surfaces.
  - System-wide custom theme personalization (`ThemeEngine`): `System` / `Light` / `Dark` modes, 12 curated presets (default Prism Blue `#509CF8`), native Compose HSV + hex custom color picker with WCAG contrast tuning, optional Android 12+ dynamic wallpaper accent, Material Icons Rounded (Apache 2.0), `48dp` minimum touch targets, TalkBack descriptions, and Reduce Motion support.
  - Persistent 4-tab navigation (`Home`, `Tools`, `Files`, `History`), compact action-first Home screen, customizable Quick tools grid, categorized 43-tool hub with favorites/pins, and offline Universal Search with synonym matching.
- **All 43 PDF tools, 100% offline**
  - Authoritative catalog matching desktop `prism_pdf/catalog.py`.
  - Built on Apache-2.0 `PdfRenderer` + `PdfBox-Android 2.0.27.0` (temp-file backed) + bundled offline **ML Kit Text Recognition 16.0.1** + pure-Kotlin OOXML/CSV writers (`.docx`, `.xlsx`, `.pptx`, `.csv`, `.txt`) + Android `WebView` HTML-to-PDF.
- **Performance & Safety**
  - Memory-bounded `LruCache`: `min(12% heap, 48 MB)` normally, `min(10% heap, 24 MB)` on low-RAM devices.
  - Converts cached thumbnails and low-RAM pages to **`RGB_565`** (50% less RAM) and cancels off-screen render/search jobs cleanly.
  - Atomic JSON **`EditJournal`** persists unsaved annotations/edits on every action so rotation or process death never loses work.
  - Optional GitHub Releases updater checks `Mansoor9635/prism-pdf-studio` for standalone `.apk` updates.

## Build & Test

Requires Android Studio JDK (`jbr`, JDK 17–25) and Android SDK Platform `37.1`:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "C:\Users\akhte\AppData\Local\Android\Sdk"
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

APKs are output under `app/build/outputs/apk/` (ABI splits for `arm64-v8a`, `armeabi-v7a`, `x86_64`, plus `universal`).
