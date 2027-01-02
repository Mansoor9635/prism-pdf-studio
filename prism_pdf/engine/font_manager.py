"""Windows local font registry, PDF embedded font extraction, and Sejda-compatible font matcher."""

from __future__ import annotations

import io
import re
import threading
from pathlib import Path
from typing import Any

import pymupdf
from fontTools.ttLib import TTFont

from .common import open_pdf_with_password

_FONTS_LOCK = threading.RLock()
_WIN_FONT_CATALOG: dict[str, dict[str, str]] | None = None
_WIN_FONT_BY_FILENAME: dict[str, Path] = {}

BASE14_MAP: dict[str, tuple[str, str, bool, bool]] = {
    "helvetica": ("Helvetica", "Arial", False, False),
    "helveticabold": ("Helvetica", "Arial", True, False),
    "helveticaoblique": ("Helvetica", "Arial", False, True),
    "helveticaitalic": ("Helvetica", "Arial", False, True),
    "helveticaboldoblique": ("Helvetica", "Arial", True, True),
    "helveticabolditalic": ("Helvetica", "Arial", True, True),
    "helv": ("Helvetica", "Arial", False, False),
    "hebo": ("Helvetica", "Arial", True, False),
    "heit": ("Helvetica", "Arial", False, True),
    "hebi": ("Helvetica", "Arial", True, True),
    "timesroman": ("Times-Roman", "Times New Roman", False, False),
    "times": ("Times-Roman", "Times New Roman", False, False),
    "timesbold": ("Times-Roman", "Times New Roman", True, False),
    "timesitalic": ("Times-Roman", "Times New Roman", False, True),
    "timesbolditalic": ("Times-Roman", "Times New Roman", True, True),
    "tiro": ("Times-Roman", "Times New Roman", False, False),
    "tibo": ("Times-Roman", "Times New Roman", True, False),
    "tiit": ("Times-Roman", "Times New Roman", False, True),
    "tibi": ("Times-Roman", "Times New Roman", True, True),
    "courier": ("Courier", "Courier New", False, False),
    "courierbold": ("Courier", "Courier New", True, False),
    "courieroblique": ("Courier", "Courier New", False, True),
    "courieritalic": ("Courier", "Courier New", False, True),
    "courierboldoblique": ("Courier", "Courier New", True, True),
    "courierbolditalic": ("Courier", "Courier New", True, True),
    "cour": ("Courier", "Courier New", False, False),
    "cobo": ("Courier", "Courier New", True, False),
    "coit": ("Courier", "Courier New", False, True),
    "cobi": ("Courier", "Courier New", True, True),
}

ALIAS_FAMILIES: dict[str, str] = {
    "arialmt": "Arial",
    "arial": "Arial",
    "liberationsans": "Arial",
    "arimo": "Arial",
    "timesnewromanpsmt": "Times New Roman",
    "timesnewromanps": "Times New Roman",
    "timesnewroman": "Times New Roman",
    "liberationserif": "Times New Roman",
    "tinos": "Times New Roman",
    "couriernewpsmt": "Courier New",
    "couriernewps": "Courier New",
    "couriernew": "Courier New",
    "liberationmono": "Courier New",
    "cousine": "Courier New",
    "calibri": "Calibri",
    "carlito": "Calibri",
    "cambria": "Cambria",
    "caladea": "Cambria",
    "segoeui": "Segoe UI",
    "selawik": "Segoe UI",
    "georgia": "Georgia",
    "dejavuserif": "Georgia",
    "verdana": "Verdana",
    "dejavusans": "Verdana",
    "lucidaconsole": "Lucida Console",
    "dejavusansmono": "Lucida Console",
    "trebuchetms": "Trebuchet MS",
    "firasans": "Trebuchet MS",
    "tahoma": "Tahoma",
    "consolas": "Consolas",
    "palatinolinotype": "Palatino Linotype",
    "palatino": "Palatino Linotype",
    "bookantiqua": "Palatino Linotype",
    "centurygothic": "Century Gothic",
    "impact": "Impact",
    "comicsansms": "Comic Sans MS",
}

POPULAR_BUILTINS = [
    {"id": "helv", "name": "Helvetica", "css": "'Helvetica', 'Arial', sans-serif", "kind": "builtin"},
    {"id": "Arial", "name": "Arial", "css": "'Arial', sans-serif", "kind": "builtin"},
    {"id": "tiro", "name": "Times-Roman", "css": "'Times New Roman', Times, serif", "kind": "builtin"},
    {"id": "Times New Roman", "name": "Times New Roman", "css": "'Times New Roman', serif", "kind": "builtin"},
    {"id": "cour", "name": "Courier", "css": "'Courier New', Courier, monospace", "kind": "builtin"},
    {"id": "Courier New", "name": "Courier New", "css": "'Courier New', monospace", "kind": "builtin"},
    {"id": "Calibri", "name": "Calibri", "css": "'Calibri', 'Segoe UI', sans-serif", "kind": "builtin"},
    {"id": "Cambria", "name": "Cambria", "css": "'Cambria', Georgia, serif", "kind": "builtin"},
    {"id": "Segoe UI", "name": "Segoe UI", "css": "'Segoe UI', sans-serif", "kind": "builtin"},
    {"id": "Georgia", "name": "Georgia", "css": "'Georgia', serif", "kind": "builtin"},
    {"id": "Verdana", "name": "Verdana", "css": "'Verdana', sans-serif", "kind": "builtin"},
    {"id": "Tahoma", "name": "Tahoma", "css": "'Tahoma', sans-serif", "kind": "builtin"},
    {"id": "Trebuchet MS", "name": "Trebuchet MS", "css": "'Trebuchet MS', sans-serif", "kind": "builtin"},
    {"id": "Consolas", "name": "Consolas", "css": "'Consolas', monospace", "kind": "builtin"},
    {"id": "Lucida Console", "name": "Lucida Console", "css": "'Lucida Console', monospace", "kind": "builtin"},
]

_STYLE_TOKENS = re.compile(
    r"(bolditalic|boldoblique|semibold|demibold|extrabold|ultrabold|black|heavy|"
    r"medium|regular|roman|book|normal|light|thin|bold|italic|oblique|slanted|psmt|mt|ps)$",
    re.IGNORECASE,
)


def strip_subset_prefix(name: str) -> tuple[str, bool]:
    """Strip 6-uppercase-letter subset prefix like 'ABCDEF+Roboto-Bold'."""
    if re.match(r"^[A-Z]{6}\+", name or ""):
        return name[7:], True
    return name or "", False


def _clean_key(s: str) -> str:
    return re.sub(r"[^a-z0-9]", "", (s or "").lower())


def _parse_registry_fonts() -> dict[str, dict[str, str]]:
    """Scan installed Windows TTF/OTF fonts grouped by family -> {regular, bold, italic, bold_italic}."""
    global _WIN_FONT_CATALOG, _WIN_FONT_BY_FILENAME
    with _FONTS_LOCK:
        if _WIN_FONT_CATALOG is not None:
            return _WIN_FONT_CATALOG

        fonts_dir = Path(r"C:\Windows\Fonts")
        catalog: dict[str, dict[str, str]] = {}
        by_file: dict[str, Path] = {}

        def register_entry(reg_name: str, file_path: Path) -> None:
            if not file_path.exists() or file_path.suffix.lower() not in {".ttf", ".otf"}:
                return
            by_file[file_path.name.lower()] = file_path
            clean = re.sub(r"\s*\((TrueType|OpenType|All res)\)\s*$", "", reg_name, flags=re.IGNORECASE).strip()
            if "&" in clean:
                clean = clean.split("&")[0].strip()
            low = clean.lower()
            is_bold = any(w in low for w in (" bold", " semibold", " demibold", " extrabold", " black", " heavy"))
            is_italic = any(w in low for w in (" italic", " oblique", " slanted"))
            family = re.sub(
                r"\s+(Regular|Bold|Italic|Oblique|Semibold|SemiBold|Light|Medium|Black|Thin|Heavy|Condensed|Narrow|MT|PS)+$",
                "",
                clean,
                flags=re.IGNORECASE,
            ).strip()
            if not family:
                family = clean

            slot = "bold_italic" if (is_bold and is_italic) else ("bold" if is_bold else ("italic" if is_italic else "regular"))
            bucket = catalog.setdefault(family, {})
            if slot not in bucket:
                bucket[slot] = str(file_path)

        try:
            import winreg
            for root_key in (winreg.HKEY_LOCAL_MACHINE, winreg.HKEY_CURRENT_USER):
                try:
                    with winreg.OpenKey(root_key, r"SOFTWARE\Microsoft\Windows NT\CurrentVersion\Fonts") as k:
                        idx = 0
                        while True:
                            try:
                                name, val, _ = winreg.EnumValue(k, idx)
                                idx += 1
                                p = Path(str(val))
                                if not p.is_absolute():
                                    p = fonts_dir / p
                                register_entry(name, p)
                            except OSError:
                                break
                except OSError:
                    pass
        except Exception:
            pass

        # Fallback explicit standard Windows fonts if registry lacked anything
        known_defaults = {
            "Arial": ("arial.ttf", "arialbd.ttf", "ariali.ttf", "arialbi.ttf"),
            "Times New Roman": ("times.ttf", "timesbd.ttf", "timesi.ttf", "timesbi.ttf"),
            "Courier New": ("cour.ttf", "courbd.ttf", "couri.ttf", "courbi.ttf"),
            "Calibri": ("calibri.ttf", "calibrib.ttf", "calibrii.ttf", "calibriz.ttf"),
            "Cambria": ("cambria.ttc" if (fonts_dir / "cambria.ttc").exists() else "cambriab.ttf", "cambriab.ttf", "cambriai.ttf", "cambriaz.ttf"),
            "Consolas": ("consola.ttf", "consolab.ttf", "consolai.ttf", "consolaz.ttf"),
            "Georgia": ("georgia.ttf", "georgiab.ttf", "georgiai.ttf", "georgiaz.ttf"),
            "Segoe UI": ("segoeui.ttf", "segoeuib.ttf", "segoeuii.ttf", "segoeuiz.ttf"),
            "Tahoma": ("tahoma.ttf", "tahomabd.ttf", "tahoma.ttf", "tahomabd.ttf"),
            "Trebuchet MS": ("trebuc.ttf", "trebucbd.ttf", "trebucit.ttf", "trebucbi.ttf"),
            "Verdana": ("verdana.ttf", "verdanab.ttf", "verdanai.ttf", "verdanaz.ttf"),
        }
        for fam, (reg, bld, itl, bi) in known_defaults.items():
            bucket = catalog.setdefault(fam, {})
            for slot, fname in (("regular", reg), ("bold", bld), ("italic", itl), ("bold_italic", bi)):
                p = fonts_dir / fname
                if slot not in bucket and p.exists():
                    bucket[slot] = str(p)
                    by_file[p.name.lower()] = p

        _WIN_FONT_CATALOG = catalog
        _WIN_FONT_BY_FILENAME = by_file
        return catalog


def list_windows_font_families() -> list[dict[str, Any]]:
    """Return sorted list of locally installed Windows font families for 'More Fonts...'."""
    cat = _parse_registry_fonts()
    out = []
    for fam in sorted(cat.keys(), key=lambda s: s.lower()):
        slots = cat[fam]
        reg = slots.get("regular") or next(iter(slots.values()), "")
        if not reg:
            continue
        out.append({
            "name": fam,
            "file": Path(reg).name,
            "css": f"'{fam}', sans-serif",
            "hasBold": "bold" in slots,
            "hasItalic": "italic" in slots,
        })
    return out


def get_windows_font_path(family_or_id: str, bold: bool = False, italic: bool = False) -> str | None:
    """Find best matching .ttf/.otf file on Windows for family + bold/italic."""
    cat = _parse_registry_fonts()
    key = _clean_key(family_or_id)

    # Map Base-14 & aliases to Windows families
    if key in BASE14_MAP:
        _disp, fam_name, b_def, i_def = BASE14_MAP[key]
        bold = bold or b_def
        italic = italic or i_def
    elif key in ALIAS_FAMILIES:
        fam_name = ALIAS_FAMILIES[key]
    else:
        fam_name = family_or_id

    bucket = cat.get(fam_name)
    if not bucket:
        norm_lookup = {_clean_key(k): v for k, v in cat.items()}
        bucket = norm_lookup.get(_clean_key(fam_name))
    if not bucket:
        bucket = cat.get("Segoe UI") or cat.get("Arial")
    if not bucket:
        return None

    if bold and italic and "bold_italic" in bucket:
        return bucket["bold_italic"]
    if bold and "bold" in bucket:
        return bucket["bold"]
    if italic and "italic" in bucket:
        return bucket["italic"]
    return bucket.get("regular") or next(iter(bucket.values()), None)


def get_windows_font_bytes(filename: str) -> bytes | None:
    _parse_registry_fonts()
    p = _WIN_FONT_BY_FILENAME.get((filename or "").lower())
    if p and p.exists():
        return p.read_bytes()
    return None


def inspect_document_fonts(doc: pymupdf.Document) -> list[dict[str, Any]]:
    """Inspect all fonts across a PDF document, extracting embedded TTF/OTF metadata when present."""
    seen_xrefs: set[int] = set()
    doc_fonts: list[dict[str, Any]] = []
    for pno in range(min(50, len(doc))):
        for item in doc[pno].get_fonts(full=True):
            xref = int(item[0])
            ext = str(item[1] or "")
            ftype = str(item[2] or "")
            raw_name = str(item[3] or "")
            if xref in seen_xrefs or not raw_name:
                continue
            seen_xrefs.add(xref)
            clean_name, is_subset = strip_subset_prefix(raw_name)
            can_web_load = False
            font_bytes_len = 0
            has_cmap = False
            if ext in {"ttf", "otf"}:
                try:
                    _fn, _ext, _st, buf = doc.extract_font(xref)
                    if buf and len(buf) > 100:
                        font_bytes_len = len(buf)
                        tt = TTFont(io.BytesIO(buf), lazy=True)
                        cmap = tt.getBestCmap()
                        tt.close()
                        has_cmap = bool(cmap)
                        can_web_load = has_cmap
                except Exception:
                    pass
            doc_fonts.append({
                "xref": xref,
                "rawName": raw_name,
                "name": clean_name,
                "ext": ext,
                "type": ftype,
                "isSubset": is_subset or (ext in {"ttf", "otf"} and not has_cmap),
                "canWebLoad": can_web_load,
                "bytesLen": font_bytes_len,
                "cssFamily": f"prism_doc_f_{xref}" if can_web_load else None,
            })
    return doc_fonts


def resolve_span_font(
    raw_pdf_font: str,
    flags: int,
    doc_fonts: list[dict[str, Any]],
) -> dict[str, Any]:
    """Identify the PDF span's font family, style flags, CSS stack, and save target."""
    clean_name, is_subset = strip_subset_prefix(raw_pdf_font)
    k = _clean_key(clean_name)

    bold = bool(flags & 16) or any(t in clean_name.lower() for t in ("bold", "black", "heavy", "demi", "semi"))
    italic = bool(flags & 2) or any(t in clean_name.lower() for t in ("italic", "oblique", "slant"))

    # Match against embedded document font table
    matched_doc_font = None
    for df in doc_fonts:
        if df["rawName"] == raw_pdf_font or _clean_key(df["name"]) == k:
            matched_doc_font = df
            break

    # Strip trailing style words to get base family key
    base_str = clean_name.split(",")[0].strip()
    while True:
        new_base = re.sub(r"[-_ ]+", "", base_str)
        stripped = _STYLE_TOKENS.sub("", new_base)
        if stripped == new_base or len(stripped) < 2:
            break
        base_str = stripped
    base_key = _clean_key(base_str)

    if k in BASE14_MAP:
        disp_name, sys_fam, b_def, i_def = BASE14_MAP[k]
        bold = bold or b_def
        italic = italic or i_def
        font_id = "helv" if disp_name == "Helvetica" else ("tiro" if disp_name == "Times-Roman" else "cour")
        css_stack = (
            f"'{disp_name}', '{sys_fam}', sans-serif" if font_id == "helv"
            else (f"'{sys_fam}', Times, serif" if font_id == "tiro" else "'Courier New', Courier, monospace")
        )
        return {
            "displayName": disp_name,
            "fontId": font_id,
            "systemFamily": sys_fam,
            "cssFamily": css_stack,
            "bold": bold,
            "italic": italic,
            "docFontXref": matched_doc_font["xref"] if (matched_doc_font and matched_doc_font["canWebLoad"]) else None,
            "isEmbedded": bool(matched_doc_font and matched_doc_font["canWebLoad"]),
            "isSubset": is_subset,
        }

    # Check known PDF -> Windows aliases (Arial, Times New Roman, Calibri, Segoe UI, Georgia...)
    sys_fam = ALIAS_FAMILIES.get(k) or ALIAS_FAMILIES.get(base_key)
    if not sys_fam:
        # Check directly in Windows installed fonts
        cat = _parse_registry_fonts()
        norm_cat = {_clean_key(fam): fam for fam in cat.keys()}
        sys_fam = norm_cat.get(k) or norm_cat.get(base_key)

    disp_name = sys_fam or re.sub(r"[-_](Bold|Italic|Oblique|Regular|Medium|SemiBold|Light).*$", "", clean_name, flags=re.IGNORECASE) or clean_name
    font_id = sys_fam or (f"doc_xref_{matched_doc_font['xref']}" if matched_doc_font else "Arial")

    css_parts = []
    if matched_doc_font and matched_doc_font["canWebLoad"]:
        css_parts.append(f"'{matched_doc_font['cssFamily']}'")
    if sys_fam:
        css_parts.append(f"'{sys_fam}'")
    css_parts.append(f"'{disp_name}'")
    css_parts.append("serif" if (flags & 2 or "serif" in clean_name.lower() or "times" in k) else ("monospace" if (flags & 1 or "mono" in clean_name.lower() or "cour" in k) else "sans-serif"))

    return {
        "displayName": disp_name,
        "fontId": font_id,
        "systemFamily": sys_fam or ("Times New Roman" if (flags & 2) else ("Courier New" if (flags & 1) else "Arial")),
        "cssFamily": ", ".join(css_parts),
        "bold": bold,
        "italic": italic,
        "docFontXref": matched_doc_font["xref"] if (matched_doc_font and matched_doc_font["canWebLoad"]) else None,
        "isEmbedded": bool(matched_doc_font and matched_doc_font["canWebLoad"]),
        "isSubset": is_subset,
    }


def extract_pdf_font_bytes(doc_path: str | Path, xref: int) -> tuple[bytes, str] | None:
    """Extract embedded font binary & mime type from PDF xref."""
    doc = open_pdf_with_password(doc_path)
    try:
        _name, ext, _subtype, buf = doc.extract_font(int(xref))
        if not buf:
            return None
        mime = "font/otf" if ext == "otf" else "font/ttf"
        return bytes(buf), mime
    finally:
        doc.close()


def font_bytes_support_text(font_bytes: bytes, text: str) -> bool:
    """Check via fontTools whether every non-whitespace glyph in text exists in the font's cmap."""
    try:
        tt = TTFont(io.BytesIO(font_bytes), lazy=True)
        cmap = tt.getBestCmap()
        tt.close()
        if not cmap:
            return False
        for ch in text:
            if ch.isspace():
                continue
            if ord(ch) not in cmap:
                return False
        return True
    except Exception:
        return False
