# PrismPDF Studio

A native, 100% offline Windows desktop PDF suite built with a **Drafting Folio** precision paper engineering design language (Drafting Light & Carbon Slate dark themes), covering all **43 PDF tools**, Sejda-style click-to-edit inline text editing with font detection, viewport-virtualized rendering, and built-in **GitHub Releases in-place updates**.

## Key Highlights

- **Precision Drafting Folio UI:** Petrol-teal ink accent, warm brass unsaved indicators, fine 1px hairlines, corner registration marks, tabular numerals, reduced-motion support, and solid-backed native Windows caption integration (active/inactive window state + crisp DWM Mica frame).
- **Sejda-Style Inline Text Editor:** Click any PDF text directly to detect its exact font family/size/weight/color, sample background color cleanly via `.text-cover`, edit in-place, embed document fonts or choose any local Windows font, and apply changes using `fill=None` text redaction.
- **Performance & Virtualization:** Pooled `pymupdf.Document` handles, 64 MB byte-budgeted LRU render cache with explicit `release_doc()` cleanup, and `IntersectionObserver` virtualization for both main canvas pages and left-rail thumbnails.
- **Keyboard-First Workstation:** `Ctrl+O` open, `Ctrl+K` command palette, `Ctrl+S` save edits, `Ctrl+F` document search with bounding-box highlights, `Ctrl+Z` / `Ctrl+Y` undo/redo, `Ctrl+±/0` zoom, `Delete` remove object, `Arrow`/`Shift+Arrow` nudge, `Esc` dismiss.
- **All 43 PDF Tools Included:** Edit & Sign, Fill & Sign, Form Builder (+ Auto-Detect), Merge, Alternate & Mix, Organize, Delete/Extract/Split (Pages, Bookmarks, Half, Size, Text), Compress, Deskew, Offline Neural OCR (RapidOCR ONNX), Protect/Unlock, Watermark, Flatten, PDF↔Word/Excel/PPT/JPG/Text/HTML, Bates, Bookmarks, Crop, Metadata, Extract Images, Flip, Grayscale, Header & Footer, N-up, Page Numbers, Rename, Repair, Resize, Rotate, Remove Annotations.

## In-App GitHub Releases Updater

Update installed builds without uninstalling or reinstalling:

1. Push this repository to GitHub (a ready-to-use GitHub Actions workflow is included at `.github/workflows/release.yml`).
2. Tag and push a new version, for example:
   ```powershell
   git tag v1.2.0
   git push origin v1.2.0
   ```
   The workflow automatically runs `pytest`, updates the version number in `prism_pdf/__init__.py` and `installer/prism_pdf.iss`, builds the PyInstaller bundle, compiles `PrismPDFStudio_Setup_<version>.exe` via Inno Setup 6, generates its `.sha256` checksum, and publishes a GitHub Release.
3. Inside **PrismPDF Studio → Settings & Updates**, enter your repository (`owner/repo` or GitHub URL) — plus an optional personal access token if the repository is private — and click **Check Now**.
4. When a newer release is available, click **Download & Verify Update**, then **Install & Restart**. The Inno Setup installer upgrades in-place over the existing install directory using the shared `AppId` and restarts the app automatically.

## Running from Source

```powershell
.venv\Scripts\python.exe run_app.py
```

## Running Automated Tests

```powershell
.venv\Scripts\python.exe -m pytest -v tests\
```

## Building Windows Executable & Installer

```powershell
.\installer\build.ps1
```

Outputs:
- Standalone folder: `dist\PrismPDFStudio\PrismPDFStudio.exe`
- Windows Installer: `dist_installer\PrismPDFStudio_Setup_1.2.0.exe`
