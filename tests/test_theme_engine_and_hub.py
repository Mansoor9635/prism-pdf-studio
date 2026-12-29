"""Unit tests for the Windows custom theme engine, synonym search, hub categories, and AppDataStore v1.3.0."""

from __future__ import annotations

from pathlib import Path

from prism_pdf.catalog import (
    DEFAULT_QUICK_TOOL_IDS,
    HUB_CATEGORIES,
    TOOLS,
    hub_category_for,
    search_tools,
)
from prism_pdf.engine.common import AppDataStore
from prism_pdf.theme_engine import (
    ACCENT_PRESETS,
    DEFAULT_ACCENT_HEX,
    DEFAULT_PRESET_ID,
    best_on_color,
    build_theme_tokens,
    contrast_ratio,
    derive_accessible_accent,
    hex_to_hsv,
    hsv_to_hex,
    parse_hex_color,
    validate_hex_error,
)


def test_preset_palette_has_12_and_passes_wcag_contrast() -> None:
    assert len(ACCENT_PRESETS) == 12
    assert ACCENT_PRESETS[0]["id"] == DEFAULT_PRESET_ID
    assert ACCENT_PRESETS[0]["hex"].upper() == DEFAULT_ACCENT_HEX.upper()

    for preset in ACCENT_PRESETS:
        for theme in ("light", "dark"):
            tokens = build_theme_tokens(preset["hex"], theme)
            surface = "#1A1E24" if theme == "dark" else "#FFFFFF"
            btn_ratio = contrast_ratio(tokens["onAccent"], tokens["accent"])
            surf_ratio = contrast_ratio(tokens["accent"], surface)
            cont_ratio = contrast_ratio(tokens["onAccentContainer"], tokens["accentContainer"])
            assert btn_ratio >= 4.5, f"{preset['id']} {theme} btn contrast {btn_ratio:.2f}"
            assert surf_ratio >= 3.5, f"{preset['id']} {theme} surf contrast {surf_ratio:.2f}"
            assert cont_ratio >= 4.5, f"{preset['id']} {theme} container contrast {cont_ratio:.2f}"


def test_extreme_custom_colors_are_auto_tuned() -> None:
    for extreme in ("#FFFFFF", "#000000", "#FFFF00", "#050505", "#FF00FF", "#121212"):
        for is_dark in (True, False):
            surf = "#1A1E24" if is_dark else "#FFFFFF"
            tuned = derive_accessible_accent(extreme, is_dark, surf)
            assert contrast_ratio(best_on_color(tuned), tuned) >= 4.5
            assert contrast_ratio(tuned, surf) >= 3.5


def test_hex_parsing_and_validation() -> None:
    assert parse_hex_color("#509cf8") == "#509CF8"
    assert parse_hex_color("59f") == "#5599FF"
    assert parse_hex_color("#8010B981") == "#10B981"
    assert parse_hex_color("not-a-color") is None
    assert validate_hex_error("") is not None
    assert validate_hex_error("#ZZZ") is not None
    assert validate_hex_error("#10B981") is None


def test_hsv_round_trip() -> None:
    for hex_in in ("#509CF8", "#10B981", "#F43F5E", "#F59E0B", "#64748B"):
        h, s, v = hex_to_hsv(hex_in)
        hex_out = hsv_to_hex(h, s, v)
        assert hex_out == hex_in, f"{hex_in} -> ({h},{s},{v}) -> {hex_out}"


def test_all_43_tools_mapped_to_valid_hub_categories() -> None:
    assert len(TOOLS) == 43
    valid_ids = {c["id"] for c in HUB_CATEGORIES} - {"all", "favorites"}
    for tool in TOOLS:
        assert hub_category_for(tool["id"]) in valid_ids
    assert len(DEFAULT_QUICK_TOOL_IDS) == 7
    tool_ids = {t["id"] for t in TOOLS}
    assert all(qid in tool_ids for qid in DEFAULT_QUICK_TOOL_IDS)


def test_synonym_search_matches_expected_tools() -> None:
    cases = [
        ("Reduce size", "compress-pdf"),
        ("Combine PDFs", "merge-pdf"),
        ("Remove pages", "delete-pdf-pages"),
        ("Add signature", "sign-pdf"),
        ("Pictures to PDF", "jpg-to-pdf"),
        ("Lock document", "encrypt-pdf"),
    ]
    for query, expected_id in cases:
        results = search_tools(query)
        assert results, f"No results for {query}"
        assert results[0]["id"] == expected_id, f"{query} returned {results[0]['id']} instead of {expected_id}"


def test_store_recents_pins_favorites_and_reset_appearance(store: AppDataStore, tmp_path: Path) -> None:
    fake_pdf = tmp_path / "report.pdf"
    fake_pdf.write_bytes(b"%PDF-1.4\n")
    renamed_pdf = tmp_path / "annual_report.pdf"

    recents = store.record_recent({"path": str(fake_pdf), "name": "report.pdf", "pageCount": 4, "sizeBytes": 1200}, "Opened")
    assert len(recents) == 1
    assert recents[0]["pageCount"] == 4

    store.add_history({"toolId": "compress-pdf", "toolName": "Compress", "outputs": [str(fake_pdf)], "primaryOutput": str(fake_pdf), "primaryName": "report.pdf"})
    store.rename_recent_path(str(fake_pdf), str(renamed_pdf), "annual_report.pdf")
    assert store.get_recents()[0]["name"] == "annual_report.pdf"
    assert store.get_history()[0]["primaryName"] == "annual_report.pdf"

    store.record_recent_search("Reduce size")
    assert store.get_settings()["recentSearches"][0] == "Reduce size"

    favs = store.toggle_favorite_tool("compress-pdf")
    assert "compress-pdf" in favs
    pins = store.set_pinned_quick_tools(["compress-pdf", "merge-pdf", "invalid-id"])
    assert pins == ["compress-pdf", "merge-pdf"]

    store.update_settings({"themeMode": "dark", "accentSource": "custom", "customAccentHex": "#10B981"})
    reset = store.reset_appearance()
    assert reset["themeMode"] == "system"
    assert reset["accentSource"] == "preset"
    assert reset["presetAccentId"] == DEFAULT_PRESET_ID
    assert reset["customAccentHex"] == DEFAULT_ACCENT_HEX
    # Must NOT wipe history, recents, favorites, or quick tools
    assert len(store.get_recents()) == 1
    assert len(store.get_history()) == 1
    assert "compress-pdf" in store.get_settings()["favoriteToolIds"]
    assert store.get_settings()["pinnedQuickToolIds"] == ["compress-pdf", "merge-pdf"]

    rem = store.remove_recent(str(renamed_pdf))
    assert rem == []
