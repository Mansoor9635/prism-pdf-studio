/* Fluent System Icons helper + declarative option schemas for all 43 tools */

window.PrismCatalogUI = (() => {
  // Supplement FLUENT_ICONS_20 with matching 20px icons needed by the v1.3.0 hub & personalization UI.
  const EXTRA_ICONS = {
    pin: `<path d="M13.3 2.7a1 1 0 0 1 1.4 0l2.6 2.6a1 1 0 0 1-.2 1.6l-3.4 2-.5 3.6a1 1 0 0 1-.3.6l-.7.7a.8.8 0 0 1-1.1 0L8.9 11.6l-4.6 4.6a.5.5 0 0 1-.7-.7l4.6-4.6-2.2-2.2a.8.8 0 0 1 0-1.1l.7-.7a1 1 0 0 1 .6-.3l3.6-.5 2-3.4a1 1 0 0 1 .4 0Zm.7 1.1-1.8 3a1 1 0 0 1-.7.5L7.6 7.8l-.5.5 4.6 4.6.5-.5.5-3.9a1 1 0 0 1 .5-.7l3-1.8-2.2-2.2Z"/>`,
    pinFilled: `<path d="M13.1 2.5a1.2 1.2 0 0 1 1.7 0l2.7 2.7a1.2 1.2 0 0 1-.2 1.9l-3.5 2-.5 3.6a1 1 0 0 1-.3.6l-.8.8a.9.9 0 0 1-1.3 0L8.7 11.9l-4.5 4.5a.6.6 0 0 1-.9-.9l4.5-4.5-2.2-2.2a.9.9 0 0 1 0-1.3l.8-.8a1 1 0 0 1 .6-.3l3.6-.5 2-3.5a1.2 1.2 0 0 1 .5-.9Z"/>`,
    star: `<path d="M9.1 2.9a1 1 0 0 1 1.8 0l1.9 3.8 4.2.6a1 1 0 0 1 .6 1.7l-3.1 3 .7 4.2a1 1 0 0 1-1.4 1L10 15.2l-3.8 2a1 1 0 0 1-1.4-1l.7-4.2-3.1-3a1 1 0 0 1 .6-1.7l4.2-.6 1.9-3.8ZM10 3.4 8.2 7a1 1 0 0 1-.8.6l-4 .6 2.9 2.8a1 1 0 0 1 .3.9l-.7 4 3.6-1.9a1 1 0 0 1 1 0l3.6 1.9-.7-4a1 1 0 0 1 .3-.9l2.9-2.8-4-.6a1 1 0 0 1-.8-.6L10 3.4Z"/>`,
    starFilled: `<path d="M9.1 2.9a1 1 0 0 1 1.8 0l1.9 3.8 4.2.6a1 1 0 0 1 .6 1.7l-3.1 3 .7 4.2a1 1 0 0 1-1.4 1L10 15.2l-3.8 2a1 1 0 0 1-1.4-1l.7-4.2-3.1-3a1 1 0 0 1 .6-1.7l4.2-.6 1.9-3.8Z"/>`,
    history: `<path d="M10 3a7 7 0 1 1-6.5 9.6.5.5 0 1 1 .9-.4A6 6 0 1 0 5.3 6.2H7a.5.5 0 0 1 0 1H4a.5.5 0 0 1-.5-.5V3.7a.5.5 0 0 1 1 0v1.7A7 7 0 0 1 10 3Zm0 3a.5.5 0 0 1 .5.5v3.3l2.4 1.4a.5.5 0 1 1-.5.9l-2.6-1.6a.5.5 0 0 1-.3-.4V6.5A.5.5 0 0 1 10 6Z"/>`,
    sortAZ: `<path d="M5.5 3a.5.5 0 0 1 .5.5v11.8l1.6-1.6a.5.5 0 1 1 .8.7l-2.5 2.5a.5.5 0 0 1-.8 0l-2.5-2.5a.5.5 0 1 1 .8-.7L5 15.3V3.5a.5.5 0 0 1 .5-.5Zm6.2 1.2a.5.5 0 0 1 .9 0l2.7 6a.5.5 0 1 1-.9.4l-.6-1.4h-3.3l-.6 1.4a.5.5 0 1 1-.9-.4l2.7-6Zm.4 1.4-1.2 2.6h2.4l-1.2-2.6ZM10 12.5a.5.5 0 0 1 .5-.5h4.5a.5.5 0 0 1 .4.8l-3.7 4.2H15a.5.5 0 0 1 0 1h-4.5a.5.5 0 0 1-.4-.8l3.7-4.2h-3.3a.5.5 0 0 1-.5-.5Z"/>`,
    palette: `<path d="M10 2.5a7.5 7.5 0 0 0 0 15h1.2a2.1 2.1 0 0 0 2.1-2.1c0-.5-.2-1-.5-1.3-.3-.3-.4-.6-.4-1a1.1 1.1 0 0 1 1.1-1.1h1.3a2.7 2.7 0 0 0 2.7-2.7A6.8 6.8 0 0 0 10 2.5Zm0 1a5.8 5.8 0 0 1 6.5 5.8 1.7 1.7 0 0 1-1.7 1.7h-1.3a2.1 2.1 0 0 0-2.1 2.1c0 .6.3 1.2.7 1.6.2.2.2.4.2.7 0 .6-.5 1.1-1.1 1.1H10a6.5 6.5 0 0 1 0-13ZM7 7a1 1 0 1 0 0 2 1 1 0 0 0 0-2Zm3-1.5a1 1 0 1 0 0 2 1 1 0 0 0 0-2ZM13.2 7a1 1 0 1 0 0 2 1 1 0 0 0 0-2Zm-7.2 3.3a1 1 0 1 0 0 2 1 1 0 0 0 0-2Z"/>`,
    desktop: `<path d="M3.5 3.5h13a1.5 1.5 0 0 1 1.5 1.5v8a1.5 1.5 0 0 1-1.5 1.5H12v1.5h1.5a.5.5 0 0 1 0 1h-7a.5.5 0 0 1 0-1H8v-1.5H3.5A1.5 1.5 0 0 1 2 13V5a1.5 1.5 0 0 1 1.5-1.5Zm0 1a.5.5 0 0 0-.5.5v8a.5.5 0 0 0 .5.5h13a.5.5 0 0 0 .5-.5V5a.5.5 0 0 0-.5-.5h-13ZM9 14.5v1.5h2v-1.5H9Z"/>`,
    colorReset: `<path d="M10 3a7 7 0 1 1-6.9 8.2.5.5 0 1 1 1-.2A6 6 0 1 0 5.3 6.2H7.5a.5.5 0 0 1 0 1h-3.8a.5.5 0 0 1-.5-.5V3a.5.5 0 0 1 1 0v2.3A7 7 0 0 1 10 3Z"/>`,
    listView: `<path d="M3 5a1 1 0 0 1 1-1h12a1 1 0 1 1 0 2H4a1 1 0 0 1-1-1Zm0 5a1 1 0 0 1 1-1h12a1 1 0 1 1 0 2H4a1 1 0 0 1-1-1Zm0 5a1 1 0 0 1 1-1h12a1 1 0 1 1 0 2H4a1 1 0 0 1-1-1Z"/>`,
    keyboard: `<path d="M3.5 5A1.5 1.5 0 0 0 2 6.5v7A1.5 1.5 0 0 0 3.5 15h13a1.5 1.5 0 0 0 1.5-1.5v-7A1.5 1.5 0 0 0 16.5 5h-13ZM3 6.5a.5.5 0 0 1 .5-.5h13a.5.5 0 0 1 .5.5v7a.5.5 0 0 1-.5.5h-13a.5.5 0 0 1-.5-.5v-7ZM5 8a.75.75 0 1 0 0 1.5.75.75 0 0 0 0-1.5Zm3 0a.75.75 0 1 0 0 1.5.75.75 0 0 0 0-1.5Zm3 0a.75.75 0 1 0 0 1.5.75.75 0 0 0 0-1.5Zm4 0a.75.75 0 1 0 0 1.5.75.75 0 0 0 0-1.5ZM6.5 11.5a.5.5 0 0 0 0 1h7a.5.5 0 0 0 0-1h-7Z"/>`,
    database: `<path d="M10 3C6.1 3 3 4.3 3 6v8c0 1.7 3.1 3 7 3s7-1.3 7-3V6c0-1.7-3.1-3-7-3Zm0 1c3.4 0 6 1.1 6 2s-2.6 2-6 2-6-1.1-6-2 2.6-2 6-2Zm6 10c0 .9-2.6 2-6 2s-6-1.1-6-2v-2.1c1.4.7 3.6 1.1 6 1.1s4.6-.4 6-1.1V14Zm0-4c0 .9-2.6 2-6 2s-6-1.1-6-2V7.9C5.4 8.6 7.6 9 10 9s4.6-.4 6-1.1V10Z"/>`,
    arrowUp: `<path d="M9.6 3.1a.5.5 0 0 1 .8 0l4.5 4.5a.5.5 0 0 1-.8.7L10.5 4.7v11.8a.5.5 0 0 1-1 0V4.7L5.9 8.3a.5.5 0 1 1-.8-.7l4.5-4.5Z"/>`,
    arrowDown: `<path d="M9.6 16.9a.5.5 0 0 0 .8 0l4.5-4.5a.5.5 0 0 0-.8-.7l-3.6 3.6V3.5a.5.5 0 0 0-1 0v11.8l-3.6-3.6a.5.5 0 1 0-.8.7l4.5 4.5Z"/>`,
    focusMode: `<path d="M3 6.5A2.5 2.5 0 0 1 5.5 4h2a.5.5 0 0 1 0 1h-2A1.5 1.5 0 0 0 4 6.5v2a.5.5 0 0 1-1 0v-2ZM12.5 4a.5.5 0 0 0 0 1h2A1.5 1.5 0 0 1 16 6.5v2a.5.5 0 0 0 1 0v-2A2.5 2.5 0 0 0 14.5 4h-2ZM3.5 11a.5.5 0 0 1 .5.5v2A1.5 1.5 0 0 0 5.5 15h2a.5.5 0 0 1 0 1h-2A2.5 2.5 0 0 1 3 13.5v-2a.5.5 0 0 1 .5-.5Zm13 0a.5.5 0 0 1 .5.5v2a2.5 2.5 0 0 1-2.5 2.5h-2a.5.5 0 0 1 0-1h2a1.5 1.5 0 0 0 1.5-1.5v-2a.5.5 0 0 1 .5-.5Z"/>`,
    accessibility: `<path d="M10 3.5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3ZM4.5 8a.5.5 0 0 0 0 1h3.8l-.5 2.2-1.4 4.8a.5.5 0 0 0 .96.28L8.9 11h2.2l1.54 5.28a.5.5 0 0 0 .96-.28L12.2 11.2 11.7 9h3.8a.5.5 0 0 0 0-1h-11Z"/>`,
    sidebarToggle: `<path d="M3.5 4h13A1.5 1.5 0 0 1 18 5.5v9a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 2 14.5v-9A1.5 1.5 0 0 1 3.5 4ZM7 5H3.5a.5.5 0 0 0-.5.5v9a.5.5 0 0 0 .5.5H7V5Zm1 10h8.5a.5.5 0 0 0 .5-.5v-9a.5.5 0 0 0-.5-.5H8v10Z"/>`,
    cursor: `<path d="M5.1 2.2a.75.75 0 0 1 .85.15l10.6 9.8a.75.75 0 0 1-.48 1.3l-4.55.15 2.04 4.17a.75.75 0 0 1-1.35.66l-2.06-4.21-3.17 2.86a.75.75 0 0 1-1.25-.56V2.9a.75.75 0 0 1 .37-.7ZM6.73 4.6v10.22l2.6-2.34a.75.75 0 0 1 1.18.23l1.73 3.53-.34.17.34-.17-1.7-3.48a.75.75 0 0 1 .65-1.08l3.52-.12L6.73 4.6Z"/>`,
  };

  function iconSvg(name, size = 16, color = "currentColor") {
    const reg = window.FLUENT_ICONS_20 || {};
    const inner = EXTRA_ICONS[name] || reg[name] || reg.file || `<rect x="4" y="3" width="12" height="14" rx="2"/>`;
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
