/* PrismPDF Studio — Multi-Tab Fluent Shell Controller, System Theme Follow,
   Unsaved-Changes Guard, Print/Shortcuts, Command Palette & GitHub Updater */

(() => {
  const {
    call,
    onFilesDropped,
    onOpenFileRequested,
    onWindowStateChanged,
    onWindowActiveChanged,
    onUpdateProgress,
    onUpdateCheckResult,
    onUpdateDownloadResult,
    onCloseRequested,
    toast,
    showModal,
    fmtBytes,
    escHtml,
  } = window.PrismClient;
  const { iconSvg } = window.PrismCatalogUI;

  const appState = {
    version: "1.1.0",
    defaultRepo: "",
    categories: [],
    tools: [],
    toolMap: {},
    history: [],
    settings: {
      theme: "light",
      themeMode: "system", // system | light | dark | high-contrast
      reducedMotion: false,
      githubRepo: "",
      githubToken: "",
      autoCheckUpdates: true,
      includePrerelease: false,
    },
    capabilities: {},
    activeCategory: "popular",
    searchQuery: "",
    tabs: [], // [{ id, type: 'home'|'tool', toolId, title, filePath, dirty, el, cleanup, onSave, onPrint }]
    activeTabId: "tab_home",
    updateStatus: {
      checking: false,
      downloading: false,
      result: null,
      downloaded: null,
      progressPct: 0,
      progressMsg: "",
    },
  };

  let tabCounter = 1;
  let activeUpdateModalRef = null;
  let silentStartupCheck = false;

  const viewport = document.getElementById("mainViewport");
  const tabStrip = document.getElementById("tabStrip");
  const darkMql = window.matchMedia("(prefers-color-scheme: dark)");
  const hcMql = window.matchMedia("(forced-colors: active)");

  function getToolById(id) {
    return appState.toolMap[id] || null;
  }

  function getActiveTab() {
    return appState.tabs.find((t) => t.id === appState.activeTabId) || null;
  }

  function syncCloseGuard() {
    const anyDirty = appState.tabs.some((t) => t.dirty);
    call("setCloseGuard", anyDirty).catch(() => {});
  }

  function resolveEffectiveTheme(mode) {
    if (mode === "high-contrast") return "high-contrast";
    if (mode === "dark") return "dark";
    if (mode === "light") return "light";
    if (hcMql.matches) return "high-contrast";
    return darkMql.matches ? "dark" : "light";
  }

  function applyThemeMode(mode, persist = true) {
    const valid = ["system", "light", "dark", "high-contrast"].includes(mode) ? mode : "system";
    appState.settings.themeMode = valid;
    const effective = resolveEffectiveTheme(valid);
    appState.settings.theme = effective;
    document.documentElement.setAttribute("data-theme", effective);
    if (persist) {
      call("updateSettings", JSON.stringify({ themeMode: valid, theme: effective }));
      call("setTheme", effective);
    }
  }

  function applyReducedMotion(enabled) {
    appState.settings.reducedMotion = Boolean(enabled);
    document.documentElement.setAttribute("data-reduced-motion", enabled ? "true" : "false");
  }

  function setMaximizedIcon(maximized) {
    const icon = document.getElementById("winMaxIcon");
    const btn = document.getElementById("btnMax");
    if (!icon || !btn) return;
    if (maximized) {
      btn.title = "Restore Down";
      icon.innerHTML = `<rect x="1.5" y="3.5" width="7" height="7" rx="0.4"/><path d="M3.5 3.5V1.8h7v7H8.5"/>`;
    } else {
      btn.title = "Maximize";
      icon.innerHTML = `<rect x="1.5" y="1.5" width="9" height="9" rx="0.5"/>`;
    }
  }

  function refreshUpdateBadge() {
    const badge = document.getElementById("btnUpdateIndicator");
    const txt = document.getElementById("btnUpdateText");
    if (!badge || !txt) return;
    const res = appState.updateStatus.result;
    if (res && res.ok && res.updateAvailable) {
      badge.classList.remove("hidden");
      txt.textContent = `v${res.latestVersion}`;
      badge.title = `PrismPDF Studio v${res.latestVersion} available — click to install`;
    } else {
      badge.classList.add("hidden");
    }
  }

  /* ======================================================================
     Document Tab Manager (Keeps DOM alive per tab — instant switch & state)
     ====================================================================== */
  function renderTabStrip() {
    tabStrip.innerHTML = "";
    appState.tabs.forEach((tab) => {
      const btn = document.createElement("div");
      btn.className = `tab-item ${tab.id === appState.activeTabId ? "active" : ""}`;
      btn.setAttribute("role", "tab");
      btn.setAttribute("aria-selected", tab.id === appState.activeTabId ? "true" : "false");
      btn.setAttribute("tabindex", tab.id === appState.activeTabId ? "0" : "-1");
      btn.title = tab.filePath || tab.title;

      const iconName = tab.type === "home" ? "home" : (tab.toolIcon || "file");
      btn.innerHTML = `
        ${iconSvg(iconName, 14, "currentColor")}
        ${tab.dirty ? `<span class="tab-dirty-dot" title="Unsaved changes" aria-label="Unsaved changes"></span>` : ""}
        <span class="tab-item-title">${escHtml(tab.title)}</span>
        ${tab.type !== "home" ? `<button type="button" class="tab-close-btn" title="Close tab (Ctrl+W)" aria-label="Close ${escHtml(tab.title)}">${iconSvg("x", 12, "currentColor")}</button>` : ""}
      `;

      btn.onclick = (e) => {
        if (e.target.closest(".tab-close-btn")) return;
        activateTab(tab.id);
      };
      btn.onauxclick = (e) => {
        if (e.button === 1 && tab.type !== "home") {
          e.preventDefault();
          requestCloseTab(tab.id);
        }
      };
      btn.onkeydown = (e) => {
        if (e.key === "Enter" || e.key === " ") { e.preventDefault(); activateTab(tab.id); }
      };
      const closeBtn = btn.querySelector(".tab-close-btn");
      if (closeBtn) {
        closeBtn.onclick = (e) => {
          e.stopPropagation();
          requestCloseTab(tab.id);
        };
      }
      tabStrip.appendChild(btn);
    });
  }

  function activateTab(tabId) {
    const found = appState.tabs.find((t) => t.id === tabId);
    if (!found) return;
    appState.activeTabId = tabId;
    appState.tabs.forEach((t) => {
      if (t.el) t.el.classList.toggle("hidden", t.id !== tabId);
    });
    renderTabStrip();
  }

  function updateTabMeta(tabId, patch) {
    const tab = appState.tabs.find((t) => t.id === tabId);
    if (!tab) return;
    Object.assign(tab, patch);
    renderTabStrip();
    syncCloseGuard();
  }

  function promptUnsaved(title, message, onSave, onDiscard) {
    showModal(`
      <h3 style="margin:0 0 8px;font-size:16px;font-weight:600;">${escHtml(title)}</h3>
      <p style="margin:0 0 16px;color:var(--text-secondary);font-size:14px;">${escHtml(message)}</p>
      <div style="display:flex;justify-content:flex-end;gap:8px;flex-wrap:wrap;">
        <button class="btn-secondary" id="unsCancel">Cancel</button>
        <button class="btn-secondary btn-danger" id="unsDiscard">Don't save</button>
        ${onSave ? `<button class="btn-primary" id="unsSave">Save</button>` : ""}
      </div>
    `, (card, close) => {
      card.querySelector("#unsCancel").onclick = close;
      card.querySelector("#unsDiscard").onclick = () => { close(); onDiscard(); };
      const sBtn = card.querySelector("#unsSave");
      if (sBtn) sBtn.onclick = () => { close(); onSave(); };
    });
  }

  function finishCloseTab(tabId) {
    const idx = appState.tabs.findIndex((t) => t.id === tabId);
    if (idx === -1 || appState.tabs[idx].type === "home") return;
    const [tab] = appState.tabs.splice(idx, 1);
    if (typeof tab.cleanup === "function") tab.cleanup();
    if (tab.filePath) call("releaseDocument", tab.filePath).catch(() => {});
    if (tab.el) tab.el.remove();
    if (appState.activeTabId === tabId) {
      const next = appState.tabs[Math.max(0, idx - 1)] || appState.tabs[0];
      activateTab(next.id);
    } else {
      renderTabStrip();
    }
    syncCloseGuard();
  }

  function requestCloseTab(tabId) {
    const tab = appState.tabs.find((t) => t.id === tabId);
    if (!tab || tab.type === "home") return;
    if (tab.dirty) {
      promptUnsaved(
        `Save changes to ${tab.title}?`,
        "You have unsaved edits in this tab. Closing without saving will discard them.",
        typeof tab.onSave === "function" ? () => tab.onSave() : null,
        () => finishCloseTab(tabId)
      );
      return;
    }
    finishCloseTab(tabId);
  }

  function cycleTab(dir = 1) {
    if (appState.tabs.length < 2) return;
    const idx = appState.tabs.findIndex((t) => t.id === appState.activeTabId);
    const next = appState.tabs[(idx + dir + appState.tabs.length) % appState.tabs.length];
    activateTab(next.id);
  }

  function goHome() {
    let home = appState.tabs.find((t) => t.id === "tab_home");
    if (!home) {
      const el = document.createElement("div");
      el.className = "tab-pane";
      viewport.appendChild(el);
      home = { id: "tab_home", type: "home", title: "Home", dirty: false, el };
      appState.tabs.unshift(home);
    }
    activateTab("tab_home");
    renderDashboard(home.el);
  }

  function launchTool(toolId, initialFiles = []) {
    const tool = getToolById(toolId);
    if (!tool) return;

    // Deduplicate if opening the exact same single PDF already open in an editor tab
    const firstFile = initialFiles[0];
    if (firstFile && firstFile.path && tool.workspace === "editor") {
      const existing = appState.tabs.find((t) => t.filePath === firstFile.path && t.toolId === "pdf-editor");
      if (existing) {
        activateTab(existing.id);
        return;
      }
    }

    const tabId = `tab_${tabCounter++}`;
    const el = document.createElement("div");
    el.className = "tab-pane";
    viewport.appendChild(el);

    const tab = {
      id: tabId,
      type: "tool",
      toolId: tool.id,
      toolIcon: tool.icon,
      title: firstFile?.name || tool.name,
      filePath: firstFile?.path || "",
      dirty: false,
      el,
      cleanup: null,
      onSave: null,
      onPrint: null,
    };
    appState.tabs.push(tab);
    activateTab(tabId);

    window.PrismRunner.openTool(el, tool, {
      tabId,
      initialFiles,
      goHome: () => requestCloseTab(tabId),
      launchTool,
      getToolById,
      getHistory: () => appState.history,
      setHistory: (h) => {
        appState.history = h;
        const home = appState.tabs.find((t) => t.id === "tab_home");
        if (home) renderDashboard(home.el);
      },
      updateTab: (patch) => updateTabMeta(tabId, patch),
      isActiveTab: () => appState.activeTabId === tabId,
    });
  }

  async function openDirectPdf() {
    const paths = await call("pickFiles", "pdf", false);
    if (!paths || !paths.length) return;
    const ins = await call("inspectFiles", JSON.stringify(paths));
    const valid = ins.filter((x) => !x.error);
    if (ins.some((x) => x.error)) {
      const err = ins.find((x) => x.error);
      toast(`Could not open ${err.name}: ${err.error}. Check that the file is a valid PDF.`, "error", 5000);
    }
    if (valid.length) launchTool("pdf-editor", [valid[0]]);
  }

  /* ======================================================================
     Quiet Fluent Home Screen (Open, Drag-and-Drop, Recent Files, 43 Tools)
     ====================================================================== */
  function renderDashboard(el) {
    const cat = appState.activeCategory;
    const quickTabs = [
      { id: "popular", label: "Common" },
      { id: "all", label: `All (${appState.tools.length})` },
      { id: "edit_sign", label: "Edit & Sign" },
      { id: "merge", label: "Merge" },
      { id: "split", label: "Split" },
    ];
    const allCats = [
      { id: "popular", label: "Common" },
      { id: "all", label: `All tools (${appState.tools.length})` },
      ...appState.categories.filter((c) => c.id !== "popular"),
    ];

    el.innerHTML = `
      <div class="home-container">
        <section class="home-top">
          <div class="home-primary-card">
            <h1 class="home-title">PrismPDF Studio</h1>
            <p class="home-sub">Open a PDF to view, annotate, edit text in place, sign, or organize pages locally.</p>
            <div class="home-actions">
              <button class="btn-primary" id="heroOpenBtn">${iconSvg("folder", 16, "currentColor")} Open file</button>
              <button class="btn-secondary" id="heroBlankBtn">${iconSvg("blankPage", 16, "currentColor")} Blank PDF</button>
              <button class="btn-secondary" id="heroMergeBtn">${iconSvg("merge", 16, "currentColor")} Merge</button>
            </div>
            <div class="home-hints">
              <span><kbd>Ctrl+O</kbd> Open</span>
              <span><kbd>Ctrl+K</kbd> Tools</span>
              <span><kbd>Ctrl+S</kbd> Save</span>
              <span><kbd>Ctrl+P</kbd> Print</span>
              <span><kbd>Ctrl+Tab</kbd> Tabs</span>
            </div>
          </div>

          <button class="home-drop-zone" id="heroDropSlot" type="button" aria-label="Drop PDF, image, Word, or HTML file to open">
            ${iconSvg("upload", 24, "var(--accent)")}
            <div class="home-drop-title">Drop files here</div>
            <div class="home-drop-sub">PDF, images, Word, or HTML · offline only</div>
          </button>
        </section>

        ${appState.history.length ? `
          <section class="recent-panel" aria-label="Recent files">
            <div class="panel-header-row">
              <span>Recent files</span>
              <button class="btn-ghost" id="dashClearHist" style="height:24px;">Clear</button>
            </div>
            <div>
              ${appState.history.slice(0, 6).map((h) => `
                <button class="ledger-row" data-recent="${escHtml(h.primaryOutput)}">
                  <div class="ledger-row-name">
                    ${iconSvg("file", 16, "var(--text-muted)")}
                    <span>${escHtml(h.primaryName)}</span>
                  </div>
                  <span class="ledger-row-tool">${escHtml(h.toolName)}</span>
                </button>
              `).join("")}
            </div>
          </section>
        ` : ""}

        <section aria-label="PDF tools">
          <div class="shelf-bar">
            <div class="shelf-tabs" role="tablist" aria-label="Tool categories">
              ${quickTabs.map((c) => `
                <button class="tab-btn ${cat === c.id && !appState.searchQuery.trim() ? "active" : ""}" data-cat="${c.id}" role="tab" aria-selected="${cat === c.id ? "true" : "false"}">${escHtml(c.label)}</button>
              `).join("")}
            </div>
            <div class="shelf-controls">
              <select id="dashCatSelect" class="field-input shelf-select" aria-label="All tool categories">
                ${allCats.map((c) => `<option value="${c.id}" ${cat === c.id ? "selected" : ""}>${escHtml(c.label)}</option>`).join("")}
              </select>
              <input type="search" id="dashSearch" class="field-input shelf-search" placeholder="Filter tools…" value="${escHtml(appState.searchQuery)}" aria-label="Filter PDF tools" />
            </div>
          </div>
          <div id="dashToolsContainer" style="margin-top:12px;"></div>
        </section>
      </div>
    `;

    el.querySelector("#heroOpenBtn").onclick = openDirectPdf;
    el.querySelector("#heroDropSlot").onclick = openDirectPdf;
    el.querySelector("#heroBlankBtn").onclick = async () => {
      const info = await call("createBlankDocument", "A4");
      launchTool("pdf-editor", [info]);
    };
    el.querySelector("#heroMergeBtn").onclick = () => launchTool("merge-pdf");

    const clearBtn = el.querySelector("#dashClearHist");
    if (clearBtn) {
      clearBtn.onclick = async () => {
        appState.history = await call("clearHistory");
        renderDashboard(el);
      };
    }

    el.querySelectorAll("[data-recent]").forEach((b) => {
      b.onclick = async () => {
        const ins = await call("inspectFiles", JSON.stringify([b.dataset.recent]));
        if (ins.length && !ins[0].error) {
          if (ins[0].kind === "pdf") launchTool("pdf-editor", [ins[0]]);
          else call("openInExplorer", b.dataset.recent);
        } else {
          toast("File not found at that location. It may have been moved or deleted.", "error", 4500);
        }
      };
    });

    const syncCatUI = () => {
      const hasQ = Boolean(appState.searchQuery.trim());
      el.querySelectorAll("[data-cat]").forEach((x) => {
        const act = !hasQ && x.dataset.cat === appState.activeCategory;
        x.classList.toggle("active", act);
        x.setAttribute("aria-selected", act ? "true" : "false");
      });
      const sel = el.querySelector("#dashCatSelect");
      if (sel) sel.value = appState.activeCategory;
    };

    el.querySelectorAll("[data-cat]").forEach((b) => {
      b.onclick = () => {
        appState.activeCategory = b.dataset.cat;
        appState.searchQuery = "";
        const sInp = el.querySelector("#dashSearch");
        if (sInp) sInp.value = "";
        syncCatUI();
        renderFilteredToolsGrid(el);
      };
    });

    el.querySelector("#dashCatSelect").onchange = (e) => {
      appState.activeCategory = e.target.value;
      appState.searchQuery = "";
      const sInp = el.querySelector("#dashSearch");
      if (sInp) sInp.value = "";
      syncCatUI();
      renderFilteredToolsGrid(el);
    };

    el.querySelector("#dashSearch").oninput = (e) => {
      appState.searchQuery = e.target.value;
      syncCatUI();
      renderFilteredToolsGrid(el);
    };

    renderFilteredToolsGrid(el);
  }

  function renderFilteredToolsGrid(el) {
    const gridWrap = el.querySelector("#dashToolsContainer");
    if (!gridWrap) return;
    const q = appState.searchQuery.trim().toLowerCase();
    const cat = appState.activeCategory;
    const filtered = appState.tools.filter((t) => {
      const matchQuery = !q || t.name.toLowerCase().includes(q) || t.subtitle.toLowerCase().includes(q) || t.id.includes(q);
      if (!matchQuery) return false;
      if (q || cat === "all") return true;
      if (cat === "popular") return Boolean(t.popular);
      return t.category === cat;
    });

    gridWrap.innerHTML = "";
    if (!filtered.length) {
      gridWrap.innerHTML = `<div style="padding:32px;text-align:center;color:var(--text-muted);font-size:14px;">No tools match "${escHtml(appState.searchQuery)}". Clear the filter to see all ${appState.tools.length} tools.</div>`;
      return;
    }

    if (cat === "all" && !q) {
      appState.categories.filter((c) => c.id !== "popular").forEach((c) => {
        const items = filtered.filter((t) => t.category === c.id);
        if (!items.length) return;
        const h = document.createElement("div");
        h.className = "shelf-section-title";
        h.textContent = c.label;
        gridWrap.appendChild(h);
        gridWrap.appendChild(buildToolsGrid(items));
      });
    } else {
      gridWrap.appendChild(buildToolsGrid(filtered));
    }
  }

  function buildToolsGrid(tools) {
    const grid = document.createElement("div");
    grid.className = "tools-grid";
    tools.forEach((t) => {
      const tile = document.createElement("button");
      tile.className = "tool-tile";
      tile.type = "button";
      tile.innerHTML = `
        <div class="tool-tile-icon">${iconSvg(t.icon, 18, "currentColor")}</div>
        <div class="tool-tile-body">
          <div class="tool-tile-head">
            <h3>${escHtml(t.name)}</h3>
            ${t.batch ? `<span class="tool-batch-mark">Batch</span>` : ""}
          </div>
          <p>${escHtml(t.subtitle)}</p>
        </div>
      `;
      tile.onclick = () => launchTool(t.id);
      grid.appendChild(tile);
    });
    return grid;
  }

  /* ======================================================================
     Settings, Theme (System/Light/Dark/High Contrast) & GitHub Updater
     ====================================================================== */
  function openSettingsModal() {
    showModal(`<div id="settingsModalBody"></div>`, (card, closeFn) => {
      activeUpdateModalRef = { card, close: closeFn };
      renderSettingsModalBody(card, closeFn);
    });
    const backdrop = document.getElementById("appModal");
    const origClick = backdrop.onclick;
    backdrop.onclick = (e) => {
      if (e.target === backdrop) {
        activeUpdateModalRef = null;
        if (origClick) origClick(e);
      }
    };
  }

  function renderSettingsModalBody(card, closeFn) {
    const s = appState.settings;
    const st = appState.updateStatus;
    const res = st.result;
    const dl = st.downloaded;

    let statusHtml = "";
    if (st.checking) {
      statusHtml = `<div style="font-size:12px;color:var(--text-secondary);">Checking GitHub Releases…</div>`;
    } else if (st.downloading) {
      statusHtml = `
        <div style="font-size:12px;color:var(--text-primary);" id="updProgMsg">${escHtml(st.progressMsg || "Downloading update…")}</div>
        <div class="update-progress-track"><div class="update-progress-fill" style="width:${st.progressPct}%;"></div></div>
        <div style="display:flex;justify-content:space-between;align-items:center;font-size:12px;color:var(--text-muted);" class="tabular">
          <span id="updProgPct">${st.progressPct}%</span>
          <button class="btn-ghost btn-danger" id="updCancelBtn" style="height:24px;">Cancel</button>
        </div>
      `;
    } else if (dl && dl.ok) {
      statusHtml = `
        <div style="padding:12px;border-radius:4px;background:var(--success-soft);border:1px solid var(--success);font-size:12px;">
          <div style="font-weight:600;color:var(--success);display:flex;align-items:center;gap:8px;">
            ${iconSvg("checkCircle", 16, "var(--success)")} Ready to install in place (${dl.verified ? "SHA-256 verified" : "Downloaded"})
          </div>
          <div style="color:var(--text-secondary);margin-top:4px;" class="mono">
            ${escHtml(fmtBytes(dl.sizeBytes))} · ${escHtml((dl.sha256 || "").slice(0, 16))}…
          </div>
          <div style="margin-top:8px;">
            <button class="btn-primary" id="updInstallNowBtn">${iconSvg("refresh", 14, "currentColor")} Install &amp; Restart</button>
          </div>
        </div>
      `;
    } else if (res && !res.ok) {
      statusHtml = `
        <div style="padding:8px 12px;border-radius:4px;background:var(--surface-2);border:1px solid var(--border-subtle);font-size:12px;color:var(--text-secondary);">
          ${escHtml(res.error || "Update check failed. Verify the repository slug and internet connection.")}
        </div>
      `;
    } else if (res && res.ok && res.updateAvailable) {
      statusHtml = `
        <div style="padding:12px;border-radius:4px;background:var(--surface-active);border:1px solid var(--accent);font-size:12px;">
          <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;">
            <strong style="color:var(--accent);font-weight:600;">Update available: v${escHtml(res.latestVersion)}</strong>
            ${res.assetSize ? `<span class="tabular" style="color:var(--text-muted);">${fmtBytes(res.assetSize)}</span>` : ""}
          </div>
          ${res.notes ? `<pre style="margin:8px 0;padding:8px;max-height:112px;overflow:auto;background:var(--surface-input);border:1px solid var(--border-subtle);border-radius:4px;font-size:12px;white-space:pre-wrap;font-family:var(--font-sans);color:var(--text-secondary);">${escHtml(res.notes.slice(0, 1200))}</pre>` : ""}
          <div style="display:flex;flex-wrap:wrap;gap:8px;margin-top:8px;">
            ${res.hasInstaller
              ? `<button class="btn-primary" id="updDownloadBtn">${iconSvg("download", 14, "currentColor")} Download &amp; Verify</button>`
              : `<button class="btn-primary" id="updOpenRelBtn">${iconSvg("external", 14, "currentColor")} Open Release</button>`
            }
          </div>
        </div>
      `;
    } else if (res && res.ok && !res.updateAvailable) {
      statusHtml = `
        <div style="display:flex;align-items:center;gap:8px;font-size:12px;color:var(--success);">
          ${iconSvg("checkCircle", 16, "var(--success)")}
          <span>You are up to date (v${escHtml(appState.version)}).</span>
        </div>
      `;
    }

    card.innerHTML = `
      <div style="display:flex;align-items:center;justify-content:space-between;padding-bottom:12px;margin-bottom:16px;border-bottom:1px solid var(--border-subtle);">
        <div>
          <h3 style="margin:0;font-size:16px;font-weight:600;">Settings &amp; Updates</h3>
          <div style="font-size:12px;color:var(--text-muted);" class="tabular">PrismPDF Studio v${escHtml(appState.version)}</div>
        </div>
        <button class="chrome-icon-btn" id="setCloseBtn" title="Close (Esc)" aria-label="Close settings">${iconSvg("x", 16, "currentColor")}</button>
      </div>

      <div style="display:flex;flex-direction:column;gap:16px;">
        <section style="display:flex;flex-direction:column;gap:12px;">
          <div class="insp-title">Appearance &amp; Accessibility</div>
          <div style="display:flex;flex-wrap:wrap;gap:4px;" role="group" aria-label="Theme mode">
            ${[["system", "System"], ["light", "Light"], ["dark", "Dark"], ["high-contrast", "High contrast"]].map(([val, lbl]) => `
              <button type="button" class="pill-toggle ${(s.themeMode || "system") === val ? "active" : ""}" data-thememode="${val}">${lbl}</button>
            `).join("")}
          </div>
          <label class="checkbox-row" style="font-size:12px;">
            <input type="checkbox" id="setReducedMotionChk" ${s.reducedMotion ? "checked" : ""} /> Reduce motion and transitions
          </label>
          <div style="display:flex;align-items:center;justify-content:space-between;gap:12px;">
            <div style="min-width:0;">
              <div style="font-size:14px;">Default output folder</div>
              <div style="font-size:12px;color:var(--text-muted);overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escHtml(s.outputDir || "Documents\\PrismPDF Output")}</div>
            </div>
            <button class="btn-secondary" id="setPickOutBtn">${iconSvg("folder", 14, "currentColor")} Change…</button>
          </div>
        </section>

        <div style="height:1px;background:var(--border-subtle);"></div>

        <section style="display:flex;flex-direction:column;gap:12px;">
          <div class="insp-title">GitHub Releases updates</div>
          <div class="field-group">
            <label class="field-label" for="updRepoInput">GitHub repository (owner/repo or URL)</label>
            <div style="display:flex;gap:8px;">
              <input type="text" id="updRepoInput" class="field-input mono" style="font-size:12px;" value="${escHtml(s.githubRepo || appState.defaultRepo || "")}" placeholder="owner/repo" />
              <button class="btn-secondary" id="updCheckBtn" ${st.checking || st.downloading ? "disabled" : ""}>${iconSvg("refresh", 14, "currentColor")} Check</button>
            </div>
          </div>
          <div class="field-group">
            <label class="field-label" for="updTokenInput">Access token (optional, private repositories only)</label>
            <input type="password" id="updTokenInput" class="field-input mono" style="font-size:12px;" value="${escHtml(s.githubToken || "")}" placeholder="ghp_…" />
          </div>
          <div style="display:flex;flex-wrap:wrap;gap:16px;">
            <label class="checkbox-row" style="font-size:12px;"><input type="checkbox" id="updAutoChk" ${s.autoCheckUpdates !== false ? "checked" : ""} /> Check on startup</label>
            <label class="checkbox-row" style="font-size:12px;"><input type="checkbox" id="updPreChk" ${s.includePrerelease ? "checked" : ""} /> Include pre-releases</label>
          </div>
          <div id="updStatusArea">${statusHtml}</div>
          <div style="font-size:12px;color:var(--text-muted);">
            Push a tag such as <code class="mono">v1.2.0</code> to GitHub; the CI workflow builds and publishes the installer with SHA-256 verification for in-place updates.
          </div>
        </section>
      </div>
    `;

    card.querySelector("#setCloseBtn").onclick = () => { activeUpdateModalRef = null; closeFn(); };
    card.querySelectorAll("[data-thememode]").forEach((b) => {
      b.onclick = () => {
        applyThemeMode(b.dataset.thememode);
        renderSettingsModalBody(card, closeFn);
      };
    });
    card.querySelector("#setReducedMotionChk").onchange = async (e) => {
      applyReducedMotion(e.target.checked);
      await call("updateSettings", JSON.stringify({ reducedMotion: e.target.checked }));
    };
    card.querySelector("#setPickOutBtn").onclick = async () => {
      const folder = await call("pickOutputFolder");
      if (folder) {
        appState.settings.outputDir = folder;
        toast(`Output folder set to ${folder}`, "success");
        renderSettingsModalBody(card, closeFn);
      }
    };

    const persistUpdaterFields = async () => {
      const updated = await call("updateSettings", JSON.stringify({
        githubRepo: card.querySelector("#updRepoInput").value.trim(),
        githubToken: card.querySelector("#updTokenInput").value.trim(),
        autoCheckUpdates: card.querySelector("#updAutoChk").checked,
        includePrerelease: card.querySelector("#updPreChk").checked,
      }));
      if (updated && typeof updated === "object") appState.settings = updated;
    };
    card.querySelector("#updRepoInput").onchange = persistUpdaterFields;
    card.querySelector("#updTokenInput").onchange = persistUpdaterFields;
    card.querySelector("#updAutoChk").onchange = persistUpdaterFields;
    card.querySelector("#updPreChk").onchange = persistUpdaterFields;
    card.querySelector("#updCheckBtn").onclick = async () => {
      await persistUpdaterFields();
      silentStartupCheck = false;
      appState.updateStatus.checking = true;
      appState.updateStatus.downloaded = null;
      renderSettingsModalBody(card, closeFn);
      call("checkForUpdates", appState.settings.githubRepo || "");
    };
    const cancelBtn = card.querySelector("#updCancelBtn");
    if (cancelBtn) cancelBtn.onclick = () => call("cancelUpdateDownload");
    const dlBtn = card.querySelector("#updDownloadBtn");
    if (dlBtn && res) {
      dlBtn.onclick = () => {
        appState.updateStatus.downloading = true;
        appState.updateStatus.progressPct = 0;
        appState.updateStatus.progressMsg = "Starting download…";
        renderSettingsModalBody(card, closeFn);
        call("downloadUpdate", JSON.stringify(res));
      };
    }
    const openRelBtn = card.querySelector("#updOpenRelBtn");
    if (openRelBtn && res?.htmlUrl) openRelBtn.onclick = () => call("openUrl", res.htmlUrl);
    const instBtn = card.querySelector("#updInstallNowBtn");
    if (instBtn && dl?.path) {
      instBtn.onclick = async () => {
        const out = await call("installUpdate", dl.path);
        if (out && out.ok) {
          toast("Installing update and restarting…", "success");
          closeFn();
        } else {
          toast(out?.error || "Could not launch installer. Try running it manually from Updates.", "error");
        }
      };
    }
  }

  /* ======================================================================
     Command Palette (Ctrl+K)
     ====================================================================== */
  function openCommandPalette() {
    const modal = document.getElementById("commandPaletteModal");
    const inp = document.getElementById("cpInput");
    const resEl = document.getElementById("cpResults");
    modal.classList.remove("hidden");
    inp.value = "";
    let selIdx = 0;

    const extraCommands = [
      { id: "__open", name: "Open PDF file…", subtitle: "Ctrl+O", category: "Command", icon: "folder", run: openDirectPdf },
      { id: "__blank", name: "New blank PDF", subtitle: "Start an empty A4 page", category: "Command", icon: "blankPage", run: async () => launchTool("pdf-editor", [await call("createBlankDocument", "A4")]) },
      { id: "__print", name: "Print active document…", subtitle: "Ctrl+P", category: "Command", icon: "print", run: () => { const t = getActiveTab(); if (t && t.onPrint) t.onPrint(); else toast("Open a PDF tab first to print."); } },
      { id: "__settings", name: "Settings, theme & updates…", subtitle: "System / Light / Dark / High contrast", category: "Command", icon: "settings", run: openSettingsModal },
    ];

    function draw() {
      const q = inp.value.trim().toLowerCase();
      const allItems = [...extraCommands, ...appState.tools];
      const matches = allItems.filter((t) =>
        !q || t.name.toLowerCase().includes(q) || t.subtitle.toLowerCase().includes(q) || t.id.includes(q)
      ).slice(0, 14);
      selIdx = Math.max(0, Math.min(selIdx, matches.length - 1));
      resEl.innerHTML = matches.map((t, idx) => `
        <button class="cp-item ${idx === selIdx ? "active" : ""}" data-cpidx="${idx}" role="option" aria-selected="${idx === selIdx ? "true" : "false"}">
          <div style="display:flex;align-items:center;gap:8px;min-width:0;">
            <span style="color:var(--accent);display:grid;place-items:center;">${iconSvg(t.icon, 16, "currentColor")}</span>
            <div style="min-width:0;">
              <div style="font-weight:600;font-size:14px;">${escHtml(t.name)}</div>
              <div style="font-size:12px;color:var(--text-muted);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${escHtml(t.subtitle)}</div>
            </div>
          </div>
          <span class="cp-item-cat">${escHtml(t.category)}</span>
        </button>
      `).join("");
      resEl.querySelectorAll("[data-cpidx]").forEach((b) => {
        b.onclick = () => {
          const item = matches[Number(b.dataset.cpidx)];
          modal.classList.add("hidden");
          if (item.run) item.run();
          else launchTool(item.id);
        };
      });
    }

    inp.oninput = () => { selIdx = 0; draw(); };
    inp.onkeydown = (e) => {
      const items = resEl.querySelectorAll(".cp-item");
      if (e.key === "ArrowDown") { e.preventDefault(); selIdx = Math.min(items.length - 1, selIdx + 1); draw(); }
      else if (e.key === "ArrowUp") { e.preventDefault(); selIdx = Math.max(0, selIdx - 1); draw(); }
      else if (e.key === "Enter" && items[selIdx]) { e.preventDefault(); items[selIdx].click(); }
      else if (e.key === "Escape") { modal.classList.add("hidden"); }
    };

    draw();
    setTimeout(() => inp.focus(), 16);
  }

  function setupGlobalChrome() {
    // Hydrate chrome icons from Fluent System Icons
    document.getElementById("btnCommandPalette").innerHTML = iconSvg("search", 16, "currentColor");
    document.getElementById("btnSettings").innerHTML = iconSvg("settings", 16, "currentColor");
    document.getElementById("btnUpdateIcon").innerHTML = iconSvg("update", 14, "currentColor");
    document.getElementById("cpSearchIcon").innerHTML = iconSvg("search", 16, "currentColor");
    document.getElementById("dropOverlayIcon").innerHTML = iconSvg("upload", 32, "var(--accent)");

    const titlebar = document.getElementById("titlebar");
    titlebar.addEventListener("mousedown", (e) => {
      if (e.target.closest("button, input, .tab-item")) return;
      if (e.detail === 2) call("toggleMaximizeWindow");
      else if (e.button === 0) call("startWindowDrag");
    });

    document.getElementById("btnHome").onclick = goHome;
    document.getElementById("btnNewTab").onclick = openDirectPdf;
    document.getElementById("btnMin").onclick = () => call("minimizeWindow");
    document.getElementById("btnMax").onclick = () => call("toggleMaximizeWindow");
    document.getElementById("btnClose").onclick = () => {
      const dirtyTabs = appState.tabs.filter((t) => t.dirty);
      if (dirtyTabs.length) {
        promptUnsaved(
          `Unsaved changes in ${dirtyTabs.length} tab(s)`,
          "Closing PrismPDF Studio now will discard unsaved edits.",
          null,
          () => call("confirmCloseWindow")
        );
      } else {
        call("closeWindow");
      }
    };
    document.getElementById("btnCommandPalette").onclick = openCommandPalette;
    document.getElementById("btnSettings").onclick = openSettingsModal;
    document.getElementById("btnUpdateIndicator").onclick = openSettingsModal;
    document.getElementById("cpClose").onclick = () => document.getElementById("commandPaletteModal").classList.add("hidden");
    document.getElementById("commandPaletteModal").onclick = (e) => {
      if (e.target.id === "commandPaletteModal") e.target.classList.add("hidden");
    };

    window.addEventListener("keydown", (e) => {
      const ctrl = e.ctrlKey || e.metaKey;
      if (ctrl && e.key.toLowerCase() === "k") { e.preventDefault(); openCommandPalette(); }
      else if (ctrl && e.key.toLowerCase() === "o" && !e.shiftKey) { e.preventDefault(); openDirectPdf(); }
      else if (ctrl && e.key === "Tab") { e.preventDefault(); cycleTab(e.shiftKey ? -1 : 1); }
      else if (ctrl && e.key.toLowerCase() === "w") {
        const cur = getActiveTab();
        if (cur && cur.type !== "home") { e.preventDefault(); requestCloseTab(cur.id); }
      } else if (ctrl && e.key.toLowerCase() === "p") {
        const cur = getActiveTab();
        if (cur && cur.onPrint) { e.preventDefault(); cur.onPrint(); }
      } else if (e.key === "Escape") {
        const cp = document.getElementById("commandPaletteModal");
        if (cp && !cp.classList.contains("hidden")) cp.classList.add("hidden");
      }
    });

    // Follow OS theme changes when themeMode === "system"
    const onSysThemeChange = () => {
      if (appState.settings.themeMode === "system") applyThemeMode("system", false);
    };
    darkMql.addEventListener?.("change", onSysThemeChange);
    hcMql.addEventListener?.("change", onSysThemeChange);

    onWindowStateChanged(setMaximizedIcon);
    onWindowActiveChanged((active) => {
      document.documentElement.setAttribute("data-window-active", active ? "true" : "false");
    });

    onCloseRequested(() => {
      const dirtyTabs = appState.tabs.filter((t) => t.dirty);
      if (dirtyTabs.length) {
        promptUnsaved(
          `Unsaved changes in ${dirtyTabs.length} tab(s)`,
          "Closing PrismPDF Studio now will discard unsaved edits.",
          null,
          () => call("confirmCloseWindow")
        );
      } else {
        call("confirmCloseWindow");
      }
    });

    onUpdateProgress((pct, msg) => {
      appState.updateStatus.progressPct = pct;
      appState.updateStatus.progressMsg = msg;
      if (activeUpdateModalRef && !document.getElementById("appModal").classList.contains("hidden")) {
        const fill = activeUpdateModalRef.card.querySelector(".update-progress-fill");
        const mEl = activeUpdateModalRef.card.querySelector("#updProgMsg");
        const pEl = activeUpdateModalRef.card.querySelector("#updProgPct");
        if (fill) fill.style.width = `${pct}%`;
        if (mEl) mEl.textContent = msg;
        if (pEl) pEl.textContent = `${pct}%`;
      }
    });
    onUpdateCheckResult((res) => {
      appState.updateStatus.checking = false;
      appState.updateStatus.result = res;
      refreshUpdateBadge();
      if (activeUpdateModalRef && !document.getElementById("appModal").classList.contains("hidden")) {
        renderSettingsModalBody(activeUpdateModalRef.card, activeUpdateModalRef.close);
      } else if (res.ok && res.updateAvailable && silentStartupCheck) {
        toast(`Update v${res.latestVersion} available — open Settings to install.`, "info", 5000);
      }
      silentStartupCheck = false;
    });
    onUpdateDownloadResult((res) => {
      appState.updateStatus.downloading = false;
      if (res && res.ok) {
        appState.updateStatus.downloaded = res;
        toast("Update verified and ready to install.", "success");
      } else if (res && !res.cancelled) {
        toast(res.error || "Update download failed.", "error", 5000);
      }
      if (activeUpdateModalRef && !document.getElementById("appModal").classList.contains("hidden")) {
        renderSettingsModalBody(activeUpdateModalRef.card, activeUpdateModalRef.close);
      }
    });

    // Global drag-and-drop routing
    const overlay = document.getElementById("globalDropOverlay");
    let dragCounter = 0;
    window.addEventListener("dragenter", (e) => { e.preventDefault(); dragCounter++; overlay.classList.remove("hidden"); });
    window.addEventListener("dragleave", () => { dragCounter = Math.max(0, dragCounter - 1); if (!dragCounter) overlay.classList.add("hidden"); });
    window.addEventListener("dragover", (e) => e.preventDefault());
    window.addEventListener("drop", () => { dragCounter = 0; overlay.classList.add("hidden"); });

    onFilesDropped(async (paths) => {
      dragCounter = 0;
      overlay.classList.add("hidden");
      const active = getActiveTab();
      if (active && active.type === "tool") {
        window.PrismRunner.handleDroppedFiles(paths);
        return;
      }
      const inspected = await call("inspectFiles", JSON.stringify(paths));
      const valid = inspected.filter((x) => !x.error);
      if (!valid.length) return;
      const first = valid[0];
      if (first.kind === "image") launchTool("jpg-to-pdf", valid);
      else if (["docx", "doc", "rtf"].includes(first.kind)) launchTool("word-to-pdf", valid);
      else if (["html", "htm"].includes(first.kind)) launchTool("html-to-pdf", valid);
      else if (valid.length > 1) launchTool("merge-pdf", valid);
      else launchTool("pdf-editor", [first]);
    });

    onOpenFileRequested(async (paths) => {
      if (!paths || !paths.length) return;
      const ins = await call("inspectFiles", JSON.stringify(paths));
      const valid = ins.filter((x) => !x.error);
      valid.forEach((f) => launchTool("pdf-editor", [f]));
    });
  }

  window.PrismChrome = {
    setDocState: () => {},
    setMaximizedIcon,
    openUpdatesModal: openSettingsModal,
    getSettings: () => appState.settings,
  };

  async function init() {
    setupGlobalChrome();
    const boot = await call("getBootstrapData");
    appState.version = boot.version || "1.1.0";
    appState.defaultRepo = boot.defaultRepo || "";
    appState.categories = boot.categories || [];
    appState.tools = boot.tools || [];
    appState.toolMap = Object.fromEntries(appState.tools.map((t) => [t.id, t]));
    appState.history = boot.history || [];
    appState.settings = { ...appState.settings, ...(boot.settings || {}) };
    appState.capabilities = boot.capabilities || {};

    applyThemeMode(appState.settings.themeMode || "system", false);
    applyReducedMotion(Boolean(appState.settings.reducedMotion));
    goHome();

    const repo = (appState.settings.githubRepo || appState.defaultRepo || "").trim();
    if (repo && appState.settings.autoCheckUpdates !== false) {
      silentStartupCheck = true;
      call("checkForUpdates", repo);
    }
  }

  init();
})();
