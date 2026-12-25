/* Architectural 1.5px SVG icon registry and option schemas for all 43 tools */

window.PrismCatalogUI = (() => {
  const ICON_PATHS = {
    /* Core PDF Tool Icons */
    sparkles: `<path d="M10 2.5l1.6 4.4L16 8.5l-4.4 1.6L10 14.5l-1.6-4.4L4 8.5l4.4-1.6L10 2.5z"/><path d="M15.8 13.5l.8 2 2 .8-2 .8-.8 2-.8-2-2-.8 2-.8.8-2z"/>`,
    pen: `<path d="M13.5 3.5l3 3L6.5 16.5H3.5v-3L13.5 3.5z"/><path d="M11.5 5.5l3 3"/>`,
    signature: `<path d="M2.5 15c2-3.8 3.4-7.5 4.8-7.5s1.4 4.8 2.8 4.8 2.4-2.8 3.8-2.8 2 1.8 3.6 1.8"/><path d="M2.5 17.5h15"/>`,
    form: `<rect x="3" y="3" width="14" height="14" rx="2"/><path d="M6.5 7.5h7M6.5 10.5h4M6.5 13.5l1.3 1.3 2.5-2.5"/>`,
    trash: `<path d="M3.5 5.5h13M8 5.5V3.5h4v2M6 5.5l.8 11h6.4l.8-11"/>`,
    merge: `<path d="M5 4v5l5 3.5L15 9V4M10 12.5V17"/>`,
    shuffle: `<path d="M3 6h4l6 8h4M14 4l3 2-3 2M3 14h4l2-2.7M14 12l3 2-3 2"/>`,
    grid: `<rect x="3" y="3" width="6" height="6" rx="1.2"/><rect x="11" y="3" width="6" height="6" rx="1.2"/><rect x="3" y="11" width="6" height="6" rx="1.2"/><rect x="11" y="11" width="6" height="6" rx="1.2"/>`,
    scissors: `<circle cx="5.5" cy="6" r="2.1"/><circle cx="5.5" cy="14" r="2.1"/><path d="M7.2 7.2L17 15M7.2 12.8L17 5"/>`,
    extract: `<path d="M10 13V3m0 0L6.5 6.5M10 3l3.5 3.5"/><path d="M4 13v3a1.5 1.5 0 001.5 1.5h9A1.5 1.5 0 0016 16v-3"/>`,
    bookmark: `<path d="M5.5 3.5h9a1 1 0 011 1v12.5L10 13.8 4.5 17V4.5a1 1 0 011-1z"/>`,
    columns: `<rect x="3" y="3.5" width="14" height="13" rx="1.8"/><path d="M10 3.5v13"/>`,
    package: `<path d="M10 2.5l7 3.8v7.4l-7 3.8-7-3.8V6.3L10 2.5z"/><path d="M3 6.3l7 3.7 7-3.7M10 10v7.5"/>`,
    "scan-text": `<path d="M4 6V4h2M14 4h2v2M4 14v2h2M14 16h2v-2M6 8h8M6 11.5h6"/>`,
    compress: `<path d="M4 8h4V4M16 8h-4V4M4 12h4v4M16 12h-4v4"/>`,
    align: `<path d="M3 5h14M5 10h10M3 15h14"/>`,
    eye: `<path d="M2 10s3.2-5 8-5 8 5 8 5-3.2 5-8 5-8-5-8-5z"/><circle cx="10" cy="10" r="2.2"/>`,
    lock: `<rect x="4.5" y="9" width="11" height="8" rx="1.8"/><path d="M7 9V6.5a3 3 0 016 0V9"/>`,
    unlock: `<rect x="4.5" y="9" width="11" height="8" rx="1.8"/><path d="M7 9V6.5a3 3 0 015.8-1"/>`,
    droplet: `<path d="M10 2.5s5.5 5.6 5.5 9.2a5.5 5.5 0 11-11 0C4.5 8.1 10 2.5 10 2.5z"/>`,
    "layers-flat": `<path d="M3 7l7-4 7 4-7 4-7-4z"/><path d="M3 12l7 4 7-4M3 15.5l7 3.5 7-3.5"/>`,
    "file-doc": `<path d="M5 2.5h7l4 4v11a1.5 1.5 0 01-1.5 1.5h-9A1.5 1.5 0 014 17.5v-13.5A1.5 1.5 0 015.5 2.5z"/><path d="M7 10h6M7 13.5h6"/>`,
    table: `<rect x="3" y="3.5" width="14" height="13" rx="1.8"/><path d="M3 8h14M3 12.5h14M8.5 8v8.5"/>`,
    presentation: `<rect x="2.5" y="3.5" width="15" height="10" rx="1.6"/><path d="M10 13.5v3.5M6.5 17h7"/>`,
    image: `<rect x="3" y="4" width="14" height="12" rx="1.8"/><circle cx="7" cy="8" r="1.2"/><path d="M4.5 14l4-4 3 3 2.2-2.2L16.5 14"/>`,
    "file-text": `<path d="M5 2.5h7l4 4v11a1 1 0 01-1 1H5a1 1 0 01-1-1v-14a1 1 0 011-1z"/><path d="M7 9.5h6M7 12.5h6M7 15.5h4"/>`,
    code: `<path d="M7 6.5L3.5 10 7 13.5M13 6.5L16.5 10 13 13.5M11 4.5l-2 11"/>`,
    images: `<rect x="5" y="5" width="12" height="10" rx="1.8"/><path d="M3 13V4.5A1.5 1.5 0 014.5 3H13"/>`,
    hash: `<path d="M4 7.5h12M4 12.5h12M8 3.5l-1.5 13M13.5 3.5L12 16.5"/>`,
    crop: `<path d="M6 2.5v11.5h11.5M2.5 6H14v11.5"/>`,
    tag: `<path d="M3 10V4a1 1 0 011-1h6l7 7-6 6-8-6z"/><circle cx="6.8" cy="6.8" r="1"/>`,
    "image-down": `<rect x="3" y="3.5" width="14" height="11" rx="1.8"/><path d="M10 12.5v5m0 0l-2-2m2 2l2-2"/>`,
    flip: `<path d="M10 3v14M6.5 6L3 10l3.5 4M13.5 6L17 10l-3.5 4"/>`,
    contrast: `<circle cx="10" cy="10" r="7"/><path d="M10 3a7 7 0 000 14V3z" fill="currentColor" fill-opacity="0.28"/>`,
    layout: `<rect x="3" y="3.5" width="14" height="13" rx="1.8"/><path d="M3 7.5h14M3 12.5h14"/>`,
    "grid-4": `<rect x="3" y="3" width="14" height="14" rx="1.8"/><path d="M10 3v14M3 10h14"/>`,
    rename: `<path d="M3 6h14M3 14h8M13.5 11.5l3 3-3 3"/>`,
    wrench: `<path d="M13.5 4.5a4 4 0 00-5 5L3.5 14.5l2 2 5-5a4 4 0 005-5l-2.2 2.2-1.8-1.8L13.5 4.5z"/>`,
    maximize: `<path d="M3.5 7.5V3.5h4M16.5 7.5V3.5h-4M3.5 12.5v4h4M16.5 12.5v4h-4"/>`,
    rotate: `<path d="M15.5 8A5.8 5.8 0 105 13.2"/><path d="M15.5 3.8V8h-4.2"/>`,
    eraser: `<path d="M7 15.5h9M4 12.5l6.5-6.5a1.8 1.8 0 012.5 0l3 3a1.8 1.8 0 010 2.5L11.5 16H6L4 14a1.2 1.2 0 010-1.5z"/>`,
    layers: `<path d="M10 3l7 4-7 4-7-4 7-4z"/><path d="M3 11l7 4 7-4"/>`,
    zap: `<path d="M11 2.5L4.5 11h5l-1 6.5L15.5 9h-5l.5-6.5z"/>`,
    shield: `<path d="M10 2.5l6.5 2.5v5c0 4-2.8 6.8-6.5 7.8C6.3 16.8 3.5 14 3.5 10V5L10 2.5z"/>`,
    export: `<path d="M10 13V3m0 0l-3.5 3.5M10 3l3.5 3.5M4 13v3.5h12V13"/>`,
    import: `<path d="M10 3v10m0 0l-3.5-3.5M10 13l3.5-3.5M4 14v2.5h12V14"/>`,
    sliders: `<path d="M4 5.5h12M4 10h12M4 14.5h12M7.5 3.5v4M12.5 8v4M8.5 12.5v4"/>`,

    /* UI Chrome & Editor Workstation Icons (Zero Emoji) */
    search: `<circle cx="8.5" cy="8.5" r="5.2"/><path d="M12.6 12.6L16.5 16.5"/>`,
    sun: `<circle cx="10" cy="10" r="3.4"/><path d="M10 2.5v2M10 15.5v2M2.5 10h2M15.5 10h2M4.7 4.7l1.4 1.4M13.9 13.9l1.4 1.4M15.3 4.7l-1.4 1.4M6.1 13.9l-1.4 1.4"/>`,
    moon: `<path d="M15.8 11.8A6.5 6.5 0 018.2 4.2a6.5 6.5 0 107.6 7.6z"/>`,
    folder: `<path d="M2.5 5.5A1.5 1.5 0 014 4h3.8l1.6 2H16a1.5 1.5 0 011.5 1.5v7A1.5 1.5 0 0116 16H4a1.5 1.5 0 01-1.5-1.5v-9z"/>`,
    settings: `<circle cx="10" cy="10" r="2.5"/><path d="M10 3v1.8M10 15.2V17M3 10h1.8M15.2 10H17M5 5l1.3 1.3M13.7 13.7L15 15M15 5l-1.3 1.3M6.3 13.7L5 15"/>`,
    download: `<path d="M10 3v9.5m0 0l-3.5-3.5M10 12.5l3.5-3.5M3.5 16h13"/>`,
    upload: `<path d="M10 13.5V4m0 0L6.5 7.5M10 4l3.5 3.5M3.5 16h13"/>`,
    refresh: `<path d="M16 10a6 6 0 11-1.8-4.3"/><path d="M16 3.5v3.2h-3.2"/>`,
    undo: `<path d="M4 8.5h8.5a4 4 0 010 8H9"/><path d="M7.5 5L4 8.5 7.5 12"/>`,
    redo: `<path d="M16 8.5H7.5a4 4 0 000 8H11"/><path d="M12.5 5L16 8.5 12.5 12"/>`,
    link: `<path d="M8.5 11.5l3-3M7 13.5l-1.5 1.5a2.8 2.8 0 01-4-4L3 9.5M13 6.5l1.5-1.5a2.8 2.8 0 014 4L17 10.5"/>`,
    stamp: `<path d="M5 16h10M4 13.5h12v1.5H4v-1.5zM8.5 13.5v-3a1.5 1.5 0 013 0v3M7.5 6.5a2.5 2.5 0 115 0c0 1.4-1 2.2-1 3.5h-3c0-1.3-1-2.1-1-3.5z"/>`,
    whiteout: `<rect x="3" y="4.5" width="14" height="11" rx="1.5" stroke-dasharray="2.5 2"/>`,
    shapes: `<rect x="3" y="3.5" width="7" height="7" rx="1"/><circle cx="13.5" cy="13.5" r="3.5"/>`,
    annotate: `<path d="M4 14.5l9.5-9.5 2.5 2.5L6.5 17H4v-2.5z"/><path d="M3 17.5h14" stroke-opacity="0.45"/>`,
    plus: `<path d="M10 4v12M4 10h12"/>`,
    minus: `<path d="M4 10h12"/>`,
    chevronDown: `<path d="M5.5 7.5L10 12l4.5-4.5"/>`,
    chevronLeft: `<path d="M12.5 5.5L8 10l4.5 4.5"/>`,
    chevronRight: `<path d="M7.5 5.5L12 10l-4.5 4.5"/>`,
    x: `<path d="M5 5l10 10M15 5L5 15"/>`,
    check: `<path d="M4.5 10.5l3.5 3.5 7.5-7.5"/>`,
    checkCircle: `<circle cx="10" cy="10" r="7"/><path d="M6.8 10.2l2.1 2.1 4.4-4.4"/>`,
    file: `<path d="M5 2.5h6.5L15.5 6.5v11a1 1 0 01-1 1h-9.5a1 1 0 01-1-1v-14a1 1 0 011-1z"/><path d="M11.5 2.5v4h4"/>`,
    blankPage: `<path d="M5 2.5h6.5L15.5 6.5v11a1 1 0 01-1 1h-9.5a1 1 0 01-1-1v-14a1 1 0 011-1z"/><path d="M10 9v5M7.5 11.5h5"/>`,
    copy: `<rect x="7" y="7" width="9.5" height="9.5" rx="1.4"/><path d="M4.5 13V4.5a1 1 0 011-1H13"/>`,
    move: `<path d="M10 2.5v15M2.5 10h15M10 2.5L8 4.5M10 2.5l2 2M10 17.5l-2-2M10 17.5l2-2M2.5 10l2-2M2.5 10l2 2M17.5 10l-2-2M17.5 10l-2 2"/>`,
    sidebarLeft: `<rect x="2.5" y="3.5" width="15" height="13" rx="1.6"/><path d="M7.5 3.5v13"/>`,
    sidebarRight: `<rect x="2.5" y="3.5" width="15" height="13" rx="1.6"/><path d="M12.5 3.5v13"/>`,
    fitWidth: `<rect x="3" y="4" width="14" height="12" rx="1.4"/><path d="M5.5 10h9M7.2 8.2L5.5 10l1.7 1.8M12.8 8.2l1.7 1.8-1.7 1.8"/>`,
    fitPage: `<rect x="4" y="2.5" width="12" height="15" rx="1.4"/><path d="M7.5 7l-1.5 1.5M12.5 7l1.5 1.5M7.5 13l-1.5-1.5M12.5 13l1.5-1.5"/>`,
    singlePage: `<rect x="4.5" y="3" width="11" height="14" rx="1.4"/>`,
    scrollMode: `<rect x="4.5" y="2.5" width="11" height="6.5" rx="1"/><rect x="4.5" y="11" width="11" height="6.5" rx="1"/>`,
    save: `<path d="M4 3.5h9.5l3 3v10a1 1 0 01-1 1h-11.5a1 1 0 01-1-1v-12a1 1 0 011-1z"/><path d="M7 3.5v4.5h5.5V3.5M6.5 17.5v-5.5h7v5.5"/>`,
    update: `<path d="M10 3v9m0 0l-3.5-3.5M10 12l3.5-3.5M4 16h12"/>`,
    arrowLeft: `<path d="M15.5 10H4.5m0 0L9 5.5M4.5 10L9 14.5"/>`,
    arrowRight: `<path d="M4.5 10h11m0 0L11 5.5M15.5 10L11 14.5"/>`,
    paperclip: `<path d="M14.5 9.5l-5.8 5.8a3.2 3.2 0 01-4.5-4.5l6.4-6.4a2 2 0 012.9 2.9l-6 6a.9.9 0 01-1.3-1.3l5.3-5.3"/>`,
    outline: `<path d="M4 5.5h12M7.5 10h8.5M7.5 14.5h8.5"/><circle cx="4.5" cy="10" r="0.8" fill="currentColor"/><circle cx="4.5" cy="14.5" r="0.8" fill="currentColor"/>`,
    type: `<path d="M4.5 5.5V4h11v1.5M10 4v12M7.5 16h5"/>`,
    alignLeft: `<path d="M3.5 5.5h13M3.5 9.5h8.5M3.5 13.5h11"/>`,
    alignCenter: `<path d="M3.5 5.5h13M6 9.5h8M4.5 13.5h11"/>`,
    alignRight: `<path d="M3.5 5.5h13M8 9.5h8.5M5.5 13.5h11"/>`,
    alignJustify: `<path d="M3.5 5.5h13M3.5 9.5h13M3.5 13.5h13"/>`,
    eyedropper: `<path d="M13 4l3 3M11.5 5.5l3 3-7.5 7.5H4v-3l7.5-7.5zM3 17l1.5-1.5"/>`,
    note: `<path d="M4 3.5h12a1 1 0 011 1v8.5L13 17H4a1 1 0 01-1-1v-11.5a1 1 0 011-1z"/><path d="M12.5 17v-4h4.5"/>`,
    highlight: `<path d="M3.5 15.5h13M6.5 12l5.5-5.5 2.5 2.5L9 14.5H6.5V12z"/>`,
    underline: `<path d="M6 4v5.5a4 4 0 008 0V4M4.5 16.5h11"/>`,
    strikeout: `<path d="M4 10h12M6.5 6.5c0-1.5 1.5-2.5 3.5-2.5s3.5 1 3.5 2.5M6.5 13.5c0 1.5 1.5 2.5 3.5 2.5s3.5-1 3.5-2.5"/>`,
    ink: `<path d="M3.5 14.5c2.2-2.2 3.2-6 5.2-6s1.8 4 3.8 4 2.4-2.5 4-4"/>`,
    rect: `<rect x="3.5" y="4.5" width="13" height="11" rx="1"/>`,
    ellipse: `<ellipse cx="10" cy="10" rx="6.8" ry="5.2"/>`,
    line: `<path d="M4 16L16 4"/>`,
    arrow: `<path d="M4 16L16 4M16 4h-5.5M16 4v5.5"/>`,
    external: `<path d="M11 4h5v5M16 4l-7.5 7.5M8.5 5H5a1 1 0 00-1 1v9a1 1 0 001 1h9a1 1 0 001-1v-3.5"/>`,
    rotateLeft: `<path d="M4.5 8A5.8 5.8 0 1115 13.2"/><path d="M4.5 3.8V8h4.2"/>`,
    rotateRight: `<path d="M15.5 8A5.8 5.8 0 105 13.2"/><path d="M15.5 3.8V8h-4.2"/>`,
    dot: `<circle cx="10" cy="10" r="3" fill="currentColor" stroke="none"/>`,
    info: `<circle cx="10" cy="10" r="7"/><path d="M10 9.5v4M10 6.5h.01"/>`,
    keyboard: `<rect x="2.5" y="5" width="15" height="10" rx="1.6"/><path d="M5.5 8.5h1M8.5 8.5h1M11.5 8.5h1M14.5 8.5h.5M6 12h8"/>`,
  };

  function iconSvg(name, size = 16, color = "currentColor") {
    const d = ICON_PATHS[name] || ICON_PATHS.sparkles;
    return `<svg viewBox="0 0 20 20" width="${size}" height="${size}" fill="none" stroke="${color}" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" style="flex-shrink:0;" aria-hidden="true">${d}</svg>`;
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
