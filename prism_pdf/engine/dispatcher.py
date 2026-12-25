"""Unified dispatcher executing any of the 43 PDF tools, including batch queues."""

from __future__ import annotations

from pathlib import Path
from typing import Any, Callable

from .common import AppDataStore, ProgressCallback, make_zip, noop_progress, unique_path
from .compress_scan import compress_pdf, deskew_pdf, ocr_pdf
from .convert_from import pdf_to_excel, pdf_to_images, pdf_to_ppt, pdf_to_text, pdf_to_word
from .convert_to import images_to_pdf, word_to_pdf
from .editor_engine import apply_editor_changes
from .merge_split import (
    alternate_mix,
    delete_pages,
    extract_pages,
    merge_pdfs,
    organize_pages,
    split_by_bookmarks,
    split_by_pages,
    split_by_size,
    split_by_text,
    split_in_half,
)
from .page_tools import (
    bates_numbering,
    crop_pdf,
    edit_bookmarks,
    edit_metadata,
    extract_images,
    flip_pdf,
    grayscale_pdf,
    header_footer,
    n_up_pdf,
    page_numbers,
    remove_annotations,
    rename_pdf,
    repair_pdf,
    resize_pdf,
    rotate_pages,
)
from .security import encrypt_pdf, flatten_pdf, unlock_pdf, watermark_pdf


def _run_batch(
    files: list[str],
    out_dir: Path,
    suffix: str,
    ext: str,
    fn: Callable[[Path, Path, dict[str, Any], ProgressCallback], dict[str, Any]],
    options: dict[str, Any],
    progress: ProgressCallback,
) -> dict[str, Any]:
    outputs: list[str] = []
    details: list[dict[str, Any]] = []
    total = len(files)
    for idx, f_str in enumerate(files):
        src = Path(f_str)
        target = unique_path(out_dir / f"{src.stem}{suffix}{ext}")

        def sub_prog(pct: int, msg: str) -> None:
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
) -> dict[str, Any]:
    """Execute any of the 43 PDF tools cleanly and return structured output info."""
    files: list[str] = [str(f) for f in (payload.get("files") or []) if f]
    options: dict[str, Any] = payload.get("options") or {}
    out_dir = Path(payload.get("outputDir") or store.get_output_dir())
    out_dir.mkdir(parents=True, exist_ok=True)
    custom_out = payload.get("outputPath")

    def single_out(default_name: str) -> Path:
        return Path(custom_out) if custom_out else unique_path(out_dir / default_name)

    primary = Path(files[0]) if files else Path("document.pdf")

    # 1-3: Editor, Fill & Sign, Create Forms
    if tool_id in {"pdf-editor", "sign-pdf", "pdf-forms"}:
        src = files[0] if files else None
        stem = primary.stem if files else "new_document"
        suffix = "_signed" if tool_id == "sign-pdf" else ("_form" if tool_id == "pdf-forms" else "_edited")
        return apply_editor_changes(src, single_out(f"{stem}{suffix}.pdf"), options, progress)

    # 4: Delete pages
    if tool_id == "delete-pdf-pages":
        pages_sel = options.get("pagesToDelete", options.get("pages", []))
        return delete_pages(primary, pages_sel, single_out(f"{primary.stem}_trimmed.pdf"), progress)

    # 5-7: Merge, Alternate & Mix, Organize
    if tool_id == "merge-pdf":
        items = payload.get("items") or files
        return merge_pdfs(items, single_out("merged_document.pdf"), options, progress)

    if tool_id == "alternate-mix-pdf":
        items = payload.get("items") or files
        return alternate_mix(items, single_out("mixed_document.pdf"), options, progress)

    if tool_id == "organize-pdf":
        specs = options.get("specs") or []
        return organize_pages(specs, single_out(f"{primary.stem}_organized.pdf"), options, progress)

    # 8-13: Split tools
    if tool_id == "split-pdf":
        return split_by_pages(primary, out_dir, options, progress)

    if tool_id == "extract-pdf-pages":
        pages_sel = options.get("selectedPages", options.get("pages", "all"))
        return extract_pages(primary, pages_sel, out_dir, options, progress)

    if tool_id == "split-pdf-by-outline":
        return split_by_bookmarks(primary, out_dir, options, progress)

    if tool_id == "split-pdf-down-the-middle":
        return split_in_half(primary, single_out(f"{primary.stem}_split_half.pdf"), options, progress)

    if tool_id == "split-pdf-by-size":
        return split_by_size(primary, out_dir, options, progress)

    if tool_id == "split-pdf-by-text":
        return split_by_text(primary, out_dir, options, progress)

    # 14-16: Compress & Scans
    if tool_id == "compress-pdf":
        return _run_batch(files, out_dir, "_compressed", ".pdf", compress_pdf, options, progress)

    if tool_id == "deskew-pdf":
        return _run_batch(files, out_dir, "_deskewed", ".pdf", deskew_pdf, options, progress)

    if tool_id == "ocr-pdf":
        return _run_batch(files, out_dir, "_ocr", ".pdf", ocr_pdf, options, progress)

    # 17-20: Security
    if tool_id == "encrypt-pdf":
        return _run_batch(files, out_dir, "_protected", ".pdf", encrypt_pdf, options, progress)

    if tool_id == "unlock-pdf":
        return _run_batch(files, out_dir, "_unlocked", ".pdf", unlock_pdf, options, progress)

    if tool_id == "watermark-pdf":
        return _run_batch(files, out_dir, "_watermarked", ".pdf", watermark_pdf, options, progress)

    if tool_id == "flatten-pdf":
        return _run_batch(files, out_dir, "_flattened", ".pdf", flatten_pdf, options, progress)

    # 21-25: Convert from PDF
    if tool_id == "pdf-to-word":
        return _run_batch(files, out_dir, "", ".docx", pdf_to_word, options, progress)

    if tool_id == "pdf-to-excel":
        ext = ".csv" if options.get("format", "xlsx").lower() == "csv" else ".xlsx"
        return _run_batch(files, out_dir, "", ext, pdf_to_excel, options, progress)

    if tool_id == "pdf-to-ppt":
        return _run_batch(files, out_dir, "", ".pptx", pdf_to_ppt, options, progress)

    if tool_id == "pdf-to-jpg":
        if len(files) == 1:
            return pdf_to_images(primary, out_dir, options, progress)
        outputs: list[str] = []
        for idx, f_str in enumerate(files):
            progress(int((idx / len(files)) * 90), f"Converting {Path(f_str).name}...")
            r = pdf_to_images(f_str, out_dir, {**options, "createZip": False}, noop_progress)
            outputs.extend(r.get("outputs", []))
        zip_path = str(make_zip([Path(p) for p in outputs], unique_path(out_dir / "pdf_images.zip"))) if options.get("createZip") else None
        progress(100, f"Exported {len(outputs)} images")
        return {"outputs": outputs, "zipPath": zip_path}

    if tool_id == "extract-text-from-pdf":
        return _run_batch(files, out_dir, "", ".txt", pdf_to_text, options, progress)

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
        progress(35, "Rendering HTML via Chromium print engine...")
        html_pdf_renderer(source_val, target, {**options, "isUrl": is_url})
        progress(100, "Converted HTML to PDF")
        return {"outputs": [str(target)], "outputSize": target.stat().st_size}

    if tool_id == "jpg-to-pdf":
        items = payload.get("items") or files
        target = single_out("images_to_pdf.pdf") if not options.get("separateFiles") else out_dir
        return images_to_pdf(items, target, options, progress)

    if tool_id == "word-to-pdf":
        def run_word(src: Path, dst: Path, opt: dict[str, Any], prog: ProgressCallback) -> dict[str, Any]:
            return word_to_pdf(src, dst, opt, html_pdf_renderer, prog)

        return _run_batch(files, out_dir, "", ".pdf", run_word, options, progress)

    # 29-43: Page Tools & Others
    if tool_id == "bates-numbering-pdf":
        target = single_out(f"{primary.stem}_bates.pdf") if len(files) == 1 else out_dir
        return bates_numbering(files, target, options, progress)

    if tool_id == "pdf-bookmarks":
        return edit_bookmarks(primary, single_out(f"{primary.stem}_bookmarked.pdf"), options, progress)

    if tool_id == "crop-pdf":
        return crop_pdf(primary, single_out(f"{primary.stem}_cropped.pdf"), options, progress)

    if tool_id == "edit-pdf-metadata":
        return edit_metadata(primary, single_out(f"{primary.stem}_metadata.pdf"), options, progress)

    if tool_id == "extract-images-from-pdf":
        return extract_images(primary, out_dir, options, progress)

    if tool_id == "flip-pdf":
        return _run_batch(files, out_dir, "_flipped", ".pdf", flip_pdf, options, progress)

    if tool_id == "grayscale-pdf":
        return _run_batch(files, out_dir, "_grayscale", ".pdf", grayscale_pdf, options, progress)

    if tool_id == "header-footer-pdf":
        return _run_batch(files, out_dir, "_hf", ".pdf", header_footer, options, progress)

    if tool_id == "n-up-pdf":
        return _run_batch(files, out_dir, "_nup", ".pdf", n_up_pdf, options, progress)

    if tool_id == "page-numbers-pdf":
        return _run_batch(files, out_dir, "_numbered", ".pdf", page_numbers, options, progress)

    if tool_id == "rename-pdf":
        return rename_pdf(files, out_dir, options, progress)

    if tool_id == "repair-pdf":
        return _run_batch(files, out_dir, "_repaired", ".pdf", repair_pdf, options, progress)

    if tool_id == "resize-pdf":
        return _run_batch(files, out_dir, "_resized", ".pdf", resize_pdf, options, progress)

    if tool_id == "rotate-pdf-pages":
        return rotate_pages(primary, single_out(f"{primary.stem}_rotated.pdf"), options, progress)

    if tool_id == "delete-pdf-annotations":
        return _run_batch(files, out_dir, "_clean_annots", ".pdf", remove_annotations, options, progress)

    raise ValueError(f"Unknown tool ID: {tool_id}")
