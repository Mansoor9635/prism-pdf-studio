/* PrismPDF Studio — Drafting Folio App Controller, Chrome State, Updates & Command Palette */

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
      reducedMotion: false,
      githubRepo: "",
      githubToken: "",
      autoCheckUpdates: true,
      includePrerelease: false,
    },
    capabilities: {},
    activeCategory: "popular",
    searchQuery: "",
    currentToolId: null,
    updateStatus: {
      checking: false,
      downloading: false,
      result: null,
      downloaded: null,
      progressPct: 0,
      progressMsg: "",
    },
  };

  let activeUpdateModalRef = null;
  let silentStartupCheck = false;

  const viewport = document.getElementById("mainViewport");

  function getToolById(id) {
    return appState.toolMap[id] || null;
  }

  function normTheme(name) {
    return name === "dark" || name === "obsidian" ? "dark" : "light";
  }

  function updateThemeToggleIcon() {
    const slot = document.getElementById("themeToggleIcon");
    if (!slot) return;
    const isDark = appState.settings.theme === "dark";
    slot.innerHTML = iconSvg(isDark ? "sun" : "moon", 15, "currentColor");
    const btn = document.getElementById("btnThemeToggle");
    if (btn) btn.title = isDark ? "Switch to Drafting Light theme" : "Switch to Carbon Slate dark theme";
  }

  function applyTheme(themeName, persist = true) {
    const t = normTheme(themeName);
    appState.settings.theme = t;
    document.documentElement.setAttribute("data-theme", t);
    updateThemeToggleIcon();
    if (persist) call("setTheme", t);
  }

  function applyReducedMotion(enabled) {
    appState.settings.reducedMotion = Boolean(enabled);
    document.documentElement.setAttribute("data-reduced-motion", enabled ? "true" : "false");
  }

  function setDocState(docName, status = "clean", label = "") {
    const wrap = document.getElementById("docIdentity");
    const nameEl = document.getElementById("docIdentityName");
    const dotEl = document.getElementById("saveStateDot");
    const lblEl = document.getElementById("saveStateLabel");
    if (!wrap || !nameEl || !dotEl || !lblEl) return;

    if (!docName) {
      wrap.classList.add("hidden");
      nameEl.textContent = "";
      return;
    }
    wrap.classList.remove("hidden");
    nameEl.textContent = docName;
    nameEl.title = docName;
    dotEl.className = `save-state-dot ${status}`;
    dotEl.title = label || status;
    if (label) {
      lblEl.textContent = label;
      lblEl.classList.remove("hidden");
    } else {
      lblEl.textContent = "";
      lblEl.classList.add("hidden");
    }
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
      badge.title = `PrismPDF Studio v${res.latestVersion} is available — click to install`;
    } else {
      badge.classList.add("hidden");
    }
  }

  function launchTool(toolId, initialFiles = []) {
    const tool = getToolById(toolId);
    if (!tool) return;
    appState.currentToolId = toolId;
    document.querySelectorAll(".nav-link").forEach((b) => {
      b.classList.toggle("active", b.dataset.tool === toolId);
    });
    viewport.scrollTop = 0;
    window.PrismRunner.openTool(viewport, tool, {
      initialFiles,
      goHome,
      launchTool,
      getToolById,
      getHistory: () => appState.history,
      setHistory: (h) => { appState.history = h; },
    });
  }

  function goHome() {
    appState.currentToolId = null;
    setDocState("", "clean", "");
    document.querySelectorAll(".nav-link").forEach((b) => {
      b.classList.toggle("active", b.dataset.nav === "home");
    });
    renderDashboard();
  }

  async function openDirectPdf() {
    const paths = await call("pickFiles", "pdf", false);
    if (!paths || !paths.length) return;
    const ins = await call("inspectFiles", JSON.stringify(paths));
    const valid = ins.filter((x) => !x.error);
    if (ins.some((x) => x.error)) {
      toast(ins.find((x) => x.error).error, "error");
    }
    if (valid.length) launchTool("pdf-editor", [valid[0]]);
  }

  function renderDashboard() {
    const cat = appState.activeCategory;
    const q = appState.searchQuery;
    const catTabs = [
      { id: "popular", label: "Common" },
      { id: "all", label: `All (${appState.tools.length})` },
      ...appState.categories.filter((c) => c.id !== "popular"),
    ];

    viewport.innerHTML = `
      <div class="folio-home">
        <section class="folio-opener reg-frame">
          <div class="reg-corners" style="position:static;">
            <div class="folio-wordmark">
              <h1>PrismPDF Studio</h1>
              <span class="folio-version-tag tabular">v${escHtml(appState.version)}</span>
            </div>
            <p class="folio-lead">
              Local Windows workstation for editing PDF text in-place, filling and signing forms, running offline OCR, organizing pages, and converting documents.
            </p>
            <div class="folio-actions">
              <button class="btn-primary" id="heroOpenBtn">${iconSvg("folder", 15, "currentColor")} Open Document</button>
              <button class="btn-secondary" id="heroBlankBtn">${iconSvg("blankPage", 15, "currentColor")} New Blank PDF</button>
              <button class="btn-secondary" id="heroMergeBtn">${iconSvg("merge", 15, "currentColor")} Merge Files</button>
            </div>
            <div class="folio-shortcuts">
              <span><kbd>Ctrl O</kbd> Open</span>
              <span><kbd>Ctrl K</kbd> Command palette</span>
              <span><kbd>Ctrl S</kbd> Save edits</span>
              <span><kbd>Ctrl F</kbd> Find text</span>
            </div>
          </div>

          <button class="folio-drop-slot" id="heroDropSlot" type="button">
            ${iconSvg("upload", 24, "var(--accent)")}
            <div class="folio-drop-title">Drop PDF, image, Word, or HTML</div>
            <div class="folio-drop-sub">Opens directly on this PC — zero cloud uploads or page caps</div>
          </button>
        </section>

        ${appState.history.length ? `
          <section class="recent-ledger">
            <div class="ledger-head">
              <span>Recent Documents</span>
              <button class="btn-ghost" id="dashClearHist" style="height:22px;font-size:11px;">Clear</button>
            </div>
            <div>
              ${appState.history.slice(0, 6).map((h) => `
                <button class="ledger-row" data-recent="${escHtml(h.primaryOutput)}">
                  <div class="ledger-row-name">
                    ${iconSvg("file", 14, "var(--text-muted)")}
                    <span>${escHtml(h.primaryName)}</span>
                  </div>
                  <span class="ledger-row-tool">${escHtml(h.toolName)}</span>
                </button>
              `).join("")}
            </div>
          </section>
        ` : ""}

        <div class="shelf-bar">
          <div class="shelf-tabs" id="dashCatTabs">
            ${catTabs.map((c) => `
              <button class="tab-btn ${cat === c.id && !q.trim() ? "active" : ""}" data-cat="${c.id}">${escHtml(c.label)}</button>
            `).join("")}
          </div>
          <input type="search" id="dashSearch" class="field-input shelf-search" placeholder="Filter tools…" value="${escHtml(appState.searchQuery)}" />
        </div>

        <div id="dashToolsContainer"></div>
      </div>
    `;

    viewport.querySelector("#heroOpenBtn").onclick = openDirectPdf;
    viewport.querySelector("#heroDropSlot").onclick = openDirectPdf;
    viewport.querySelector("#heroBlankBtn").onclick = async () => {
      const info = await call("createBlankDocument", "A4");
      launchTool("pdf-editor", [info]);
    };
    viewport.querySelector("#heroMergeBtn").onclick = () => launchTool("merge-pdf");

    const clearBtn = viewport.querySelector("#dashClearHist");
    if (clearBtn) {
      clearBtn.onclick = async () => {
        appState.history = await call("clearHistory");
        renderDashboard();
      };
    }

    viewport.querySelectorAll("[data-recent]").forEach((b) => {
      b.onclick = async () => {
        const ins = await call("inspectFiles", JSON.stringify([b.dataset.recent]));
        if (ins.length && !ins[0].error) {
          if (ins[0].kind === "pdf") launchTool("pdf-editor", [ins[0]]);
          else call("openInExplorer", b.dataset.recent);
        } else {
          toast("File no longer exists at that path.", "error");
        }
      };
    });

    viewport.querySelectorAll("[data-cat]").forEach((b) => {
      b.onclick = () => {
        appState.activeCategory = b.dataset.cat;
        appState.searchQuery = "";
        const sInp = viewport.querySelector("#dashSearch");
        if (sInp) sInp.value = "";
        viewport.querySelectorAll("[data-cat]").forEach((x) => {
          x.classList.toggle("active", x.dataset.cat === appState.activeCategory);
        });
        renderFilteredToolsGrid();
      };
    });

    // In-place filtering without tearing down the DOM or losing input focus
    const searchInp = viewport.querySelector("#dashSearch");
    searchInp.oninput = (e) => {
      appState.searchQuery = e.target.value;
      const hasQ = Boolean(appState.searchQuery.trim());
      viewport.querySelectorAll("[data-cat]").forEach((x) => {
        x.classList.toggle("active", !hasQ && x.dataset.cat === appState.activeCategory);
      });
      renderFilteredToolsGrid();
    };

    renderFilteredToolsGrid();
  }

  function renderFilteredToolsGrid() {
    const gridWrap = viewport.querySelector("#dashToolsContainer");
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
      gridWrap.innerHTML = `<div style="padding:36px;text-align:center;color:var(--text-muted);font-size:13px;">No tools match "${escHtml(appState.searchQuery)}".</div>`;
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
        <div class="tool-tile-icon">${iconSvg(t.icon, 16, "currentColor")}</div>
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
     Settings & GitHub Releases In-Place Auto-Updater Modal
     ====================================================================== */
  function openSettingsModal(focusSection = "updates") {
    const close = showModal(`<div id="settingsModalBody"></div>`, (card, closeFn) => {
      activeUpdateModalRef = { card, close: closeFn };
      renderSettingsModalBody(card, closeFn, focusSection);
    });
    const backdrop = document.getElementById("appModal");
    const origClick = backdrop.onclick;
    backdrop.onclick = (e) => {
      if (e.target === backdrop) {
        activeUpdateModalRef = null;
        if (origClick) origClick(e);
      }
    };
    return close;
  }

  function renderSettingsModalBody(card, closeFn) {
    const s = appState.settings;
    const st = appState.updateStatus;
    const res = st.result;
    const dl = st.downloaded;

    let statusHtml = "";
    if (st.checking) {
      statusHtml = `<div style="font-size:12px;color:var(--text-secondary);">Contacting GitHub Releases…</div>`;
    } else if (st.downloading) {
      statusHtml = `
        <div style="font-size:12px;color:var(--text-primary);font-weight:500;">${escHtml(st.progressMsg || "Downloading update…")}</div>
        <div class="update-progress-track"><div class="update-progress-fill" style="width:${st.progressPct}%;"></div></div>
        <div style="display:flex;justify-content:space-between;align-items:center;font-size:11px;color:var(--text-muted);" class="tabular">
          <span>${st.progressPct}%</span>
          <button class="btn-ghost btn-danger" id="updCancelBtn" style="height:24px;">Cancel download</button>
        </div>
      `;
    } else if (dl && dl.ok) {
      statusHtml = `
        <div style="padding:10px 12px;border-radius:var(--radius-sm);background:var(--success-soft);border:1px solid var(--success);font-size:12.5px;">
          <div style="font-weight:600;color:var(--success);display:flex;align-items:center;gap:6px;">
            ${iconSvg("checkCircle", 14, "var(--success)")} Ready to install in-place (${dl.verified ? "SHA-256 verified" : "Downloaded"})
          </div>
          <div style="font-size:11px;color:var(--text-secondary);margin-top:4px;" class="mono">
            ${escHtml(fmtBytes(dl.sizeBytes))} · ${escHtml((dl.sha256 || "").slice(0, 16))}…
          </div>
          <div style="margin-top:10px;display:flex;gap:8px;">
            <button class="btn-primary" id="updInstallNowBtn">${iconSvg("refresh", 14, "currentColor")} Install &amp; Restart</button>
          </div>
        </div>
      `;
    } else if (res && !res.ok) {
      statusHtml = `
        <div style="padding:9px 11px;border-radius:var(--radius-sm);background:var(--surface-2);border:1px solid var(--border-subtle);font-size:12px;color:var(--text-secondary);">
          ${escHtml(res.error || "Update check failed.")}
        </div>
      `;
    } else if (res && res.ok && res.updateAvailable) {
      statusHtml = `
        <div style="padding:10px 12px;border-radius:var(--radius-sm);background:var(--accent-soft);border:1px solid var(--accent);font-size:12.5px;">
          <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;">
            <strong style="color:var(--accent);">Update available: v${escHtml(res.latestVersion)}</strong>
            ${res.assetSize ? `<span class="tabular" style="font-size:11px;color:var(--text-muted);">${fmtBytes(res.assetSize)}</span>` : ""}
          </div>
          ${res.notes ? `<pre style="margin:8px 0;padding:8px;max-height:110px;overflow:auto;background:var(--surface-input);border:1px solid var(--border-subtle);border-radius:var(--radius-xs);font-size:11.5px;white-space:pre-wrap;font-family:var(--font-sans);color:var(--text-secondary);">${escHtml(res.notes.slice(0, 1200))}</pre>` : ""}
          <div style="display:flex;flex-wrap:wrap;gap:8px;margin-top:8px;">
            ${res.hasInstaller
              ? `<button class="btn-primary" id="updDownloadBtn">${iconSvg("download", 14, "currentColor")} Download &amp; Verify Update</button>`
              : `<button class="btn-primary" id="updOpenRelBtn">${iconSvg("external", 14, "currentColor")} Open Release Page</button>`
            }
            ${res.htmlUrl ? `<button class="btn-secondary" id="updNotesBtn">${iconSvg("external", 13, "currentColor")} Release Notes</button>` : ""}
          </div>
        </div>
      `;
    } else if (res && res.ok && !res.updateAvailable) {
      statusHtml = `
        <div style="display:flex;align-items:center;gap:6px;font-size:12.5px;color:var(--success);">
          ${iconSvg("checkCircle", 14, "var(--success)")}
          <span>You are up to date (v${escHtml(appState.version)}).</span>
        </div>
      `;
    }

    card.innerHTML = `
      <div style="display:flex;align-items:center;justify-content:space-between;padding-bottom:12px;margin-bottom:14px;border-bottom:1px solid var(--border-subtle);">
        <div>
          <h3 style="margin:0;font-family:var(--font-display);font-size:16px;">Settings &amp; Updates</h3>
          <div style="font-size:11.5px;color:var(--text-muted);" class="tabular">PrismPDF Studio v${escHtml(appState.version)} · Local Windows build</div>
        </div>
        <button class="chrome-icon-btn" id="setCloseBtn" title="Close">${iconSvg("x", 15, "currentColor")}</button>
      </div>

      <div style="display:flex;flex-direction:column;gap:14px;">
        <section style="display:flex;flex-direction:column;gap:10px;">
          <div class="insp-title">GitHub Releases In-Place Updates</div>
          <div class="field-group">
            <label class="field-label" for="updRepoInput">GitHub repository (owner/repo or URL)</label>
            <div style="display:flex;gap:8px;">
              <input type="text" id="updRepoInput" class="field-input mono" style="font-size:12px;" value="${escHtml(s.githubRepo || appState.defaultRepo || "")}" placeholder="e.g. yourname/prism-pdf-studio" />
              <button class="btn-secondary" id="updCheckBtn" style="white-space:nowrap;" ${st.checking || st.downloading ? "disabled" : ""}>
                ${iconSvg("refresh", 13, "currentColor")} Check Now
              </button>
            </div>
          </div>
          <div class="field-group">
            <label class="field-label" for="updTokenInput">Personal access token (optional — private repos only)</label>
            <input type="password" id="updTokenInput" class="field-input mono" style="font-size:12px;" value="${escHtml(s.githubToken || "")}" placeholder="ghp_… (stored locally)" />
          </div>
          <div style="display:flex;flex-wrap:wrap;gap:16px;">
            <label class="checkbox-row" style="font-size:12.5px;"><input type="checkbox" id="updAutoChk" ${s.autoCheckUpdates !== false ? "checked" : ""} /> Check on startup</label>
            <label class="checkbox-row" style="font-size:12.5px;"><input type="checkbox" id="updPreChk" ${s.includePrerelease ? "checked" : ""} /> Include pre-releases</label>
          </div>
          <div id="updStatusArea">${statusHtml}</div>
          <div style="font-size:11px;color:var(--text-muted);line-height:1.45;">
            Push a tag like <code class="mono">v1.2.0</code> to GitHub; the included workflow builds and attaches the Setup installer + SHA-256 checksum. Updates install silently over the existing directory without uninstalling.
          </div>
        </section>

        <div style="height:1px;background:var(--border-subtle);"></div>

        <section style="display:flex;flex-direction:column;gap:10px;">
          <div class="insp-title">Workspace &amp; Accessibility</div>
          <div style="display:flex;align-items:center;justify-content:space-between;gap:10px;">
            <div>
              <div style="font-size:12.5px;font-weight:500;">Appearance</div>
              <div style="font-size:11px;color:var(--text-muted);">PDF paper always renders accurately in white</div>
            </div>
            <div style="display:flex;gap:4px;">
              <button class="pill-toggle ${s.theme === "light" ? "active" : ""}" id="setThemeLight">Light</button>
              <button class="pill-toggle ${s.theme === "dark" ? "active" : ""}" id="setThemeDark">Dark</button>
            </div>
          </div>
          <label class="checkbox-row" style="font-size:12.5px;">
            <input type="checkbox" id="setReducedMotionChk" ${s.reducedMotion ? "checked" : ""} /> Reduce interface motion &amp; transitions
          </label>
          <div style="display:flex;align-items:center;justify-content:space-between;gap:10px;">
            <div>
              <div style="font-size:12.5px;font-weight:500;">Default output folder</div>
              <div style="font-size:11px;color:var(--text-muted);">${escHtml(s.outputDir || "Documents\\PrismPDF Output")}</div>
            </div>
            <button class="btn-secondary" id="setPickOutBtn">${iconSvg("folder", 13, "currentColor")} Change…</button>
          </div>
        </section>
      </div>
    `;

    card.querySelector("#setCloseBtn").onclick = () => { activeUpdateModalRef = null; closeFn(); };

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
        appState.updateStatus.progressMsg = "Preparing download…";
        renderSettingsModalBody(card, closeFn);
        call("downloadUpdate", JSON.stringify(res));
      };
    }

    const openRelBtn = card.querySelector("#updOpenRelBtn");
    if (openRelBtn && res?.htmlUrl) openRelBtn.onclick = () => call("openUrl", res.htmlUrl);
    const notesBtn = card.querySelector("#updNotesBtn");
    if (notesBtn && res?.htmlUrl) notesBtn.onclick = () => call("openUrl", res.htmlUrl);

    const instBtn = card.querySelector("#updInstallNowBtn");
    if (instBtn && dl?.path) {
      instBtn.onclick = async () => {
        const out = await call("installUpdate", dl.path);
        if (out && out.ok) {
          toast("Installing update and restarting PrismPDF Studio…", "success");
          closeFn();
        } else {
          toast(out?.error || "Could not launch installer.", "error");
        }
      };
    }

    card.querySelector("#setThemeLight").onclick = () => {
      applyTheme("light");
      renderSettingsModalBody(card, closeFn);
    };
    card.querySelector("#setThemeDark").onclick = () => {
      applyTheme("dark");
      renderSettingsModalBody(card, closeFn);
    };
    card.querySelector("#setReducedMotionChk").onchange = async (e) => {
      applyReducedMotion(e.target.checked);
      await call("updateSettings", JSON.stringify({ reducedMotion: e.target.checked }));
    };
    card.querySelector("#setPickOutBtn").onclick = async () => {
      const folder = await call("pickOutputFolder");
      if (folder) {
        appState.settings.outputDir = folder;
        toast(`Default output folder: ${folder}`, "success");
        renderSettingsModalBody(card, closeFn);
      }
    };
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
      { id: "__cmd_open", name: "Open PDF Document…", subtitle: "Browse local file system (Ctrl+O)", category: "command", icon: "folder", run: openDirectPdf },
      { id: "__cmd_blank", name: "New Blank PDF", subtitle: "Create an empty A4 document in the editor", category: "command", icon: "blankPage", run: async () => launchTool("pdf-editor", [await call("createBlankDocument", "A4")]) },
      { id: "__cmd_theme", name: "Toggle Light / Dark Theme", subtitle: "Switch between Drafting Light and Carbon Slate", category: "command", icon: appState.settings.theme === "dark" ? "sun" : "moon", run: () => applyTheme(appState.settings.theme === "dark" ? "light" : "dark") },
      { id: "__cmd_updates", name: "Settings & Check for Updates…", subtitle: "Configure GitHub Releases updater and preferences", category: "command", icon: "settings", run: () => openSettingsModal("updates") },
    ];

    function draw() {
      const q = inp.value.trim().toLowerCase();
      const allItems = [...extraCommands, ...appState.tools];
      const matches = allItems.filter((t) =>
        !q || t.name.toLowerCase().includes(q) || t.subtitle.toLowerCase().includes(q) || t.id.includes(q)
      ).slice(0, 14);
      selIdx = Math.max(0, Math.min(selIdx, matches.length - 1));
      resEl.innerHTML = matches.map((t, idx) => `
        <button class="cp-item ${idx === selIdx ? "active" : ""}" data-cpidx="${idx}">
          <div style="display:flex;align-items:center;gap:10px;min-width:0;">
            <span style="color:var(--accent);display:grid;place-items:center;">${iconSvg(t.icon, 15, "currentColor")}</span>
            <div style="min-width:0;">
              <div style="font-weight:600;font-size:13px;">${escHtml(t.name)}</div>
              <div style="font-size:11px;color:var(--text-muted);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${escHtml(t.subtitle)}</div>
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
    const titlebar = document.getElementById("titlebar");
    titlebar.addEventListener("mousedown", (e) => {
      if (e.target.closest("button, input")) return;
      if (e.detail === 2) call("toggleMaximizeWindow");
      else if (e.button === 0) call("startWindowDrag");
    });

    document.getElementById("btnHome").onclick = goHome;
    document.getElementById("btnMin").onclick = () => call("minimizeWindow");
    document.getElementById("btnMax").onclick = () => call("toggleMaximizeWindow");
    document.getElementById("btnClose").onclick = () => call("closeWindow");
    document.getElementById("btnCommandPalette").onclick = openCommandPalette;
    document.getElementById("btnSettings").onclick = () => openSettingsModal("updates");
    document.getElementById("btnUpdateIndicator").onclick = () => openSettingsModal("updates");
    document.getElementById("cpClose").onclick = () => document.getElementById("commandPaletteModal").classList.add("hidden");
    document.getElementById("commandPaletteModal").onclick = (e) => {
      if (e.target.id === "commandPaletteModal") e.target.classList.add("hidden");
    };

    document.getElementById("btnThemeToggle").onclick = () => {
      const next = appState.settings.theme === "dark" ? "light" : "dark";
      applyTheme(next);
      toast(`Switched to ${next === "dark" ? "Carbon Slate" : "Drafting Light"} theme.`);
    };

    document.querySelectorAll(".quick-nav .nav-link").forEach((b) => {
      b.onclick = () => {
        if (b.dataset.nav === "home") goHome();
        else if (b.dataset.tool) launchTool(b.dataset.tool);
      };
    });

    window.addEventListener("keydown", (e) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") {
        e.preventDefault();
        openCommandPalette();
      } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "o" && !e.shiftKey) {
        e.preventDefault();
        openDirectPdf();
      } else if (e.key === "Escape") {
        const cp = document.getElementById("commandPaletteModal");
        if (cp && !cp.classList.contains("hidden")) cp.classList.add("hidden");
      }
    });

    onWindowStateChanged(setMaximizedIcon);
    onWindowActiveChanged((active) => {
      document.documentElement.setAttribute("data-window-active", active ? "true" : "false");
    });

    onUpdateProgress((pct, msg) => {
      appState.updateStatus.progressPct = pct;
      appState.updateStatus.progressMsg = msg;
      if (activeUpdateModalRef && !document.getElementById("appModal").classList.contains("hidden")) {
        const fill = activeUpdateModalRef.card.querySelector(".update-progress-fill");
        const area = activeUpdateModalRef.card.querySelector("#updStatusArea");
        if (fill) fill.style.width = `${pct}%`;
        else if (area) renderSettingsModalBody(activeUpdateModalRef.card, activeUpdateModalRef.close);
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
        toast("Update downloaded & verified. Ready to install.", "success");
      } else if (res && !res.cancelled) {
        toast(res.error || "Update download failed.", "error", 5000);
      }
      if (activeUpdateModalRef && !document.getElementById("appModal").classList.contains("hidden")) {
        renderSettingsModalBody(activeUpdateModalRef.card, activeUpdateModalRef.close);
      }
    });

    // Global drag-and-drop overlay & native Explorer drop routing
    const overlay = document.getElementById("globalDropOverlay");
    let dragCounter = 0;
    window.addEventListener("dragenter", (e) => { e.preventDefault(); dragCounter++; overlay.classList.remove("hidden"); });
    window.addEventListener("dragleave", () => { dragCounter = Math.max(0, dragCounter - 1); if (!dragCounter) overlay.classList.add("hidden"); });
    window.addEventListener("dragover", (e) => e.preventDefault());
    window.addEventListener("drop", () => { dragCounter = 0; overlay.classList.add("hidden"); });

    onFilesDropped(async (paths) => {
      dragCounter = 0;
      overlay.classList.add("hidden");
      if (appState.currentToolId) {
        window.PrismRunner.handleDroppedFiles(paths);
        return;
      }
      const inspected = await call("inspectFiles", JSON.stringify(paths));
      const valid = inspected.filter((x) => !x.error);
      if (!valid.length) return;
      const first = valid[0];
      if (first.kind === "image") {
        launchTool("jpg-to-pdf", valid);
      } else if (["docx", "doc", "rtf"].includes(first.kind)) {
        launchTool("word-to-pdf", valid);
      } else if (["html", "htm"].includes(first.kind)) {
        launchTool("html-to-pdf", valid);
      } else if (valid.length > 1) {
        launchTool("merge-pdf", valid);
      } else {
        showModal(`
          <h3 style="margin:0 0 4px;">Open ${escHtml(first.name)}</h3>
          <p style="margin:0 0 14px;color:var(--text-secondary);font-size:12.5px;" class="tabular">${first.pageCount} page(s) · Choose a workspace:</p>
          <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;">
            ${["pdf-editor", "sign-pdf", "compress-pdf", "split-pdf", "extract-pdf-pages", "watermark-pdf", "encrypt-pdf", "ocr-pdf"].map((tid) => {
              const t = getToolById(tid);
              return t ? `<button class="btn-secondary" style="justify-content:flex-start;" data-dropact="${tid}">${iconSvg(t.icon, 14, "currentColor")} ${escHtml(t.name)}</button>` : "";
            }).join("")}
          </div>
        `, (card, close) => {
          card.querySelectorAll("[data-dropact]").forEach((b) => {
            b.onclick = () => { close(); launchTool(b.dataset.dropact, valid); };
          });
        });
      }
    });

    onOpenFileRequested(async (paths) => {
      if (!paths || !paths.length) return;
      const ins = await call("inspectFiles", JSON.stringify(paths));
      const valid = ins.filter((x) => !x.error);
      if (valid.length) launchTool("pdf-editor", [valid[0]]);
    });
  }

  window.PrismChrome = {
    setDocState,
    setMaximizedIcon,
    openUpdatesModal: () => openSettingsModal("updates"),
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

    applyTheme(appState.settings.theme || "light", false);
    applyReducedMotion(Boolean(appState.settings.reducedMotion));
    goHome();

    // Subtle silent update check only when a GitHub repository is configured
    const repo = (appState.settings.githubRepo || appState.defaultRepo || "").trim();
    if (repo && appState.settings.autoCheckUpdates !== false) {
      silentStartupCheck = true;
      call("checkForUpdates", repo);
    }
  }

  init();
})();
