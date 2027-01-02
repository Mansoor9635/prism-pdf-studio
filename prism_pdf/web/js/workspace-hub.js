/* PrismPDF Studio — Complete Windows Document Hub (v1.4.0)
   Shell Sidebar (collapsible), Action-First Home, All 43 Tools (Grid/List),
   My Files (Search/Filter/Grid/List), Date-Grouped History, 8-Category
   Searchable Settings + Emerald Custom Theme Engine & Command Palette. */

window.PrismHub = (() => {
  const { call, toast, showModal, showContextMenu, fmtBytes, escHtml } = window.PrismClient;
  const { iconSvg } = window.PrismCatalogUI;
  const TE = window.PrismThemeEngine;

  let deps = null;
  let activeNav = "home"; // home | tools | files | history | settings
  let activeSettingsCat = "appearance"; // general | appearance | editor | storage | shortcuts | privacy | accessibility | about
  let settingsSearch = "";
  let toolCat = "all";
  let toolQuery = "";
  let toolSortAZ = false;
  let filesQuery = "";
  let filesSort = "recent"; // recent | name | size
  let filesFilter = "all"; // all | pdf | images | office | pinned
  let histQuery = "";
  let histFilter = "all";
  let cachedFiles = [];
  let thumbUrlCache = new Map();
  let lastShellEl = null;

  const SHORTCUTS_LIST = [
    ["Open document", "Ctrl+O", "Open a PDF from your computer"],
    ["Create new PDF", "Ctrl+N", "Start a blank document"],
    ["Save", "Ctrl+S", "Save edits to the active document"],
    ["Save As", "Ctrl+Shift+S", "Save a copy to a new location"],
    ["Command palette", "Ctrl+K", "Search tools, files, settings and commands"],
    ["Search in document", "Ctrl+F", "Find text inside the open PDF"],
    ["Print", "Ctrl+P", "Open the Windows print dialog"],
    ["Undo / Redo", "Ctrl+Z / Ctrl+Y", "Reverse or reapply editing actions"],
    ["Close tab", "Ctrl+W", "Close the active document tab"],
    ["Switch tabs", "Ctrl+Tab", "Cycle through open documents"],
    ["Zoom in / out", "Ctrl+= / Ctrl+-", "Adjust page zoom level"],
    ["Actual size", "Ctrl+0", "Reset zoom to 100%"],
    ["Cancel / Exit mode", "Esc", "Dismiss dialog, cancel tool, or exit reading mode"],
    ["Delete selection", "Delete", "Remove the selected object or annotation"],
    ["Nudge selection", "Arrow / Shift+Arrow", "Move selected item by 1 pt or 10 pt"],
  ];

  function middleTruncate(name, maxLen = 46) {
    const s = String(name || "");
    if (s.length <= maxLen) return s;
    const dot = s.lastIndexOf(".");
    const ext = dot > 0 && s.length - dot <= 8 ? s.slice(dot) : "";
    const keepEnd = Math.max(8, ext.length + 6);
    const keepStart = Math.max(10, maxLen - keepEnd - 1);
    return `${s.slice(0, keepStart)}…${s.slice(s.length - keepEnd)}`;
  }

  function parentFolder(fullPath) {
    if (!fullPath) return "";
    const parts = String(fullPath).split(/[\\/]/).filter(Boolean);
    if (parts.length < 2) return "";
    return parts.slice(Math.max(0, parts.length - 3), parts.length - 1).join("\\");
  }

  function formatRelativeDate(tsSeconds) {
    if (!tsSeconds || tsSeconds <= 0) return "";
    const diffSec = Math.max(0, Math.floor(Date.now() / 1000 - tsSeconds));
    if (diffSec < 60) return "Just now";
    const mins = Math.floor(diffSec / 60);
    if (mins < 60) return `${mins}m ago`;
    const hours = Math.floor(mins / 60);
    if (hours < 24) return `${hours}h ago`;
    const days = Math.floor(hours / 24);
    if (days === 1) return "Yesterday";
    if (days < 7) return `${days}d ago`;
    try {
      return new Date(tsSeconds * 1000).toLocaleDateString(undefined, { month: "short", day: "numeric" });
    } catch (_) {
      return "";
    }
  }

  function dateGroupLabel(tsSeconds) {
    if (!tsSeconds) return "Older";
    const d = new Date(tsSeconds * 1000);
    const now = new Date();
    const startToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
    const startYest = startToday - 86400 * 1000;
    const startWeek = startToday - 6 * 86400 * 1000;
    const t = d.getTime();
    if (t >= startToday) return "Today";
    if (t >= startYest) return "Yesterday";
    if (t >= startWeek) return "Earlier this week";
    return "Older";
  }

  function formatMetaLine(doc) {
    const parts = [];
    if (doc.pageCount && doc.pageCount > 0) parts.push(`${doc.pageCount} ${doc.pageCount === 1 ? "page" : "pages"}`);
    if (doc.sizeBytes && doc.sizeBytes > 0) parts.push(fmtBytes(doc.sizeBytes));
    const rel = formatRelativeDate(doc.lastOpenedAt || doc.timestamp || 0);
    if (rel) parts.push(rel);
    return parts.join(" · ");
  }

  function isPathPinned(path) {
    const norm = String(path || "").toLowerCase();
    return (deps.getSettings().pinnedRecentPaths || []).some((p) => String(p).toLowerCase() === norm);
  }

  function fileKindGroup(doc) {
    const ext = String(doc.kind || (doc.path || "").split(".").pop() || "").toLowerCase();
    if (ext === "pdf") return "pdf";
    if (["png", "jpg", "jpeg", "webp", "bmp", "tif", "tiff", "gif"].includes(ext)) return "images";
    if (["doc", "docx", "rtf", "xls", "xlsx", "csv", "ppt", "pptx", "txt"].includes(ext)) return "office";
    return "other";
  }

  async function hydrateMiniThumbs(root) {
    const imgs = [...root.querySelectorAll("img[data-thumb-path]")];
    for (const img of imgs) {
      const p = img.dataset.thumbPath;
      if (!p || !p.toLowerCase().endsWith(".pdf")) continue;
      if (thumbUrlCache.has(p)) {
        img.src = thumbUrlCache.get(p);
        img.classList.add("loaded");
        continue;
      }
      try {
        const url = await call("getPageUrl", p, 0, 56, 0);
        if (url) {
          thumbUrlCache.set(p, url);
          img.src = url;
          img.onload = () => img.classList.add("loaded");
        }
      } catch (_) {}
    }
  }

  function scoreTools(tools, query) {
    const trimmed = String(query || "").trim().toLowerCase();
    if (!trimmed) return [...tools];
    const tokens = trimmed.split(/\s+/).filter(Boolean);
    const hubCats = deps.getHubCategories();
    const labelById = Object.fromEntries(hubCats.map((c) => [c.id, c.label.toLowerCase()]));

    return tools
      .map((t) => {
        const name = t.name.toLowerCase();
        const qName = (t.quickLabel || "").toLowerCase();
        const sub = t.subtitle.toLowerCase();
        const syns = (t.synonyms || []).map((s) => s.toLowerCase());
        const fmt = (t.formatTag || "").toLowerCase();
        const catLbl = labelById[t.hubCategory] || "";
        const hay = `${name} ${qName} ${t.id} ${sub} ${fmt} ${catLbl} ${syns.join(" ")}`;
        if (!tokens.every((tok) => hay.includes(tok))) return null;
        let score = 25;
        if (name === trimmed || qName === trimmed) score = 100;
        else if (name.startsWith(trimmed) || qName.startsWith(trimmed)) score = 85;
        else if (syns.some((s) => s === trimmed)) score = 80;
        else if (syns.some((s) => s.includes(trimmed))) score = 70;
        else if (name.includes(trimmed)) score = 65;
        else if (sub.includes(trimmed) || fmt.includes(trimmed)) score = 40;
        return { tool: t, score };
      })
      .filter(Boolean)
      .sort((a, b) => b.score - a.score || a.tool.name.localeCompare(b.tool.name))
      .map((x) => x.tool);
  }

  function openDocumentRow(path, forceNewTab = false) {
    if (!path) return;
    call("inspectFiles", JSON.stringify([path])).then((ins) => {
      if (ins && ins.length && !ins[0].error) {
        if (ins[0].kind === "pdf") {
          deps.openFileInfo(ins[0], forceNewTab);
        } else {
          call("openInExplorer", path);
        }
      } else {
        toast("Couldn't open this file. It may have been moved or deleted.", "error", 4500);
      }
    });
  }

  function showRenameDialog(doc, onDone) {
    const stem = (doc.name || "document.pdf").replace(/\.[^.]+$/, "");
    showModal(`
      <h3 class="dlg-title">Rename document</h3>
      <p class="dlg-sub">Changes the filename on disk and updates your recent list and activity history.</p>
      <div class="field-group" style="margin:12px 0 4px;">
        <label class="field-label" for="renNameInp">New name</label>
        <input id="renNameInp" class="field-input" type="text" value="${escHtml(stem)}" />
        <div id="renErr" class="field-error hidden"></div>
      </div>
      <div class="dlg-actions">
        <button class="btn-secondary" id="renCancel">Cancel</button>
        <button class="btn-primary" id="renApply">Rename file</button>
      </div>
    `, (card, close) => {
      const inp = card.querySelector("#renNameInp");
      const errEl = card.querySelector("#renErr");
      setTimeout(() => { inp.focus(); inp.select(); }, 20);
      const submit = async () => {
        const val = inp.value.trim();
        if (!val) {
          errEl.textContent = "Enter a valid filename.";
          errEl.classList.remove("hidden");
          return;
        }
        const res = await call("renameDocumentFile", doc.path, val);
        if (res && res.ok) {
          thumbUrlCache.delete(doc.path);
          if (res.recents) deps.setRecents(res.recents);
          if (res.history) deps.setHistory(res.history);
          deps.onDocumentRenamed(doc.path, res.path, res.name);
          toast(`Renamed to ${res.name}`, "success");
          close();
          if (onDone) onDone();
        } else {
          errEl.textContent = res?.error || "Could not rename this file. Check permissions and try again.";
          errEl.classList.remove("hidden");
        }
      };
      card.querySelector("#renCancel").onclick = close;
      card.querySelector("#renApply").onclick = submit;
      inp.onkeydown = (e) => { if (e.key === "Enter") { e.preventDefault(); submit(); } };
    });
  }

  function showDetailsDialog(doc) {
    const metaRows = [
      ["Name", doc.name || "Unknown"],
      ["Location", doc.path || "—"],
      ["Type", (doc.kind || "pdf").toUpperCase()],
      ...(doc.pageCount > 0 ? [["Pages", String(doc.pageCount)]] : []),
      ...(doc.sizeBytes > 0 ? [["Size", fmtBytes(doc.sizeBytes)]] : []),
      ...(doc.lastAction ? [["Last action", doc.lastAction]] : []),
      ...(doc.lastOpenedAt ? [["Last opened", new Date(doc.lastOpenedAt * 1000).toLocaleString()]] : []),
    ];
    showModal(`
      <h3 class="dlg-title">Document details</h3>
      <div class="details-list">
        ${metaRows.map(([k, v]) => `
          <div class="details-row">
            <span class="details-key">${escHtml(k)}</span>
            <span class="details-val" title="${escHtml(v)}">${escHtml(v)}</span>
          </div>
        `).join("")}
      </div>
      <div class="dlg-actions">
        <button class="btn-secondary" id="detShowFolder">${iconSvg("folder", 14, "currentColor")} Reveal in File Explorer</button>
        <button class="btn-primary" id="detClose">Close</button>
      </div>
    `, (card, close) => {
      card.querySelector("#detShowFolder").onclick = () => call("openInExplorer", doc.path);
      card.querySelector("#detClose").onclick = close;
    });
  }

  function openDocOverflowMenu(doc, anchorEvent, opts = {}) {
    anchorEvent.stopPropagation();
    const rect = anchorEvent.currentTarget.getBoundingClientRect();
    const pinned = isPathPinned(doc.path);
    const items = [
      { label: "Open", icon: "folder", action: () => openDocumentRow(doc.path, false) },
      { label: "Open in new tab", icon: "docTab", action: () => openDocumentRow(doc.path, true) },
      {
        label: pinned ? "Unpin" : "Pin to top",
        icon: pinned ? "pinFilled" : "pin",
        action: async () => {
          const updated = await call("togglePinRecent", doc.path);
          deps.updateSettingsLocal({ pinnedRecentPaths: updated });
          toast(pinned ? "Unpinned document." : "Pinned document.");
          if (opts.onChange) opts.onChange();
        },
      },
      { separator: true },
      { label: "Rename…", icon: "rename", action: () => showRenameDialog(doc, opts.onChange) },
      { label: "Reveal in File Explorer", icon: "external", action: () => call("openInExplorer", doc.path) },
      { label: "Details…", icon: "info", action: () => showDetailsDialog(doc) },
    ];
    if (opts.allowRemoveRecent !== false) {
      items.push({ separator: true });
      items.push({
        label: "Remove from recent list",
        icon: "trash",
        danger: true,
        action: async () => {
          const updated = await call("removeRecent", doc.path);
          deps.setRecents(updated);
          toast("Removed from recent list. The file on disk was not deleted.");
          if (opts.onChange) opts.onChange();
        },
      });
    }
    showContextMenu(items, rect.right - 220, rect.bottom + 4);
  }

  function buildDocRowHtml(doc, idx, opts = {}) {
    const isPdf = (doc.path || "").toLowerCase().endsWith(".pdf");
    const meta = formatMetaLine(doc);
    const folder = opts.hideFolder ? "" : parentFolder(doc.path);
    const pinned = isPathPinned(doc.path);
    return `
      <div class="doc-list-row" data-doc-idx="${idx}" tabindex="0" role="button" aria-label="Open ${escHtml(doc.name)}" title="${escHtml(doc.path || doc.name)}">
        <div class="doc-mini-thumb">
          ${isPdf ? `<img data-thumb-path="${escHtml(doc.path)}" alt="" />` : ""}
          <span class="doc-mini-fallback">${iconSvg(fileKindGroup(doc) === "images" ? "image" : "file", 17, "var(--text-secondary)")}</span>
        </div>
        <div class="doc-list-body">
          <div class="doc-list-name-row">
            <span class="doc-list-name">${escHtml(middleTruncate(doc.name, 48))}</span>
            ${pinned ? `<span class="doc-pin-mark" title="Pinned">${iconSvg("pinFilled", 12, "var(--accent)")}</span>` : ""}
          </div>
          <div class="doc-list-meta tabular">
            ${folder ? `<span class="doc-meta-folder">${escHtml(folder)}</span><span class="doc-meta-sep">•</span>` : ""}
            <span>${escHtml(meta || (doc.source || ""))}</span>
          </div>
        </div>
        ${opts.badge ? `<span class="doc-action-badge">${escHtml(opts.badge)}</span>` : ""}
        <button type="button" class="doc-more-btn" data-more-idx="${idx}" title="More actions" aria-label="More actions for ${escHtml(doc.name)}">
          ${iconSvg("more", 16, "currentColor")}
        </button>
      </div>
    `;
  }

  function wireDocRows(container, docs, opts = {}) {
    container.querySelectorAll(".doc-list-row, .file-grid-card").forEach((row) => {
      const doc = docs[Number(row.dataset.docIdx)];
      if (!doc) return;
      row.onclick = (e) => {
        if (e.target.closest(".doc-more-btn")) return;
        openDocumentRow(doc.path, false);
      };
      row.onkeydown = (e) => {
        if (e.key === "Enter" || e.key === " ") {
          e.preventDefault();
          openDocumentRow(doc.path, false);
        }
      };
      row.oncontextmenu = (e) => {
        e.preventDefault();
        openDocOverflowMenu(doc, { currentTarget: row, stopPropagation: () => {} }, opts);
      };
    });
    container.querySelectorAll(".doc-more-btn").forEach((btn) => {
      const doc = docs[Number(btn.dataset.moreIdx)];
      if (!doc) return;
      btn.onclick = (e) => openDocOverflowMenu(doc, e, opts);
    });
    hydrateMiniThumbs(container);
  }

  /* ======================================================================
     Hub Shell (Collapsible Sidebar + Single Predictable Navigation)
     ====================================================================== */
  function isEffectivelyCollapsed() {
    if (window.innerWidth <= 940) return true;
    return Boolean(deps.getSettings().sidebarCollapsed);
  }

  function renderHub(el, forceNav, forceSettingsCat) {
    lastShellEl = el;
    if (forceNav) activeNav = forceNav;
    if (forceSettingsCat) activeSettingsCat = forceSettingsCat;
    const settings = deps.getSettings();
    const collapsed = isEffectivelyCollapsed();

    const primaryNav = [
      { id: "home", label: "Home", icon: "home" },
      { id: "tools", label: "All tools", icon: "grid" },
      { id: "files", label: "My files", icon: "folder" },
      { id: "history", label: "History", icon: "history" },
    ];

    el.innerHTML = `
      <div class="hub-layout ${collapsed ? "rail-collapsed" : ""}">
        <aside class="hub-rail" aria-label="Primary navigation">
          <div class="hub-rail-top">
            <div class="hub-brand" title="PrismPDF Studio">
              <div class="hub-brand-mark">
                <svg viewBox="0 0 20 20" width="16" height="16" fill="none" aria-hidden="true">
                  <path d="M5.5 3.5H11.5L14.5 6.5V16.5H5.5V3.5Z" fill="currentColor"/>
                  <path d="M11.5 3.5V6.5H14.5" fill="rgba(0,0,0,0.22)"/>
                </svg>
              </div>
              <div class="hub-brand-copy">
                <div class="hub-brand-name">PrismPDF Studio</div>
                <div class="hub-brand-tag">Offline PDF workspace</div>
              </div>
            </div>
            <button type="button" class="hub-collapse-btn" id="hubRailToggle" title="${collapsed ? "Expand sidebar" : "Collapse sidebar"}" aria-label="${collapsed ? "Expand navigation sidebar" : "Collapse navigation sidebar"}">
              ${iconSvg("sidebarToggle", 16, "currentColor")}
            </button>
          </div>

          <nav class="hub-nav-list" role="tablist" aria-label="Workspace sections">
            ${primaryNav.map((it) => `
              <button type="button" class="hub-nav-item ${activeNav === it.id ? "active" : ""}" data-nav="${it.id}" role="tab" aria-selected="${activeNav === it.id ? "true" : "false"}" title="${escHtml(it.label)}" aria-label="${escHtml(it.label)}">
                <span class="hub-nav-icon">${iconSvg(it.icon, 16, "currentColor")}</span>
                <span class="hub-nav-label">${escHtml(it.label)}</span>
              </button>
            `).join("")}
          </nav>

          <div class="hub-rail-footer">
            <button type="button" class="hub-nav-item ${activeNav === "settings" && activeSettingsCat === "appearance" ? "active" : ""}" id="hubAppearanceBtn" title="Appearance" aria-label="Appearance settings">
              <span class="hub-nav-icon">${iconSvg("palette", 16, "currentColor")}</span>
              <span class="hub-nav-label">Appearance</span>
              <span class="hub-accent-dot" title="${escHtml(TE.getActiveAccentLabel(settings, deps.getWindowsAccentHex()))}"></span>
            </button>
            <button type="button" class="hub-nav-item ${activeNav === "settings" && activeSettingsCat !== "appearance" ? "active" : ""}" id="hubSettingsBtn" title="Settings" aria-label="Application settings">
              <span class="hub-nav-icon">${iconSvg("settings", 16, "currentColor")}</span>
              <span class="hub-nav-label">Settings</span>
            </button>
          </div>
        </aside>

        <div class="hub-content" id="hubContent" data-nav-view="${activeNav}"></div>
      </div>
    `;

    el.querySelector("#hubRailToggle").onclick = async () => {
      const next = !Boolean(deps.getSettings().sidebarCollapsed);
      deps.updateSettingsLocal({ sidebarCollapsed: next });
      call("updateSettings", JSON.stringify({ sidebarCollapsed: next })).catch(() => {});
      renderHub(el);
    };

    el.querySelectorAll("[data-nav]").forEach((btn) => {
      btn.onclick = () => {
        activeNav = btn.dataset.nav;
        renderHub(el);
      };
    });
    el.querySelector("#hubAppearanceBtn").onclick = () => {
      activeNav = "settings";
      activeSettingsCat = "appearance";
      renderHub(el);
    };
    el.querySelector("#hubSettingsBtn").onclick = () => {
      activeNav = "settings";
      if (activeSettingsCat === "appearance") activeSettingsCat = "general";
      renderHub(el);
    };

    const content = el.querySelector("#hubContent");
    if (activeNav === "home") renderHomeView(content, el, deps.getRecents(), settings);
    else if (activeNav === "tools") renderToolsView(content, el, settings);
    else if (activeNav === "files") renderFilesView(content, el, settings);
    else if (activeNav === "history") renderHistoryView(content, el);
    else if (activeNav === "settings") renderSettingsView(content, el);
  }

  /* ======================================================================
     1. HOME SCREEN — One Dominant Open/Drop Zone, Action Cards, Recent Rows
     ====================================================================== */
  function renderHomeView(content, shellEl, recents, settings) {
    const tools = deps.getTools();
    const toolMap = deps.getToolMap();
    const pinnedIds = (settings.pinnedQuickToolIds || deps.getDefaultQuickToolIds())
      .filter((id) => toolMap[id])
      .slice(0, 6);
    const quickTools = pinnedIds.map((id) => toolMap[id]);
    const pinnedDocs = new Set((settings.pinnedRecentPaths || []).map((p) => p.toLowerCase()));
    const sortedRecents = [...recents].sort((a, b) => {
      const ap = pinnedDocs.has(String(a.path || "").toLowerCase()) ? 1 : 0;
      const bp = pinnedDocs.has(String(b.path || "").toLowerCase()) ? 1 : 0;
      if (ap !== bp) return bp - ap;
      return (b.lastOpenedAt || 0) - (a.lastOpenedAt || 0);
    });
    const limit = Math.max(3, Math.min(8, Number(settings.recentLimit || 6)));
    const recentTop = sortedRecents.slice(0, Math.min(4, limit));

    content.innerHTML = `
      <div class="hub-page">
        <header class="hub-header-clean">
          <div>
            <h1 class="hub-display-title">What would you like to do?</h1>
            <p class="hub-subheading">Open a document or choose a task to get started.</p>
          </div>
          <button type="button" class="hub-search-trigger" id="homeSearchBtn" aria-label="Search tools, files and commands">
            ${iconSvg("search", 15, "var(--text-muted)")}
            <span>Search tools, files or commands</span>
            <kbd>Ctrl+K</kbd>
          </button>
        </header>

        <!-- One Dominant Open + Drag-and-Drop Surface -->
        <section class="open-hero-surface" id="homeOpenSurface" role="region" aria-label="Open a document">
          <div class="open-hero-left">
            <div class="open-hero-icon">${iconSvg("upload", 22, "var(--text-primary)")}</div>
            <div class="open-hero-copy">
              <div class="open-hero-title">Open a document</div>
              <div class="open-hero-sub">PDF, images and other supported files · drop anywhere here</div>
            </div>
          </div>
          <div class="open-hero-actions">
            <button type="button" class="btn-secondary" id="homeBlankPdfBtn">
              ${iconSvg("blankPage", 15, "currentColor")}
              <span>Create new PDF</span>
              <kbd class="kbd-inline">Ctrl+N</kbd>
            </button>
            <button type="button" class="btn-primary open-hero-cta" id="homeBrowseBtn">
              ${iconSvg("folder", 15, "currentColor")}
              <span>Browse files</span>
              <kbd class="kbd-on-accent">Ctrl+O</kbd>
            </button>
          </div>
        </section>

        <!-- Scannable Quick Action Cards (neutral icons, descriptions, zero visual bloat) -->
        <section class="hub-section" aria-label="Quick actions">
          <div class="hub-section-head">
            <h2>Quick actions</h2>
            <button type="button" class="hub-link-btn" id="homeAllToolsBtn">All ${tools.length} tools</button>
          </div>
          <div class="quick-actions-grid">
            ${quickTools.map((t) => `
              <button type="button" class="quick-action-card" data-qtool="${escHtml(t.id)}" title="${escHtml(t.subtitle)}">
                <span class="qa-icon">${iconSvg(t.icon, 18, "currentColor")}</span>
                <span class="qa-copy">
                  <span class="qa-title">${escHtml(t.quickLabel || t.name)}</span>
                  <span class="qa-sub">${escHtml(t.quickSubtitle || t.subtitle)}</span>
                </span>
              </button>
            `).join("")}
          </div>
        </section>

        <!-- Compact, Information-Rich Recent Files -->
        <section class="hub-section" aria-label="Recent documents">
          <div class="hub-section-head">
            <h2>Recent files</h2>
            ${recents.length > 0 ? `<button type="button" class="hub-link-btn" id="homeSeeAllRecent">See all</button>` : ""}
          </div>
          ${recentTop.length ? `
            <div class="doc-list-stack" id="homeRecentList">
              ${recentTop.map((d, i) => buildDocRowHtml(d, i)).join("")}
            </div>
          ` : `
            <div class="hub-empty-card">
              <div class="hub-empty-icon">${iconSvg("file", 20, "var(--text-secondary)")}</div>
              <div class="hub-empty-body">
                <div class="hub-empty-title">No recent documents</div>
                <div class="hub-empty-sub">Files you open or create will appear here for quick access.</div>
              </div>
            </div>
          `}
        </section>
      </div>
    `;

    content.querySelector("#homeSearchBtn").onclick = () => openUniversalSearch();
    content.querySelector("#homeBrowseBtn").onclick = () => deps.openDirectPdf();
    content.querySelector("#homeBlankPdfBtn").onclick = () => deps.createBlankPdf();
    const surface = content.querySelector("#homeOpenSurface");
    surface.onclick = (e) => {
      if (e.target.closest("button")) return;
      deps.openDirectPdf();
    };
    const emptyOpen = content.querySelector("#homeEmptyOpenBtn");
    if (emptyOpen) emptyOpen.onclick = () => deps.openDirectPdf();
    const seeAll = content.querySelector("#homeSeeAllRecent");
    if (seeAll) seeAll.onclick = () => { activeNav = "files"; renderHub(shellEl); };
    content.querySelector("#homeAllToolsBtn").onclick = () => { activeNav = "tools"; renderHub(shellEl); };

    content.querySelectorAll("[data-qtool]").forEach((btn) => {
      btn.onclick = () => deps.launchTool(btn.dataset.qtool);
    });
    const listWrap = content.querySelector("#homeRecentList");
    if (listWrap) wireDocRows(listWrap, recentTop, { onChange: () => renderHub(shellEl) });
  }

  /* ======================================================================
     2. ALL TOOLS — 43 Tools, 8 Intention Categories, Grid/List, Frequent
     ====================================================================== */
  function renderToolsView(content, shellEl, settings) {
    const tools = deps.getTools();
    const cats = deps.getHubCategories();
    const pinnedSet = new Set(settings.pinnedQuickToolIds || deps.getDefaultQuickToolIds());
    const favSet = new Set(settings.favoriteToolIds || []);
    const viewMode = settings.toolsViewMode || "grid";

    // Build real frequently-used list strictly from actual recorded history
    const counts = new Map();
    (deps.getHistory() || []).forEach((h) => {
      if (h.toolId && deps.getToolMap()[h.toolId]) {
        counts.set(h.toolId, (counts.get(h.toolId) || 0) + 1);
      }
    });
    const freqTools = [...counts.entries()]
      .sort((a, b) => b[1] - a[1])
      .slice(0, 4)
      .map(([tid]) => deps.getToolMap()[tid]);

    const computeFiltered = () => {
      let base;
      if (toolQuery.trim()) base = scoreTools(tools, toolQuery);
      else if (toolCat === "all") base = [...tools];
      else if (toolCat === "favorites") base = tools.filter((t) => favSet.has(t.id) || pinnedSet.has(t.id));
      else base = tools.filter((t) => t.hubCategory === toolCat);
      if (toolSortAZ && !toolQuery.trim()) base.sort((a, b) => a.name.localeCompare(b.name));
      return base;
    };

    content.innerHTML = `
      <div class="hub-page">
        <header class="hub-header-clean">
          <div>
            <h1 class="hub-screen-title">All tools</h1>
            <p class="hub-subheading">${tools.length} offline PDF tools · pin up to 6 actions to Home</p>
          </div>
          <div class="hub-header-controls">
            <button type="button" class="pill-toggle ${toolSortAZ ? "active" : ""}" id="toolsSortBtn" title="Sort alphabetically">
              ${iconSvg("sortAZ", 14, "currentColor")} A–Z
            </button>
            <div class="seg-group" role="group" aria-label="View layout">
              <button type="button" class="seg-btn ${viewMode === "grid" ? "active" : ""}" data-tview="grid" title="Grid view" aria-label="Grid view">${iconSvg("grid", 14, "currentColor")}</button>
              <button type="button" class="seg-btn ${viewMode === "list" ? "active" : ""}" data-tview="list" title="List view" aria-label="List view">${iconSvg("listView", 14, "currentColor")}</button>
            </div>
          </div>
        </header>

        <div class="hub-search-field">
          ${iconSvg("search", 15, "var(--text-muted)")}
          <input type="text" id="toolsSearchInp" placeholder="Search tools or tasks (for example: make smaller, combine, lock)" value="${escHtml(toolQuery)}" aria-label="Search all PDF tools" />
          <button type="button" class="hub-clear-btn ${toolQuery ? "" : "hidden"}" id="toolsSearchClear" aria-label="Clear search">${iconSvg("x", 14, "currentColor")}</button>
        </div>

        <div class="chip-strip" role="tablist" aria-label="Tool categories">
          ${cats.map((c) => `
            <button type="button" class="chip-btn ${toolCat === c.id && !toolQuery.trim() ? "active" : ""}" data-hubcat="${c.id}" role="tab" aria-selected="${toolCat === c.id ? "true" : "false"}">${escHtml(c.label)}</button>
          `).join("")}
        </div>

        ${freqTools.length && toolCat === "all" && !toolQuery.trim() ? `
          <section class="hub-section" style="gap:10px;">
            <div class="hub-section-mini-title">Recently used</div>
            <div class="freq-strip">
              ${freqTools.map((t) => `
                <button type="button" class="freq-chip" data-tool-launch="${escHtml(t.id)}">
                  ${iconSvg(t.icon, 14, "var(--text-secondary)")}
                  <span>${escHtml(t.name)}</span>
                </button>
              `).join("")}
            </div>
          </section>
        ` : ""}

        <div id="toolsHubContainer"></div>
      </div>
    `;

    const wrap = content.querySelector("#toolsHubContainer");
    const drawList = () => {
      const list = computeFiltered();
      const mode = deps.getSettings().toolsViewMode || "grid";
      if (!list.length) {
        wrap.innerHTML = `
          <div class="hub-empty-card">
            <div class="hub-empty-icon">${iconSvg("search", 20, "var(--text-secondary)")}</div>
            <div class="hub-empty-body">
              <div class="hub-empty-title">${toolCat === "favorites" && !toolQuery.trim() ? "No pinned tools yet" : "No matching tools"}</div>
              <div class="hub-empty-sub">${toolCat === "favorites" && !toolQuery.trim() ? "Use the pin or star button on any tool to keep it handy." : "Try another keyword such as \"reduce size\", \"combine\", or \"sign\"."}</div>
            </div>
            ${toolQuery.trim() ? `<button type="button" class="btn-secondary" id="toolsEmptyClear">Clear search</button>` : ""}
          </div>
        `;
        const ec = wrap.querySelector("#toolsEmptyClear");
        if (ec) ec.onclick = () => { toolQuery = ""; sInp.value = ""; clrBtn.classList.add("hidden"); drawList(); };
        return;
      }

      wrap.className = mode === "list" ? "tools-hub-list" : "tools-hub-grid";
      wrap.innerHTML = list.map((t) => {
        const isPinned = pinnedSet.has(t.id);
        const isFav = favSet.has(t.id);
        return `
          <div class="hub-tool-card ${mode === "list" ? "is-list" : ""}" data-tool-launch="${escHtml(t.id)}" tabindex="0" role="button" aria-label="Open ${escHtml(t.name)}">
            <div class="hub-tool-badge">${iconSvg(t.icon, 17, "currentColor")}</div>
            <div class="hub-tool-body">
              <div class="hub-tool-name-row">
                <span class="hub-tool-name">${escHtml(t.name)}</span>
                ${t.formatTag ? `<span class="tool-meta-pill">${escHtml(t.formatTag)}</span>` : ""}
                ${t.batch ? `<span class="tool-meta-pill">Batch</span>` : ""}
              </div>
              <div class="hub-tool-sub">${escHtml(t.quickSubtitle || t.subtitle)}</div>
            </div>
            <div class="hub-tool-actions">
              <button type="button" class="hub-tool-icon-action ${isPinned ? "is-on" : ""}" data-pin-id="${escHtml(t.id)}" title="${isPinned ? "Unpin from Home" : "Pin to Home"}" aria-label="${isPinned ? "Unpin" : "Pin"} ${escHtml(t.name)}">
                ${iconSvg(isPinned ? "pinFilled" : "pin", 14, "currentColor")}
              </button>
              <button type="button" class="hub-tool-icon-action ${isFav ? "is-on" : ""}" data-fav-id="${escHtml(t.id)}" title="${isFav ? "Remove favorite" : "Add favorite"}" aria-label="${isFav ? "Unfavorite" : "Favorite"} ${escHtml(t.name)}">
                ${iconSvg(isFav ? "starFilled" : "star", 14, "currentColor")}
              </button>
            </div>
          </div>
        `;
      }).join("");

      wrap.querySelectorAll("[data-tool-launch]").forEach((card) => {
        card.onclick = (e) => {
          if (e.target.closest(".hub-tool-icon-action")) return;
          deps.launchTool(card.dataset.toolLaunch);
        };
        card.onkeydown = (e) => {
          if (e.key === "Enter" || e.key === " ") {
            e.preventDefault();
            deps.launchTool(card.dataset.toolLaunch);
          }
        };
      });

      wrap.querySelectorAll("[data-pin-id]").forEach((btn) => {
        btn.onclick = async (e) => {
          e.stopPropagation();
          const tid = btn.dataset.pinId;
          const cur = [...(deps.getSettings().pinnedQuickToolIds || deps.getDefaultQuickToolIds())];
          let next;
          if (cur.includes(tid)) {
            next = cur.filter((x) => x !== tid);
            if (!next.length) return toast("Keep at least one quick action pinned on Home.");
          } else {
            if (cur.length >= 6) return toast("Home Quick actions holds up to 6 pins. Unpin one first.");
            next = [...cur, tid];
          }
          const updated = await call("setPinnedQuickTools", JSON.stringify(next));
          deps.updateSettingsLocal({ pinnedQuickToolIds: updated });
          pinnedSet.clear();
          updated.forEach((x) => pinnedSet.add(x));
          drawList();
        };
      });

      wrap.querySelectorAll("[data-fav-id]").forEach((btn) => {
        btn.onclick = async (e) => {
          e.stopPropagation();
          const updated = await call("toggleFavoriteTool", btn.dataset.favId);
          deps.updateSettingsLocal({ favoriteToolIds: updated });
          favSet.clear();
          updated.forEach((x) => favSet.add(x));
          drawList();
        };
      });
    };

    content.querySelectorAll(".freq-chip").forEach((c) => {
      c.onclick = () => deps.launchTool(c.dataset.toolLaunch);
    });

    const sInp = content.querySelector("#toolsSearchInp");
    const clrBtn = content.querySelector("#toolsSearchClear");
    sInp.oninput = () => {
      toolQuery = sInp.value;
      clrBtn.classList.toggle("hidden", !toolQuery);
      content.querySelectorAll("[data-hubcat]").forEach((c) => c.classList.toggle("active", !toolQuery.trim() && c.dataset.hubcat === toolCat));
      drawList();
    };
    clrBtn.onclick = () => {
      toolQuery = "";
      sInp.value = "";
      clrBtn.classList.add("hidden");
      drawList();
      sInp.focus();
    };
    content.querySelector("#toolsSortBtn").onclick = () => {
      toolSortAZ = !toolSortAZ;
      renderToolsView(content, shellEl, deps.getSettings());
    };
    content.querySelectorAll("[data-tview]").forEach((b) => {
      b.onclick = () => {
        const m = b.dataset.tview;
        deps.updateSettingsLocal({ toolsViewMode: m });
        call("updateSettings", JSON.stringify({ toolsViewMode: m })).catch(() => {});
        content.querySelectorAll("[data-tview]").forEach((x) => x.classList.toggle("active", x.dataset.tview === m));
        drawList();
      };
    });
    content.querySelectorAll("[data-hubcat]").forEach((btn) => {
      btn.onclick = () => {
        toolCat = btn.dataset.hubcat;
        toolQuery = "";
        sInp.value = "";
        clrBtn.classList.add("hidden");
        content.querySelectorAll("[data-hubcat]").forEach((c) => {
          const act = c.dataset.hubcat === toolCat;
          c.classList.toggle("active", act);
          c.setAttribute("aria-selected", act ? "true" : "false");
        });
        drawList();
      };
    });

    drawList();
  }

  /* ======================================================================
     3. MY FILES — Search, Sort, Filter, Grid/List, Source Distinction
     ====================================================================== */
  async function renderFilesView(content, shellEl, settings) {
    const viewMode = settings.filesViewMode || "list";
    content.innerHTML = `
      <div class="hub-page">
        <header class="hub-header-clean">
          <div>
            <h1 class="hub-screen-title">My files</h1>
            <p class="hub-subheading" id="filesCountSub">Recent references and files inside your output folder</p>
          </div>
          <div class="hub-header-controls">
            <button type="button" class="btn-secondary" id="filesBlankBtn">${iconSvg("blankPage", 14, "currentColor")} Create new PDF</button>
            <button type="button" class="btn-primary" id="filesBrowseBtn">${iconSvg("folder", 14, "currentColor")} Browse files</button>
          </div>
        </header>

        <div class="hub-search-field">
          ${iconSvg("search", 15, "var(--text-muted)")}
          <input type="text" id="filesSearchInp" placeholder="Filter by filename or folder" value="${escHtml(filesQuery)}" aria-label="Filter files" />
          <button type="button" class="hub-clear-btn ${filesQuery ? "" : "hidden"}" id="filesSearchClr" aria-label="Clear filter">${iconSvg("x", 14, "currentColor")}</button>
        </div>

        <div class="files-toolbar">
          <div class="chip-strip" role="group" aria-label="File type filter">
            ${[["all", "All"], ["pdf", "PDF"], ["images", "Images"], ["office", "Office"], ["pinned", "Pinned"]].map(([id, lbl]) => `
              <button type="button" class="chip-btn ${filesFilter === id ? "active" : ""}" data-ffilter="${id}">${lbl}</button>
            `).join("")}
          </div>
          <div class="hub-header-controls">
            <select id="filesSortSel" class="field-input compact-select" aria-label="Sort files">
              <option value="recent" ${filesSort === "recent" ? "selected" : ""}>Sort: Recent</option>
              <option value="name" ${filesSort === "name" ? "selected" : ""}>Sort: Name</option>
              <option value="size" ${filesSort === "size" ? "selected" : ""}>Sort: Size</option>
            </select>
            <div class="seg-group" role="group" aria-label="View layout">
              <button type="button" class="seg-btn ${viewMode === "list" ? "active" : ""}" data-fview="list" title="List view" aria-label="List view">${iconSvg("listView", 14, "currentColor")}</button>
              <button type="button" class="seg-btn ${viewMode === "grid" ? "active" : ""}" data-fview="grid" title="Grid view" aria-label="Grid view">${iconSvg("grid", 14, "currentColor")}</button>
            </div>
          </div>
        </div>

        <div id="filesListWrap"></div>
      </div>
    `;

    content.querySelector("#filesBrowseBtn").onclick = () => deps.openDirectPdf();
    content.querySelector("#filesBlankBtn").onclick = () => deps.createBlankPdf();

    const drawFiles = () => {
      const sub = content.querySelector("#filesCountSub");
      const wrap = content.querySelector("#filesListWrap");
      if (!sub || !wrap) return;
      const mode = deps.getSettings().filesViewMode || "list";
      const q = filesQuery.trim().toLowerCase();
      const list = cachedFiles.filter((d) => {
        if (filesFilter === "pinned" && !isPathPinned(d.path)) return false;
        if (["pdf", "images", "office"].includes(filesFilter) && fileKindGroup(d) !== filesFilter) return false;
        if (q && !(d.name || "").toLowerCase().includes(q) && !(d.path || "").toLowerCase().includes(q)) return false;
        return true;
      });
      if (filesSort === "name") list.sort((a, b) => (a.name || "").localeCompare(b.name || ""));
      else if (filesSort === "size") list.sort((a, b) => (b.sizeBytes || 0) - (a.sizeBytes || 0));
      else list.sort((a, b) => {
        const ap = isPathPinned(a.path) ? 1 : 0;
        const bp = isPathPinned(b.path) ? 1 : 0;
        if (ap !== bp) return bp - ap;
        return (b.lastOpenedAt || 0) - (a.lastOpenedAt || 0);
      });

      sub.textContent = `${list.length} ${list.length === 1 ? "document" : "documents"} · references to files on your PC plus your output folder`;
      if (!list.length) {
        wrap.innerHTML = `
          <div class="hub-empty-card">
            <div class="hub-empty-icon">${iconSvg("folder", 20, "var(--text-secondary)")}</div>
            <div class="hub-empty-body">
              <div class="hub-empty-title">${q || filesFilter !== "all" ? "No matching files" : "No documents yet"}</div>
              <div class="hub-empty-sub">${q || filesFilter !== "all" ? "Adjust your search or filter to see more files." : "Open a PDF or save a processed output to access it quickly from here."}</div>
            </div>
            <button type="button" class="btn-primary" id="filesEmptyOpenBtn">Open a document</button>
          </div>
        `;
        wrap.querySelector("#filesEmptyOpenBtn").onclick = () => deps.openDirectPdf();
        return;
      }

      if (mode === "grid") {
        wrap.innerHTML = `
          <div class="files-grid">
            ${list.map((d, idx) => {
              const isPdf = (d.path || "").toLowerCase().endsWith(".pdf");
              const pinned = isPathPinned(d.path);
              return `
                <div class="file-grid-card" data-doc-idx="${idx}" tabindex="0" role="button" title="${escHtml(d.path)}">
                  <div class="file-grid-thumb">
                    ${isPdf ? `<img data-thumb-path="${escHtml(d.path)}" alt="" />` : ""}
                    <span class="doc-mini-fallback">${iconSvg(fileKindGroup(d) === "images" ? "image" : "file", 24, "var(--text-muted)")}</span>
                    <button type="button" class="doc-more-btn file-grid-more" data-more-idx="${idx}" aria-label="More actions for ${escHtml(d.name)}">${iconSvg("more", 15, "currentColor")}</button>
                  </div>
                  <div class="file-grid-meta">
                    <div class="doc-list-name-row">
                      <span class="doc-list-name">${escHtml(middleTruncate(d.name, 26))}</span>
                      ${pinned ? iconSvg("pinFilled", 11, "var(--accent)") : ""}
                    </div>
                    <div class="doc-list-meta tabular">${escHtml(formatMetaLine(d))}</div>
                  </div>
                </div>
              `;
            }).join("")}
          </div>
        `;
      } else {
        wrap.innerHTML = `<div class="doc-list-stack">${list.map((d, i) => buildDocRowHtml(d, i, { badge: d.source === "Output" ? "Output folder" : "" })).join("")}</div>`;
      }
      wireDocRows(wrap, list, { allowRemoveRecent: true, onChange: () => renderFilesView(content, shellEl, deps.getSettings()) });
    };

    const sInp = content.querySelector("#filesSearchInp");
    const clr = content.querySelector("#filesSearchClr");
    sInp.oninput = () => { filesQuery = sInp.value; clr.classList.toggle("hidden", !filesQuery); drawFiles(); };
    clr.onclick = () => { filesQuery = ""; sInp.value = ""; clr.classList.add("hidden"); drawFiles(); sInp.focus(); };
    content.querySelector("#filesSortSel").onchange = (e) => { filesSort = e.target.value; drawFiles(); };
    content.querySelectorAll("[data-ffilter]").forEach((btn) => {
      btn.onclick = () => {
        filesFilter = btn.dataset.ffilter;
        content.querySelectorAll("[data-ffilter]").forEach((b) => b.classList.toggle("active", b.dataset.ffilter === filesFilter));
        drawFiles();
      };
    });
    content.querySelectorAll("[data-fview]").forEach((b) => {
      b.onclick = () => {
        const m = b.dataset.fview;
        deps.updateSettingsLocal({ filesViewMode: m });
        call("updateSettings", JSON.stringify({ filesViewMode: m })).catch(() => {});
        content.querySelectorAll("[data-fview]").forEach((x) => x.classList.toggle("active", x.dataset.fview === m));
        drawFiles();
      };
    });

    try {
      cachedFiles = (await call("getAccessibleFiles")) || [];
    } catch (_) {
      cachedFiles = [];
    }
    drawFiles();
  }

  /* ======================================================================
     4. HISTORY & ACTIVITY — Date-Grouped, Searchable, Filterable
     ====================================================================== */
  function renderHistoryView(content, shellEl) {
    const history = deps.getHistory() || [];
    const opNames = [...new Set(history.map((h) => h.toolName || "Processed"))].slice(0, 6);

    content.innerHTML = `
      <div class="hub-page">
        <header class="hub-header-clean">
          <div>
            <h1 class="hub-screen-title">History</h1>
            <p class="hub-subheading">Completed tool operations on this PC (separate from editor undo history)</p>
          </div>
          ${history.length ? `<button type="button" class="btn-secondary btn-danger" id="histClearBtn">${iconSvg("trash", 14, "currentColor")} Clear history</button>` : ""}
        </header>

        ${history.length ? `
          <div class="hub-search-field">
            ${iconSvg("search", 15, "var(--text-muted)")}
            <input type="text" id="histSearchInp" placeholder="Search activity by filename or action" value="${escHtml(histQuery)}" aria-label="Search history" />
            <button type="button" class="hub-clear-btn ${histQuery ? "" : "hidden"}" id="histSearchClr" aria-label="Clear search">${iconSvg("x", 14, "currentColor")}</button>
          </div>
          <div class="chip-strip">
            <button type="button" class="chip-btn ${histFilter === "all" ? "active" : ""}" data-hfilter="all">All operations</button>
            ${opNames.map((op) => `<button type="button" class="chip-btn ${histFilter === op ? "active" : ""}" data-hfilter="${escHtml(op)}">${escHtml(op)}</button>`).join("")}
          </div>
        ` : ""}

        <div id="histListWrap"></div>
      </div>
    `;

    const clr = content.querySelector("#histClearBtn");
    if (clr) {
      clr.onclick = () => {
        showModal(`
          <h3 class="dlg-title">Clear activity history?</h3>
          <p class="dlg-sub">This clears the activity log only. Your actual PDF files on disk will not be deleted.</p>
          <div class="dlg-actions">
            <button class="btn-secondary" id="hcCancel">Cancel</button>
            <button class="btn-primary" id="hcConfirm">Clear history</button>
          </div>
        `, (card, close) => {
          card.querySelector("#hcCancel").onclick = close;
          card.querySelector("#hcConfirm").onclick = async () => {
            const empty = await call("clearHistory");
            deps.setHistory(empty || []);
            close();
            renderHistoryView(content, shellEl);
            toast("Activity history cleared.");
          };
        });
      };
    }

    const drawHist = () => {
      const wrap = content.querySelector("#histListWrap");
      if (!wrap) return;
      const q = histQuery.trim().toLowerCase();
      const filtered = history.filter((h) => {
        if (histFilter !== "all" && (h.toolName || "Processed") !== histFilter) return false;
        if (q && !(h.primaryName || "").toLowerCase().includes(q) && !(h.toolName || "").toLowerCase().includes(q)) return false;
        return Boolean(h.primaryOutput);
      });

      if (!filtered.length) {
        wrap.innerHTML = `
          <div class="hub-empty-card">
            <div class="hub-empty-icon">${iconSvg("history", 20, "var(--text-secondary)")}</div>
            <div class="hub-empty-body">
              <div class="hub-empty-title">${history.length ? "No matching activity" : "No activity yet"}</div>
              <div class="hub-empty-sub">${history.length ? "Try clearing your search or operation filter." : "Documents you merge, split, compress, or convert will appear here."}</div>
            </div>
          </div>
        `;
        return;
      }

      const groups = new Map();
      filtered.forEach((h) => {
        const lbl = dateGroupLabel(h.timestamp);
        if (!groups.has(lbl)) groups.set(lbl, []);
        groups.get(lbl).push(h);
      });

      wrap.innerHTML = [...groups.entries()].map(([lbl, items]) => `
        <div class="hist-group">
          <div class="hist-group-title">${escHtml(lbl)}</div>
          <div class="doc-list-stack">
            ${items.map((h) => `
              <div class="hist-row" data-open-out="${escHtml(h.primaryOutput)}" tabindex="0" role="button">
                <div class="hist-status-icon">${iconSvg("checkCircle", 16, "var(--success)")}</div>
                <div class="doc-list-body">
                  <div class="doc-list-name">${escHtml(middleTruncate(h.primaryName || h.primaryOutput.split(/[\\/]/).pop(), 48))}</div>
                  <div class="doc-list-meta tabular">${escHtml(h.toolName || "Processed")} · ${escHtml(formatRelativeDate(h.timestamp))}</div>
                </div>
                <div class="hist-row-actions">
                  <button type="button" class="mini-btn" data-hist-reveal="${escHtml(h.primaryOutput)}" title="Reveal in File Explorer">Reveal</button>
                  <button type="button" class="doc-more-btn" data-hist-rm-ts="${h.timestamp || 0}" data-hist-rm-path="${escHtml(h.primaryOutput)}" title="Remove entry" aria-label="Remove history entry">${iconSvg("x", 14, "currentColor")}</button>
                </div>
              </div>
            `).join("")}
          </div>
        </div>
      `).join("");

      wrap.querySelectorAll("[data-open-out]").forEach((row) => {
        row.onclick = (e) => {
          if (e.target.closest("button")) return;
          openDocumentRow(row.dataset.openOut, false);
        };
        row.onkeydown = (e) => {
          if (e.target.closest("button")) return;
          if (e.key === "Enter" || e.key === " ") {
            e.preventDefault();
            openDocumentRow(row.dataset.openOut, false);
          }
        };
      });
      wrap.querySelectorAll("[data-hist-reveal]").forEach((b) => {
        b.onclick = (e) => { e.stopPropagation(); call("openInExplorer", b.dataset.histReveal); };
      });
      wrap.querySelectorAll("[data-hist-rm-ts]").forEach((b) => {
        b.onclick = async (e) => {
          e.stopPropagation();
          const updated = await call("removeHistoryEntry", Number(b.dataset.histRmTs), b.dataset.histRmPath);
          deps.setHistory(updated || []);
          renderHistoryView(content, shellEl);
        };
      });
    };

    const sInp = content.querySelector("#histSearchInp");
    const sClr = content.querySelector("#histSearchClr");
    if (sInp) {
      sInp.oninput = () => { histQuery = sInp.value; sClr.classList.toggle("hidden", !histQuery); drawHist(); };
      sClr.onclick = () => { histQuery = ""; sInp.value = ""; sClr.classList.add("hidden"); drawHist(); sInp.focus(); };
    }
    content.querySelectorAll("[data-hfilter]").forEach((btn) => {
      btn.onclick = () => {
        histFilter = btn.dataset.hfilter;
        content.querySelectorAll("[data-hfilter]").forEach((b) => b.classList.toggle("active", b.dataset.hfilter === histFilter));
        drawHist();
      };
    });

    drawHist();
  }

  /* ======================================================================
     5. FULL 8-CATEGORY SEARCHABLE SETTINGS SCREEN
     ====================================================================== */
  function renderSettingsView(content, shellEl) {
    const cats = [
      ["general", "General", "settings"],
      ["appearance", "Appearance", "palette"],
      ["editor", "Editor", "pen"],
      ["storage", "Files and storage", "database"],
      ["shortcuts", "Keyboard shortcuts", "keyboard"],
      ["privacy", "Privacy", "shield"],
      ["accessibility", "Accessibility", "accessibility"],
      ["about", "About and updates", "info"],
    ];

    const SETTINGS_INDEX = {
      general: ["startup screen", "home", "all tools", "my files", "default blank pdf size", "a4", "letter", "legal", "recent files shown", "quick actions", "restore defaults"],
      appearance: ["theme mode", "system", "light", "dark", "high contrast", "windows accent color", "accent color", "emerald", "blue", "periwinkle", "violet", "rose", "amber", "teal", "slate", "custom color", "interface density", "compact", "comfortable", "reduce motion", "animations"],
      editor: ["default zoom", "fit width", "fit page", "100%", "actual size", "default page display", "continuous scroll", "single page", "navigation panel", "thumbnails", "sidebar"],
      storage: ["output folder", "default output folder", "clear recent", "clear history", "files and storage", "explorer"],
      shortcuts: SHORTCUTS_LIST.flatMap(([a, k, d]) => [a.toLowerCase(), k.toLowerCase(), d.toLowerCase()]),
      privacy: ["offline", "local document processing", "network requests", "clear stored local lists", "clear local data", "privacy"],
      accessibility: ["high contrast", "reduce motion", "animations", "interface density", "compact", "comfortable", "accessibility"],
      about: ["version", "updates", "check for updates", "github", "release", "auto check", "open source", "license", "about"],
    };

    const qTrim = settingsSearch.trim().toLowerCase();
    const visibleCats = qTrim
      ? cats.filter(([id, lbl]) =>
          lbl.toLowerCase().includes(qTrim)
          || (SETTINGS_INDEX[id] || []).some((kw) => kw.includes(qTrim))
        )
      : cats;

    content.innerHTML = `
      <div class="settings-screen">
        <aside class="settings-nav-pane" aria-label="Settings categories">
          <h1 class="settings-nav-title">Settings</h1>
          <div class="hub-search-field compact">
            ${iconSvg("search", 14, "var(--text-muted)")}
            <input type="text" id="setSearchInp" placeholder="Search settings" value="${escHtml(settingsSearch)}" aria-label="Search settings" />
          </div>
          <div class="settings-cat-list">
            ${(visibleCats.length ? visibleCats : cats).map(([id, lbl, ic]) => `
              <button type="button" class="hub-nav-item ${activeSettingsCat === id ? "active" : ""}" data-scat="${id}">
                <span class="hub-nav-icon">${iconSvg(ic, 15, "currentColor")}</span>
                <span class="hub-nav-label">${escHtml(lbl)}</span>
              </button>
            `).join("")}
          </div>
        </aside>

        <div class="settings-body-pane" id="settingsBodyPane"></div>
      </div>
    `;

    content.querySelector("#setSearchInp").oninput = (e) => {
      settingsSearch = e.target.value;
      const q = settingsSearch.trim().toLowerCase();
      const matched = q
        ? cats.filter(([id, lbl]) =>
            lbl.toLowerCase().includes(q)
            || (SETTINGS_INDEX[id] || []).some((kw) => kw.includes(q))
          )
        : cats;
      if (q && matched.length && !matched.some(([id]) => id === activeSettingsCat)) {
        activeSettingsCat = matched[0][0];
      }
      const catListEl = content.querySelector(".settings-cat-list");
      if (catListEl) {
        catListEl.innerHTML = (matched.length ? matched : cats).map(([id, lbl, ic]) => `
          <button type="button" class="hub-nav-item ${activeSettingsCat === id ? "active" : ""}" data-scat="${id}">
            <span class="hub-nav-icon">${iconSvg(ic, 15, "currentColor")}</span>
            <span class="hub-nav-label">${escHtml(lbl)}</span>
          </button>
        `).join("");
        catListEl.querySelectorAll("[data-scat]").forEach((btn) => {
          btn.onclick = () => {
            activeSettingsCat = btn.dataset.scat;
            catListEl.querySelectorAll("[data-scat]").forEach((b) => b.classList.toggle("active", b.dataset.scat === activeSettingsCat));
            renderSettingsBody(content.querySelector("#settingsBodyPane"), () => renderSettingsView(content, shellEl));
          };
        });
      }
      renderSettingsBody(content.querySelector("#settingsBodyPane"), () => renderSettingsView(content, shellEl));
    };
    content.querySelectorAll("[data-scat]").forEach((btn) => {
      btn.onclick = () => {
        activeSettingsCat = btn.dataset.scat;
        content.querySelectorAll("[data-scat]").forEach((b) => b.classList.toggle("active", b.dataset.scat === activeSettingsCat));
        const pane = content.querySelector("#settingsBodyPane");
        renderSettingsBody(pane, () => renderSettingsView(content, shellEl));
        if (pane && document.documentElement.getAttribute("data-reduced-motion") !== "true") {
          pane.classList.remove("pane-enter");
          void pane.offsetWidth;
          pane.classList.add("pane-enter");
        }
      };
    });

    renderSettingsBody(content.querySelector("#settingsBodyPane"), () => renderSettingsView(content, shellEl));
  }

  function renderSettingsBody(pane, rerender) {
    const s = deps.getSettings();
    const updatePatch = async (patch, msg) => {
      deps.updateSettingsLocal(patch);
      await call("updateSettings", JSON.stringify(patch));
      if (msg) toast(msg, "success");
    };

    if (activeSettingsCat === "appearance") {
      pane.innerHTML = `<h2 class="settings-section-title">Appearance</h2><p class="settings-section-sub">Customize theme mode, accent color, layout density, and motion across the whole workspace.</p><div id="apSectionMount"></div>`;
      renderAppearanceSection(pane.querySelector("#apSectionMount"), () => renderSettingsBody(pane, rerender));
      return;
    }

    if (activeSettingsCat === "general") {
      pane.innerHTML = `
        <h2 class="settings-section-title">General</h2>
        <p class="settings-section-sub">Control startup behavior and document defaults.</p>
        <div class="settings-group">
          <div class="setting-row">
            <div><div class="setting-label">Startup screen</div><div class="setting-desc">Choose which screen opens when PrismPDF Studio launches.</div></div>
            <select id="gsStartup" class="field-input compact-select">
              <option value="home" ${(s.startupView || "home") === "home" ? "selected" : ""}>Home</option>
              <option value="tools" ${s.startupView === "tools" ? "selected" : ""}>All tools</option>
              <option value="files" ${s.startupView === "files" ? "selected" : ""}>My files</option>
            </select>
          </div>
          <div class="setting-row">
            <div><div class="setting-label">Default blank PDF size</div><div class="setting-desc">Paper size used when creating a new PDF (Ctrl+N).</div></div>
            <select id="gsPageSize" class="field-input compact-select">
              ${["A4", "Letter", "Legal", "A3", "A5"].map((sz) => `<option value="${sz}" ${(s.defaultBlankSize || "A4") === sz ? "selected" : ""}>${sz}</option>`).join("")}
            </select>
          </div>
          <div class="setting-row">
            <div><div class="setting-label">Recent files shown on Home</div><div class="setting-desc">Keep your Home screen focused and uncluttered.</div></div>
            <select id="gsRecentLimit" class="field-input compact-select">
              ${[3, 4, 6, 8].map((n) => `<option value="${n}" ${Number(s.recentLimit || 6) === n ? "selected" : ""}>${n} files</option>`).join("")}
            </select>
          </div>
          <div class="setting-row">
            <div><div class="setting-label">Restore default quick actions</div><div class="setting-desc">Reset the 6 pinned action cards on the Home screen.</div></div>
            <button type="button" class="btn-secondary" id="gsRestoreQuick">Restore defaults</button>
          </div>
        </div>
      `;
      pane.querySelector("#gsStartup").onchange = (e) => updatePatch({ startupView: e.target.value });
      pane.querySelector("#gsPageSize").onchange = (e) => updatePatch({ defaultBlankSize: e.target.value });
      pane.querySelector("#gsRecentLimit").onchange = (e) => updatePatch({ recentLimit: Number(e.target.value) });
      pane.querySelector("#gsRestoreQuick").onclick = async () => {
        const defs = deps.getDefaultQuickToolIds();
        const updated = await call("setPinnedQuickTools", JSON.stringify(defs));
        deps.updateSettingsLocal({ pinnedQuickToolIds: updated });
        toast("Quick actions restored to defaults.", "success");
      };
      return;
    }

    if (activeSettingsCat === "editor") {
      pane.innerHTML = `
        <h2 class="settings-section-title">Editor</h2>
        <p class="settings-section-sub">Defaults applied when opening documents in the PDF editor.</p>
        <div class="settings-group">
          <div class="setting-row">
            <div><div class="setting-label">Default zoom</div><div class="setting-desc">How newly opened pages fit the canvas.</div></div>
            <select id="edDefZoom" class="field-input compact-select">
              <option value="fit-width" ${(s.defaultZoom || "fit-width") === "fit-width" ? "selected" : ""}>Fit width</option>
              <option value="fit-page" ${s.defaultZoom === "fit-page" ? "selected" : ""}>Fit page</option>
              <option value="100" ${s.defaultZoom === "100" ? "selected" : ""}>Actual size (100%)</option>
            </select>
          </div>
          <div class="setting-row">
            <div><div class="setting-label">Default page display</div><div class="setting-desc">Scroll continuously or view one page at a time.</div></div>
            <select id="edDefMode" class="field-input compact-select">
              <option value="continuous" ${(s.defaultPageMode || "continuous") === "continuous" ? "selected" : ""}>Continuous scroll</option>
              <option value="single" ${s.defaultPageMode === "single" ? "selected" : ""}>Single page</option>
            </select>
          </div>
          <div class="setting-row">
            <div><div class="setting-label">Show navigation panel on open</div><div class="setting-desc">Display page thumbnails when opening a PDF.</div></div>
            <label class="prism-switch"><input type="checkbox" id="edLeftPanel" ${s.defaultLeftPanel !== false ? "checked" : ""} /><span class="prism-switch-track"><span class="prism-switch-thumb"></span></span></label>
          </div>
        </div>
      `;
      pane.querySelector("#edDefZoom").onchange = (e) => updatePatch({ defaultZoom: e.target.value });
      pane.querySelector("#edDefMode").onchange = (e) => updatePatch({ defaultPageMode: e.target.value });
      pane.querySelector("#edLeftPanel").onchange = (e) => updatePatch({ defaultLeftPanel: e.target.checked });
      return;
    }

    if (activeSettingsCat === "storage") {
      pane.innerHTML = `
        <h2 class="settings-section-title">Files and storage</h2>
        <p class="settings-section-sub">Manage output folder location and local application lists.</p>
        <div class="settings-group">
          <div class="setting-row">
            <div style="min-width:0;flex:1;">
              <div class="setting-label">Default output folder</div>
              <div class="setting-desc mono" style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escHtml(s.outputDir || "LocalAppData\\PrismPDF Studio\\Outputs")}</div>
            </div>
            <div style="display:flex;gap:8px;flex-shrink:0;">
              <button type="button" class="btn-secondary" id="stOpenOut">Open folder</button>
              <button type="button" class="btn-secondary" id="stPickOut">Change…</button>
            </div>
          </div>
          <div class="setting-row">
            <div><div class="setting-label">Recent files list</div><div class="setting-desc">Clears references only. Files on disk are never deleted.</div></div>
            <button type="button" class="btn-secondary" id="stClearRecents">Clear recent</button>
          </div>
          <div class="setting-row">
            <div><div class="setting-label">Activity history</div><div class="setting-desc">Removes completed operation entries from History.</div></div>
            <button type="button" class="btn-secondary" id="stClearHist">Clear history</button>
          </div>
        </div>
      `;
      pane.querySelector("#stOpenOut").onclick = () => { if (s.outputDir) call("openInExplorer", s.outputDir); };
      pane.querySelector("#stPickOut").onclick = async () => {
        const folder = await call("pickOutputFolder");
        if (folder) {
          deps.updateSettingsLocal({ outputDir: folder });
          toast(`Output folder updated.`, "success");
          renderSettingsBody(pane, rerender);
        }
      };
      pane.querySelector("#stClearRecents").onclick = async () => {
        const empty = await call("clearRecents");
        deps.setRecents(empty || []);
        deps.updateSettingsLocal({ pinnedRecentPaths: [] });
        toast("Recent files list cleared.");
      };
      pane.querySelector("#stClearHist").onclick = async () => {
        const empty = await call("clearHistory");
        deps.setHistory(empty || []);
        toast("Activity history cleared.");
      };
      return;
    }

    if (activeSettingsCat === "shortcuts") {
      const q = settingsSearch.trim().toLowerCase();
      const rows = SHORTCUTS_LIST.filter(([act, key, desc]) =>
        !q || act.toLowerCase().includes(q) || key.toLowerCase().includes(q) || desc.toLowerCase().includes(q)
      );
      pane.innerHTML = `
        <h2 class="settings-section-title">Keyboard shortcuts</h2>
        <p class="settings-section-sub">Navigate and edit faster without leaving the keyboard.</p>
        <div class="settings-group">
          ${rows.map(([act, key, desc]) => `
            <div class="setting-row shortcut-row">
              <div><div class="setting-label">${escHtml(act)}</div><div class="setting-desc">${escHtml(desc)}</div></div>
              <kbd class="kbd-lg">${escHtml(key)}</kbd>
            </div>
          `).join("")}
        </div>
      `;
      return;
    }

    if (activeSettingsCat === "privacy") {
      pane.innerHTML = `
        <h2 class="settings-section-title">Privacy</h2>
        <p class="settings-section-sub">How PrismPDF Studio handles your documents and local data.</p>
        <div class="settings-group">
          <div class="setting-row">
            <div><div class="setting-label">Local document processing</div><div class="setting-desc">PDF rendering, editing, OCR, conversion, and signing run locally on your PC. Documents are not uploaded to PrismPDF servers.</div></div>
            <span class="doc-action-badge">Offline</span>
          </div>
          <div class="setting-row">
            <div><div class="setting-label">Network requests</div><div class="setting-desc">The app connects externally only when checking GitHub Releases for updates or converting a web URL with HTML to PDF.</div></div>
          </div>
          <div class="setting-row">
            <div><div class="setting-label">Clear stored local lists</div><div class="setting-desc">Clears recent files, activity history, and recent search queries. Files on disk and saved signatures remain intact.</div></div>
            <button type="button" class="btn-secondary btn-danger" id="pvClearAll">Clear local data</button>
          </div>
        </div>
      `;
      pane.querySelector("#pvClearAll").onclick = () => {
        showModal(`
          <h3 class="dlg-title">Clear stored local lists?</h3>
          <p class="dlg-sub">This clears your recent files list, activity history, and recent searches. Actual documents on disk will not be affected.</p>
          <div class="dlg-actions">
            <button class="btn-secondary" id="pvcCancel">Cancel</button>
            <button class="btn-primary" id="pvcConfirm">Clear data</button>
          </div>
        `, (card, close) => {
          card.querySelector("#pvcCancel").onclick = close;
          card.querySelector("#pvcConfirm").onclick = async () => {
            await call("clearAllStoredData");
            deps.setRecents([]);
            deps.setHistory([]);
            deps.updateSettingsLocal({ recentSearches: [], pinnedRecentPaths: [] });
            close();
            toast("Stored local lists cleared.");
          };
        });
      };
      return;
    }

    if (activeSettingsCat === "accessibility") {
      pane.innerHTML = `
        <h2 class="settings-section-title">Accessibility</h2>
        <p class="settings-section-sub">Visual comfort, contrast, density, and motion settings.</p>
        <div class="settings-group">
          <div class="setting-row">
            <div><div class="setting-label">High contrast theme</div><div class="setting-desc">Maximum contrast borders, text, and selection outlines.</div></div>
            <button type="button" class="btn-secondary" id="axHcBtn">${s.themeMode === "high-contrast" ? "Enabled" : "Enable"}</button>
          </div>
          <div class="setting-row">
            <div><div class="setting-label">Reduce motion</div><div class="setting-desc">Disable optional interface transitions and animations.</div></div>
            <label class="prism-switch"><input type="checkbox" id="axMotion" ${s.reducedMotion ? "checked" : ""} /><span class="prism-switch-track"><span class="prism-switch-thumb"></span></span></label>
          </div>
          <div class="setting-row">
            <div><div class="setting-label">Interface density</div><div class="setting-desc">Adjust control height and content spacing.</div></div>
            <select id="axDensity" class="field-input compact-select">
              <option value="comfortable" ${(s.density || "comfortable") === "comfortable" ? "selected" : ""}>Comfortable</option>
              <option value="compact" ${s.density === "compact" ? "selected" : ""}>Compact</option>
            </select>
          </div>
        </div>
      `;
      pane.querySelector("#axHcBtn").onclick = () => {
        deps.applyThemeMode(s.themeMode === "high-contrast" ? "dark" : "high-contrast");
        renderSettingsBody(pane, rerender);
      };
      pane.querySelector("#axMotion").onchange = (e) => {
        deps.applyReducedMotion(e.target.checked);
        updatePatch({ reducedMotion: e.target.checked });
      };
      pane.querySelector("#axDensity").onchange = (e) => {
        deps.applyDensity(e.target.value);
        updatePatch({ density: e.target.value });
      };
      return;
    }

    // About & Updates
    pane.innerHTML = `
      <h2 class="settings-section-title">About and updates</h2>
      <p class="settings-section-sub">PrismPDF Studio v${escHtml(deps.getVersion())} · Desktop PDF editor &amp; 43-tool utility suite.</p>
      <div id="aboutUpdaterMount"></div>
      <div class="settings-group" style="margin-top:16px;">
        <div class="setting-row">
          <div>
            <div class="setting-label">Open-source components</div>
            <div class="setting-desc">PySide6 (Qt), PyMuPDF, fontTools, RapidOCR, ONNX Runtime, OpenCV, Pillow, and Microsoft Fluent System Icons (MIT).</div>
          </div>
        </div>
      </div>
    `;
    deps.renderUpdaterPanel(pane.querySelector("#aboutUpdaterMount"), () => renderSettingsBody(pane, rerender));
  }

  /* ======================================================================
     6. APPEARANCE SECTION (Emerald-first + 8 presets + HSV picker + preview)
     ====================================================================== */
  function openCustomColorPicker(initialHex, effectiveTheme, onApply) {
    const startHex = TE.parseHexColor(initialHex) || TE.DEFAULT_ACCENT_HEX;
    let [hue, sat, val] = TE.hexToHsv(startHex);
    let hexText = startHex;
    const isDark = effectiveTheme !== "light";
    const surfaceHex = isDark ? "#181C22" : "#FFFFFF";

    showModal(`
      <h3 class="dlg-title">Custom accent color</h3>
      <div class="cpicker-sv-wrap">
        <canvas id="svPadCanvas" width="420" height="186" class="cpicker-sv-canvas" aria-label="Saturation and brightness picker"></canvas>
        <div id="svThumb" class="cpicker-sv-thumb"></div>
      </div>
      <div class="cpicker-hue-wrap">
        <canvas id="hueBarCanvas" width="420" height="16" class="cpicker-hue-canvas" aria-label="Hue slider"></canvas>
        <div id="hueThumb" class="cpicker-hue-thumb"></div>
      </div>
      <div class="cpicker-row">
        <div id="cpickerSwatch" class="cpicker-preview-swatch">Aa</div>
        <div class="field-group" style="flex:1;">
          <label class="field-label" for="cpickerHexInp">Hex color</label>
          <input type="text" id="cpickerHexInp" class="field-input mono" value="${escHtml(hexText)}" placeholder="#20BF91" maxlength="9" />
          <div id="cpickerErr" class="field-error hidden"></div>
        </div>
      </div>
      <div id="cpickerContrast" class="cpicker-contrast"></div>
      <div class="dlg-actions">
        <button type="button" class="btn-secondary" id="cpickerCancel">Cancel</button>
        <button type="button" class="btn-primary" id="cpickerApply">Apply color</button>
      </div>
    `, (card, close) => {
      const svCanvas = card.querySelector("#svPadCanvas");
      const svCtx = svCanvas.getContext("2d");
      const svThumb = card.querySelector("#svThumb");
      const hueCanvas = card.querySelector("#hueBarCanvas");
      const hueCtx = hueCanvas.getContext("2d");
      const hueThumb = card.querySelector("#hueThumb");
      const swatch = card.querySelector("#cpickerSwatch");
      const hexInp = card.querySelector("#cpickerHexInp");
      const errEl = card.querySelector("#cpickerErr");
      const contrastEl = card.querySelector("#cpickerContrast");
      const applyBtn = card.querySelector("#cpickerApply");

      const hg = hueCtx.createLinearGradient(0, 0, hueCanvas.width, 0);
      [[0, "#FF0000"], [1 / 6, "#FFFF00"], [2 / 6, "#00FF00"], [3 / 6, "#00FFFF"], [4 / 6, "#0000FF"], [5 / 6, "#FF00FF"], [1, "#FF0000"]]
        .forEach(([stop, col]) => hg.addColorStop(stop, col));
      hueCtx.fillStyle = hg;
      hueCtx.fillRect(0, 0, hueCanvas.width, hueCanvas.height);

      const drawSvPad = () => {
        svCtx.fillStyle = TE.hsvToHex(hue, 1, 1);
        svCtx.fillRect(0, 0, svCanvas.width, svCanvas.height);
        const wGrad = svCtx.createLinearGradient(0, 0, svCanvas.width, 0);
        wGrad.addColorStop(0, "rgba(255,255,255,1)");
        wGrad.addColorStop(1, "rgba(255,255,255,0)");
        svCtx.fillStyle = wGrad;
        svCtx.fillRect(0, 0, svCanvas.width, svCanvas.height);
        const bGrad = svCtx.createLinearGradient(0, 0, 0, svCanvas.height);
        bGrad.addColorStop(0, "rgba(0,0,0,0)");
        bGrad.addColorStop(1, "rgba(0,0,0,1)");
        svCtx.fillStyle = bGrad;
        svCtx.fillRect(0, 0, svCanvas.width, svCanvas.height);
      };

      const syncReadout = (updateInput = true) => {
        const rawHex = TE.hsvToHex(hue, sat, val);
        const tuned = TE.deriveAccessibleAccent(rawHex, isDark, surfaceHex);
        const onCol = TE.bestOnColor(tuned);
        const btnRatio = TE.contrastRatio(onCol, tuned);
        const surfRatio = TE.contrastRatio(tuned, surfaceHex);

        const padRect = svCanvas.getBoundingClientRect();
        const pw = padRect.width || 420;
        const ph = padRect.height || 186;
        svThumb.style.left = `${Math.max(10, Math.min(pw - 10, sat * pw))}px`;
        svThumb.style.top = `${Math.max(10, Math.min(ph - 10, (1 - val) * ph))}px`;
        svThumb.style.background = rawHex;

        const hueRect = hueCanvas.getBoundingClientRect();
        const hw = hueRect.width || 420;
        hueThumb.style.left = `${Math.max(10, Math.min(hw - 10, (hue / 360) * hw))}px`;
        hueThumb.style.background = TE.hsvToHex(hue, 1, 1);

        swatch.style.background = tuned;
        swatch.style.color = onCol;
        contrastEl.textContent = `Contrast: ${btnRatio.toFixed(1)}:1 button · ${surfRatio.toFixed(1)}:1 on surface (auto-tuned)`;
        contrastEl.style.color = btnRatio >= 4.5 && surfRatio >= 3.0 ? "var(--success)" : "var(--warning)";

        if (updateInput) {
          hexText = rawHex;
          hexInp.value = rawHex;
          errEl.classList.add("hidden");
          applyBtn.disabled = false;
        }
        applyBtn.style.background = tuned;
        applyBtn.style.borderColor = tuned;
        applyBtn.style.color = onCol;
      };

      drawSvPad();
      syncReadout(true);

      const bindDrag = (targetEl, onMove) => {
        const handle = (clientX, clientY) => {
          const r = targetEl.getBoundingClientRect();
          onMove(Math.max(0, Math.min(1, (clientX - r.left) / r.width)), Math.max(0, Math.min(1, (clientY - r.top) / r.height)));
        };
        targetEl.onpointerdown = (e) => { targetEl.setPointerCapture(e.pointerId); handle(e.clientX, e.clientY); };
        targetEl.onpointermove = (e) => { if (e.buttons === 1) handle(e.clientX, e.clientY); };
      };
      bindDrag(svCanvas, (nx, ny) => { sat = nx; val = 1 - ny; syncReadout(true); });
      bindDrag(hueCanvas, (nx) => { hue = nx * 359.9; drawSvPad(); syncReadout(true); });

      hexInp.oninput = () => {
        hexText = hexInp.value;
        const err = TE.validateHexError(hexText);
        if (err) {
          errEl.textContent = err;
          errEl.classList.remove("hidden");
          applyBtn.disabled = true;
        } else {
          errEl.classList.add("hidden");
          applyBtn.disabled = false;
          [hue, sat, val] = TE.hexToHsv(TE.parseHexColor(hexText));
          drawSvPad();
          syncReadout(false);
        }
      };

      card.querySelector("#cpickerCancel").onclick = close;
      applyBtn.onclick = () => {
        const parsed = TE.parseHexColor(hexText);
        if (!parsed) return;
        close();
        onApply(parsed);
      };
    });
  }

  function renderAppearanceSection(container, rerender) {
    const s = deps.getSettings();
    const winAccent = deps.getWindowsAccentHex();
    const presets = TE.getPresets();
    const src = (s.accentSource || "preset").toLowerCase();
    const activePresetId = TE.presetOrDefault(s.presetAccentId).id;
    const effectiveTheme = deps.getEffectiveTheme();
    const activeLabel = TE.getActiveAccentLabel(s, winAccent);

    container.innerHTML = `
      <div class="appearance-stack">
        <section class="ap-card ap-preview-card" aria-label="Live theme preview">
          <div class="ap-preview-head">
            <span class="ap-preview-label">Live preview</span>
            <span class="ap-active-pill"><span class="ap-pill-dot"></span>Active tab</span>
          </div>
          <div class="ap-preview-controls">
            <span class="ap-btn-primary">Primary action</span>
            <span class="ap-btn-secondary">Secondary</span>
            <span class="ap-icon-tile">${iconSvg("file", 16, "currentColor")}</span>
          </div>
          <div class="ap-progress-track"><div class="ap-progress-fill"></div></div>
          <div class="ap-preview-bar">
            <span class="ap-nav-pill">${iconSvg("home", 13, "currentColor")} Home</span>
            <span class="ap-text-primary">Primary text</span>
            <span class="ap-text-muted">Muted metadata</span>
          </div>
        </section>

        <section class="settings-group">
          <div class="setting-row">
            <div><div class="setting-label">Theme mode</div><div class="setting-desc">Matches layout and hierarchy across light and dark modes.</div></div>
            <div class="ap-mode-inline" role="group" aria-label="Theme mode">
              ${[["system", "System"], ["light", "Light"], ["dark", "Dark"], ["high-contrast", "High contrast"]].map(([val, lbl]) => `
                <button type="button" class="ap-mode-chip ${(s.themeMode || "dark") === val ? "active" : ""}" data-thememode="${val}">${lbl}</button>
              `).join("")}
            </div>
          </div>

          <div class="setting-row">
            <div style="flex:1;">
              <div class="setting-label">Use Windows accent color</div>
              <div class="setting-desc">${winAccent ? `Matches your Windows color (${escHtml(winAccent)}).` : "Unavailable on this system — falls back to Emerald."}</div>
            </div>
            <label class="prism-switch"><input type="checkbox" id="apSysAccentChk" ${src === "system" ? "checked" : ""} /><span class="prism-switch-track"><span class="prism-switch-thumb"></span></span></label>
          </div>

          <div class="setting-row col">
            <div class="ap-accent-head" style="width:100%;">
              <div class="setting-label">Accent color</div>
              <span class="ap-accent-name">${escHtml(activeLabel)}</span>
            </div>
            <div class="ap-swatch-row" role="radiogroup" aria-label="Accent color presets">
              ${presets.map((p) => {
                const selected = src === "preset" && activePresetId === p.id;
                const checkColor = TE.bestOnColor(p.hex);
                return `
                  <button type="button" class="ap-swatch-btn ${selected ? "selected" : ""}" data-preset="${escHtml(p.id)}" title="${escHtml(p.name)} (${escHtml(p.hex)})" aria-label="${escHtml(p.name)}" aria-checked="${selected ? "true" : "false"}" role="radio">
                    <span class="ap-swatch-circle" style="background:${escHtml(p.hex)};">${selected ? iconSvg("check", 14, checkColor) : ""}</span>
                    <span class="ap-swatch-lbl">${escHtml(p.name)}</span>
                  </button>
                `;
              }).join("")}
            </div>
            <div class="ap-custom-row">
              <button type="button" class="btn-secondary ${src === "custom" ? "is-accent" : ""}" id="apCustomColorBtn">
                <span class="ap-custom-dot" style="background:${escHtml(TE.parseHexColor(s.customAccentHex) || TE.DEFAULT_ACCENT_HEX)};"></span>
                ${iconSvg("eyedropper", 14, "currentColor")}
                <span>${src === "custom" ? `Custom (${escHtml(TE.parseHexColor(s.customAccentHex))})` : "Custom color…"}</span>
              </button>
              <button type="button" class="btn-secondary" id="apResetAppearanceBtn">${iconSvg("colorReset", 14, "currentColor")} Reset to defaults</button>
            </div>
          </div>

          <div class="setting-row">
            <div><div class="setting-label">Interface density</div><div class="setting-desc">Tighter spacing fits more files and tools on smaller displays.</div></div>
            <select id="apDensity" class="field-input compact-select">
              <option value="comfortable" ${(s.density || "comfortable") === "comfortable" ? "selected" : ""}>Comfortable</option>
              <option value="compact" ${s.density === "compact" ? "selected" : ""}>Compact</option>
            </select>
          </div>

          <div class="setting-row">
            <div><div class="setting-label">Reduce motion</div><div class="setting-desc">Turns off optional interface transitions and animations.</div></div>
            <label class="prism-switch"><input type="checkbox" id="apMotionChk" ${s.reducedMotion ? "checked" : ""} /><span class="prism-switch-track"><span class="prism-switch-thumb"></span></span></label>
          </div>
        </section>
      </div>
    `;

    container.querySelectorAll("[data-thememode]").forEach((btn) => {
      btn.onclick = () => { deps.applyThemeMode(btn.dataset.thememode); rerender(); };
    });
    container.querySelector("#apSysAccentChk").onchange = async (e) => {
      let nextWin = deps.getWindowsAccentHex();
      if (e.target.checked && !nextWin) {
        nextWin = (await call("getSystemAccentColor")) || "";
        if (nextWin) deps.setWindowsAccentHex(nextWin);
      }
      await deps.applyAccentSelection({ accentSource: e.target.checked ? "system" : "preset" });
      rerender();
    };
    container.querySelectorAll("[data-preset]").forEach((btn) => {
      btn.onclick = async () => {
        await deps.applyAccentSelection({ accentSource: "preset", presetAccentId: btn.dataset.preset });
        rerender();
      };
    });
    container.querySelector("#apCustomColorBtn").onclick = () => {
      openCustomColorPicker(s.customAccentHex || TE.DEFAULT_ACCENT_HEX, effectiveTheme, async (chosenHex) => {
        await deps.applyAccentSelection({ accentSource: "custom", customAccentHex: chosenHex });
        toast(`Accent updated to ${chosenHex}.`, "success");
        rerender();
      });
    };
    container.querySelector("#apResetAppearanceBtn").onclick = async () => {
      const updated = await call("resetAppearance");
      if (updated) deps.onAppearanceReset(updated);
      toast("Appearance reset to dark Emerald defaults.", "success");
      rerender();
    };
    container.querySelector("#apDensity").onchange = (e) => {
      deps.applyDensity(e.target.value);
      deps.updateSettingsLocal({ density: e.target.value });
      call("updateSettings", JSON.stringify({ density: e.target.value })).catch(() => {});
    };
    container.querySelector("#apMotionChk").onchange = (e) => {
      deps.applyReducedMotion(e.target.checked);
      deps.updateSettingsLocal({ reducedMotion: e.target.checked });
      call("updateSettings", JSON.stringify({ reducedMotion: e.target.checked })).catch(() => {});
    };
  }

  /* ======================================================================
     7. GLOBAL COMMAND PALETTE (Ctrl+K — Tools, Synonyms, Files, Screens)
     ====================================================================== */
  function openUniversalSearch() {
    const modal = document.getElementById("commandPaletteModal");
    const inp = document.getElementById("cpInput");
    const resEl = document.getElementById("cpResults");
    modal.classList.remove("hidden");
    inp.value = "";
    inp.placeholder = "Search tools, files, settings or shortcuts…";
    let selIdx = 0;

    // Lazily populate output files so Ctrl+K always finds them even before visiting My files.
    if (!cachedFiles.length) {
      call("getAccessibleFiles").then((res) => {
        if (res && Array.isArray(res.files)) {
          cachedFiles = res.files;
          if (!modal.classList.contains("hidden") && inp.value.trim()) draw();
        } else if (Array.isArray(res)) {
          cachedFiles = res;
          if (!modal.classList.contains("hidden") && inp.value.trim()) draw();
        }
      }).catch(() => {});
    }

    const suggestions = ["Make a PDF smaller", "Combine documents", "Remove a page", "Add a signature", "Export as an image"];
    const commands = [
      { name: "Open a document…", sub: "Browse PDF or image files", cat: "Command", key: "Ctrl+O", icon: "folder", run: () => deps.openDirectPdf() },
      { name: "Create new PDF", sub: "Start a blank document", cat: "Command", key: "Ctrl+N", icon: "blankPage", run: () => deps.createBlankPdf() },
      { name: "Print active document…", sub: "Open Windows print dialog", cat: "Command", key: "Ctrl+P", icon: "print", run: () => deps.printActive() },
      { name: "Go to Home", sub: "Open dashboard", cat: "Screen", key: "", icon: "home", run: () => deps.navigateHub("home") },
      { name: "Go to All tools", sub: "Browse all 43 PDF tools", cat: "Screen", key: "", icon: "grid", run: () => deps.navigateHub("tools") },
      { name: "Go to My files", sub: "View recent and output files", cat: "Screen", key: "", icon: "folder", run: () => deps.navigateHub("files") },
      { name: "Go to History", sub: "View completed operations", cat: "Screen", key: "", icon: "history", run: () => deps.navigateHub("history") },
      { name: "Appearance settings", sub: "Theme, accent color, density and motion", cat: "Settings", key: "", icon: "palette", run: () => deps.navigateHub("settings", "appearance") },
      { name: "Keyboard shortcuts", sub: "View all desktop shortcuts", cat: "Settings", key: "", icon: "keyboard", run: () => deps.navigateHub("settings", "shortcuts") },
    ];

    function buildDocMatches(q) {
      const lower = q.toLowerCase();
      const map = new Map();
      [...(deps.getRecents() || []), ...cachedFiles].forEach((d) => {
        if (d.path && !map.has(d.path.toLowerCase())) map.set(d.path.toLowerCase(), d);
      });
      return [...map.values()].filter((d) => (d.name || "").toLowerCase().includes(lower)).slice(0, 6);
    }

    function draw() {
      const q = inp.value.trim();
      const recentSearches = deps.getSettings().recentSearches || [];
      const flatActions = [];

      const renderRow = (title, sub, iconName, rightBadge, action) => {
        const idx = flatActions.length;
        flatActions.push(action);
        return `
          <button type="button" class="cp-item ${idx === selIdx ? "active" : ""}" data-cpidx="${idx}">
            <div class="cp-item-left">
              <span class="cp-icon-badge">${iconSvg(iconName, 15, "currentColor")}</span>
              <div style="min-width:0;">
                <div class="cp-item-title">${escHtml(title)}</div>
                <div class="cp-item-sub">${escHtml(sub)}</div>
              </div>
            </div>
            ${rightBadge ? `<span class="cp-right-meta">${rightBadge}</span>` : ""}
          </button>
        `;
      };

      let html = "";
      if (!q) {
        if (recentSearches.length) {
          html += `<div class="cp-section-head"><span>Recent searches</span><button type="button" class="hub-link-btn" id="cpClearRecent" style="font-size:11px;">Clear</button></div>`;
          html += `<div class="cp-chip-row">${recentSearches.map((rs) => `<button type="button" class="chip-btn" data-cp-q="${escHtml(rs)}">${escHtml(rs)}</button>`).join("")}</div>`;
        }
        html += `<div class="cp-section-head"><span>Try asking for</span></div>`;
        html += `<div class="cp-chip-row">${suggestions.map((sg) => `<button type="button" class="chip-btn" data-cp-q="${escHtml(sg)}">${escHtml(sg)}</button>`).join("")}</div>`;
        html += `<div class="cp-section-head"><span>Commands and screens</span></div>`;
        html += commands.slice(0, 7).map((c) => renderRow(c.name, c.sub, c.icon, c.key ? `<kbd>${escHtml(c.key)}</kbd>` : escHtml(c.cat), c.run)).join("");
      } else {
        const lower = q.toLowerCase();
        const toolMatches = scoreTools(deps.getTools(), q).slice(0, 8);
        const docMatches = buildDocMatches(q);
        const cmdMatches = commands.filter((c) => c.name.toLowerCase().includes(lower) || c.sub.toLowerCase().includes(lower));
        if (!toolMatches.length && !docMatches.length && !cmdMatches.length) {
          resEl.innerHTML = `<div class="cp-empty">No matching tools, files, or commands for "${escHtml(q)}".</div>`;
          return;
        }
        if (toolMatches.length) {
          html += `<div class="cp-section-head"><span>Tools (${toolMatches.length})</span></div>`;
          html += toolMatches.map((t) => renderRow(t.name, t.quickSubtitle || t.subtitle, t.icon, escHtml(t.formatTag || "Tool"), async () => {
            const rs = await call("recordRecentSearch", q);
            deps.updateSettingsLocal({ recentSearches: rs });
            deps.launchTool(t.id);
          })).join("");
        }
        if (docMatches.length) {
          html += `<div class="cp-section-head"><span>Recent files (${docMatches.length})</span></div>`;
          html += docMatches.map((d) => renderRow(middleTruncate(d.name, 42), formatMetaLine(d) || parentFolder(d.path), "file", "File", async () => {
            const rs = await call("recordRecentSearch", q);
            deps.updateSettingsLocal({ recentSearches: rs });
            openDocumentRow(d.path);
          })).join("");
        }
        if (cmdMatches.length) {
          html += `<div class="cp-section-head"><span>Commands and settings</span></div>`;
          html += cmdMatches.map((c) => renderRow(c.name, c.sub, c.icon, c.key ? `<kbd>${escHtml(c.key)}</kbd>` : escHtml(c.cat), c.run)).join("");
        }
      }

      resEl.innerHTML = html;
      const clr = resEl.querySelector("#cpClearRecent");
      if (clr) clr.onclick = async () => { const empty = await call("clearRecentSearches"); deps.updateSettingsLocal({ recentSearches: empty }); draw(); };
      resEl.querySelectorAll("[data-cp-q]").forEach((b) => { b.onclick = () => { inp.value = b.dataset.cpQ; selIdx = 0; draw(); inp.focus(); }; });
      selIdx = Math.max(0, Math.min(selIdx, Math.max(0, flatActions.length - 1)));
      resEl.querySelectorAll("[data-cpidx]").forEach((b) => {
        const i = Number(b.dataset.cpidx);
        b.classList.toggle("active", i === selIdx);
        b.onclick = () => { modal.classList.add("hidden"); if (flatActions[i]) flatActions[i](); };
      });
    }

    inp.oninput = () => { selIdx = 0; draw(); };
    inp.onkeydown = (e) => {
      const items = resEl.querySelectorAll(".cp-item");
      if (e.key === "ArrowDown") { e.preventDefault(); selIdx = Math.min(items.length - 1, selIdx + 1); draw(); }
      else if (e.key === "ArrowUp") { e.preventDefault(); selIdx = Math.max(0, selIdx - 1); draw(); }
      else if (e.key === "Enter" && items[selIdx]) { e.preventDefault(); items[selIdx].click(); }
      else if (e.key === "Escape") modal.classList.add("hidden");
    };

    draw();
    setTimeout(() => inp.focus(), 16);
  }

  return {
    init: (d) => {
      deps = d;
      window.addEventListener("resize", () => {
        if (lastShellEl && !lastShellEl.classList.contains("hidden")) {
          const layout = lastShellEl.querySelector(".hub-layout");
          if (layout) layout.classList.toggle("rail-collapsed", isEffectivelyCollapsed());
        }
      });
    },
    renderHub,
    openUniversalSearch,
    renderAppearanceSection,
    getActiveNav: () => activeNav,
  };
})();
