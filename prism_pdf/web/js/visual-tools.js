/* Specialized visual interactive workspaces for Sejda-grade PDF tools */

window.PrismVisualTools = (() => {
  const { call, toast, escHtml, fmtBytes } = window.PrismClient;
  const { iconSvg } = window.PrismCatalogUI;

  /* ------------------------------------------------------------------
     1. MERGE PDF (Files View / Pages View, Zoom, Add Pages, Sort, More Options)
     ------------------------------------------------------------------ */
  async function renderMerge(stage, sidebar, filesInfo, onSubmit, onPickMore) {
    const state = {
      view: "files", // files | pages
      zoom: 140,
      items: filesInfo.map((f, i) => ({ uid: `m_${i}_${Date.now()}`, info: f, pages: "all" })),
    };

    async function render() {
      stage.innerHTML = `
        <div class="field-row" style="justify-content:space-between;margin-bottom:14px;flex-wrap:wrap;">
          <div class="field-row">
            <button class="pill-toggle ${state.view === "files" ? "active" : ""}" id="mViewFiles">Files View</button>
            <button class="pill-toggle ${state.view === "pages" ? "active" : ""}" id="mViewPages">Pages View</button>
            <button class="btn-secondary" id="mAddMore">+ Add Files</button>
            <button class="btn-secondary" id="mSortAZ">Sort A–Z</button>
            <button class="btn-secondary" id="mSortZA">Sort Z–A</button>
          </div>
          <div class="field-row">
            <span class="field-label">Zoom</span>
            <input type="range" id="mZoom" min="95" max="220" value="${state.zoom}" />
          </div>
        </div>
        <div id="mGrid" class="${state.view === "pages" ? "thumb-grid" : "file-queue"}"></div>
      `;

      stage.querySelector("#mViewFiles").onclick = () => { state.view = "files"; render(); };
      stage.querySelector("#mViewPages").onclick = () => { state.view = "pages"; render(); };
      stage.querySelector("#mZoom").oninput = (e) => { state.zoom = Number(e.target.value); render(); };
      stage.querySelector("#mSortAZ").onclick = () => { state.items.sort((a, b) => a.info.name.localeCompare(b.info.name)); render(); };
      stage.querySelector("#mSortZA").onclick = () => { state.items.sort((a, b) => b.info.name.localeCompare(a.info.name)); render(); };
      stage.querySelector("#mAddMore").onclick = async () => {
        const added = await onPickMore();
        added.forEach((f, idx) => state.items.push({ uid: `m_${Date.now()}_${idx}`, info: f, pages: "all" }));
        render();
      };

      const grid = stage.querySelector("#mGrid");
      if (state.view === "files") {
        for (let idx = 0; idx < state.items.length; idx++) {
          const it = state.items[idx];
          const row = document.createElement("div");
          row.className = "file-row";
          row.innerHTML = `
            <img src="${await call("getPageUrl", it.info.path, 0, 72, 0)}" style="width:42px;height:54px;object-fit:contain;background:var(--paper-bg);border-radius:6px;" />
            <div class="file-row-meta">
              <div class="file-row-name">${escHtml(it.info.name)}</div>
              <div class="file-row-sub">${it.info.pageCount} page(s) · ${fmtBytes(it.info.sizeBytes)}</div>
            </div>
            <input type="text" class="field-input" data-pages="${idx}" value="${escHtml(it.pages)}" title="Page range (e.g. all, 1-3, 5)" style="width:110px;padding:5px 8px;font-size:12px;" />
            <div class="thumb-actions">
              <button class="mini-btn" data-up="${idx}">${iconSvg("chevronLeft", 11, "currentColor")}</button>
              <button class="mini-btn" data-dn="${idx}">${iconSvg("chevronRight", 11, "currentColor")}</button>
              <button class="mini-btn" data-rm="${idx}">${iconSvg("x", 11, "currentColor")}</button>
            </div>
          `;
          grid.appendChild(row);
        }
        grid.querySelectorAll("[data-pages]").forEach((inp) => {
          inp.oninput = (e) => { state.items[Number(inp.dataset.pages)].pages = e.target.value; };
        });
        grid.querySelectorAll("[data-up]").forEach((b) => {
          b.onclick = () => {
            const i = Number(b.dataset.up);
            if (i > 0) { [state.items[i - 1], state.items[i]] = [state.items[i], state.items[i - 1]]; render(); }
          };
        });
        grid.querySelectorAll("[data-dn]").forEach((b) => {
          b.onclick = () => {
            const i = Number(b.dataset.dn);
            if (i < state.items.length - 1) { [state.items[i + 1], state.items[i]] = [state.items[i], state.items[i + 1]]; render(); }
          };
        });
        grid.querySelectorAll("[data-rm]").forEach((b) => {
          b.onclick = () => { state.items.splice(Number(b.dataset.rm), 1); render(); };
        });
      } else {
        for (const it of state.items) {
          const total = Math.min(40, it.info.pageCount || 1);
          for (let p = 0; p < total; p++) {
            const card = document.createElement("div");
            card.className = "thumb-card";
            card.style.width = `${state.zoom}px`;
            card.innerHTML = `
              <div class="thumb-img-wrap" style="height:${Math.round(state.zoom * 1.15)}px;">
                <img src="${await call("getPageUrl", it.info.path, p, 96, 0)}" />
              </div>
              <div class="thumb-foot"><span>${escHtml(it.info.name.slice(0, 14))}</span><span>p.${p + 1}</span></div>
            `;
            grid.appendChild(card);
          }
        }
      }
    }

    sidebar.innerHTML = `
      <div style="font-weight:700;">Merge Options</div>
      <label class="checkbox-row"><input type="checkbox" id="optDoubleSided" /> Double-sided printing (pad odd pages)</label>
      <label class="checkbox-row"><input type="checkbox" id="optSameSize" /> Make all pages same size</label>
      <label class="checkbox-row"><input type="checkbox" id="optCover" /> First document is cover/title</label>
      <label class="checkbox-row"><input type="checkbox" id="optFooterName" /> Add filename to page footer</label>

      <div class="field-group">
        <label class="field-label">Bookmarks (Outline)</label>
        <select id="optBookmarks" class="field-input">
          <option value="keep_all">Keep all bookmarks</option>
          <option value="one_each">One entry per document</option>
          <option value="nested">Keep all nested under doc title</option>
          <option value="discard">Discard all</option>
        </select>
      </div>
      <div class="field-group">
        <label class="field-label">Table of Contents</label>
        <select id="optToc" class="field-input">
          <option value="none">None</option>
          <option value="filenames">Based on file names</option>
          <option value="titles">Based on document titles</option>
        </select>
      </div>
      <div class="field-group">
        <label class="field-label">Form Fields</label>
        <select id="optForms" class="field-input">
          <option value="rename">Merge (Rename existing)</option>
          <option value="merge">Merge as-is</option>
          <option value="flatten">Flatten forms</option>
          <option value="discard">Discard forms</option>
        </select>
      </div>
      <button class="btn-primary" id="runMergeBtn">Merge PDF Files</button>
    `;

    sidebar.querySelector("#runMergeBtn").onclick = () => {
      if (!state.items.length) return toast("Add at least one file to merge.", "error");
      onSubmit({
        items: state.items.map((it) => ({ path: it.info.path, pages: it.pages || "all" })),
        files: state.items.map((it) => it.info.path),
        options: {
          doubleSided: sidebar.querySelector("#optDoubleSided").checked,
          sameSize: sidebar.querySelector("#optSameSize").checked,
          firstIsCover: sidebar.querySelector("#optCover").checked,
          addFilenameFooter: sidebar.querySelector("#optFooterName").checked,
          bookmarksMode: sidebar.querySelector("#optBookmarks").value,
          tocMode: sidebar.querySelector("#optToc").value,
          formMode: sidebar.querySelector("#optForms").value,
        },
      });
    };

    render();
  }

  /* ------------------------------------------------------------------
     2. ALTERNATE & MIX
     ------------------------------------------------------------------ */
  function renderAlternateMix(stage, sidebar, filesInfo, onSubmit, onPickMore) {
    const items = filesInfo.map((f, idx) => ({ info: f, reverse: idx === 1, step: 1 }));

    function render() {
      stage.innerHTML = `
        <div class="field-row" style="justify-content:space-between;margin-bottom:12px;">
          <div class="field-label">Configure page alternation &amp; reverse duplex order</div>
          <button class="btn-secondary" id="amAddBtn">+ Add PDF</button>
        </div>
        <div class="file-queue" id="amQueue"></div>
      `;
      stage.querySelector("#amAddBtn").onclick = async () => {
        const added = await onPickMore();
        added.forEach((f) => items.push({ info: f, reverse: false, step: 1 }));
        render();
      };
      const q = stage.querySelector("#amQueue");
      items.forEach((it, idx) => {
        const row = document.createElement("div");
        row.className = "file-row";
        row.innerHTML = `
          <div class="file-row-meta">
            <div class="file-row-name">${escHtml(it.info.name)}</div>
            <div class="file-row-sub">${it.info.pageCount} pages</div>
          </div>
          <label class="checkbox-row"><input type="checkbox" ${it.reverse ? "checked" : ""} data-rev="${idx}" /> Reverse order</label>
          <div class="field-row">
            <span class="field-label">Step</span>
            <input type="number" class="field-input" value="${it.step}" min="1" max="50" style="width:60px;padding:4px 8px;" data-step="${idx}" />
          </div>
          <button class="mini-btn" data-rm="${idx}">${iconSvg("x", 11, "currentColor")}</button>
        `;
        q.appendChild(row);
      });
      q.querySelectorAll("[data-rev]").forEach((c) => { c.onchange = () => { items[Number(c.dataset.rev)].reverse = c.checked; }; });
      q.querySelectorAll("[data-step]").forEach((inp) => { inp.oninput = () => { items[Number(inp.dataset.step)].step = Number(inp.value) || 1; }; });
      q.querySelectorAll("[data-rm]").forEach((b) => { b.onclick = () => { items.splice(Number(b.dataset.rm), 1); render(); }; });
    }

    sidebar.innerHTML = `
      <div style="font-weight:700;">Alternate &amp; Mix</div>
      <p style="font-size:12.5px;color:var(--text-secondary);margin:0;">Great for combining single-sided front scans with reverse-ordered back scans.</p>
      <button class="btn-primary" id="amRunBtn">Mix PDF Files</button>
    `;
    sidebar.querySelector("#amRunBtn").onclick = () => {
      if (items.length < 2) return toast("Add at least 2 PDFs to mix.", "error");
      onSubmit({
        items: items.map((it) => ({ path: it.info.path, reverse: it.reverse, step: it.step })),
        files: items.map((it) => it.info.path),
        options: {},
      });
    };
    render();
  }

  /* ------------------------------------------------------------------
     3. ORGANIZE (Reorder, Rotate, Duplicate, Delete, Blank, Multi-PDF)
     ------------------------------------------------------------------ */
  async function renderOrganize(stage, sidebar, filesInfo, onSubmit, onPickMore) {
    const pages = [];
    filesInfo.forEach((f) => {
      for (let i = 0; i < (f.pageCount || 1); i++) {
        pages.push({ sourcePath: f.path, name: f.name, pageIndex: i, rotation: 0, blank: false });
      }
    });

    async function render() {
      stage.innerHTML = `
        <div class="field-row" style="justify-content:space-between;margin-bottom:14px;">
          <div class="field-row">
            <button class="btn-secondary" id="orgAddFiles">+ Add PDF / Images</button>
            <button class="btn-secondary" id="orgAddBlank">+ Insert Blank Page</button>
          </div>
          <span class="field-label">${pages.length} page(s)</span>
        </div>
        <div class="thumb-grid" id="orgGrid"></div>
      `;
      stage.querySelector("#orgAddFiles").onclick = async () => {
        const added = await onPickMore();
        added.forEach((f) => {
          for (let i = 0; i < (f.pageCount || 1); i++) pages.push({ sourcePath: f.path, name: f.name, pageIndex: i, rotation: 0, blank: false });
        });
        render();
      };
      stage.querySelector("#orgAddBlank").onclick = () => {
        pages.push({ sourcePath: "__blank__", name: "Blank", pageIndex: 0, rotation: 0, blank: true });
        render();
      };

      const grid = stage.querySelector("#orgGrid");
      for (let idx = 0; idx < pages.length; idx++) {
        const pg = pages[idx];
        const card = document.createElement("div");
        card.className = "thumb-card";
        card.draggable = true;
        card.innerHTML = `
          <div class="thumb-img-wrap">
            ${pg.blank ? `<span style="color:var(--paper-muted);font-size:12px;">Blank Page</span>` : `<img src="${await call("getPageUrl", pg.sourcePath, pg.pageIndex, 96, pg.rotation)}" />`}
          </div>
          <div class="thumb-foot">
            <span>#${idx + 1}</span>
            <div class="thumb-actions">
              <button class="mini-btn" data-rot="${idx}" title="Rotate 90°">${iconSvg("rotateRight", 11, "currentColor")}</button>
              <button class="mini-btn" data-dup="${idx}" title="Duplicate">${iconSvg("copy", 11, "currentColor")}</button>
              <button class="mini-btn" data-left="${idx}" title="Move Left">${iconSvg("chevronLeft", 11, "currentColor")}</button>
              <button class="mini-btn" data-right="${idx}" title="Move Right">${iconSvg("chevronRight", 11, "currentColor")}</button>
              <button class="mini-btn" data-del="${idx}" title="Delete">${iconSvg("x", 11, "currentColor")}</button>
            </div>
          </div>
        `;
        card.ondragstart = (e) => {
          card.classList.add("is-dragging");
          e.dataTransfer.setData("text/plain", String(idx));
        };
        card.ondragend = () => {
          grid.querySelectorAll(".thumb-card").forEach((c) => c.classList.remove("is-dragging", "is-drag-over"));
        };
        card.ondragover = (e) => {
          e.preventDefault();
          card.classList.add("is-drag-over");
        };
        card.ondragleave = () => { card.classList.remove("is-drag-over"); };
        card.ondrop = (e) => {
          e.preventDefault();
          card.classList.remove("is-drag-over");
          const from = Number(e.dataTransfer.getData("text/plain"));
          if (!Number.isNaN(from) && from !== idx) {
            const [moved] = pages.splice(from, 1);
            pages.splice(idx, 0, moved);
            render();
          }
        };
        grid.appendChild(card);
      }

      grid.querySelectorAll("[data-rot]").forEach((b) => { b.onclick = () => { const p = pages[Number(b.dataset.rot)]; p.rotation = (p.rotation + 90) % 360; render(); }; });
      grid.querySelectorAll("[data-dup]").forEach((b) => { b.onclick = () => { const i = Number(b.dataset.dup); pages.splice(i + 1, 0, { ...pages[i] }); render(); }; });
      grid.querySelectorAll("[data-left]").forEach((b) => { b.onclick = () => { const i = Number(b.dataset.left); if (i > 0) { [pages[i - 1], pages[i]] = [pages[i], pages[i - 1]]; render(); } }; });
      grid.querySelectorAll("[data-right]").forEach((b) => { b.onclick = () => { const i = Number(b.dataset.right); if (i < pages.length - 1) { [pages[i + 1], pages[i]] = [pages[i], pages[i + 1]]; render(); } }; });
      grid.querySelectorAll("[data-del]").forEach((b) => { b.onclick = () => { if (pages.length > 1) { pages.splice(Number(b.dataset.del), 1); render(); } }; });
    }

    sidebar.innerHTML = `
      <div style="font-weight:700;">Organize PDF</div>
      <p style="font-size:12.5px;color:var(--text-secondary);margin:0;">Drag and drop thumbnails to reorder, rotate, duplicate, or insert blank pages.</p>
      <button class="btn-primary" id="orgSaveBtn">Save Organized PDF</button>
    `;
    sidebar.querySelector("#orgSaveBtn").onclick = () => {
      onSubmit({ files: filesInfo.map((f) => f.path), options: { specs: pages } });
    };
    render();
  }

  /* ------------------------------------------------------------------
     4. DELETE PAGES & EXTRACT PAGES (Visual Thumbnail Selectors)
     ------------------------------------------------------------------ */
  async function renderSelectPages(stage, sidebar, filesInfo, toolId, onSubmit) {
    const info = filesInfo[0];
    const total = info.pageCount || 1;
    const isDelete = toolId === "delete-pdf-pages";
    const selected = new Set();

    async function render() {
      stage.innerHTML = `
        <div class="field-row" style="justify-content:space-between;margin-bottom:14px;flex-wrap:wrap;">
          <div class="field-row">
            <button class="pill-toggle" id="spAll">All</button>
            <button class="pill-toggle" id="spOdd">Odd</button>
            <button class="pill-toggle" id="spEven">Even</button>
            <button class="pill-toggle" id="spInv">Invert</button>
            <button class="pill-toggle" id="spClear">Clear</button>
          </div>
          <span class="field-label">${selected.size} / ${total} page(s) selected</span>
        </div>
        <div class="thumb-grid" id="spGrid"></div>
      `;
      stage.querySelector("#spAll").onclick = () => { for (let i = 0; i < total; i++) selected.add(i); render(); };
      stage.querySelector("#spOdd").onclick = () => { selected.clear(); for (let i = 0; i < total; i += 2) selected.add(i); render(); };
      stage.querySelector("#spEven").onclick = () => { selected.clear(); for (let i = 1; i < total; i += 2) selected.add(i); render(); };
      stage.querySelector("#spInv").onclick = () => { for (let i = 0; i < total; i++) selected.has(i) ? selected.delete(i) : selected.add(i); render(); };
      stage.querySelector("#spClear").onclick = () => { selected.clear(); render(); };

      const grid = stage.querySelector("#spGrid");
      const cap = Math.min(total, 120);
      for (let i = 0; i < cap; i++) {
        const card = document.createElement("div");
        const isSel = selected.has(i);
        card.className = `thumb-card ${isSel ? (isDelete ? "marked-delete" : "selected") : ""}`;
        card.innerHTML = `
          <div class="thumb-img-wrap">
            <img src="${await call("getPageUrl", info.path, i, 96, 0)}" />
          </div>
          <div class="thumb-foot">
            <span>Page ${i + 1}</span>
            <span>${isSel ? (isDelete ? "Delete" : "Extract") : "Click"}</span>
          </div>
        `;
        card.onclick = () => { isSel ? selected.delete(i) : selected.add(i); render(); };
        grid.appendChild(card);
      }
    }

    sidebar.innerHTML = `
      <div style="font-weight:700;">${isDelete ? "Delete Pages" : "Extract Pages"}</div>
      <div class="field-group">
        <label class="field-label">Or Enter Page Ranges (1-based)</label>
        <input type="text" id="spRangeInp" class="field-input" placeholder="e.g. 1-3, 5, 8-" />
      </div>
      ${!isDelete ? `
        <label class="checkbox-row"><input type="checkbox" id="exSep" /> Save each page as separate PDF</label>
        <label class="checkbox-row"><input type="checkbox" id="exZip" /> Bundle outputs in ZIP</label>
      ` : ""}
      <button class="btn-primary" id="spRunBtn">${isDelete ? "Remove Selected Pages" : "Extract Selected Pages"}</button>
    `;

    sidebar.querySelector("#spRunBtn").onclick = () => {
      const rangeStr = sidebar.querySelector("#spRangeInp").value.trim();
      const sorted = Array.from(selected).sort((a, b) => a - b);
      if (!rangeStr && !sorted.length) return toast("Select at least one page.", "error");
      if (isDelete) {
        onSubmit({ files: [info.path], options: { pagesToDelete: rangeStr || sorted } });
      } else {
        onSubmit({
          files: [info.path],
          options: {
            selectedPages: rangeStr || sorted,
            separateFiles: sidebar.querySelector("#exSep").checked,
            createZip: sidebar.querySelector("#exZip").checked,
          },
        });
      }
    };

    render();
  }

  /* ------------------------------------------------------------------
     5. SPLIT BY PAGES (Sejda 4 Modes + Visual Scissors Dividers!)
     ------------------------------------------------------------------ */
  async function renderSplitPages(stage, sidebar, filesInfo, onSubmit) {
    const info = filesInfo[0];
    const total = info.pageCount || 1;
    const state = {
      mode: "select_pages", // every_page | select_pages | every_x | every_even | ranges
      splitAfter: new Set(),
      everyX: 2,
      ranges: "all",
      namePattern: "[BASENAME]-[CURRENTPAGE]",
      discardBookmarks: false,
      createZip: false,
    };

    function computeChunks() {
      if (state.mode === "every_page") return Array.from({ length: total }, (_, i) => `${i + 1}`);
      if (state.mode === "every_even") {
        const out = [];
        for (let i = 1; i <= total; i += 2) out.push(i + 1 <= total ? `${i}-${i + 1}` : `${i}`);
        return out;
      }
      if (state.mode === "every_x") {
        const out = [];
        const step = Math.max(1, state.everyX);
        for (let i = 1; i <= total; i += step) out.push(`${i}-${Math.min(total, i + step - 1)}`);
        return out;
      }
      const breaks = Array.from(state.splitAfter).sort((a, b) => a - b);
      const chunks = [];
      let start = 1;
      breaks.forEach((b) => { chunks.push(start === b ? `${start}` : `${start}-${b}`); start = b + 1; });
      if (start <= total) chunks.push(start === total ? `${start}` : `${start}-${total}`);
      return chunks;
    }

    async function render() {
      const modes = [
        { id: "every_page", title: "Extract every page", desc: "1 PDF per page" },
        { id: "select_pages", title: "Select pages to split", desc: "Click scissors dividers" },
        { id: "every_x", title: "Split every X pages", desc: "Fixed page intervals" },
        { id: "every_even", title: "Split every even page", desc: "Pairs (1-2, 3-4...)" },
      ];
      const chunks = computeChunks();
      const base = info.name.replace(/\.pdf$/i, "");

      stage.innerHTML = `
        <div class="mode-cards">
          ${modes.map((m) => `
            <button class="mode-card ${state.mode === m.id ? "active" : ""}" data-mode="${m.id}">
              <div style="font-weight:700;font-size:13.5px;">${m.title}</div>
              <div style="font-size:12px;color:var(--text-secondary);margin-top:3px;">${m.desc}</div>
            </button>
          `).join("")}
        </div>
        ${state.mode === "every_x" ? `
          <div class="field-row" style="margin-bottom:14px;">
            <span class="field-label">Pages per chunk:</span>
            <input type="number" id="splitXInp" class="field-input" min="1" max="${total}" value="${state.everyX}" style="width:90px;" />
          </div>
        ` : ""}
        <div class="thumb-grid" id="splitThumbs" style="gap:6px;"></div>
        <div style="margin-top:18px;padding:12px;border-radius:12px;background:var(--surface-2);border:1px solid var(--border-subtle);">
          <div class="field-label" style="margin-bottom:6px;">Resulting Output Files Preview (${chunks.length})</div>
          <div style="display:flex;flex-wrap:wrap;gap:6px;">
            ${chunks.slice(0, 24).map((rng, idx) => `<span class="pill-toggle">${escHtml(base)}-${idx + 1}.pdf · pp.${rng}</span>`).join("")}
            ${chunks.length > 24 ? `<span class="pill-toggle">+${chunks.length - 24} more...</span>` : ""}
          </div>
        </div>
      `;

      stage.querySelectorAll("[data-mode]").forEach((b) => {
        b.onclick = () => { state.mode = b.dataset.mode; render(); };
      });
      const xInp = stage.querySelector("#splitXInp");
      if (xInp) xInp.oninput = (e) => { state.everyX = Number(e.target.value) || 2; render(); };

      const grid = stage.querySelector("#splitThumbs");
      const cap = Math.min(total, 60);
      for (let i = 0; i < cap; i++) {
        const card = document.createElement("div");
        card.className = "thumb-card";
        card.style.width = "136px";
        card.innerHTML = `
          <div class="thumb-img-wrap" style="height:152px;">
            <img src="${await call("getPageUrl", info.path, i, 84, 0)}" />
          </div>
          <div class="thumb-foot"><span>Page ${i + 1}</span></div>
        `;
        grid.appendChild(card);

        if (state.mode === "select_pages" && i < cap - 1) {
          const pgNum = i + 1;
          const div = document.createElement("div");
          div.className = `scissors-divider ${state.splitAfter.has(pgNum) ? "active" : ""}`;
          div.title = `Click to toggle split after page ${pgNum}`;
          div.innerHTML = `<div class="scissors-line"></div><div class="scissors-badge">${iconSvg("scissors", 12, "currentColor")}</div>`;
          div.onclick = () => {
            state.splitAfter.has(pgNum) ? state.splitAfter.delete(pgNum) : state.splitAfter.add(pgNum);
            render();
          };
          grid.appendChild(div);
        }
      }
    }

    sidebar.innerHTML = `
      <div style="font-weight:700;">Split Options</div>
      <div class="field-group">
        <label class="field-label">Or Split by Explicit Ranges</label>
        <input type="text" id="spExplicit" class="field-input" placeholder="e.g. 1-4, 5-8, 9-" />
      </div>
      <div class="field-group">
        <label class="field-label">Filename Pattern</label>
        <input type="text" id="spPattern" class="field-input" value="[BASENAME]-[CURRENTPAGE]" />
      </div>
      <label class="checkbox-row"><input type="checkbox" id="spDiscardBm" /> Discard bookmarks</label>
      <label class="checkbox-row"><input type="checkbox" id="spZip" /> Bundle outputs in ZIP</label>
      <button class="btn-primary" id="spExecuteBtn">Split PDF by Pages</button>
    `;
    sidebar.querySelector("#spExecuteBtn").onclick = () => {
      const explicit = sidebar.querySelector("#spExplicit").value.trim();
      onSubmit({
        files: [info.path],
        options: {
          mode: explicit ? "ranges" : state.mode,
          splitAfter: Array.from(state.splitAfter),
          everyX: state.everyX,
          ranges: explicit,
          namePattern: sidebar.querySelector("#spPattern").value || "[BASENAME]-[CURRENTPAGE]",
          discardBookmarks: sidebar.querySelector("#spDiscardBm").checked,
          createZip: sidebar.querySelector("#spZip").checked,
        },
      });
    };
    render();
  }

  /* ------------------------------------------------------------------
     6. VISUAL ROTATE
     ------------------------------------------------------------------ */
  async function renderRotate(stage, sidebar, filesInfo, onSubmit) {
    const info = filesInfo[0];
    const total = info.pageCount || 1;
    const rots = {}; // pageIndex -> delta

    async function render() {
      stage.innerHTML = `
        <div class="field-row" style="justify-content:space-between;margin-bottom:14px;flex-wrap:wrap;">
          <div class="field-row">
            <button class="pill-toggle" id="rAllLeft">All -90°</button>
            <button class="pill-toggle" id="rAllRight">All +90°</button>
            <button class="pill-toggle" id="rOdd">Odd +90°</button>
            <button class="pill-toggle" id="rEven">Even +90°</button>
            <button class="pill-toggle" id="rReset">Reset</button>
          </div>
        </div>
        <div class="thumb-grid" id="rGrid"></div>
      `;
      const applyBatch = (pred, deg) => {
        for (let i = 0; i < total; i++) if (pred(i)) rots[i] = ((rots[i] || 0) + deg + 360) % 360;
        render();
      };
      stage.querySelector("#rAllLeft").onclick = () => applyBatch(() => true, -90);
      stage.querySelector("#rAllRight").onclick = () => applyBatch(() => true, 90);
      stage.querySelector("#rOdd").onclick = () => applyBatch((i) => i % 2 === 0, 90);
      stage.querySelector("#rEven").onclick = () => applyBatch((i) => i % 2 === 1, 90);
      stage.querySelector("#rReset").onclick = () => { Object.keys(rots).forEach((k) => delete rots[k]); render(); };

      const grid = stage.querySelector("#rGrid");
      const cap = Math.min(total, 100);
      for (let i = 0; i < cap; i++) {
        const deg = rots[i] || 0;
        const card = document.createElement("div");
        card.className = "thumb-card";
        card.innerHTML = `
          <div class="thumb-img-wrap">
            <img src="${await call("getPageUrl", info.path, i, 96, deg)}" />
          </div>
          <div class="thumb-foot">
            <span>P.${i + 1} (${deg}°)</span>
            <div class="thumb-actions">
              <button class="mini-btn" data-d="-90" data-i="${i}">${iconSvg("rotateLeft", 11, "currentColor")}</button>
              <button class="mini-btn" data-d="90" data-i="${i}">${iconSvg("rotateRight", 11, "currentColor")}</button>
            </div>
          </div>
        `;
        grid.appendChild(card);
      }
      grid.querySelectorAll("[data-d]").forEach((b) => {
        b.onclick = () => {
          const i = Number(b.dataset.i);
          rots[i] = ((rots[i] || 0) + Number(b.dataset.d) + 360) % 360;
          render();
        };
      });
    }

    sidebar.innerHTML = `
      <div style="font-weight:700;">Rotate PDF Pages</div>
      <p style="font-size:12.5px;color:var(--text-secondary);margin:0;">Rotate individual thumbnails or apply bulk rotation to Odd/Even/All pages.</p>
      <button class="btn-primary" id="rSaveBtn">Save Rotated PDF</button>
    `;
    sidebar.querySelector("#rSaveBtn").onclick = () => {
      onSubmit({ files: [info.path], options: { pageRotations: rots } });
    };
    render();
  }

  /* ------------------------------------------------------------------
     7. VISUAL CROP (Interactive Drag Marquee + Auto-Trim)
     ------------------------------------------------------------------ */
  async function renderCrop(stage, sidebar, filesInfo, onSubmit) {
    const info = filesInfo[0];
    const box = { x: 0.08, y: 0.08, w: 0.84, h: 0.84 };
    const url = await call("getPageUrl", info.path, 0, 140, 0);

    stage.innerHTML = `
      <div style="text-align:center;">
        <div class="canvas-stage-wrap" id="cropWrap" style="max-width:520px;">
          <img class="page-bg" src="${url}" />
          <div class="crop-box-overlay" id="cropBox">
            <div class="crop-handle" data-h="nw" style="top:-6px;left:-6px;cursor:nwse-resize;"></div>
            <div class="crop-handle" data-h="ne" style="top:-6px;right:-6px;cursor:nesw-resize;"></div>
            <div class="crop-handle" data-h="sw" style="bottom:-6px;left:-6px;cursor:nesw-resize;"></div>
            <div class="crop-handle" data-h="se" style="bottom:-6px;right:-6px;cursor:nwse-resize;"></div>
          </div>
        </div>
      </div>
    `;

    const wrap = stage.querySelector("#cropWrap");
    const boxEl = stage.querySelector("#cropBox");
    function syncBox() {
      boxEl.style.left = `${box.x * 100}%`;
      boxEl.style.top = `${box.y * 100}%`;
      boxEl.style.width = `${box.w * 100}%`;
      boxEl.style.height = `${box.h * 100}%`;
      const dims = sidebar.querySelector("#cropReadout");
      if (dims) dims.textContent = `Area: ${Math.round(box.w * 100)}% × ${Math.round(box.h * 100)}%`;
    }

    boxEl.onmousedown = (e) => {
      e.preventDefault();
      const handle = e.target.dataset.h;
      const r = wrap.getBoundingClientRect();
      const sx = e.clientX, sy = e.clientY;
      const orig = { ...box };
      const onMove = (ev) => {
        const dx = (ev.clientX - sx) / r.width;
        const dy = (ev.clientY - sy) / r.height;
        if (!handle) {
          box.x = Math.max(0, Math.min(1 - orig.w, orig.x + dx));
          box.y = Math.max(0, Math.min(1 - orig.h, orig.y + dy));
        } else {
          if (handle.includes("e")) box.w = Math.max(0.08, Math.min(1 - orig.x, orig.w + dx));
          if (handle.includes("s")) box.h = Math.max(0.08, Math.min(1 - orig.y, orig.h + dy));
          if (handle.includes("w")) {
            const nx = Math.max(0, Math.min(orig.x + orig.w - 0.08, orig.x + dx));
            box.w = orig.w + (orig.x - nx);
            box.x = nx;
          }
          if (handle.includes("n")) {
            const ny = Math.max(0, Math.min(orig.y + orig.h - 0.08, orig.y + dy));
            box.h = orig.h + (orig.y - ny);
            box.y = ny;
          }
        }
        syncBox();
      };
      const onUp = () => { window.removeEventListener("mousemove", onMove); window.removeEventListener("mouseup", onUp); };
      window.addEventListener("mousemove", onMove);
      window.addEventListener("mouseup", onUp);
    };

    sidebar.innerHTML = `
      <div style="font-weight:700;">Crop PDF</div>
      <div id="cropReadout" class="field-label">Area: 84% × 84%</div>
      <label class="checkbox-row"><input type="checkbox" id="cropAutoTrim" /> Auto-Trim White Margins</label>
      <div class="field-group">
        <label class="field-label">Apply to Pages</label>
        <input type="text" id="cropPages" class="field-input" value="all" placeholder="all, odd, even, 1-3" />
      </div>
      <button class="btn-primary" id="cropRunBtn">Crop PDF</button>
    `;
    syncBox();

    sidebar.querySelector("#cropRunBtn").onclick = () => {
      onSubmit({
        files: [info.path],
        options: {
          autoTrim: sidebar.querySelector("#cropAutoTrim").checked,
          cropNorm: box,
          pages: sidebar.querySelector("#cropPages").value || "all",
        },
      });
    };
  }

  /* ------------------------------------------------------------------
     8. WATERMARK (Live Visual Preview)
     ------------------------------------------------------------------ */
  async function renderWatermark(stage, sidebar, filesInfo, onSubmit) {
    const info = filesInfo[0];
    const url = await call("getPageUrl", info.path, 0, 120, 0);
    const state = {
      type: "text", text: "CONFIDENTIAL", fontSize: 42, color: "#64748b",
      opacity: 0.35, angle: -35, position: "center", layer: "over", pages: "all", imagePath: "", imageDataUrl: "",
    };

    stage.innerHTML = `
      <div style="text-align:center;">
        <div class="canvas-stage-wrap" id="wmPreviewWrap" style="max-width:480px;">
          <img class="page-bg" src="${url}" />
          <div id="wmPreviewOverlay" style="position:absolute;inset:0;display:grid;place-items:center;pointer-events:none;overflow:hidden;"></div>
        </div>
      </div>
    `;

    function updatePreview() {
      const ov = stage.querySelector("#wmPreviewOverlay");
      if (state.type === "image" && state.imageDataUrl) {
        ov.innerHTML = `<img src="${state.imageDataUrl}" style="max-width:55%;opacity:${state.opacity};transform:rotate(${state.angle}deg);" />`;
      } else {
        ov.innerHTML = `<div style="font-size:${state.fontSize * 0.75}px;font-weight:700;color:${state.color};opacity:${state.opacity};transform:rotate(${state.angle}deg);white-space:nowrap;">${escHtml(state.text)}</div>`;
      }
    }

    sidebar.innerHTML = `
      <div style="font-weight:700;">Watermark (${filesInfo.length} file${filesInfo.length > 1 ? "s" : ""})</div>
      <div class="radio-pills">
        <button class="pill-toggle active" id="wmTypeText">Text</button>
        <button class="pill-toggle" id="wmTypeImg">Image</button>
      </div>
      <div id="wmTypePanel"></div>
      <div class="field-group"><label class="field-label">Opacity (${Math.round(state.opacity * 100)}%)</label><input type="range" id="wmOp" min="0.08" max="1" step="0.04" value="${state.opacity}" /></div>
      <div class="field-group"><label class="field-label">Rotation (${state.angle}°)</label><input type="range" id="wmAng" min="-90" max="90" step="5" value="${state.angle}" /></div>
      <div class="field-group">
        <label class="field-label">Position</label>
        <select id="wmPos" class="field-input">
          <option value="center">Center</option>
          <option value="tiled">Tiled Pattern</option>
          <option value="top-left">Top Left</option>
          <option value="top-right">Top Right</option>
          <option value="bottom-left">Bottom Left</option>
          <option value="bottom-right">Bottom Right</option>
        </select>
      </div>
      <div class="field-group">
        <label class="field-label">Layer Order</label>
        <select id="wmLayer" class="field-input"><option value="over">Above content</option><option value="under">Behind content</option></select>
      </div>
      <div class="field-group"><label class="field-label">Pages</label><input type="text" id="wmPages" class="field-input" value="all" /></div>
      <button class="btn-primary" id="wmRunBtn">Apply Watermark</button>
    `;

    function renderTypePanel() {
      const p = sidebar.querySelector("#wmTypePanel");
      if (state.type === "text") {
        p.innerHTML = `
          <div class="field-group" style="margin-bottom:8px;"><label class="field-label">Text</label><input type="text" id="wmTxt" class="field-input" value="${escHtml(state.text)}" /></div>
          <div class="field-row">
            <div class="field-group" style="flex:1;"><label class="field-label">Size</label><input type="number" id="wmSz" class="field-input" value="${state.fontSize}" min="12" max="140" /></div>
            <div class="field-group"><label class="field-label">Color</label><input type="color" id="wmCol" value="${state.color}" /></div>
          </div>
        `;
        p.querySelector("#wmTxt").oninput = (e) => { state.text = e.target.value; updatePreview(); };
        p.querySelector("#wmSz").oninput = (e) => { state.fontSize = Number(e.target.value) || 40; updatePreview(); };
        p.querySelector("#wmCol").oninput = (e) => { state.color = e.target.value; updatePreview(); };
      } else {
        p.innerHTML = `<button class="btn-secondary" id="wmPickImg">Choose Watermark Image...</button><div id="wmImgName" class="field-label">${state.imagePath ? escHtml(state.imagePath.split(/[\\/]/).pop()) : "No image selected"}</div>`;
        p.querySelector("#wmPickImg").onclick = async () => {
          const picked = await call("pickFiles", "images", false);
          if (picked.length) {
            state.imagePath = picked[0];
            const res = await call("readImageAsDataUrl", picked[0]);
            state.imageDataUrl = res && res.ok ? res.dataUrl : "";
            renderTypePanel();
            updatePreview();
          }
        };
      }
    }

    sidebar.querySelector("#wmTypeText").onclick = () => { state.type = "text"; sidebar.querySelector("#wmTypeText").classList.add("active"); sidebar.querySelector("#wmTypeImg").classList.remove("active"); renderTypePanel(); updatePreview(); };
    sidebar.querySelector("#wmTypeImg").onclick = () => { state.type = "image"; sidebar.querySelector("#wmTypeImg").classList.add("active"); sidebar.querySelector("#wmTypeText").classList.remove("active"); renderTypePanel(); updatePreview(); };
    sidebar.querySelector("#wmOp").oninput = (e) => { state.opacity = Number(e.target.value); updatePreview(); };
    sidebar.querySelector("#wmAng").oninput = (e) => { state.angle = Number(e.target.value); updatePreview(); };
    sidebar.querySelector("#wmPos").onchange = (e) => { state.position = e.target.value; };
    sidebar.querySelector("#wmLayer").onchange = (e) => { state.layer = e.target.value; };
    sidebar.querySelector("#wmPages").oninput = (e) => { state.pages = e.target.value; };
    sidebar.querySelector("#wmRunBtn").onclick = () => onSubmit({ files: filesInfo.map((f) => f.path), options: state });

    renderTypePanel();
    updatePreview();
  }

  /* ------------------------------------------------------------------
     9. HEADER & FOOTER / PAGE NUMBERS / BATES NUMBERING
     ------------------------------------------------------------------ */
  async function renderHeaderFooter(stage, sidebar, filesInfo, toolId, onSubmit) {
    const info = filesInfo[0];
    const url = await call("getPageUrl", info.path, 0, 110, 0);
    const isBates = toolId === "bates-numbering-pdf";
    const isPageNums = toolId === "page-numbers-pdf";

    stage.innerHTML = `
      <div style="text-align:center;">
        <div class="canvas-stage-wrap" style="max-width:480px;">
          <img class="page-bg" src="${url}" />
          <div id="hfOverlay" style="position:absolute;inset:14px;display:flex;flex-direction:column;justify-content:space-between;pointer-events:none;font-size:11px;color:var(--paper-ink);">
            <div style="display:flex;justify-content:space-between;"><span id="pvHL"></span><span id="pvHC"></span><span id="pvHR"></span></div>
            <div style="display:flex;justify-content:space-between;"><span id="pvFL"></span><span id="pvFC"></span><span id="pvFR"></span></div>
          </div>
        </div>
      </div>
    `;

    if (isBates) {
      sidebar.innerHTML = `
        <div style="font-weight:700;">Bates Numbering (${filesInfo.length} file${filesInfo.length > 1 ? "s" : ""})</div>
        <div class="field-group"><label class="field-label">Prefix</label><input type="text" id="bPref" class="field-input" value="CASE-" /></div>
        <div class="field-row">
          <div class="field-group" style="flex:1;"><label class="field-label">Start #</label><input type="number" id="bStart" class="field-input" value="1" min="1" /></div>
          <div class="field-group" style="flex:1;"><label class="field-label">Digits</label><input type="number" id="bDigits" class="field-input" value="6" min="1" max="10" /></div>
        </div>
        <div class="field-group"><label class="field-label">Suffix</label><input type="text" id="bSuf" class="field-input" value="" /></div>
        <div class="field-group">
          <label class="field-label">Position</label>
          <select id="bPos" class="field-input">
            <option value="footerRight">Footer Right</option>
            <option value="footerCenter">Footer Center</option>
            <option value="footerLeft">Footer Left</option>
            <option value="headerRight">Header Right</option>
            <option value="headerCenter">Header Center</option>
            <option value="headerLeft">Header Left</option>
          </select>
        </div>
        <button class="btn-primary" id="bRun">Apply Bates Stamp</button>
      `;
      const syncBates = () => {
        const s = `${sidebar.querySelector("#bPref").value}${String(sidebar.querySelector("#bStart").value).padStart(Number(sidebar.querySelector("#bDigits").value), "0")}${sidebar.querySelector("#bSuf").value}`;
        const map = { headerLeft: "#pvHL", headerCenter: "#pvHC", headerRight: "#pvHR", footerLeft: "#pvFL", footerCenter: "#pvFC", footerRight: "#pvFR" };
        Object.values(map).forEach((sel) => { stage.querySelector(sel).textContent = ""; });
        stage.querySelector(map[sidebar.querySelector("#bPos").value]).textContent = s;
      };
      ["#bPref", "#bStart", "#bDigits", "#bSuf", "#bPos"].forEach((s) => { sidebar.querySelector(s).oninput = syncBates; });
      syncBates();
      sidebar.querySelector("#bRun").onclick = () => onSubmit({
        files: filesInfo.map((f) => f.path),
        options: {
          prefix: sidebar.querySelector("#bPref").value,
          startNumber: Number(sidebar.querySelector("#bStart").value) || 1,
          digits: Number(sidebar.querySelector("#bDigits").value) || 6,
          suffix: sidebar.querySelector("#bSuf").value,
          position: sidebar.querySelector("#bPos").value,
        },
      });
      return;
    }

    if (isPageNums) {
      sidebar.innerHTML = `
        <div style="font-weight:700;">Page Numbers</div>
        <div class="field-group">
          <label class="field-label">Position</label>
          <select id="pnPos" class="field-input">
            <option value="footerCenter">Bottom Center</option>
            <option value="footerRight">Bottom Right</option>
            <option value="footerLeft">Bottom Left</option>
            <option value="headerRight">Top Right</option>
            <option value="headerCenter">Top Center</option>
            <option value="headerLeft">Top Left</option>
          </select>
        </div>
        <div class="field-group">
          <label class="field-label">Format</label>
          <select id="pnFmt" class="field-input">
            <option value="Page [PAGE] of [TOTAL_PAGES]">Page 1 of N</option>
            <option value="[PAGE] / [TOTAL_PAGES]">1 / N</option>
            <option value="[PAGE]">1, 2, 3</option>
            <option value="[ROMAN_PAGE]">i, ii, iii</option>
          </select>
        </div>
        <div class="field-group"><label class="field-label">Start Numbering At</label><input type="number" id="pnStart" class="field-input" value="1" min="1" /></div>
        <label class="checkbox-row"><input type="checkbox" id="pnSkip" /> Skip first (cover) page</label>
        <button class="btn-primary" id="pnRun">Add Page Numbers</button>
      `;
      sidebar.querySelector("#pnRun").onclick = () => onSubmit({
        files: filesInfo.map((f) => f.path),
        options: {
          position: sidebar.querySelector("#pnPos").value,
          format: sidebar.querySelector("#pnFmt").value,
          startNumber: Number(sidebar.querySelector("#pnStart").value) || 1,
          skipFirst: sidebar.querySelector("#pnSkip").checked,
        },
      });
      stage.querySelector("#pvFC").textContent = `Page 1 of ${info.pageCount}`;
      return;
    }

    sidebar.innerHTML = `
      <div style="font-weight:700;">Header &amp; Footer (6 Zones)</div>
      <div class="field-label">Tokens: [PAGE], [TOTAL_PAGES], [FILENAME], [DATE]</div>
      <div class="field-group"><label class="field-label">Header Left</label><input type="text" id="hfHL" class="field-input" placeholder="[FILENAME]" /></div>
      <div class="field-group"><label class="field-label">Header Center</label><input type="text" id="hfHC" class="field-input" /></div>
      <div class="field-group"><label class="field-label">Header Right</label><input type="text" id="hfHR" class="field-input" placeholder="[DATE]" /></div>
      <div class="field-group"><label class="field-label">Footer Left</label><input type="text" id="hfFL" class="field-input" /></div>
      <div class="field-group"><label class="field-label">Footer Center</label><input type="text" id="hfFC" class="field-input" value="Page [PAGE] of [TOTAL_PAGES]" /></div>
      <div class="field-group"><label class="field-label">Footer Right</label><input type="text" id="hfFR" class="field-input" /></div>
      <label class="checkbox-row"><input type="checkbox" id="hfSkip" /> Skip cover page</label>
      <button class="btn-primary" id="hfRun">Apply Header &amp; Footer</button>
    `;
    const syncHF = () => {
      stage.querySelector("#pvHL").textContent = sidebar.querySelector("#hfHL").value;
      stage.querySelector("#pvHC").textContent = sidebar.querySelector("#hfHC").value;
      stage.querySelector("#pvHR").textContent = sidebar.querySelector("#hfHR").value;
      stage.querySelector("#pvFL").textContent = sidebar.querySelector("#hfFL").value;
      stage.querySelector("#pvFC").textContent = sidebar.querySelector("#hfFC").value;
      stage.querySelector("#pvFR").textContent = sidebar.querySelector("#hfFR").value;
    };
    ["#hfHL", "#hfHC", "#hfHR", "#hfFL", "#hfFC", "#hfFR"].forEach((s) => { sidebar.querySelector(s).oninput = syncHF; });
    syncHF();
    sidebar.querySelector("#hfRun").onclick = () => onSubmit({
      files: filesInfo.map((f) => f.path),
      options: {
        headerLeft: sidebar.querySelector("#hfHL").value,
        headerCenter: sidebar.querySelector("#hfHC").value,
        headerRight: sidebar.querySelector("#hfHR").value,
        footerLeft: sidebar.querySelector("#hfFL").value,
        footerCenter: sidebar.querySelector("#hfFC").value,
        footerRight: sidebar.querySelector("#hfFR").value,
        skipFirst: sidebar.querySelector("#hfSkip").checked,
      },
    });
  }

  /* ------------------------------------------------------------------
     10. REMAINING VISUAL WORKSPACES (Split Half, Split Bookmarks, Split Text,
         Bookmarks Editor, Metadata, Extract Images, Excel Preview, HTML->PDF, Images->PDF, Rename)
     ------------------------------------------------------------------ */
  async function renderSplitHalf(stage, sidebar, filesInfo, onSubmit) {
    const info = filesInfo[0];
    const url = await call("getPageUrl", info.path, 0, 120, 0);
    let dir = "vertical", ratio = 0.5;
    stage.innerHTML = `
      <div style="text-align:center;">
        <div class="canvas-stage-wrap" style="max-width:500px;">
          <img class="page-bg" src="${url}" />
          <div id="shLine" style="position:absolute;background:var(--accent);"></div>
        </div>
      </div>
    `;
    const syncLine = () => {
      const l = stage.querySelector("#shLine");
      if (dir === "vertical") { l.style.cssText = `position:absolute;top:0;bottom:0;left:${ratio * 100}%;width:3px;background:var(--accent);`; }
      else { l.style.cssText = `position:absolute;left:0;right:0;top:${ratio * 100}%;height:3px;background:var(--accent);`; }
    };
    sidebar.innerHTML = `
      <div style="font-weight:700;">Split in Half</div>
      <div class="radio-pills">
        <button class="pill-toggle active" id="shVert">Vertical (L | R)</button>
        <button class="pill-toggle" id="shHorz">Horizontal (T / B)</button>
      </div>
      <div class="field-group"><label class="field-label">Split Line Position (<span id="shPct">50%</span>)</label><input type="range" id="shRatio" min="25" max="75" value="50" /></div>
      <label class="checkbox-row"><input type="checkbox" id="shRtl" /> Right-to-Left reading order (Manga/Arabic)</label>
      <div class="field-group"><label class="field-label">Exclude Pages (e.g. cover 1, last)</label><input type="text" id="shExcl" class="field-input" placeholder="e.g. 1" /></div>
      <button class="btn-primary" id="shRun">Split in Half</button>
    `;
    sidebar.querySelector("#shVert").onclick = () => { dir = "vertical"; sidebar.querySelector("#shVert").classList.add("active"); sidebar.querySelector("#shHorz").classList.remove("active"); syncLine(); };
    sidebar.querySelector("#shHorz").onclick = () => { dir = "horizontal"; sidebar.querySelector("#shHorz").classList.add("active"); sidebar.querySelector("#shVert").classList.remove("active"); syncLine(); };
    sidebar.querySelector("#shRatio").oninput = (e) => { ratio = Number(e.target.value) / 100; sidebar.querySelector("#shPct").textContent = `${e.target.value}%`; syncLine(); };
    syncLine();
    sidebar.querySelector("#shRun").onclick = () => onSubmit({
      files: [info.path],
      options: { direction: dir, splitRatio: ratio, rtl: sidebar.querySelector("#shRtl").checked, excludePages: sidebar.querySelector("#shExcl").value },
    });
  }

  function renderSplitBookmarks(stage, sidebar, filesInfo, onSubmit) {
    const info = filesInfo[0];
    const bms = info.bookmarks || [];
    stage.innerHTML = `
      <div style="font-weight:700;margin-bottom:10px;">Detected Document Outline (${bms.length} bookmarks)</div>
      ${bms.length ? `
        <table class="preview-table">
          <thead><tr><th>Level</th><th>Title</th><th>Start Page</th></tr></thead>
          <tbody>${bms.slice(0, 60).map((b) => `<tr><td>L${b.level}</td><td style="padding-left:${(b.level - 1) * 16}px;">${escHtml(b.title)}</td><td>${b.page}</td></tr>`).join("")}</tbody>
        </table>
      ` : `<p style="color:var(--text-secondary);">No bookmarks found in this PDF. Try "Create Bookmarks" first.</p>`}
    `;
    sidebar.innerHTML = `
      <div style="font-weight:700;">Split by Bookmarks</div>
      <div class="field-group">
        <label class="field-label">Bookmark Level</label>
        <select id="sbLvl" class="field-input"><option value="1">Level 1 (Chapters)</option><option value="2">Level 2 (Sections)</option><option value="0">All Levels</option></select>
      </div>
      <div class="field-group"><label class="field-label">Filename Pattern</label><input type="text" id="sbPat" class="field-input" value="[INDEX]-[BOOKMARK_TITLE]" /></div>
      <label class="checkbox-row"><input type="checkbox" id="sbZip" /> Bundle outputs in ZIP</label>
      <button class="btn-primary" id="sbRun" ${bms.length ? "" : "disabled"}>Split by Bookmarks</button>
    `;
    sidebar.querySelector("#sbRun").onclick = () => onSubmit({
      files: [info.path],
      options: { level: Number(sidebar.querySelector("#sbLvl").value), namePattern: sidebar.querySelector("#sbPat").value, createZip: sidebar.querySelector("#sbZip").checked },
    });
  }

  async function renderRegionTool(stage, sidebar, filesInfo, isRename, onSubmit) {
    const info = filesInfo[0];
    const url = await call("getPageUrl", info.path, 0, 120, 0);
    const rectNorm = { x: 0.1, y: 0.08, w: 0.45, h: 0.08 };
    let dragging = false;

    stage.innerHTML = `
      <div class="field-label" style="margin-bottom:10px;">Drag on the page to choose text extraction area, or enter a Regex pattern</div>
      <div style="display:grid;grid-template-columns:1fr 1fr;gap:16px;align-items:start;">
        <div class="canvas-stage-wrap" id="regWrap">
          <img class="page-bg" src="${url}" />
          <div id="regBox" style="position:absolute;border:2px solid var(--accent);background:var(--accent-soft);"></div>
        </div>
        <div id="regPreviewTable" style="max-height:480px;overflow:auto;"></div>
      </div>
    `;
    const wrap = stage.querySelector("#regWrap");
    const boxEl = stage.querySelector("#regBox");
    const syncBox = () => {
      boxEl.style.left = `${rectNorm.x * 100}%`; boxEl.style.top = `${rectNorm.y * 100}%`;
      boxEl.style.width = `${rectNorm.w * 100}%`; boxEl.style.height = `${rectNorm.h * 100}%`;
    };
    wrap.onmousedown = (e) => {
      dragging = true;
      const r = wrap.getBoundingClientRect();
      const sx = (e.clientX - r.left) / r.width, sy = (e.clientY - r.top) / r.height;
      const onMove = (ev) => {
        if (!dragging) return;
        const cx = Math.max(0, Math.min(1, (ev.clientX - r.left) / r.width));
        const cy = Math.max(0, Math.min(1, (ev.clientY - r.top) / r.height));
        rectNorm.x = Math.min(sx, cx); rectNorm.y = Math.min(sy, cy);
        rectNorm.w = Math.max(0.03, Math.abs(cx - sx)); rectNorm.h = Math.max(0.02, Math.abs(cy - sy));
        syncBox();
      };
      const onUp = () => { dragging = false; window.removeEventListener("mousemove", onMove); window.removeEventListener("mouseup", onUp); };
      window.addEventListener("mousemove", onMove); window.addEventListener("mouseup", onUp);
    };
    syncBox();

    sidebar.innerHTML = `
      <div style="font-weight:700;">${isRename ? "Batch Rename by Text" : "Split by Text"}</div>
      ${isRename ? `
        <div class="field-group"><label class="field-label">Extraction Mode</label>
          <select id="rnMode" class="field-input"><option value="region">Selected Page Area</option><option value="regex">Regex Pattern</option><option value="first_line">First Non-Empty Line</option><option value="metadata_title">PDF Metadata Title</option></select>
        </div>
      ` : ""}
      <div class="field-group"><label class="field-label">Optional Regex Pattern</label><input type="text" id="regRx" class="field-input" placeholder="e.g. Invoice #(\\d+)" /></div>
      ${isRename ? `<div class="field-row"><input type="text" id="rnPref" class="field-input" placeholder="Prefix" style="flex:1;" /><input type="text" id="rnSuf" class="field-input" placeholder="Suffix" style="flex:1;" /></div>` : `<label class="checkbox-row"><input type="checkbox" id="stZip" /> Bundle outputs in ZIP</label>`}
      <button class="btn-secondary" id="regPrevBtn">Preview Matches</button>
      <button class="btn-primary" id="regRunBtn">${isRename ? "Rename Files" : "Split by Text"}</button>
    `;

    sidebar.querySelector("#regPrevBtn").onclick = async () => {
      const rx = sidebar.querySelector("#regRx").value.trim();
      const pv = stage.querySelector("#regPreviewTable");
      if (isRename) {
        const res = await call("previewRename", JSON.stringify(filesInfo.map((f) => f.path)), JSON.stringify({
          mode: sidebar.querySelector("#rnMode").value, rectNorm, regex: rx,
          prefix: sidebar.querySelector("#rnPref").value, suffix: sidebar.querySelector("#rnSuf").value,
        }));
        pv.innerHTML = `<table class="preview-table"><thead><tr><th>Original</th><th>New Filename</th></tr></thead><tbody>${(res.rows || []).map((r) => `<tr><td>${escHtml(r.oldName)}</td><td style="color:var(--accent);">${escHtml(r.newName)}</td></tr>`).join("")}</tbody></table>`;
      } else {
        const res = await call("previewSplitText", info.path, JSON.stringify({ rectNorm: rx ? null : rectNorm, regex: rx || null }));
        pv.innerHTML = `<table class="preview-table"><thead><tr><th>Page</th><th>Extracted Key</th><th>New Doc?</th></tr></thead><tbody>${(res.rows || []).slice(0, 50).map((r) => `<tr><td>${r.page}</td><td>${escHtml(r.key)}</td><td>${r.startsNewDoc ? "Split" : ""}</td></tr>`).join("")}</tbody></table>`;
      }
    };

    sidebar.querySelector("#regRunBtn").onclick = () => {
      const rx = sidebar.querySelector("#regRx").value.trim();
      if (isRename) {
        onSubmit({
          files: filesInfo.map((f) => f.path),
          options: { mode: sidebar.querySelector("#rnMode").value, rectNorm, regex: rx, prefix: sidebar.querySelector("#rnPref").value, suffix: sidebar.querySelector("#rnSuf").value },
        });
      } else {
        onSubmit({ files: [info.path], options: { rectNorm: rx ? null : rectNorm, regex: rx || null, createZip: sidebar.querySelector("#stZip").checked } });
      }
    };
  }

  function renderBookmarksEditor(stage, sidebar, filesInfo, onSubmit) {
    const info = filesInfo[0];
    const items = (info.bookmarks || []).map((b) => ({ ...b }));

    function render() {
      stage.innerHTML = `
        <div class="field-row" style="justify-content:space-between;margin-bottom:12px;">
          <div class="field-row">
            <button class="btn-secondary" id="bmAdd">+ Add Bookmark</button>
            <button class="btn-secondary" id="bmAuto">Auto-Detect Headings</button>
          </div>
          <span class="field-label">${items.length} bookmark(s)</span>
        </div>
        <div class="file-queue" id="bmList"></div>
      `;
      stage.querySelector("#bmAdd").onclick = () => { items.push({ level: 1, title: "New Section", page: 1 }); render(); };
      stage.querySelector("#bmAuto").onclick = async () => {
        const res = await call("autoDetectBookmarks", info.path);
        const found = res.bookmarks || [];
        if (!found.length) return toast("No distinct headings detected.");
        items.splice(0, items.length, ...found);
        toast(`Detected ${found.length} headings!`, "success");
        render();
      };
      const list = stage.querySelector("#bmList");
      items.forEach((b, i) => {
        const row = document.createElement("div");
        row.className = "file-row";
        row.innerHTML = `
          <select class="field-input" style="width:78px;" data-lvl="${i}">
            <option value="1" ${b.level === 1 ? "selected" : ""}>L1</option>
            <option value="2" ${b.level === 2 ? "selected" : ""}>L2</option>
            <option value="3" ${b.level === 3 ? "selected" : ""}>L3</option>
          </select>
          <input type="text" class="field-input" style="flex:1;" value="${escHtml(b.title)}" data-t="${i}" />
          <span class="field-label">Page</span>
          <input type="number" class="field-input" style="width:74px;" min="1" max="${info.pageCount}" value="${b.page}" data-p="${i}" />
          <button class="mini-btn" data-rm="${i}">${iconSvg("x", 11, "currentColor")}</button>
        `;
        list.appendChild(row);
      });
      list.querySelectorAll("[data-lvl]").forEach((s) => { s.onchange = () => { items[Number(s.dataset.lvl)].level = Number(s.value); }; });
      list.querySelectorAll("[data-t]").forEach((inp) => { inp.oninput = () => { items[Number(inp.dataset.t)].title = inp.value; }; });
      list.querySelectorAll("[data-p]").forEach((inp) => { inp.oninput = () => { items[Number(inp.dataset.p)].page = Number(inp.value) || 1; }; });
      list.querySelectorAll("[data-rm]").forEach((b) => { b.onclick = () => { items.splice(Number(b.dataset.rm), 1); render(); }; });
    }

    sidebar.innerHTML = `
      <div style="font-weight:700;">Create Bookmarks</div>
      <p style="font-size:12.5px;color:var(--text-secondary);margin:0;">Build a clickable PDF table of contents or auto-detect headings from typography.</p>
      <button class="btn-primary" id="bmSave">Save Bookmarks</button>
    `;
    sidebar.querySelector("#bmSave").onclick = () => onSubmit({ files: [info.path], options: { bookmarks: items } });
    render();
  }

  function renderMetadataEditor(stage, sidebar, filesInfo, onSubmit) {
    const info = filesInfo[0];
    const m = info.metadata || {};
    stage.innerHTML = `
      <div style="display:grid;grid-template-columns:1fr 1fr;gap:14px;">
        <div class="field-group"><label class="field-label">Title</label><input type="text" id="mdTitle" class="field-input" value="${escHtml(m.title || "")}" /></div>
        <div class="field-group"><label class="field-label">Author</label><input type="text" id="mdAuthor" class="field-input" value="${escHtml(m.author || "")}" /></div>
        <div class="field-group"><label class="field-label">Subject</label><input type="text" id="mdSubject" class="field-input" value="${escHtml(m.subject || "")}" /></div>
        <div class="field-group"><label class="field-label">Keywords</label><input type="text" id="mdKeywords" class="field-input" value="${escHtml(m.keywords || "")}" /></div>
        <div class="field-group"><label class="field-label">Creator App</label><input type="text" id="mdCreator" class="field-input" value="${escHtml(m.creator || "")}" /></div>
        <div class="field-group"><label class="field-label">Producer</label><input type="text" id="mdProducer" class="field-input" value="${escHtml(m.producer || "")}" /></div>
      </div>
    `;
    sidebar.innerHTML = `
      <div style="font-weight:700;">PDF Metadata</div>
      <label class="checkbox-row"><input type="checkbox" id="mdClear" /> Strip ALL metadata (Privacy scrub)</label>
      <button class="btn-primary" id="mdSave">Save Metadata</button>
    `;
    sidebar.querySelector("#mdSave").onclick = () => onSubmit({
      files: [info.path],
      options: {
        clearAll: sidebar.querySelector("#mdClear").checked,
        title: stage.querySelector("#mdTitle").value,
        author: stage.querySelector("#mdAuthor").value,
        subject: stage.querySelector("#mdSubject").value,
        keywords: stage.querySelector("#mdKeywords").value,
        creator: stage.querySelector("#mdCreator").value,
        producer: stage.querySelector("#mdProducer").value,
      },
    });
  }

  async function renderExtractImages(stage, sidebar, filesInfo, onSubmit) {
    const info = filesInfo[0];
    const res = await call("inspectImages", info.path);
    const imgs = res.images || [];
    const chosen = new Set(imgs.map((i) => i.xref));

    function render() {
      stage.innerHTML = imgs.length
        ? `<div class="thumb-grid" id="eiGrid"></div>`
        : `<p style="color:var(--text-secondary);">No embedded raster images found in this PDF.</p>`;
      const grid = stage.querySelector("#eiGrid");
      if (!grid) return;
      imgs.forEach((im) => {
        const card = document.createElement("div");
        card.className = `thumb-card ${chosen.has(im.xref) ? "selected" : ""}`;
        card.innerHTML = `
          <div class="thumb-img-wrap"><img src="${im.thumbUrl}" /></div>
          <div class="thumb-foot"><span>${im.width}×${im.height} ${im.ext.toUpperCase()}</span><span>p.${im.page}</span></div>
        `;
        card.onclick = () => { chosen.has(im.xref) ? chosen.delete(im.xref) : chosen.add(im.xref); render(); };
        grid.appendChild(card);
      });
    }

    sidebar.innerHTML = `
      <div style="font-weight:700;">Extract Images (${imgs.length})</div>
      <div class="field-group">
        <label class="field-label">Format</label>
        <select id="eiFmt" class="field-input"><option value="original">Original Format</option><option value="png">Convert to PNG</option><option value="jpg">Convert to JPG</option></select>
      </div>
      <label class="checkbox-row"><input type="checkbox" id="eiZip" checked /> Package images in ZIP</label>
      <button class="btn-primary" id="eiRun" ${imgs.length ? "" : "disabled"}>Extract Selected Images</button>
    `;
    sidebar.querySelector("#eiRun").onclick = () => onSubmit({
      files: [info.path],
      options: { xrefs: Array.from(chosen), format: sidebar.querySelector("#eiFmt").value, createZip: sidebar.querySelector("#eiZip").checked },
    });
    render();
  }

  async function renderPdfExcel(stage, sidebar, filesInfo, onSubmit) {
    const info = filesInfo[0];
    stage.innerHTML = `<div class="field-label">Scanning tables in ${escHtml(info.name)}...</div>`;
    const res = await call("previewTables", info.path);
    const tables = res.tables || [];
    stage.innerHTML = `
      <div style="font-weight:700;margin-bottom:10px;">Detected Tables (${tables.length})</div>
      ${tables.length ? tables.slice(0, 8).map((t) => `
        <div style="margin-bottom:14px;padding:10px;border-radius:12px;background:var(--surface-2);overflow:auto;">
          <div class="field-label" style="margin-bottom:6px;">Page ${t.page} · Table ${t.index} (${t.rowCount}×${t.colCount})</div>
          <table class="preview-table">${t.sample.map((r) => `<tr>${r.map((c) => `<td>${escHtml(c)}</td>`).join("")}</tr>`).join("")}</table>
        </div>
      `).join("") : `<p style="color:var(--text-secondary);">No ruled tables detected; text-column fallback will be used on export.</p>`}
    `;
    sidebar.innerHTML = `
      <div style="font-weight:700;">PDF to Excel (${filesInfo.length} file${filesInfo.length > 1 ? "s" : ""})</div>
      <div class="field-group"><label class="field-label">Format</label><select id="exFmt" class="field-input"><option value="xlsx">Excel Workbook (.xlsx)</option><option value="csv">CSV (.csv)</option></select></div>
      <div class="field-group"><label class="field-label">Sheet Layout</label><select id="exSheet" class="field-input"><option value="per_table">One sheet per table</option><option value="per_page">One sheet per page</option><option value="single_sheet">Combine into single sheet</option></select></div>
      <button class="btn-primary" id="exRun">Export Spreadsheet</button>
    `;
    sidebar.querySelector("#exRun").onclick = () => onSubmit({
      files: filesInfo.map((f) => f.path),
      options: { format: sidebar.querySelector("#exFmt").value, sheetMode: sidebar.querySelector("#exSheet").value },
    });
  }

  function renderHtmlToPdf(stage, sidebar, filesInfo, onSubmit) {
    let mode = filesInfo.length ? "file" : "code";
    const defaultHtml = `<!DOCTYPE html>\n<html>\n<head>\n  <style>body{font-family:'Segoe UI',sans-serif;padding:36px;color:var(--paper-ink)}h1{color:var(--accent)}</style>\n</head>\n<body>\n  <h1>PrismPDF Report</h1>\n  <p>Rendered crisply with Chromium offline print engine.</p>\n</body>\n</html>`;
    stage.innerHTML = `
      <div class="radio-pills" style="margin-bottom:12px;">
        <button class="pill-toggle ${mode === "code" ? "active" : ""}" id="hModeCode">HTML Code</button>
        <button class="pill-toggle ${mode === "url" ? "active" : ""}" id="hModeUrl">Web URL</button>
        <button class="pill-toggle ${mode === "file" ? "active" : ""}" id="hModeFile">HTML File</button>
      </div>
      <div id="hInputWrap"></div>
    `;

    function drawInput() {
      const w = stage.querySelector("#hInputWrap");
      if (mode === "url") {
        w.innerHTML = `<input type="url" id="hUrl" class="field-input" style="width:100%;" placeholder="https://example.com" value="https://example.com" />`;
      } else if (mode === "file") {
        w.innerHTML = `<div class="file-row"><div class="file-row-meta"><div class="file-row-name">${filesInfo[0] ? escHtml(filesInfo[0].name) : "No file selected"}</div></div><button class="btn-secondary" id="hPickFile">Pick .html</button></div>`;
        w.querySelector("#hPickFile").onclick = async () => {
          const picked = await call("pickFiles", "html", false);
          if (picked.length) { filesInfo[0] = { path: picked[0], name: picked[0].split(/[\\/]/).pop() }; drawInput(); }
        };
      } else {
        w.innerHTML = `
          <div style="display:grid;grid-template-columns:1fr 1fr;gap:12px;">
            <textarea id="hCode" class="field-input" rows="16" style="font-family:var(--font-mono);font-size:12px;">${escHtml(defaultHtml)}</textarea>
            <iframe id="hPrev" style="width:100%;height:340px;background:var(--paper-bg);border-radius:10px;border:1px solid var(--border-subtle);"></iframe>
          </div>
        `;
        const ta = w.querySelector("#hCode"), ifr = w.querySelector("#hPrev");
        const sync = () => { ifr.srcdoc = ta.value; };
        ta.oninput = sync; sync();
      }
    }

    ["Code", "Url", "File"].forEach((k) => {
      stage.querySelector(`#hMode${k}`).onclick = () => {
        mode = k.toLowerCase();
        stage.querySelectorAll("[id^='hMode']").forEach((b) => b.classList.remove("active"));
        stage.querySelector(`#hMode${k}`).classList.add("active");
        drawInput();
      };
    });
    drawInput();

    sidebar.innerHTML = `
      <div style="font-weight:700;">HTML to PDF</div>
      <div class="field-group"><label class="field-label">Page Size</label><select id="hSize" class="field-input"><option value="A4">A4</option><option value="Letter">Letter</option><option value="Legal">Legal</option><option value="A3">A3</option></select></div>
      <div class="field-group"><label class="field-label">Orientation</label><select id="hOrient" class="field-input"><option value="portrait">Portrait</option><option value="landscape">Landscape</option></select></div>
      <div class="field-group"><label class="field-label">Margins</label><select id="hMargin" class="field-input"><option value="normal">Normal</option><option value="minimal">Minimal</option><option value="none">None</option></select></div>
      <label class="checkbox-row"><input type="checkbox" id="hBg" checked /> Print background colors &amp; images</label>
      <button class="btn-primary" id="hRun">Convert HTML to PDF</button>
    `;
    sidebar.querySelector("#hRun").onclick = () => {
      const val = mode === "url" ? stage.querySelector("#hUrl").value : mode === "code" ? stage.querySelector("#hCode").value : "";
      onSubmit({
        files: mode === "file" && filesInfo[0] ? [filesInfo[0].path] : [],
        options: {
          inputMode: mode, sourceValue: val,
          pageSize: sidebar.querySelector("#hSize").value,
          orientation: sidebar.querySelector("#hOrient").value,
          margin: sidebar.querySelector("#hMargin").value,
          printBackground: sidebar.querySelector("#hBg").checked,
        },
      });
    };
  }

  async function renderImagesToPdf(stage, sidebar, filesInfo, onSubmit, onPickMore) {
    const items = filesInfo.map((f) => ({ info: f, rotation: 0 }));
    async function render() {
      stage.innerHTML = `
        <div class="field-row" style="justify-content:space-between;margin-bottom:12px;">
          <button class="btn-secondary" id="i2pAdd">+ Add Images</button>
          <span class="field-label">${items.length} image(s)</span>
        </div>
        <div class="thumb-grid" id="i2pGrid"></div>
      `;
      stage.querySelector("#i2pAdd").onclick = async () => {
        const added = await onPickMore();
        added.forEach((f) => items.push({ info: f, rotation: 0 }));
        render();
      };
      const grid = stage.querySelector("#i2pGrid");
      for (let i = 0; i < items.length; i++) {
        const it = items[i];
        const card = document.createElement("div");
        card.className = "thumb-card";
        card.innerHTML = `
          <div class="thumb-img-wrap"><img src="${await call("getPageUrl", it.info.path, 0, 96, it.rotation)}" /></div>
          <div class="thumb-foot">
            <span>${escHtml(it.info.name.slice(0, 12))}</span>
            <div class="thumb-actions">
              <button class="mini-btn" data-rot="${i}">${iconSvg("rotateRight", 11, "currentColor")}</button>
              <button class="mini-btn" data-up="${i}">${iconSvg("chevronLeft", 11, "currentColor")}</button>
              <button class="mini-btn" data-rm="${i}">${iconSvg("x", 11, "currentColor")}</button>
            </div>
          </div>
        `;
        grid.appendChild(card);
      }
      grid.querySelectorAll("[data-rot]").forEach((b) => { b.onclick = () => { const it = items[Number(b.dataset.rot)]; it.rotation = (it.rotation + 90) % 360; render(); }; });
      grid.querySelectorAll("[data-up]").forEach((b) => { b.onclick = () => { const i = Number(b.dataset.up); if (i > 0) { [items[i - 1], items[i]] = [items[i], items[i - 1]]; render(); } }; });
      grid.querySelectorAll("[data-rm]").forEach((b) => { b.onclick = () => { items.splice(Number(b.dataset.rm), 1); render(); }; });
    }

    sidebar.innerHTML = `
      <div style="font-weight:700;">Images to PDF</div>
      <div class="field-group"><label class="field-label">Page Size</label><select id="iSize" class="field-input"><option value="fit">Fit to Image Size</option><option value="A4">A4</option><option value="Letter">Letter</option><option value="Legal">Legal</option></select></div>
      <div class="field-group"><label class="field-label">Orientation</label><select id="iOri" class="field-input"><option value="auto">Auto</option><option value="portrait">Portrait</option><option value="landscape">Landscape</option></select></div>
      <div class="field-group"><label class="field-label">Margins</label><select id="iMar" class="field-input"><option value="none">None</option><option value="small">Small</option><option value="large">Large</option></select></div>
      <label class="checkbox-row"><input type="checkbox" id="iSep" /> Create one PDF per image</label>
      <button class="btn-primary" id="iRun">Convert Images to PDF</button>
    `;
    sidebar.querySelector("#iRun").onclick = () => {
      if (!items.length) return toast("Add at least one image.", "error");
      onSubmit({
        items: items.map((it) => ({ path: it.info.path, rotation: it.rotation })),
        files: items.map((it) => it.info.path),
        options: {
          pageSize: sidebar.querySelector("#iSize").value,
          orientation: sidebar.querySelector("#iOri").value,
          margin: sidebar.querySelector("#iMar").value,
          separateFiles: sidebar.querySelector("#iSep").checked,
        },
      });
    };
    render();
  }

  return {
    renderMerge,
    renderAlternateMix,
    renderOrganize,
    renderSelectPages,
    renderSplitPages,
    renderRotate,
    renderCrop,
    renderWatermark,
    renderHeaderFooter,
    renderSplitHalf,
    renderSplitBookmarks,
    renderRegionTool,
    renderBookmarksEditor,
    renderMetadataEditor,
    renderExtractImages,
    renderPdfExcel,
    renderHtmlToPdf,
    renderImagesToPdf,
  };
})();
