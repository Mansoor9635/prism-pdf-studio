/* PrismPDF Studio — Action-First Hub (Home, Tools, Files, History),
   Universal Synonym Search & Custom Theme Personalization UI (v1.3.0) */

window.PrismHub = (() => {
  const { call, toast, showModal, showContextMenu, fmtBytes, escHtml } = window.PrismClient;
  const { iconSvg } = window.PrismCatalogUI;
  const TE = window.PrismThemeEngine;

  let deps = null;
  let activeNav = "home"; // home | tools | files | history
  let toolCat = "all";
  let toolQuery = "";
  let toolSortAZ = false;
  let filesSort = "recent"; // recent | name | size
  let cachedFiles = [];
  let thumbUrlCache = new Map();

  function formatRelativeDate(tsSeconds) {
    if (!tsSeconds || tsSeconds <= 0) return "";
    const diffSec = Math.max(0, Math.floor(Date.now() / 1000 - tsSeconds));
    if (diffSec < 60) return "Just now";
    const mins = Math.floor(diffSec / 60);
    if (mins < 60) return `${mins}m ago`;
    const hours = Math.floor(mins / 60);
    if (hours < 24) return `${hours}h ago`;
    const days = Math.floor(hours / 24);
    if (days < 7) return `${days}d ago`;
    try {
      return new Date(tsSeconds * 1000).toLocaleDateString(undefined, { month: "short", day: "numeric" });
    } catch (_) {
      return "";
    }
  }

  function formatMetaLine(doc) {
    const parts = [];
    if (doc.pageCount && doc.pageCount > 0) parts.push(`${doc.pageCount} ${doc.pageCount === 1 ? "page" : "pages"}`);
    if (doc.sizeBytes && doc.sizeBytes > 0) parts.push(fmtBytes(doc.sizeBytes));
    const rel = formatRelativeDate(doc.lastOpenedAt || doc.timestamp || 0);
    if (rel) parts.push(rel);
    return parts.join(" • ");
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
      } catch (_) {
        // Leave clean fallback icon
      }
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
        const sub = t.subtitle.toLowerCase();
        const syns = (t.synonyms || []).map((s) => s.toLowerCase());
        const catLbl = labelById[t.hubCategory] || "";
        const hay = `${name} ${t.id} ${sub} ${catLbl} ${syns.join(" ")}`;
        if (!tokens.every((tok) => hay.includes(tok))) return null;
        let score = 25;
        if (name === trimmed) score = 100;
        else if (name.startsWith(trimmed)) score = 85;
        else if (syns.some((s) => s === trimmed)) score = 80;
        else if (syns.some((s) => s.includes(trimmed))) score = 70;
        else if (name.includes(trimmed)) score = 65;
        else if (sub.includes(trimmed)) score = 40;
        return { tool: t, score };
      })
      .filter(Boolean)
      .sort((a, b) => b.score - a.score || a.tool.name.localeCompare(b.tool.name))
      .map((x) => x.tool);
  }

  function openDocumentRow(path) {
    if (!path) return;
    call("inspectFiles", JSON.stringify([path])).then((ins) => {
      if (ins && ins.length && !ins[0].error) {
        if (ins[0].kind === "pdf") {
          deps.openFileInfo(ins[0]);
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
      <p class="dlg-sub">Updates the filename on disk and keeps your Recent and History links in sync.</p>
      <div class="field-group" style="margin:12px 0 4px;">
        <label class="field-label" for="renNameInp">New name</label>
        <input id="renNameInp" class="field-input" type="text" value="${escHtml(stem)}" />
        <div id="renErr" class="field-error hidden"></div>
      </div>
      <div class="dlg-actions">
        <button class="btn-secondary" id="renCancel">Cancel</button>
        <button class="btn-primary" id="renApply">Rename</button>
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
          errEl.textContent = res?.error || "Could not rename this file.";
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
        <button class="btn-secondary" id="detShowFolder">${iconSvg("folder", 14, "currentColor")} Show in Explorer</button>
        <button class="btn-primary" id="detClose">Done</button>
      </div>
    `, (card, close) => {
      card.querySelector("#detShowFolder").onclick = () => call("openInExplorer", doc.path);
      card.querySelector("#detClose").onclick = close;
    });
  }

  function openDocOverflowMenu(doc, anchorEvent, opts = {}) {
    anchorEvent.stopPropagation();
    const rect = anchorEvent.currentTarget.getBoundingClientRect();
    const items = [
      { label: "Open", icon: "folder", action: () => openDocumentRow(doc.path) },
      { label: "Rename…", icon: "rename", action: () => showRenameDialog(doc, opts.onChange) },
      { label: "Show in Explorer", icon: "external", action: () => call("openInExplorer", doc.path) },
      { label: "Details…", icon: "info", action: () => showDetailsDialog(doc) },
    ];
    if (opts.allowRemoveRecent !== false) {
      items.push({ separator: true });
      items.push({
        label: "Remove from recent",
        icon: "trash",
        danger: true,
        action: async () => {
          const updated = await call("removeRecent", doc.path);
          deps.setRecents(updated);
          toast("Removed from recent list (file kept on disk).");
          if (opts.onChange) opts.onChange();
        },
      });
    }
    showContextMenu(items, rect.right - 204, rect.bottom + 4);
  }

  function buildDocRowHtml(doc, idx, opts = {}) {
    const isPdf = (doc.path || "").toLowerCase().endsWith(".pdf");
    const meta = formatMetaLine(doc);
    return `
      <div class="doc-list-row" data-doc-idx="${idx}" tabindex="0" role="button" aria-label="Open ${escHtml(doc.name)}">
        <div class="doc-mini-thumb">
          ${isPdf ? `<img data-thumb-path="${escHtml(doc.path)}" alt="" />` : ""}
          <span class="doc-mini-fallback">${iconSvg("file", 18, "var(--accent)")}</span>
        </div>
        <div class="doc-list-body">
          <div class="doc-list-name">${escHtml(doc.name)}</div>
          ${meta ? `<div class="doc-list-meta tabular">${escHtml(meta)}</div>` : ""}
        </div>
        ${opts.badge ? `<span class="doc-action-badge">${escHtml(opts.badge)}</span>` : ""}
        <button type="button" class="doc-more-btn" data-more-idx="${idx}" title="More actions" aria-label="More actions for ${escHtml(doc.name)}">
          ${iconSvg("more", 16, "currentColor")}
        </button>
      </div>
    `;
  }

  function wireDocRows(container, docs, opts = {}) {
    container.querySelectorAll(".doc-list-row").forEach((row) => {
      const doc = docs[Number(row.dataset.docIdx)];
      if (!doc) return;
      row.onclick = (e) => {
        if (e.target.closest(".doc-more-btn")) return;
        openDocumentRow(doc.path);
      };
      row.onkeydown = (e) => {
        if (e.key === "Enter" || e.key === " ") {
          e.preventDefault();
          openDocumentRow(doc.path);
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
     Hub Shell (Persistent 4-Destination Sidebar Rail + Active View)
     ====================================================================== */
  function renderHub(el, forceNav) {
    if (forceNav) activeNav = forceNav;
    const settings = deps.getSettings();
    const recents = deps.getRecents();
    const toolsCount = deps.getTools().length;
    const navItems = [
      { id: "home", label: "Home", icon: "home" },
      { id: "tools", label: "Tools", icon: "grid", badge: String(toolsCount) },
      { id: "files", label: "Files", icon: "folder" },
      { id: "history", label: "History", icon: "history" },
    ];

    el.innerHTML = `
      <div class="hub-layout">
        <aside class="hub-rail" aria-label="Primary navigation">
          <div class="hub-brand">
            <div class="hub-brand-mark">${iconSvg("file", 16, "var(--text-on-accent)")}</div>
            <div class="hub-brand-copy">
              <div class="hub-brand-name">PrismPDF Studio</div>
              <div class="hub-brand-tag">Private. Powerful. Offline.</div>
            </div>
          </div>

          <nav class="hub-nav-list" role="tablist" aria-label="Workspace views">
            ${navItems.map((it) => `
              <button type="button" class="hub-nav-item ${activeNav === it.id ? "active" : ""}" data-nav="${it.id}" role="tab" aria-selected="${activeNav === it.id ? "true" : "false"}">
                <span class="hub-nav-icon">${iconSvg(it.icon, 16, "currentColor")}</span>
                <span class="hub-nav-label">${escHtml(it.label)}</span>
                ${it.badge ? `<span class="hub-nav-badge tabular">${escHtml(it.badge)}</span>` : ""}
              </button>
            `).join("")}
          </nav>

          <div class="hub-rail-footer">
            <button type="button" class="hub-nav-item" id="hubAppearanceBtn">
              <span class="hub-nav-icon">${iconSvg("palette", 16, "currentColor")}</span>
              <span class="hub-nav-label">Appearance</span>
              <span class="hub-accent-dot" title="${escHtml(TE.getActiveAccentLabel(settings, deps.getWindowsAccentHex()))}"></span>
            </button>
            <button type="button" class="hub-nav-item" id="hubSettingsBtn">
              <span class="hub-nav-icon">${iconSvg("settings", 16, "currentColor")}</span>
              <span class="hub-nav-label">Settings</span>
            </button>
          </div>
        </aside>

        <div class="hub-content" id="hubContent" data-nav-view="${activeNav}"></div>
      </div>
    `;

    el.querySelectorAll("[data-nav]").forEach((btn) => {
      btn.onclick = () => {
        activeNav = btn.dataset.nav;
        renderHub(el);
      };
    });
    el.querySelector("#hubAppearanceBtn").onclick = () => deps.openSettings("appearance");
    el.querySelector("#hubSettingsBtn").onclick = () => deps.openSettings("general");

    const content = el.querySelector("#hubContent");
    if (activeNav === "home") renderHomeView(content, el, recents, settings);
    else if (activeNav === "tools") renderToolsView(content, el, settings);
    else if (activeNav === "files") renderFilesView(content, el);
    else if (activeNav === "history") renderHistoryView(content, el);
  }

  /* ======================================================================
     1. HOME VIEW — Action-First Dashboard (matching Android v1.3.0)
     ====================================================================== */
  function renderHomeView(content, shellEl, recents, settings) {
    const tools = deps.getTools();
    const toolMap = deps.getToolMap();
    const pinnedIds = (settings.pinnedQuickToolIds || deps.getDefaultQuickToolIds())
      .filter((id) => toolMap[id])
      .slice(0, 7);
    const quickTools = pinnedIds.map((id) => toolMap[id]);
    const recentTop = recents.slice(0, 3);

    content.innerHTML = `
      <div class="hub-page">
        <header class="hub-topbar">
          <div>
            <h1 class="hub-heading">What do you want to do?</h1>
            <p class="hub-subheading">Get started with your documents.</p>
          </div>
          <div class="hub-topbar-actions">
            <button type="button" class="hub-search-trigger" id="homeSearchBtn" aria-label="Search tools and documents">
              ${iconSvg("search", 15, "var(--text-muted)")}
              <span>Search tools &amp; files…</span>
              <kbd>Ctrl+K</kbd>
            </button>
            <button type="button" class="hub-icon-btn" id="homeSettingsBtn" title="Settings &amp; Appearance" aria-label="Settings and appearance">
              ${iconSvg("settings", 17, "currentColor")}
            </button>
          </div>
        </header>

        <section class="home-action-row" aria-label="Primary document actions">
          <div class="home-action-buttons">
            <button type="button" class="home-btn-open" id="homeOpenPdfBtn">
              ${iconSvg("folder", 18, "currentColor")}
              <span>Open a PDF</span>
            </button>
            <button type="button" class="home-btn-blank" id="homeBlankPdfBtn">
              ${iconSvg("blankPage", 17, "var(--accent)")}
              <span>Create blank PDF</span>
            </button>
          </div>
          <button type="button" class="home-drop-slot" id="homeDropBtn" aria-label="Drop PDF, images, Word, or HTML files here">
            ${iconSvg("upload", 18, "var(--accent)")}
            <div>
              <div class="home-drop-slot-title">Drop files anywhere to open locally</div>
              <div class="home-drop-slot-sub">PDF, images, Word, or HTML • 100% offline</div>
            </div>
          </button>
        </section>

        <section class="hub-section" aria-label="Recent files">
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
              <div class="hub-empty-icon">${iconSvg("file", 20, "var(--accent)")}</div>
              <div class="hub-empty-body">
                <div class="hub-empty-title">Your documents live here</div>
                <div class="hub-empty-sub">Open a PDF from your computer to start editing, signing, or organizing it.</div>
              </div>
              <button type="button" class="btn-secondary" id="homeEmptyOpenBtn">Open PDF</button>
            </div>
          `}
        </section>

        <section class="hub-section" aria-label="Quick tools">
          <div class="hub-section-head">
            <h2>Quick tools</h2>
            <button type="button" class="hub-link-btn" id="homeAllToolsBtn">All ${tools.length} tools</button>
          </div>
          <div class="quick-tools-grid">
            ${quickTools.map((t) => `
              <button type="button" class="quick-tool-tile" data-qtool="${escHtml(t.id)}" title="${escHtml(t.subtitle)}">
                <div class="quick-tool-badge">${iconSvg(t.icon, 20, "var(--on-accent-container)")}</div>
                <span class="quick-tool-label">${escHtml(t.quickLabel || t.name)}</span>
              </button>
            `).join("")}
            <button type="button" class="quick-tool-tile quick-tool-more" id="homeMoreToolsBtn" title="Browse all ${tools.length} offline PDF tools">
              <div class="quick-tool-badge more">${iconSvg("grid", 20, "var(--text-on-accent)")}</div>
              <span class="quick-tool-label">More tools</span>
            </button>
          </div>
        </section>
      </div>
    `;

    content.querySelector("#homeSearchBtn").onclick = () => openUniversalSearch();
    content.querySelector("#homeSettingsBtn").onclick = () => deps.openSettings("appearance");
    content.querySelector("#homeOpenPdfBtn").onclick = () => deps.openDirectPdf();
    content.querySelector("#homeDropBtn").onclick = () => deps.openDirectPdf();
    content.querySelector("#homeBlankPdfBtn").onclick = () => deps.createBlankPdf();
    const emptyOpen = content.querySelector("#homeEmptyOpenBtn");
    if (emptyOpen) emptyOpen.onclick = () => deps.openDirectPdf();
    const seeAll = content.querySelector("#homeSeeAllRecent");
    if (seeAll) seeAll.onclick = () => { activeNav = "files"; renderHub(shellEl); };
    content.querySelector("#homeAllToolsBtn").onclick = () => { activeNav = "tools"; renderHub(shellEl); };
    content.querySelector("#homeMoreToolsBtn").onclick = () => { activeNav = "tools"; renderHub(shellEl); };

    content.querySelectorAll("[data-qtool]").forEach((btn) => {
      btn.onclick = () => deps.launchTool(btn.dataset.qtool);
    });
    const listWrap = content.querySelector("#homeRecentList");
    if (listWrap) wireDocRows(listWrap, recentTop, { onChange: () => renderHub(shellEl) });
  }

  /* ======================================================================
     2. TOOLS HUB — All 43 Offline PDF Tools (Categories, Pin, Favorite, A–Z)
     ====================================================================== */
  function renderToolsView(content, shellEl, settings) {
    const tools = deps.getTools();
    const cats = deps.getHubCategories();
    const pinnedSet = new Set(settings.pinnedQuickToolIds || deps.getDefaultQuickToolIds());
    const favSet = new Set(settings.favoriteToolIds || []);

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
        <header class="hub-topbar">
          <div>
            <h1 class="hub-heading">All Tools</h1>
            <p class="hub-subheading">${tools.length} offline PDF utilities • pin up to 7 to Home Quick tools</p>
          </div>
          <div class="hub-topbar-actions">
            <button type="button" class="pill-toggle ${toolSortAZ ? "active" : ""}" id="toolsSortBtn" title="Sort alphabetically">
              ${iconSvg("sortAZ", 15, "currentColor")} A–Z
            </button>
          </div>
        </header>

        <div class="hub-search-field">
          ${iconSvg("search", 16, "var(--text-muted)")}
          <input type="text" id="toolsSearchInp" placeholder="Search tools (e.g. reduce size, lock, docx)…" value="${escHtml(toolQuery)}" aria-label="Search all PDF tools" />
          <button type="button" class="hub-clear-btn ${toolQuery ? "" : "hidden"}" id="toolsSearchClear" aria-label="Clear search">${iconSvg("x", 14, "currentColor")}</button>
        </div>

        <div class="chip-strip" role="tablist" aria-label="Tool categories">
          ${cats.map((c) => `
            <button type="button" class="chip-btn ${toolCat === c.id && !toolQuery.trim() ? "active" : ""}" data-hubcat="${c.id}" role="tab" aria-selected="${toolCat === c.id ? "true" : "false"}">${escHtml(c.label)}</button>
          `).join("")}
        </div>

        <div id="toolsHubGrid" class="tools-hub-grid"></div>
      </div>
    `;

    const gridEl = content.querySelector("#toolsHubGrid");
    const drawList = () => {
      const list = computeFiltered();
      if (!list.length) {
        gridEl.innerHTML = `
          <div class="hub-empty-card" style="grid-column:1 / -1;">
            <div class="hub-empty-icon">${iconSvg("search", 20, "var(--accent)")}</div>
            <div class="hub-empty-body">
              <div class="hub-empty-title">${toolCat === "favorites" && !toolQuery.trim() ? "No pinned tools yet" : "No matching tools found"}</div>
              <div class="hub-empty-sub">${toolCat === "favorites" && !toolQuery.trim() ? "Click the pin or star icon on any tool to keep it handy." : "Try searching by action like \"reduce size\", \"combine\", or \"sign\"."}</div>
            </div>
          </div>
        `;
        return;
      }

      gridEl.innerHTML = list.map((t) => {
        const isPinned = pinnedSet.has(t.id);
        const isFav = favSet.has(t.id);
        return `
          <div class="hub-tool-card" data-tool-launch="${escHtml(t.id)}" tabindex="0" role="button" aria-label="Open ${escHtml(t.name)}">
            <div class="hub-tool-badge">${iconSvg(t.icon, 19, "var(--on-accent-container)")}</div>
            <div class="hub-tool-body">
              <div class="hub-tool-name-row">
                <span class="hub-tool-name">${escHtml(t.name)}</span>
                ${t.batch ? `<span class="tool-batch-pill">Batch</span>` : ""}
              </div>
              <div class="hub-tool-sub">${escHtml(t.subtitle)}</div>
            </div>
            <div class="hub-tool-actions">
              <button type="button" class="hub-tool-icon-action ${isPinned ? "is-on" : ""}" data-pin-id="${escHtml(t.id)}" title="${isPinned ? "Unpin from Home Quick tools" : "Pin to Home Quick tools"}" aria-label="${isPinned ? "Unpin" : "Pin"} ${escHtml(t.name)}">
                ${iconSvg(isPinned ? "pinFilled" : "pin", 15, "currentColor")}
              </button>
              <button type="button" class="hub-tool-icon-action ${isFav ? "is-on" : ""}" data-fav-id="${escHtml(t.id)}" title="${isFav ? "Remove favorite" : "Add to favorites"}" aria-label="${isFav ? "Unfavorite" : "Favorite"} ${escHtml(t.name)}">
                ${iconSvg(isFav ? "starFilled" : "star", 15, "currentColor")}
              </button>
            </div>
          </div>
        `;
      }).join("");

      gridEl.querySelectorAll("[data-tool-launch]").forEach((card) => {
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

      gridEl.querySelectorAll("[data-pin-id]").forEach((btn) => {
        btn.onclick = async (e) => {
          e.stopPropagation();
          const tid = btn.dataset.pinId;
          const cur = [...(deps.getSettings().pinnedQuickToolIds || deps.getDefaultQuickToolIds())];
          let next;
          if (cur.includes(tid)) {
            next = cur.filter((x) => x !== tid);
            if (!next.length) {
              toast("Keep at least one tool pinned on Home.");
              return;
            }
          } else {
            if (cur.length >= 7) {
              toast("Home Quick tools holds up to 7 pins. Unpin one first.");
              return;
            }
            next = [...cur, tid];
          }
          const updated = await call("setPinnedQuickTools", JSON.stringify(next));
          deps.updateSettingsLocal({ pinnedQuickToolIds: updated });
          pinnedSet.clear();
          updated.forEach((x) => pinnedSet.add(x));
          drawList();
        };
      });

      gridEl.querySelectorAll("[data-fav-id]").forEach((btn) => {
        btn.onclick = async (e) => {
          e.stopPropagation();
          const tid = btn.dataset.favId;
          const updated = await call("toggleFavoriteTool", tid);
          deps.updateSettingsLocal({ favoriteToolIds: updated });
          favSet.clear();
          updated.forEach((x) => favSet.add(x));
          drawList();
        };
      });
    };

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
      content.querySelectorAll("[data-hubcat]").forEach((c) => c.classList.toggle("active", c.dataset.hubcat === toolCat));
      drawList();
      sInp.focus();
    };
    content.querySelector("#toolsSortBtn").onclick = () => {
      toolSortAZ = !toolSortAZ;
      renderToolsView(content, shellEl, deps.getSettings());
    };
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
     3. FILES VIEW — Accessible Local Documents (Recents + Outputs Folder)
     ====================================================================== */
  async function renderFilesView(content, shellEl) {
    content.innerHTML = `
      <div class="hub-page">
        <header class="hub-topbar">
          <div>
            <h1 class="hub-heading">Files</h1>
            <p class="hub-subheading" id="filesCountSub">Loading accessible documents…</p>
          </div>
          <div class="hub-topbar-actions">
            <button type="button" class="hub-icon-btn" id="filesSearchBtn" title="Search documents" aria-label="Search documents">${iconSvg("search", 16, "currentColor")}</button>
          </div>
        </header>

        <div class="files-toolbar">
          <div style="display:flex;gap:8px;flex-wrap:wrap;">
            <button type="button" class="btn-secondary" id="filesBrowseBtn">${iconSvg("folder", 15, "var(--accent)")} Browse device</button>
            <button type="button" class="btn-secondary" id="filesBlankBtn">${iconSvg("blankPage", 15, "var(--accent)")} Blank PDF</button>
          </div>
          <div class="chip-strip" role="group" aria-label="Sort files">
            ${[["recent", "Recent"], ["name", "Name"], ["size", "Size"]].map(([id, lbl]) => `
              <button type="button" class="chip-btn ${filesSort === id ? "active" : ""}" data-fsort="${id}">${lbl}</button>
            `).join("")}
          </div>
        </div>

        <div id="filesListWrap"></div>
      </div>
    `;

    content.querySelector("#filesSearchBtn").onclick = () => openUniversalSearch();
    content.querySelector("#filesBrowseBtn").onclick = () => deps.openDirectPdf();
    content.querySelector("#filesBlankBtn").onclick = () => deps.createBlankPdf();

    const drawFiles = () => {
      const sub = content.querySelector("#filesCountSub");
      const wrap = content.querySelector("#filesListWrap");
      if (!sub || !wrap) return;
      const list = [...cachedFiles];
      if (filesSort === "name") list.sort((a, b) => (a.name || "").localeCompare(b.name || ""));
      else if (filesSort === "size") list.sort((a, b) => (b.sizeBytes || 0) - (a.sizeBytes || 0));
      else list.sort((a, b) => (b.lastOpenedAt || 0) - (a.lastOpenedAt || 0));

      sub.textContent = `${list.length} accessible ${list.length === 1 ? "document" : "documents"}`;
      if (!list.length) {
        wrap.innerHTML = `
          <div class="hub-empty-card">
            <div class="hub-empty-icon">${iconSvg("folder", 20, "var(--accent)")}</div>
            <div class="hub-empty-body">
              <div class="hub-empty-title">No local documents indexed yet</div>
              <div class="hub-empty-sub">Open a PDF or save a processed output to access it quickly from here.</div>
            </div>
            <button type="button" class="btn-primary" id="filesEmptyOpenBtn">Open a PDF</button>
          </div>
        `;
        wrap.querySelector("#filesEmptyOpenBtn").onclick = () => deps.openDirectPdf();
        return;
      }
      wrap.innerHTML = `<div class="doc-list-stack">${list.map((d, i) => buildDocRowHtml(d, i)).join("")}</div>`;
      wireDocRows(wrap, list, { allowRemoveRecent: true, onChange: () => renderFilesView(content, shellEl) });
    };

    content.querySelectorAll("[data-fsort]").forEach((btn) => {
      btn.onclick = () => {
        filesSort = btn.dataset.fsort;
        content.querySelectorAll("[data-fsort]").forEach((b) => b.classList.toggle("active", b.dataset.fsort === filesSort));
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
     4. HISTORY VIEW — Opened & Processed Activity Log
     ====================================================================== */
  function renderHistoryView(content, shellEl) {
    const history = deps.getHistory() || [];
    const docs = history.map((h) => ({
      path: h.primaryOutput,
      name: h.primaryName || (h.primaryOutput || "").split(/[\\/]/).pop() || "Document",
      lastOpenedAt: h.timestamp || 0,
      lastAction: h.toolName || "Processed",
      kind: (h.primaryOutput || "").split(".").pop()?.toLowerCase() || "pdf",
      pageCount: 0,
      sizeBytes: 0,
    })).filter((d) => d.path);

    content.innerHTML = `
      <div class="hub-page">
        <header class="hub-topbar">
          <div>
            <h1 class="hub-heading">History</h1>
            <p class="hub-subheading">Recent reads &amp; processed outputs</p>
          </div>
          ${docs.length ? `<button type="button" class="btn-secondary btn-danger" id="histClearBtn">${iconSvg("trash", 14, "currentColor")} Clear history</button>` : ""}
        </header>
        <div id="histListWrap"></div>
      </div>
    `;

    const clr = content.querySelector("#histClearBtn");
    if (clr) {
      clr.onclick = () => {
        showModal(`
          <h3 class="dlg-title">Clear activity history?</h3>
          <p class="dlg-sub">This clears the history log only. Your actual PDF files on disk will not be deleted.</p>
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
            toast("History cleared.");
          };
        });
      };
    }

    const wrap = content.querySelector("#histListWrap");
    if (!docs.length) {
      wrap.innerHTML = `
        <div class="hub-empty-card">
          <div class="hub-empty-icon">${iconSvg("history", 20, "var(--accent)")}</div>
          <div class="hub-empty-body">
            <div class="hub-empty-title">No activity yet</div>
            <div class="hub-empty-sub">Documents you open, merge, compress, or convert appear here for quick reopening.</div>
          </div>
        </div>
      `;
      return;
    }

    wrap.innerHTML = `<div class="doc-list-stack">${docs.map((d, i) => buildDocRowHtml(d, i, { badge: d.lastAction })).join("")}</div>`;
    wireDocRows(wrap, docs, { allowRemoveRecent: false, onChange: () => renderHistoryView(content, shellEl) });
  }

  /* ======================================================================
     5. UNIVERSAL SEARCH (Tools + Synonyms + Documents + Recent Searches)
     ====================================================================== */
  function openUniversalSearch() {
    const modal = document.getElementById("commandPaletteModal");
    const inp = document.getElementById("cpInput");
    const resEl = document.getElementById("cpResults");
    modal.classList.remove("hidden");
    inp.placeholder = "Search tools (e.g. reduce size, lock) or documents…";
    let selIdx = 0;

    const suggestions = ["Reduce size", "Combine PDFs", "Add signature", "Lock document", "Pictures to PDF", "Remove pages"];
    const extraCommands = [
      { id: "__open", name: "Open PDF file…", subtitle: "Ctrl+O", hubLabel: "Command", icon: "folder", run: () => deps.openDirectPdf() },
      { id: "__blank", name: "Create blank PDF", subtitle: "Start an empty A4 page", hubLabel: "Command", icon: "blankPage", run: () => deps.createBlankPdf() },
      { id: "__appearance", name: "Appearance & custom accent color…", subtitle: "System / Light / Dark / 12 presets / HSV picker", hubLabel: "Command", icon: "palette", run: () => deps.openSettings("appearance") },
      { id: "__print", name: "Print active document…", subtitle: "Ctrl+P", hubLabel: "Command", icon: "print", run: () => deps.printActive() },
    ];

    function buildDocMatches(q) {
      const lower = q.toLowerCase();
      const map = new Map();
      [...(deps.getRecents() || []), ...cachedFiles].forEach((d) => {
        if (d.path && !map.has(d.path.toLowerCase())) map.set(d.path.toLowerCase(), d);
      });
      return [...map.values()]
        .filter((d) => (d.name || "").toLowerCase().includes(lower) || (d.path || "").toLowerCase().includes(lower))
        .slice(0, 6);
    }

    function draw() {
      const q = inp.value.trim();
      const recentSearches = deps.getSettings().recentSearches || [];
      const flatActions = [];

      if (!q) {
        let html = "";
        if (recentSearches.length) {
          html += `
            <div class="cp-section-head">
              <span>Recent searches</span>
              <button type="button" class="hub-link-btn" id="cpClearRecent" style="font-size:11px;">Clear</button>
            </div>
            <div class="cp-chip-row">
              ${recentSearches.map((rs) => `<button type="button" class="chip-btn" data-cp-q="${escHtml(rs)}">${escHtml(rs)}</button>`).join("")}
            </div>
          `;
        }
        html += `
          <div class="cp-section-head"><span>Try searching</span></div>
          <div class="cp-chip-row">
            ${suggestions.map((sg) => `<button type="button" class="chip-btn" data-cp-q="${escHtml(sg)}">${escHtml(sg)}</button>`).join("")}
          </div>
          <div class="cp-section-head"><span>Quick commands</span></div>
        `;
        extraCommands.forEach((cmd) => {
          const idx = flatActions.length;
          flatActions.push(() => cmd.run());
          html += `
            <button type="button" class="cp-item ${idx === selIdx ? "active" : ""}" data-cpidx="${idx}">
              <div class="cp-item-left">
                <span class="cp-icon-badge">${iconSvg(cmd.icon, 15, "var(--on-accent-container)")}</span>
                <div style="min-width:0;">
                  <div class="cp-item-title">${escHtml(cmd.name)}</div>
                  <div class="cp-item-sub">${escHtml(cmd.subtitle)}</div>
                </div>
              </div>
              <span class="cp-item-cat">${escHtml(cmd.hubLabel)}</span>
            </button>
          `;
        });
        resEl.innerHTML = html;
        const clr = resEl.querySelector("#cpClearRecent");
        if (clr) {
          clr.onclick = async () => {
            const empty = await call("clearRecentSearches");
            deps.updateSettingsLocal({ recentSearches: empty });
            draw();
          };
        }
        resEl.querySelectorAll("[data-cp-q]").forEach((b) => {
          b.onclick = () => { inp.value = b.dataset.cpQ; selIdx = 0; draw(); inp.focus(); };
        });
      } else {
        const lower = q.toLowerCase();
        const cmdMatches = extraCommands.filter((c) => c.name.toLowerCase().includes(lower) || c.subtitle.toLowerCase().includes(lower));
        const toolMatches = scoreTools(deps.getTools(), q).slice(0, 10);
        const docMatches = buildDocMatches(q);

        if (!cmdMatches.length && !toolMatches.length && !docMatches.length) {
          resEl.innerHTML = `
            <div style="padding:28px 16px;text-align:center;color:var(--text-muted);font-size:13px;">
              No matching tools or documents for "${escHtml(q)}".
            </div>
          `;
          return;
        }

        let html = "";
        if (toolMatches.length) {
          html += `<div class="cp-section-head"><span>Tools (${toolMatches.length})</span></div>`;
          toolMatches.forEach((t) => {
            const idx = flatActions.length;
            flatActions.push(async () => {
              const rs = await call("recordRecentSearch", q);
              deps.updateSettingsLocal({ recentSearches: rs });
              deps.launchTool(t.id);
            });
            html += `
              <button type="button" class="cp-item ${idx === selIdx ? "active" : ""}" data-cpidx="${idx}">
                <div class="cp-item-left">
                  <span class="cp-icon-badge">${iconSvg(t.icon, 15, "var(--on-accent-container)")}</span>
                  <div style="min-width:0;">
                    <div class="cp-item-title">${escHtml(t.name)}</div>
                    <div class="cp-item-sub">${escHtml(t.subtitle)}</div>
                  </div>
                </div>
                <span class="cp-item-cat">Tool</span>
              </button>
            `;
          });
        }
        if (docMatches.length) {
          html += `<div class="cp-section-head"><span>Documents (${docMatches.length})</span></div>`;
          docMatches.forEach((d) => {
            const idx = flatActions.length;
            flatActions.push(async () => {
              const rs = await call("recordRecentSearch", q);
              deps.updateSettingsLocal({ recentSearches: rs });
              openDocumentRow(d.path);
            });
            html += `
              <button type="button" class="cp-item ${idx === selIdx ? "active" : ""}" data-cpidx="${idx}">
                <div class="cp-item-left">
                  <span class="cp-icon-badge">${iconSvg("file", 15, "var(--on-accent-container)")}</span>
                  <div style="min-width:0;">
                    <div class="cp-item-title">${escHtml(d.name)}</div>
                    <div class="cp-item-sub">${escHtml(formatMetaLine(d) || d.path)}</div>
                  </div>
                </div>
                <span class="cp-item-cat">Document</span>
              </button>
            `;
          });
        }
        if (cmdMatches.length) {
          html += `<div class="cp-section-head"><span>Commands</span></div>`;
          cmdMatches.forEach((c) => {
            const idx = flatActions.length;
            flatActions.push(() => c.run());
            html += `
              <button type="button" class="cp-item ${idx === selIdx ? "active" : ""}" data-cpidx="${idx}">
                <div class="cp-item-left">
                  <span class="cp-icon-badge">${iconSvg(c.icon, 15, "var(--on-accent-container)")}</span>
                  <div style="min-width:0;">
                    <div class="cp-item-title">${escHtml(c.name)}</div>
                    <div class="cp-item-sub">${escHtml(c.subtitle)}</div>
                  </div>
                </div>
                <span class="cp-item-cat">Command</span>
              </button>
            `;
          });
        }
        resEl.innerHTML = html;
      }

      selIdx = Math.max(0, Math.min(selIdx, Math.max(0, flatActions.length - 1)));
      resEl.querySelectorAll("[data-cpidx]").forEach((b) => {
        const i = Number(b.dataset.cpidx);
        b.classList.toggle("active", i === selIdx);
        b.onclick = () => {
          modal.classList.add("hidden");
          if (flatActions[i]) flatActions[i]();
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

  /* ======================================================================
     6. APPEARANCE PANEL & NATIVE CANVAS HSV + HEX CUSTOM COLOR PICKER
     ====================================================================== */
  function openCustomColorPicker(initialHex, effectiveTheme, onApply) {
    const startHex = TE.parseHexColor(initialHex) || TE.DEFAULT_ACCENT_HEX;
    let [hue, sat, val] = TE.hexToHsv(startHex);
    let hexText = startHex;
    let hexError = null;
    const isDark = effectiveTheme !== "light";
    const surfaceHex = isDark ? "#1A1E24" : "#FFFFFF";

    showModal(`
      <h3 class="dlg-title">Custom accent color</h3>
      <div class="cpicker-sv-wrap">
        <canvas id="svPadCanvas" width="420" height="190" class="cpicker-sv-canvas" aria-label="Saturation and brightness picker"></canvas>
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
          <input type="text" id="cpickerHexInp" class="field-input mono" value="${escHtml(hexText)}" placeholder="#509CF8" maxlength="9" />
          <div id="cpickerErr" class="field-error hidden"></div>
        </div>
      </div>
      <div id="cpickerContrast" class="cpicker-contrast"></div>
      <div class="dlg-actions">
        <button type="button" class="btn-secondary" id="cpickerCancel">Cancel</button>
        <button type="button" class="btn-primary" id="cpickerApply">Apply</button>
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

      // Paint rainbow hue bar once
      const hg = hueCtx.createLinearGradient(0, 0, hueCanvas.width, 0);
      [
        [0, "#FF0000"], [1 / 6, "#FFFF00"], [2 / 6, "#00FF00"],
        [3 / 6, "#00FFFF"], [4 / 6, "#0000FF"], [5 / 6, "#FF00FF"], [1, "#FF0000"],
      ].forEach(([stop, col]) => hg.addColorStop(stop, col));
      hueCtx.fillStyle = hg;
      hueCtx.fillRect(0, 0, hueCanvas.width, hueCanvas.height);

      const drawSvPad = () => {
        const w = svCanvas.width;
        const h = svCanvas.height;
        svCtx.fillStyle = TE.hsvToHex(hue, 1, 1);
        svCtx.fillRect(0, 0, w, h);
        const whiteGrad = svCtx.createLinearGradient(0, 0, w, 0);
        whiteGrad.addColorStop(0, "rgba(255,255,255,1)");
        whiteGrad.addColorStop(1, "rgba(255,255,255,0)");
        svCtx.fillStyle = whiteGrad;
        svCtx.fillRect(0, 0, w, h);
        const blackGrad = svCtx.createLinearGradient(0, 0, 0, h);
        blackGrad.addColorStop(0, "rgba(0,0,0,0)");
        blackGrad.addColorStop(1, "rgba(0,0,0,1)");
        svCtx.fillStyle = blackGrad;
        svCtx.fillRect(0, 0, w, h);
      };

      const syncReadout = (updateInput = true) => {
        const rawHex = TE.hsvToHex(hue, sat, val);
        const tuned = TE.deriveAccessibleAccent(rawHex, isDark, surfaceHex);
        const onCol = TE.bestOnColor(tuned);
        const btnRatio = TE.contrastRatio(onCol, tuned);
        const surfRatio = TE.contrastRatio(tuned, surfaceHex);

        // Clamp thumb centers inside pad boundaries so the ring is never clipped
        const padRect = svCanvas.getBoundingClientRect();
        const pw = padRect.width || 420;
        const ph = padRect.height || 186;
        const tx = Math.max(10, Math.min(pw - 10, sat * pw));
        const ty = Math.max(10, Math.min(ph - 10, (1 - val) * ph));
        svThumb.style.left = `${tx}px`;
        svThumb.style.top = `${ty}px`;
        svThumb.style.background = rawHex;

        const hueRect = hueCanvas.getBoundingClientRect();
        const hw = hueRect.width || 420;
        const hx = Math.max(9, Math.min(hw - 9, (hue / 360) * hw));
        hueThumb.style.left = `${hx}px`;
        hueThumb.style.background = TE.hsvToHex(hue, 1, 1);

        swatch.style.background = tuned;
        swatch.style.color = onCol;
        contrastEl.textContent = `Contrast: ${btnRatio.toFixed(1)}:1 button • ${surfRatio.toFixed(1)}:1 on surface (auto-tuned for readability)`;
        contrastEl.style.color = btnRatio >= 4.5 && surfRatio >= 3.0 ? "var(--success)" : "var(--warning)";

        if (updateInput) {
          hexText = rawHex;
          hexInp.value = rawHex;
          hexError = null;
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
          const nx = Math.max(0, Math.min(1, (clientX - r.left) / r.width));
          const ny = Math.max(0, Math.min(1, (clientY - r.top) / r.height));
          onMove(nx, ny);
        };
        targetEl.onpointerdown = (e) => {
          targetEl.setPointerCapture(e.pointerId);
          handle(e.clientX, e.clientY);
        };
        targetEl.onpointermove = (e) => {
          if (e.buttons === 1) handle(e.clientX, e.clientY);
        };
      };

      bindDrag(svCanvas, (nx, ny) => {
        sat = nx;
        val = 1 - ny;
        syncReadout(true);
      });
      bindDrag(hueCanvas, (nx) => {
        hue = nx * 359.9;
        drawSvPad();
        syncReadout(true);
      });

      hexInp.oninput = () => {
        hexText = hexInp.value;
        hexError = TE.validateHexError(hexText);
        if (hexError) {
          errEl.textContent = hexError;
          errEl.classList.remove("hidden");
          applyBtn.disabled = true;
        } else {
          errEl.classList.add("hidden");
          applyBtn.disabled = false;
          const parsed = TE.parseHexColor(hexText);
          [hue, sat, val] = TE.hexToHsv(parsed);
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
            <span class="ap-btn-primary">Primary</span>
            <span class="ap-btn-secondary">Secondary</span>
            <span class="ap-icon-tile">${iconSvg("file", 16, "var(--on-accent-container)")}</span>
          </div>
          <div class="ap-progress-track"><div class="ap-progress-fill"></div></div>
          <div class="ap-preview-bar">
            <span class="ap-nav-pill">${iconSvg("home", 13, "currentColor")} Home</span>
            <span class="ap-text-primary">Primary text</span>
            <span class="ap-text-muted">Muted</span>
          </div>
        </section>

        <section class="ap-card">
          <div class="ap-card-title">Theme mode</div>
          <div class="ap-mode-row" role="group" aria-label="Theme mode">
            ${[
              ["system", "System", "desktop"],
              ["light", "Light", "sun"],
              ["dark", "Dark", "moon"],
              ["high-contrast", "High contrast", "contrast"],
            ].map(([val, lbl, ic]) => `
              <button type="button" class="ap-mode-chip ${(s.themeMode || "system") === val ? "active" : ""}" data-thememode="${val}">
                ${iconSvg(ic, 14, "currentColor")}
                <span>${lbl}</span>
              </button>
            `).join("")}
          </div>
        </section>

        <section class="ap-card ap-switch-card">
          <div class="ap-switch-left">
            <div class="ap-icon-tile">${iconSvg("sparkles", 16, "var(--on-accent-container)")}</div>
            <div>
              <div class="ap-switch-title">Use Windows system accent color</div>
              <div class="ap-switch-sub">${winAccent ? `Matches your Windows color (${escHtml(winAccent)}).` : "Not available on this system — falls back to Prism Blue."}</div>
            </div>
          </div>
          <label class="prism-switch" aria-label="Use Windows system accent color">
            <input type="checkbox" id="apSysAccentChk" ${src === "system" ? "checked" : ""} />
            <span class="prism-switch-track"><span class="prism-switch-thumb"></span></span>
          </label>
        </section>

        <section class="ap-card">
          <div class="ap-accent-head">
            <div class="ap-card-title" style="margin:0;">Accent color</div>
            <span class="ap-accent-name">${escHtml(activeLabel)}</span>
          </div>
          <div class="ap-swatch-grid" role="radiogroup" aria-label="Accent color presets">
            ${presets.map((p) => {
              const selected = src === "preset" && (s.presetAccentId || TE.DEFAULT_PRESET_ID) === p.id;
              const checkColor = TE.bestOnColor(p.hex);
              return `
                <button type="button" class="ap-swatch ${selected ? "selected" : ""}" data-preset="${escHtml(p.id)}" title="${escHtml(p.name)} (${escHtml(p.hex)})" aria-label="${escHtml(p.name)}" aria-checked="${selected ? "true" : "false"}" role="radio" style="background:${escHtml(p.hex)};">
                  ${selected ? iconSvg("check", 16, checkColor) : ""}
                </button>
              `;
            }).join("")}
          </div>
          <button type="button" class="ap-custom-btn ${src === "custom" ? "selected" : ""}" id="apCustomColorBtn">
            <span class="ap-custom-dot" style="background:${escHtml(TE.parseHexColor(s.customAccentHex) || TE.DEFAULT_ACCENT_HEX)};"></span>
            ${iconSvg("eyedropper", 15, "var(--accent)")}
            <span>${src === "custom" ? `Custom color (${escHtml(TE.parseHexColor(s.customAccentHex))})` : "Custom color"}</span>
          </button>
        </section>

        <div class="ap-footer-actions">
          <button type="button" class="btn-secondary" id="apResetAppearanceBtn">${iconSvg("colorReset", 14, "currentColor")} Reset appearance</button>
          <button type="button" class="btn-secondary" id="apRestoreQuickBtn">${iconSvg("refresh", 14, "currentColor")} Restore default quick tools</button>
        </div>
      </div>
    `;

    container.querySelectorAll("[data-thememode]").forEach((btn) => {
      btn.onclick = () => {
        deps.applyThemeMode(btn.dataset.thememode);
        rerender();
      };
    });

    container.querySelector("#apSysAccentChk").onchange = async (e) => {
      let nextWin = deps.getWindowsAccentHex();
      if (e.target.checked && !nextWin) {
        nextWin = (await call("getSystemAccentColor")) || "";
        if (nextWin) deps.setWindowsAccentHex(nextWin);
      }
      await deps.applyAccentSelection({
        accentSource: e.target.checked ? "system" : "preset",
      });
      rerender();
    };

    container.querySelectorAll("[data-preset]").forEach((btn) => {
      btn.onclick = async () => {
        await deps.applyAccentSelection({
          accentSource: "preset",
          presetAccentId: btn.dataset.preset,
        });
        rerender();
      };
    });

    container.querySelector("#apCustomColorBtn").onclick = () => {
      openCustomColorPicker(s.customAccentHex || TE.DEFAULT_ACCENT_HEX, effectiveTheme, async (chosenHex) => {
        await deps.applyAccentSelection({
          accentSource: "custom",
          customAccentHex: chosenHex,
        });
        deps.openSettings("appearance");
        toast(`Accent set to ${chosenHex}`, "success");
      });
    };

    container.querySelector("#apResetAppearanceBtn").onclick = async () => {
      const updated = await call("resetAppearance");
      if (updated) deps.onAppearanceReset(updated);
      toast("Appearance reset to System + Prism Blue.", "success");
      rerender();
    };

    container.querySelector("#apRestoreQuickBtn").onclick = async () => {
      const defs = deps.getDefaultQuickToolIds();
      const updated = await call("setPinnedQuickTools", JSON.stringify(defs));
      deps.updateSettingsLocal({ pinnedQuickToolIds: updated });
      toast("Home quick tools restored to defaults.", "success");
    };
  }

  return {
    init: (d) => { deps = d; },
    renderHub,
    openUniversalSearch,
    renderAppearanceSection,
    getActiveNav: () => activeNav,
  };
})();
