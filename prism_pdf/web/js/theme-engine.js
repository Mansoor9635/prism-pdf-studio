/* Client-side WCAG-aware Theme Engine — Emerald-first identity (mirrors prism_pdf/theme_engine.py).
   Updates CSS custom properties instantaneously with zero flicker and zero dependencies. */

window.PrismThemeEngine = (() => {
  const DEFAULT_PRESET_ID = "emerald";
  const DEFAULT_ACCENT_HEX = "#20BF91";

  const DEFAULT_PRESETS = [
    { id: "emerald", name: "Emerald", hex: "#20BF91" },
    { id: "blue", name: "Blue", hex: "#3B82F6" },
    { id: "periwinkle", name: "Periwinkle", hex: "#6E85F7" },
    { id: "violet", name: "Violet", hex: "#8B5CF6" },
    { id: "rose", name: "Rose", hex: "#E85D75" },
    { id: "amber", name: "Amber", hex: "#E5A93D" },
    { id: "teal", name: "Teal", hex: "#14B8A6" },
    { id: "slate", name: "Slate", hex: "#64748B" },
  ];

  const LEGACY_MAP = {
    prism_blue: "blue",
    indigo: "periwinkle",
    purple: "violet",
    pink: "rose",
    coral: "amber",
    cyan: "teal",
  };

  const DYNAMIC_VARS = [
    "--accent",
    "--text-on-accent",
    "--accent-hover",
    "--accent-pressed",
    "--accent-container",
    "--on-accent-container",
    "--accent-soft",
    "--accent-border",
    "--accent-disabled",
    "--accent-ring",
    "--progress-track",
    "--nav-indicator",
    "--selection-bg",
    "--selection-line",
    "--search-hit-active-bg",
    "--surface-active",
  ];

  let presets = [...DEFAULT_PRESETS];

  function setPresets(list) {
    if (Array.isArray(list) && list.length >= 4) presets = list;
  }

  function getPresets() {
    return presets;
  }

  function presetOrDefault(id) {
    const key = LEGACY_MAP[String(id || "").toLowerCase()] || String(id || "").toLowerCase();
    return presets.find((p) => p.id === key) || presets[0];
  }

  function parseHexColor(raw) {
    if (raw === null || raw === undefined) return null;
    const clean = String(raw).trim().replace(/^#/, "").toUpperCase();
    if (!/^[0-9A-F]+$/.test(clean)) return null;
    if (clean.length === 3) return "#" + clean.split("").map((c) => c + c).join("");
    if (clean.length === 6) return "#" + clean;
    if (clean.length === 8) return "#" + clean.slice(2);
    return null;
  }

  function validateHexError(raw) {
    const trimmed = String(raw ?? "").trim();
    if (!trimmed) return "Enter a color code like #20BF91.";
    if (!parseHexColor(trimmed)) return "Enter a valid color code (for example #20BF91 or #2B9).";
    return null;
  }

  function hexToRgb(hex) {
    const n = parseHexColor(hex) || DEFAULT_ACCENT_HEX;
    return [
      parseInt(n.slice(1, 3), 16),
      parseInt(n.slice(3, 5), 16),
      parseInt(n.slice(5, 7), 16),
    ];
  }

  function rgbToHex(r, g, b) {
    const c = (v) => Math.max(0, Math.min(255, Math.round(v))).toString(16).padStart(2, "0").toUpperCase();
    return `#${c(r)}${c(g)}${c(b)}`;
  }

  function hexToRgba(hex, alpha) {
    const [r, g, b] = hexToRgb(hex);
    return `rgba(${r}, ${g}, ${b}, ${Math.max(0, Math.min(1, alpha)).toFixed(2)})`;
  }

  function relativeLuminance(hex) {
    const [r, g, b] = hexToRgb(hex);
    const ch = (v) => {
      const s = v / 255;
      return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    };
    return 0.2126 * ch(r) + 0.7152 * ch(g) + 0.0722 * ch(b);
  }

  function contrastRatio(fgHex, bgHex) {
    const l1 = relativeLuminance(fgHex);
    const l2 = relativeLuminance(bgHex);
    return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
  }

  function bestOnColor(bgHex) {
    return contrastRatio("#FFFFFF", bgHex) >= contrastRatio("#071C17", bgHex) ? "#FFFFFF" : "#071C17";
  }

  function hexToHsv(hex) {
    const [r, g, b] = hexToRgb(hex).map((v) => v / 255);
    const maxC = Math.max(r, g, b);
    const minC = Math.min(r, g, b);
    const delta = maxC - minC;
    let h = 0;
    if (delta >= 1e-5) {
      if (maxC === r) h = 60 * (((g - b) / delta) % 6);
      else if (maxC === g) h = 60 * (((b - r) / delta) + 2);
      else h = 60 * (((r - g) / delta) + 4);
    }
    if (h < 0) h += 360;
    return [h, maxC < 1e-5 ? 0 : delta / maxC, maxC];
  }

  function hsvToHex(hue, sat, val) {
    const h = ((hue % 360) + 360) % 360;
    const s = Math.max(0, Math.min(1, sat));
    const v = Math.max(0, Math.min(1, val));
    const c = v * s;
    const x = c * (1 - Math.abs(((h / 60) % 2) - 1));
    const m = v - c;
    let r1 = 0, g1 = 0, b1 = 0;
    if (h < 60) [r1, g1, b1] = [c, x, 0];
    else if (h < 120) [r1, g1, b1] = [x, c, 0];
    else if (h < 180) [r1, g1, b1] = [0, c, x];
    else if (h < 240) [r1, g1, b1] = [0, x, c];
    else if (h < 300) [r1, g1, b1] = [x, 0, c];
    else [r1, g1, b1] = [c, 0, x];
    return rgbToHex((r1 + m) * 255, (g1 + m) * 255, (b1 + m) * 255);
  }

  function blendHex(baseHex, targetHex, fraction) {
    const t = Math.max(0, Math.min(1, fraction));
    const [r1, g1, b1] = hexToRgb(baseHex);
    const [r2, g2, b2] = hexToRgb(targetHex);
    return rgbToHex(r1 + (r2 - r1) * t, g1 + (g2 - g1) * t, b1 + (b2 - b1) * t);
  }

  function deriveAccessibleAccent(seedHex, isDark, surfaceHex) {
    const [h, s, v] = hexToHsv(parseHexColor(seedHex) || DEFAULT_ACCENT_HEX);
    let candidate = isDark
      ? hsvToHex(h, Math.min(s, 0.88), Math.max(v, 0.72))
      : hsvToHex(h, Math.min(s, 0.92), Math.min(v, 0.66));

    let guard = 0;
    while (contrastRatio(candidate, surfaceHex) < 3.6 && guard < 12) {
      candidate = blendHex(candidate, isDark ? "#FFFFFF" : "#0A1412", 0.14);
      guard++;
    }
    if (contrastRatio(bestOnColor(candidate), candidate) < 4.5) {
      candidate = blendHex(candidate, isDark ? "#FFFFFF" : "#000000", 0.14);
    }
    return candidate;
  }

  function buildTokens(seedHex, effectiveTheme) {
    const isDark = effectiveTheme === "dark";
    const surfaceHex = isDark ? "#181C22" : "#FFFFFF";
    const normSeed = parseHexColor(seedHex) || DEFAULT_ACCENT_HEX;

    let accent, onAccent, accentHover, accentPressed, accentContainer, onContainer;
    if (isDark && normSeed === "#20BF91") {
      accent = "#20BF91";
      onAccent = "#071C17";
      accentHover = "#32CEA0";
      accentPressed = "#17A47C";
      accentContainer = "#173B34";
      onContainer = "#8BE7CB";
    } else if (!isDark && normSeed === "#20BF91") {
      accent = "#0B7A5A";
      onAccent = "#FFFFFF";
      accentHover = "#09664B";
      accentPressed = "#07523C";
      accentContainer = "#DFF3EC";
      onContainer = "#074734";
    } else {
      accent = deriveAccessibleAccent(normSeed, isDark, surfaceHex);
      onAccent = bestOnColor(accent);
      accentHover = blendHex(accent, isDark ? "#FFFFFF" : "#000000", 0.12);
      accentPressed = blendHex(accent, "#000000", isDark ? 0.14 : 0.20);
      accentContainer = blendHex(surfaceHex, accent, isDark ? 0.20 : 0.12);
      if (isDark) {
        const light = blendHex(accent, "#FFFFFF", 0.40);
        onContainer = contrastRatio(light, accentContainer) >= 4.5 ? light : "#F3F5F7";
      } else {
        let dark = blendHex(accent, "#071C17", 0.34);
        let guard = 0;
        while (contrastRatio(dark, accentContainer) < 4.5 && guard < 10) {
          dark = blendHex(dark, "#071C17", 0.18);
          guard++;
        }
        onContainer = dark;
      }
    }

    return {
      accent,
      onAccent,
      accentHover,
      accentPressed,
      accentContainer,
      onContainer,
      surfaceHex,
      accentSoft: hexToRgba(accent, isDark ? 0.16 : 0.10),
      accentBorder: hexToRgba(accent, isDark ? 0.50 : 0.44),
      accentDisabled: hexToRgba(accent, 0.36),
      accentRing: hexToRgba(accent, isDark ? 0.40 : 0.34),
      progressTrack: hexToRgba(accent, isDark ? 0.22 : 0.18),
      selectionBg: hexToRgba(accent, isDark ? 0.28 : 0.20),
      searchHitActiveBg: hexToRgba(accent, isDark ? 0.34 : 0.26),
    };
  }

  function resolveSeedHex(settings, windowsAccentHex) {
    const src = String(settings?.accentSource || "preset").toLowerCase();
    if (src === "system") return parseHexColor(windowsAccentHex) || DEFAULT_ACCENT_HEX;
    if (src === "custom") return parseHexColor(settings?.customAccentHex) || DEFAULT_ACCENT_HEX;
    return presetOrDefault(settings?.presetAccentId).hex;
  }

  function getActiveAccentLabel(settings, windowsAccentHex) {
    const src = String(settings?.accentSource || "preset").toLowerCase();
    if (src === "system") return windowsAccentHex ? `System (${parseHexColor(windowsAccentHex)})` : "System (fallback)";
    if (src === "custom") return `Custom (${parseHexColor(settings?.customAccentHex) || DEFAULT_ACCENT_HEX})`;
    return presetOrDefault(settings?.presetAccentId).name;
  }

  function applyPaletteToDocument(seedHex, effectiveTheme) {
    const root = document.documentElement;
    if (effectiveTheme === "high-contrast") {
      DYNAMIC_VARS.forEach((k) => root.style.removeProperty(k));
      return null;
    }
    const t = buildTokens(seedHex, effectiveTheme);
    root.style.setProperty("--accent", t.accent);
    root.style.setProperty("--text-on-accent", t.onAccent);
    root.style.setProperty("--accent-hover", t.accentHover);
    root.style.setProperty("--accent-pressed", t.accentPressed);
    root.style.setProperty("--accent-container", t.accentContainer);
    root.style.setProperty("--on-accent-container", t.onContainer);
    root.style.setProperty("--accent-soft", t.accentSoft);
    root.style.setProperty("--accent-border", t.accentBorder);
    root.style.setProperty("--accent-disabled", t.accentDisabled);
    root.style.setProperty("--accent-ring", t.accentRing);
    root.style.setProperty("--progress-track", t.progressTrack);
    root.style.setProperty("--nav-indicator", t.accentContainer);
    root.style.setProperty("--selection-bg", t.selectionBg);
    root.style.setProperty("--selection-line", t.accent);
    root.style.setProperty("--search-hit-active-bg", t.searchHitActiveBg);
    root.style.setProperty("--surface-active", t.accentContainer);
    return t;
  }

  return {
    DEFAULT_PRESET_ID,
    DEFAULT_ACCENT_HEX,
    setPresets,
    getPresets,
    presetOrDefault,
    parseHexColor,
    validateHexError,
    hexToRgb,
    rgbToHex,
    hexToRgba,
    relativeLuminance,
    contrastRatio,
    bestOnColor,
    hexToHsv,
    hsvToHex,
    blendHex,
    deriveAccessibleAccent,
    buildTokens,
    resolveSeedHex,
    getActiveAccentLabel,
    applyPaletteToDocument,
  };
})();
