"""Unified lazy-importing dispatcher executing all 43 PDF tools (keeps cold start fast)."""

from __future__ import annotations

import threading
from pathlib import Path
from typing import Any, Callable

from .common import AppDataStore, ProgressCallback, make_zip, noop_progress, unique_path


def _run_batch(
    files: list[str],
    out_dir: Path,
    suffix: str,
    ext: str,
    fn: Callable[[Path, Path, dict[str, Any], ProgressCallback], dict[str, Any]],
    options: dict[str, Any],
    progress: ProgressCallback,
    cancel_event: threading.Event | None = None,
) -> dict[str, Any]:
    outputs: list[str] = []
    details: list[dict[str, Any]] = []
    total = len(files)
    for idx, f_str in enumerate(files):
        if cancel_event is not None and cancel_event.is_set():
            raise RuntimeError("Operation cancelled by user.")
        src = Path(f_str)
        target = unique_path(out_dir / f"{src.stem}{suffix}{ext}")

        def sub_prog(pct: int, msg: str) -> None:
            if cancel_event is not None and cancel_event.is_set():
                raise RuntimeError("Operation cancelled by user.")
            overall = int(((idx + pct / 100.0) / max(1, total)) * 95)
            progress(overall, f"[{idx + 1}/{total}] {msg}")

        res = fn(src, target, options, sub_prog)
        outputs.extend(res.get("outputs", []))
        details.append({"source": str(src), **res})

    zip_path = None
    if options.get("createZip") and len(outputs) > 1:
        zip_path = str(make_zip([Path(p) for p in outputs], unique_path(out_dir / f"batch{suffix}.zip")))

    last = details[-1] if len(details) == 1 else {}
    progress(100, f"Completed {len(outputs)} output file(s)")
    return {
        "outputs": outputs,
        "zipPath": zip_path,
        "batchDetails": details,
        **{k: v for k, v in last.items() if k != "outputs"},
    }


def dispatch_tool(
    tool_id: str,
    payload: dict[str, Any],
    store: AppDataStore,
    html_pdf_renderer: Callable[[str, Path, dict[str, Any]], None] | None = None,
    progress: ProgressCallback = noop_progress,
    cancel_event: threading.Event | None = None,
) -> dict[str, Any]:
    """Execute any of the 43 PDF tools, importing heavy engines lazily on demand."""
    if cancel_event is not None and cancel_event.is_set():
        raise RuntimeError("Operation cancelled by user.")

    files: list[str] = [str(f) for f in (payload.get("files") or []) if f]
    options: dict[str, Any] = payload.get("options") or {}
    out_dir = Path(payload.get("outputDir") or store.get_output_dir())
    out_dir.mkdir(parents=True, exist_ok=True)
    custom_out = payload.get("outputPath")

    def single_out(default_name: str) -> Path:
        if custom_out:
            p = Path(custom_out)
            p.parent.mkdir(parents=True, exist_ok=True)
            return p
        return unique_path(out_dir / default_name)

    def checked_progress(pct: int, msg: str = "") -> None:
        if cancel_event is not None and cancel_event.is_set():
            raise RuntimeError("Operation cancelled by user.")
        progress(pct, msg)

    primary = Path(files[0]) if files else Path("document.pdf")

    # 1-3: Editor, Fill & Sign, Create Forms
    if tool_id in {"pdf-editor", "sign-pdf", "pdf-forms"}:
        from .editor_engine import apply_editor_changes
        src = files[0] if files else None
        stem = primary.stem if files else "new_document"
        suffix = "_signed" if tool_id == "sign-pdf" else ("_form" if tool_id == "pdf-forms" else "_edited")
        return apply_editor_changes(src, single_out(f"{stem}{suffix}.pdf"), options, checked_progress)

    # 4-13: Merge & Split
    if tool_id == "delete-pdf-pages":
        from .merge_split import delete_pages
        return delete_pages(primary, options.get("pagesToDelete", options.get("pages", [])), single_out(f"{primary.stem}_trimmed.pdf"), checked_progress)

    if tool_id == "merge-pdf":
        from .merge_split import merge_pdfs
        return merge_pdfs(payload.get("items") or files, single_out("merged_document.pdf"), options, checked_progress)

    if tool_id == "alternate-mix-pdf":
        from .merge_split import alternate_mix
        return alternate_mix(payload.get("items") or files, single_out("mixed_document.pdf"), options, checked_progress)

    if tool_id == "organize-pdf":
        from .merge_split import organize_pages
        return organize_pages(options.get("specs") or [], single_out(f"{primary.stem}_organized.pdf"), options, checked_progress)

    if tool_id == "split-pdf":
        from .merge_split import split_by_pages
        return split_by_pages(primary, out_dir, options, checked_progress)

    if tool_id == "extract-pdf-pages":
        from .merge_split import extract_pages
        return extract_pages(primary, options.get("selectedPages", options.get("pages", "all")), out_dir, options, checked_progress)

    if tool_id == "split-pdf-by-outline":
        from .merge_split import split_by_bookmarks
        return split_by_bookmarks(primary, out_dir, options, checked_progress)

    if tool_id == "split-pdf-down-the-middle":
        from .merge_split import split_in_half
        return split_in_half(primary, single_out(f"{primary.stem}_split_half.pdf"), options, checked_progress)

    if tool_id == "split-pdf-by-size":
        from .merge_split import split_by_size
        return split_by_size(primary, out_dir, options, checked_progress)

    if tool_id == "split-pdf-by-text":
        from .merge_split import split_by_text
        return split_by_text(primary, out_dir, options, checked_progress)

    # 14-16: Compress & Scans (heavy cv2 / rapidocr imports stay deferred until called)
    if tool_id == "compress-pdf":
        from .compress_scan import compress_pdf
        return _run_batch(files, out_dir, "_compressed", ".pdf", compress_pdf, options, checked_progress, cancel_event)

    if tool_id == "deskew-pdf":
        from .compress_scan import deskew_pdf
        return _run_batch(files, out_dir, "_deskewed", ".pdf", deskew_pdf, options, checked_progress, cancel_event)

    if tool_id == "ocr-pdf":
        from .compress_scan import ocr_pdf
        return _run_batch(files, out_dir, "_ocr", ".pdf", ocr_pdf, options, checked_progress, cancel_event)

    # 17-20: Security
    if tool_id == "encrypt-pdf":
        from .security import encrypt_pdf
        return _run_batch(files, out_dir, "_protected", ".pdf", encrypt_pdf, options, checked_progress, cancel_event)

    if tool_id == "unlock-pdf":
        from .security import unlock_pdf
        return _run_batch(files, out_dir, "_unlocked", ".pdf", unlock_pdf, options, checked_progress, cancel_event)

    if tool_id == "watermark-pdf":
        from .security import watermark_pdf
        return _run_batch(files, out_dir, "_watermarked", ".pdf", watermark_pdf, options, checked_progress, cancel_event)

    if tool_id == "flatten-pdf":
        from .security import flatten_pdf
        return _run_batch(files, out_dir, "_flattened", ".pdf", flatten_pdf, options, checked_progress, cancel_event)

    # 21-25: Convert from PDF (heavy docx/pptx/openpyxl/pdfplumber imports stay deferred)
    if tool_id == "pdf-to-word":
        from .convert_from import pdf_to_word
        return _run_batch(files, out_dir, "", ".docx", pdf_to_word, options, checked_progress, cancel_event)

    if tool_id == "pdf-to-excel":
        from .convert_from import pdf_to_excel
        ext = ".csv" if options.get("format", "xlsx").lower() == "csv" else ".xlsx"
        return _run_batch(files, out_dir, "", ext, pdf_to_excel, options, checked_progress, cancel_event)

    if tool_id == "pdf-to-ppt":
        from .convert_from import pdf_to_ppt
        return _run_batch(files, out_dir, "", ".pptx", pdf_to_ppt, options, checked_progress, cancel_event)

    if tool_id == "pdf-to-jpg":
        from .convert_from import pdf_to_images
        if len(files) == 1:
            return pdf_to_images(primary, out_dir, options, checked_progress)
        outputs: list[str] = []
        for idx, f_str in enumerate(files):
            if cancel_event is not None and cancel_event.is_set():
                raise RuntimeError("Operation cancelled by user.")
            checked_progress(int((idx / len(files)) * 90), f"Converting {Path(f_str).name}...")
            r = pdf_to_images(f_str, out_dir, {**options, "createZip": False}, noop_progress)
            outputs.extend(r.get("outputs", []))
        zip_path = str(make_zip([Path(p) for p in outputs], unique_path(out_dir / "pdf_images.zip"))) if options.get("createZip") else None
        checked_progress(100, f"Exported {len(outputs)} images")
        return {"outputs": outputs, "zipPath": zip_path}

    if tool_id == "extract-text-from-pdf":
        from .convert_from import pdf_to_text
        return _run_batch(files, out_dir, "", ".txt", pdf_to_text, options, checked_progress, cancel_event)

    # 26-28: Convert to PDF
    if tool_id == "html-to-pdf":
        if html_pdf_renderer is None:
            raise RuntimeError("HTML to PDF renderer is unavailable.")
        target = single_out("webpage.pdf")
        source_val = options.get("sourceValue") or (files[0] if files else "")
        is_url = options.get("inputMode") == "url"
        if options.get("inputMode") == "file" and files:
            source_val = Path(files[0]).read_text(encoding="utf-8", errors="replace")
            is_url = False
        checked_progress(35, "Rendering HTML via Chromium print engine...")
        html_pdf_renderer(source_val, target, {**options, "isUrl": is_url})
        checked_progress(100, "Converted HTML to PDF")
        return {"outputs": [str(target)], "outputSize": target.stat().st_size}

    if tool_id == "jpg-to-pdf":
        from .convert_to import images_to_pdf
        items = payload.get("items") or files
        target = single_out("images_to_pdf.pdf") if not options.get("separateFiles") else out_dir
        return images_to_pdf(items, target, options, checked_progress)

    if tool_id == "word-to-pdf":
        from .convert_to import word_to_pdf

        def run_word(src: Path, dst: Path, opt: dict[str, Any], prog: ProgressCallback) -> dict[str, Any]:
            return word_to_pdf(src, dst, opt, html_pdf_renderer, prog)

        return _run_batch(files, out_dir, "", ".pdf", run_word, options, checked_progress, cancel_event)

    # 29-43: Page Tools & Others
    if tool_id == "bates-numbering-pdf":
        from .page_tools import bates_numbering
        target = single_out(f"{primary.stem}_bates.pdf") if len(files) == 1 else out_dir
        return bates_numbering(files, target, options, checked_progress)

    if tool_id == "pdf-bookmarks":
        from .page_tools import edit_bookmarks
        return edit_bookmarks(primary, single_out(f"{primary.stem}_bookmarked.pdf"), options, checked_progress)

    if tool_id == "crop-pdf":
        from .page_tools import crop_pdf
        return crop_pdf(primary, single_out(f"{primary.stem}_cropped.pdf"), options, checked_progress)

    if tool_id == "edit-pdf-metadata":
        from .page_tools import edit_metadata
        return edit_metadata(primary, single_out(f"{primary.stem}_metadata.pdf"), options, checked_progress)

    if tool_id == "extract-images-from-pdf":
        from .page_tools import extract_images
        return extract_images(primary, out_dir, options, checked_progress)

    if tool_id == "flip-pdf":
        from .page_tools import flip_pdf
        return _run_batch(files, out_dir, "_flipped", ".pdf", flip_pdf, options, checked_progress, cancel_event)

    if tool_id == "grayscale-pdf":
        from .page_tools import grayscale_pdf
        return _run_batch(files, out_dir, "_grayscale", ".pdf", grayscale_pdf, options, checked_progress, cancel_event)

    if tool_id == "header-footer-pdf":
        from .page_tools import header_footer
        return _run_batch(files, out_dir, "_hf", ".pdf", header_footer, options, checked_progress, cancel_event)

    if tool_id == "n-up-pdf":
        from .page_tools import n_up_pdf
        return _run_batch(files, out_dir, "_nup", ".pdf", n_up_pdf, options, checked_progress, cancel_event)

    if tool_id == "page-numbers-pdf":
        from .page_tools import page_numbers
        return _run_batch(files, out_dir, "_numbered", ".pdf", page_numbers, options, checked_progress, cancel_event)

    if tool_id == "rename-pdf":
        from .page_tools import rename_pdf
        return rename_pdf(files, out_dir, options, checked_progress)

    if tool_id == "repair-pdf":
        from .page_tools import repair_pdf
        return _run_batch(files, out_dir, "_repaired", ".pdf", repair_pdf, options, checked_progress, cancel_event)

    if tool_id == "resize-pdf":
        from .page_tools import resize_pdf
        return _run_batch(files, out_dir, "_resized", ".pdf", resize_pdf, options, checked_progress, cancel_event)

    if tool_id == "rotate-pdf-pages":
        from .page_tools import rotate_pages
        return rotate_pages(primary, single_out(f"{primary.stem}_rotated.pdf"), options, checked_progress)

    if tool_id == "delete-pdf-annotations":
        from .page_tools import remove_annotations
        return _run_batch(files, out_dir, "_clean_annots", ".pdf", remove_annotations, options, checked_progress, cancel_event)

    raise ValueError(f"Unknown tool ID: {tool_id}")
