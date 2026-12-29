"""Centralized WCAG-aware theme engine, preset palette, HSV/hex utilities & Windows accent reader.

Mirrors the Android `ThemeEngine.kt` math so both desktop and mobile share identical
preset colors, tonal derivation, and accessibility guarantees (zero extra dependencies).
"""

from __future__ import annotations

import math
import re
import sys
from typing import Any

DEFAULT_PRESET_ID = "prism_blue"
DEFAULT_ACCENT_HEX = "#509CF8"

ACCENT_PRESETS: list[dict[str, str]] = [
    {"id": "prism_blue", "name": "Prism Blue", "hex": "#509CF8"},
    {"id": "indigo", "name": "Indigo", "hex": "#6366F1"},
    {"id": "purple", "name": "Purple", "hex": "#8B5CF6"},
    {"id": "violet", "name": "Violet", "hex": "#A855F7"},
    {"id": "pink", "name": "Pink", "hex": "#EC4899"},
    {"id": "rose", "name": "Rose", "hex": "#F43F5E"},
    {"id": "coral", "name": "Coral", "hex": "#F97316"},
    {"id": "amber", "name": "Amber", "hex": "#F59E0B"},
    {"id": "emerald", "name": "Emerald", "hex": "#10B981"},
    {"id": "teal", "name": "Teal", "hex": "#14B8A6"},
    {"id": "cyan", "name": "Cyan", "hex": "#06B6D4"},
    {"id": "slate", "name": "Slate", "hex": "#64748B"},
]

PRESET_BY_ID: dict[str, dict[str, str]] = {p["id"]: p for p in ACCENT_PRESETS}
_HEX_RE = re.compile(r"^[0-9A-F]+$")


def preset_or_default(preset_id: str | None) -> dict[str, str]:
    return PRESET_BY_ID.get(str(preset_id or ""), ACCENT_PRESETS[0])


def parse_hex_color(raw: str | None) -> str | None:
    """Parse `#RGB`, `RGB`, `#RRGGBB`, `RRGGBB`, or `#AARRGGBB` to canonical `#RRGGBB`."""
    if raw is None:
        return None
    clean = str(raw).strip().lstrip("#").upper()
    if not clean or not _HEX_RE.match(clean):
        return None
    if len(clean) == 3:
        clean = "".join(ch * 2 for ch in clean)
    elif len(clean) == 8:
        clean = clean[2:]
    elif len(clean) != 6:
        return None
    return f"#{clean}"


def validate_hex_error(raw: str | None) -> str | None:
    trimmed = str(raw or "").strip()
    if not trimmed:
        return "Enter a color code like #509CF8."
    if parse_hex_color(trimmed) is None:
        return "Enter a valid color code (e.g. #509CF8 or #59F)."
    return None


def hex_to_rgb(hex_color: str) -> tuple[int, int, int]:
    norm = parse_hex_color(hex_color) or DEFAULT_ACCENT_HEX
    return int(norm[1:3], 16), int(norm[3:5], 16), int(norm[5:7], 16)


def rgb_to_hex(r: int, g: int, b: int) -> str:
    return f"#{max(0, min(255, int(r))):02X}{max(0, min(255, int(g))):02X}{max(0, min(255, int(b))):02X}"


def hex_to_rgba(hex_color: str, alpha: float) -> str:
    r, g, b = hex_to_rgb(hex_color)
    a = max(0.0, min(1.0, float(alpha)))
    return f"rgba({r}, {g}, {b}, {a:.2f})"


def relative_luminance(hex_color: str) -> float:
    r, g, b = hex_to_rgb(hex_color)

    def chan(v: int) -> float:
        s = v / 255.0
        return s / 12.92 if s <= 0.03928 else math.pow((s + 0.055) / 1.055, 2.4)

    return 0.2126 * chan(r) + 0.7152 * chan(g) + 0.0722 * chan(b)


def contrast_ratio(fg_hex: str, bg_hex: str) -> float:
    l1 = relative_luminance(fg_hex)
    l2 = relative_luminance(bg_hex)
    lighter = max(l1, l2)
    darker = min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)


def best_on_color(bg_hex: str) -> str:
    white = "#FFFFFF"
    black = "#000000"
    return white if contrast_ratio(white, bg_hex) >= contrast_ratio(black, bg_hex) else black


def hex_to_hsv(hex_color: str) -> tuple[float, float, float]:
    r, g, b = [c / 255.0 for c in hex_to_rgb(hex_color)]
    max_c = max(r, g, b)
    min_c = min(r, g, b)
    delta = max_c - min_c
    if delta < 1e-5:
        h = 0.0
    elif max_c == r:
        h = 60.0 * (((g - b) / delta) % 6.0)
    elif max_c == g:
        h = 60.0 * (((b - r) / delta) + 2.0)
    else:
        h = 60.0 * (((r - g) / delta) + 4.0)
    if h < 0:
        h += 360.0
    s = 0.0 if max_c < 1e-5 else delta / max_c
    return h, max(0.0, min(1.0, s)), max(0.0, min(1.0, max_c))


def hsv_to_hex(hue: float, sat: float, val: float) -> str:
    h = ((hue % 360.0) + 360.0) % 360.0
    s = max(0.0, min(1.0, sat))
    v = max(0.0, min(1.0, val))
    c = v * s
    x = c * (1.0 - abs(((h / 60.0) % 2.0) - 1.0))
    m = v - c
    if h < 60:
        r1, g1, b1 = c, x, 0.0
    elif h < 120:
        r1, g1, b1 = x, c, 0.0
    elif h < 180:
        r1, g1, b1 = 0.0, c, x
    elif h < 240:
        r1, g1, b1 = 0.0, x, c
    elif h < 300:
        r1, g1, b1 = x, 0.0, c
    else:
        r1, g1, b1 = c, 0.0, x
    return rgb_to_hex(round((r1 + m) * 255), round((g1 + m) * 255), round((b1 + m) * 255))


def blend_hex(base_hex: str, target_hex: str, fraction: float) -> str:
    t = max(0.0, min(1.0, float(fraction)))
    r1, g1, b1 = hex_to_rgb(base_hex)
    r2, g2, b2 = hex_to_rgb(target_hex)
    return rgb_to_hex(
        round(r1 + (r2 - r1) * t),
        round(g1 + (g2 - g1) * t),
        round(b1 + (b2 - b1) * t),
    )


def derive_accessible_accent(seed_hex: str, is_dark: bool, surface_hex: str) -> str:
    """Tune an arbitrary seed accent so it stays readable against the active surface and button text."""
    h, s, v = hex_to_hsv(parse_hex_color(seed_hex) or DEFAULT_ACCENT_HEX)
    if is_dark:
        candidate = hsv_to_hex(h, min(s, 0.88), max(v, 0.72))
    else:
        candidate = hsv_to_hex(h, min(s, 0.95), min(v, 0.78))

    guard = 0
    while contrast_ratio(candidate, surface_hex) < 3.6 and guard < 12:
        candidate = blend_hex(candidate, "#FFFFFF" if is_dark else "#0A0F18", 0.14)
        guard += 1

    if contrast_ratio(best_on_color(candidate), candidate) < 4.5:
        candidate = blend_hex(candidate, "#FFFFFF" if is_dark else "#000000", 0.12)
    return candidate


def build_theme_tokens(seed_hex: str, theme: str = "dark") -> dict[str, str]:
    """Generate tonal CSS custom property tokens for `light` or `dark` theme."""
    is_dark = theme == "dark"
    surface_hex = "#1A1E24" if is_dark else "#FFFFFF"
    accent = derive_accessible_accent(seed_hex, is_dark=is_dark, surface_hex=surface_hex)
    on_accent = best_on_color(accent)
    accent_hover = blend_hex(accent, "#FFFFFF" if is_dark else "#000000", 0.10)
    accent_pressed = blend_hex(accent, "#FFFFFF" if is_dark else "#000000", 0.18)
    accent_container = blend_hex(surface_hex, accent, 0.22 if is_dark else 0.12)

    if is_dark:
        cand_on_cont = blend_hex(accent, "#FFFFFF", 0.35)
        on_container = cand_on_cont if contrast_ratio(cand_on_cont, accent_container) >= 4.5 else "#F1F5F9"
    else:
        cand_on_cont = blend_hex(accent, "#0A0F18", 0.30)
        guard = 0
        while contrast_ratio(cand_on_cont, accent_container) < 4.5 and guard < 10:
            cand_on_cont = blend_hex(cand_on_cont, "#0A0F18", 0.18)
            guard += 1
        on_container = cand_on_cont

    return {
        "accent": accent,
        "onAccent": on_accent,
        "accentHover": accent_hover,
        "accentPressed": accent_pressed,
        "accentContainer": accent_container,
        "onAccentContainer": on_container,
        "accentSoft": hex_to_rgba(accent, 0.20 if is_dark else 0.12),
        "accentRing": hex_to_rgba(accent, 0.42 if is_dark else 0.35),
        "accentBorder": hex_to_rgba(accent, 0.55 if is_dark else 0.45),
        "accentDisabled": hex_to_rgba(accent, 0.38),
        "progressTrack": hex_to_rgba(accent, 0.24 if is_dark else 0.18),
        "selectionBg": hex_to_rgba(accent, 0.30 if is_dark else 0.22),
        "selectionLine": accent,
        "searchHitActiveBg": hex_to_rgba(accent, 0.36 if is_dark else 0.28),
        "surfaceActive": accent_container,
    }


def get_windows_accent_color() -> str | None:
    """Read the user's Windows DWM accent color from HKCU if available."""
    if sys.platform != "win32":
        return None
    try:
        import winreg

        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, r"SOFTWARE\Microsoft\Windows\DWM") as key:
            val, _typ = winreg.QueryValueEx(key, "AccentColor")
            if isinstance(val, int):
                # Windows DWORD AccentColor is ABGR (0xAABBGGRR)
                r = val & 0xFF
                g = (val >> 8) & 0xFF
                b = (val >> 16) & 0xFF
                return rgb_to_hex(r, g, b)
    except Exception:
        return None
    return None


def resolve_seed_hex(settings: dict[str, Any], system_accent: str | None = None) -> str:
    src = str(settings.get("accentSource") or "preset").lower()
    if src == "system":
        return parse_hex_color(system_accent) or DEFAULT_ACCENT_HEX
    if src == "custom":
        return parse_hex_color(settings.get("customAccentHex")) or DEFAULT_ACCENT_HEX
    return preset_or_default(settings.get("presetAccentId"))["hex"]
