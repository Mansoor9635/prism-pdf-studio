/* PrismPDF Studio — Grouped Responsive Fluent PDF Editor Workstation
   Preserves 100% of Sejda-style inline click-to-edit text & font detection,
   plus: 5-group responsive toolbar with overflow menu (never clips Save),
   collapsible left panel (Thumbnails/Bookmarks/Search/Comments/Attachments),
   contextual right panel (appears only for selected object/tool),
   off-thread cancellable search, server-side render cancellation,
   right-click context menu, native Print (Ctrl+P), and multi-tab state. */

window.PrismEditor = (() => {
  const { call, searchDocumentAsync, cancelSearch, showContextMenu, toast, showModal, escHtml, fmtBytes } = window.PrismClient;
  const { iconSvg } = window.PrismCatalogUI;

  /* PDF Document Content Color Palette (ink colors written into PDF files, not UI chrome) */
  const PDF_CONTENT_SWATCHES = [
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

  function renderStudio(container, tool, fileInfo, onSubmit, onCancel, tabCtx = {}) {
    const mode = tool.id;
    const defaultW = (fileInfo.pageSizes && fileInfo.pageSizes[0]?.width) || 595.28;
    const defaultH = (fileInfo.pageSizes && fileInfo.pageSizes[0]?.height) || 841.89;
    const updateTab = tabCtx.updateTab || (() => {});
    const isActiveTab = tabCtx.isActiveTab || (() => true);

    const chromeSettings = window.PrismChrome?.getSettings?.() || {};
    const restored = tabCtx.initialEditorState || null;
    const state = {
      fileInfo,
      zoom: chromeSettings.defaultZoom === "100" ? 1.0 : 1.15,
      autoFitMode: chromeSettings.defaultZoom === "fit-page" ? "fit-page" : (chromeSettings.defaultZoom === "100" ? null : "fit-width"),
      viewMode: chromeSettings.defaultPageMode === "single" ? "single" : "scroll", // scroll | single
      readingMode: false,
      activeTool: mode === "pdf-forms" ? "form_text" : mode === "sign-pdf" ? "sign" : "select",
      subStyle: {
        fontId: "helv",
        fontDisplayName: "Helvetica",
        systemFamily: "Arial",
        cssFamily: "'Helvetica', 'Arial', sans-serif",
        size: 14,
        bold: false,
        italic: false,
        color: getComputedStyle(document.documentElement).getPropertyValue("--paper-ink").trim() || "black",
        align: "left",
        strokeColor: getComputedStyle(document.documentElement).getPropertyValue("--accent").trim() || "blue",
        fillColor: "transparent",
        strokeWidth: 2,
        opacity: 1.0,
        annotColor: getComputedStyle(document.documentElement).getPropertyValue("--annot-highlight").trim() || "yellow",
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
      leftTab: "pages", // pages | bookmarks | search | comments | attachments
      showAnnotations: true,
      formFillMode: mode === "sign-pdf",
      flattenOnSave: mode === "sign-pdf",
      objects: restored?.objects ? JSON.parse(JSON.stringify(restored.objects)) : [],
      whiteouts: restored?.whiteouts ? JSON.parse(JSON.stringify(restored.whiteouts)) : [],
      textEdits: restored?.textEdits ? JSON.parse(JSON.stringify(restored.textEdits)) : {},
      newFields: restored?.newFields ? JSON.parse(JSON.stringify(restored.newFields)) : [],
      widgetValues: restored?.widgetValues ? JSON.parse(JSON.stringify(restored.widgetValues)) : {},
      deletedWidgets: restored?.deletedWidgets ? JSON.parse(JSON.stringify(restored.deletedWidgets)) : [],
      findReplace: restored?.findReplace ? JSON.parse(JSON.stringify(restored.findReplace)) : [],
      addedAttachments: restored?.addedAttachments ? JSON.parse(JSON.stringify(restored.addedAttachments)) : [],
      deletedAttachments: restored?.deletedAttachments ? JSON.parse(JSON.stringify(restored.deletedAttachments)) : [],
      existingComments: null,
      selectedUid: null,
      recentColors: [],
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
      searchResults: [],
      searchActiveKey: "",
      searchTotal: 0,
      searching: false,
    };

    let activeFloatCleanup = null;
    let activeSelectionBar = null;
    let lastOutsideCommitEvent = null;
    let eyedropperActive = false;
    let renderToken = 1;
    let zoomDebounceTimer = null;
    let pageObserver = null;
    let thumbObserver = null;
    let openPopoverId = null;

    function isReducedMotion() {
      return document.documentElement.getAttribute("data-reduced-motion") === "true"
        || window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    }

    let undoEchoTimer = null;
    function flashUndoEcho(label) {
      const badge = container.querySelector("#sbSaveState");
      if (!badge || !badge.parentElement) return;
      let pill = container.querySelector("#sbUndoEcho");
      if (!pill) {
        pill = document.createElement("span");
        pill.id = "sbUndoEcho";
        pill.className = "undo-echo-pill";
        badge.after(pill);
      }
      pill.textContent = label;
      clearTimeout(undoEchoTimer);
      undoEchoTimer = setTimeout(() => pill?.remove(), 1400);
    }

    function markDirty() {
      state.dirty = true;
      updateTab({ dirty: true });
      const badge = container.querySelector("#sbSaveState");
      if (badge) {
        badge.textContent = "Unsaved";
        badge.classList.remove("is-saving", "is-saved-pop");
        badge.classList.add("is-unsaved");
      }
    }

    function setSavingState(saving) {
      const badge = container.querySelector("#sbSaveState");
      if (!badge) return;
      badge.classList.remove("is-unsaved", "is-saved-pop");
      if (saving) {
        badge.classList.add("is-saving");
        badge.textContent = "Saving…";
      } else {
        badge.classList.remove("is-saving");
        badge.classList.add("is-saved-pop");
        badge.innerHTML = `<span class="sb-save-check">${iconSvg("check", 11, "currentColor")}</span> Saved`;
        setTimeout(() => badge.classList.remove("is-saved-pop"), 1500);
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
      if (state.undoStack.length > 50) state.undoStack.shift();
      state.redoStack = [];
      markDirty();
    }

    function undo() {
      clearFloatingUI(false);
      if (!state.undoStack.length) return;
      state.redoStack.push(JSON.stringify({
        objects: state.objects, whiteouts: state.whiteouts, textEdits: state.textEdits,
        newFields: state.newFields, widgetValues: state.widgetValues, deletedWidgets: state.deletedWidgets,
      }));
      Object.assign(state, JSON.parse(state.undoStack.pop()));
      state.selectedUid = null;
      markDirty();
      refreshHydratedPages();
      renderInspector();
      if (state.leftTab === "comments") renderLeftRail();
      flashUndoEcho("Undid edit");
    }

    function redo() {
      clearFloatingUI(false);
      if (!state.redoStack.length) return;
      state.undoStack.push(JSON.stringify({
        objects: state.objects, whiteouts: state.whiteouts, textEdits: state.textEdits,
        newFields: state.newFields, widgetValues: state.widgetValues, deletedWidgets: state.deletedWidgets,
      }));
      Object.assign(state, JSON.parse(state.redoStack.pop()));
      state.selectedUid = null;
      markDirty();
      refreshHydratedPages();
      renderInspector();
      if (state.leftTab === "comments") renderLeftRail();
      flashUndoEcho("Redid edit");
    }

    function pageHasEdits(pg) {
      if (state.objects.some((o) => o.pageUid === pg.uid)) return true;
      if (state.whiteouts.some((w) => w.pageUid === pg.uid)) return true;
      if (state.newFields.some((f) => f.pageUid === pg.uid)) return true;
      return Object.keys(state.textEdits).some((k) => k.startsWith(`${pg.uid}_`));
    }

    async function doPrint() {
      if (!state.fileInfo.path) return toast("Save this file as a PDF before printing.", "error");
      const res = await call("printDocument", state.fileInfo.path);
      if (res && !res.ok && !res.cancelled) toast(res.error || "Could not print document.", "error", 5000);
    }

    async function doSaveAs() {
      clearFloatingUI(true);
      const dest = await call("saveTextFileAs", state.fileInfo.name || "document.pdf");
      if (!dest) return;
      submitEdits(dest);
    }

    /* Compact Grouped Toolbar: View | Annotate | Edit | Organise pages | Sign | Pinned Save + Overflow */
    container.innerHTML = `
      <div class="editor-shell">
        <div class="editor-toolbar" id="edToolbar" role="toolbar" aria-label="PDF tools">
          <div class="toolbar-groups">
            <!-- Group 1: View & Select (PDF-first default) -->
            <div class="tb-group" role="group" aria-label="View and select">
              <button class="ed-tool-btn icon-only" id="edToggleLeftBtn" title="Toggle side panel" aria-label="Toggle navigation panel">${iconSvg("sidebarLeft", 18, "currentColor")}</button>
              <button class="ed-tool-btn" data-edtool="select" title="View document and select text" aria-label="Select text and view">${iconSvg("cursor", 16, "currentColor")}<span>Select</span></button>
              <button class="ed-tool-btn icon-only ed-hide-sm" id="tbRotatePageBtn" title="Rotate page 90° clockwise" aria-label="Rotate current page">${iconSvg("rotateRight", 18, "currentColor")}</button>
            </div>
            <span class="tb-sep"></span>

            <!-- Group 2: Annotate -->
            <div class="tb-group" role="group" aria-label="Annotate">
              <button class="ed-tool-btn" data-edtool="annot_highlight" title="Highlight text" aria-label="Highlight">${iconSvg("highlight", 16, "currentColor")}<span class="ed-hide-md">Highlight</span></button>
              <button class="ed-tool-btn ed-hide-sm" id="edAnnotMenuBtn" title="More annotation tools" aria-label="Annotation tools">${iconSvg("commentAdd", 16, "currentColor")}<span class="ed-hide-md">Annotate</span>${iconSvg("chevronDown", 12, "currentColor")}</button>
              <div class="tb-popover hidden" id="popAnnot" role="menu">
                <div style="display:flex;align-items:center;justify-content:space-between;padding:4px 8px 8px;border-bottom:1px solid var(--border-subtle);margin-bottom:4px;">
                  <span style="font-size:12px;color:var(--text-secondary);">Color</span>
                  <input type="color" id="mAnnotCol" value="${state.subStyle.annotColor}" aria-label="Annotation color" style="width:28px;height:22px;padding:0;border:1px solid var(--border-subtle);border-radius:4px;background:none;" />
                </div>
                <button class="tb-pop-item" data-pick="annot_highlight"><span class="tb-pop-item-left">${iconSvg("highlight", 16, "currentColor")}Highlight</span></button>
                <button class="tb-pop-item" data-pick="annot_underline"><span class="tb-pop-item-left">${iconSvg("underline", 16, "currentColor")}Underline</span></button>
                <button class="tb-pop-item" data-pick="annot_strikeout"><span class="tb-pop-item-left">${iconSvg("strikeout", 16, "currentColor")}Strikeout</span></button>
                <button class="tb-pop-item" data-pick="annot_freehand_highlight"><span class="tb-pop-item-left">${iconSvg("annotate", 16, "currentColor")}Freehand highlight</span></button>
                <button class="tb-pop-item" data-pick="annot_ink"><span class="tb-pop-item-left">${iconSvg("ink", 16, "currentColor")}Freehand ink</span></button>
                <button class="tb-pop-item" data-pick="annot_note"><span class="tb-pop-item-left">${iconSvg("note", 16, "currentColor")}Sticky note</span></button>
              </div>
            </div>
            <span class="tb-sep"></span>

            <!-- Group 3: Edit -->
            <div class="tb-group" role="group" aria-label="Edit">
              <button class="ed-tool-btn" data-edtool="text" title="Edit or add text in place" aria-label="Edit text">${iconSvg("type", 16, "currentColor")}<span>Edit text</span></button>
              <button class="ed-tool-btn ed-hide-md" id="edImageBtn" title="Insert image" aria-label="Insert image">${iconSvg("image", 16, "currentColor")}<span>Image</span></button>
              <button class="ed-tool-btn ed-hide-sm" data-edtool="whiteout" title="Whiteout or permanent redaction" aria-label="Whiteout">${iconSvg("whiteout", 16, "currentColor")}<span class="ed-hide-md">Whiteout</span></button>
              <button class="ed-tool-btn ed-hide-sm" id="edShapesMenuBtn" title="Vector shapes" aria-label="Shapes">${iconSvg("shapes", 16, "currentColor")}<span class="ed-hide-md">Shapes</span>${iconSvg("chevronDown", 12, "currentColor")}</button>
              <div class="tb-popover hidden" id="popShapes" role="menu">
                <div style="display:flex;gap:8px;padding:4px 8px 8px;border-bottom:1px solid var(--border-subtle);margin-bottom:4px;">
                  <label style="font-size:12px;color:var(--text-secondary);display:flex;flex-direction:column;gap:4px;">Stroke
                    <input type="color" id="mShStroke" value="${state.subStyle.strokeColor}" style="width:36px;height:22px;padding:0;border:1px solid var(--border-subtle);" />
                  </label>
                  <label style="font-size:12px;color:var(--text-secondary);flex:1;display:flex;flex-direction:column;gap:4px;">Fill
                    <select id="mShFill" class="field-input" style="min-height:24px;height:24px;padding:0 4px;font-size:12px;">
                      <option value="transparent">None</option>
                      <option value="#dbeafe">Light blue</option>
                      <option value="#fef9c3">Light yellow</option>
                      <option value="#ffffff">White</option>
                    </select>
                  </label>
                </div>
                <button class="tb-pop-item" data-pick="shape_rect"><span class="tb-pop-item-left">${iconSvg("rect", 16, "currentColor")}Rectangle</span></button>
                <button class="tb-pop-item" data-pick="shape_ellipse"><span class="tb-pop-item-left">${iconSvg("ellipse", 16, "currentColor")}Ellipse</span></button>
                <button class="tb-pop-item" data-pick="shape_line"><span class="tb-pop-item-left">${iconSvg("line", 16, "currentColor")}Line</span></button>
                <button class="tb-pop-item" data-pick="shape_arrow"><span class="tb-pop-item-left">${iconSvg("arrow", 16, "currentColor")}Arrow</span></button>
              </div>
              <button class="ed-tool-btn ed-hide-md" id="edFindReplaceBtn" title="Find and replace text" aria-label="Find and replace">${iconSvg("search", 16, "currentColor")}<span>Replace</span></button>
            </div>
            <span class="tb-sep ed-hide-sm"></span>

            <!-- Group 4: Organise pages -->
            <div class="tb-group ed-hide-sm" role="group" aria-label="Organise pages">
              <button class="ed-tool-btn" id="edOrgMenuBtn" title="Organise pages" aria-label="Organise pages">${iconSvg("grid", 16, "currentColor")}<span class="ed-hide-md">Organise pages</span>${iconSvg("chevronDown", 12, "currentColor")}</button>
              <div class="tb-popover hidden" id="popOrganise" role="menu">
                <button class="tb-pop-item" id="orgInsertBlank"><span class="tb-pop-item-left">${iconSvg("blankPage", 16, "currentColor")}Insert blank page</span></button>
                <button class="tb-pop-item" id="orgRotateRight"><span class="tb-pop-item-left">${iconSvg("rotateRight", 16, "currentColor")}Rotate page 90°</span></button>
                <button class="tb-pop-item" id="orgDeletePage"><span class="tb-pop-item-left">${iconSvg("trash", 16, "currentColor")}Delete current page</span></button>
                <div class="tb-pop-sep"></div>
                <button class="tb-pop-item" id="orgOpenFullTool"><span class="tb-pop-item-left">${iconSvg("grid", 16, "currentColor")}Open Organize tool…</span></button>
              </div>
            </div>
            <span class="tb-sep"></span>

            <!-- Group 5: Sign -->
            <div class="tb-group" role="group" aria-label="Sign">
              <button class="ed-tool-btn" id="edSignBtn" title="Sign (draw, type, or upload)" aria-label="Sign document">${iconSvg("signature", 16, "currentColor")}<span>Sign</span></button>
              <button class="ed-tool-btn ed-hide-md" id="edFormsMenuBtn" title="Forms &amp; symbols" aria-label="Forms and symbols">${iconSvg("form", 16, "currentColor")}<span>Forms</span>${iconSvg("chevronDown", 12, "currentColor")}</button>
              <div class="tb-popover hidden" id="popForms" role="menu">
                <div class="tb-popover-title">Marks</div>
                <button class="tb-pop-item" data-pick="sym_check"><span class="tb-pop-item-left">${iconSvg("check", 16, "currentColor")}Checkmark</span></button>
                <button class="tb-pop-item" data-pick="sym_cross"><span class="tb-pop-item-left">${iconSvg("x", 16, "currentColor")}Cross</span></button>
                <button class="tb-pop-item" data-pick="sym_dot"><span class="tb-pop-item-left">${iconSvg("dot", 16, "currentColor")}Dot</span></button>
                <div class="tb-popover-title">Form fields</div>
                <button class="tb-pop-item" data-pick="form_text"><span class="tb-pop-item-left">${iconSvg("type", 16, "currentColor")}Text field</span></button>
                <button class="tb-pop-item" data-pick="form_multiline"><span class="tb-pop-item-left">${iconSvg("alignLeft", 16, "currentColor")}Multiline text</span></button>
                <button class="tb-pop-item" data-pick="form_checkbox"><span class="tb-pop-item-left">${iconSvg("checkCircle", 16, "currentColor")}Checkbox</span></button>
                <button class="tb-pop-item" data-pick="form_radio"><span class="tb-pop-item-left">${iconSvg("dot", 16, "currentColor")}Radio button</span></button>
                <button class="tb-pop-item" data-pick="form_dropdown"><span class="tb-pop-item-left">${iconSvg("chevronDown", 16, "currentColor")}Dropdown</span></button>
                <button class="tb-pop-item" data-pick="form_signature"><span class="tb-pop-item-left">${iconSvg("signature", 16, "currentColor")}Signature box</span></button>
                <div class="tb-pop-sep"></div>
                <button class="tb-pop-item" id="mAutoDetect"><span class="tb-pop-item-left">${iconSvg("sparkles", 16, "var(--accent)")}Auto-detect fields</span></button>
              </div>
              <button class="ed-tool-btn ed-hide-md" id="edStampBtn" title="Insert stamp" aria-label="Insert stamp">${iconSvg("stamp", 16, "currentColor")}${iconSvg("chevronDown", 12, "currentColor")}</button>
              <div class="tb-popover hidden" id="popStamp" role="menu">
                <div class="tb-popover-title">Stamps</div>
                <div style="display:grid;grid-template-columns:1fr 1fr;gap:4px;padding:0 4px 8px;">
                  ${["APPROVED", "CONFIDENTIAL", "DRAFT", "FINAL", "PAID", "VOID"].map((s) => `<button class="pill-toggle" style="height:26px;" data-st="${s}">${s}</button>`).join("")}
                </div>
                <div style="display:flex;gap:4px;padding:0 4px 4px;">
                  <input type="text" id="mCustomSt" class="field-input" placeholder="Custom label…" style="min-height:28px;height:28px;font-size:12px;" />
                  <button class="btn-primary" id="mCustomStBtn" style="height:28px;padding:0 8px;font-size:12px;">Use</button>
                </div>
              </div>
            </div>
          </div>

          <!-- Always-Pinned Right Actions (Never clipped at narrow widths) -->
          <div class="toolbar-pinned-right">
            <button class="ed-tool-btn icon-only" id="edUndoBtn" title="Undo (Ctrl+Z)" aria-label="Undo">${iconSvg("undo", 16, "currentColor")}</button>
            <button class="ed-tool-btn icon-only" id="edRedoBtn" title="Redo (Ctrl+Y)" aria-label="Redo">${iconSvg("redo", 16, "currentColor")}</button>
            <button class="ed-tool-btn icon-only" id="edReadingModeBtn" title="Distraction-free reading mode (Esc to exit)" aria-label="Toggle reading mode">${iconSvg("focusMode", 16, "currentColor")}</button>
            <div class="tb-group">
              <button class="ed-tool-btn icon-only" id="edMoreBtn" title="More actions" aria-label="More actions">${iconSvg("more", 18, "currentColor")}</button>
              <div class="tb-popover align-right hidden" id="popMore" role="menu" style="min-width:224px;">
                <button class="tb-pop-item" id="ovSaveAs"><span class="tb-pop-item-left">${iconSvg("save", 16, "currentColor")}Save As…</span><span class="mono" style="color:var(--text-muted);">Ctrl+Shift+S</span></button>
                <button class="tb-pop-item" id="ovPrint"><span class="tb-pop-item-left">${iconSvg("print", 16, "currentColor")}Print…</span><span class="mono" style="color:var(--text-muted);">Ctrl+P</span></button>
                <div class="tb-pop-sep"></div>
                <button class="tb-pop-item" id="ovInsertImage"><span class="tb-pop-item-left">${iconSvg("image", 16, "currentColor")}Insert image…</span></button>
                <button class="tb-pop-item" id="ovLink"><span class="tb-pop-item-left">${iconSvg("link", 16, "currentColor")}Add link</span></button>
                <button class="tb-pop-item" id="ovFindReplace"><span class="tb-pop-item-left">${iconSvg("search", 16, "currentColor")}Find &amp; replace…</span></button>
                <button class="tb-pop-item" id="ovWhiteout"><span class="tb-pop-item-left">${iconSvg("whiteout", 16, "currentColor")}Whiteout / Redact</span></button>
                <button class="tb-pop-item" id="ovOcr"><span class="tb-pop-item-left">${iconSvg("scan-text", 16, "currentColor")}Run OCR on scan</span></button>
                <div class="tb-pop-sep"></div>
                <label class="checkbox-row" style="padding:4px 8px;font-size:12px;"><input type="checkbox" id="ovShowAnnots" ${state.showAnnotations ? "checked" : ""} /> Show annotations</label>
                <label class="checkbox-row" style="padding:4px 8px;font-size:12px;"><input type="checkbox" id="ovFillMode" ${state.formFillMode ? "checked" : ""} /> Form fill mode</label>
                <label class="checkbox-row" style="padding:4px 8px;font-size:12px;"><input type="checkbox" id="edFlattenChk" ${state.flattenOnSave ? "checked" : ""} /> Flatten on save</label>
              </div>
            </div>
            <button class="btn-primary" id="edApplyBtn" style="height:30px;padding:0 12px;font-size:12px;" title="Save PDF (Ctrl+S)">
              ${iconSvg("save", 14, "currentColor")} Save
            </button>
          </div>
        </div>

        <div class="editor-body" id="edBody">
          <aside class="editor-rail-left" id="edLeftRail" aria-label="Document navigation">
            <div class="rail-tabs" role="tablist" aria-label="Navigation sections">
              <button class="rail-tab active" data-ltab="pages" role="tab" aria-selected="true" title="Thumbnails" aria-label="Thumbnails">${iconSvg("scrollMode", 18, "currentColor")}</button>
              <button class="rail-tab" data-ltab="bookmarks" role="tab" aria-selected="false" title="Bookmarks" aria-label="Bookmarks">${iconSvg("outline", 18, "currentColor")}</button>
              <button class="rail-tab" data-ltab="search" role="tab" aria-selected="false" title="Search (Ctrl+F)" aria-label="Search">${iconSvg("search", 18, "currentColor")}</button>
              <button class="rail-tab" data-ltab="comments" role="tab" aria-selected="false" title="Comments &amp; Annotations" aria-label="Comments">${iconSvg("comment", 18, "currentColor")}</button>
              <button class="rail-tab" data-ltab="attachments" role="tab" aria-selected="false" title="Attachments" aria-label="Attachments">${iconSvg("paperclip", 18, "currentColor")}</button>
            </div>
            <div class="rail-scroll" id="edRailContent"></div>
          </aside>
          <div class="rail-resize-handle" id="edRailResize" role="separator" aria-orientation="vertical" aria-label="Resize left panel"></div>

          <div class="editor-canvas-scroll" id="edCanvasScroll" tabindex="0" aria-label="PDF document pages"></div>

          <aside class="editor-inspector collapsed" id="edInspector" aria-label="Properties"></aside>
        </div>

        <footer class="editor-statusbar" id="edStatusbar" role="contentinfo">
          <div class="sb-group">
            <button class="mini-btn" id="sbPrevPage" title="Previous page" aria-label="Previous page" style="height:20px;min-width:20px;">${iconSvg("chevronLeft", 12, "currentColor")}</button>
            <input type="number" id="edPageJump" class="sb-input" min="1" max="${state.pages.length}" value="1" aria-label="Page number" />
            <span id="edTotalPagesLbl" style="color:var(--text-muted);">/ ${state.pages.length}</span>
            <button class="mini-btn" id="sbNextPage" title="Next page" aria-label="Next page" style="height:20px;min-width:20px;">${iconSvg("chevronRight", 12, "currentColor")}</button>
            <span class="sb-sep ed-hide-sm"></span>
            <span id="sbPageDims" class="mono ed-hide-sm" style="color:var(--text-muted);"></span>
            <span id="sbSaveState" class="sb-save-pill">Saved</span>
            <span id="sbStatusNote" style="color:var(--text-muted);"></span>
          </div>

          <div class="sb-group">
            <button class="mini-btn active" id="sbModeScroll" title="Continuous scrolling" aria-label="Continuous view" style="height:20px;">${iconSvg("scrollMode", 14, "currentColor")}</button>
            <button class="mini-btn" id="sbModeSingle" title="Single page view" aria-label="Single page view" style="height:20px;">${iconSvg("singlePage", 14, "currentColor")}</button>
            <span class="sb-sep"></span>
            <button class="mini-btn" id="sbFitWidth" title="Fit width" style="height:20px;">${iconSvg("fitWidth", 14, "currentColor")} Fit width</button>
            <button class="mini-btn ed-hide-sm" id="sbFitPage" title="Fit page" style="height:20px;">${iconSvg("fitPage", 14, "currentColor")} Fit page</button>
            <span class="sb-sep"></span>
            <button class="mini-btn" id="edZoomOut" title="Zoom out (Ctrl+-)" aria-label="Zoom out" style="height:20px;min-width:20px;">${iconSvg("minus", 12, "currentColor")}</button>
            <input type="range" id="edZoomSlider" class="sb-zoom-slider ed-hide-sm" min="50" max="240" value="${Math.round(state.zoom * 100)}" aria-label="Zoom level" />
            <span id="edZoomLbl" style="min-width:40px;text-align:center;font-weight:600;">${Math.round(state.zoom * 100)}%</span>
            <button class="mini-btn" id="edZoomIn" title="Zoom in (Ctrl+=)" aria-label="Zoom in" style="height:20px;min-width:20px;">${iconSvg("plus", 12, "currentColor")}</button>
          </div>
        </footer>
      </div>
    `;

    const toolbarEl = container.querySelector("#edToolbar");
    const leftRailEl = container.querySelector("#edLeftRail");
    const railContentEl = container.querySelector("#edRailContent");
    const railResizeEl = container.querySelector("#edRailResize");
    const scrollEl = container.querySelector("#edCanvasScroll");
    const inspectorEl = container.querySelector("#edInspector");
    const sbPageDims = container.querySelector("#sbPageDims");
    const sbStatusNote = container.querySelector("#sbStatusNote");

    let resizeFitTimer = null;
    function cleanupEditor() {
      clearFloatingUI(false);
      if (pageObserver) { pageObserver.disconnect(); pageObserver = null; }
      if (thumbObserver) { thumbObserver.disconnect(); thumbObserver = null; }
      clearTimeout(zoomDebounceTimer);
      clearTimeout(resizeFitTimer);
      cancelSearch().catch(() => {});
      if (state.fileInfo.docId) call("cancelStaleRenders", state.fileInfo.docId, renderToken + 100).catch(() => {});
      window.removeEventListener("keydown", onEditorKeydown);
      window.removeEventListener("mousedown", onWindowClickClosePopovers);
      window.removeEventListener("resize", onResizeRefit);
      document.removeEventListener("copy", onDocumentCopy);
    }

    /* Fast offscreen canvas metric cache for exact horizontal span width alignment (PDF.js-style scaleX) */
    const _measureCanvas = document.createElement("canvas");
    const _measureCtx = _measureCanvas.getContext("2d");
    function computeSpanScaleX(sp, targetWidthPx) {
      if (!_measureCtx || !sp.text || !targetWidthPx || targetWidthPx < 4) return 1;
      try {
        const weight = sp.bold ? "700" : "400";
        const style = sp.italic ? "italic" : "normal";
        _measureCtx.font = `${style} ${weight} ${sp.size * state.zoom}px ${sp.cssFamily || "'Arial', sans-serif"}`;
        const measured = _measureCtx.measureText(sp.text).width;
        if (!measured || measured < 2) return 1;
        const ratio = targetWidthPx / measured;
        return Math.max(0.45, Math.min(2.4, ratio));
      } catch (_) {
        return 1;
      }
    }

    async function copyTextWithFeedback(text) {
      const clean = String(text ?? "").replace(/\r\n/g, "\n").replace(/\u00a0/g, " ");
      if (!clean.trim()) {
        toast("Nothing to copy in selection.", "info");
        return false;
      }
      let ok = false;
      try {
        ok = Boolean(await call("copyToClipboard", clean));
      } catch (_) {}
      if (!ok) {
        try {
          await navigator.clipboard.writeText(clean);
          ok = true;
        } catch (_) {}
      }
      if (ok) {
        const words = clean.trim().split(/\s+/).length;
        const hasTabs = clean.includes("\t");
        const label = hasTabs
          ? `Copied ${words} word(s) with table columns`
          : words === 1
            ? `Copied "${clean.trim().slice(0, 28)}"`
            : `Copied ${words} words (${clean.length} chars)`;
        toast(label, "success");
      } else {
        toast("Clipboard unavailable. Try pressing Ctrl+C again.", "error");
      }
      return ok;
    }

    function getSelectionRectsPt(range, ovRect) {
      return Array.from(range.getClientRects())
        .filter((r) => r.width > 1.2 && r.height > 1.2)
        .map((r) => [
          (r.left - ovRect.left) / state.zoom,
          (r.top - ovRect.top) / state.zoom,
          (r.right - ovRect.left) / state.zoom,
          (r.bottom - ovRect.top) / state.zoom,
        ]);
    }

    async function extractSelectionAccurate(overlay, pg, sel) {
      if (!sel || !sel.rangeCount) return "";
      const range = sel.getRangeAt(0);
      const domText = sel.toString().replace(/\u00a0/g, " ");
      // Single-span partial substring selection: preserve exact character selection inside one word/line
      const sEl = range.startContainer.nodeType === 3 ? range.startContainer.parentElement : range.startContainer;
      const eEl = range.endContainer.nodeType === 3 ? range.endContainer.parentElement : range.endContainer;
      const sHit = sEl?.closest?.(".pdf-span-hitbox");
      const eHit = eEl?.closest?.(".pdf-span-hitbox");
      if (sHit && eHit && sHit === eHit && domText.trim().length > 0) {
        const fullLen = (sHit.textContent || "").length;
        if (domText.length < fullLen) return domText;
      }
      // Multi-span, line, column, or table selection: query PyMuPDF ground-truth word extractor
      if (state.fileInfo.path && !pg.blank) {
        const ovRect = overlay.getBoundingClientRect();
        const rects = getSelectionRectsPt(range, ovRect);
        if (rects.length) {
          try {
            const res = await call("extractSelectedText", state.fileInfo.path, pg.origIndex, JSON.stringify(rects), pg.rotation || 0);
            if (res && res.ok && res.text && res.text.trim()) {
              return res.text;
            }
          } catch (_) {}
        }
      }
      return domText;
    }

    function onDocumentCopy(e) {
      if (!container.querySelector(".editor-shell") || !isActiveTab()) return;
      const typing = ["INPUT", "TEXTAREA", "SELECT"].includes(document.activeElement?.tagName) || document.activeElement?.isContentEditable;
      if (typing) return;
      const sel = window.getSelection();
      if (!sel || !sel.rangeCount || !sel.toString().trim()) return;
      const node = sel.anchorNode?.nodeType === 3 ? sel.anchorNode.parentElement : sel.anchorNode;
      const textLayer = node?.closest?.(".editor-text-layer");
      if (!textLayer || !container.contains(textLayer)) return;
      const wrap = textLayer.closest(".editor-page-wrapper");
      const pg = wrap ? state.pages[Number(wrap.dataset.pidx)] : null;
      const overlay = wrap?.querySelector(".editor-overlay-layer");
      if (!pg || !overlay) return;
      // Put immediate clean DOM fallback synchronously on clipboard event, then upgrade with exact PyMuPDF extraction
      e.preventDefault();
      const quickFallback = sel.toString().replace(/\u00a0/g, " ");
      if (e.clipboardData) e.clipboardData.setData("text/plain", quickFallback);
      extractSelectionAccurate(overlay, pg, sel).then((accurate) => {
        copyTextWithFeedback(accurate || quickFallback);
      });
    }
    document.addEventListener("copy", onDocumentCopy);

    updateTab({
      cleanup: cleanupEditor,
      onSave: () => handleSaveClick(),
      onPrint: doPrint,
    });

    function onWindowClickClosePopovers(e) {
      if (openPopoverId && !e.target.closest(".tb-group")) closeToolbarPopovers();
    }
    window.addEventListener("mousedown", onWindowClickClosePopovers);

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

    function syncToolInkEcho() {
      const hlBtn = toolbarEl.querySelector('[data-edtool="annot_highlight"]');
      const annotBtn = toolbarEl.querySelector("#edAnnotMenuBtn");
      const shBtn = toolbarEl.querySelector("#edShapesMenuBtn");
      if (hlBtn) {
        hlBtn.style.setProperty("--tool-ink", state.subStyle.annotColor);
        hlBtn.classList.add("has-ink-echo");
      }
      if (annotBtn) {
        annotBtn.style.setProperty("--tool-ink", state.subStyle.annotColor);
        annotBtn.classList.add("has-ink-echo");
      }
      if (shBtn) {
        shBtn.style.setProperty("--tool-ink", state.subStyle.strokeColor);
        shBtn.classList.add("has-ink-echo");
      }
    }

    function setActiveTool(t, skipRefresh = false) {
      clearFloatingUI(true);
      closeToolbarPopovers();
      state.activeTool = t;
      toolbarEl.querySelectorAll("[data-edtool]").forEach((b) => {
        b.classList.toggle("active", b.dataset.edtool === t);
      });
      syncToolInkEcho();
      const label = {
        select: "Select text · Alt+drag to copy column/table · Ctrl+C",
        text: "Text editor · click text to edit, or empty space to add",
        whiteout: "Drag area to cover or redact",
        link: "Drag area to add link",
        sign: state.activeSignatureDataUrl ? "Click page to place signature" : "Select Sign to draw or upload",
        stamp: `Click page to stamp ${state.activeStampText}`,
      }[t] || (t.startsWith("annot_") ? `Drag to ${t.replace("annot_", "").replace("_", " ")}` : (t.startsWith("shape_") ? `Drag to draw ${t.replace("shape_", "")}` : ""));
      sbStatusNote.textContent = label;
      if (!skipRefresh) refreshHydratedPages();
    }

    async function runInlineOcr() {
      if (!state.fileInfo.path) return;
      toast("Running offline OCR…", "info", 4000);
      try {
        const res = await window.PrismClient.runTool("ocr-pdf", {
          files: [state.fileInfo.path],
          options: { dpi: 200, alsoExportText: false },
          toolName: "OCR",
        });
        if (res.previewInfo) {
          state.fileInfo = res.previewInfo;
          updateTab({ filePath: res.previewInfo.path, title: res.previewInfo.name });
          state.pages.forEach((p) => { p.data = null; p.bgCanvas = null; p.hydrated = false; });
          toast(`OCR complete (${res.result?.recognizedWords || 0} words recognized).`, "success");
          buildCanvasSlots();
          renderLeftRail();
        }
      } catch (err) {
        toast(`OCR failed: ${err.message}`, "error", 5000);
      }
    }

    async function runAutoDetectFields(pageIdx) {
      const pg = state.pages[pageIdx];
      if (!pg || pg.blank) return toast("Auto-detect requires an existing PDF page.", "error");
      const res = await call("autoDetectFormFields", state.fileInfo.path, pg.origIndex);
      const found = res.fields || [];
      if (!found.length) return toast("No underscore lines or checkboxes found on this page.");
      snapshot();
      found.forEach((f, idx) => {
        state.newFields.push({
          uid: `nf_${Date.now()}_${idx}`, pageUid: pg.uid, type: f.type, name: f.name,
          bbox: f.bbox, value: f.type === "checkbox" ? false : "", options: ["Option 1", "Option 2"], fontSize: 11,
        });
      });
      toast(`Added ${found.length} detected field(s) on page ${pageIdx + 1}.`, "success");
      refreshHydratedPages();
    }

    async function ensurePageData(pg) {
      if (pg.blank) {
        if (!pg.data) pg.data = { width: 595.28, height: 841.89, spans: [], docFonts: [], builtinFonts: [], links: [], widgets: [], images: [], annots: [], attachments: [] };
        return pg.data;
      }
      if (!pg.data) {
        pg.data = await call("getPageEditorData", state.fileInfo.path, pg.origIndex);
        if (pg.data && pg.data.width && pg.data.height) { pg.width = pg.data.width; pg.height = pg.data.height; }
        injectFontFaces(pg.data);
      }
      return pg.data;
    }

    function sampleBgColor(pg, bboxPt, pdata) {
      if (pg.blank || !pg.bgCanvas || !pdata) return getComputedStyle(document.documentElement).getPropertyValue("--paper-bg").trim() || "white";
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
          if (lum > bestLum) { bestLum = lum; bestRgb = [d[0], d[1], d[2]]; }
        }
        return `rgb(${bestRgb[0]}, ${bestRgb[1]}, ${bestRgb[2]})`;
      } catch (_) {
        return "white";
      }
    }

    /* ---------------- Left Panel (Thumbnails / Bookmarks / Search / Comments / Attachments) ---------------- */
    function setLeftTab(tabName) {
      state.leftTab = tabName;
      if (!state.leftOpen) {
        state.leftOpen = true;
        leftRailEl.classList.remove("collapsed");
      }
      leftRailEl.querySelectorAll(".rail-tab").forEach((b) => {
        const act = b.dataset.ltab === tabName;
        b.classList.toggle("active", act);
        b.setAttribute("aria-selected", act ? "true" : "false");
      });
      renderLeftRail();
    }

    leftRailEl.querySelectorAll(".rail-tab").forEach((b) => {
      b.onclick = () => setLeftTab(b.dataset.ltab);
    });

    railResizeEl.onmousedown = (e) => {
      e.preventDefault();
      const startX = e.clientX;
      const startW = leftRailEl.getBoundingClientRect().width;
      const onMove = (ev) => {
        leftRailEl.style.width = `${Math.max(184, Math.min(360, startW + (ev.clientX - startX)))}px`;
      };
      const onUp = () => { window.removeEventListener("mousemove", onMove); window.removeEventListener("mouseup", onUp); };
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
          railContentEl.innerHTML = `<div style="padding:16px 8px;text-align:center;color:var(--text-muted);font-size:12px;">No bookmarks in this document.</div>`;
          return;
        }
        bms.forEach((b) => {
          const btn = document.createElement("button");
          btn.className = "tb-pop-item";
          btn.style.height = "auto";
          btn.style.padding = `6px 8px 6px ${8 + Math.max(0, (b.level - 1) * 12)}px`;
          btn.innerHTML = `<span style="flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escHtml(b.title)}</span><span class="mono" style="color:var(--text-muted);">${b.page}</span>`;
          btn.onclick = () => jumpToPage(Math.max(0, (b.page || 1) - 1), true);
          railContentEl.appendChild(btn);
        });
        return;
      }

      if (state.leftTab === "comments") {
        if (state.existingComments === null && state.fileInfo.path) {
          const res = await call("getDocumentAnnotations", state.fileInfo.path);
          state.existingComments = res.annotations || [];
        }
        const uidToPage = Object.fromEntries(state.pages.map((p, i) => [p.uid, i + 1]));
        const added = state.objects
          .filter((o) => o.kind === "annotation")
          .map((o) => ({
            uid: o.uid,
            page: uidToPage[o.pageUid] || 1,
            type: o.annotType || "note",
            content: o.text || (o.annotType === "highlight" ? "Highlight" : o.annotType === "underline" ? "Underline" : o.annotType === "strikeout" ? "Strikeout" : "Drawing"),
            isNew: true,
          }));
        const all = [...added, ...(state.existingComments || [])];
        if (!all.length) {
          railContentEl.innerHTML = `<div style="padding:16px 8px;text-align:center;color:var(--text-muted);font-size:12px;">No comments or annotations yet. Use Highlight or Sticky note to add one.</div>`;
          return;
        }
        all.forEach((c) => {
          const card = document.createElement("div");
          card.className = "comment-card";
          card.innerHTML = `
            <div class="comment-card-head">
              <span>Page ${c.page} · ${escHtml(c.type)}</span>
              ${c.isNew ? `<button class="mini-btn" style="height:20px;min-width:20px;" data-delc="${escHtml(c.uid)}" aria-label="Delete comment">${iconSvg("trash", 12, "currentColor")}</button>` : ""}
            </div>
            <div class="comment-card-body">${escHtml(c.content || c.author || "Annotation")}</div>
          `;
          card.onclick = (e) => {
            if (e.target.closest("[data-delc]")) return;
            jumpToPage(Math.max(0, (c.page || 1) - 1));
          };
          const del = card.querySelector("[data-delc]");
          if (del) {
            del.onclick = (e) => {
              e.stopPropagation();
              snapshot();
              state.objects = state.objects.filter((o) => o.uid !== c.uid);
              refreshHydratedPages();
              renderLeftRail();
            };
          }
          railContentEl.appendChild(card);
        });
        return;
      }

      if (state.leftTab === "search") {
        railContentEl.innerHTML = `
          <div style="display:flex;flex-direction:column;gap:8px;">
            <input type="search" id="railSearchInput" class="field-input" style="min-height:28px;height:28px;font-size:12px;" placeholder="Find text…" value="${escHtml(state.searchQuery)}" aria-label="Search document text" />
            <div style="display:flex;align-items:center;justify-content:space-between;font-size:12px;color:var(--text-muted);">
              <label class="checkbox-row" style="font-size:12px;"><input type="checkbox" id="railSearchCase" ${state.searchMatchCase ? "checked" : ""} style="width:14px;height:14px;" /> Match case</label>
              <button class="btn-ghost hidden" id="railSearchCancel" style="height:22px;padding:0 4px;">Cancel</button>
            </div>
            <div id="railSearchCount" class="tabular" style="font-size:12px;color:var(--text-muted);">${state.searchQuery && !state.searching ? `${state.searchTotal} hit(s)` : ""}</div>
            <div id="railSearchHits" style="display:flex;flex-direction:column;gap:4px;"></div>
          </div>
        `;
        const inp = railContentEl.querySelector("#railSearchInput");
        const chk = railContentEl.querySelector("#railSearchCase");
        const hitsEl = railContentEl.querySelector("#railSearchHits");
        const countEl = railContentEl.querySelector("#railSearchCount");
        const cancelBtn = railContentEl.querySelector("#railSearchCancel");

        const paintHits = () => {
          if (!state.searchQuery.trim()) {
            hitsEl.innerHTML = `<div style="padding:8px 4px;color:var(--text-muted);font-size:12px;">Press Enter to search ${state.pages.length} page(s) in the background.</div>`;
            return;
          }
          if (!state.searchResults.length) {
            hitsEl.innerHTML = `<div style="padding:8px 4px;color:var(--text-muted);font-size:12px;">No matches found.</div>`;
            return;
          }
          hitsEl.innerHTML = state.searchResults.map((r) => `
            <button class="comment-card" data-srpage="${r.page - 1}">
              <div class="comment-card-head tabular"><span>Page ${r.page}</span><span>${r.count}×</span></div>
              <div class="comment-card-body">${escHtml(r.snippet)}</div>
            </button>
          `).join("");
          hitsEl.querySelectorAll("[data-srpage]").forEach((b) => {
            b.onclick = () => {
              const idx = Number(b.dataset.srpage);
              state.searchActiveKey = `${idx + 1}_0`;
              jumpToPage(idx, true);
              refreshSearchHighlights();
            };
          });
        };

        const runSearch = async () => {
          state.searchQuery = inp.value;
          state.searchMatchCase = chk.checked;
          if (!state.searchQuery.trim()) {
            await cancelSearch();
            state.searching = false;
            state.searchResults = [];
            state.searchTotal = 0;
            countEl.textContent = "";
            cancelBtn.classList.add("hidden");
            paintHits();
            refreshSearchHighlights();
            return;
          }
          state.searching = true;
          countEl.textContent = "Searching…";
          cancelBtn.classList.remove("hidden");
          try {
            const res = await searchDocumentAsync(
              state.fileInfo.path,
              state.searchQuery,
              state.searchMatchCase,
              (pct) => { if (countEl.isConnected) countEl.textContent = `Searching… ${pct}%`; }
            );
            state.searching = false;
            cancelBtn.classList.add("hidden");
            state.searchResults = res.results || [];
            state.searchTotal = res.total || 0;
            if (countEl.isConnected) countEl.textContent = `${state.searchTotal} hit(s)`;
            if (state.searchResults.length) state.searchActiveKey = `${state.searchResults[0].page}_0`;
            if (hitsEl.isConnected) paintHits();
            refreshSearchHighlights();
          } catch (err) {
            state.searching = false;
            if (cancelBtn.isConnected) cancelBtn.classList.add("hidden");
            if (countEl.isConnected) countEl.textContent = err.message || "Search cancelled";
          }
        };

        cancelBtn.onclick = async () => {
          await cancelSearch();
          state.searching = false;
          cancelBtn.classList.add("hidden");
          countEl.textContent = "Search cancelled";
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
          <button class="btn-secondary" id="edAddAttBtn" style="height:28px;font-size:12px;">${iconSvg("plus", 14, "currentColor")} Attach file</button>
          ${!atts.length && !state.addedAttachments.length ? `<div style="padding:16px 4px;text-align:center;color:var(--text-muted);font-size:12px;">No embedded attachments.</div>` : ""}
          ${atts.map((a) => `
            <div class="file-row" style="padding:8px;">
              <div class="file-row-meta"><div class="file-row-name" style="font-size:12px;">${escHtml(a.name)}</div><div class="file-row-sub">${fmtBytes(a.size)}</div></div>
              <button class="mini-btn" data-delatt="${escHtml(a.name)}" aria-label="Delete attachment">${iconSvg("x", 12, "currentColor")}</button>
            </div>
          `).join("")}
          ${state.addedAttachments.map((a, idx) => `
            <div class="file-row" style="padding:8px;">
              <div class="file-row-meta"><div class="file-row-name" style="font-size:12px;">${escHtml(a.name)}</div><div class="file-row-sub">Pending</div></div>
              <button class="mini-btn" data-delnewatt="${idx}" aria-label="Remove attachment">${iconSvg("x", 12, "currentColor")}</button>
            </div>
          `).join("")}
        `;
        railContentEl.querySelector("#edAddAttBtn").onclick = async () => {
          const picked = await call("pickFiles", "any", true);
          if (picked.length) { markDirty(); for (const p of picked) state.addedAttachments.push({ path: p, name: p.split(/[\\/]/).pop() }); renderLeftRail(); }
        };
        railContentEl.querySelectorAll("[data-delatt]").forEach((b) => { b.onclick = () => { markDirty(); state.deletedAttachments.push(b.dataset.delatt); renderLeftRail(); }; });
        railContentEl.querySelectorAll("[data-delnewatt]").forEach((b) => { b.onclick = () => { state.addedAttachments.splice(Number(b.dataset.delnewatt), 1); renderLeftRail(); }; });
        return;
      }

      /* Virtualized Thumbnail Strip */
      thumbObserver = new IntersectionObserver((entries) => {
        entries.forEach(async (entry) => {
          if (!entry.isIntersecting) return;
          const card = entry.target;
          if (card.dataset.thumbLoaded === "1") return;
          card.dataset.thumbLoaded = "1";
          const idx = Number(card.dataset.pidx);
          const pg = state.pages[idx];
          if (!pg || pg.blank) return;
          const url = await call("getPageUrlSeq", state.fileInfo.path, pg.origIndex, 72, pg.rotation, renderToken);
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
        const hPx = Math.max(80, Math.min(240, Math.round(172 * aspect)));
        const card = document.createElement("div");
        card.className = `ed-thumb-item ${idx === state.activePageIdx ? "active" : ""}`;
        card.dataset.pidx = String(idx);
        card.innerHTML = `
          <div class="ed-thumb-paper" style="height:${hPx}px;">
            <span class="mono" style="font-size:12px;color:var(--paper-muted);">${pg.blank ? "Blank" : idx + 1}</span>
          </div>
          <div class="ed-thumb-meta">
            <span>${idx + 1}</span>
            <div class="ed-thumb-tools">
              <button class="mini-btn" style="height:20px;min-width:20px;padding:0;" data-rot="-90" title="Rotate left" aria-label="Rotate page ${idx + 1} left">${iconSvg("rotateLeft", 12, "currentColor")}</button>
              <button class="mini-btn" style="height:20px;min-width:20px;padding:0;" data-rot="90" title="Rotate right" aria-label="Rotate page ${idx + 1} right">${iconSvg("rotateRight", 12, "currentColor")}</button>
              ${state.pages.length > 1 ? `<button class="mini-btn" style="height:20px;min-width:20px;padding:0;" data-del="1" title="Delete page" aria-label="Delete page ${idx + 1}">${iconSvg("trash", 12, "currentColor")}</button>` : ""}
            </div>
          </div>
        `;
        card.onclick = (e) => { if (!e.target.closest("button")) jumpToPage(idx); };
        card.querySelectorAll("[data-rot]").forEach((b) => {
          b.onclick = () => { pg.rotation = (pg.rotation + Number(b.dataset.rot) + 360) % 360; pg.hydrated = false; markDirty(); renderLeftRail(); buildCanvasSlots(); };
        });
        const delBtn = card.querySelector("[data-del]");
        if (delBtn) {
          delBtn.onclick = () => {
            if (state.pages.length <= 1) return;
            markDirty();
            state.pages.splice(idx, 1);
            state.activePageIdx = Math.min(state.activePageIdx, state.pages.length - 1);
            renderLeftRail(); buildCanvasSlots(); updateStatusbarDims();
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
      updateStatusbarDims(); renderLeftRail(); buildCanvasSlots();
    }

    function jumpToPage(idx, flashDest = false) {
      const clamped = Math.max(0, Math.min(state.pages.length - 1, idx));
      state.activePageIdx = clamped;
      updateStatusbarDims();
      highlightActiveThumb();
      if (state.viewMode === "single") buildCanvasSlots();
      else {
        const target = scrollEl.querySelector(`[data-page-uid="${state.pages[clamped].uid}"]`);
        if (target) {
          target.scrollIntoView({ behavior: isReducedMotion() ? "auto" : "smooth", block: "start" });
          if (flashDest && !isReducedMotion()) {
            target.classList.add("dest-flash");
            setTimeout(() => target.classList.remove("dest-flash"), 480);
          }
        }
      }
    }

    /* ---------------- Virtualized Canvas + Server-Side Render Cancellation ---------------- */
    function buildCanvasSlots() {
      const myToken = ++renderToken;
      if (state.fileInfo.docId) call("cancelStaleRenders", state.fileInfo.docId, myToken).catch(() => {});
      clearFloatingUI(false);
      if (pageObserver) { pageObserver.disconnect(); pageObserver = null; }

      const visibleIndices = state.viewMode === "single" ? [state.activePageIdx] : state.pages.map((_, i) => i);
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
        insBar.innerHTML = `<button class="pill-toggle" style="height:24px;">${iconSvg("plus", 12, "currentColor")} Insert blank page</button>`;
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
            if (!pg.hydrated) hydratePage(wrap, pg, pIdx, myToken);
            if (entry.intersectionRatio > bestRatio) { bestRatio = entry.intersectionRatio; bestVisible = pIdx; }
          }
        });
        if (bestVisible !== null && bestVisible !== state.activePageIdx && state.viewMode === "scroll") {
          state.activePageIdx = bestVisible;
          updateStatusbarDims();
          highlightActiveThumb();
        }
        evictDistantPages();
      }, { root: scrollEl, rootMargin: "520px 0px", threshold: [0, 0.2, 0.5] });

      scrollEl.querySelectorAll(".editor-page-wrapper").forEach((wrap) => pageObserver.observe(wrap));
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
      let removed = 0;
      const excess = hydrated.length - MAX_HYDRATED_PAGES;
      for (const h of hydrated) {
        if (removed >= excess) break;
        if (h.dist <= 2 || pageHasEdits(h.pg) || h.wrap.querySelector("#spanEditTxt")) continue;
        h.pg.hydrated = false;
        h.pg.bgCanvas = null;
        h.wrap.innerHTML = `<div class="page-placeholder-shimmer">Page ${h.pIdx + 1}</div>`;
        removed++;
      }
    }

    function refreshHydratedPages() {
      scrollEl.querySelectorAll(".editor-page-wrapper").forEach((wrap) => {
        const pg = state.pages[Number(wrap.dataset.pidx)];
        if (pg && pg.hydrated) renderOverlayContents(wrap, pg, pg.data || { width: pg.width, height: pg.height, spans: [], widgets: [] });
      });
    }

    function refreshSearchHighlights() {
      scrollEl.querySelectorAll(".editor-page-wrapper").forEach((wrap) => {
        const overlay = wrap.querySelector(".editor-overlay-layer");
        if (overlay) renderSearchRects(overlay, Number(wrap.dataset.pidx));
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
        const url = await call("getPageUrlSeq", state.fileInfo.path, pg.origIndex, Math.round(96 * state.zoom), pg.rotation, myToken);
        if (myToken !== renderToken || !wrap.isConnected) return;
        img.src = url;
        img.alt = `Document page ${pIdx + 1}`;
        img.className = "page-raster";
        img.style.cssText = "width:100%;height:100%;display:block;border-radius:2px;pointer-events:none;";
        img.onload = () => {
          img.classList.add("loaded");
          try {
            const cvs = document.createElement("canvas");
            cvs.width = img.naturalWidth || Math.round(w);
            cvs.height = img.naturalHeight || Math.round(h);
            cvs.getContext("2d", { willReadFrequently: true }).drawImage(img, 0, 0, cvs.width, cvs.height);
            pg.bgCanvas = cvs;
            wrap.querySelectorAll(".text-cover[data-cov-bbox]").forEach((cov) => {
              cov.style.backgroundColor = sampleBgColor(pg, JSON.parse(cov.dataset.covBbox), pdata);
            });
          } catch (_) {}
        };
        wrap.appendChild(img);
      }

      const overlay = document.createElement("div");
      overlay.className = "editor-overlay-layer";
      wrap.appendChild(overlay);
      renderOverlayContents(wrap, pg, pdata);
      if (pIdx === state.activePageIdx) updateStatusbarDims();
    }

    function renderOverlayContents(wrap, pg, pdata) {
      const overlay = wrap.querySelector(".editor-overlay-layer");
      if (!overlay) return;
      const pIdx = Number(wrap.dataset.pidx);
      overlay.innerHTML = "";
      renderSearchRects(overlay, pIdx);

      // 1. Existing PDF Text Layer (clean selectable reading layer in "select", Sejda click-to-edit in "text")
      const isTextEditMode = state.activeTool === "text";
      const isSelectMode = state.activeTool === "select";
      if ((isTextEditMode || isSelectMode) && pg.rotation === 0 && pdata.spans && pdata.spans.length) {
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
          div.className = `pdf-span-hitbox ${isSelectMode ? "view-only" : ""} ${edited ? "edited" : ""}`;
          div.dataset.spanId = sp.id;
          const targetW = Math.max(8, (x1 - x0) * state.zoom);
          div.style.left = `${x0 * state.zoom}px`;
          div.style.top = `${y0 * state.zoom}px`;
          div.style.height = `${Math.max(10, (y1 - y0) * state.zoom)}px`;
          div.style.fontSize = `${sp.size * state.zoom}px`;
          div.style.fontFamily = sp.cssFamily || "'Arial', sans-serif";
          div.style.fontWeight = sp.bold ? "700" : "400";
          div.style.fontStyle = sp.italic ? "italic" : "normal";
          div.textContent = sp.text;
          const sx = computeSpanScaleX(sp, targetW);
          if (Math.abs(sx - 1) > 0.025) {
            div.style.transform = `scaleX(${sx.toFixed(4)})`;
          }

          if (isTextEditMode) {
            div.addEventListener("mouseenter", () => {
              if (!edited) sbStatusNote.textContent = `${sp.fontDisplayName || sp.font} · ${sp.size} pt${sp.bold ? " · Bold" : ""}${sp.italic ? " · Italic" : ""}`;
            });
            div.addEventListener("mouseleave", () => {
              if (!edited && state.activeTool === "text") sbStatusNote.textContent = "Text editor · click text to edit, or empty space to add";
            });
          }

          let downX = 0, downY = 0;
          div.addEventListener("mousedown", (e) => {
            if (e.button !== 0 || eyedropperActive) return;
            downX = e.clientX; downY = e.clientY;
            if (activeSelectionBar) { activeSelectionBar.remove(); activeSelectionBar = null; }
          });

          div.addEventListener("mouseup", (e) => {
            if (e.button !== 0 || eyedropperActive) return;
            e.stopPropagation();
            const dist = Math.hypot(e.clientX - downX, e.clientY - downY);
            const sel = window.getSelection();
            const selText = sel ? sel.toString() : "";
            if (dist >= 8 && selText.trim().length >= 2) {
              showSelectionActionBar(overlay, pg, pdata, sel, spanLookup);
            } else if (isTextEditMode) {
              if (sel) sel.removeAllRanges();
              openInlineSpanEditor(overlay, pg, pdata, sp, div);
            }
          });

          div.addEventListener("contextmenu", (e) => {
            e.preventDefault();
            e.stopPropagation();
            const sel = window.getSelection();
            const hasSel = Boolean(sel && sel.rangeCount && sel.toString().trim());
            showContextMenu([
              ...(hasSel ? [{ label: "Copy selection", icon: "copy", shortcut: "Ctrl+C", action: async () => { const t = await extractSelectionAccurate(overlay, pg, sel); await copyTextWithFeedback(t); } }] : []),
              { label: hasSel ? "Copy this line" : "Copy text", icon: "copy", shortcut: hasSel ? "" : "Ctrl+C", action: () => copyTextWithFeedback(sp.text) },
              { label: "Copy entire page text", icon: "file-text", action: async () => { if (!state.fileInfo.path || pg.blank) return; const res = await call("extractPageText", state.fileInfo.path, pg.origIndex); if (res?.ok) await copyTextWithFeedback(res.text); } },
              { label: "Select all on page", icon: "align", shortcut: "Ctrl+A", action: () => { const r = document.createRange(); r.selectNodeContents(textLayer); const s2 = window.getSelection(); s2.removeAllRanges(); s2.addRange(r); } },
              { separator: true },
              { label: "Edit text", icon: "pen", action: () => openInlineSpanEditor(overlay, pg, pdata, sp, div) },
              { label: "Highlight", icon: "highlight", action: () => { snapshot(); state.objects.push({ uid: `an_${Date.now()}`, pageUid: pg.uid, kind: "annotation", annotType: "highlight", bbox: [...sp.bbox], color: state.subStyle.annotColor }); refreshHydratedPages(); } },
              { label: "Whiteout", icon: "whiteout", action: () => { snapshot(); state.whiteouts.push({ uid: `wo_${Date.now()}`, pageUid: pg.uid, bbox: [...sp.bbox], trueRedact: false }); refreshHydratedPages(); } },
            ], e.clientX, e.clientY);
          });

          textLayer.appendChild(div);
        });

        textLayer.addEventListener("mouseup", (e) => {
          if (e.button !== 0 || eyedropperActive || e.target !== textLayer) return;
          const sel = window.getSelection();
          if (sel && sel.toString().trim().length >= 2) { e.stopPropagation(); showSelectionActionBar(overlay, pg, pdata, sel, spanLookup); }
        });
        overlay.appendChild(textLayer);
      }

      // 2. Existing AcroForm Widgets
      (pdata.widgets || []).forEach((wd) => {
        if (state.deletedWidgets.some((d) => d.pageUid === pg.uid && d.name === wd.name)) return;
        overlay.appendChild(renderWidgetOverlay(pg, wd, false));
      });

      // 3. Added New Form Fields
      state.newFields.filter((f) => f.pageUid === pg.uid).forEach((nf) => overlay.appendChild(renderWidgetOverlay(pg, nf, true)));

      // 4. Whiteouts
      state.whiteouts.filter((wo) => wo.pageUid === pg.uid).forEach((wo) => {
        const el = makePositionedBox(wo);
        el.style.background = wo.trueRedact ? "var(--redact-preview-bg)" : "var(--paper-bg)";
        el.style.border = `1px dashed ${wo.trueRedact ? "var(--redact-border)" : "var(--border-strong)"}`;
        if (wo.trueRedact) el.innerHTML = `<span class="mono" style="color:var(--paper-bg);font-size:12px;padding:2px;">REDACT</span>`;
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
      if (state.objects.some((o) => o.uid === obj.uid)) overlay.appendChild(renderAddedObject(overlay, pg, pdata, obj));
    }

    function buildCommittedEditElement(overlay, pg, pdata, sp, edited) {
      const [x0, y0] = sp.bbox;
      const el = document.createElement("div");
      el.className = "text-editable";
      el.dataset.committedKey = `${pg.uid}_${sp.id}`;
      el.style.left = `${(x0 + (edited.dx || 0)) * state.zoom - 2}px`;
      el.style.top = `${(y0 + (edited.dy || 0)) * state.zoom}px`;
      el.style.fontSize = `${edited.size * state.zoom}px`;
      el.style.fontFamily = edited.cssFamily || sp.cssFamily || "'Arial', sans-serif";
      el.style.fontWeight = edited.bold ? "700" : "400";
      el.style.fontStyle = edited.italic ? "italic" : "normal";
      el.style.color = edited.color;
      el.style.textAlign = edited.align || "left";
      el.textContent = edited.newText;

      let moved = false;
      el.onmousedown = (e) => {
        if (e.button !== 0 || eyedropperActive) return;
        e.stopPropagation(); moved = false;
        const sx = e.clientX, sy = e.clientY, origDx = edited.dx || 0, origDy = edited.dy || 0;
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
          if (moved) markDirty(); else openInlineSpanEditor(overlay, pg, pdata, sp, el);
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
        pageUid: pg.uid, pageIndex: pg.origIndex, spanId: sp.id,
        bbox: [...sp.bbox], pdfBbox: sp.pdfBbox || [...sp.bbox], origin: [...sp.origin],
        dx: 0, dy: 0, newText: sp.text, size: sp.size,
        font: sp.font, fontDisplayName: sp.fontDisplayName || sp.font,
        fontId: sp.fontId || "helv", systemFamily: sp.systemFamily || "Arial",
        cssFamily: sp.cssFamily || "'Arial', sans-serif",
        docFontXref: sp.docFontXref || null, useEmbeddedFont: Boolean(sp.docFontXref),
        bold: Boolean(sp.bold), italic: Boolean(sp.italic),
        color: sp.color || "black", align: "left", deleted: false,
      };
      Object.assign(state.subStyle, {
        fontId: cur.fontId, fontDisplayName: cur.fontDisplayName,
        systemFamily: cur.systemFamily, cssFamily: cur.cssFamily,
        size: cur.size, bold: cur.bold, italic: cur.italic, color: cur.color,
      });

      if (targetEl && targetEl.classList.contains("text-editable")) targetEl.style.display = "none";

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
            cur.fontId !== sp.fontId || (cur.dx || 0) !== 0 || (cur.dy || 0) !== 0 || cur.align !== "left";
          if (!val.trim()) { snapshot(); state.textEdits[editKey] = { ...cur, newText: "", deleted: true }; }
          else if (changed || state.textEdits[editKey]) { snapshot(); state.textEdits[editKey] = { ...cur, newText: val, deleted: false }; }
        }
        barEl.remove(); boxEl.remove(); liveCover.remove();
        syncOverlaySpanEdit(overlay, pg, pdata, sp, editKey);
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
        onDragMove: (ddx, ddy) => { cur.dx = (cur.dx || 0) + ddx; cur.dy = (cur.dy || 0) + ddy; syncBox(); positionFloatBar(); },
        onLink: () => {
          const uri = window.prompt("Hyperlink URL:", "https://");
          if (uri) {
            snapshot();
            const r = boxEl.getBoundingClientRect(), ovr = overlay.getBoundingClientRect();
            state.objects.push({ uid: `lnk_${Date.now()}`, pageUid: pg.uid, kind: "link", bbox: [(r.left - ovr.left) / state.zoom, (r.top - ovr.top) / state.zoom, (r.right - ovr.left) / state.zoom, (r.bottom - ovr.top) / state.zoom], uri });
            toast("Link added.", "success");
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
          state.objects.push(clone); commit(false); syncOverlayNewObj(overlay, pg, pdata, clone);
        },
        onDelete: () => {
          activeFloatCleanup = null; window.removeEventListener("mousedown", onOutside, true);
          snapshot(); state.textEdits[editKey] = { ...cur, newText: "", deleted: true };
          barEl.remove(); boxEl.remove(); liveCover.remove();
          syncOverlaySpanEdit(overlay, pg, pdata, sp, editKey);
        },
        focusTarget: () => boxEl.focus(),
      });

      function positionFloatBar() {
        const leftPx = Math.max(4, (x0 + (cur.dx || 0)) * state.zoom - 2);
        const topPx = (y0 + (cur.dy || 0)) * state.zoom - 44;
        barEl.style.left = `${leftPx}px`;
        barEl.style.top = `${topPx < 0 ? (y0 + (cur.dy || 0)) * state.zoom + cur.size * state.zoom + 10 : topPx}px`;
      }
      positionFloatBar();
      activeFloatCleanup = commit;

      const onOutside = (e) => {
        if (eyedropperActive || e.target === boxEl || boxEl.contains(e.target) || barEl.contains(e.target) || e.target.closest("#appModal") || e.target.closest("#contextMenu")) return;
        lastOutsideCommitEvent = e; commit(false);
      };
      boxEl.addEventListener("mousedown", (e) => e.stopPropagation());
      boxEl.addEventListener("mouseup", (e) => e.stopPropagation());
      boxEl.addEventListener("keydown", (e) => { if (e.key === "Escape") { e.preventDefault(); commit(true); } });
      overlay.appendChild(boxEl); overlay.appendChild(barEl);

      setTimeout(() => {
        window.addEventListener("mousedown", onOutside, true);
        boxEl.focus();
        try {
          const range = document.createRange(); range.selectNodeContents(boxEl); range.collapse(false);
          const sel = window.getSelection(); sel.removeAllRanges(); sel.addRange(range);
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
        boxEl.style.color = cur.color || "black";
        boxEl.style.textAlign = cur.align || "left";
      };
      syncBox();

      const commit = (cancelOnly = false) => {
        if (!boxEl.isConnected) return;
        activeFloatCleanup = null; window.removeEventListener("mousedown", onOutside, true);
        const val = (boxEl.innerText || "").replace(/\r?\n$/, "");
        if (!cancelOnly) {
          if (!val.trim()) state.objects = state.objects.filter((o) => o.uid !== cur.uid);
          else {
            cur.text = val;
            cur.bbox[2] = cur.bbox[0] + Math.max(40, boxEl.offsetWidth / state.zoom);
            cur.bbox[3] = cur.bbox[1] + Math.max(cur.size * 1.3, boxEl.offsetHeight / state.zoom);
          }
        }
        barEl.remove(); boxEl.remove(); syncOverlayNewObj(overlay, pg, pdata, cur);
      };

      const barEl = createSejdaFloatingBar({
        cur, pdata, overlay, pg,
        onChange: syncBox,
        onDragMove: (ddx, ddy) => { cur.bbox = [cur.bbox[0] + ddx, cur.bbox[1] + ddy, cur.bbox[2] + ddx, cur.bbox[3] + ddy]; syncBox(); positionFloatBar(); },
        onLink: () => { const uri = window.prompt("Hyperlink URL:", "https://"); if (uri) { state.objects.push({ uid: `lnk_${Date.now()}`, pageUid: pg.uid, kind: "link", bbox: [...cur.bbox], uri }); toast("Link added.", "success"); } },
        onDuplicate: () => {
          snapshot();
          const clone = { ...JSON.parse(JSON.stringify(cur)), uid: `obj_${Date.now()}`, bbox: [cur.bbox[0], cur.bbox[1] + cur.size * 1.4, cur.bbox[2], cur.bbox[3] + cur.size * 1.4] };
          state.objects.push(clone); commit(false); syncOverlayNewObj(overlay, pg, pdata, clone);
        },
        onDelete: () => {
          activeFloatCleanup = null; window.removeEventListener("mousedown", onOutside, true);
          snapshot(); state.objects = state.objects.filter((o) => o.uid !== cur.uid);
          barEl.remove(); boxEl.remove(); syncOverlayNewObj(overlay, pg, pdata, cur);
        },
        focusTarget: () => boxEl.focus(),
      });

      function positionFloatBar() {
        const topPx = cur.bbox[1] * state.zoom - 44;
        barEl.style.left = `${Math.max(4, cur.bbox[0] * state.zoom)}px`;
        barEl.style.top = `${topPx < 0 ? cur.bbox[1] * state.zoom + cur.size * state.zoom + 10 : topPx}px`;
      }
      positionFloatBar();
      activeFloatCleanup = commit;

      const onOutside = (e) => {
        if (eyedropperActive || e.target === boxEl || boxEl.contains(e.target) || barEl.contains(e.target) || e.target.closest("#appModal")) return;
        lastOutsideCommitEvent = e; commit(false);
      };
      boxEl.addEventListener("mousedown", (e) => e.stopPropagation());
      boxEl.addEventListener("mouseup", (e) => e.stopPropagation());
      boxEl.addEventListener("keydown", (e) => { if (e.key === "Escape") { e.preventDefault(); commit(true); } });
      overlay.appendChild(boxEl); overlay.appendChild(barEl);

      setTimeout(() => {
        window.addEventListener("mousedown", onOutside, true);
        boxEl.focus();
        if (selectAll) {
          try { const range = document.createRange(); range.selectNodeContents(boxEl); const sel = window.getSelection(); sel.removeAllRanges(); sel.addRange(range); } catch (_) {}
        }
      }, 10);
    }

    function createSejdaFloatingBar({ cur, pdata, overlay, pg, onChange, onDragMove, onLink, onDuplicate, onDelete, focusTarget }) {
      const bar = document.createElement("div");
      bar.className = "sejda-float-bar";
      bar.addEventListener("mousedown", (e) => e.stopPropagation());

      bar.innerHTML = `
        <button class="fb-btn ${cur.bold ? "active" : ""}" id="inBold" title="Bold" style="font-weight:700;">B</button>
        <button class="fb-btn ${cur.italic ? "active" : ""}" id="inItalic" title="Italic" style="font-style:italic;font-family:Georgia,serif;">I</button>
        <div style="position:relative;">
          <button class="fb-btn" id="inAlignBtn" title="Text alignment">${iconSvg("alignLeft", 14, "currentColor")}${iconSvg("chevronDown", 10, "currentColor")}</button>
          <div class="fb-popover hidden" id="inAlignPop" style="min-width:120px;">
            ${["left", "center", "right", "justify"].map((al) => `<button class="fb-menu-item ${cur.align === al ? "selected" : ""}" data-al="${al}">${al[0].toUpperCase() + al.slice(1)}</button>`).join("")}
          </div>
        </div>
        <div style="position:relative;">
          <button class="fb-btn tabular" id="inSizeBtn" title="Font size"><span id="inSizeLbl">${Math.round(cur.size)}</span> pt ${iconSvg("chevronDown", 10, "currentColor")}</button>
          <div class="fb-popover hidden" id="inSizePop" style="min-width:120px;">
            <input type="number" id="inSizeInput" class="field-input" value="${cur.size}" min="4" max="144" step="0.5" style="min-height:26px;height:26px;margin-bottom:4px;" />
            ${FONT_PRESET_SIZES.map((sz) => `<button class="fb-menu-item ${Math.round(cur.size) === sz ? "selected" : ""}" data-sz="${sz}">${sz}</button>`).join("")}
          </div>
        </div>
        <div style="position:relative;">
          <button class="fb-btn" id="inFontBtn" title="Font family"><span id="inFontLbl" style="max-width:128px;overflow:hidden;text-overflow:ellipsis;">${escHtml(cur.fontDisplayName || "Helvetica")}</span> ${iconSvg("chevronDown", 10, "currentColor")}</button>
          <div class="fb-popover hidden" id="inFontPop" style="min-width:252px;"></div>
        </div>
        <div style="position:relative;">
          <button class="fb-btn" id="inColBtn" title="Text color">
            <span id="inColDot" style="width:14px;height:14px;border-radius:4px;background:${cur.color};border:1px solid var(--border-strong);"></span>
            ${iconSvg("chevronDown", 10, "currentColor")}
          </button>
          <div class="fb-popover hidden" id="inColPop" style="min-width:196px;"></div>
        </div>
        <span class="fb-sep"></span>
        <button class="fb-btn" id="inLinkBtn" title="Link">${iconSvg("link", 14, "currentColor")}</button>
        <button class="fb-btn" id="inMoveBtn" title="Move" style="cursor:move;">${iconSvg("move", 14, "currentColor")}</button>
        <button class="fb-btn" id="inDupBtn" title="Duplicate">${iconSvg("copy", 14, "currentColor")}</button>
        <button class="fb-btn" id="inDelete" title="Delete" style="color:var(--error);">${iconSvg("trash", 14, "currentColor")}</button>
        <button class="fb-btn" id="inDone" title="Done" style="background:var(--accent);color:var(--text-on-accent);margin-left:2px;">${iconSvg("check", 14, "currentColor")}</button>
      `;

      const closeAllPops = (except = null) => bar.querySelectorAll(".fb-popover").forEach((p) => { if (p !== except) p.classList.add("hidden"); });

      bar.querySelector("#inBold").onclick = () => { cur.bold = !cur.bold; bar.querySelector("#inBold").classList.toggle("active", cur.bold); onChange(); focusTarget(); };
      bar.querySelector("#inItalic").onclick = () => { cur.italic = !cur.italic; bar.querySelector("#inItalic").classList.toggle("active", cur.italic); onChange(); focusTarget(); };

      const alignPop = bar.querySelector("#inAlignPop");
      bar.querySelector("#inAlignBtn").onclick = () => { closeAllPops(alignPop); alignPop.classList.toggle("hidden"); };
      alignPop.querySelectorAll("[data-al]").forEach((b) => { b.onclick = () => { cur.align = b.dataset.al; alignPop.classList.add("hidden"); onChange(); focusTarget(); }; });

      const sizePop = bar.querySelector("#inSizePop"), sizeLbl = bar.querySelector("#inSizeLbl"), sizeInp = bar.querySelector("#inSizeInput");
      bar.querySelector("#inSizeBtn").onclick = () => { closeAllPops(sizePop); sizePop.classList.toggle("hidden"); sizeInp.focus(); };
      sizeInp.oninput = () => { cur.size = Math.max(4, Number(sizeInp.value) || cur.size); sizeLbl.textContent = Math.round(cur.size); onChange(); };
      sizePop.querySelectorAll("[data-sz]").forEach((b) => { b.onclick = () => { cur.size = Number(b.dataset.sz); sizeInp.value = cur.size; sizeLbl.textContent = cur.size; sizePop.classList.add("hidden"); onChange(); focusTarget(); }; });

      const fontPop = bar.querySelector("#inFontPop"), fontLbl = bar.querySelector("#inFontLbl");
      const renderFontPop = () => {
        const builtins = (pdata && pdata.builtinFonts && pdata.builtinFonts.length) ? pdata.builtinFonts : [
          { id: "helv", name: "Helvetica", css: "'Helvetica', 'Arial', sans-serif" },
          { id: "Arial", name: "Arial", css: "'Arial', sans-serif" },
          { id: "tiro", name: "Times-Roman", css: "'Times New Roman', serif" },
          { id: "cour", name: "Courier", css: "'Courier New', monospace" },
          { id: "Calibri", name: "Calibri", css: "'Calibri', sans-serif" },
          { id: "Segoe UI", name: "Segoe UI", css: "'Segoe UI', sans-serif" },
        ];
        const docFonts = (pdata && pdata.docFonts) || [];
        fontPop.innerHTML = `
          <button class="fb-menu-item" id="fbMoreFontsBtn" style="color:var(--accent);font-weight:600;border-bottom:1px solid var(--border-subtle);margin-bottom:4px;">+ More Windows fonts…</button>
          ${docFonts.length ? `<div class="tb-popover-title">Document fonts</div>` : ""}
          ${docFonts.map((df) => `<button class="fb-menu-item ${cur.docFontXref === df.xref && cur.useEmbeddedFont ? "selected" : ""}" data-dfxref="${df.xref}" data-dfname="${escHtml(df.name)}" data-dfcss="${escHtml(df.cssFamily || df.name)}"><span style="font-family:${escHtml(df.cssFamily || "inherit")};">${escHtml(df.name)}</span><span style="color:var(--text-muted);">${df.isSubset ? "Subset" : "Doc"}</span></button>`).join("")}
          <div class="tb-popover-title">Standard fonts</div>
          ${builtins.map((bf) => `<button class="fb-menu-item ${cur.fontId === bf.id && !cur.useEmbeddedFont ? "selected" : ""}" data-bfid="${escHtml(bf.id)}" data-bfname="${escHtml(bf.name)}" data-bfcss="${escHtml(bf.css)}"><span style="font-family:${escHtml(bf.css)};">${escHtml(bf.name)}</span>${cur.fontId === bf.id ? iconSvg("check", 12, "var(--accent)") : ""}</button>`).join("")}
        `;
        fontPop.querySelectorAll("[data-bfid]").forEach((b) => {
          b.onclick = () => {
            cur.fontId = b.dataset.bfid; cur.fontDisplayName = b.dataset.bfname;
            cur.systemFamily = b.dataset.bfname === "Helvetica" ? "Arial" : (b.dataset.bfname === "Times-Roman" ? "Times New Roman" : (b.dataset.bfname === "Courier" ? "Courier New" : b.dataset.bfname));
            cur.cssFamily = b.dataset.bfcss; cur.useEmbeddedFont = false;
            fontLbl.textContent = cur.fontDisplayName; fontPop.classList.add("hidden"); onChange(); focusTarget();
          };
        });
        fontPop.querySelectorAll("[data-dfxref]").forEach((b) => {
          b.onclick = () => {
            const xref = Number(b.dataset.dfxref);
            cur.fontId = `doc_xref_${xref}`; cur.docFontXref = xref; cur.fontDisplayName = b.dataset.dfname;
            cur.cssFamily = `'${b.dataset.dfcss}', '${b.dataset.dfname}', sans-serif`; cur.useEmbeddedFont = true;
            fontLbl.textContent = cur.fontDisplayName; fontPop.classList.add("hidden"); onChange(); focusTarget();
          };
        });
        fontPop.querySelector("#fbMoreFontsBtn").onclick = () => {
          fontPop.classList.add("hidden");
          openWindowsFontsModal((wf) => {
            ensureWinFontLoaded(wf.name, wf.file);
            cur.fontId = wf.name; cur.fontDisplayName = wf.name; cur.systemFamily = wf.name;
            cur.cssFamily = `'${wf.name}', sans-serif`; cur.useEmbeddedFont = false;
            fontLbl.textContent = wf.name; onChange(); focusTarget();
          });
        };
      };
      bar.querySelector("#inFontBtn").onclick = () => { closeAllPops(fontPop); renderFontPop(); fontPop.classList.toggle("hidden"); };

      const colPop = bar.querySelector("#inColPop"), colDot = bar.querySelector("#inColDot");
      const applyColor = (val) => { cur.color = val; colDot.style.background = val; onChange(); };
      const renderColPop = () => {
        colPop.innerHTML = `
          <div class="fb-color-grid">${PDF_CONTENT_SWATCHES.map((c) => `<button class="fb-swatch" data-c="${c}" style="background:${c};" title="${c}" aria-label="${c}"></button>`).join("")}</div>
          <div style="display:flex;gap:6px;margin-bottom:6px;align-items:center;">
            <input type="color" id="fbColNative" value="${String(cur.color).startsWith("#") ? cur.color : "#000000"}" style="width:28px;height:24px;padding:0;border:1px solid var(--border-subtle);" />
            <input type="text" id="fbColHex" class="field-input mono" value="${escHtml(cur.color)}" style="flex:1;min-height:24px;height:24px;font-size:12px;" />
          </div>
          <button class="fb-menu-item" id="fbEyedropper" style="border-top:1px solid var(--border-subtle);padding-top:6px;">${iconSvg("eyedropper", 14, "currentColor")} Sample from page</button>
        `;
        colPop.querySelectorAll("[data-c]").forEach((sw) => { sw.onclick = () => { applyColor(sw.dataset.c); colPop.classList.add("hidden"); focusTarget(); }; });
        colPop.querySelector("#fbColNative").oninput = (e) => { applyColor(e.target.value); colPop.querySelector("#fbColHex").value = e.target.value; };
        colPop.querySelector("#fbColHex").onchange = (e) => applyColor(e.target.value);
        colPop.querySelector("#fbEyedropper").onclick = () => {
          colPop.classList.add("hidden");
          if (!pg.bgCanvas) return toast("Page image still loading.", "error");
          eyedropperActive = true; overlay.style.cursor = "crosshair";
          toast("Click anywhere on the page to sample its color.");
          const pick = (ev) => {
            ev.stopPropagation(); ev.preventDefault();
            const r = overlay.getBoundingClientRect();
            const px = Math.max(0, Math.min(pg.bgCanvas.width - 1, Math.floor(((ev.clientX - r.left) / r.width) * pg.bgCanvas.width)));
            const py = Math.max(0, Math.min(pg.bgCanvas.height - 1, Math.floor(((ev.clientY - r.top) / r.height) * pg.bgCanvas.height)));
            const d = pg.bgCanvas.getContext("2d", { willReadFrequently: true }).getImageData(px, py, 1, 1).data;
            applyColor(`#${[d[0], d[1], d[2]].map((v) => v.toString(16).padStart(2, "0")).join("")}`);
            eyedropperActive = false; overlay.style.cursor = "";
            window.removeEventListener("mousedown", pick, true); focusTarget();
          };
          window.addEventListener("mousedown", pick, true);
        };
      };
      bar.querySelector("#inColBtn").onclick = () => { closeAllPops(colPop); renderColPop(); colPop.classList.toggle("hidden"); };

      bar.querySelector("#inMoveBtn").onmousedown = (e) => {
        e.preventDefault(); e.stopPropagation();
        let lx = e.clientX, ly = e.clientY;
        const onMove = (ev) => { onDragMove((ev.clientX - lx) / state.zoom, (ev.clientY - ly) / state.zoom); lx = ev.clientX; ly = ev.clientY; };
        const onUp = () => { window.removeEventListener("mousemove", onMove); window.removeEventListener("mouseup", onUp); };
        window.addEventListener("mousemove", onMove); window.addEventListener("mouseup", onUp);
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
        <h3 style="margin:0 0 12px;font-size:16px;font-weight:600;">Local Windows fonts (${all.length})</h3>
        <input type="search" id="wfSearch" class="field-input" placeholder="Search installed fonts…" style="margin-bottom:8px;" />
        <div id="wfList" style="max-height:320px;overflow-y:auto;display:flex;flex-direction:column;gap:2px;"></div>
      `, (card, close) => {
        const inp = card.querySelector("#wfSearch"), list = card.querySelector("#wfList");
        const draw = () => {
          const q = inp.value.trim().toLowerCase();
          const filtered = all.filter((f) => !q || f.name.toLowerCase().includes(q)).slice(0, 60);
          list.innerHTML = filtered.map((f, i) => `<button class="fb-menu-item" data-wf="${i}"><span>${escHtml(f.name)}</span><span class="mono" style="color:var(--text-muted);">${escHtml(f.file)}</span></button>`).join("");
          list.querySelectorAll("[data-wf]").forEach((b) => { b.onclick = () => { const chosen = filtered[Number(b.dataset.wf)]; close(); onPick(chosen); }; });
        };
        inp.oninput = draw; draw(); setTimeout(() => inp.focus(), 16);
      });
    }

    function showSelectionActionBar(overlay, pg, pdata, sel, spanLookup) {
      if (activeSelectionBar) { activeSelectionBar.remove(); activeSelectionBar = null; }
      if (!sel || !sel.rangeCount) return;
      const range = sel.getRangeAt(0), selText = sel.toString().trim();
      if (!selText) return;
      const ovRect = overlay.getBoundingClientRect(), rangeRect = range.getBoundingClientRect();
      if (!rangeRect.width && !rangeRect.height) return;

      const bar = document.createElement("div");
      bar.className = "selection-action-bar";
      bar.style.left = `${Math.max(6, rangeRect.left - ovRect.left)}px`;
      bar.style.top = `${Math.max(-42, rangeRect.top - ovRect.top - 42)}px`;
      bar.innerHTML = `
        <button class="mini-btn" data-sa="edit" style="color:var(--accent);">${iconSvg("pen", 12, "currentColor")} Edit</button>
        <button class="mini-btn" data-sa="copy">${iconSvg("copy", 12, "currentColor")} Copy</button>
        <button class="mini-btn" data-sa="highlight" title="Highlight">${iconSvg("highlight", 12, "currentColor")}</button>
        <button class="mini-btn" data-sa="underline" title="Underline">${iconSvg("underline", 12, "currentColor")}</button>
        <button class="mini-btn" data-sa="strikeout" title="Strikeout">${iconSvg("strikeout", 12, "currentColor")}</button>
        <button class="mini-btn" data-sa="whiteout" title="Whiteout">${iconSvg("whiteout", 12, "currentColor")}</button>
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
            const accurate = await extractSelectionAccurate(overlay, pg, sel);
            await copyTextWithFeedback(accurate || selText);
            sel.removeAllRanges(); bar.remove(); activeSelectionBar = null;
            return;
          }
          if (act === "edit") {
            let node = range.startContainer; if (node.nodeType === 3) node = node.parentElement;
            const hitbox = node && node.closest ? node.closest(".pdf-span-hitbox") : null;
            const sp = hitbox ? spanLookup.get(hitbox.dataset.spanId) : null;
            sel.removeAllRanges(); bar.remove(); activeSelectionBar = null;
            if (sp && hitbox) openInlineSpanEditor(overlay, pg, pdata, sp, hitbox);
            return;
          }
          const boxes = getRectsPt(); if (!boxes.length) return;
          snapshot();
          const css = getComputedStyle(document.documentElement);
          if (act === "whiteout") boxes.forEach((b) => state.whiteouts.push({ uid: `wo_${Date.now()}_${Math.random()}`, pageUid: pg.uid, bbox: b, trueRedact: state.subStyle.trueRedact }));
          else {
            const cmap = { highlight: css.getPropertyValue("--annot-highlight").trim(), underline: css.getPropertyValue("--annot-underline").trim(), strikeout: css.getPropertyValue("--annot-strikeout").trim() };
            boxes.forEach((b) => state.objects.push({ uid: `an_${Date.now()}_${Math.random()}`, pageUid: pg.uid, kind: "annotation", annotType: act, bbox: b, color: cmap[act] }));
          }
          sel.removeAllRanges(); bar.remove(); activeSelectionBar = null;
          refreshHydratedPages();
          if (state.leftTab === "comments") renderLeftRail();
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
        refreshHydratedPages();
        renderInspector();
      };
      makeDraggable(el, item);
      return el;
    }

    function makeDraggable(el, item) {
      el.onmousedown = (e) => {
        if (e.button !== 0 || (state.formFillMode && item.type) || ["INPUT", "SELECT", "TEXTAREA"].includes(e.target.tagName)) return;
        e.stopPropagation();
        state.selectedUid = item.uid;
        const sx = e.clientX, sy = e.clientY, orig = [...item.bbox];
        let didMove = false;
        const onMove = (ev) => {
          const dx = (ev.clientX - sx) / state.zoom, dy = (ev.clientY - sy) / state.zoom;
          if (Math.hypot(dx, dy) > 1) didMove = true;
          item.bbox = [orig[0] + dx, orig[1] + dy, orig[2] + dx, orig[3] + dy];
          el.style.left = `${item.bbox[0] * state.zoom}px`; el.style.top = `${item.bbox[1] * state.zoom}px`;
        };
        const onUp = () => { window.removeEventListener("mousemove", onMove); window.removeEventListener("mouseup", onUp); if (didMove) markDirty(); renderInspector(); };
        window.addEventListener("mousemove", onMove); window.addEventListener("mouseup", onUp);
      };
    }

    function renderWidgetOverlay(pg, wd, isNew) {
      const uid = wd.uid || `wd_${pg.uid}_${wd.name}`;
      const el = makePositionedBox(isNew ? wd : { ...wd, uid });
      el.style.background = "var(--accent-soft)";
      el.style.border = "1px solid var(--accent)";
      el.style.borderRadius = "2px";
      const valKey = `${pg.uid}_${wd.name}`;
      const val = isNew ? wd.value : (valKey in state.widgetValues ? state.widgetValues[valKey] : wd.value);
      if (state.formFillMode) {
        if (wd.type === "checkbox" || wd.type === "radio") {
          const chk = document.createElement("input"); chk.type = "checkbox"; chk.checked = Boolean(val); chk.style.width = "100%"; chk.style.height = "100%";
          chk.onchange = () => { markDirty(); if (isNew) wd.value = chk.checked; else state.widgetValues[valKey] = chk.checked; };
          el.appendChild(chk);
        } else if (wd.type === "dropdown") {
          const sel = document.createElement("select"); sel.style.width = "100%"; sel.style.height = "100%";
          (wd.options || ["Option 1"]).forEach((opt) => { const o = document.createElement("option"); o.value = opt; o.textContent = opt; if (opt === val) o.selected = true; sel.appendChild(o); });
          sel.onchange = () => { markDirty(); if (isNew) wd.value = sel.value; else state.widgetValues[valKey] = sel.value; };
          el.appendChild(sel);
        } else {
          const inp = document.createElement(wd.type === "multiline" ? "textarea" : "input");
          inp.value = val || ""; inp.placeholder = wd.name;
          inp.style.cssText = `width:100%;height:100%;border:none;background:transparent;color:var(--paper-ink);font-size:${(wd.fontSize || 11) * state.zoom}px;`;
          inp.oninput = () => { markDirty(); if (isNew) wd.value = inp.value; else state.widgetValues[valKey] = inp.value; };
          el.appendChild(inp);
        }
      } else {
        el.innerHTML = `<span class="mono" style="font-size:12px;color:var(--accent);padding:1px 3px;">${escHtml(wd.name)}</span>`;
      }
      return el;
    }

    function renderAddedObject(overlay, pg, pdata, obj) {
      if (obj.kind === "text") {
        const el = document.createElement("div");
        el.className = "text-editable"; el.dataset.objUid = obj.uid;
        el.style.left = `${obj.bbox[0] * state.zoom}px`; el.style.top = `${obj.bbox[1] * state.zoom}px`;
        el.style.fontSize = `${(obj.size || 14) * state.zoom}px`; el.style.fontFamily = obj.cssFamily || "'Arial', sans-serif";
        el.style.fontWeight = obj.bold ? "700" : "400"; el.style.fontStyle = obj.italic ? "italic" : "normal";
        el.style.color = obj.color || "black"; el.style.textAlign = obj.align || "left"; el.textContent = obj.text || "";

        let moved = false;
        el.onmousedown = (e) => {
          if (e.button !== 0 || eyedropperActive) return;
          e.stopPropagation(); moved = false;
          const sx = e.clientX, sy = e.clientY, orig = [...obj.bbox];
          const onMove = (ev) => {
            if (Math.hypot(ev.clientX - sx, ev.clientY - sy) < 5) return;
            moved = true;
            const dx = (ev.clientX - sx) / state.zoom, dy = (ev.clientY - sy) / state.zoom;
            obj.bbox = [orig[0] + dx, orig[1] + dy, orig[2] + dx, orig[3] + dy];
            el.style.left = `${obj.bbox[0] * state.zoom}px`; el.style.top = `${obj.bbox[1] * state.zoom}px`;
          };
          const onUp = () => {
            window.removeEventListener("mousemove", onMove); window.removeEventListener("mouseup", onUp);
            if (moved) markDirty(); else { el.style.display = "none"; openInlineNewTextEditor(overlay, pg, pdata, obj, false); }
          };
          window.addEventListener("mousemove", onMove); window.addEventListener("mouseup", onUp);
        };
        return el;
      }

      const el = makePositionedBox(obj);
      if (obj.kind === "symbol") {
        el.style.color = obj.color || "black"; el.style.fontSize = `${(obj.size || 14) * state.zoom}px`; el.style.fontWeight = "700"; el.textContent = obj.text || "";
      } else if (obj.kind === "image" || obj.kind === "signature" || obj.kind === "stamp") {
        const img = document.createElement("img"); img.src = obj.dataUrl || ""; img.style.cssText = "width:100%;height:100%;object-fit:contain;pointer-events:none;"; el.appendChild(img);
      } else if (obj.kind === "link") {
        el.style.background = "var(--accent-soft)"; el.style.border = "1px dashed var(--accent)";
        el.innerHTML = `<span style="font-size:12px;color:var(--accent);padding:2px;display:inline-flex;align-items:center;gap:4px;">${iconSvg("link", 12, "currentColor")}${escHtml(obj.uri || ("p." + obj.targetPage))}</span>`;
      } else if (obj.kind === "shape") {
        const svgNS = "http://www.w3.org/2000/svg", svg = document.createElementNS(svgNS, "svg");
        svg.setAttribute("width", "100%"); svg.setAttribute("height", "100%"); svg.style.overflow = "visible";
        const sw = (obj.strokeWidth || 2) * state.zoom;
        const w = Math.max(10, (obj.bbox[2] - obj.bbox[0]) * state.zoom), h = Math.max(10, (obj.bbox[3] - obj.bbox[1]) * state.zoom);
        let child;
        if (obj.shapeType === "ellipse") {
          child = document.createElementNS(svgNS, "ellipse");
          child.setAttribute("cx", w / 2); child.setAttribute("cy", h / 2);
          child.setAttribute("rx", Math.max(2, w / 2 - sw)); child.setAttribute("ry", Math.max(2, h / 2 - sw));
        } else if (obj.shapeType === "line" || obj.shapeType === "arrow") {
          child = document.createElementNS(svgNS, "line");
          child.setAttribute("x1", (obj.points[0][0] - obj.bbox[0]) * state.zoom); child.setAttribute("y1", (obj.points[0][1] - obj.bbox[1]) * state.zoom);
          child.setAttribute("x2", (obj.points[1][0] - obj.bbox[0]) * state.zoom); child.setAttribute("y2", (obj.points[1][1] - obj.bbox[1]) * state.zoom);
        } else {
          child = document.createElementNS(svgNS, "rect");
          child.setAttribute("x", 0); child.setAttribute("y", 0); child.setAttribute("width", w); child.setAttribute("height", h);
        }
        child.setAttribute("stroke", obj.strokeColor || state.subStyle.strokeColor);
        child.setAttribute("stroke-width", sw);
        child.setAttribute("fill", obj.fillColor && obj.fillColor !== "transparent" ? obj.fillColor : "none");
        child.setAttribute("opacity", obj.opacity ?? 1);
        svg.appendChild(child); el.appendChild(svg);
      } else if (obj.kind === "annotation") {
        if (obj.annotType === "highlight") { el.style.background = obj.color || "var(--annot-highlight)"; el.style.opacity = "0.38"; }
        else if (obj.annotType === "underline") { el.style.borderBottom = `2px solid ${obj.color || "var(--annot-underline)"}`; }
        else if (obj.annotType === "strikeout") { el.style.borderTop = `2px solid ${obj.color || "var(--annot-strikeout)"}`; el.style.marginTop = `${((obj.bbox[3] - obj.bbox[1]) * state.zoom) / 2}px`; }
        else if (obj.annotType === "note") {
          el.style.cssText += "width:24px;height:24px;background:var(--annot-note-bg);border:1px solid var(--annot-note-border);border-radius:4px;display:grid;place-items:center;color:var(--annot-note-ink);";
          el.innerHTML = iconSvg("note", 14, "currentColor"); el.title = obj.text || "Note";
        } else if (obj.annotType === "ink" || obj.annotType === "freehand_highlight") {
          const svgNS = "http://www.w3.org/2000/svg", svg = document.createElementNS(svgNS, "svg");
          svg.setAttribute("width", "100%"); svg.setAttribute("height", "100%");
          const path = document.createElementNS(svgNS, "path"), pts = obj.points || [];
          path.setAttribute("d", pts.map((p, i) => `${i === 0 ? "M" : "L"}${(p[0] - obj.bbox[0]) * state.zoom} ${(p[1] - obj.bbox[1]) * state.zoom}`).join(" "));
          path.setAttribute("fill", "none"); path.setAttribute("stroke", obj.color || "var(--annot-highlight)");
          path.setAttribute("stroke-width", (obj.strokeWidth || 3) * state.zoom);
          path.setAttribute("stroke-linecap", "round"); path.setAttribute("opacity", obj.opacity ?? 1);
          svg.appendChild(path); el.appendChild(svg);
        }
      }
      return el;
    }

    function setupOverlayInteraction(overlay, pg, pdata) {
      overlay.oncontextmenu = (e) => {
        if (e.target.closest(".pdf-span-hitbox")) return;
        e.preventDefault();
        const rect = overlay.getBoundingClientRect();
        const xPt = (e.clientX - rect.left) / state.zoom, yPt = (e.clientY - rect.top) / state.zoom;
        showContextMenu([
          { label: "Copy entire page text", icon: "copy", action: async () => { if (!state.fileInfo.path || pg.blank) return; const res = await call("extractPageText", state.fileInfo.path, pg.origIndex); if (res?.ok) await copyTextWithFeedback(res.text); } },
          { separator: true },
          { label: "Add text here", icon: "type", action: () => { snapshot(); const o = { uid: `obj_${Date.now()}`, pageUid: pg.uid, kind: "text", bbox: [xPt, Math.max(4, yPt - 7), xPt + 160, yPt + 14], text: "Type your text", size: state.subStyle.size, color: state.subStyle.color, bold: state.subStyle.bold, italic: state.subStyle.italic, fontId: state.subStyle.fontId, fontDisplayName: state.subStyle.fontDisplayName, systemFamily: state.subStyle.systemFamily, cssFamily: state.subStyle.cssFamily, align: "left" }; state.objects.push(o); openInlineNewTextEditor(overlay, pg, pdata, o, true); } },
          { label: "Add sticky note", icon: "note", action: () => { const txt = window.prompt("Note:", ""); if (txt !== null) { snapshot(); state.objects.push({ uid: `note_${Date.now()}`, pageUid: pg.uid, kind: "annotation", annotType: "note", bbox: [xPt, yPt, xPt + 24, yPt + 24], text: txt }); refreshHydratedPages(); if (state.leftTab === "comments") renderLeftRail(); } } },
          { separator: true },
          { label: "Insert blank page below", icon: "blankPage", action: () => insertBlankPageAt(state.pages.indexOf(pg)) },
          { label: "Rotate page 90°", icon: "rotateRight", action: () => { pg.rotation = (pg.rotation + 90) % 360; pg.hydrated = false; markDirty(); renderLeftRail(); buildCanvasSlots(); } },
          { separator: true },
          { label: "Fit width", icon: "fitWidth", action: () => container.querySelector("#sbFitWidth").click() },
          { label: "Fit page", icon: "fitPage", action: () => container.querySelector("#sbFitPage").click() },
          { label: "Print…", icon: "print", shortcut: "Ctrl+P", action: doPrint },
        ], e.clientX, e.clientY);
      };

      overlay.onmousedown = (e) => {
        if (e.button !== 0 || eyedropperActive || e === lastOutsideCommitEvent) return;
        const isBg = e.target === overlay || e.target.classList.contains("editor-text-layer");
        if (!isBg) return;
        if (activeFloatCleanup) { clearFloatingUI(true); return; }
        state.selectedUid = null;
        renderInspector();

        const rect = overlay.getBoundingClientRect();
        const xPt = (e.clientX - rect.left) / state.zoom, yPt = (e.clientY - rect.top) / state.zoom;
        const toolName = state.activeTool;

        if (toolName === "select") {
          if (e.altKey && state.fileInfo.path && !pg.blank) {
            e.preventDefault();
            const marquee = document.createElement("div");
            marquee.className = "copy-region-marquee";
            overlay.appendChild(marquee);
            const onMove = (ev) => {
              const cx = Math.max(0, (ev.clientX - rect.left) / state.zoom);
              const cy = Math.max(0, (ev.clientY - rect.top) / state.zoom);
              const x0 = Math.min(xPt, cx), y0 = Math.min(yPt, cy);
              const x1 = Math.max(xPt, cx), y1 = Math.max(yPt, cy);
              marquee.style.left = `${x0 * state.zoom}px`;
              marquee.style.top = `${y0 * state.zoom}px`;
              marquee.style.width = `${Math.max(2, (x1 - x0) * state.zoom)}px`;
              marquee.style.height = `${Math.max(2, (y1 - y0) * state.zoom)}px`;
            };
            const onUp = async (ev) => {
              window.removeEventListener("mousemove", onMove);
              window.removeEventListener("mouseup", onUp);
              marquee.remove();
              const cx = Math.max(0, (ev.clientX - rect.left) / state.zoom);
              const cy = Math.max(0, (ev.clientY - rect.top) / state.zoom);
              const x0 = Math.min(xPt, cx), y0 = Math.min(yPt, cy);
              const x1 = Math.max(xPt, cx), y1 = Math.max(yPt, cy);
              if (x1 - x0 < 4 || y1 - y0 < 4) return;
              const res = await call("extractSelectedText", state.fileInfo.path, pg.origIndex, JSON.stringify([[x0, y0, x1, y1]]), pg.rotation || 0);
              if (res && res.ok) await copyTextWithFeedback(res.text);
            };
            window.addEventListener("mousemove", onMove);
            window.addEventListener("mouseup", onUp);
            return;
          }
          const sel = window.getSelection();
          if (sel) sel.removeAllRanges();
          return;
        }

        if (toolName === "text") {
          snapshot();
          const newObj = {
            uid: `obj_${Date.now()}`, pageUid: pg.uid, kind: "text",
            bbox: [xPt, Math.max(4, yPt - state.subStyle.size * 0.5), xPt + 160, yPt + state.subStyle.size],
            text: "Type your text", size: state.subStyle.size, color: state.subStyle.color,
            bold: state.subStyle.bold, italic: state.subStyle.italic, fontId: state.subStyle.fontId,
            fontDisplayName: state.subStyle.fontDisplayName, systemFamily: state.subStyle.systemFamily,
            cssFamily: state.subStyle.cssFamily, align: state.subStyle.align,
          };
          state.objects.push(newObj);
          openInlineNewTextEditor(overlay, pg, pdata, newObj, true);
          return;
        }
        if (toolName.startsWith("sym_")) {
          const map = { sym_check: "✓", sym_cross: "✕", sym_dot: "•" };
          snapshot();
          state.objects.push({ uid: `obj_${Date.now()}`, pageUid: pg.uid, kind: "symbol", bbox: [xPt - 8, yPt - 10, xPt + 16, yPt + 14], text: map[toolName] || "✓", size: 16, color: state.subStyle.color, bold: true, fontId: "Segoe UI", systemFamily: "Segoe UI" });
          refreshHydratedPages(); return;
        }
        if (toolName === "sign" && state.activeSignatureDataUrl) {
          snapshot();
          const uid = `sig_${Date.now()}`;
          state.objects.push({ uid, pageUid: pg.uid, kind: "signature", bbox: [xPt, yPt, xPt + 150, yPt + 58], dataUrl: state.activeSignatureDataUrl, keepAspect: true });
          state.selectedUid = uid; setActiveTool("select"); renderInspector(); return;
        }
        if (toolName === "stamp") {
          snapshot();
          state.objects.push({ uid: `st_${Date.now()}`, pageUid: pg.uid, kind: "stamp", bbox: [xPt, yPt, xPt + 145, yPt + 48], dataUrl: makeStampDataUrl(state.activeStampText), keepAspect: true });
          setActiveTool("text"); return;
        }
        if (toolName === "annot_note") {
          const txt = window.prompt("Sticky note text:", "Review comment");
          if (txt !== null) { snapshot(); state.objects.push({ uid: `note_${Date.now()}`, pageUid: pg.uid, kind: "annotation", annotType: "note", bbox: [xPt, yPt, xPt + 24, yPt + 24], text: txt }); refreshHydratedPages(); if (state.leftTab === "comments") renderLeftRail(); }
          return;
        }

        const points = [[xPt, yPt]];
        const preview = document.createElement("div");
        preview.style.cssText = "position:absolute;border:1px dashed var(--accent);background:var(--accent-soft);";
        overlay.appendChild(preview);

        const onMove = (ev) => {
          const cx = Math.max(0, (ev.clientX - rect.left) / state.zoom), cy = Math.max(0, (ev.clientY - rect.top) / state.zoom);
          points.push([cx, cy]);
          const x0 = Math.min(xPt, cx), y0 = Math.min(yPt, cy), x1 = Math.max(xPt, cx), y1 = Math.max(yPt, cy);
          preview.style.left = `${x0 * state.zoom}px`; preview.style.top = `${y0 * state.zoom}px`;
          preview.style.width = `${Math.max(4, (x1 - x0) * state.zoom)}px`; preview.style.height = `${Math.max(4, (y1 - y0) * state.zoom)}px`;
        };
        const onUp = (ev) => {
          window.removeEventListener("mousemove", onMove); window.removeEventListener("mouseup", onUp); preview.remove();
          const cx = Math.max(0, (ev.clientX - rect.left) / state.zoom), cy = Math.max(0, (ev.clientY - rect.top) / state.zoom);
          const x0 = Math.min(xPt, cx), y0 = Math.min(yPt, cy), x1 = Math.max(x0 + 18, Math.max(xPt, cx)), y1 = Math.max(y0 + 16, Math.max(yPt, cy));

          if (toolName === "whiteout") { snapshot(); state.whiteouts.push({ uid: `wo_${Date.now()}`, pageUid: pg.uid, bbox: [x0, y0, x1, y1], trueRedact: state.subStyle.trueRedact }); }
          else if (toolName === "link") { openLinkDialog(pg, [x0, y0, x1, y1]); return; }
          else if (toolName.startsWith("shape_")) { snapshot(); state.objects.push({ uid: `sh_${Date.now()}`, pageUid: pg.uid, kind: "shape", shapeType: toolName.replace("shape_", ""), bbox: [x0, y0, x1, y1], points: [[xPt, yPt], [cx, cy]], strokeColor: state.subStyle.strokeColor, fillColor: state.subStyle.fillColor, strokeWidth: state.subStyle.strokeWidth, opacity: state.subStyle.opacity }); }
          else if (toolName === "annot_ink" || toolName === "annot_freehand_highlight") {
            if (points.length >= 2) {
              const xs = points.map((p) => p[0]), ys = points.map((p) => p[1]);
              snapshot();
              state.objects.push({ uid: `ink_${Date.now()}`, pageUid: pg.uid, kind: "annotation", annotType: toolName === "annot_ink" ? "ink" : "freehand_highlight", bbox: [Math.min(...xs), Math.min(...ys), Math.max(...xs) + 4, Math.max(...ys) + 4], points, color: state.subStyle.annotColor, strokeWidth: toolName === "annot_ink" ? 2.5 : 12, opacity: toolName === "annot_ink" ? 1.0 : 0.35 });
            }
          } else if (toolName.startsWith("annot_")) { snapshot(); state.objects.push({ uid: `an_${Date.now()}`, pageUid: pg.uid, kind: "annotation", annotType: toolName.replace("annot_", ""), bbox: [x0, y0, x1, y1], color: state.subStyle.annotColor }); }
          else if (toolName.startsWith("form_")) {
            const ftype = toolName.replace("form_", "");
            const defW = ftype === "checkbox" || ftype === "radio" ? 18 : 150;
            const defH = ftype === "multiline" ? 56 : ftype === "checkbox" || ftype === "radio" ? 18 : 22;
            const box = Math.abs(cx - xPt) < 10 ? [xPt, yPt, xPt + defW, yPt + defH] : [x0, y0, x1, y1];
            snapshot();
            const uid = `nf_${Date.now()}`;
            state.newFields.push({ uid, pageUid: pg.uid, type: ftype, name: `${ftype}_${state.newFields.length + 1}`, bbox: box, value: ftype === "checkbox" ? false : "", options: ["Option 1", "Option 2", "Option 3"], fontSize: 11 });
            state.selectedUid = uid;
          }
          refreshHydratedPages(); renderInspector();
          if (state.leftTab === "comments") renderLeftRail();
        };
        window.addEventListener("mousemove", onMove); window.addEventListener("mouseup", onUp);
      };
    }

    function openLinkDialog(pg, bbox) {
      showModal(`
        <h3 style="margin:0 0 12px;font-size:16px;font-weight:600;">Add link</h3>
        <div class="field-group" style="margin-bottom:12px;"><label class="field-label">Web URL</label><input type="text" id="lnkUri" class="field-input" placeholder="https://example.com" /></div>
        <div class="field-group" style="margin-bottom:16px;"><label class="field-label">Or jump to page</label><input type="number" id="lnkPage" class="field-input" min="1" max="${state.pages.length}" value="1" /></div>
        <div style="display:flex;justify-content:flex-end;gap:8px;"><button class="btn-secondary" id="lnkCancel">Cancel</button><button class="btn-primary" id="lnkSave">Insert link</button></div>
      `, (card, close) => {
        card.querySelector("#lnkCancel").onclick = close;
        card.querySelector("#lnkSave").onclick = () => {
          snapshot();
          const uri = card.querySelector("#lnkUri").value.trim(), tp = Number(card.querySelector("#lnkPage").value) || 1;
          state.objects.push({ uid: `lnk_${Date.now()}`, pageUid: pg.uid, kind: "link", bbox, uri: uri || null, targetPage: uri ? null : tp });
          close(); refreshHydratedPages();
        };
      });
    }

    function makeStampDataUrl(label) {
      const c = document.createElement("canvas"); c.width = 340; c.height = 110;
      const ctx = c.getContext("2d");
      const ink = getComputedStyle(document.documentElement).getPropertyValue("--stamp-ink").trim() || "crimson";
      ctx.strokeStyle = ink; ctx.lineWidth = 6; ctx.strokeRect(8, 8, 324, 94);
      ctx.fillStyle = ink; ctx.font = "600 32px 'Segoe UI', sans-serif"; ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillText(label.toUpperCase(), 170, 56);
      return c.toDataURL("image/png");
    }

    async function openSignatureModal() {
      const saved = await call("getBootstrapData"), sigs = saved.signatures || [];
      showModal(`
        <h3 style="margin:0 0 12px;font-size:16px;font-weight:600;">Signature</h3>
        <div class="radio-pills" style="margin-bottom:12px;">
          <button class="pill-toggle active" id="sigTabDraw">Draw</button>
          <button class="pill-toggle" id="sigTabType">Type</button>
          <button class="pill-toggle" id="sigTabUpload">Upload</button>
        </div>
        <div id="sigBody"></div>
        ${sigs.length ? `<div style="margin-top:12px;"><div class="field-label" style="margin-bottom:4px;">Saved signatures</div><div style="display:flex;flex-wrap:wrap;gap:8px;">${sigs.map((s) => `<button class="btn-secondary" data-picksig="${escHtml(s.dataUrl)}" style="padding:4px 8px;height:40px;"><img src="${s.dataUrl}" alt="Saved signature" style="height:28px;background:var(--paper-bg);border-radius:2px;" /></button>`).join("")}</div></div>` : ""}
      `, (card, close) => {
        const body = card.querySelector("#sigBody");
        const inkDefault = getComputedStyle(document.documentElement).getPropertyValue("--paper-ink").trim() || "black";
        card.querySelectorAll("[data-picksig]").forEach((b) => { b.onclick = () => { state.activeSignatureDataUrl = b.dataset.picksig; setActiveTool("sign"); close(); toast("Click on the document to place your signature."); }; });
        const setTab = (id) => ["sigTabDraw", "sigTabType", "sigTabUpload"].forEach((t) => card.querySelector(`#${t}`).classList.toggle("active", t === id));
        function showDraw() {
          setTab("sigTabDraw");
          body.innerHTML = `<canvas class="sig-pad-canvas" id="sigCanvas" width="500" height="168"></canvas><div style="display:flex;justify-content:space-between;align-items:center;margin-top:12px;"><div style="display:flex;gap:8px;align-items:center;"><input type="color" id="sigInkCol" value="${inkDefault}" aria-label="Ink color" /><button class="btn-secondary" id="sigClear">Clear</button></div><button class="btn-primary" id="sigUseDraw">Use signature</button></div>`;
          const canvas = body.querySelector("#sigCanvas"), ctx = canvas.getContext("2d"); let drawing = false;
          canvas.onpointerdown = (e) => { drawing = true; const r = canvas.getBoundingClientRect(); ctx.beginPath(); ctx.strokeStyle = body.querySelector("#sigInkCol").value; ctx.lineWidth = 3; ctx.lineCap = "round"; ctx.moveTo((e.clientX - r.left) * (500 / r.width), (e.clientY - r.top) * (168 / r.height)); };
          canvas.onpointermove = (e) => { if (!drawing) return; const r = canvas.getBoundingClientRect(); ctx.lineTo((e.clientX - r.left) * (500 / r.width), (e.clientY - r.top) * (168 / r.height)); ctx.stroke(); };
          canvas.onpointerup = () => { drawing = false; };
          body.querySelector("#sigClear").onclick = () => ctx.clearRect(0, 0, 500, 168);
          body.querySelector("#sigUseDraw").onclick = async () => { const url = canvas.toDataURL("image/png"); await call("saveSignature", JSON.stringify({ name: "Drawn Signature", dataUrl: url })); state.activeSignatureDataUrl = url; setActiveTool("sign"); close(); };
        }
        function showType() {
          setTab("sigTabType");
          body.innerHTML = `<input type="text" id="sigTypeInput" class="field-input" value="Alex Mercer" style="margin-bottom:8px;" /><div id="sigTypePreview" style="padding:16px;background:var(--paper-bg);color:var(--paper-ink);border:1px solid var(--border-subtle);border-radius:4px;text-align:center;font-family:'Brush Script MT','Segoe Script',cursive;font-size:34px;">Alex Mercer</div><div style="display:flex;justify-content:flex-end;margin-top:12px;"><button class="btn-primary" id="sigUseType">Use signature</button></div>`;
          const inp = body.querySelector("#sigTypeInput"), prev = body.querySelector("#sigTypePreview");
          inp.oninput = () => { prev.textContent = inp.value || "Signature"; };
          body.querySelector("#sigUseType").onclick = async () => {
            const c = document.createElement("canvas"); c.width = 480; c.height = 140;
            const ctx = c.getContext("2d"); ctx.fillStyle = inkDefault; ctx.font = "italic 54px 'Brush Script MT','Segoe Script',cursive"; ctx.textAlign = "center"; ctx.textBaseline = "middle";
            ctx.fillText(inp.value || "Signature", 240, 72);
            const url = c.toDataURL("image/png"); await call("saveSignature", JSON.stringify({ name: inp.value, dataUrl: url }));
            state.activeSignatureDataUrl = url; setActiveTool("sign"); close();
          };
        }
        showDraw();
        card.querySelector("#sigTabDraw").onclick = showDraw;
        card.querySelector("#sigTabType").onclick = showType;
        card.querySelector("#sigTabUpload").onclick = async () => {
          const picked = await call("pickFiles", "images", false);
          if (!picked.length) return;
          const res = await call("readImageAsDataUrl", picked[0]);
          if (!res || !res.ok || !res.dataUrl) {
            return toast(res?.error || "Could not load signature image.", "error");
          }
          state.activeSignatureDataUrl = res.dataUrl;
          setActiveTool("sign");
          close();
        };
      });
    }

    function openFindReplaceModal() {
      showModal(`
        <h3 style="margin:0 0 12px;font-size:16px;font-weight:600;">Find &amp; replace</h3>
        <div class="field-group" style="margin-bottom:8px;"><label class="field-label">Find text</label><input type="text" id="frFind" class="field-input" /></div>
        <div class="field-group" style="margin-bottom:8px;"><label class="field-label">Replace with</label><input type="text" id="frRepl" class="field-input" /></div>
        <div id="frStatus" style="font-size:12px;color:var(--text-secondary);margin-bottom:12px;"></div>
        <div style="display:flex;justify-content:space-between;"><button class="btn-secondary" id="frSearchBtn">Count matches</button><button class="btn-primary" id="frQueueBtn">Queue replace all</button></div>
      `, (card, close) => {
        card.querySelector("#frSearchBtn").onclick = async () => {
          const res = await call("findReplacePreview", state.fileInfo.path, card.querySelector("#frFind").value, false, false);
          card.querySelector("#frStatus").textContent = `Found ${res.total || 0} occurrence(s) across ${(res.matches || []).length} page(s).`;
        };
        card.querySelector("#frQueueBtn").onclick = () => {
          const f = card.querySelector("#frFind").value, r = card.querySelector("#frRepl").value;
          if (!f) return;
          markDirty(); state.findReplace.push({ find: f, replace: r });
          toast(`Queued replace "${f}" → "${r}" on save.`, "success"); close();
        };
      });
    }

    /* ---------------- Contextual Right Panel (Appears ONLY for selected object) ---------------- */
    function renderInspector() {
      const selObj = state.objects.find((o) => o.uid === state.selectedUid)
        || state.newFields.find((f) => f.uid === state.selectedUid)
        || state.whiteouts.find((w) => w.uid === state.selectedUid);

      if (!selObj) {
        inspectorEl.classList.add("collapsed");
        inspectorEl.innerHTML = "";
        return;
      }
      inspectorEl.classList.remove("collapsed");
      const [x0, y0, x1, y1] = selObj.bbox;
      const isField = Boolean(selObj.type), isShape = selObj.kind === "shape";
      inspectorEl.innerHTML = `
        <div class="insp-section">
          <div class="insp-title">Selected properties</div>
          <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;">
            <label class="field-label">X (pt)<input type="number" id="inspX" class="field-input tabular" style="min-height:28px;height:28px;font-size:12px;" value="${Math.round(x0)}" /></label>
            <label class="field-label">Y (pt)<input type="number" id="inspY" class="field-input tabular" style="min-height:28px;height:28px;font-size:12px;" value="${Math.round(y0)}" /></label>
            <label class="field-label">W (pt)<input type="number" id="inspW" class="field-input tabular" style="min-height:28px;height:28px;font-size:12px;" value="${Math.round(x1 - x0)}" /></label>
            <label class="field-label">H (pt)<input type="number" id="inspH" class="field-input tabular" style="min-height:28px;height:28px;font-size:12px;" value="${Math.round(y1 - y0)}" /></label>
          </div>
        </div>
        ${isShape ? `
          <div class="insp-section">
            <div class="insp-title">Appearance</div>
            <div class="field-group"><label class="field-label">Stroke color</label><input type="color" id="insStroke" value="${selObj.strokeColor || state.subStyle.strokeColor}" /></div>
            <div class="field-group"><label class="field-label">Stroke width (pt)</label><input type="number" id="insSw" class="field-input" value="${selObj.strokeWidth || 2}" min="1" max="20" /></div>
          </div>
        ` : ""}
        ${isField ? `<div class="insp-section"><div class="insp-title">Form field</div><div class="field-group"><label class="field-label">Name</label><input type="text" id="insFName" class="field-input" value="${escHtml(selObj.name)}" /></div></div>` : ""}
        ${selObj.trueRedact !== undefined ? `<div class="insp-section"><label class="checkbox-row" style="font-size:12px;"><input type="checkbox" id="insRedact" ${selObj.trueRedact ? "checked" : ""} /> Permanent redaction</label></div>` : ""}
        <button class="btn-secondary btn-danger" id="insDeleteBtn" style="margin-top:auto;">${iconSvg("trash", 14, "currentColor")} Remove</button>
      `;

      const applyGeom = () => {
        const nx = Number(inspectorEl.querySelector("#inspX").value) || 0, ny = Number(inspectorEl.querySelector("#inspY").value) || 0;
        const nw = Math.max(8, Number(inspectorEl.querySelector("#inspW").value) || 12), nh = Math.max(8, Number(inspectorEl.querySelector("#inspH").value) || 12);
        selObj.bbox = [nx, ny, nx + nw, ny + nh]; markDirty(); refreshHydratedPages();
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
      refreshHydratedPages(); renderInspector();
      if (state.leftTab === "comments") renderLeftRail();
    }

    /* ---------------- Zoom & Fit Controls (Focal-Point Anchored) ---------------- */
    function setZoom(nextZoom, immediateRender = false, anchorClient = null, preserveTop = false) {
      const prevZoom = state.zoom || 1;
      const clamped = Math.max(0.25, Math.min(4.0, +nextZoom.toFixed(2)));
      const ratio = clamped / prevZoom;
      const rect = scrollEl.getBoundingClientRect();
      const shouldAnchor = Boolean(anchorClient) || (!preserveTop && scrollEl.scrollTop > 12);
      const focalX = anchorClient ? (anchorClient.x - rect.left) : scrollEl.clientWidth / 2;
      const focalY = anchorClient ? (anchorClient.y - rect.top) : scrollEl.clientHeight / 2;
      const targetContentX = shouldAnchor ? (scrollEl.scrollLeft + focalX) * ratio - focalX : 0;
      const targetContentY = shouldAnchor ? (scrollEl.scrollTop + focalY) * ratio - focalY : 0;

      state.zoom = clamped;
      container.querySelector("#edZoomLbl").textContent = `${Math.round(clamped * 100)}%`;
      container.querySelector("#edZoomSlider").value = Math.max(50, Math.min(240, Math.round(clamped * 100)));
      scrollEl.querySelectorAll(".editor-page-wrapper").forEach((wrap) => {
        const pg = state.pages[Number(wrap.dataset.pidx)]; if (!pg) return;
        wrap.style.width = `${(pg.rotation % 180 === 90 ? pg.height : pg.width) * clamped}px`;
        wrap.style.height = `${(pg.rotation % 180 === 90 ? pg.width : pg.height) * clamped}px`;
      });
      if (shouldAnchor && Math.abs(ratio - 1) > 0.001) {
        scrollEl.scrollLeft = Math.max(0, targetContentX);
        scrollEl.scrollTop = Math.max(0, targetContentY);
      } else if (preserveTop) {
        scrollEl.scrollLeft = 0;
        scrollEl.scrollTop = 0;
      }
      clearTimeout(zoomDebounceTimer);
      if (immediateRender) {
        buildCanvasSlots();
        requestAnimationFrame(() => {
          if (preserveTop) {
            scrollEl.scrollLeft = 0;
            scrollEl.scrollTop = 0;
          } else if (shouldAnchor && Math.abs(ratio - 1) > 0.001) {
            scrollEl.scrollLeft = Math.max(0, targetContentX);
            scrollEl.scrollTop = Math.max(0, targetContentY);
          }
        });
      } else zoomDebounceTimer = setTimeout(() => buildCanvasSlots(), 140);
    }

    function applyFitWidth(capForBoot = false, preserveTop = false) {
      const pg = state.pages[state.activePageIdx];
      if (!pg) return;
      const wPt = pg.rotation % 180 === 90 ? pg.height : pg.width;
      const raw = Math.max(240, scrollEl.clientWidth - 64) / Math.max(1, wPt);
      setZoom(capForBoot ? Math.min(1.32, raw) : raw, true, null, preserveTop);
    }

    function applyFitPage(preserveTop = false) {
      const pg = state.pages[state.activePageIdx];
      if (!pg) return;
      const wPt = pg.rotation % 180 === 90 ? pg.height : pg.width;
      const hPt = pg.rotation % 180 === 90 ? pg.width : pg.height;
      const z = Math.min(
        Math.max(240, scrollEl.clientWidth - 64) / Math.max(1, wPt),
        Math.max(220, scrollEl.clientHeight - 48) / Math.max(1, hPt),
      );
      setZoom(z, true, null, preserveTop);
    }

    /* ---------------- Popover & Toolbar Bindings ---------------- */
    function bindPopover(btnId, popId) {
      const btn = toolbarEl.querySelector(`#${btnId}`), pop = toolbarEl.querySelector(`#${popId}`);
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
    bindPopover("edOrgMenuBtn", "popOrganise");
    bindPopover("edMoreBtn", "popMore");

    toolbarEl.querySelectorAll("[data-pick]").forEach((b) => { b.onclick = () => setActiveTool(b.dataset.pick); });
    toolbarEl.querySelector("#mAutoDetect").onclick = () => { closeToolbarPopovers(); runAutoDetectFields(state.activePageIdx); };
    toolbarEl.querySelectorAll("[data-st]").forEach((b) => { b.onclick = () => { state.activeStampText = b.dataset.st; setActiveTool("stamp"); }; });
    toolbarEl.querySelector("#mCustomStBtn").onclick = () => { state.activeStampText = toolbarEl.querySelector("#mCustomSt").value.trim() || "APPROVED"; setActiveTool("stamp"); };
    toolbarEl.querySelector("#mAnnotCol").oninput = (e) => { state.subStyle.annotColor = e.target.value; syncToolInkEcho(); };
    toolbarEl.querySelector("#mShStroke").oninput = (e) => { state.subStyle.strokeColor = e.target.value; syncToolInkEcho(); };
    syncToolInkEcho();
    toolbarEl.querySelector("#mShFill").onchange = (e) => { state.subStyle.fillColor = e.target.value; };

    toolbarEl.querySelector("#tbRotatePageBtn").onclick = () => { const pg = state.pages[state.activePageIdx]; if (pg) { pg.rotation = (pg.rotation + 90) % 360; pg.hydrated = false; markDirty(); renderLeftRail(); buildCanvasSlots(); } };
    toolbarEl.querySelector("#orgInsertBlank").onclick = () => { closeToolbarPopovers(); insertBlankPageAt(state.activePageIdx); };
    toolbarEl.querySelector("#orgRotateRight").onclick = () => { closeToolbarPopovers(); toolbarEl.querySelector("#tbRotatePageBtn").click(); };
    toolbarEl.querySelector("#orgDeletePage").onclick = () => {
      closeToolbarPopovers();
      if (state.pages.length <= 1) return toast("A PDF must keep at least one page.", "error");
      markDirty(); state.pages.splice(state.activePageIdx, 1); state.activePageIdx = Math.min(state.activePageIdx, state.pages.length - 1);
      renderLeftRail(); buildCanvasSlots(); updateStatusbarDims();
    };
    toolbarEl.querySelector("#orgOpenFullTool").onclick = () => { closeToolbarPopovers(); if (tabCtx.launchTool) tabCtx.launchTool("organize-pdf", [state.fileInfo]); };

    toolbarEl.querySelector("#edToggleLeftBtn").onclick = () => { state.leftOpen = !state.leftOpen; leftRailEl.classList.toggle("collapsed", !state.leftOpen); };
    toolbarEl.querySelectorAll("[data-edtool]").forEach((b) => { b.onclick = () => setActiveTool(b.dataset.edtool); });
    toolbarEl.querySelector("#edUndoBtn").onclick = undo;
    toolbarEl.querySelector("#edRedoBtn").onclick = redo;
    toolbarEl.querySelector("#edFindReplaceBtn").onclick = openFindReplaceModal;
    toolbarEl.querySelector("#edSignBtn").onclick = openSignatureModal;

    const triggerInsertImage = async () => {
      closeToolbarPopovers();
      const picked = await call("pickFiles", "images", false);
      if (!picked.length) return;
      const res = await call("readImageAsDataUrl", picked[0]);
      if (!res || !res.ok || !res.dataUrl) {
        return toast(res?.error || "Could not load selected image.", "error");
      }
      const img = new Image();
      img.onload = () => {
        const pg = state.pages[state.activePageIdx];
        const ratio = img.height / Math.max(1, img.width);
        snapshot();
        state.objects.push({
          uid: `img_${Date.now()}`,
          pageUid: pg.uid,
          kind: "image",
          bbox: [60, 60, 240, 60 + 180 * ratio],
          dataUrl: res.dataUrl,
          keepAspect: true,
        });
        refreshHydratedPages();
        toast("Image inserted.", "success");
      };
      img.onerror = () => toast("Selected file could not be decoded as an image.", "error");
      img.src = res.dataUrl;
    };
    toolbarEl.querySelector("#edImageBtn").onclick = triggerInsertImage;

    /* Overflow menu bindings */
    toolbarEl.querySelector("#ovSaveAs").onclick = () => { closeToolbarPopovers(); doSaveAs(); };
    toolbarEl.querySelector("#ovPrint").onclick = () => { closeToolbarPopovers(); doPrint(); };
    toolbarEl.querySelector("#ovInsertImage").onclick = triggerInsertImage;
    toolbarEl.querySelector("#ovLink").onclick = () => setActiveTool("link");
    toolbarEl.querySelector("#ovFindReplace").onclick = () => { closeToolbarPopovers(); openFindReplaceModal(); };
    toolbarEl.querySelector("#ovWhiteout").onclick = () => setActiveTool("whiteout");
    toolbarEl.querySelector("#ovOcr").onclick = () => { closeToolbarPopovers(); runInlineOcr(); };
    toolbarEl.querySelector("#ovShowAnnots").onchange = (e) => { state.showAnnotations = e.target.checked; refreshHydratedPages(); };
    toolbarEl.querySelector("#ovFillMode").onchange = (e) => { state.formFillMode = e.target.checked; refreshHydratedPages(); };
    toolbarEl.querySelector("#edFlattenChk").onchange = (e) => { state.flattenOnSave = e.target.checked; };

    /* Statusbar bindings */
    container.querySelector("#sbPrevPage").onclick = () => jumpToPage(state.activePageIdx - 1);
    container.querySelector("#sbNextPage").onclick = () => jumpToPage(state.activePageIdx + 1);
    container.querySelector("#edPageJump").onchange = (e) => jumpToPage((Number(e.target.value) || 1) - 1);
    container.querySelector("#edZoomOut").onclick = () => { state.autoFitMode = null; setZoom(state.zoom - 0.15, true); };
    container.querySelector("#edZoomIn").onclick = () => { state.autoFitMode = null; setZoom(state.zoom + 0.15, true); };
    container.querySelector("#edZoomSlider").oninput = (e) => { state.autoFitMode = null; setZoom(Number(e.target.value) / 100, false); };
    scrollEl.addEventListener("wheel", (e) => {
      if (!(e.ctrlKey || e.metaKey)) return;
      e.preventDefault();
      state.autoFitMode = null;
      const step = e.deltaY < 0 ? 0.12 : -0.12;
      setZoom(state.zoom + step, false, { x: e.clientX, y: e.clientY });
    }, { passive: false });

    container.querySelector("#sbModeScroll").onclick = () => { state.viewMode = "scroll"; container.querySelector("#sbModeScroll").classList.add("active"); container.querySelector("#sbModeSingle").classList.remove("active"); buildCanvasSlots(); };
    container.querySelector("#sbModeSingle").onclick = () => { state.viewMode = "single"; container.querySelector("#sbModeSingle").classList.add("active"); container.querySelector("#sbModeScroll").classList.remove("active"); buildCanvasSlots(); };
    container.querySelector("#sbFitWidth").onclick = () => { state.autoFitMode = "fit-width"; applyFitWidth(false, scrollEl.scrollTop <= 12); };
    container.querySelector("#sbFitPage").onclick = () => { state.autoFitMode = "fit-page"; applyFitPage(scrollEl.scrollTop <= 12); };

    /* Save */
    function handleSaveClick() {
      clearFloatingUI(true);
      const unused = state.objects.filter((o) => o.kind === "text" && o.text === "Type your text");
      if (unused.length) {
        showModal(`
          <h3 style="margin:0 0 8px;font-size:16px;font-weight:600;">Unused text blocks</h3>
          <p style="margin:0 0 16px;color:var(--text-secondary);font-size:14px;">Found ${unused.length} unchanged "Type your text" block(s). Remove before saving?</p>
          <div style="display:flex;justify-content:flex-end;gap:8px;"><button class="btn-secondary" id="keepPh">Keep</button><button class="btn-primary" id="remPh">Remove &amp; save</button></div>
        `, (card, close) => {
          card.querySelector("#keepPh").onclick = () => { close(); submitEdits(); };
          card.querySelector("#remPh").onclick = () => { state.objects = state.objects.filter((o) => !(o.kind === "text" && o.text === "Type your text")); close(); submitEdits(); };
        });
      } else {
        submitEdits();
      }
    }
    toolbarEl.querySelector("#edApplyBtn").onclick = handleSaveClick;

    function submitEdits(customOutputPath = null) {
      const uidToIdx = Object.fromEntries(state.pages.map((p, i) => [p.uid, i]));
      const pagePlan = state.pages.map((p) => ({ origIndex: p.origIndex, blank: p.blank, rotation: p.rotation }));
      const widgetValues = Object.entries(state.widgetValues).map(([k, val]) => {
        const [pUid, ...rest] = k.split("_");
        return { pageIndex: uidToIdx[pUid] ?? 0, name: rest.join("_"), value: val };
      });
      const payload = {
        files: state.fileInfo.path ? [state.fileInfo.path] : [],
        outputPath: customOutputPath || undefined,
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
          flatten: Boolean(state.flattenOnSave),
        },
      };
      const editorSnapshot = {
        objects: state.objects,
        whiteouts: state.whiteouts,
        textEdits: state.textEdits,
        newFields: state.newFields,
        widgetValues: state.widgetValues,
        deletedWidgets: state.deletedWidgets,
        findReplace: state.findReplace,
        addedAttachments: state.addedAttachments,
        deletedAttachments: state.deletedAttachments,
      };
      setSavingState(true);
      cleanupEditor();
      onSubmit(payload, editorSnapshot);
    }

    /* Keyboard Shortcuts (Scoped to active tab only) */
    function onEditorKeydown(e) {
      if (!container.querySelector(".editor-shell") || !isActiveTab()) return;
      const typing = ["INPUT", "TEXTAREA", "SELECT"].includes(document.activeElement?.tagName) || document.activeElement?.isContentEditable;
      const ctrl = e.ctrlKey || e.metaKey;

      if (ctrl && e.shiftKey && e.key.toLowerCase() === "s") { e.preventDefault(); doSaveAs(); return; }
      if (ctrl && e.key.toLowerCase() === "s") { e.preventDefault(); handleSaveClick(); return; }
      if (ctrl && e.key.toLowerCase() === "f") { e.preventDefault(); setLeftTab("search"); setTimeout(() => railContentEl.querySelector("#railSearchInput")?.focus(), 20); return; }
      if (ctrl && (e.key === "=" || e.key === "+")) { e.preventDefault(); state.autoFitMode = null; setZoom(state.zoom + 0.15, true); return; }
      if (ctrl && e.key === "-") { e.preventDefault(); state.autoFitMode = null; setZoom(state.zoom - 0.15, true); return; }
      if (ctrl && e.key === "0") { e.preventDefault(); state.autoFitMode = null; setZoom(1.0, true); return; }
      if (ctrl && e.key.toLowerCase() === "a" && !typing) {
        const activeWrap = scrollEl.querySelector(`[data-page-uid="${state.pages[state.activePageIdx]?.uid}"]`);
        const tLayer = activeWrap?.querySelector(".editor-text-layer");
        if (tLayer) {
          e.preventDefault();
          const r = document.createRange();
          r.selectNodeContents(tLayer);
          const sel = window.getSelection();
          sel.removeAllRanges();
          sel.addRange(r);
          return;
        }
      }
      if (typing) return;

      if (ctrl && e.key.toLowerCase() === "z" && !e.shiftKey) { e.preventDefault(); undo(); return; }
      if (ctrl && (e.key.toLowerCase() === "y" || (e.key.toLowerCase() === "z" && e.shiftKey))) { e.preventDefault(); redo(); return; }
      if (e.key === "Escape") {
        if (state.readingMode) {
          state.readingMode = false;
          container.querySelector(".editor-shell")?.classList.remove("reading-mode");
          container.querySelector("#edReadingModeBtn")?.classList.remove("active");
          return;
        }
        closeToolbarPopovers(); clearFloatingUI(true); state.selectedUid = null; renderInspector(); return;
      }
      if ((e.key === "Delete" || e.key === "Backspace") && state.selectedUid) { e.preventDefault(); deleteSelectedObject(); return; }
      if (["ArrowLeft", "ArrowRight", "ArrowUp", "ArrowDown"].includes(e.key) && state.selectedUid) {
        const selObj = state.objects.find((o) => o.uid === state.selectedUid) || state.newFields.find((f) => f.uid === state.selectedUid) || state.whiteouts.find((w) => w.uid === state.selectedUid);
        if (!selObj) return;
        e.preventDefault();
        const step = e.shiftKey ? 10 : 1;
        const dx = e.key === "ArrowLeft" ? -step : e.key === "ArrowRight" ? step : 0;
        const dy = e.key === "ArrowUp" ? -step : e.key === "ArrowDown" ? step : 0;
        selObj.bbox = [selObj.bbox[0] + dx, selObj.bbox[1] + dy, selObj.bbox[2] + dx, selObj.bbox[3] + dy];
        markDirty(); refreshHydratedPages(); renderInspector();
      }
    }
    window.addEventListener("keydown", onEditorKeydown);

    const focusBtn = container.querySelector("#edReadingModeBtn");
    if (focusBtn) {
      focusBtn.onclick = () => {
        state.readingMode = !state.readingMode;
        container.querySelector(".editor-shell")?.classList.toggle("reading-mode", state.readingMode);
        focusBtn.classList.toggle("active", state.readingMode);
        if (state.readingMode) toast("Reading mode enabled. Press Esc to exit.");
      };
    }

    const onResizeRefit = () => {
      if (!container.querySelector(".editor-shell") || !isActiveTab() || !state.autoFitMode) return;
      clearTimeout(resizeFitTimer);
      resizeFitTimer = setTimeout(() => {
        if (state.autoFitMode === "fit-width") applyFitWidth(true, scrollEl.scrollTop <= 12);
        else if (state.autoFitMode === "fit-page") applyFitPage(scrollEl.scrollTop <= 12);
      }, 120);
    };
    window.addEventListener("resize", onResizeRefit);

    /* Boot */
    if (chromeSettings.defaultLeftPanel === false) {
      state.leftOpen = false;
      leftRailEl.classList.add("collapsed");
    }
    setActiveTool(state.activeTool, true);
    updateStatusbarDims();
    renderLeftRail();
    buildCanvasSlots();
    renderInspector();
    if (restored) markDirty();
    if (chromeSettings.defaultZoom === "fit-width" || !chromeSettings.defaultZoom) {
      requestAnimationFrame(() => applyFitWidth(true, true));
    } else if (chromeSettings.defaultZoom === "fit-page") {
      requestAnimationFrame(() => applyFitPage(true));
    }
  }

  return { renderStudio };
})();
