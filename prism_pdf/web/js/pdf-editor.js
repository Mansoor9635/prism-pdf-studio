/* PrismPDF Studio — Precision PDF Editor Workstation
   Preserves 100% of Sejda-style click-to-edit inline text, font detection,
   embedded @font-face loading, Windows font registry, background cover masking,
   plus viewport virtualization, collapsible/resizable rails, anchored popovers,
   right contextual inspector, search highlights, status bar & full shortcuts. */

window.PrismEditor = (() => {
  const { call, toast, showModal, escHtml, fmtBytes } = window.PrismClient;
  const { iconSvg } = window.PrismCatalogUI;

  const MATERIAL_SWATCHES = [
    "#0d47a1", "#1565c0", "#1976d2", "#1e88e5", "#2196f3", "#42a5f5", "#90caf9",
    "#1b5e20", "#2e7d32", "#388e3c", "#43a047", "#4caf50", "#66bb6a", "#a5d6a7",
    "#f57f17", "#f9a825", "#fbc02d", "#fdd835", "#ffeb3b", "#ffee58", "#fff59d",
    "#b71c1c", "#c62828", "#d32f2f", "#e53935", "#f44336", "#ef5350", "#ef9a9a",
    "#4a148c", "#6a1b9a", "#7b1fa2", "#8e24aa", "#9c27b0", "#ab47bc", "#ce93d8",
    "#3e2723", "#4e342e", "#5d4037", "#6d4c41", "#795548", "#8d6e63", "#bcaaa4",
    "#000000", "#1e293b", "#475569", "#64748b", "#94a3b8", "#cbd5e1", "#ffffff",
  ];

  const FONT_PRESET_SIZES = [8, 9, 10, 11, 12, 14, 18, 24, 30, 36, 48, 60, 72];
  const PT_TO_MM = 25.4 / 72;
  const MAX_HYDRATED_PAGES = 16;

  function renderStudio(container, tool, fileInfo, onSubmit, onCancel) {
    const mode = tool.id; // 'pdf-editor' | 'sign-pdf' | 'pdf-forms'
    const defaultW = (fileInfo.pageSizes && fileInfo.pageSizes[0]?.width) || 595.28;
    const defaultH = (fileInfo.pageSizes && fileInfo.pageSizes[0]?.height) || 841.89;

    const state = {
      fileInfo,
      zoom: 1.15,
      viewMode: "scroll", // 'scroll' | 'single'
      activeTool: mode === "pdf-forms" ? "form_text" : mode === "sign-pdf" ? "sign" : "text",
      subStyle: {
        fontId: "helv",
        fontDisplayName: "Helvetica",
        systemFamily: "Arial",
        cssFamily: "'Helvetica', 'Arial', sans-serif",
        size: 14,
        bold: false,
        italic: false,
        color: "#0f172a",
        align: "left",
        strokeColor: "#0e6f78",
        fillColor: "transparent",
        strokeWidth: 2,
        opacity: 1.0,
        annotColor: "#facc15",
        trueRedact: false,
      },
      pages: Array.from({ length: fileInfo.pageCount || 1 }, (_, i) => {
        const ps = (fileInfo.pageSizes && fileInfo.pageSizes[i]) || null;
        return {
          uid: `pg_${i}`,
          origIndex: i,
          blank: false,
          rotation: 0,
          width: ps?.width || defaultW,
          height: ps?.height || defaultH,
          data: null,
          bgCanvas: null,
          hydrated: false,
        };
      }),
      activePageIdx: 0,
      leftOpen: true,
      rightOpen: false,
      leftTab: "pages", // 'pages' | 'bookmarks' | 'search' | 'attachments'
      showAnnotations: true,
      formFillMode: mode === "sign-pdf",
      objects: [],
      whiteouts: [],
      textEdits: {}, // `${pg.uid}_${sp.id}` -> edit record
      newFields: [],
      widgetValues: {},
      deletedWidgets: [],
      findReplace: [],
      addedAttachments: [],
      deletedAttachments: [],
      selectedUid: null,
      recentColors: ["#000000", "#1a33b2", "#991a1a", "#0e6f78"],
      registeredWinFonts: new Set(),
      injectedDocFontIds: new Set(),
      winFontsCache: null,
      undoStack: [],
      redoStack: [],
      dirty: false,
      activeSignatureDataUrl: null,
      activeStampText: "APPROVED",
      searchQuery: "",
      searchMatchCase: false,
      searchResults: [], // [{ page, count, snippet, rects }]
      searchActiveKey: "", // `${page}_${rectIdx}`
      searchTotal: 0,
      cursorPt: null,
    };

    let activeFloatCleanup = null;
    let activeSelectionBar = null;
    let lastOutsideCommitEvent = null;
    let eyedropperActive = false;
    let renderToken = 0;
    let zoomDebounceTimer = null;
    let pageObserver = null;
    let thumbObserver = null;
    let openPopoverId = null;

    if (window.PrismChrome) {
      window.PrismChrome.setDocState(fileInfo.name, "clean", "");
    }

    function markDirty() {
      state.dirty = true;
      if (window.PrismChrome) {
        window.PrismChrome.setDocState(fileInfo.name, "dirty", "Unsaved");
      }
    }

    function clearFloatingUI(commitActive = true) {
      if (activeFloatCleanup) {
        activeFloatCleanup(!commitActive);
        activeFloatCleanup = null;
      }
      if (activeSelectionBar) {
        activeSelectionBar.remove();
        activeSelectionBar = null;
      }
    }

    function closeToolbarPopovers() {
      openPopoverId = null;
      toolbarEl.querySelectorAll(".tb-popover").forEach((p) => p.classList.add("hidden"));
    }

    function snapshot() {
      state.undoStack.push(JSON.stringify({
        objects: state.objects,
        whiteouts: state.whiteouts,
        textEdits: state.textEdits,
        newFields: state.newFields,
        widgetValues: state.widgetValues,
        deletedWidgets: state.deletedWidgets,
      }));
      if (state.undoStack.length > 40) state.undoStack.shift();
      state.redoStack = [];
      markDirty();
    }

    function undo() {
      clearFloatingUI(false);
      if (!state.undoStack.length) return;
      state.redoStack.push(JSON.stringify({
        objects: state.objects, whiteouts: state.whiteouts, textEdits: state.textEdits,
        newFields: state.newFields, widgetValues: state.widgetValues,
        deletedWidgets: state.deletedWidgets,
      }));
      Object.assign(state, JSON.parse(state.undoStack.pop()));
      state.selectedUid = null;
      markDirty();
      refreshHydratedPages();
      renderInspector();
      toast("Undone", "info", 1400);
    }

    function redo() {
      clearFloatingUI(false);
      if (!state.redoStack.length) return;
      state.undoStack.push(JSON.stringify({
        objects: state.objects, whiteouts: state.whiteouts, textEdits: state.textEdits,
        newFields: state.newFields, widgetValues: state.widgetValues,
        deletedWidgets: state.deletedWidgets,
      }));
      Object.assign(state, JSON.parse(state.redoStack.pop()));
      state.selectedUid = null;
      markDirty();
      refreshHydratedPages();
      renderInspector();
      toast("Redone", "info", 1400);
    }

    function pageHasEdits(pg) {
      if (state.objects.some((o) => o.pageUid === pg.uid)) return true;
      if (state.whiteouts.some((w) => w.pageUid === pg.uid)) return true;
      if (state.newFields.some((f) => f.pageUid === pg.uid)) return true;
      return Object.keys(state.textEdits).some((k) => k.startsWith(`${pg.uid}_`));
    }

    container.innerHTML = `
      <div class="editor-shell">
        <header class="editor-toolbar" id="edToolbar">
          <div class="tb-group">
            <button class="ed-tool-btn" id="edBackBtn" title="Back to Tool Picker">${iconSvg("arrowLeft", 14, "currentColor")}<span>Back</span></button>
            <button class="ed-tool-btn" id="edToggleLeftBtn" title="Toggle Navigation Rail">${iconSvg("sidebarLeft", 14, "currentColor")}</button>
            <span class="tb-sep"></span>

            <button class="ed-tool-btn" data-edtool="text" title="Click text to edit in-place, or empty space to add">${iconSvg("type", 14, "currentColor")}<span>Text</span></button>
            <button class="ed-tool-btn" id="edFindReplaceBtn" title="Find &amp; Replace">${iconSvg("search", 14, "currentColor")}<span>Replace</span></button>
            <button class="ed-tool-btn" data-edtool="link" title="Add URL or Page-Jump Link">${iconSvg("link", 14, "currentColor")}<span>Link</span></button>

            <div class="tb-group">
              <button class="ed-tool-btn" id="edFormsMenuBtn" title="Forms &amp; Symbols">${iconSvg("form", 14, "currentColor")}<span>Forms</span>${iconSvg("chevronDown", 11, "currentColor")}</button>
              <div class="tb-popover hidden" id="popForms">
                <div class="tb-popover-title">Symbols</div>
                <button class="tb-pop-item" data-pick="sym_check">${iconSvg("check", 13, "currentColor")} Checkmark</button>
                <button class="tb-pop-item" data-pick="sym_cross">${iconSvg("x", 13, "currentColor")} Cross</button>
                <button class="tb-pop-item" data-pick="sym_dot">${iconSvg("dot", 13, "currentColor")} Dot</button>
                <div class="tb-popover-title" style="margin-top:6px;">Form Fields</div>
                <button class="tb-pop-item" data-pick="form_text">${iconSvg("type", 13, "currentColor")} Text Field</button>
                <button class="tb-pop-item" data-pick="form_multiline">${iconSvg("alignLeft", 13, "currentColor")} Multiline Text</button>
                <button class="tb-pop-item" data-pick="form_checkbox">${iconSvg("checkCircle", 13, "currentColor")} Checkbox</button>
                <button class="tb-pop-item" data-pick="form_radio">${iconSvg("dot", 13, "currentColor")} Radio Button</button>
                <button class="tb-pop-item" data-pick="form_dropdown">${iconSvg("chevronDown", 13, "currentColor")} Dropdown</button>
                <button class="tb-pop-item" data-pick="form_signature">${iconSvg("signature", 13, "currentColor")} Signature Box</button>
                <div style="border-top:1px solid var(--border-hairline);margin:6px 0;"></div>
                <button class="tb-pop-item" id="mAutoDetect" style="color:var(--accent);font-weight:600;">${iconSvg("sparkles", 13, "var(--accent)")} Auto-Detect Fields</button>
              </div>
            </div>

            <button class="ed-tool-btn" id="edImageBtn" title="Insert Image">${iconSvg("image", 14, "currentColor")}<span>Image</span></button>

            <div class="tb-group">
              <button class="ed-tool-btn" id="edStampBtn" title="Insert Stamp">${iconSvg("stamp", 14, "currentColor")}<span>Stamp</span>${iconSvg("chevronDown", 11, "currentColor")}</button>
              <div class="tb-popover hidden" id="popStamp">
                <div class="tb-popover-title">Standard Stamps</div>
                <div style="display:grid;grid-template-columns:1fr 1fr;gap:4px;padding:0 4px 6px;">
                  ${["APPROVED", "CONFIDENTIAL", "DRAFT", "FINAL", "PAID", "VOID"].map((s) => `<button class="pill-toggle" style="font-size:10.5px;height:24px;" data-st="${s}">${s}</button>`).join("")}
                </div>
                <div style="display:flex;gap:4px;padding:2px 4px;">
                  <input type="text" id="mCustomSt" class="field-input" placeholder="Custom label…" style="min-height:26px;height:26px;font-size:12px;" />
                  <button class="btn-primary" id="mCustomStBtn" style="height:26px;padding:0 9px;font-size:11.5px;">Use</button>
                </div>
              </div>
            </div>

            <button class="ed-tool-btn" id="edSignBtn" title="Sign (Draw / Type / Upload)">${iconSvg("signature", 14, "currentColor")}<span>Sign</span></button>
            <button class="ed-tool-btn" data-edtool="whiteout" title="Whiteout / Permanent Redact">${iconSvg("whiteout", 14, "currentColor")}<span>Whiteout</span></button>

            <div class="tb-group">
              <button class="ed-tool-btn" id="edAnnotMenuBtn" title="Annotations &amp; Freehand">${iconSvg("annotate", 14, "currentColor")}<span>Annotate</span>${iconSvg("chevronDown", 11, "currentColor")}</button>
              <div class="tb-popover hidden" id="popAnnot">
                <div style="display:flex;align-items:center;justify-content:space-between;padding:4px 8px 8px;border-bottom:1px solid var(--border-hairline);margin-bottom:4px;">
                  <span style="font-size:11.5px;color:var(--text-secondary);">Ink / Highlight Color</span>
                  <input type="color" id="mAnnotCol" value="${state.subStyle.annotColor}" style="width:28px;height:22px;padding:0;border:1px solid var(--border-subtle);border-radius:3px;background:none;" />
                </div>
                <button class="tb-pop-item" data-pick="annot_highlight">${iconSvg("highlight", 13, "currentColor")} Highlight</button>
                <button class="tb-pop-item" data-pick="annot_underline">${iconSvg("underline", 13, "currentColor")} Underline</button>
                <button class="tb-pop-item" data-pick="annot_strikeout">${iconSvg("strikeout", 13, "currentColor")} Strikeout</button>
                <button class="tb-pop-item" data-pick="annot_freehand_highlight">${iconSvg("annotate", 13, "currentColor")} Freehand Highlight</button>
                <button class="tb-pop-item" data-pick="annot_ink">${iconSvg("ink", 13, "currentColor")} Freehand Ink</button>
                <button class="tb-pop-item" data-pick="annot_note">${iconSvg("note", 13, "currentColor")} Sticky Note</button>
              </div>
            </div>

            <div class="tb-group">
              <button class="ed-tool-btn" id="edShapesMenuBtn" title="Vector Shapes">${iconSvg("shapes", 14, "currentColor")}<span>Shapes</span>${iconSvg("chevronDown", 11, "currentColor")}</button>
              <div class="tb-popover hidden" id="popShapes">
                <div style="display:flex;gap:8px;padding:4px 6px 8px;border-bottom:1px solid var(--border-hairline);margin-bottom:4px;">
                  <label style="font-size:11px;color:var(--text-secondary);display:flex;flex-direction:column;gap:3px;">Stroke
                    <input type="color" id="mShStroke" value="${state.subStyle.strokeColor}" style="width:36px;height:22px;padding:0;border:1px solid var(--border-subtle);" />
                  </label>
                  <label style="font-size:11px;color:var(--text-secondary);flex:1;display:flex;flex-direction:column;gap:3px;">Fill
                    <select id="mShFill" class="field-input" style="min-height:22px;height:22px;padding:0 4px;font-size:11px;">
                      <option value="transparent">None</option>
                      <option value="#dbeafe">Tint Blue</option>
                      <option value="#fef9c3">Tint Yellow</option>
                      <option value="#ffffff">White</option>
                    </select>
                  </label>
                </div>
                <button class="tb-pop-item" data-pick="shape_rect">${iconSvg("rect", 13, "currentColor")} Rectangle</button>
                <button class="tb-pop-item" data-pick="shape_ellipse">${iconSvg("ellipse", 13, "currentColor")} Ellipse</button>
                <button class="tb-pop-item" data-pick="shape_line">${iconSvg("line", 13, "currentColor")} Line</button>
                <button class="tb-pop-item" data-pick="shape_arrow">${iconSvg("arrow", 13, "currentColor")} Arrow</button>
              </div>
            </div>
          </div>

          <div class="tb-group">
            <button class="ed-tool-btn" id="edUndoBtn" title="Undo (Ctrl+Z)">${iconSvg("undo", 14, "currentColor")}</button>
            <button class="ed-tool-btn" id="edRedoBtn" title="Redo (Ctrl+Y)">${iconSvg("redo", 14, "currentColor")}</button>
            <span class="tb-sep"></span>
            <button class="ed-tool-btn" id="edToggleRightBtn" title="Toggle Inspector Panel">${iconSvg("sidebarRight", 14, "currentColor")}</button>
            <button class="btn-primary" id="edApplyBtn" style="height:28px;padding:0 12px;font-size:12px;margin-left:6px;">
              ${iconSvg("save", 13, "currentColor")} Apply &amp; Save
            </button>
          </div>
        </header>

        <div class="editor-subbar" id="edSubbar"></div>

        <div class="editor-body" id="edBody">
          <aside class="editor-rail-left" id="edLeftRail">
            <div class="rail-tabs">
              <button class="rail-tab active" data-ltab="pages" title="Page Thumbnails">${iconSvg("scrollMode", 14, "currentColor")}</button>
              <button class="rail-tab" data-ltab="bookmarks" title="Bookmarks / Outline">${iconSvg("outline", 14, "currentColor")}</button>
              <button class="rail-tab" data-ltab="search" title="Search Document (Ctrl+F)">${iconSvg("search", 14, "currentColor")}</button>
              <button class="rail-tab" data-ltab="attachments" title="Embedded Attachments">${iconSvg("paperclip", 14, "currentColor")}</button>
            </div>
            <div class="rail-scroll" id="edRailContent"></div>
          </aside>
          <div class="rail-resize-handle" id="edRailResize" title="Drag to resize navigation rail"></div>

          <div class="editor-canvas-scroll" id="edCanvasScroll"></div>

          <aside class="editor-inspector collapsed" id="edInspector"></aside>
        </div>

        <footer class="editor-statusbar" id="edStatusbar">
          <div class="sb-group">
            <button class="mini-btn" id="sbPrevPage" title="Previous Page" style="height:20px;min-width:20px;">${iconSvg("chevronLeft", 12, "currentColor")}</button>
            <input type="number" id="edPageJump" class="sb-input" min="1" max="${state.pages.length}" value="1" aria-label="Current page" />
            <span id="edTotalPagesLbl" style="color:var(--text-muted);">/ ${state.pages.length}</span>
            <button class="mini-btn" id="sbNextPage" title="Next Page" style="height:20px;min-width:20px;">${iconSvg("chevronRight", 12, "currentColor")}</button>
            <span class="sb-sep"></span>
            <span id="sbPageDims" class="mono" style="font-size:11px;color:var(--text-muted);"></span>
            <span id="sbCursorPt" class="mono" style="font-size:11px;color:var(--text-muted);min-width:86px;"></span>
          </div>

          <div class="sb-group">
            <button class="mini-btn active" id="sbModeScroll" title="Continuous Scroll View" style="height:20px;">${iconSvg("scrollMode", 12, "currentColor")}</button>
            <button class="mini-btn" id="sbModeSingle" title="Single Page View" style="height:20px;">${iconSvg("singlePage", 12, "currentColor")}</button>
            <span class="sb-sep"></span>
            <button class="mini-btn" id="sbFitWidth" title="Fit Page Width" style="height:20px;">${iconSvg("fitWidth", 12, "currentColor")} Fit W</button>
            <button class="mini-btn" id="sbFitPage" title="Fit Whole Page" style="height:20px;">${iconSvg("fitPage", 12, "currentColor")} Fit P</button>
            <span class="sb-sep"></span>
            <button class="mini-btn" id="edZoomOut" title="Zoom Out (Ctrl+-)" style="height:20px;min-width:20px;">${iconSvg("minus", 12, "currentColor")}</button>
            <input type="range" id="edZoomSlider" class="sb-zoom-slider" min="50" max="240" value="${Math.round(state.zoom * 100)}" aria-label="Zoom level" />
            <span id="edZoomLbl" style="min-width:40px;text-align:center;font-weight:600;">${Math.round(state.zoom * 100)}%</span>
            <button class="mini-btn" id="edZoomIn" title="Zoom In (Ctrl+=)" style="height:20px;min-width:20px;">${iconSvg("plus", 12, "currentColor")}</button>
          </div>
        </footer>
      </div>
    `;

    const toolbarEl = container.querySelector("#edToolbar");
    const subbarEl = container.querySelector("#edSubbar");
    const leftRailEl = container.querySelector("#edLeftRail");
    const railContentEl = container.querySelector("#edRailContent");
    const railResizeEl = container.querySelector("#edRailResize");
    const scrollEl = container.querySelector("#edCanvasScroll");
    const inspectorEl = container.querySelector("#edInspector");
    const sbPageDims = container.querySelector("#sbPageDims");
    const sbCursorPt = container.querySelector("#sbCursorPt");

    /* ---------------- Cleanup lifecycle ---------------- */
    function cleanupEditor() {
      clearFloatingUI(false);
      if (pageObserver) { pageObserver.disconnect(); pageObserver = null; }
      if (thumbObserver) { thumbObserver.disconnect(); thumbObserver = null; }
      clearTimeout(zoomDebounceTimer);
      window.removeEventListener("keydown", onEditorKeydown);
      window.removeEventListener("mousedown", onWindowClickClosePopovers);
    }

    function onWindowClickClosePopovers(e) {
      if (openPopoverId && !e.target.closest(".tb-group")) {
        closeToolbarPopovers();
      }
    }
    window.addEventListener("mousedown", onWindowClickClosePopovers);

    /* ---------------- Font injection helpers ---------------- */
    function injectFontFaces(pdata) {
      if (!pdata || !pdata.docId) return;
      let styleTag = document.getElementById("prismDocFontsStyle");
      if (!styleTag) {
        styleTag = document.createElement("style");
        styleTag.id = "prismDocFontsStyle";
        document.head.appendChild(styleTag);
      }
      let css = "";
      (pdata.docFonts || []).forEach((df) => {
        if (!df.canWebLoad || !df.cssFamily) return;
        const key = `${pdata.docId}_${df.xref}`;
        if (state.injectedDocFontIds.has(key)) return;
        state.injectedDocFontIds.add(key);
        css += `@font-face { font-family: '${df.cssFamily}'; src: url('prism://render/font?doc=${encodeURIComponent(pdata.docId)}&xref=${df.xref}'); font-display: swap; }\n`;
      });
      if (css) styleTag.textContent += css;
    }

    function ensureWinFontLoaded(familyName, fileName) {
      if (!familyName || state.registeredWinFonts.has(familyName)) return;
      state.registeredWinFonts.add(familyName);
      let styleTag = document.getElementById("prismWinFontsStyle");
      if (!styleTag) {
        styleTag = document.createElement("style");
        styleTag.id = "prismWinFontsStyle";
        document.head.appendChild(styleTag);
      }
      const q = fileName ? `file=${encodeURIComponent(fileName)}` : `family=${encodeURIComponent(familyName)}`;
      styleTag.textContent += `@font-face { font-family: '${familyName}'; src: url('prism://fonts/win?${q}'); font-display: swap; }\n`;
    }

    function updateStatusbarDims() {
      const pg = state.pages[state.activePageIdx];
      if (!pg) return;
      const wPt = pg.rotation % 180 === 90 ? pg.height : pg.width;
      const hPt = pg.rotation % 180 === 90 ? pg.width : pg.height;
      sbPageDims.textContent = `${Math.round(wPt * PT_TO_MM)} × ${Math.round(hPt * PT_TO_MM)} mm`;
      container.querySelector("#edPageJump").value = state.activePageIdx + 1;
      container.querySelector("#edTotalPagesLbl").textContent = `/ ${state.pages.length}`;
    }

    function setActiveTool(t, skipRefresh = false) {
      clearFloatingUI(true);
      closeToolbarPopovers();
      state.activeTool = t;
      toolbarEl.querySelectorAll("[data-edtool]").forEach((b) => {
        b.classList.toggle("active", b.dataset.edtool === t);
      });
      renderSubbar();
      if (!skipRefresh) refreshHydratedPages();
    }

    function renderSubbar(hoveredSpan = null) {
      const t = state.activeTool;
      const curPg = state.pages[state.activePageIdx];
      const noTextLayer = curPg && !curPg.blank && curPg.data && (!curPg.data.spans || curPg.data.spans.length === 0);
      let hint = "Click any text to edit directly in-place, or click empty space to add text.";
      if (hoveredSpan) {
        hint = `${hoveredSpan.fontDisplayName || hoveredSpan.font} · ${hoveredSpan.size} pt${hoveredSpan.bold ? " · Bold" : ""}${hoveredSpan.italic ? " · Italic" : ""}`;
      } else if (t === "link") hint = "Drag a rectangle on a page to create a URL or page-jump link.";
      else if (t === "whiteout") hint = "Drag over text or areas to mask or permanently redact.";
      else if (t === "sign") hint = state.activeSignatureDataUrl ? "Click on any page to place your active signature." : "Click Sign to draw, type, or upload your signature.";
      else if (t === "stamp") hint = `Click anywhere on a page to stamp '${state.activeStampText}'.`;
      else if (t.startsWith("shape_")) hint = `Drag to draw a ${t.replace("shape_", "")}.`;
      else if (t.startsWith("annot_")) hint = `Drag across a page (${t.replace("annot_", "").replace("_", " ")}).`;
      else if (t.startsWith("form_")) hint = `Click or drag to place a ${t.replace("form_", "")} field.`;
      else if (t.startsWith("sym_")) hint = `Click to place a ${t.replace("sym_", "")} mark.`;

      subbarEl.innerHTML = `
        <span class="subbar-dot"></span>
        <span id="edSubHint" style="flex:1;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${escHtml(hint)}</span>
        ${noTextLayer ? `<button class="pill-toggle" id="edQuickOcrBtn" style="height:22px;font-size:11px;border-color:var(--accent);color:var(--accent);">${iconSvg("scan-text", 12, "currentColor")} Run OCR on scan</button>` : ""}
        <label class="checkbox-row" style="font-size:11.5px;color:var(--text-secondary);">
          <input type="checkbox" id="edShowAnnotsChk" ${state.showAnnotations ? "checked" : ""} style="width:13px;height:13px;" /> Annotations
        </label>
        <label class="checkbox-row" style="font-size:11.5px;color:var(--text-secondary);">
          <input type="checkbox" id="edFillModeChk" ${state.formFillMode ? "checked" : ""} style="width:13px;height:13px;" /> Fill Mode
        </label>
        <label class="checkbox-row" style="font-size:11.5px;color:var(--text-secondary);">
          <input type="checkbox" id="edFlattenChk" ${mode === "sign-pdf" ? "checked" : ""} style="width:13px;height:13px;" /> Flatten on save
        </label>
      `;

      const ocrBtn = subbarEl.querySelector("#edQuickOcrBtn");
      if (ocrBtn) ocrBtn.onclick = () => runInlineOcr();
      subbarEl.querySelector("#edShowAnnotsChk").onchange = (e) => { state.showAnnotations = e.target.checked; refreshHydratedPages(); };
      subbarEl.querySelector("#edFillModeChk").onchange = (e) => { state.formFillMode = e.target.checked; refreshHydratedPages(); };
    }

    async function runInlineOcr() {
      if (!state.fileInfo.path) return;
      toast("Running offline neural OCR…", "info", 4000);
      try {
        const res = await window.PrismClient.runTool("ocr-pdf", {
          files: [state.fileInfo.path],
          options: { dpi: 200, alsoExportText: false },
          toolName: "OCR",
        });
        if (res.previewInfo) {
          state.fileInfo = res.previewInfo;
          state.pages.forEach((p) => { p.data = null; p.bgCanvas = null; p.hydrated = false; });
          toast(`OCR added editable text (${res.result?.recognizedWords || 0} words).`, "success");
          buildCanvasSlots();
          renderLeftRail();
        }
      } catch (err) {
        toast(err.message || "OCR failed", "error");
      }
    }

    async function runAutoDetectFields(pageIdx) {
      const pg = state.pages[pageIdx];
      if (!pg || pg.blank) return toast("Auto-detect works on existing PDF pages.", "error");
      const res = await call("autoDetectFormFields", state.fileInfo.path, pg.origIndex);
      const found = res.fields || [];
      if (!found.length) return toast("No underscore lines or checkboxes detected on this page.");
      snapshot();
      found.forEach((f, idx) => {
        state.newFields.push({
          uid: `nf_${Date.now()}_${idx}`, pageUid: pg.uid, type: f.type, name: f.name,
          bbox: f.bbox, value: f.type === "checkbox" ? false : "", options: ["Option 1", "Option 2"], fontSize: 11,
        });
      });
      toast(`Detected ${found.length} fillable field(s) on page ${pageIdx + 1}.`, "success");
      refreshHydratedPages();
    }

    async function ensurePageData(pg) {
      if (pg.blank) {
        if (!pg.data) pg.data = { width: 595.28, height: 841.89, spans: [], docFonts: [], builtinFonts: [], links: [], widgets: [], images: [], annots: [], attachments: [] };
        return pg.data;
      }
      if (!pg.data) {
        pg.data = await call("getPageEditorData", state.fileInfo.path, pg.origIndex);
        if (pg.data && pg.data.width && pg.data.height) {
          pg.width = pg.data.width;
          pg.height = pg.data.height;
        }
        injectFontFaces(pg.data);
      }
      return pg.data;
    }

    function sampleBgColor(pg, bboxPt, pdata) {
      if (pg.blank || !pg.bgCanvas || !pdata) return "#ffffff";
      try {
        const cvs = pg.bgCanvas;
        const ctx = cvs.getContext("2d", { willReadFrequently: true });
        const sx = cvs.width / pdata.width;
        const sy = cvs.height / pdata.height;
        const x0 = Math.max(0, Math.floor(bboxPt[0] * sx) - 3);
        const y0 = Math.max(0, Math.floor(bboxPt[1] * sy) - 3);
        const x1 = Math.min(cvs.width - 1, Math.ceil(bboxPt[2] * sx) + 3);
        const y1 = Math.min(cvs.height - 1, Math.ceil(bboxPt[3] * sy) + 3);
        const pts = [
          [x0, y0], [Math.floor((x0 + x1) / 2), y0], [x1, y0],
          [x0, y1], [Math.floor((x0 + x1) / 2), y1], [x1, y1],
          [x0, Math.floor((y0 + y1) / 2)], [x1, Math.floor((y0 + y1) / 2)],
        ];
        let bestLum = -1;
        let bestRgb = [255, 255, 255];
        for (const [px, py] of pts) {
          const d = ctx.getImageData(px, py, 1, 1).data;
          const lum = d[0] * 0.299 + d[1] * 0.587 + d[2] * 0.114;
          if (lum > bestLum) {
            bestLum = lum;
            bestRgb = [d[0], d[1], d[2]];
          }
        }
        return `rgb(${bestRgb[0]}, ${bestRgb[1]}, ${bestRgb[2]})`;
      } catch (_) {
        return "#ffffff";
      }
    }

    /* ---------------- Left Navigation Rail (Virtualized) ---------------- */
    function setLeftTab(tabName) {
      state.leftTab = tabName;
      if (!state.leftOpen) {
        state.leftOpen = true;
        leftRailEl.classList.remove("collapsed");
      }
      leftRailEl.querySelectorAll(".rail-tab").forEach((b) => {
        b.classList.toggle("active", b.dataset.ltab === tabName);
      });
      renderLeftRail();
    }

    leftRailEl.querySelectorAll(".rail-tab").forEach((b) => {
      b.onclick = () => setLeftTab(b.dataset.ltab);
    });

    // Horizontal rail drag resize
    railResizeEl.onmousedown = (e) => {
      e.preventDefault();
      const startX = e.clientX;
      const startW = leftRailEl.getBoundingClientRect().width;
      const onMove = (ev) => {
        const w = Math.max(168, Math.min(360, startW + (ev.clientX - startX)));
        leftRailEl.style.width = `${w}px`;
      };
      const onUp = () => {
        window.removeEventListener("mousemove", onMove);
        window.removeEventListener("mouseup", onUp);
      };
      window.addEventListener("mousemove", onMove);
      window.addEventListener("mouseup", onUp);
    };

    function highlightActiveThumb() {
      railContentEl.querySelectorAll(".ed-thumb-item").forEach((el) => {
        el.classList.toggle("active", Number(el.dataset.pidx) === state.activePageIdx);
      });
    }

    async function renderLeftRail() {
      if (thumbObserver) { thumbObserver.disconnect(); thumbObserver = null; }
      railContentEl.innerHTML = "";

      if (state.leftTab === "bookmarks") {
        const bms = state.fileInfo.bookmarks || [];
        if (!bms.length) {
          railContentEl.innerHTML = `<div style="padding:18px 8px;text-align:center;color:var(--text-muted);font-size:12px;">No outline bookmarks in this document.</div>`;
          return;
        }
        bms.forEach((b) => {
          const btn = document.createElement("button");
          btn.className = "tb-pop-item";
          btn.style.height = "auto";
          btn.style.padding = `6px 8px 6px ${8 + Math.max(0, (b.level - 1) * 12)}px`;
          btn.innerHTML = `<span style="flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escHtml(b.title)}</span><span class="mono" style="font-size:10.5px;color:var(--text-muted);">${b.page}</span>`;
          btn.onclick = () => jumpToPage(Math.max(0, (b.page || 1) - 1));
          railContentEl.appendChild(btn);
        });
        return;
      }

      if (state.leftTab === "search") {
        railContentEl.innerHTML = `
          <div style="display:flex;flex-direction:column;gap:8px;">
            <input type="search" id="railSearchInput" class="field-input" style="min-height:28px;height:28px;font-size:12px;" placeholder="Find in document…" value="${escHtml(state.searchQuery)}" />
            <div style="display:flex;align-items:center;justify-content:space-between;font-size:11px;color:var(--text-muted);">
              <label class="checkbox-row" style="font-size:11px;"><input type="checkbox" id="railSearchCase" ${state.searchMatchCase ? "checked" : ""} style="width:12px;height:12px;" /> Match case</label>
              <span id="railSearchCount" class="tabular">${state.searchQuery ? `${state.searchTotal} hit(s)` : ""}</span>
            </div>
            <div id="railSearchHits" style="display:flex;flex-direction:column;gap:4px;"></div>
          </div>
        `;
        const inp = railContentEl.querySelector("#railSearchInput");
        const chk = railContentEl.querySelector("#railSearchCase");
        const hitsEl = railContentEl.querySelector("#railSearchHits");
        const countEl = railContentEl.querySelector("#railSearchCount");

        const paintHits = () => {
          if (!state.searchQuery.trim()) {
            hitsEl.innerHTML = `<div style="padding:12px 4px;color:var(--text-muted);font-size:11.5px;">Type a phrase and press Enter to search all ${state.pages.length} page(s).</div>`;
            return;
          }
          if (!state.searchResults.length) {
            hitsEl.innerHTML = `<div style="padding:12px 4px;color:var(--text-muted);font-size:11.5px;">No matches found.</div>`;
            return;
          }
          hitsEl.innerHTML = state.searchResults.map((r) => `
            <button class="tb-pop-item" style="height:auto;flex-direction:column;align-items:flex-start;gap:2px;padding:7px 8px;border:1px solid var(--border-hairline);background:var(--surface-2);" data-srpage="${r.page - 1}">
              <div style="width:100%;display:flex;justify-content:space-between;font-size:11px;font-weight:600;color:var(--accent);" class="tabular">
                <span>Page ${r.page}</span><span>${r.count}×</span>
              </div>
              <div style="font-size:11px;color:var(--text-secondary);line-height:1.3;text-align:left;">${escHtml(r.snippet)}</div>
            </button>
          `).join("");
          hitsEl.querySelectorAll("[data-srpage]").forEach((b) => {
            b.onclick = () => {
              const idx = Number(b.dataset.srpage);
              state.searchActiveKey = `${idx + 1}_0`;
              jumpToPage(idx);
              refreshSearchHighlights();
            };
          });
        };

        const runSearch = async () => {
          state.searchQuery = inp.value;
          state.searchMatchCase = chk.checked;
          if (!state.searchQuery.trim()) {
            state.searchResults = [];
            state.searchTotal = 0;
            countEl.textContent = "";
            paintHits();
            refreshSearchHighlights();
            return;
          }
          countEl.textContent = "Searching…";
          const res = await call("searchDocumentText", state.fileInfo.path, state.searchQuery, state.searchMatchCase);
          state.searchResults = res.results || [];
          state.searchTotal = res.total || 0;
          countEl.textContent = `${state.searchTotal} hit(s)`;
          if (state.searchResults.length) {
            state.searchActiveKey = `${state.searchResults[0].page}_0`;
          }
          paintHits();
          refreshSearchHighlights();
        };

        inp.onkeydown = (e) => { if (e.key === "Enter") { e.preventDefault(); runSearch(); } };
        chk.onchange = runSearch;
        paintHits();
        return;
      }

      if (state.leftTab === "attachments") {
        const firstData = await ensurePageData(state.pages[0]);
        const atts = (firstData.attachments || []).filter((a) => !state.deletedAttachments.includes(a.name));
        railContentEl.innerHTML = `
          <button class="btn-secondary" id="edAddAttBtn" style="height:28px;font-size:12px;">${iconSvg("plus", 13, "currentColor")} Attach File</button>
          ${!atts.length && !state.addedAttachments.length ? `<div style="padding:14px 4px;text-align:center;color:var(--text-muted);font-size:12px;">No embedded files.</div>` : ""}
          ${atts.map((a) => `
            <div class="file-row" style="padding:7px 9px;">
              <div class="file-row-meta"><div class="file-row-name" style="font-size:12px;">${escHtml(a.name)}</div><div class="file-row-sub">${fmtBytes(a.size)}</div></div>
              <button class="mini-btn" data-delatt="${escHtml(a.name)}" style="height:20px;min-width:20px;">${iconSvg("x", 11, "currentColor")}</button>
            </div>
          `).join("")}
          ${state.addedAttachments.map((a, idx) => `
            <div class="file-row" style="padding:7px 9px;">
              <div class="file-row-meta"><div class="file-row-name" style="font-size:12px;">${escHtml(a.name)}</div><div class="file-row-sub">Pending</div></div>
              <button class="mini-btn" data-delnewatt="${idx}" style="height:20px;min-width:20px;">${iconSvg("x", 11, "currentColor")}</button>
            </div>
          `).join("")}
        `;
        railContentEl.querySelector("#edAddAttBtn").onclick = async () => {
          const picked = await call("pickFiles", "any", true);
          if (picked.length) {
            markDirty();
            for (const p of picked) state.addedAttachments.push({ path: p, name: p.split(/[\\/]/).pop() });
            renderLeftRail();
          }
        };
        railContentEl.querySelectorAll("[data-delatt]").forEach((b) => { b.onclick = () => { markDirty(); state.deletedAttachments.push(b.dataset.delatt); renderLeftRail(); }; });
        railContentEl.querySelectorAll("[data-delnewatt]").forEach((b) => { b.onclick = () => { state.addedAttachments.splice(Number(b.dataset.delnewatt), 1); renderLeftRail(); }; });
        return;
      }

      /* Virtualized Thumbnail List via IntersectionObserver */
      thumbObserver = new IntersectionObserver((entries) => {
        entries.forEach(async (entry) => {
          if (!entry.isIntersecting) return;
          const card = entry.target;
          if (card.dataset.thumbLoaded === "1") return;
          card.dataset.thumbLoaded = "1";
          const idx = Number(card.dataset.pidx);
          const pg = state.pages[idx];
          if (!pg || pg.blank) return;
          const url = await call("getPageUrl", state.fileInfo.path, pg.origIndex, 72, pg.rotation);
          const holder = card.querySelector(".ed-thumb-paper");
          if (holder && !holder.querySelector("img")) {
            const img = document.createElement("img");
            img.src = url;
            img.alt = `Page ${idx + 1}`;
            holder.innerHTML = "";
            holder.appendChild(img);
          }
        });
      }, { root: railContentEl, rootMargin: "260px 0px" });

      const frag = document.createDocumentFragment();
      state.pages.forEach((pg, idx) => {
        const aspect = (pg.rotation % 180 === 90 ? pg.width / pg.height : pg.height / pg.width);
        const hPx = Math.max(80, Math.min(240, Math.round(166 * aspect)));
        const card = document.createElement("div");
        card.className = `ed-thumb-item ${idx === state.activePageIdx ? "active" : ""}`;
        card.dataset.pidx = String(idx);
        card.innerHTML = `
          <div class="ed-thumb-paper" style="height:${hPx}px;">
            <span class="mono" style="font-size:10px;color:#94a3b8;">${pg.blank ? "Blank" : idx + 1}</span>
          </div>
          <div class="ed-thumb-meta">
            <span>${idx + 1}</span>
            <div class="ed-thumb-tools">
              <button class="mini-btn" style="height:18px;min-width:18px;padding:0 2px;" data-rot="-90" title="Rotate Left">${iconSvg("rotateLeft", 11, "currentColor")}</button>
              <button class="mini-btn" style="height:18px;min-width:18px;padding:0 2px;" data-rot="90" title="Rotate Right">${iconSvg("rotateRight", 11, "currentColor")}</button>
              ${state.pages.length > 1 ? `<button class="mini-btn" style="height:18px;min-width:18px;padding:0 2px;" data-del="1" title="Delete Page">${iconSvg("trash", 11, "currentColor")}</button>` : ""}
            </div>
          </div>
        `;
        card.onclick = (e) => {
          if (e.target.closest("button")) return;
          jumpToPage(idx);
        };
        card.querySelectorAll("[data-rot]").forEach((b) => {
          b.onclick = () => {
            pg.rotation = (pg.rotation + Number(b.dataset.rot) + 360) % 360;
            pg.hydrated = false;
            markDirty();
            renderLeftRail();
            buildCanvasSlots();
          };
        });
        const delBtn = card.querySelector("[data-del]");
        if (delBtn) {
          delBtn.onclick = () => {
            markDirty();
            state.pages.splice(idx, 1);
            state.activePageIdx = Math.min(state.activePageIdx, state.pages.length - 1);
            renderLeftRail();
            buildCanvasSlots();
            updateStatusbarDims();
          };
        }
        frag.appendChild(card);
        thumbObserver.observe(card);
      });
      railContentEl.appendChild(frag);
    }

    function insertBlankPageAt(afterIdx) {
      markDirty();
      state.pages.splice(afterIdx + 1, 0, {
        uid: `pg_blank_${Date.now()}`, origIndex: null, blank: true, rotation: 0,
        width: 595.28, height: 841.89,
        data: { width: 595.28, height: 841.89, spans: [], docFonts: [], builtinFonts: [], links: [], widgets: [], images: [], annots: [] },
        bgCanvas: null, hydrated: false,
      });
      updateStatusbarDims();
      renderLeftRail();
      buildCanvasSlots();
    }

    function jumpToPage(idx) {
      const clamped = Math.max(0, Math.min(state.pages.length - 1, idx));
      state.activePageIdx = clamped;
      updateStatusbarDims();
      highlightActiveThumb();
      if (state.viewMode === "single") {
        buildCanvasSlots();
      } else {
        const slot = scrollEl.querySelector(`[data-page-uid="${state.pages[clamped].uid}"]`);
        if (slot) slot.scrollIntoView({ behavior: "smooth", block: "start" });
      }
      renderSubbar();
      renderInspector();
    }

    /* ---------------- Virtualized Main Canvas ---------------- */
    function buildCanvasSlots() {
      const myToken = ++renderToken;
      clearFloatingUI(false);
      if (pageObserver) { pageObserver.disconnect(); pageObserver = null; }

      const visibleIndices = state.viewMode === "single"
        ? [state.activePageIdx]
        : state.pages.map((_, i) => i);

      const frag = document.createDocumentFragment();
      visibleIndices.forEach((pIdx) => {
        const pg = state.pages[pIdx];
        const w = (pg.rotation % 180 === 90 ? pg.height : pg.width) * state.zoom;
        const h = (pg.rotation % 180 === 90 ? pg.width : pg.height) * state.zoom;

        const slot = document.createElement("div");
        slot.className = "editor-page-slot";

        const wrap = document.createElement("div");
        wrap.className = "editor-page-wrapper";
        wrap.dataset.pageUid = pg.uid;
        wrap.dataset.pidx = String(pIdx);
        wrap.style.width = `${w}px`;
        wrap.style.height = `${h}px`;
        pg.hydrated = false;

        const placeholder = document.createElement("div");
        placeholder.className = "page-placeholder-shimmer";
        placeholder.textContent = pg.blank ? "Blank Page" : `Page ${pIdx + 1}`;
        wrap.appendChild(placeholder);
        slot.appendChild(wrap);

        const insBar = document.createElement("div");
        insBar.className = "insert-page-bar";
        insBar.innerHTML = `<button class="pill-toggle" style="height:22px;font-size:11px;display:inline-flex;align-items:center;gap:4px;">${iconSvg("plus", 11, "currentColor")} Insert blank page</button>`;
        insBar.querySelector("button").onclick = () => insertBlankPageAt(pIdx);
        slot.appendChild(insBar);

        frag.appendChild(slot);
      });

      scrollEl.replaceChildren(frag);

      pageObserver = new IntersectionObserver((entries) => {
        let bestVisible = null;
        let bestRatio = 0;
        entries.forEach((entry) => {
          const wrap = entry.target;
          const pIdx = Number(wrap.dataset.pidx);
          const pg = state.pages[pIdx];
          if (!pg) return;

          if (entry.isIntersecting) {
            if (!pg.hydrated) {
              hydratePage(wrap, pg, pIdx, myToken);
            }
            if (entry.intersectionRatio > bestRatio) {
              bestRatio = entry.intersectionRatio;
              bestVisible = pIdx;
            }
          }
        });
        if (bestVisible !== null && bestVisible !== state.activePageIdx && state.viewMode === "scroll") {
          state.activePageIdx = bestVisible;
          updateStatusbarDims();
          highlightActiveThumb();
          renderSubbar();
        }
        evictDistantPages();
      }, { root: scrollEl, rootMargin: "520px 0px", threshold: [0, 0.2, 0.5] });

      scrollEl.querySelectorAll(".editor-page-wrapper").forEach((wrap) => pageObserver.observe(wrap));

      // Eagerly hydrate the active page immediately
      const activeWrap = scrollEl.querySelector(`[data-page-uid="${state.pages[state.activePageIdx]?.uid}"]`);
      if (activeWrap) hydratePage(activeWrap, state.pages[state.activePageIdx], state.activePageIdx, myToken);
    }

    function evictDistantPages() {
      const hydrated = [];
      scrollEl.querySelectorAll(".editor-page-wrapper").forEach((wrap) => {
        const pIdx = Number(wrap.dataset.pidx);
        const pg = state.pages[pIdx];
        if (pg && pg.hydrated) hydrated.push({ wrap, pg, pIdx, dist: Math.abs(pIdx - state.activePageIdx) });
      });
      if (hydrated.length <= MAX_HYDRATED_PAGES) return;
      hydrated.sort((a, b) => b.dist - a.dist);
      const excess = hydrated.length - MAX_HYDRATED_PAGES;
      let removed = 0;
      for (const h of hydrated) {
        if (removed >= excess) break;
        if (h.dist <= 2 || pageHasEdits(h.pg)) continue;
        if (h.wrap.querySelector("#spanEditTxt")) continue;
        h.pg.hydrated = false;
        h.pg.bgCanvas = null;
        h.wrap.innerHTML = `<div class="page-placeholder-shimmer">Page ${h.pIdx + 1}</div>`;
        removed++;
      }
    }

    function refreshHydratedPages() {
      const myToken = renderToken;
      scrollEl.querySelectorAll(".editor-page-wrapper").forEach((wrap) => {
        const pIdx = Number(wrap.dataset.pidx);
        const pg = state.pages[pIdx];
        if (pg && pg.hydrated) {
          renderOverlayContents(wrap, pg, pg.data || { width: pg.width, height: pg.height, spans: [], widgets: [] });
        }
      });
      void myToken;
    }

    function refreshSearchHighlights() {
      scrollEl.querySelectorAll(".editor-page-wrapper").forEach((wrap) => {
        const pIdx = Number(wrap.dataset.pidx);
        const overlay = wrap.querySelector(".editor-overlay-layer");
        if (overlay) renderSearchRects(overlay, pIdx);
      });
    }

    function renderSearchRects(overlay, pIdx) {
      overlay.querySelectorAll(".search-hit-rect").forEach((n) => n.remove());
      const entry = state.searchResults.find((r) => r.page === pIdx + 1);
      if (!entry || !entry.rects) return;
      entry.rects.forEach((rect, rIdx) => {
        const el = document.createElement("div");
        el.className = `search-hit-rect ${state.searchActiveKey === `${pIdx + 1}_${rIdx}` ? "active" : ""}`;
        el.style.left = `${rect[0] * state.zoom}px`;
        el.style.top = `${rect[1] * state.zoom}px`;
        el.style.width = `${Math.max(4, (rect[2] - rect[0]) * state.zoom)}px`;
        el.style.height = `${Math.max(6, (rect[3] - rect[1]) * state.zoom)}px`;
        overlay.appendChild(el);
      });
    }

    async function hydratePage(wrap, pg, pIdx, myToken) {
      pg.hydrated = true;
      const pdata = await ensurePageData(pg);
      if (myToken !== renderToken || !wrap.isConnected) return;

      const w = (pg.rotation % 180 === 90 ? pg.height : pg.width) * state.zoom;
      const h = (pg.rotation % 180 === 90 ? pg.width : pg.height) * state.zoom;
      wrap.style.width = `${w}px`;
      wrap.style.height = `${h}px`;

      wrap.innerHTML = "";

      if (!pg.blank) {
        const img = document.createElement("img");
        const url = await call("getPageUrl", state.fileInfo.path, pg.origIndex, Math.round(96 * state.zoom), pg.rotation);
        if (myToken !== renderToken || !wrap.isConnected) return;
        img.src = url;
        img.style.cssText = "width:100%;height:100%;display:block;border-radius:2px;pointer-events:none;";
        img.onload = () => {
          try {
            const cvs = document.createElement("canvas");
            cvs.width = img.naturalWidth || Math.round(w);
            cvs.height = img.naturalHeight || Math.round(h);
            cvs.getContext("2d", { willReadFrequently: true }).drawImage(img, 0, 0, cvs.width, cvs.height);
            pg.bgCanvas = cvs;
            wrap.querySelectorAll(".text-cover[data-cov-bbox]").forEach((cov) => {
              const bb = JSON.parse(cov.dataset.covBbox);
              cov.style.backgroundColor = sampleBgColor(pg, bb, pdata);
            });
          } catch (_) {}
        };
        wrap.appendChild(img);
      }

      const overlay = document.createElement("div");
      overlay.className = "editor-overlay-layer";
      wrap.appendChild(overlay);
      renderOverlayContents(wrap, pg, pdata);

      if (pIdx === state.activePageIdx) {
        updateStatusbarDims();
        renderSubbar();
      }
    }

    function renderOverlayContents(wrap, pg, pdata) {
      const overlay = wrap.querySelector(".editor-overlay-layer");
      if (!overlay) return;
      const pIdx = Number(wrap.dataset.pidx);
      overlay.innerHTML = "";

      renderSearchRects(overlay, pIdx);

      // 1. Existing PDF Text Layer (Selectable + Click-to-Edit Inline like Sejda)
      if (state.activeTool === "text" && pg.rotation === 0 && pdata.spans && pdata.spans.length) {
        const textLayer = document.createElement("div");
        textLayer.className = "editor-text-layer";
        const spanLookup = new Map();

        pdata.spans.forEach((sp) => {
          const editKey = `${pg.uid}_${sp.id}`;
          const edited = state.textEdits[editKey];
          const [x0, y0, x1, y1] = sp.bbox;
          spanLookup.set(sp.id, sp);

          if (edited) {
            const cov = document.createElement("span");
            cov.className = "text-cover";
            cov.dataset.coverKey = editKey;
            cov.dataset.covBbox = JSON.stringify(sp.bbox);
            cov.style.left = `${(x0 - 1) * state.zoom}px`;
            cov.style.top = `${(y0 - 1) * state.zoom}px`;
            cov.style.width = `${Math.max(8, (x1 - x0 + 2) * state.zoom)}px`;
            cov.style.height = `${Math.max(8, (y1 - y0 + 2) * state.zoom)}px`;
            cov.style.backgroundColor = sampleBgColor(pg, sp.bbox, pdata);
            overlay.appendChild(cov);

            if (!edited.deleted) {
              const edDiv = buildCommittedEditElement(overlay, pg, pdata, sp, edited);
              edDiv.dataset.committedKey = editKey;
              overlay.appendChild(edDiv);
            }
          }

          const div = document.createElement("div");
          div.className = `pdf-span-hitbox ${edited ? "edited" : ""}`;
          div.dataset.spanId = sp.id;
          div.style.left = `${x0 * state.zoom}px`;
          div.style.top = `${y0 * state.zoom}px`;
          div.style.minWidth = `${Math.max(12, (x1 - x0) * state.zoom)}px`;
          div.style.height = `${Math.max(12, (y1 - y0) * state.zoom)}px`;
          div.style.fontSize = `${sp.size * state.zoom}px`;
          div.style.fontFamily = sp.cssFamily || "'Arial', sans-serif";
          div.style.fontWeight = sp.bold ? "700" : "400";
          div.style.fontStyle = sp.italic ? "italic" : "normal";
          div.textContent = sp.text;

          div.addEventListener("mouseenter", () => { if (!edited) renderSubbar(sp); });
          div.addEventListener("mouseleave", () => { if (!edited) renderSubbar(null); });

          let downX = 0, downY = 0;
          div.addEventListener("mousedown", (e) => {
            if (eyedropperActive) return;
            downX = e.clientX;
            downY = e.clientY;
            if (activeSelectionBar) { activeSelectionBar.remove(); activeSelectionBar = null; }
          });

          div.addEventListener("mouseup", (e) => {
            if (eyedropperActive) return;
            e.stopPropagation();
            const dist = Math.hypot(e.clientX - downX, e.clientY - downY);
            const sel = window.getSelection();
            const selText = sel ? sel.toString() : "";
            if (dist >= 8 && selText.trim().length >= 2) {
              showSelectionActionBar(overlay, pg, pdata, sel, spanLookup);
            } else {
              if (sel) sel.removeAllRanges();
              openInlineSpanEditor(overlay, pg, pdata, sp, div);
            }
          });

          textLayer.appendChild(div);
        });

        textLayer.addEventListener("mouseup", (e) => {
          if (eyedropperActive || e.target !== textLayer) return;
          const sel = window.getSelection();
          const selText = sel ? sel.toString() : "";
          if (selText.trim().length >= 2) {
            e.stopPropagation();
            showSelectionActionBar(overlay, pg, pdata, sel, spanLookup);
          }
        });

        overlay.appendChild(textLayer);
      }

      // 2. Existing AcroForm Widgets
      (pdata.widgets || []).forEach((wd) => {
        if (state.deletedWidgets.some((d) => d.pageUid === pg.uid && d.name === wd.name)) return;
        overlay.appendChild(renderWidgetOverlay(pg, wd, false));
      });

      // 3. Added New Form Fields
      state.newFields.filter((f) => f.pageUid === pg.uid).forEach((nf) => {
        overlay.appendChild(renderWidgetOverlay(pg, nf, true));
      });

      // 4. Whiteouts
      state.whiteouts.filter((wo) => wo.pageUid === pg.uid).forEach((wo) => {
        const el = makePositionedBox(wo);
        el.style.background = wo.trueRedact ? "rgba(15, 23, 42, 0.86)" : "#ffffff";
        el.style.border = `1px dashed ${wo.trueRedact ? "#b91c1c" : "#94a3b8"}`;
        if (wo.trueRedact) el.innerHTML = `<span class="mono" style="color:#fff;font-size:9px;padding:2px;">REDACT</span>`;
        overlay.appendChild(el);
      });

      // 5. Added Objects
      state.objects.filter((o) => o.pageUid === pg.uid).forEach((obj) => {
        if (obj.kind === "annotation" && !state.showAnnotations) return;
        overlay.appendChild(renderAddedObject(overlay, pg, pdata, obj));
      });

      setupOverlayInteraction(overlay, pg, pdata);
    }

    function syncOverlaySpanEdit(overlay, pg, pdata, sp, editKey) {
      overlay.querySelectorAll(`[data-cover-key="${editKey}"], [data-committed-key="${editKey}"]`).forEach((n) => n.remove());
      const edited = state.textEdits[editKey];
      const hitbox = overlay.querySelector(`.pdf-span-hitbox[data-span-id="${sp.id}"]`);
      if (hitbox) hitbox.classList.toggle("edited", Boolean(edited));
      if (edited) {
        const [x0, y0, x1, y1] = sp.bbox;
        const cov = document.createElement("span");
        cov.className = "text-cover";
        cov.dataset.coverKey = editKey;
        cov.dataset.covBbox = JSON.stringify(sp.bbox);
        cov.style.left = `${(x0 - 1) * state.zoom}px`;
        cov.style.top = `${(y0 - 1) * state.zoom}px`;
        cov.style.width = `${Math.max(8, (x1 - x0 + 2) * state.zoom)}px`;
        cov.style.height = `${Math.max(8, (y1 - y0 + 2) * state.zoom)}px`;
        cov.style.backgroundColor = sampleBgColor(pg, sp.bbox, pdata);
        overlay.appendChild(cov);
        if (!edited.deleted) {
          const edDiv = buildCommittedEditElement(overlay, pg, pdata, sp, edited);
          edDiv.dataset.committedKey = editKey;
          overlay.appendChild(edDiv);
        }
      }
    }

    function syncOverlayNewObj(overlay, pg, pdata, obj) {
      overlay.querySelectorAll(`[data-obj-uid="${obj.uid}"]`).forEach((n) => n.remove());
      if (state.objects.some((o) => o.uid === obj.uid)) {
        overlay.appendChild(renderAddedObject(overlay, pg, pdata, obj));
      }
    }

    function buildCommittedEditElement(overlay, pg, pdata, sp, edited) {
      const [x0, y0] = sp.bbox;
      const dx = edited.dx || 0;
      const dy = edited.dy || 0;
      const el = document.createElement("div");
      el.className = "text-editable";
      el.dataset.committedKey = `${pg.uid}_${sp.id}`;
      el.style.left = `${(x0 + dx) * state.zoom - 2}px`;
      el.style.top = `${(y0 + dy) * state.zoom}px`;
      el.style.fontSize = `${edited.size * state.zoom}px`;
      el.style.fontFamily = edited.cssFamily || sp.cssFamily || "'Arial', sans-serif";
      el.style.fontWeight = edited.bold ? "700" : "400";
      el.style.fontStyle = edited.italic ? "italic" : "normal";
      el.style.color = edited.color;
      el.style.textAlign = edited.align || "left";
      el.textContent = edited.newText;

      let moved = false;
      el.onmousedown = (e) => {
        if (eyedropperActive) return;
        e.stopPropagation();
        moved = false;
        const sx = e.clientX, sy = e.clientY;
        const origDx = edited.dx || 0, origDy = edited.dy || 0;
        const onMove = (ev) => {
          if (Math.hypot(ev.clientX - sx, ev.clientY - sy) < 5) return;
          moved = true;
          edited.dx = origDx + (ev.clientX - sx) / state.zoom;
          edited.dy = origDy + (ev.clientY - sy) / state.zoom;
          el.style.left = `${(x0 + edited.dx) * state.zoom - 2}px`;
          el.style.top = `${(y0 + edited.dy) * state.zoom}px`;
        };
        const onUp = () => {
          window.removeEventListener("mousemove", onMove);
          window.removeEventListener("mouseup", onUp);
          if (moved) markDirty();
          else openInlineSpanEditor(overlay, pg, pdata, sp, el);
        };
        window.addEventListener("mousemove", onMove);
        window.addEventListener("mouseup", onUp);
      };
      return el;
    }

    function openInlineSpanEditor(overlay, pg, pdata, sp, targetEl) {
      clearFloatingUI(true);
      const editKey = `${pg.uid}_${sp.id}`;
      const cur = state.textEdits[editKey] ? { ...state.textEdits[editKey] } : {
        pageUid: pg.uid,
        pageIndex: pg.origIndex,
        spanId: sp.id,
        bbox: [...sp.bbox],
        pdfBbox: sp.pdfBbox || [...sp.bbox],
        origin: [...sp.origin],
        dx: 0,
        dy: 0,
        newText: sp.text,
        size: sp.size,
        font: sp.font,
        fontDisplayName: sp.fontDisplayName || sp.font,
        fontId: sp.fontId || "helv",
        systemFamily: sp.systemFamily || "Arial",
        cssFamily: sp.cssFamily || "'Arial', sans-serif",
        docFontXref: sp.docFontXref || null,
        useEmbeddedFont: Boolean(sp.docFontXref),
        bold: Boolean(sp.bold),
        italic: Boolean(sp.italic),
        color: sp.color || "#000000",
        align: "left",
        deleted: false,
      };

      Object.assign(state.subStyle, {
        fontId: cur.fontId, fontDisplayName: cur.fontDisplayName,
        systemFamily: cur.systemFamily, cssFamily: cur.cssFamily,
        size: cur.size, bold: cur.bold, italic: cur.italic, color: cur.color,
      });

      if (targetEl && targetEl.classList.contains("text-editable")) {
        targetEl.style.display = "none";
      }

      let liveCover = overlay.querySelector(`.text-cover[data-live-for="${editKey}"]`);
      if (!liveCover) {
        const [x0, y0, x1, y1] = sp.bbox;
        liveCover = document.createElement("span");
        liveCover.className = "text-cover";
        liveCover.dataset.liveFor = editKey;
        liveCover.style.left = `${(x0 - 1) * state.zoom}px`;
        liveCover.style.top = `${(y0 - 1) * state.zoom}px`;
        liveCover.style.width = `${Math.max(8, (x1 - x0 + 2) * state.zoom)}px`;
        liveCover.style.height = `${Math.max(8, (y1 - y0 + 2) * state.zoom)}px`;
        liveCover.style.backgroundColor = sampleBgColor(pg, sp.bbox, pdata);
        overlay.appendChild(liveCover);
      }

      const [x0, y0] = sp.bbox;
      const boxEl = document.createElement("div");
      boxEl.id = "spanEditTxt";
      boxEl.className = "text-editable editing";
      boxEl.contentEditable = "true";
      boxEl.spellcheck = false;
      boxEl.textContent = cur.deleted ? "" : cur.newText;

      const syncBox = () => {
        boxEl.style.left = `${(x0 + (cur.dx || 0)) * state.zoom - 2}px`;
        boxEl.style.top = `${(y0 + (cur.dy || 0)) * state.zoom}px`;
        boxEl.style.fontSize = `${cur.size * state.zoom}px`;
        boxEl.style.fontFamily = cur.cssFamily;
        boxEl.style.fontWeight = cur.bold ? "700" : "400";
        boxEl.style.fontStyle = cur.italic ? "italic" : "normal";
        boxEl.style.color = cur.color;
        boxEl.style.textAlign = cur.align || "left";
      };
      syncBox();

      const commit = (cancelOnly = false) => {
        if (!boxEl.isConnected) return;
        activeFloatCleanup = null;
        window.removeEventListener("mousedown", onOutside, true);
        const val = (boxEl.innerText || "").replace(/\r?\n$/, "");
        if (!cancelOnly) {
          const changed =
            val !== sp.text || cur.size !== sp.size || cur.bold !== Boolean(sp.bold) ||
            cur.italic !== Boolean(sp.italic) || cur.color !== sp.color ||
            cur.fontId !== sp.fontId || (cur.dx || 0) !== 0 || (cur.dy || 0) !== 0 ||
            cur.align !== "left";
          if (!val.trim()) {
            snapshot();
            state.textEdits[editKey] = { ...cur, newText: "", deleted: true };
          } else if (changed || state.textEdits[editKey]) {
            snapshot();
            state.textEdits[editKey] = { ...cur, newText: val, deleted: false };
          }
        }
        barEl.remove();
        boxEl.remove();
        liveCover.remove();
        syncOverlaySpanEdit(overlay, pg, pdata, sp, editKey);
        renderInspector();
      };

      const barEl = createSejdaFloatingBar({
        cur, pdata, overlay, pg,
        onChange: () => {
          syncBox();
          Object.assign(state.subStyle, {
            fontId: cur.fontId, fontDisplayName: cur.fontDisplayName,
            systemFamily: cur.systemFamily, cssFamily: cur.cssFamily,
            size: cur.size, bold: cur.bold, italic: cur.italic, color: cur.color,
          });
        },
        onDragMove: (ddx, ddy) => {
          cur.dx = (cur.dx || 0) + ddx;
          cur.dy = (cur.dy || 0) + ddy;
          syncBox();
          positionFloatBar();
        },
        onLink: () => {
          const uri = window.prompt("Hyperlink URL for this text:", "https://");
          if (uri) {
            snapshot();
            const r = boxEl.getBoundingClientRect();
            const ovr = overlay.getBoundingClientRect();
            state.objects.push({
              uid: `lnk_${Date.now()}`, pageUid: pg.uid, kind: "link",
              bbox: [(r.left - ovr.left) / state.zoom, (r.top - ovr.top) / state.zoom, (r.right - ovr.left) / state.zoom, (r.bottom - ovr.top) / state.zoom],
              uri,
            });
            toast("Hyperlink added.", "success");
          }
        },
        onDuplicate: () => {
          const val = (boxEl.innerText || "").trim() || cur.newText;
          snapshot();
          const clone = {
            uid: `obj_${Date.now()}`, pageUid: pg.uid, kind: "text",
            bbox: [x0 + (cur.dx || 0), y0 + (cur.dy || 0) + cur.size * 1.4, x0 + (cur.dx || 0) + 240, y0 + (cur.dy || 0) + cur.size * 2.8],
            text: val, size: cur.size, color: cur.color, bold: cur.bold, italic: cur.italic,
            fontId: cur.fontId, fontDisplayName: cur.fontDisplayName, systemFamily: cur.systemFamily, cssFamily: cur.cssFamily, align: cur.align,
          };
          state.objects.push(clone);
          commit(false);
          syncOverlayNewObj(overlay, pg, pdata, clone);
        },
        onDelete: () => {
          activeFloatCleanup = null;
          window.removeEventListener("mousedown", onOutside, true);
          snapshot();
          state.textEdits[editKey] = { ...cur, newText: "", deleted: true };
          barEl.remove();
          boxEl.remove();
          liveCover.remove();
          syncOverlaySpanEdit(overlay, pg, pdata, sp, editKey);
          renderInspector();
        },
        focusTarget: () => boxEl.focus(),
      });

      function positionFloatBar() {
        const leftPx = Math.max(4, (x0 + (cur.dx || 0)) * state.zoom - 2);
        const topPx = (y0 + (cur.dy || 0)) * state.zoom - 42;
        barEl.style.left = `${leftPx}px`;
        barEl.style.top = `${topPx < 0 ? (y0 + (cur.dy || 0)) * state.zoom + cur.size * state.zoom + 10 : topPx}px`;
      }
      positionFloatBar();
      activeFloatCleanup = commit;

      const onOutside = (e) => {
        if (eyedropperActive) return;
        if (e.target === boxEl || boxEl.contains(e.target) || barEl.contains(e.target) || e.target.closest("#appModal")) return;
        lastOutsideCommitEvent = e;
        commit(false);
      };

      boxEl.addEventListener("mousedown", (e) => e.stopPropagation());
      boxEl.addEventListener("mouseup", (e) => e.stopPropagation());
      boxEl.addEventListener("keydown", (e) => {
        if (e.key === "Escape") { e.preventDefault(); commit(true); }
      });

      overlay.appendChild(boxEl);
      overlay.appendChild(barEl);

      setTimeout(() => {
        window.addEventListener("mousedown", onOutside, true);
        boxEl.focus();
        try {
          const range = document.createRange();
          range.selectNodeContents(boxEl);
          range.collapse(false);
          const sel = window.getSelection();
          sel.removeAllRanges();
          sel.addRange(range);
        } catch (_) {}
      }, 10);
    }

    function openInlineNewTextEditor(overlay, pg, pdata, obj, selectAll = false) {
      clearFloatingUI(true);
      const cur = obj;
      const boxEl = document.createElement("div");
      boxEl.id = "spanEditTxt";
      boxEl.className = "text-editable editing";
      boxEl.contentEditable = "true";
      boxEl.spellcheck = false;
      boxEl.textContent = cur.text || "Type your text";

      const syncBox = () => {
        boxEl.style.left = `${cur.bbox[0] * state.zoom}px`;
        boxEl.style.top = `${cur.bbox[1] * state.zoom}px`;
        boxEl.style.fontSize = `${cur.size * state.zoom}px`;
        boxEl.style.fontFamily = cur.cssFamily || "'Arial', sans-serif";
        boxEl.style.fontWeight = cur.bold ? "700" : "400";
        boxEl.style.fontStyle = cur.italic ? "italic" : "normal";
        boxEl.style.color = cur.color || "#0f172a";
        boxEl.style.textAlign = cur.align || "left";
      };
      syncBox();

      const commit = (cancelOnly = false) => {
        if (!boxEl.isConnected) return;
        activeFloatCleanup = null;
        window.removeEventListener("mousedown", onOutside, true);
        const val = (boxEl.innerText || "").replace(/\r?\n$/, "");
        if (!cancelOnly) {
          if (!val.trim()) {
            state.objects = state.objects.filter((o) => o.uid !== cur.uid);
          } else {
            cur.text = val;
            cur.bbox[2] = cur.bbox[0] + Math.max(40, boxEl.offsetWidth / state.zoom);
            cur.bbox[3] = cur.bbox[1] + Math.max(cur.size * 1.3, boxEl.offsetHeight / state.zoom);
          }
        }
        barEl.remove();
        boxEl.remove();
        syncOverlayNewObj(overlay, pg, pdata, cur);
        renderInspector();
      };

      const barEl = createSejdaFloatingBar({
        cur, pdata, overlay, pg,
        onChange: syncBox,
        onDragMove: (ddx, ddy) => {
          cur.bbox = [cur.bbox[0] + ddx, cur.bbox[1] + ddy, cur.bbox[2] + ddx, cur.bbox[3] + ddy];
          syncBox();
          positionFloatBar();
        },
        onLink: () => {
          const uri = window.prompt("Hyperlink URL:", "https://");
          if (uri) {
            state.objects.push({ uid: `lnk_${Date.now()}`, pageUid: pg.uid, kind: "link", bbox: [...cur.bbox], uri });
            toast("Link added.", "success");
          }
        },
        onDuplicate: () => {
          snapshot();
          const clone = {
            ...JSON.parse(JSON.stringify(cur)),
            uid: `obj_${Date.now()}`,
            bbox: [cur.bbox[0], cur.bbox[1] + cur.size * 1.4, cur.bbox[2], cur.bbox[3] + cur.size * 1.4],
          };
          state.objects.push(clone);
          commit(false);
          syncOverlayNewObj(overlay, pg, pdata, clone);
        },
        onDelete: () => {
          activeFloatCleanup = null;
          window.removeEventListener("mousedown", onOutside, true);
          snapshot();
          state.objects = state.objects.filter((o) => o.uid !== cur.uid);
          barEl.remove();
          boxEl.remove();
          syncOverlayNewObj(overlay, pg, pdata, cur);
          renderInspector();
        },
        focusTarget: () => boxEl.focus(),
      });

      function positionFloatBar() {
        const topPx = cur.bbox[1] * state.zoom - 42;
        barEl.style.left = `${Math.max(4, cur.bbox[0] * state.zoom)}px`;
        barEl.style.top = `${topPx < 0 ? cur.bbox[1] * state.zoom + cur.size * state.zoom + 10 : topPx}px`;
      }
      positionFloatBar();
      activeFloatCleanup = commit;

      const onOutside = (e) => {
        if (eyedropperActive) return;
        if (e.target === boxEl || boxEl.contains(e.target) || barEl.contains(e.target) || e.target.closest("#appModal")) return;
        lastOutsideCommitEvent = e;
        commit(false);
      };

      boxEl.addEventListener("mousedown", (e) => e.stopPropagation());
      boxEl.addEventListener("mouseup", (e) => e.stopPropagation());
      boxEl.addEventListener("keydown", (e) => {
        if (e.key === "Escape") { e.preventDefault(); commit(true); }
      });

      overlay.appendChild(boxEl);
      overlay.appendChild(barEl);

      setTimeout(() => {
        window.addEventListener("mousedown", onOutside, true);
        boxEl.focus();
        if (selectAll) {
          try {
            const range = document.createRange();
            range.selectNodeContents(boxEl);
            const sel = window.getSelection();
            sel.removeAllRanges();
            sel.addRange(range);
          } catch (_) {}
        }
      }, 10);
    }

    function createSejdaFloatingBar({ cur, pdata, overlay, pg, onChange, onDragMove, onLink, onDuplicate, onDelete, focusTarget }) {
      const bar = document.createElement("div");
      bar.className = "sejda-float-bar";
      bar.addEventListener("mousedown", (e) => e.stopPropagation());

      bar.innerHTML = `
        <button class="fb-btn ${cur.bold ? "active" : ""}" id="inBold" title="Bold" style="font-weight:800;">B</button>
        <button class="fb-btn ${cur.italic ? "active" : ""}" id="inItalic" title="Italic" style="font-style:italic;font-family:Georgia,serif;">I</button>
        <div style="position:relative;">
          <button class="fb-btn" id="inAlignBtn" title="Text alignment">${iconSvg("alignLeft", 13, "currentColor")}${iconSvg("chevronDown", 10, "currentColor")}</button>
          <div class="fb-popover hidden" id="inAlignPop" style="min-width:120px;">
            ${["left", "center", "right", "justify"].map((al) => `<button class="fb-menu-item ${cur.align === al ? "selected" : ""}" data-al="${al}">${al[0].toUpperCase() + al.slice(1)}</button>`).join("")}
          </div>
        </div>
        <div style="position:relative;">
          <button class="fb-btn tabular" id="inSizeBtn" title="Font size"><span id="inSizeLbl">${Math.round(cur.size)}</span> pt ${iconSvg("chevronDown", 10, "currentColor")}</button>
          <div class="fb-popover hidden" id="inSizePop" style="min-width:120px;">
            <input type="number" id="inSizeInput" class="field-input" value="${cur.size}" min="4" max="144" step="0.5" style="min-height:26px;height:26px;margin-bottom:5px;" />
            ${FONT_PRESET_SIZES.map((sz) => `<button class="fb-menu-item ${Math.round(cur.size) === sz ? "selected" : ""}" data-sz="${sz}">${sz}</button>`).join("")}
          </div>
        </div>
        <div style="position:relative;">
          <button class="fb-btn" id="inFontBtn" title="Font family"><span id="inFontLbl" style="max-width:124px;overflow:hidden;text-overflow:ellipsis;">${escHtml(cur.fontDisplayName || "Helvetica")}</span> ${iconSvg("chevronDown", 10, "currentColor")}</button>
          <div class="fb-popover hidden" id="inFontPop" style="min-width:255px;"></div>
        </div>
        <div style="position:relative;">
          <button class="fb-btn" id="inColBtn" title="Color">
            <span id="inColDot" style="width:13px;height:13px;border-radius:3px;background:${cur.color};border:1px solid var(--border-strong);"></span>
            ${iconSvg("chevronDown", 10, "currentColor")}
          </button>
          <div class="fb-popover hidden" id="inColPop" style="min-width:196px;"></div>
        </div>
        <span class="fb-sep"></span>
        <button class="fb-btn" id="inLinkBtn" title="Create link">${iconSvg("link", 13, "currentColor")}</button>
        <button class="fb-btn" id="inMoveBtn" title="Drag to move text" style="cursor:move;">${iconSvg("move", 13, "currentColor")}</button>
        <button class="fb-btn" id="inDupBtn" title="Duplicate">${iconSvg("copy", 13, "currentColor")}</button>
        <button class="fb-btn" id="inDelete" title="Delete" style="color:var(--error);">${iconSvg("trash", 13, "currentColor")}</button>
        <button class="fb-btn" id="inDone" title="Apply text edit" style="background:var(--accent);color:var(--text-on-accent);font-weight:700;margin-left:2px;">${iconSvg("check", 13, "currentColor")}</button>
      `;

      const closeAllPops = (except = null) => {
        bar.querySelectorAll(".fb-popover").forEach((p) => { if (p !== except) p.classList.add("hidden"); });
      };

      bar.querySelector("#inBold").onclick = () => {
        cur.bold = !cur.bold;
        bar.querySelector("#inBold").classList.toggle("active", cur.bold);
        onChange(); focusTarget();
      };
      bar.querySelector("#inItalic").onclick = () => {
        cur.italic = !cur.italic;
        bar.querySelector("#inItalic").classList.toggle("active", cur.italic);
        onChange(); focusTarget();
      };

      const alignPop = bar.querySelector("#inAlignPop");
      bar.querySelector("#inAlignBtn").onclick = () => { closeAllPops(alignPop); alignPop.classList.toggle("hidden"); };
      alignPop.querySelectorAll("[data-al]").forEach((b) => {
        b.onclick = () => { cur.align = b.dataset.al; alignPop.classList.add("hidden"); onChange(); focusTarget(); };
      });

      const sizePop = bar.querySelector("#inSizePop");
      const sizeLbl = bar.querySelector("#inSizeLbl");
      const sizeInp = bar.querySelector("#inSizeInput");
      bar.querySelector("#inSizeBtn").onclick = () => { closeAllPops(sizePop); sizePop.classList.toggle("hidden"); sizeInp.focus(); };
      sizeInp.oninput = () => { cur.size = Math.max(4, Number(sizeInp.value) || cur.size); sizeLbl.textContent = Math.round(cur.size); onChange(); };
      sizePop.querySelectorAll("[data-sz]").forEach((b) => {
        b.onclick = () => { cur.size = Number(b.dataset.sz); sizeInp.value = cur.size; sizeLbl.textContent = cur.size; sizePop.classList.add("hidden"); onChange(); focusTarget(); };
      });

      const fontPop = bar.querySelector("#inFontPop");
      const fontLbl = bar.querySelector("#inFontLbl");
      const renderFontPop = () => {
        const builtins = (pdata && pdata.builtinFonts && pdata.builtinFonts.length) ? pdata.builtinFonts : [
          { id: "helv", name: "Helvetica", css: "'Helvetica', 'Arial', sans-serif" },
          { id: "Arial", name: "Arial", css: "'Arial', sans-serif" },
          { id: "tiro", name: "Times-Roman", css: "'Times New Roman', serif" },
          { id: "Times New Roman", name: "Times New Roman", css: "'Times New Roman', serif" },
          { id: "cour", name: "Courier", css: "'Courier New', monospace" },
          { id: "Calibri", name: "Calibri", css: "'Calibri', sans-serif" },
          { id: "Segoe UI", name: "Segoe UI", css: "'Segoe UI', sans-serif" },
        ];
        const docFonts = (pdata && pdata.docFonts) || [];
        fontPop.innerHTML = `
          <button class="fb-menu-item" id="fbMoreFontsBtn" style="color:var(--accent);font-weight:600;border-bottom:1px solid var(--border-hairline);margin-bottom:4px;">+ More Local Windows Fonts…</button>
          ${docFonts.length ? `<div style="font-size:10px;color:var(--text-muted);padding:4px 8px;text-transform:uppercase;letter-spacing:0.06em;">Document Fonts</div>` : ""}
          ${docFonts.map((df) => `
            <button class="fb-menu-item ${cur.docFontXref === df.xref && cur.useEmbeddedFont ? "selected" : ""}" data-dfxref="${df.xref}" data-dfname="${escHtml(df.name)}" data-dfcss="${escHtml(df.cssFamily || ("'" + df.name + "'"))}">
              <span style="font-family:${escHtml(df.cssFamily || "inherit")};">${escHtml(df.name)}</span>
              <span style="font-size:10px;color:var(--brass);">${df.isSubset ? "Subset" : "Doc"}</span>
            </button>
          `).join("")}
          <div style="font-size:10px;color:var(--text-muted);padding:4px 8px;text-transform:uppercase;letter-spacing:0.06em;margin-top:4px;">Standard Fonts</div>
          ${builtins.map((bf) => `
            <button class="fb-menu-item ${cur.fontId === bf.id && !cur.useEmbeddedFont ? "selected" : ""}" data-bfid="${escHtml(bf.id)}" data-bfname="${escHtml(bf.name)}" data-bfcss="${escHtml(bf.css)}">
              <span style="font-family:${escHtml(bf.css)};">${escHtml(bf.name)}</span>
              ${cur.fontId === bf.id ? iconSvg("check", 12, "var(--accent)") : ""}
            </button>
          `).join("")}
        `;
        fontPop.querySelectorAll("[data-bfid]").forEach((b) => {
          b.onclick = () => {
            cur.fontId = b.dataset.bfid;
            cur.fontDisplayName = b.dataset.bfname;
            cur.systemFamily = b.dataset.bfname === "Helvetica" ? "Arial" : (b.dataset.bfname === "Times-Roman" ? "Times New Roman" : (b.dataset.bfname === "Courier" ? "Courier New" : b.dataset.bfname));
            cur.cssFamily = b.dataset.bfcss;
            cur.useEmbeddedFont = false;
            fontLbl.textContent = cur.fontDisplayName;
            fontPop.classList.add("hidden");
            onChange(); focusTarget();
          };
        });
        fontPop.querySelectorAll("[data-dfxref]").forEach((b) => {
          b.onclick = () => {
            const xref = Number(b.dataset.dfxref);
            cur.fontId = `doc_xref_${xref}`;
            cur.docFontXref = xref;
            cur.fontDisplayName = b.dataset.dfname;
            cur.cssFamily = `'${b.dataset.dfcss}', '${b.dataset.dfname}', sans-serif`;
            cur.useEmbeddedFont = true;
            fontLbl.textContent = cur.fontDisplayName;
            fontPop.classList.add("hidden");
            onChange(); focusTarget();
          };
        });
        fontPop.querySelector("#fbMoreFontsBtn").onclick = () => {
          fontPop.classList.add("hidden");
          openWindowsFontsModal((wf) => {
            ensureWinFontLoaded(wf.name, wf.file);
            cur.fontId = wf.name; cur.fontDisplayName = wf.name; cur.systemFamily = wf.name;
            cur.cssFamily = `'${wf.name}', sans-serif`; cur.useEmbeddedFont = false;
            fontLbl.textContent = wf.name;
            onChange(); focusTarget();
          });
        };
      };
      bar.querySelector("#inFontBtn").onclick = () => { closeAllPops(fontPop); renderFontPop(); fontPop.classList.toggle("hidden"); };

      const colPop = bar.querySelector("#inColPop");
      const colDot = bar.querySelector("#inColDot");
      const applyColor = (hex) => {
        cur.color = hex;
        colDot.style.background = hex;
        if (!state.recentColors.includes(hex)) state.recentColors = [hex, ...state.recentColors].slice(0, 7);
        onChange();
      };
      const renderColPop = () => {
        colPop.innerHTML = `
          <div class="fb-color-grid">
            ${MATERIAL_SWATCHES.map((c) => `<button class="fb-swatch" data-c="${c}" style="background:${c};" title="${c}"></button>`).join("")}
          </div>
          <div style="display:flex;gap:6px;margin-bottom:6px;align-items:center;">
            <input type="color" id="fbColNative" value="${cur.color.startsWith("#") ? cur.color : "#000000"}" style="width:28px;height:24px;padding:0;border:1px solid var(--border-subtle);" />
            <input type="text" id="fbColHex" class="field-input mono" value="${escHtml(cur.color)}" style="flex:1;min-height:24px;height:24px;font-size:11px;" />
          </div>
          <button class="fb-menu-item" id="fbEyedropper" style="border-top:1px solid var(--border-hairline);padding-top:6px;">${iconSvg("eyedropper", 12, "currentColor")} Sample color from page</button>
        `;
        colPop.querySelectorAll("[data-c]").forEach((sw) => {
          sw.onclick = () => { applyColor(sw.dataset.c); colPop.classList.add("hidden"); focusTarget(); };
        });
        colPop.querySelector("#fbColNative").oninput = (e) => { applyColor(e.target.value); colPop.querySelector("#fbColHex").value = e.target.value; };
        colPop.querySelector("#fbColHex").onchange = (e) => { applyColor(e.target.value); };
        colPop.querySelector("#fbEyedropper").onclick = () => {
          colPop.classList.add("hidden");
          if (!pg.bgCanvas) return toast("Page image still loading.", "error");
          eyedropperActive = true;
          overlay.style.cursor = "crosshair";
          toast("Click anywhere on the page to sample its color.");
          const pickColor = (ev) => {
            ev.stopPropagation(); ev.preventDefault();
            const r = overlay.getBoundingClientRect();
            const px = Math.max(0, Math.min(pg.bgCanvas.width - 1, Math.floor(((ev.clientX - r.left) / r.width) * pg.bgCanvas.width)));
            const py = Math.max(0, Math.min(pg.bgCanvas.height - 1, Math.floor(((ev.clientY - r.top) / r.height) * pg.bgCanvas.height)));
            const d = pg.bgCanvas.getContext("2d", { willReadFrequently: true }).getImageData(px, py, 1, 1).data;
            applyColor(`#${[d[0], d[1], d[2]].map((v) => v.toString(16).padStart(2, "0")).join("")}`);
            eyedropperActive = false; overlay.style.cursor = "";
            window.removeEventListener("mousedown", pickColor, true);
            focusTarget();
          };
          window.addEventListener("mousedown", pickColor, true);
        };
      };
      bar.querySelector("#inColBtn").onclick = () => { closeAllPops(colPop); renderColPop(); colPop.classList.toggle("hidden"); };

      bar.querySelector("#inMoveBtn").onmousedown = (e) => {
        e.preventDefault(); e.stopPropagation();
        let lastX = e.clientX, lastY = e.clientY;
        const onMove = (ev) => {
          onDragMove((ev.clientX - lastX) / state.zoom, (ev.clientY - lastY) / state.zoom);
          lastX = ev.clientX; lastY = ev.clientY;
        };
        const onUp = () => { window.removeEventListener("mousemove", onMove); window.removeEventListener("mouseup", onUp); };
        window.addEventListener("mousemove", onMove);
        window.addEventListener("mouseup", onUp);
      };

      bar.querySelector("#inLinkBtn").onclick = onLink;
      bar.querySelector("#inDupBtn").onclick = onDuplicate;
      bar.querySelector("#inDelete").onclick = onDelete;
      bar.querySelector("#inDone").onclick = () => clearFloatingUI(true);
      return bar;
    }

    async function openWindowsFontsModal(onPick) {
      if (!state.winFontsCache) state.winFontsCache = await call("getWindowsFonts");
      const all = state.winFontsCache || [];
      showModal(`
        <h3 style="margin:0 0 10px;font-family:var(--font-display);">Local Windows Fonts (${all.length})</h3>
        <input type="search" id="wfSearch" class="field-input" placeholder="Search installed fonts (e.g. Georgia, Segoe, Consolas)…" style="margin-bottom:8px;" />
        <div id="wfList" style="max-height:340px;overflow-y:auto;display:flex;flex-direction:column;gap:2px;"></div>
      `, (card, close) => {
        const inp = card.querySelector("#wfSearch");
        const list = card.querySelector("#wfList");
        const draw = () => {
          const q = inp.value.trim().toLowerCase();
          const filtered = all.filter((f) => !q || f.name.toLowerCase().includes(q)).slice(0, 60);
          list.innerHTML = filtered.map((f, i) => `
            <button class="fb-menu-item" data-wf="${i}">
              <span>${escHtml(f.name)}</span>
              <span class="mono" style="font-size:10.5px;color:var(--text-muted);">${escHtml(f.file)}</span>
            </button>
          `).join("");
          list.querySelectorAll("[data-wf]").forEach((b) => {
            b.onclick = () => { const chosen = filtered[Number(b.dataset.wf)]; close(); onPick(chosen); };
          });
        };
        inp.oninput = draw; draw();
        setTimeout(() => inp.focus(), 16);
      });
    }

    function showSelectionActionBar(overlay, pg, pdata, sel, spanLookup) {
      if (activeSelectionBar) { activeSelectionBar.remove(); activeSelectionBar = null; }
      if (!sel || !sel.rangeCount) return;
      const range = sel.getRangeAt(0);
      const selText = sel.toString().trim();
      if (!selText) return;

      const ovRect = overlay.getBoundingClientRect();
      const rangeRect = range.getBoundingClientRect();
      if (!rangeRect.width && !rangeRect.height) return;

      const bar = document.createElement("div");
      bar.className = "selection-action-bar";
      bar.style.left = `${Math.max(6, rangeRect.left - ovRect.left)}px`;
      bar.style.top = `${Math.max(-40, rangeRect.top - ovRect.top - 40)}px`;
      bar.innerHTML = `
        <button class="mini-btn" data-sa="edit" style="color:var(--accent);font-weight:600;">${iconSvg("pen", 11, "currentColor")} Edit</button>
        <button class="mini-btn" data-sa="copy">${iconSvg("copy", 11, "currentColor")} Copy</button>
        <button class="mini-btn" data-sa="highlight">${iconSvg("highlight", 11, "currentColor")}</button>
        <button class="mini-btn" data-sa="underline">${iconSvg("underline", 11, "currentColor")}</button>
        <button class="mini-btn" data-sa="strikeout">${iconSvg("strikeout", 11, "currentColor")}</button>
        <button class="mini-btn" data-sa="whiteout">${iconSvg("whiteout", 11, "currentColor")}</button>
      `;

      const getRectsPt = () => Array.from(range.getClientRects()).filter((r) => r.width > 1 && r.height > 1).map((r) => [
        (r.left - ovRect.left) / state.zoom, (r.top - ovRect.top) / state.zoom,
        (r.right - ovRect.left) / state.zoom, (r.bottom - ovRect.top) / state.zoom,
      ]);

      bar.onmousedown = (e) => e.stopPropagation();
      bar.querySelectorAll("[data-sa]").forEach((btn) => {
        btn.onclick = async (e) => {
          e.stopPropagation();
          const act = btn.dataset.sa;
          if (act === "copy") {
            await navigator.clipboard.writeText(selText);
            toast("Copied selected text.", "success");
            sel.removeAllRanges(); bar.remove(); activeSelectionBar = null;
            return;
          }
          if (act === "edit") {
            let node = range.startContainer;
            if (node.nodeType === 3) node = node.parentElement;
            const hitbox = node && node.closest ? node.closest(".pdf-span-hitbox") : null;
            const sp = hitbox ? spanLookup.get(hitbox.dataset.spanId) : null;
            sel.removeAllRanges(); bar.remove(); activeSelectionBar = null;
            if (sp && hitbox) openInlineSpanEditor(overlay, pg, pdata, sp, hitbox);
            return;
          }
          const boxes = getRectsPt();
          if (!boxes.length) return;
          snapshot();
          if (act === "whiteout") {
            boxes.forEach((b) => state.whiteouts.push({ uid: `wo_${Date.now()}_${Math.random()}`, pageUid: pg.uid, bbox: b, trueRedact: state.subStyle.trueRedact }));
          } else {
            const colorMap = { highlight: "#facc15", underline: "#0e6f78", strikeout: "#b91c1c" };
            boxes.forEach((b) => state.objects.push({ uid: `an_${Date.now()}_${Math.random()}`, pageUid: pg.uid, kind: "annotation", annotType: act, bbox: b, color: colorMap[act] }));
          }
          sel.removeAllRanges(); bar.remove(); activeSelectionBar = null;
          refreshHydratedPages();
        };
      });

      overlay.appendChild(bar);
      activeSelectionBar = bar;
    }

    function makePositionedBox(item) {
      const el = document.createElement("div");
      el.className = `editor-item ${state.selectedUid === item.uid ? "selected" : ""}`;
      if (item.uid) el.dataset.objUid = item.uid;
      const [x0, y0, x1, y1] = item.bbox;
      el.style.left = `${x0 * state.zoom}px`;
      el.style.top = `${y0 * state.zoom}px`;
      el.style.width = `${Math.max(14, (x1 - x0) * state.zoom)}px`;
      el.style.height = `${Math.max(14, (y1 - y0) * state.zoom)}px`;
      el.onclick = (e) => {
        e.stopPropagation();
        state.selectedUid = item.uid;
        if (!state.rightOpen) {
          state.rightOpen = true;
          inspectorEl.classList.remove("collapsed");
        }
        refreshHydratedPages();
        renderInspector();
      };
      makeDraggable(el, item);
      return el;
    }

    function makeDraggable(el, item) {
      el.onmousedown = (e) => {
        if (state.formFillMode && item.type) return;
        if (["INPUT", "SELECT", "TEXTAREA"].includes(e.target.tagName)) return;
        e.stopPropagation();
        state.selectedUid = item.uid;
        const startX = e.clientX, startY = e.clientY;
        const orig = [...item.bbox];
        let didMove = false;
        const onMove = (ev) => {
          const dx = (ev.clientX - startX) / state.zoom;
          const dy = (ev.clientY - startY) / state.zoom;
          if (Math.hypot(dx, dy) > 1) didMove = true;
          item.bbox = [orig[0] + dx, orig[1] + dy, orig[2] + dx, orig[3] + dy];
          el.style.left = `${item.bbox[0] * state.zoom}px`;
          el.style.top = `${item.bbox[1] * state.zoom}px`;
        };
        const onUp = () => {
          window.removeEventListener("mousemove", onMove);
          window.removeEventListener("mouseup", onUp);
          if (didMove) markDirty();
          renderInspector();
        };
        window.addEventListener("mousemove", onMove);
        window.addEventListener("mouseup", onUp);
      };
    }

    function renderWidgetOverlay(pg, wd, isNew) {
      const uid = wd.uid || `wd_${pg.uid}_${wd.name}`;
      const item = isNew ? wd : { ...wd, uid };
      const el = makePositionedBox(item);
      el.style.background = "var(--accent-soft)";
      el.style.border = `1.5px solid ${isNew ? "var(--brass)" : "var(--accent)"}`;
      el.style.borderRadius = "2px";
      const valKey = `${pg.uid}_${wd.name}`;
      const val = isNew ? wd.value : (valKey in state.widgetValues ? state.widgetValues[valKey] : wd.value);

      if (state.formFillMode) {
        if (wd.type === "checkbox" || wd.type === "radio") {
          const chk = document.createElement("input");
          chk.type = "checkbox"; chk.checked = Boolean(val); chk.style.width = "100%"; chk.style.height = "100%";
          chk.onchange = () => { markDirty(); if (isNew) wd.value = chk.checked; else state.widgetValues[valKey] = chk.checked; };
          el.appendChild(chk);
        } else if (wd.type === "dropdown") {
          const sel = document.createElement("select");
          sel.style.width = "100%"; sel.style.height = "100%";
          (wd.options || ["Option 1"]).forEach((opt) => {
            const o = document.createElement("option"); o.value = opt; o.textContent = opt;
            if (opt === val) o.selected = true;
            sel.appendChild(o);
          });
          sel.onchange = () => { markDirty(); if (isNew) wd.value = sel.value; else state.widgetValues[valKey] = sel.value; };
          el.appendChild(sel);
        } else {
          const inp = document.createElement(wd.type === "multiline" ? "textarea" : "input");
          inp.value = val || ""; inp.placeholder = wd.name;
          inp.style.cssText = `width:100%;height:100%;border:none;background:transparent;color:#0f172a;font-size:${(wd.fontSize || 11) * state.zoom}px;`;
          inp.oninput = () => { markDirty(); if (isNew) wd.value = inp.value; else state.widgetValues[valKey] = inp.value; };
          el.appendChild(inp);
        }
      } else {
        el.innerHTML = `<span class="mono" style="font-size:9.5px;color:var(--accent);padding:1px 3px;font-weight:600;">${escHtml(wd.name)}</span>`;
      }
      return el;
    }

    function renderAddedObject(overlay, pg, pdata, obj) {
      if (obj.kind === "text") {
        const el = document.createElement("div");
        el.className = "text-editable";
        el.dataset.objUid = obj.uid;
        el.style.left = `${obj.bbox[0] * state.zoom}px`;
        el.style.top = `${obj.bbox[1] * state.zoom}px`;
        el.style.fontSize = `${(obj.size || 14) * state.zoom}px`;
        el.style.fontFamily = obj.cssFamily || "'Arial', sans-serif";
        el.style.fontWeight = obj.bold ? "700" : "400";
        el.style.fontStyle = obj.italic ? "italic" : "normal";
        el.style.color = obj.color || "#0f172a";
        el.style.textAlign = obj.align || "left";
        el.textContent = obj.text || "";

        let moved = false;
        el.onmousedown = (e) => {
          if (eyedropperActive) return;
          e.stopPropagation();
          moved = false;
          const sx = e.clientX, sy = e.clientY;
          const orig = [...obj.bbox];
          const onMove = (ev) => {
            if (Math.hypot(ev.clientX - sx, ev.clientY - sy) < 5) return;
            moved = true;
            const dx = (ev.clientX - sx) / state.zoom, dy = (ev.clientY - sy) / state.zoom;
            obj.bbox = [orig[0] + dx, orig[1] + dy, orig[2] + dx, orig[3] + dy];
            el.style.left = `${obj.bbox[0] * state.zoom}px`;
            el.style.top = `${obj.bbox[1] * state.zoom}px`;
          };
          const onUp = () => {
            window.removeEventListener("mousemove", onMove);
            window.removeEventListener("mouseup", onUp);
            if (moved) markDirty();
            else { el.style.display = "none"; openInlineNewTextEditor(overlay, pg, pdata, obj, false); }
          };
          window.addEventListener("mousemove", onMove);
          window.addEventListener("mouseup", onUp);
        };
        return el;
      }

      const el = makePositionedBox(obj);
      if (obj.kind === "symbol") {
        el.style.color = obj.color || "#0f172a";
        el.style.fontSize = `${(obj.size || 14) * state.zoom}px`;
        el.style.fontWeight = obj.bold ? "700" : "400";
        el.textContent = obj.text || "";
      } else if (obj.kind === "image" || obj.kind === "signature" || obj.kind === "stamp") {
        const img = document.createElement("img");
        img.src = obj.dataUrl || "";
        img.style.cssText = "width:100%;height:100%;object-fit:contain;pointer-events:none;";
        el.appendChild(img);
      } else if (obj.kind === "link") {
        el.style.background = "var(--accent-soft)";
        el.style.border = "1.5px dashed var(--accent)";
        el.innerHTML = `<span style="font-size:10px;color:var(--accent);padding:2px;display:inline-flex;align-items:center;gap:3px;">${iconSvg("link", 10, "currentColor")}${escHtml(obj.uri || ("p." + obj.targetPage))}</span>`;
      } else if (obj.kind === "shape") {
        const svgNS = "http://www.w3.org/2000/svg";
        const svg = document.createElementNS(svgNS, "svg");
        svg.setAttribute("width", "100%"); svg.setAttribute("height", "100%"); svg.style.overflow = "visible";
        const sw = (obj.strokeWidth || 2) * state.zoom;
        const w = Math.max(10, (obj.bbox[2] - obj.bbox[0]) * state.zoom);
        const h = Math.max(10, (obj.bbox[3] - obj.bbox[1]) * state.zoom);
        let child;
        if (obj.shapeType === "ellipse") {
          child = document.createElementNS(svgNS, "ellipse");
          child.setAttribute("cx", w / 2); child.setAttribute("cy", h / 2);
          child.setAttribute("rx", Math.max(2, w / 2 - sw)); child.setAttribute("ry", Math.max(2, h / 2 - sw));
        } else if (obj.shapeType === "line" || obj.shapeType === "arrow") {
          child = document.createElementNS(svgNS, "line");
          child.setAttribute("x1", (obj.points[0][0] - obj.bbox[0]) * state.zoom);
          child.setAttribute("y1", (obj.points[0][1] - obj.bbox[1]) * state.zoom);
          child.setAttribute("x2", (obj.points[1][0] - obj.bbox[0]) * state.zoom);
          child.setAttribute("y2", (obj.points[1][1] - obj.bbox[1]) * state.zoom);
        } else {
          child = document.createElementNS(svgNS, "rect");
          child.setAttribute("x", 0); child.setAttribute("y", 0); child.setAttribute("width", w); child.setAttribute("height", h);
        }
        child.setAttribute("stroke", obj.strokeColor || "#0e6f78");
        child.setAttribute("stroke-width", sw);
        child.setAttribute("fill", obj.fillColor && obj.fillColor !== "transparent" ? obj.fillColor : "none");
        child.setAttribute("opacity", obj.opacity ?? 1);
        svg.appendChild(child);
        el.appendChild(svg);
      } else if (obj.kind === "annotation") {
        if (obj.annotType === "highlight") { el.style.background = obj.color || "#facc15"; el.style.opacity = "0.38"; }
        else if (obj.annotType === "underline") { el.style.borderBottom = `2.5px solid ${obj.color || "#0e6f78"}`; }
        else if (obj.annotType === "strikeout") { el.style.borderTop = `2.5px solid ${obj.color || "#b91c1c"}`; el.style.marginTop = `${((obj.bbox[3] - obj.bbox[1]) * state.zoom) / 2}px`; }
        else if (obj.annotType === "note") {
          el.style.cssText += "width:24px;height:24px;background:#fef08a;border:1px solid #ca8a04;border-radius:3px;display:grid;place-items:center;color:#713f12;";
          el.innerHTML = iconSvg("note", 13, "#713f12");
          el.title = obj.text || "Note";
        } else if (obj.annotType === "ink" || obj.annotType === "freehand_highlight") {
          const svgNS = "http://www.w3.org/2000/svg";
          const svg = document.createElementNS(svgNS, "svg");
          svg.setAttribute("width", "100%"); svg.setAttribute("height", "100%");
          const path = document.createElementNS(svgNS, "path");
          const pts = obj.points || [];
          path.setAttribute("d", pts.map((p, i) => `${i === 0 ? "M" : "L"}${(p[0] - obj.bbox[0]) * state.zoom} ${(p[1] - obj.bbox[1]) * state.zoom}`).join(" "));
          path.setAttribute("fill", "none"); path.setAttribute("stroke", obj.color || "#facc15");
          path.setAttribute("stroke-width", (obj.strokeWidth || 3) * state.zoom);
          path.setAttribute("stroke-linecap", "round"); path.setAttribute("opacity", obj.opacity ?? 1);
          svg.appendChild(path); el.appendChild(svg);
        }
      }
      return el;
    }

    function setupOverlayInteraction(overlay, pg, pdata) {
      overlay.onmousemove = (e) => {
        const rect = overlay.getBoundingClientRect();
        const x = Math.round((e.clientX - rect.left) / state.zoom);
        const y = Math.round((e.clientY - rect.top) / state.zoom);
        if (x >= 0 && y >= 0) sbCursorPt.textContent = `${x}, ${y} pt`;
      };

      overlay.onmousedown = (e) => {
        if (eyedropperActive) return;
        if (e === lastOutsideCommitEvent) return;
        const isBg = e.target === overlay || e.target.classList.contains("editor-text-layer");
        if (!isBg) return;

        if (activeFloatCleanup) {
          clearFloatingUI(true);
          return;
        }
        state.selectedUid = null;
        renderInspector();

        const rect = overlay.getBoundingClientRect();
        const xPt = (e.clientX - rect.left) / state.zoom;
        const yPt = (e.clientY - rect.top) / state.zoom;
        const toolName = state.activeTool;

        if (toolName === "text") {
          snapshot();
          const newObj = {
            uid: `obj_${Date.now()}`, pageUid: pg.uid, kind: "text",
            bbox: [xPt, Math.max(4, yPt - state.subStyle.size * 0.5), xPt + 160, yPt + state.subStyle.size],
            text: "Type your text", size: state.subStyle.size, color: state.subStyle.color,
            bold: state.subStyle.bold, italic: state.subStyle.italic,
            fontId: state.subStyle.fontId, fontDisplayName: state.subStyle.fontDisplayName,
            systemFamily: state.subStyle.systemFamily, cssFamily: state.subStyle.cssFamily,
            align: state.subStyle.align,
          };
          state.objects.push(newObj);
          openInlineNewTextEditor(overlay, pg, pdata, newObj, true);
          return;
        }

        if (toolName.startsWith("sym_")) {
          const map = { sym_check: "✓", sym_cross: "✕", sym_dot: "•" };
          snapshot();
          state.objects.push({
            uid: `obj_${Date.now()}`, pageUid: pg.uid, kind: "symbol",
            bbox: [xPt - 8, yPt - 10, xPt + 16, yPt + 14],
            text: map[toolName] || "✓", size: 16, color: "#0f172a", bold: true, fontId: "Segoe UI", systemFamily: "Segoe UI",
          });
          refreshHydratedPages();
          return;
        }

        if (toolName === "sign" && state.activeSignatureDataUrl) {
          snapshot();
          const uid = `sig_${Date.now()}`;
          state.objects.push({
            uid, pageUid: pg.uid, kind: "signature",
            bbox: [xPt, yPt, xPt + 150, yPt + 58], dataUrl: state.activeSignatureDataUrl, keepAspect: true,
          });
          state.selectedUid = uid;
          setActiveTool("text");
          renderInspector();
          return;
        }

        if (toolName === "stamp") {
          snapshot();
          state.objects.push({
            uid: `st_${Date.now()}`, pageUid: pg.uid, kind: "stamp",
            bbox: [xPt, yPt, xPt + 145, yPt + 48], dataUrl: makeStampDataUrl(state.activeStampText), keepAspect: true,
          });
          setActiveTool("text");
          return;
        }

        if (toolName === "annot_note") {
          const txt = window.prompt("Sticky note text:", "Review comment");
          if (txt !== null) {
            snapshot();
            state.objects.push({ uid: `note_${Date.now()}`, pageUid: pg.uid, kind: "annotation", annotType: "note", bbox: [xPt, yPt, xPt + 24, yPt + 24], text: txt });
            refreshHydratedPages();
          }
          return;
        }

        const points = [[xPt, yPt]];
        const preview = document.createElement("div");
        preview.style.cssText = "position:absolute;border:1.5px dashed var(--accent);background:var(--accent-soft);";
        overlay.appendChild(preview);

        const onMove = (ev) => {
          const cx = Math.max(0, (ev.clientX - rect.left) / state.zoom);
          const cy = Math.max(0, (ev.clientY - rect.top) / state.zoom);
          points.push([cx, cy]);
          const x0 = Math.min(xPt, cx), y0 = Math.min(yPt, cy), x1 = Math.max(xPt, cx), y1 = Math.max(yPt, cy);
          preview.style.left = `${x0 * state.zoom}px`; preview.style.top = `${y0 * state.zoom}px`;
          preview.style.width = `${Math.max(4, (x1 - x0) * state.zoom)}px`; preview.style.height = `${Math.max(4, (y1 - y0) * state.zoom)}px`;
        };

        const onUp = (ev) => {
          window.removeEventListener("mousemove", onMove);
          window.removeEventListener("mouseup", onUp);
          preview.remove();
          const cx = Math.max(0, (ev.clientX - rect.left) / state.zoom);
          const cy = Math.max(0, (ev.clientY - rect.top) / state.zoom);
          const x0 = Math.min(xPt, cx), y0 = Math.min(yPt, cy);
          const x1 = Math.max(x0 + 18, Math.max(xPt, cx)), y1 = Math.max(y0 + 16, Math.max(yPt, cy));

          if (toolName === "whiteout") {
            snapshot();
            state.whiteouts.push({ uid: `wo_${Date.now()}`, pageUid: pg.uid, bbox: [x0, y0, x1, y1], trueRedact: state.subStyle.trueRedact });
          } else if (toolName === "link") {
            openLinkDialog(pg, [x0, y0, x1, y1]);
            return;
          } else if (toolName.startsWith("shape_")) {
            snapshot();
            state.objects.push({
              uid: `sh_${Date.now()}`, pageUid: pg.uid, kind: "shape", shapeType: toolName.replace("shape_", ""),
              bbox: [x0, y0, x1, y1], points: [[xPt, yPt], [cx, cy]],
              strokeColor: state.subStyle.strokeColor, fillColor: state.subStyle.fillColor,
              strokeWidth: state.subStyle.strokeWidth, opacity: state.subStyle.opacity,
            });
          } else if (toolName === "annot_ink" || toolName === "annot_freehand_highlight") {
            if (points.length >= 2) {
              const xs = points.map((p) => p[0]), ys = points.map((p) => p[1]);
              snapshot();
              state.objects.push({
                uid: `ink_${Date.now()}`, pageUid: pg.uid, kind: "annotation",
                annotType: toolName === "annot_ink" ? "ink" : "freehand_highlight",
                bbox: [Math.min(...xs), Math.min(...ys), Math.max(...xs) + 4, Math.max(...ys) + 4],
                points, color: state.subStyle.annotColor,
                strokeWidth: toolName === "annot_ink" ? 2.5 : 12, opacity: toolName === "annot_ink" ? 1.0 : 0.35,
              });
            }
          } else if (toolName.startsWith("annot_")) {
            snapshot();
            state.objects.push({ uid: `an_${Date.now()}`, pageUid: pg.uid, kind: "annotation", annotType: toolName.replace("annot_", ""), bbox: [x0, y0, x1, y1], color: state.subStyle.annotColor });
          } else if (toolName.startsWith("form_")) {
            const ftype = toolName.replace("form_", "");
            const defW = ftype === "checkbox" || ftype === "radio" ? 18 : 150;
            const defH = ftype === "multiline" ? 56 : ftype === "checkbox" || ftype === "radio" ? 18 : 22;
            const box = Math.abs(cx - xPt) < 10 ? [xPt, yPt, xPt + defW, yPt + defH] : [x0, y0, x1, y1];
            snapshot();
            const uid = `nf_${Date.now()}`;
            state.newFields.push({ uid, pageUid: pg.uid, type: ftype, name: `${ftype}_${state.newFields.length + 1}`, bbox: box, value: ftype === "checkbox" ? false : "", options: ["Option 1", "Option 2", "Option 3"], fontSize: 11 });
            state.selectedUid = uid;
          }
          refreshHydratedPages();
          renderInspector();
        };
        window.addEventListener("mousemove", onMove);
        window.addEventListener("mouseup", onUp);
      };
    }

    function openLinkDialog(pg, bbox) {
      showModal(`
        <h3 style="margin:0 0 12px;font-family:var(--font-display);">Insert Link</h3>
        <div class="field-group" style="margin-bottom:10px;"><label class="field-label">Web URL</label><input type="text" id="lnkUri" class="field-input" placeholder="https://example.com" /></div>
        <div class="field-group" style="margin-bottom:14px;"><label class="field-label">Or Jump to Page</label><input type="number" id="lnkPage" class="field-input" min="1" max="${state.pages.length}" value="1" /></div>
        <div style="display:flex;justify-content:flex-end;gap:8px;"><button class="btn-secondary" id="lnkCancel">Cancel</button><button class="btn-primary" id="lnkSave">Insert Link</button></div>
      `, (card, close) => {
        card.querySelector("#lnkCancel").onclick = close;
        card.querySelector("#lnkSave").onclick = () => {
          snapshot();
          const uri = card.querySelector("#lnkUri").value.trim();
          const tp = Number(card.querySelector("#lnkPage").value) || 1;
          state.objects.push({ uid: `lnk_${Date.now()}`, pageUid: pg.uid, kind: "link", bbox, uri: uri || null, targetPage: uri ? null : tp });
          close(); refreshHydratedPages();
        };
      });
    }

    function makeStampDataUrl(label) {
      const c = document.createElement("canvas");
      c.width = 340; c.height = 110;
      const ctx = c.getContext("2d");
      ctx.strokeStyle = "#b91c1c"; ctx.lineWidth = 6; ctx.strokeRect(8, 8, 324, 94);
      ctx.fillStyle = "#b91c1c"; ctx.font = "bold 32px 'Segoe UI', sans-serif"; ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillText(label.toUpperCase(), 170, 56);
      return c.toDataURL("image/png");
    }

    async function openSignatureModal() {
      const saved = await call("getBootstrapData");
      const sigs = saved.signatures || [];
      showModal(`
        <h3 style="margin:0 0 12px;font-family:var(--font-display);">Signature</h3>
        <div class="radio-pills" style="margin-bottom:12px;">
          <button class="pill-toggle active" id="sigTabDraw">Draw</button>
          <button class="pill-toggle" id="sigTabType">Type</button>
          <button class="pill-toggle" id="sigTabUpload">Upload</button>
        </div>
        <div id="sigBody"></div>
        ${sigs.length ? `<div style="margin-top:14px;"><div class="field-label" style="margin-bottom:6px;">Saved</div><div style="display:flex;flex-wrap:wrap;gap:6px;">${sigs.map((s) => `<button class="btn-secondary" data-picksig="${escHtml(s.dataUrl)}" style="padding:4px 8px;height:40px;"><img src="${s.dataUrl}" style="height:28px;background:#fff;border-radius:2px;" /></button>`).join("")}</div></div>` : ""}
      `, (card, close) => {
        const body = card.querySelector("#sigBody");
        card.querySelectorAll("[data-picksig]").forEach((b) => {
          b.onclick = () => { state.activeSignatureDataUrl = b.dataset.picksig; setActiveTool("sign"); close(); toast("Click on the document to place your signature."); };
        });
        const setTab = (id) => {
          ["sigTabDraw", "sigTabType", "sigTabUpload"].forEach((t) => card.querySelector(`#${t}`).classList.toggle("active", t === id));
        };
        function showDraw() {
          setTab("sigTabDraw");
          body.innerHTML = `<canvas class="sig-pad-canvas" id="sigCanvas" width="500" height="170"></canvas><div style="display:flex;justify-content:space-between;align-items:center;margin-top:10px;"><div style="display:flex;gap:8px;align-items:center;"><input type="color" id="sigInkCol" value="#0f172a" /><button class="btn-secondary" id="sigClear">Clear</button></div><button class="btn-primary" id="sigUseDraw">Use Signature</button></div>`;
          const canvas = body.querySelector("#sigCanvas"), ctx = canvas.getContext("2d");
          let drawing = false;
          canvas.onpointerdown = (e) => { drawing = true; const r = canvas.getBoundingClientRect(); ctx.beginPath(); ctx.strokeStyle = body.querySelector("#sigInkCol").value; ctx.lineWidth = 3; ctx.lineCap = "round"; ctx.moveTo((e.clientX - r.left) * (500 / r.width), (e.clientY - r.top) * (170 / r.height)); };
          canvas.onpointermove = (e) => { if (!drawing) return; const r = canvas.getBoundingClientRect(); ctx.lineTo((e.clientX - r.left) * (500 / r.width), (e.clientY - r.top) * (170 / r.height)); ctx.stroke(); };
          canvas.onpointerup = () => { drawing = false; };
          body.querySelector("#sigClear").onclick = () => ctx.clearRect(0, 0, 500, 170);
          body.querySelector("#sigUseDraw").onclick = async () => {
            const url = canvas.toDataURL("image/png");
            await call("saveSignature", JSON.stringify({ name: "Drawn Signature", dataUrl: url }));
            state.activeSignatureDataUrl = url; setActiveTool("sign"); close();
          };
        }
        function showType() {
          setTab("sigTabType");
          body.innerHTML = `<input type="text" id="sigTypeInput" class="field-input" value="Alex Mercer" style="margin-bottom:10px;" /><div id="sigTypePreview" style="padding:18px;background:#fff;color:#0f172a;border:1px solid var(--border-subtle);border-radius:var(--radius-sm);text-align:center;font-family:'Brush Script MT','Segoe Script',cursive;font-size:36px;">Alex Mercer</div><div style="display:flex;justify-content:flex-end;margin-top:10px;"><button class="btn-primary" id="sigUseType">Use Signature</button></div>`;
          const inp = body.querySelector("#sigTypeInput"), prev = body.querySelector("#sigTypePreview");
          inp.oninput = () => { prev.textContent = inp.value || "Signature"; };
          body.querySelector("#sigUseType").onclick = async () => {
            const c = document.createElement("canvas"); c.width = 480; c.height = 140;
            const ctx = c.getContext("2d"); ctx.fillStyle = "#0f172a"; ctx.font = "italic 54px 'Brush Script MT', 'Segoe Script', cursive"; ctx.textAlign = "center"; ctx.textBaseline = "middle";
            ctx.fillText(inp.value || "Signature", 240, 72);
            const url = c.toDataURL("image/png");
            await call("saveSignature", JSON.stringify({ name: inp.value, dataUrl: url }));
            state.activeSignatureDataUrl = url; setActiveTool("sign"); close();
          };
        }
        showDraw();
        card.querySelector("#sigTabDraw").onclick = showDraw;
        card.querySelector("#sigTabType").onclick = showType;
        card.querySelector("#sigTabUpload").onclick = async () => {
          const picked = await call("pickFiles", "images", false);
          if (!picked.length) return;
          const img = new Image();
          img.onload = () => {
            const c = document.createElement("canvas"); c.width = img.width; c.height = img.height; c.getContext("2d").drawImage(img, 0, 0);
            state.activeSignatureDataUrl = c.toDataURL("image/png"); setActiveTool("sign"); close();
          };
          img.src = `file:///${picked[0].replace(/\\/g, "/")}`;
        };
      });
    }

    function openFindReplaceModal() {
      showModal(`
        <h3 style="margin:0 0 12px;font-family:var(--font-display);">Find &amp; Replace</h3>
        <div class="field-group" style="margin-bottom:10px;"><label class="field-label">Find Text</label><input type="text" id="frFind" class="field-input" /></div>
        <div class="field-group" style="margin-bottom:10px;"><label class="field-label">Replace With</label><input type="text" id="frRepl" class="field-input" /></div>
        <div id="frStatus" style="font-size:12px;color:var(--text-secondary);margin-bottom:12px;"></div>
        <div style="display:flex;justify-content:space-between;"><button class="btn-secondary" id="frSearchBtn">Count Matches</button><button class="btn-primary" id="frQueueBtn">Queue Replace All</button></div>
      `, (card, close) => {
        card.querySelector("#frSearchBtn").onclick = async () => {
          const res = await call("findReplacePreview", state.fileInfo.path, card.querySelector("#frFind").value, false, false);
          card.querySelector("#frStatus").textContent = `Found ${res.total || 0} occurrence(s) across ${(res.matches || []).length} page(s).`;
        };
        card.querySelector("#frQueueBtn").onclick = () => {
          const f = card.querySelector("#frFind").value, r = card.querySelector("#frRepl").value;
          if (!f) return;
          markDirty();
          state.findReplace.push({ find: f, replace: r });
          toast(`Queued replace "${f}" → "${r}" on save.`, "success");
          close();
        };
      });
    }

    /* ---------------- Contextual Right Inspector ---------------- */
    function renderInspector() {
      const selObj = state.objects.find((o) => o.uid === state.selectedUid)
        || state.newFields.find((f) => f.uid === state.selectedUid)
        || state.whiteouts.find((w) => w.uid === state.selectedUid);

      if (!selObj) {
        const pg = state.pages[state.activePageIdx];
        const editsCount = Object.keys(state.textEdits).length + state.objects.length + state.whiteouts.length + state.newFields.length + state.findReplace.length;
        inspectorEl.innerHTML = `
          <div class="insp-section">
            <div class="insp-title">Document</div>
            <div style="font-size:12.5px;font-weight:600;word-break:break-word;">${escHtml(state.fileInfo.name)}</div>
            <div class="tabular" style="font-size:11.5px;color:var(--text-secondary);">
              ${state.pages.length} page(s) · ${fmtBytes(state.fileInfo.sizeBytes)}
            </div>
            <div class="tabular" style="font-size:11.5px;color:var(--text-muted);">
              Pending edits: ${editsCount}
            </div>
          </div>
          ${pg ? `
            <div class="insp-section">
              <div class="insp-title">Page ${state.activePageIdx + 1}</div>
              <div class="mono" style="font-size:11.5px;color:var(--text-secondary);">
                ${Math.round(pg.width)} × ${Math.round(pg.height)} pt<br/>
                ${Math.round(pg.width * PT_TO_MM)} × ${Math.round(pg.height * PT_TO_MM)} mm
              </div>
              <div style="display:flex;gap:6px;margin-top:4px;">
                <button class="btn-secondary" id="inspRotL" style="flex:1;height:28px;font-size:12px;">${iconSvg("rotateLeft", 13, "currentColor")} 90°</button>
                <button class="btn-secondary" id="inspRotR" style="flex:1;height:28px;font-size:12px;">${iconSvg("rotateRight", 13, "currentColor")} 90°</button>
              </div>
            </div>
          ` : ""}
          <div class="insp-section">
            <div class="insp-title">Shortcuts</div>
            <div style="display:flex;flex-direction:column;gap:5px;font-size:11.5px;color:var(--text-secondary);">
              <div style="display:flex;justify-content:space-between;"><span>Save PDF</span><kbd class="mono">Ctrl+S</kbd></div>
              <div style="display:flex;justify-content:space-between;"><span>Find text</span><kbd class="mono">Ctrl+F</kbd></div>
              <div style="display:flex;justify-content:space-between;"><span>Undo / Redo</span><kbd class="mono">Ctrl+Z/Y</kbd></div>
              <div style="display:flex;justify-content:space-between;"><span>Zoom</span><kbd class="mono">Ctrl+±/0</kbd></div>
              <div style="display:flex;justify-content:space-between;"><span>Nudge selection</span><kbd class="mono">Arrows</kbd></div>
            </div>
          </div>
        `;
        const rl = inspectorEl.querySelector("#inspRotL");
        const rr = inspectorEl.querySelector("#inspRotR");
        if (rl) rl.onclick = () => { pg.rotation = (pg.rotation + 270) % 360; pg.hydrated = false; markDirty(); renderLeftRail(); buildCanvasSlots(); renderInspector(); };
        if (rr) rr.onclick = () => { pg.rotation = (pg.rotation + 90) % 360; pg.hydrated = false; markDirty(); renderLeftRail(); buildCanvasSlots(); renderInspector(); };
        return;
      }

      const [x0, y0, x1, y1] = selObj.bbox;
      const isField = Boolean(selObj.type);
      const isShape = selObj.kind === "shape";
      inspectorEl.innerHTML = `
        <div class="insp-section">
          <div class="insp-title">Selected Object</div>
          <div style="display:grid;grid-template-columns:1fr 1fr;gap:6px;">
            <label class="field-label">X (pt)<input type="number" id="inspX" class="field-input tabular" style="min-height:26px;height:26px;font-size:12px;" value="${Math.round(x0)}" /></label>
            <label class="field-label">Y (pt)<input type="number" id="inspY" class="field-input tabular" style="min-height:26px;height:26px;font-size:12px;" value="${Math.round(y0)}" /></label>
            <label class="field-label">W (pt)<input type="number" id="inspW" class="field-input tabular" style="min-height:26px;height:26px;font-size:12px;" value="${Math.round(x1 - x0)}" /></label>
            <label class="field-label">H (pt)<input type="number" id="inspH" class="field-input tabular" style="min-height:26px;height:26px;font-size:12px;" value="${Math.round(y1 - y0)}" /></label>
          </div>
        </div>
        ${isShape ? `
          <div class="insp-section">
            <div class="insp-title">Stroke &amp; Opacity</div>
            <div class="field-group"><label class="field-label">Stroke Color</label><input type="color" id="insStroke" value="${selObj.strokeColor || "#0e6f78"}" /></div>
            <div class="field-group"><label class="field-label">Stroke Width (pt)</label><input type="number" id="insSw" class="field-input" value="${selObj.strokeWidth || 2}" min="1" max="20" /></div>
          </div>
        ` : ""}
        ${isField ? `
          <div class="insp-section">
            <div class="insp-title">Form Field</div>
            <div class="field-group"><label class="field-label">Name</label><input type="text" id="insFName" class="field-input" value="${escHtml(selObj.name)}" /></div>
          </div>
        ` : ""}
        ${selObj.trueRedact !== undefined ? `
          <div class="insp-section">
            <label class="checkbox-row" style="font-size:12px;"><input type="checkbox" id="insRedact" ${selObj.trueRedact ? "checked" : ""} /> Permanent true redaction</label>
          </div>
        ` : ""}
        <button class="btn-secondary btn-danger" id="insDeleteBtn" style="margin-top:auto;">${iconSvg("trash", 13, "currentColor")} Remove Selected</button>
      `;

      const applyGeom = () => {
        const nx = Number(inspectorEl.querySelector("#inspX").value) || 0;
        const ny = Number(inspectorEl.querySelector("#inspY").value) || 0;
        const nw = Math.max(8, Number(inspectorEl.querySelector("#inspW").value) || 12);
        const nh = Math.max(8, Number(inspectorEl.querySelector("#inspH").value) || 12);
        selObj.bbox = [nx, ny, nx + nw, ny + nh];
        markDirty();
        refreshHydratedPages();
      };
      ["#inspX", "#inspY", "#inspW", "#inspH"].forEach((s) => { inspectorEl.querySelector(s).onchange = applyGeom; });

      if (isShape) {
        inspectorEl.querySelector("#insStroke").oninput = (e) => { selObj.strokeColor = e.target.value; markDirty(); refreshHydratedPages(); };
        inspectorEl.querySelector("#insSw").oninput = (e) => { selObj.strokeWidth = Number(e.target.value) || 2; markDirty(); refreshHydratedPages(); };
      }
      if (isField) inspectorEl.querySelector("#insFName").oninput = (e) => { selObj.name = e.target.value; markDirty(); refreshHydratedPages(); };
      const redEl = inspectorEl.querySelector("#insRedact");
      if (redEl) redEl.onchange = (e) => { selObj.trueRedact = e.target.checked; markDirty(); refreshHydratedPages(); };
      inspectorEl.querySelector("#insDeleteBtn").onclick = deleteSelectedObject;
    }

    function deleteSelectedObject() {
      if (!state.selectedUid) return;
      snapshot();
      state.objects = state.objects.filter((o) => o.uid !== state.selectedUid);
      state.newFields = state.newFields.filter((f) => f.uid !== state.selectedUid);
      state.whiteouts = state.whiteouts.filter((w) => w.uid !== state.selectedUid);
      state.selectedUid = null;
      refreshHydratedPages();
      renderInspector();
    }

    /* ---------------- Zoom & Fit Controls (Debounced Crisp Render) ---------------- */
    function setZoom(nextZoom, immediateRender = false) {
      const clamped = Math.max(0.5, Math.min(2.4, +nextZoom.toFixed(2)));
      state.zoom = clamped;
      container.querySelector("#edZoomLbl").textContent = `${Math.round(clamped * 100)}%`;
      container.querySelector("#edZoomSlider").value = Math.round(clamped * 100);

      // Immediate proportional CSS sizing for instant feedback before sharp DPI re-render
      scrollEl.querySelectorAll(".editor-page-wrapper").forEach((wrap) => {
        const pg = state.pages[Number(wrap.dataset.pidx)];
        if (!pg) return;
        const w = (pg.rotation % 180 === 90 ? pg.height : pg.width) * clamped;
        const h = (pg.rotation % 180 === 90 ? pg.width : pg.height) * clamped;
        wrap.style.width = `${w}px`;
        wrap.style.height = `${h}px`;
      });

      clearTimeout(zoomDebounceTimer);
      if (immediateRender) {
        buildCanvasSlots();
      } else {
        zoomDebounceTimer = setTimeout(() => buildCanvasSlots(), 140);
      }
    }

    /* ---------------- Anchored Toolbar Popovers ---------------- */
    function bindPopover(btnId, popId) {
      const btn = toolbarEl.querySelector(`#${btnId}`);
      const pop = toolbarEl.querySelector(`#${popId}`);
      btn.onclick = (e) => {
        e.stopPropagation();
        const willOpen = pop.classList.contains("hidden");
        closeToolbarPopovers();
        if (willOpen) { pop.classList.remove("hidden"); openPopoverId = popId; }
      };
    }
    bindPopover("edFormsMenuBtn", "popForms");
    bindPopover("edStampBtn", "popStamp");
    bindPopover("edAnnotMenuBtn", "popAnnot");
    bindPopover("edShapesMenuBtn", "popShapes");

    toolbarEl.querySelectorAll("[data-pick]").forEach((b) => {
      b.onclick = () => setActiveTool(b.dataset.pick);
    });
    toolbarEl.querySelector("#mAutoDetect").onclick = () => { closeToolbarPopovers(); runAutoDetectFields(state.activePageIdx); };
    toolbarEl.querySelectorAll("[data-st]").forEach((b) => {
      b.onclick = () => { state.activeStampText = b.dataset.st; setActiveTool("stamp"); };
    });
    toolbarEl.querySelector("#mCustomStBtn").onclick = () => {
      state.activeStampText = toolbarEl.querySelector("#mCustomSt").value.trim() || "APPROVED";
      setActiveTool("stamp");
    };
    toolbarEl.querySelector("#mAnnotCol").oninput = (e) => { state.subStyle.annotColor = e.target.value; };
    toolbarEl.querySelector("#mShStroke").oninput = (e) => { state.subStyle.strokeColor = e.target.value; };
    toolbarEl.querySelector("#mShFill").onchange = (e) => { state.subStyle.fillColor = e.target.value; };

    toolbarEl.querySelector("#edBackBtn").onclick = () => { cleanupEditor(); onCancel(); };
    toolbarEl.querySelector("#edToggleLeftBtn").onclick = () => {
      state.leftOpen = !state.leftOpen;
      leftRailEl.classList.toggle("collapsed", !state.leftOpen);
    };
    toolbarEl.querySelector("#edToggleRightBtn").onclick = () => {
      state.rightOpen = !state.rightOpen;
      inspectorEl.classList.toggle("collapsed", !state.rightOpen);
      if (state.rightOpen) renderInspector();
    };
    toolbarEl.querySelectorAll("[data-edtool]").forEach((b) => { b.onclick = () => setActiveTool(b.dataset.edtool); });
    toolbarEl.querySelector("#edUndoBtn").onclick = undo;
    toolbarEl.querySelector("#edRedoBtn").onclick = redo;
    toolbarEl.querySelector("#edFindReplaceBtn").onclick = openFindReplaceModal;
    toolbarEl.querySelector("#edSignBtn").onclick = openSignatureModal;

    toolbarEl.querySelector("#edImageBtn").onclick = async () => {
      const picked = await call("pickFiles", "images", false);
      if (!picked.length) return;
      const img = new Image();
      img.onload = () => {
        const c = document.createElement("canvas"); c.width = img.width; c.height = img.height; c.getContext("2d").drawImage(img, 0, 0);
        const pg = state.pages[state.activePageIdx];
        const ratio = img.height / Math.max(1, img.width);
        snapshot();
        state.objects.push({ uid: `img_${Date.now()}`, pageUid: pg.uid, kind: "image", bbox: [60, 60, 240, 60 + 180 * ratio], dataUrl: c.toDataURL("image/png"), keepAspect: true });
        refreshHydratedPages();
        toast("Image inserted.", "success");
      };
      img.src = `file:///${picked[0].replace(/\\/g, "/")}`;
    };

    /* ---------------- Statusbar Controls ---------------- */
    container.querySelector("#sbPrevPage").onclick = () => jumpToPage(state.activePageIdx - 1);
    container.querySelector("#sbNextPage").onclick = () => jumpToPage(state.activePageIdx + 1);
    container.querySelector("#edPageJump").onchange = (e) => jumpToPage((Number(e.target.value) || 1) - 1);
    container.querySelector("#edZoomOut").onclick = () => setZoom(state.zoom - 0.15, true);
    container.querySelector("#edZoomIn").onclick = () => setZoom(state.zoom + 0.15, true);
    container.querySelector("#edZoomSlider").oninput = (e) => setZoom(Number(e.target.value) / 100, false);

    container.querySelector("#sbModeScroll").onclick = () => {
      state.viewMode = "scroll";
      container.querySelector("#sbModeScroll").classList.add("active");
      container.querySelector("#sbModeSingle").classList.remove("active");
      buildCanvasSlots();
    };
    container.querySelector("#sbModeSingle").onclick = () => {
      state.viewMode = "single";
      container.querySelector("#sbModeSingle").classList.add("active");
      container.querySelector("#sbModeScroll").classList.remove("active");
      buildCanvasSlots();
    };
    container.querySelector("#sbFitWidth").onclick = () => {
      const pg = state.pages[state.activePageIdx];
      if (!pg) return;
      const wPt = pg.rotation % 180 === 90 ? pg.height : pg.width;
      const avail = Math.max(300, scrollEl.clientWidth - 76);
      setZoom(avail / wPt, true);
    };
    container.querySelector("#sbFitPage").onclick = () => {
      const pg = state.pages[state.activePageIdx];
      if (!pg) return;
      const wPt = pg.rotation % 180 === 90 ? pg.height : pg.width;
      const hPt = pg.rotation % 180 === 90 ? pg.width : pg.height;
      const availW = Math.max(300, scrollEl.clientWidth - 76);
      const availH = Math.max(300, scrollEl.clientHeight - 64);
      setZoom(Math.min(availW / wPt, availH / hPt), true);
    };

    /* ---------------- Save & Submit ---------------- */
    function handleSaveClick() {
      clearFloatingUI(true);
      const unused = state.objects.filter((o) => o.kind === "text" && o.text === "Type your text");
      if (unused.length) {
        showModal(`
          <h3 style="margin:0 0 8px;font-family:var(--font-display);">Unused Text Placeholders</h3>
          <p style="margin:0 0 14px;color:var(--text-secondary);font-size:13px;">Found ${unused.length} unchanged "Type your text" block(s). Remove before saving?</p>
          <div style="display:flex;justify-content:flex-end;gap:8px;">
            <button class="btn-secondary" id="keepPh">Keep</button>
            <button class="btn-primary" id="remPh">Remove &amp; Save</button>
          </div>
        `, (card, close) => {
          card.querySelector("#keepPh").onclick = () => { close(); submitEdits(); };
          card.querySelector("#remPh").onclick = () => { state.objects = state.objects.filter((o) => !(o.kind === "text" && o.text === "Type your text")); close(); submitEdits(); };
        });
      } else {
        submitEdits();
      }
    }
    toolbarEl.querySelector("#edApplyBtn").onclick = handleSaveClick;

    function submitEdits() {
      const flattenChk = subbarEl.querySelector("#edFlattenChk");
      const uidToIdx = Object.fromEntries(state.pages.map((p, i) => [p.uid, i]));
      const pagePlan = state.pages.map((p) => ({ origIndex: p.origIndex, blank: p.blank, rotation: p.rotation }));
      const widgetValues = Object.entries(state.widgetValues).map(([k, val]) => {
        const [pUid, ...rest] = k.split("_");
        return { pageIndex: uidToIdx[pUid] ?? 0, name: rest.join("_"), value: val };
      });
      const payload = {
        files: state.fileInfo.path ? [state.fileInfo.path] : [],
        options: {
          pagePlan,
          findReplace: state.findReplace,
          textEdits: Object.values(state.textEdits).map((te) => ({ ...te, pageIndex: uidToIdx[te.pageUid] ?? 0 })),
          whiteouts: state.whiteouts.map((w) => ({ ...w, pageIndex: uidToIdx[w.pageUid] ?? 0 })),
          objects: state.objects.map((o) => ({ ...o, pageIndex: uidToIdx[o.pageUid] ?? 0 })),
          newFields: state.newFields.map((f) => ({ ...f, pageIndex: uidToIdx[f.pageUid] ?? 0 })),
          widgetValues,
          addedAttachments: state.addedAttachments,
          deletedAttachments: state.deletedAttachments,
          flatten: Boolean(flattenChk && flattenChk.checked),
        },
      };
      cleanupEditor();
      onSubmit(payload);
    }

    /* ---------------- Keyboard-First Shortcuts ---------------- */
    function onEditorKeydown(e) {
      if (!container.querySelector(".editor-shell")) { cleanupEditor(); return; }
      const typing = ["INPUT", "TEXTAREA", "SELECT"].includes(document.activeElement?.tagName) || document.activeElement?.isContentEditable;
      const ctrl = e.ctrlKey || e.metaKey;

      if (ctrl && e.key.toLowerCase() === "s") {
        e.preventDefault();
        handleSaveClick();
        return;
      }
      if (ctrl && e.key.toLowerCase() === "f") {
        e.preventDefault();
        setLeftTab("search");
        setTimeout(() => railContentEl.querySelector("#railSearchInput")?.focus(), 20);
        return;
      }
      if (ctrl && (e.key === "=" || e.key === "+")) { e.preventDefault(); setZoom(state.zoom + 0.15, true); return; }
      if (ctrl && e.key === "-") { e.preventDefault(); setZoom(state.zoom - 0.15, true); return; }
      if (ctrl && e.key === "0") { e.preventDefault(); setZoom(1.0, true); return; }
      if (typing) return;

      if (ctrl && e.key.toLowerCase() === "z" && !e.shiftKey) { e.preventDefault(); undo(); return; }
      if (ctrl && (e.key.toLowerCase() === "y" || (e.key.toLowerCase() === "z" && e.shiftKey))) { e.preventDefault(); redo(); return; }
      if (e.key === "Escape") {
        closeToolbarPopovers();
        clearFloatingUI(true);
        state.selectedUid = null;
        renderInspector();
        return;
      }
      if ((e.key === "Delete" || e.key === "Backspace") && state.selectedUid) {
        e.preventDefault();
        deleteSelectedObject();
        return;
      }
      if (["ArrowLeft", "ArrowRight", "ArrowUp", "ArrowDown"].includes(e.key) && state.selectedUid) {
        const selObj = state.objects.find((o) => o.uid === state.selectedUid)
          || state.newFields.find((f) => f.uid === state.selectedUid)
          || state.whiteouts.find((w) => w.uid === state.selectedUid);
        if (!selObj) return;
        e.preventDefault();
        const step = e.shiftKey ? 10 : 1;
        const dx = e.key === "ArrowLeft" ? -step : e.key === "ArrowRight" ? step : 0;
        const dy = e.key === "ArrowUp" ? -step : e.key === "ArrowDown" ? step : 0;
        selObj.bbox = [selObj.bbox[0] + dx, selObj.bbox[1] + dy, selObj.bbox[2] + dx, selObj.bbox[3] + dy];
        markDirty();
        refreshHydratedPages();
        renderInspector();
      }
    }
    window.addEventListener("keydown", onEditorKeydown);

    /* ---------------- Boot ---------------- */
    setActiveTool(state.activeTool, true);
    updateStatusbarDims();
    renderLeftRail();
    buildCanvasSlots();
    renderInspector();
  }

  return { renderStudio };
})();
