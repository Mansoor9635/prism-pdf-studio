/* Fluent System Icons helper + declarative option schemas for all 43 tools */

window.PrismCatalogUI = (() => {
  function iconSvg(name, size = 16, color = "currentColor") {
    const reg = window.FLUENT_ICONS_20 || {};
    const inner = reg[name] || reg.file || `<rect x="4" y="3" width="12" height="14" rx="2"/>`;
    return `<svg viewBox="0 0 20 20" width="${size}" height="${size}" fill="${color}" style="flex-shrink:0;" aria-hidden="true">${inner}</svg>`;
  }

  /* Declarative options schemas for standard & batch tools */
  const TOOL_SCHEMAS = {
    "compress-pdf": {
      cta: "Compress PDF",
      fields: [
        { key: "quality", label: "Image Quality", type: "radio", default: "medium", options: [
          { value: "medium", label: "Medium (65%)" },
          { value: "good", label: "Good (80%)" },
          { value: "best", label: "Best (92%)" },
        ]},
        { key: "ppi", label: "Image Resolution (PPI)", type: "select", default: 144, options: [
          { value: 72, label: "72 ppi (Screen / Smallest)" },
          { value: 100, label: "100 ppi" },
          { value: 144, label: "144 ppi (Recommended)" },
          { value: 200, label: "200 ppi" },
          { value: 300, label: "300 ppi (Print)" },
          { value: 0, label: "Keep Original" },
        ]},
        { key: "grayscale", label: "Convert images to grayscale", type: "checkbox", default: false },
        { key: "discardMultimedia", label: "Discard multimedia & metadata", type: "checkbox", default: true },
        { key: "optimizeFonts", label: "Optimize & subset fonts", type: "checkbox", default: true },
        { key: "keepColorFidelity", label: "Keep lossless color fidelity", type: "checkbox", default: false },
      ],
    },
    "deskew-pdf": {
      cta: "Straighten / Deskew PDF",
      fields: [
        { key: "dpi", label: "Analysis DPI", type: "select", default: 180, options: [
          { value: 150, label: "150 dpi (Fast)" },
          { value: 180, label: "180 dpi (Balanced)" },
          { value: 250, label: "250 dpi (High Precision)" },
        ]},
        { key: "minAngle", label: "Minimum Angle Threshold (°)", type: "number", default: 0.2, step: 0.1, min: 0.05, max: 5 },
        { key: "pages", label: "Pages", type: "text", default: "all", placeholder: "all, or e.g. 1-4, 7" },
      ],
    },
    "ocr-pdf": {
      cta: "Run Offline OCR",
      fields: [
        { key: "dpi", label: "Recognition DPI", type: "select", default: 200, options: [
          { value: 150, label: "150 dpi (Fast)" },
          { value: 200, label: "200 dpi (Recommended)" },
          { value: 280, label: "280 dpi (Dense small print)" },
        ]},
        { key: "pages", label: "Pages", type: "text", default: "all", placeholder: "all, or 1-5" },
        { key: "alsoExportText", label: "Also save extracted text (.txt)", type: "checkbox", default: true },
      ],
    },
    "encrypt-pdf": {
      cta: "Protect & Encrypt PDF",
      fields: [
        { key: "userPassword", label: "Password Required to Open", type: "password", default: "", placeholder: "Optional open password" },
        { key: "ownerPassword", label: "Permissions / Owner Password", type: "password", default: "", placeholder: "Optional permissions password" },
        { key: "encryption", label: "Encryption Strength", type: "radio", default: "aes256", options: [
          { value: "aes256", label: "AES-256 (Strongest)" },
          { value: "aes128", label: "AES-128" },
        ]},
        { key: "allowPrint", label: "Allow Printing", type: "checkbox", default: true },
        { key: "allowCopy", label: "Allow Copying Text & Images", type: "checkbox", default: false },
        { key: "allowModify", label: "Allow Document Modification", type: "checkbox", default: false },
        { key: "allowAnnotate", label: "Allow Annotations & Comments", type: "checkbox", default: false },
        { key: "allowForms", label: "Allow Filling Form Fields", type: "checkbox", default: true },
      ],
    },
    "unlock-pdf": {
      cta: "Unlock PDF",
      fields: [
        { key: "password", label: "Open Password (if required)", type: "password", default: "", placeholder: "Leave blank if only permissions-locked" },
      ],
    },
    "flatten-pdf": {
      cta: "Flatten PDF",
      fields: [
        { key: "mode", label: "Flattening Mode", type: "radio", default: "vector", options: [
          { value: "vector", label: "Vector Flatten (Crisp text & forms)" },
          { value: "print_scan", label: "Print & Scan (Raster read-only)" },
        ]},
        { key: "dpi", label: "Raster DPI (for Print & Scan)", type: "select", default: 150, options: [
          { value: 120, label: "120 dpi" },
          { value: 150, label: "150 dpi" },
          { value: 240, label: "240 dpi" },
        ]},
      ],
    },
    "split-pdf-by-size": {
      cta: "Split PDF by Size",
      fields: [
        { key: "maxSizeMb", label: "Maximum Size per Part (MB)", type: "number", default: 5, min: 0.1, max: 500, step: 0.5 },
        { key: "createZip", label: "Bundle output files in ZIP", type: "checkbox", default: false },
      ],
    },
    "pdf-to-word": {
      cta: "Convert PDF to Word",
      fields: [
        { key: "mode", label: "Conversion Mode", type: "radio", default: "editable", options: [
          { value: "editable", label: "Editable Text, Tables & Images" },
          { value: "exact_visual", label: "Exact Visual Page Snapshots" },
        ]},
        { key: "pages", label: "Pages", type: "text", default: "all", placeholder: "all, or 1-5" },
      ],
    },
    "pdf-to-ppt": {
      cta: "Convert PDF to PowerPoint",
      fields: [
        { key: "mode", label: "Slide Conversion Mode", type: "radio", default: "editable", options: [
          { value: "editable", label: "Editable Text & Images" },
          { value: "slides", label: "High-Res Slide Images" },
        ]},
        { key: "pages", label: "Pages", type: "text", default: "all", placeholder: "all, or 1-10" },
      ],
    },
    "pdf-to-jpg": {
      cta: "Convert PDF to Images",
      fields: [
        { key: "format", label: "Output Format", type: "radio", default: "jpg", options: [
          { value: "jpg", label: "JPG" },
          { value: "png", label: "PNG" },
          { value: "webp", label: "WebP" },
          { value: "tiff", label: "TIFF (Per Page)" },
          { value: "multipage_tiff", label: "Multi-Page TIFF" },
        ]},
        { key: "dpi", label: "Resolution (DPI)", type: "select", default: 150, options: [
          { value: 72, label: "72 dpi (Web)" },
          { value: 150, label: "150 dpi (Standard)" },
          { value: 200, label: "200 dpi" },
          { value: 300, label: "300 dpi (Print)" },
          { value: 600, label: "600 dpi (Ultra)" },
        ]},
        { key: "quality", label: "JPEG / WebP Quality (%)", type: "number", default: 90, min: 20, max: 100, step: 5 },
        { key: "pages", label: "Pages", type: "text", default: "all", placeholder: "all, or 1-3" },
        { key: "createZip", label: "Package images in ZIP", type: "checkbox", default: false },
      ],
    },
    "extract-text-from-pdf": {
      cta: "Extract Text",
      fields: [
        { key: "preserveLayout", label: "Preserve visual layout columns", type: "checkbox", default: false },
        { key: "pageHeaders", label: "Include page separator headers", type: "checkbox", default: true },
        { key: "pages", label: "Pages", type: "text", default: "all", placeholder: "all, or 1-5" },
      ],
    },
    "word-to-pdf": {
      cta: "Convert Word to PDF",
      fields: [
        { key: "preferOffice", label: "Use Microsoft Word engine when installed", type: "checkbox", default: true },
      ],
    },
    "flip-pdf": {
      cta: "Flip Pages",
      fields: [
        { key: "direction", label: "Mirror Direction", type: "radio", default: "horizontal", options: [
          { value: "horizontal", label: "Horizontal (Left ↔ Right)" },
          { value: "vertical", label: "Vertical (Top ↕ Bottom)" },
          { value: "both", label: "Both Axes" },
        ]},
        { key: "pages", label: "Pages", type: "text", default: "all", placeholder: "all, or odd, even, 1-3" },
      ],
    },
    "grayscale-pdf": {
      cta: "Convert to Grayscale",
      fields: [
        { key: "mode", label: "Conversion Mode", type: "radio", default: "vector", options: [
          { value: "vector", label: "Crisp Vector + Grayscale Images" },
          { value: "raster", label: "Raster Grayscale (200 dpi)" },
        ]},
      ],
    },
    "n-up-pdf": {
      cta: "Create N-up PDF",
      fields: [
        { key: "pagesPerSheet", label: "Pages per Sheet", type: "radio", default: 4, options: [
          { value: 2, label: "2-up" },
          { value: 4, label: "4-up" },
          { value: 6, label: "6-up" },
          { value: 8, label: "8-up" },
          { value: 9, label: "9-up" },
          { value: 16, label: "16-up" },
        ]},
        { key: "sheetSize", label: "Target Sheet Size", type: "select", default: "A4", options: [
          { value: "A4", label: "A4" },
          { value: "A3", label: "A3" },
          { value: "Letter", label: "Letter" },
        ]},
        { key: "orientation", label: "Sheet Orientation", type: "radio", default: "auto", options: [
          { value: "auto", label: "Auto" },
          { value: "portrait", label: "Portrait" },
          { value: "landscape", label: "Landscape" },
        ]},
        { key: "flow", label: "Page Order Flow", type: "radio", default: "horizontal", options: [
          { value: "horizontal", label: "Horizontal (L → R)" },
          { value: "vertical", label: "Vertical (T → B)" },
        ]},
        { key: "gutter", label: "Gutter Spacing (pt)", type: "number", default: 12, min: 0, max: 72 },
        { key: "drawBorder", label: "Draw thin page borders", type: "checkbox", default: false },
      ],
    },
    "repair-pdf": {
      cta: "Repair PDF",
      fields: [
        { key: "deep", label: "Rebuild cross-references & clean orphaned streams", type: "checkbox", default: true },
      ],
    },
    "resize-pdf": {
      cta: "Resize Pages",
      fields: [
        { key: "pageSize", label: "Target Page Size", type: "select", default: "A4", options: [
          { value: "A4", label: "A4 (210 × 297 mm)" },
          { value: "Letter", label: "Letter (8.5 × 11 in)" },
          { value: "A3", label: "A3 (297 × 420 mm)" },
          { value: "A5", label: "A5 (148 × 210 mm)" },
          { value: "Legal", label: "Legal (8.5 × 14 in)" },
          { value: "Tabloid", label: "Tabloid (11 × 17 in)" },
          { value: "keep", label: "Keep Size (Add Margins Only)" },
          { value: "custom", label: "Custom Dimensions" },
        ]},
        { key: "unit", label: "Units", type: "radio", default: "pt", options: [
          { value: "pt", label: "Points (pt)" },
          { value: "mm", label: "Millimeters (mm)" },
          { value: "in", label: "Inches (in)" },
        ]},
        { key: "customWidth", label: "Custom Width (if custom)", type: "number", default: 595, min: 50, max: 5000 },
        { key: "customHeight", label: "Custom Height (if custom)", type: "number", default: 842, min: 50, max: 5000 },
        { key: "padTop", label: "Extra Margin Top", type: "number", default: 0, min: 0, max: 500 },
        { key: "padBottom", label: "Extra Margin Bottom", type: "number", default: 0, min: 0, max: 500 },
        { key: "padLeft", label: "Extra Margin Left", type: "number", default: 0, min: 0, max: 500 },
        { key: "padRight", label: "Extra Margin Right", type: "number", default: 0, min: 0, max: 500 },
        { key: "scaleContent", label: "Scale page content to fit", type: "checkbox", default: true },
        { key: "pages", label: "Pages", type: "text", default: "all" },
      ],
    },
    "delete-pdf-annotations": {
      cta: "Remove Selected Annotations",
      fields: [
        { key: "removeAll", label: "Remove ALL annotations", type: "checkbox", default: true },
        { key: "categories", label: "Or choose specific types (when Remove All is unchecked)", type: "multicheck", default: ["highlights", "comments", "ink"], options: [
          { value: "highlights", label: "Highlights" },
          { value: "underlines", label: "Underlines" },
          { value: "strikeouts", label: "Strikeouts" },
          { value: "comments", label: "Sticky Notes & Comments" },
          { value: "ink", label: "Freehand Ink" },
          { value: "shapes", label: "Shapes & Stamps" },
          { value: "links", label: "Hyperlinks" },
          { value: "widgets", label: "Form Fields" },
        ]},
        { key: "pages", label: "Pages", type: "text", default: "all" },
      ],
    },
  };

  return { iconSvg, TOOL_SCHEMAS };
})();
