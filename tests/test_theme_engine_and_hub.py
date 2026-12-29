"""Unit tests for the Emerald-first Windows theme engine, synonym search, hub categories, and AppDataStore v1.4.0."""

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
    preset_or_default,
    validate_hex_error,
)


def test_preset_palette_has_8_emerald_default_and_passes_wcag_contrast() -> None:
    assert len(ACCENT_PRESETS) == 8
    assert ACCENT_PRESETS[0]["id"] == DEFAULT_PRESET_ID == "emerald"
    assert ACCENT_PRESETS[0]["hex"].upper() == DEFAULT_ACCENT_HEX == "#20BF91"
    # Legacy preset IDs upgrade cleanly
    assert preset_or_default("prism_blue")["id"] == "blue"

    for preset in ACCENT_PRESETS:
        for theme in ("light", "dark"):
            tokens = build_theme_tokens(preset["hex"], theme)
            surface = "#181C22" if theme == "dark" else "#FFFFFF"
            btn_ratio = contrast_ratio(tokens["onAccent"], tokens["accent"])
            surf_ratio = contrast_ratio(tokens["accent"], surface)
            cont_ratio = contrast_ratio(tokens["onAccentContainer"], tokens["accentContainer"])
            assert btn_ratio >= 4.5, f"{preset['id']} {theme} btn contrast {btn_ratio:.2f}"
            assert surf_ratio >= 3.5, f"{preset['id']} {theme} surf contrast {surf_ratio:.2f}"
            assert cont_ratio >= 4.5, f"{preset['id']} {theme} container contrast {cont_ratio:.2f}"


def test_extreme_custom_colors_are_auto_tuned() -> None:
    for extreme in ("#FFFFFF", "#000000", "#FFFF00", "#050505", "#FF00FF", "#121212"):
        for is_dark in (True, False):
            surf = "#181C22" if is_dark else "#FFFFFF"
            tuned = derive_accessible_accent(extreme, is_dark, surf)
            assert contrast_ratio(best_on_color(tuned), tuned) >= 4.5
            assert contrast_ratio(tuned, surf) >= 3.5


def test_hex_parsing_and_validation() -> None:
    assert parse_hex_color("#20bf91") == "#20BF91"
    assert parse_hex_color("2b9") == "#22BB99"
    assert parse_hex_color("#8020BF91") == "#20BF91"
    assert parse_hex_color("not-a-color") is None
    assert validate_hex_error("") is not None
    assert validate_hex_error("#ZZZ") is not None
    assert validate_hex_error("#20BF91") is None


def test_hsv_round_trip() -> None:
    for hex_in in ("#20BF91", "#3B82F6", "#E85D75", "#E5A93D", "#64748B"):
        h, s, v = hex_to_hsv(hex_in)
        assert hsv_to_hex(h, s, v) == hex_in


def test_all_43_tools_mapped_to_valid_hub_categories() -> None:
    assert len(TOOLS) == 43
    valid_ids = {c["id"] for c in HUB_CATEGORIES} - {"all", "favorites"}
    for tool in TOOLS:
        assert hub_category_for(tool["id"]) in valid_ids
    assert len(DEFAULT_QUICK_TOOL_IDS) == 6
    tool_ids = {t["id"] for t in TOOLS}
    assert all(qid in tool_ids for qid in DEFAULT_QUICK_TOOL_IDS)


def test_natural_language_synonym_search() -> None:
    cases = [
        ("Make a PDF smaller", "compress-pdf"),
        ("Combine documents", "merge-pdf"),
        ("Remove a page", "delete-pdf-pages"),
        ("Add a signature", "sign-pdf"),
        ("Export as an image", "pdf-to-jpg"),
        ("Lock document", "encrypt-pdf"),
    ]
    for query, expected_id in cases:
        results = search_tools(query)
        assert results, f"No results for {query}"
        assert results[0]["id"] == expected_id, f"{query} returned {results[0]['id']} instead of {expected_id}"


def test_store_recents_pins_history_and_reset_appearance(store: AppDataStore, tmp_path: Path) -> None:
    fake_pdf = tmp_path / "quarterly_report_2026_final_v2.pdf"
    fake_pdf.write_bytes(b"%PDF-1.4\n")
    renamed_pdf = tmp_path / "annual_report.pdf"

    recents = store.record_recent({"path": str(fake_pdf), "name": fake_pdf.name, "pageCount": 4, "sizeBytes": 1200}, "Opened")
    assert len(recents) == 1
    assert recents[0]["pageCount"] == 4

    pins_r = store.toggle_pin_recent(str(fake_pdf))
    assert str(fake_pdf) in pins_r
    assert store.toggle_pin_recent(str(fake_pdf)) == []

    hist = store.add_history({"toolId": "compress-pdf", "toolName": "Compress", "outputs": [str(fake_pdf)], "primaryOutput": str(fake_pdf), "primaryName": fake_pdf.name})
    store.rename_recent_path(str(fake_pdf), str(renamed_pdf), "annual_report.pdf")
    assert store.get_recents()[0]["name"] == "annual_report.pdf"
    assert store.get_history()[0]["primaryName"] == "annual_report.pdf"

    # Remove single history entry
    after_rm = store.remove_history_entry(hist[0]["timestamp"], str(renamed_pdf))
    assert after_rm == []

    store.record_recent_search("Make a PDF smaller")
    assert store.get_settings()["recentSearches"][0] == "Make a PDF smaller"

    favs = store.toggle_favorite_tool("compress-pdf")
    assert "compress-pdf" in favs
    pins = store.set_pinned_quick_tools(["compress-pdf", "merge-pdf", "invalid-id"])
    assert pins == ["compress-pdf", "merge-pdf"]

    store.update_settings({"themeMode": "light", "accentSource": "custom", "customAccentHex": "#3B82F6", "density": "compact", "sidebarCollapsed": True})
    reset = store.reset_appearance()
    assert reset["themeMode"] == "dark"
    assert reset["accentSource"] == "preset"
    assert reset["presetAccentId"] == "emerald"
    assert reset["customAccentHex"] == "#20BF91"
    assert reset["density"] == "comfortable"
    assert reset["sidebarCollapsed"] is False
    # Must preserve user data, recents, favorites, and quick actions
    assert len(store.get_recents()) == 1
    assert "compress-pdf" in store.get_settings()["favoriteToolIds"]
    assert store.get_settings()["pinnedQuickToolIds"] == ["compress-pdf", "merge-pdf"]
