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
  const TE = window.PrismThemeEngine;

  const appState = {
    version: "1.3.0",
    defaultRepo: "",
    categories: [],
    hubCategories: [],
    defaultQuickToolIds: [
      "pdf-editor",
      "sign-pdf",
      "merge-pdf",
      "split-pdf",
      "compress-pdf",
      "pdf-to-word",
      "delete-pdf-pages",
    ],
    windowsAccentHex: "",
    tools: [],
    toolMap: {},
    recents: [],
    history: [],
    settings: {
      theme: "dark",
      themeMode: "system", // system | light | dark | high-contrast
      accentSource: "preset", // preset | custom | system
      presetAccentId: "prism_blue",
      customAccentHex: "#509CF8",
      pinnedQuickToolIds: [
        "pdf-editor",
        "sign-pdf",
        "merge-pdf",
        "split-pdf",
        "compress-pdf",
        "pdf-to-word",
        "delete-pdf-pages",
      ],
      favoriteToolIds: [],
      recentSearches: [],
      reducedMotion: false,
      githubRepo: "",
      githubToken: "",
      autoCheckUpdates: true,
      includePrerelease: false,
    },
    capabilities: {},
    activeSettingsTab: "appearance",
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

  function applyCurrentAccent(effective) {
    const seed = TE.resolveSeedHex(appState.settings, appState.windowsAccentHex);
    TE.applyPaletteToDocument(seed, effective || appState.settings.theme || "dark");
  }

  function applyThemeMode(mode, persist = true) {
    const valid = ["system", "light", "dark", "high-contrast"].includes(mode) ? mode : "system";
    appState.settings.themeMode = valid;
    const effective = resolveEffectiveTheme(valid);
    appState.settings.theme = effective;
    document.documentElement.setAttribute("data-theme", effective);
    applyCurrentAccent(effective);
    if (persist) {
      call("updateSettings", JSON.stringify({ themeMode: valid, theme: effective }));
      call("setTheme", effective);
    }
  }

  async function applyAccentSelection(patch) {
    Object.assign(appState.settings, patch);
    applyCurrentAccent(appState.settings.theme);
    refreshHomeTab();
    const updated = await call("updateSettings", JSON.stringify(patch));
    if (updated && typeof updated === "object") {
      appState.settings = { ...appState.settings, ...updated };
    }
    applyCurrentAccent(appState.settings.theme);
  }

  function refreshHomeTab() {
    const home = appState.tabs.find((t) => t.id === "tab_home");
    if (home && home.el) renderDashboard(home.el);
  }

  async function recordRecentDoc(info, actionLabel = "Opened") {
    if (!info || !info.path) return;
    try {
      const updated = await call("recordRecent", JSON.stringify(info), actionLabel);
      if (Array.isArray(updated)) {
        appState.recents = updated;
        refreshHomeTab();
      }
    } catch (_) {}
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
        refreshHomeTab();
      },
      setRecents: (r) => {
        if (Array.isArray(r)) {
          appState.recents = r;
          refreshHomeTab();
        }
      },
      recordRecent: recordRecentDoc,
      updateTab: (patch) => updateTabMeta(tabId, patch),
      isActiveTab: () => appState.activeTabId === tabId,
    });
    if (firstFile && firstFile.path) {
      recordRecentDoc(firstFile, tool.name || "Opened");
    }
  }

  async function createBlankAndOpen() {
    const info = await call("createBlankDocument", "A4");
    await recordRecentDoc(info, "Created");
    launchTool("pdf-editor", [info]);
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
     Action-First Hub (delegates Home, Tools, Files, History to PrismHub)
     ====================================================================== */
  function renderDashboard(el) {
    if (window.PrismHub) window.PrismHub.renderHub(el);
  }

  /* ======================================================================
     Settings, Appearance (Custom Theme Engine) & GitHub Releases Updater
     ====================================================================== */
  function openSettingsModal(initialTab) {
    if (initialTab === "appearance" || initialTab === "general") {
      appState.activeSettingsTab = initialTab;
    }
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
    const tab = appState.activeSettingsTab || "appearance";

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
        <div style="padding:12px;border-radius:6px;background:var(--success-soft);border:1px solid var(--success);font-size:12px;">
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
        <div style="padding:8px 12px;border-radius:6px;background:var(--surface-2);border:1px solid var(--border-subtle);font-size:12px;color:var(--text-secondary);">
          ${escHtml(res.error || "Update check failed. Verify the repository slug and internet connection.")}
        </div>
      `;
    } else if (res && res.ok && res.updateAvailable) {
      statusHtml = `
        <div style="padding:12px;border-radius:6px;background:var(--accent-container);border:1px solid var(--accent);font-size:12px;">
          <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;">
            <strong style="color:var(--on-accent-container);font-weight:600;">Update available: v${escHtml(res.latestVersion)}</strong>
            ${res.assetSize ? `<span class="tabular" style="color:var(--text-muted);">${fmtBytes(res.assetSize)}</span>` : ""}
          </div>
          ${res.notes ? `<pre style="margin:8px 0;padding:8px;max-height:112px;overflow:auto;background:var(--surface-input);border:1px solid var(--border-subtle);border-radius:6px;font-size:12px;white-space:pre-wrap;font-family:var(--font-sans);color:var(--text-secondary);">${escHtml(res.notes.slice(0, 1200))}</pre>` : ""}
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
      <div style="display:flex;align-items:center;justify-content:space-between;padding-bottom:10px;margin-bottom:12px;border-bottom:1px solid var(--border-subtle);">
        <div>
          <h3 style="margin:0;font-size:16px;font-weight:600;">Settings</h3>
          <div style="font-size:12px;color:var(--text-muted);" class="tabular">PrismPDF Studio v${escHtml(appState.version)}</div>
        </div>
        <button class="chrome-icon-btn" id="setCloseBtn" title="Close (Esc)" aria-label="Close settings">${iconSvg("x", 16, "currentColor")}</button>
      </div>

      <div class="settings-tabs" role="tablist">
        <button type="button" class="tab-btn ${tab === "appearance" ? "active" : ""}" data-stab="appearance" role="tab" aria-selected="${tab === "appearance" ? "true" : "false"}">${iconSvg("palette", 14, "currentColor")} Appearance</button>
        <button type="button" class="tab-btn ${tab === "general" ? "active" : ""}" data-stab="general" role="tab" aria-selected="${tab === "general" ? "true" : "false"}">${iconSvg("settings", 14, "currentColor")} Storage &amp; Updates</button>
      </div>

      <div id="settingsTabContent"></div>
    `;

    card.querySelector("#setCloseBtn").onclick = () => { activeUpdateModalRef = null; closeFn(); };
    card.querySelectorAll("[data-stab]").forEach((b) => {
      b.onclick = () => {
        appState.activeSettingsTab = b.dataset.stab;
        renderSettingsModalBody(card, closeFn);
      };
    });

    const content = card.querySelector("#settingsTabContent");
    if (tab === "appearance") {
      window.PrismHub.renderAppearanceSection(content, () => renderSettingsModalBody(card, closeFn));
      return;
    }

    content.innerHTML = `
      <div style="display:flex;flex-direction:column;gap:16px;">
        <section style="display:flex;flex-direction:column;gap:12px;">
          <div class="insp-title">Accessibility &amp; Storage</div>
          <label class="checkbox-row" style="font-size:13px;">
            <input type="checkbox" id="setReducedMotionChk" ${s.reducedMotion ? "checked" : ""} /> Reduce motion and transitions
          </label>
          <div style="display:flex;align-items:center;justify-content:space-between;gap:12px;">
            <div style="min-width:0;">
              <div style="font-size:13px;font-weight:600;">Default output folder</div>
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
            Push a tag such as <code class="mono">v1.3.1</code> to GitHub; the CI workflow builds and publishes the installer with SHA-256 verification for in-place updates.
          </div>
        </section>
      </div>
    `;

    content.querySelector("#setReducedMotionChk").onchange = async (e) => {
      applyReducedMotion(e.target.checked);
      await call("updateSettings", JSON.stringify({ reducedMotion: e.target.checked }));
    };
    content.querySelector("#setPickOutBtn").onclick = async () => {
      const folder = await call("pickOutputFolder");
      if (folder) {
        appState.settings.outputDir = folder;
        toast(`Output folder set to ${folder}`, "success");
        renderSettingsModalBody(card, closeFn);
      }
    };

    const persistUpdaterFields = async () => {
      const updated = await call("updateSettings", JSON.stringify({
        githubRepo: content.querySelector("#updRepoInput").value.trim(),
        githubToken: content.querySelector("#updTokenInput").value.trim(),
        autoCheckUpdates: content.querySelector("#updAutoChk").checked,
        includePrerelease: content.querySelector("#updPreChk").checked,
      }));
      if (updated && typeof updated === "object") appState.settings = { ...appState.settings, ...updated };
    };
    content.querySelector("#updRepoInput").onchange = persistUpdaterFields;
    content.querySelector("#updTokenInput").onchange = persistUpdaterFields;
    content.querySelector("#updAutoChk").onchange = persistUpdaterFields;
    content.querySelector("#updPreChk").onchange = persistUpdaterFields;
    content.querySelector("#updCheckBtn").onclick = async () => {
      await persistUpdaterFields();
      silentStartupCheck = false;
      appState.updateStatus.checking = true;
      appState.updateStatus.downloaded = null;
      renderSettingsModalBody(card, closeFn);
      call("checkForUpdates", appState.settings.githubRepo || "");
    };
    const cancelBtn = content.querySelector("#updCancelBtn");
    if (cancelBtn) cancelBtn.onclick = () => call("cancelUpdateDownload");
    const dlBtn = content.querySelector("#updDownloadBtn");
    if (dlBtn && res) {
      dlBtn.onclick = () => {
        appState.updateStatus.downloading = true;
        appState.updateStatus.progressPct = 0;
        appState.updateStatus.progressMsg = "Starting download…";
        renderSettingsModalBody(card, closeFn);
        call("downloadUpdate", JSON.stringify(res));
      };
    }
    const openRelBtn = content.querySelector("#updOpenRelBtn");
    if (openRelBtn && res?.htmlUrl) openRelBtn.onclick = () => call("openUrl", res.htmlUrl);
    const instBtn = content.querySelector("#updInstallNowBtn");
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
     Universal Search (Ctrl+K — Tools + Synonyms + Documents + Recent Searches)
     ====================================================================== */
  function openCommandPalette() {
    if (window.PrismHub) window.PrismHub.openUniversalSearch();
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
    appState.version = boot.version || "1.3.0";
    appState.defaultRepo = boot.defaultRepo || "";
    appState.categories = boot.categories || [];
    appState.hubCategories = boot.hubCategories || [];
    appState.defaultQuickToolIds = boot.defaultQuickToolIds || appState.defaultQuickToolIds;
    appState.windowsAccentHex = boot.windowsAccentHex || "";
    if (Array.isArray(boot.accentPresets) && boot.accentPresets.length) {
      TE.setPresets(boot.accentPresets);
    }
    appState.tools = boot.tools || [];
    appState.toolMap = Object.fromEntries(appState.tools.map((t) => [t.id, t]));
    appState.recents = boot.recents || [];
    appState.history = boot.history || [];
    appState.settings = { ...appState.settings, ...(boot.settings || {}) };
    appState.capabilities = boot.capabilities || {};

    window.PrismHub.init({
      getTools: () => appState.tools,
      getToolMap: () => appState.toolMap,
      getHubCategories: () => appState.hubCategories,
      getDefaultQuickToolIds: () => appState.defaultQuickToolIds,
      getSettings: () => appState.settings,
      getEffectiveTheme: () => appState.settings.theme || resolveEffectiveTheme(appState.settings.themeMode),
      getWindowsAccentHex: () => appState.windowsAccentHex,
      setWindowsAccentHex: (hex) => { appState.windowsAccentHex = hex; },
      getRecents: () => appState.recents,
      setRecents: (r) => { appState.recents = r || []; },
      getHistory: () => appState.history,
      setHistory: (h) => { appState.history = h || []; },
      updateSettingsLocal: (patch) => {
        appState.settings = { ...appState.settings, ...patch };
      },
      applyThemeMode,
      applyAccentSelection,
      onAppearanceReset: (updated) => {
        appState.settings = { ...appState.settings, ...updated };
        applyThemeMode(appState.settings.themeMode || "system", true);
        refreshHomeTab();
      },
      onDocumentRenamed: (oldPath, newPath, newName) => {
        appState.tabs.forEach((t) => {
          if (t.filePath === oldPath) {
            t.filePath = newPath;
            t.title = newName;
          }
        });
        renderTabStrip();
      },
      openDirectPdf,
      createBlankPdf: createBlankAndOpen,
      openFileInfo: (info) => launchTool("pdf-editor", [info]),
      launchTool,
      openSettings: (tab) => openSettingsModal(tab || "appearance"),
      printActive: () => {
        const t = getActiveTab();
        if (t && t.onPrint) t.onPrint();
        else toast("Open a PDF tab first to print.");
      },
    });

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
