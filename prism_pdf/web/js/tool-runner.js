/* Unified tool workflow runner: Dropzone -> Visual/Batch Workspace -> Cancellable Progress -> Results */

window.PrismRunner = (() => {
  const { call, runTool, cancelJob, toast, escHtml, fmtBytes } = window.PrismClient;
  const { iconSvg, TOOL_SCHEMAS } = window.PrismCatalogUI;
  const VT = window.PrismVisualTools;

  let activeDropHandler = null;
  function handleDroppedFiles(paths) {
    if (activeDropHandler) activeDropHandler(paths);
  }

  function releaseFiles(filesInfo) {
    (filesInfo || []).forEach((f) => {
      if (f && f.path) call("releaseDocument", f.path).catch(() => {});
    });
  }

  function openTool(container, tool, context) {
    const state = {
      filesInfo: context.initialFiles || [],
      step: "landing", // landing | workspace | processing | results
    };

    if (tool.id === "html-to-pdf" || state.filesInfo.length > 0) {
      state.step = "workspace";
    }

    function updateTab(patch) {
      if (context.updateTab) context.updateTab(patch);
    }

    function render() {
      if (state.step === "landing") renderLanding();
      else if (state.step === "workspace") renderWorkspace();
    }

    async function loadPaths(paths) {
      if (!paths || !paths.length) return;
      const inspected = await call("inspectFiles", JSON.stringify(paths));
      const valid = inspected.filter((f) => !f.error);
      inspected.filter((f) => f.error).forEach((f) =>
        toast(`Could not open ${f.name}: ${f.error}. Check the file format and try again.`, "error", 5000)
      );
      if (!valid.length) return;

      if (tool.multiple) state.filesInfo = [...state.filesInfo, ...valid];
      else { releaseFiles(state.filesInfo); state.filesInfo = [valid[0]]; }
      state.step = "workspace";
      render();
    }

    activeDropHandler = (paths) => {
      if (!context.isActiveTab || context.isActiveTab()) {
        if (state.step === "landing" || (state.step === "workspace" && tool.multiple)) loadPaths(paths);
        else toast("Close or reset this tab before opening a different file here.");
      }
    };

    function renderLanding() {
      updateTab({ title: tool.name, filePath: "", dirty: false, onSave: null, onPrint: null });
      const history = (context.getHistory() || []).filter((h) => h.primaryOutput && h.primaryOutput.toLowerCase().endsWith(".pdf"));
      const acceptLabel = {
        pdf: "PDF documents",
        pdf_or_blank: "PDF documents (or start blank)",
        pdf_or_image: "PDF and image files",
        images: "JPG, PNG, WebP, BMP, TIFF, GIF",
        word: "Word (.docx, .doc, .rtf)",
        html: "HTML files, markup, or URLs",
      }[tool.inputKind] || "Files";

      container.innerHTML = `
        <div class="tool-shell">
          <div class="tool-header">
            <div class="tool-header-left">
              <button class="btn-secondary" id="tlBack" aria-label="Close tab">${iconSvg("arrowLeft", 16, "currentColor")} Close</button>
              <div class="tool-tile-icon" style="width:32px;height:32px;color:var(--accent);">${iconSvg(tool.icon, 18, "currentColor")}</div>
              <div>
                <h1>${escHtml(tool.name)}</h1>
                <p>${escHtml(tool.subtitle)}</p>
              </div>
            </div>
          </div>

          <div class="dropzone-panel">
            <div class="dropzone-icon">${iconSvg(tool.icon, 24, "currentColor")}</div>
            <div>
              <h2 style="margin:0 0 4px;font-size:16px;font-weight:600;">Drop ${escHtml(acceptLabel)} here</h2>
              <p style="margin:0;color:var(--text-secondary);font-size:12px;">Processed locally on this PC with no cloud uploads or page limits.</p>
            </div>
            <div class="dropzone-actions">
              <button class="btn-primary" id="tlPickBtn">${iconSvg("folder", 16, "currentColor")} Select ${tool.multiple ? "files" : "file"}</button>
              ${tool.inputKind === "pdf_or_blank" ? `<button class="btn-secondary" id="tlBlankBtn">${iconSvg("blankPage", 16, "currentColor")} Blank PDF</button>` : ""}
            </div>
          </div>

          ${history.length && tool.inputKind.includes("pdf") ? `
            <div class="recent-panel" style="margin-top:16px;">
              <div class="panel-header-row"><span>Recent files</span></div>
              <div>
                ${history.slice(0, 6).map((h) => `
                  <button class="ledger-row" data-recpath="${escHtml(h.primaryOutput)}">
                    <div class="ledger-row-name">${iconSvg("file", 16, "var(--text-muted)")}<span>${escHtml(h.primaryName)}</span></div>
                    <span class="ledger-row-tool">${escHtml(h.toolName)}</span>
                  </button>
                `).join("")}
              </div>
            </div>
          ` : ""}
        </div>
      `;

      container.querySelector("#tlBack").onclick = () => { activeDropHandler = null; context.goHome(); };
      container.querySelector("#tlPickBtn").onclick = async () => {
        const paths = await call("pickFiles", tool.inputKind, Boolean(tool.multiple));
        await loadPaths(paths);
      };
      const blankBtn = container.querySelector("#tlBlankBtn");
      if (blankBtn) {
        blankBtn.onclick = async () => {
          const size = window.PrismChrome?.getSettings?.()?.defaultBlankSize || "A4";
          const info = await call("createBlankDocument", size);
          state.filesInfo = [info];
          state.step = "workspace";
          render();
        };
      }
      container.querySelectorAll("[data-recpath]").forEach((b) => {
        b.onclick = () => loadPaths([b.dataset.recpath]);
      });
    }

    let lastEditorSnapshot = null;

    function renderWorkspace() {
      if (tool.workspace === "editor" || tool.workspace === "fill_sign" || tool.workspace === "form_builder") {
        const f = state.filesInfo[0];
        updateTab({ title: f.name, filePath: f.path, dirty: false });
        window.PrismEditor.renderStudio(
          container,
          tool,
          f,
          (payload, snapshotState) => {
            lastEditorSnapshot = snapshotState || null;
            executeJob(payload);
          },
          () => {
            releaseFiles(state.filesInfo);
            updateTab({ dirty: false, onSave: null, onPrint: null });
            state.step = "landing";
            state.filesInfo = [];
            lastEditorSnapshot = null;
            render();
          },
          {
            updateTab,
            isActiveTab: context.isActiveTab || (() => true),
            launchTool: context.launchTool,
            initialEditorState: lastEditorSnapshot,
          }
        );
        return;
      }

      updateTab({
        title: state.filesInfo.length > 1 ? `${tool.name} (${state.filesInfo.length})` : (state.filesInfo[0]?.name || tool.name),
        filePath: state.filesInfo[0]?.path || "",
        dirty: false,
        onSave: null,
        onPrint: null,
      });

      container.innerHTML = `
        <div class="tool-shell">
          <div class="tool-breadcrumb">
            <button type="button" class="bc-link" id="wsBcHome">Home</button>
            <span class="bc-sep">›</span>
            <button type="button" class="bc-link" id="wsBcTools">All tools</button>
            <span class="bc-sep">›</span>
            <span class="bc-current">${escHtml(tool.name)}</span>
          </div>
          <div class="tool-header">
            <div class="tool-header-left">
              <div class="tool-tile-icon" style="width:36px;height:36px;">${iconSvg(tool.icon, 18, "currentColor")}</div>
              <div>
                <h1>${escHtml(tool.name)}</h1>
                <p>${escHtml(tool.subtitle)}</p>
              </div>
            </div>
            <div style="display:flex;gap:8px;align-items:center;">
              <button class="btn-secondary" id="wsChangeFile">Change files</button>
              <button class="btn-ghost" id="wsBack">${iconSvg("x", 14, "currentColor")} Close</button>
            </div>
          </div>

          <div class="workspace-grid">
            <div class="workspace-stage" id="wsStage"></div>
            <aside class="workspace-sidebar" id="wsSidebar"></aside>
          </div>
        </div>
      `;

      const closeWs = () => {
        activeDropHandler = null;
        releaseFiles(state.filesInfo);
        context.goHome();
      };
      container.querySelector("#wsBack").onclick = closeWs;
      container.querySelector("#wsBcHome").onclick = () => { closeWs(); window.PrismHub?.renderHub(document.querySelector(".tab-pane"), "home"); };
      container.querySelector("#wsBcTools").onclick = () => { closeWs(); window.PrismHub?.renderHub(document.querySelector(".tab-pane"), "tools"); };
      container.querySelector("#wsChangeFile").onclick = () => {
        releaseFiles(state.filesInfo);
        state.filesInfo = [];
        state.step = "landing";
        render();
      };

      const stage = container.querySelector("#wsStage");
      const sidebar = container.querySelector("#wsSidebar");
      const pickMore = async () => {
        const picked = await call("pickFiles", tool.inputKind, true);
        if (!picked.length) return [];
        const ins = await call("inspectFiles", JSON.stringify(picked));
        return ins.filter((x) => !x.error);
      };

      const ws = tool.workspace;
      if (ws === "visual_merge") return VT.renderMerge(stage, sidebar, state.filesInfo, executeJob, pickMore);
      if (ws === "alternate_mix") return VT.renderAlternateMix(stage, sidebar, state.filesInfo, executeJob, pickMore);
      if (ws === "visual_organize") return VT.renderOrganize(stage, sidebar, state.filesInfo, executeJob, pickMore);
      if (ws === "visual_delete" || ws === "visual_extract") return VT.renderSelectPages(stage, sidebar, state.filesInfo, tool.id, executeJob);
      if (ws === "visual_split") return VT.renderSplitPages(stage, sidebar, state.filesInfo, executeJob);
      if (ws === "visual_rotate") return VT.renderRotate(stage, sidebar, state.filesInfo, executeJob);
      if (ws === "visual_crop") return VT.renderCrop(stage, sidebar, state.filesInfo, executeJob);
      if (ws === "visual_watermark") return VT.renderWatermark(stage, sidebar, state.filesInfo, executeJob);
      if (ws === "visual_header_footer") return VT.renderHeaderFooter(stage, sidebar, state.filesInfo, tool.id, executeJob);
      if (ws === "split_half") return VT.renderSplitHalf(stage, sidebar, state.filesInfo, executeJob);
      if (ws === "split_bookmarks") return VT.renderSplitBookmarks(stage, sidebar, state.filesInfo, executeJob);
      if (ws === "split_text") return VT.renderRegionTool(stage, sidebar, state.filesInfo, false, executeJob);
      if (ws === "visual_rename") return VT.renderRegionTool(stage, sidebar, state.filesInfo, true, executeJob);
      if (ws === "bookmarks_editor") return VT.renderBookmarksEditor(stage, sidebar, state.filesInfo, executeJob);
      if (ws === "metadata_editor") return VT.renderMetadataEditor(stage, sidebar, state.filesInfo, executeJob);
      if (ws === "extract_images") return VT.renderExtractImages(stage, sidebar, state.filesInfo, executeJob);
      if (ws === "pdf_excel") return VT.renderPdfExcel(stage, sidebar, state.filesInfo, executeJob);
      if (ws === "html_to_pdf") return VT.renderHtmlToPdf(stage, sidebar, state.filesInfo, executeJob);
      if (ws === "visual_images_to_pdf") return VT.renderImagesToPdf(stage, sidebar, state.filesInfo, executeJob, pickMore);

      renderStandardBatchWorkspace(stage, sidebar, pickMore);
    }

    function renderStandardBatchWorkspace(stage, sidebar, pickMore) {
      const schema = TOOL_SCHEMAS[tool.id] || { cta: `Run ${tool.name}`, fields: [] };
      const opts = {};
      schema.fields.forEach((f) => { opts[f.key] = Array.isArray(f.default) ? [...f.default] : f.default; });

      function drawQueue() {
        stage.innerHTML = `
          <div class="field-row" style="justify-content:space-between;margin-bottom:12px;">
            <div style="font-weight:600;font-size:14px;" class="tabular">Queued files (${state.filesInfo.length})</div>
            ${tool.multiple ? `<button class="btn-secondary" id="stdAddMore">${iconSvg("plus", 14, "currentColor")} Add files</button>` : ""}
          </div>
          <div class="file-queue">
            ${state.filesInfo.map((f, idx) => `
              <div class="file-row">
                <div class="file-row-meta">
                  <div class="file-row-name" title="${escHtml(f.path)}">${escHtml(f.name)}</div>
                  <div class="file-row-sub">
                    ${f.pageCount} page(s) · ${fmtBytes(f.sizeBytes)}
                    ${f.annotationsCount ? ` · ${f.annotationsCount} annotations` : ""}
                    ${f.encrypted ? " · Encrypted" : ""}
                  </div>
                </div>
                ${state.filesInfo.length > 1 ? `
                  <div style="display:flex;gap:4px;flex-shrink:0;">
                    <button class="mini-btn" data-mvup="${idx}" title="Move up" aria-label="Move ${escHtml(f.name)} up" ${idx === 0 ? "disabled" : ""}>${iconSvg("arrowUp", 12, "currentColor")}</button>
                    <button class="mini-btn" data-mvdn="${idx}" title="Move down" aria-label="Move ${escHtml(f.name)} down" ${idx === state.filesInfo.length - 1 ? "disabled" : ""}>${iconSvg("arrowDown", 12, "currentColor")}</button>
                    <button class="mini-btn" data-rm="${idx}" title="Remove file" aria-label="Remove ${escHtml(f.name)}">${iconSvg("x", 12, "currentColor")}</button>
                  </div>
                ` : ""}
              </div>
            `).join("")}
          </div>
        `;
        const addBtn = stage.querySelector("#stdAddMore");
        if (addBtn) {
          addBtn.onclick = async () => {
            const added = await pickMore();
            state.filesInfo.push(...added);
            drawQueue();
          };
        }
        stage.querySelectorAll("[data-mvup]").forEach((b) => {
          b.onclick = () => {
            const i = Number(b.dataset.mvup);
            if (i > 0) {
              const tmp = state.filesInfo[i - 1];
              state.filesInfo[i - 1] = state.filesInfo[i];
              state.filesInfo[i] = tmp;
              drawQueue();
            }
          };
        });
        stage.querySelectorAll("[data-mvdn]").forEach((b) => {
          b.onclick = () => {
            const i = Number(b.dataset.mvdn);
            if (i < state.filesInfo.length - 1) {
              const tmp = state.filesInfo[i + 1];
              state.filesInfo[i + 1] = state.filesInfo[i];
              state.filesInfo[i] = tmp;
              drawQueue();
            }
          };
        });
        stage.querySelectorAll("[data-rm]").forEach((b) => {
          b.onclick = () => {
            const [removed] = state.filesInfo.splice(Number(b.dataset.rm), 1);
            if (removed) releaseFiles([removed]);
            drawQueue();
          };
        });
      }

      sidebar.innerHTML = `<div class="insp-title">${escHtml(tool.name)} options</div>`;

      // Specialized progressive-disclosure presets for Compress PDF (no fabricated estimates!)
      if (tool.id === "compress-pdf") {
        const totalBytes = state.filesInfo.reduce((sum, f) => sum + (Number(f.sizeBytes) || 0), 0);
        const presets = [
          { id: "high", label: "High quality", desc: "Best for printing & fine detail (180+ ppi)", quality: "best", ppi: 200 },
          { id: "balanced", label: "Balanced", desc: "Good screen clarity & smaller size (144 ppi)", quality: "good", ppi: 144 },
          { id: "smaller", label: "Smaller file", desc: "Smallest size for email & web (100 ppi)", quality: "medium", ppi: 100 },
        ];
        let activePreset = "balanced";
        opts.quality = "good";
        opts.ppi = 144;
        const pWrap = document.createElement("div");
        pWrap.className = "compress-presets";
        pWrap.innerHTML = `
          <div class="field-label">Original size: <strong class="tabular">${escHtml(fmtBytes(totalBytes))}</strong></div>
          <div class="compress-preset-list">
            ${presets.map((p) => `
              <button type="button" class="compress-preset-card ${p.id === activePreset ? "active" : ""}" data-cp="${p.id}">
                <div class="cp-preset-title">${escHtml(p.label)}</div>
                <div class="cp-preset-desc">${escHtml(p.desc)}</div>
              </button>
            `).join("")}
          </div>
          <details class="adv-details"><summary>Advanced settings</summary><div id="advFieldsMount" class="adv-fields-inner"></div></details>
        `;
        sidebar.appendChild(pWrap);
        const advMount = pWrap.querySelector("#advFieldsMount");
        pWrap.querySelectorAll("[data-cp]").forEach((btn) => {
          btn.onclick = () => {
            const p = presets.find((x) => x.id === btn.dataset.cp);
            if (!p) return;
            activePreset = p.id;
            opts.quality = p.quality;
            opts.ppi = p.ppi;
            pWrap.querySelectorAll("[data-cp]").forEach((x) => x.classList.toggle("active", x.dataset.cp === activePreset));
          };
        });
        schema.fields.forEach((f) => {
          const grp = document.createElement("div");
          grp.className = "field-group";
          if (f.type === "checkbox") {
            grp.innerHTML = `<label class="checkbox-row"><input type="checkbox" ${opts[f.key] ? "checked" : ""} /> ${escHtml(f.label)}</label>`;
            grp.querySelector("input").onchange = (e) => { opts[f.key] = e.target.checked; };
          } else if (f.type === "select") {
            grp.innerHTML = `<label class="field-label">${escHtml(f.label)}</label><select class="field-input">${f.options.map((o) => `<option value="${escHtml(o.value)}" ${opts[f.key] === o.value ? "selected" : ""}>${escHtml(o.label)}</option>`).join("")}</select>`;
            grp.querySelector("select").onchange = (e) => {
              const matched = f.options.find((o) => String(o.value) === e.target.value);
              opts[f.key] = matched ? matched.value : e.target.value;
            };
          } else if (f.type === "radio") {
            grp.innerHTML = `<label class="field-label">${escHtml(f.label)}</label><div class="radio-pills">${f.options.map((o) => `<button type="button" class="pill-toggle ${opts[f.key] === o.value ? "active" : ""}" data-val="${escHtml(o.value)}">${escHtml(o.label)}</button>`).join("")}</div>`;
            grp.querySelectorAll(".pill-toggle").forEach((btn) => {
              btn.onclick = () => {
                opts[f.key] = f.options.find((o) => String(o.value) === btn.dataset.val)?.value;
                grp.querySelectorAll(".pill-toggle").forEach((x) => x.classList.remove("active"));
                btn.classList.add("active");
              };
            });
          }
          advMount.appendChild(grp);
        });
      } else schema.fields.forEach((f) => {
        const grp = document.createElement("div");
        grp.className = "field-group";

        if (f.type === "checkbox") {
          grp.innerHTML = `<label class="checkbox-row"><input type="checkbox" ${opts[f.key] ? "checked" : ""} /> ${escHtml(f.label)}</label>`;
          grp.querySelector("input").onchange = (e) => { opts[f.key] = e.target.checked; };
        } else if (f.type === "radio") {
          grp.innerHTML = `
            <label class="field-label">${escHtml(f.label)}</label>
            <div class="radio-pills">
              ${f.options.map((o) => `<button type="button" class="pill-toggle ${opts[f.key] === o.value ? "active" : ""}" data-val="${escHtml(o.value)}">${escHtml(o.label)}</button>`).join("")}
            </div>
          `;
          grp.querySelectorAll(".pill-toggle").forEach((btn) => {
            btn.onclick = () => {
              const raw = f.options.find((o) => String(o.value) === btn.dataset.val)?.value;
              opts[f.key] = raw;
              grp.querySelectorAll(".pill-toggle").forEach((x) => x.classList.remove("active"));
              btn.classList.add("active");
            };
          });
        } else if (f.type === "select") {
          grp.innerHTML = `
            <label class="field-label">${escHtml(f.label)}</label>
            <select class="field-input">${f.options.map((o) => `<option value="${escHtml(o.value)}" ${opts[f.key] === o.value ? "selected" : ""}>${escHtml(o.label)}</option>`).join("")}</select>
          `;
          grp.querySelector("select").onchange = (e) => {
            const matched = f.options.find((o) => String(o.value) === e.target.value);
            opts[f.key] = matched ? matched.value : e.target.value;
          };
        } else if (f.type === "multicheck") {
          grp.innerHTML = `
            <label class="field-label">${escHtml(f.label)}</label>
            <div style="display:flex;flex-direction:column;gap:4px;">
              ${f.options.map((o) => `<label class="checkbox-row"><input type="checkbox" value="${escHtml(o.value)}" ${opts[f.key].includes(o.value) ? "checked" : ""} /> ${escHtml(o.label)}</label>`).join("")}
            </div>
          `;
          grp.querySelectorAll("input").forEach((chk) => {
            chk.onchange = () => {
              opts[f.key] = Array.from(grp.querySelectorAll("input:checked")).map((c) => c.value);
            };
          });
        } else {
          grp.innerHTML = `
            <label class="field-label">${escHtml(f.label)}</label>
            <input type="${f.type || "text"}" class="field-input" value="${escHtml(opts[f.key] ?? "")}" placeholder="${escHtml(f.placeholder || "")}" ${f.min !== undefined ? `min="${f.min}"` : ""} ${f.max !== undefined ? `max="${f.max}"` : ""} ${f.step !== undefined ? `step="${f.step}"` : ""} />
          `;
          grp.querySelector("input").oninput = (e) => {
            opts[f.key] = f.type === "number" ? Number(e.target.value) : e.target.value;
          };
        }
        sidebar.appendChild(grp);
      });

      if (tool.multiple && tool.batch) {
        const zipGrp = document.createElement("div");
        zipGrp.innerHTML = `<label class="checkbox-row"><input type="checkbox" /> Bundle outputs into ZIP</label>`;
        zipGrp.querySelector("input").onchange = (e) => { opts.createZip = e.target.checked; };
        sidebar.appendChild(zipGrp);
      }

      const runBtn = document.createElement("button");
      runBtn.className = "btn-primary";
      runBtn.textContent = schema.cta;
      runBtn.onclick = () => executeJob({ files: state.filesInfo.map((f) => f.path), options: opts });
      sidebar.appendChild(runBtn);

      drawQueue();
    }

    async function executeJob(payload) {
      state.step = "processing";
      let runningJobId = null;
      container.innerHTML = `
        <div class="progress-panel" role="status" aria-live="polite">
          <div class="dropzone-icon" style="margin:0 auto 12px;">${iconSvg(tool.icon, 24, "currentColor")}</div>
          <h2 style="margin:0 0 4px;font-size:16px;font-weight:600;">Processing ${escHtml(tool.name)}</h2>
          <p id="progMsg" style="margin:0;color:var(--text-secondary);font-size:12px;">Starting local engine…</p>
          <div class="progress-track"><div class="progress-fill" id="progBar"></div></div>
          <div style="display:flex;align-items:center;justify-content:space-between;margin-top:8px;">
            <span id="progPct" class="tabular" style="font-size:12px;color:var(--text-muted);font-weight:600;">0%</span>
            <button class="btn-secondary" id="progCancelBtn" style="height:28px;font-size:12px;">Cancel</button>
          </div>
        </div>
      `;
      container.querySelector("#progCancelBtn").onclick = () => {
        if (runningJobId) cancelJob(runningJobId);
      };

      try {
        const res = await runTool(
          tool.id,
          { ...payload, toolName: tool.name },
          (pct, msg) => {
            const bar = container.querySelector("#progBar");
            const lbl = container.querySelector("#progMsg");
            const num = container.querySelector("#progPct");
            if (bar) bar.style.transform = `scaleX(${Math.max(0, Math.min(1, (pct || 0) / 100))})`;
            if (lbl && msg) lbl.textContent = msg;
            if (num) num.textContent = `${pct}%`;
          },
          (jid) => { runningJobId = jid; }
        );
        if (res.history) context.setHistory(res.history);
        if (res.recents && context.setRecents) context.setRecents(res.recents);
        lastEditorSnapshot = null;
        updateTab({ dirty: false });
        renderResults(res);
      } catch (err) {
        const msg = String(err?.message || "Something went wrong while processing this file.");
        state.step = "error";
        container.innerHTML = `
          <div class="tool-shell">
            <div class="error-state-card" role="alert">
              <div class="error-state-icon">${iconSvg("error", 22, "var(--error)")}</div>
              <div style="flex:1;min-width:0;">
                <h2 style="margin:0 0 4px;font-size:16px;font-weight:600;">Couldn't finish ${escHtml(tool.name)}</h2>
                <p style="margin:0;font-size:13px;color:var(--text-secondary);">Your original input files were preserved. Check that the file isn't password-locked or open in another program, then try again.</p>
                <details class="adv-details" style="margin-top:10px;">
                  <summary>Technical details</summary>
                  <pre class="err-tech-pre">${escHtml(msg)}</pre>
                </details>
                <div style="display:flex;gap:8px;margin-top:12px;flex-wrap:wrap;">
                  <button type="button" class="btn-primary" id="errRetryBtn">Back to options</button>
                  <button type="button" class="btn-secondary" id="errCopyBtn">${iconSvg("copy", 14, "currentColor")} Copy details</button>
                </div>
              </div>
            </div>
          </div>
        `;
        container.querySelector("#errRetryBtn").onclick = () => { state.step = "workspace"; render(); };
        container.querySelector("#errCopyBtn").onclick = async () => {
          try { await navigator.clipboard.writeText(msg); toast("Error details copied.", "success"); } catch (_) {}
        };
      }
    }

    async function renderResults(data) {
      state.step = "results";
      const res = data.result || {};
      const outputs = res.outputs || [];
      const primary = outputs[0] || "";
      const previewInfo = data.previewInfo;
      let previewPage = 0;

      if (primary) updateTab({ title: primary.split(/[\\/]/).pop(), filePath: primary, dirty: false, onPrint: () => call("printDocument", primary) });

      const chainIds = ["pdf-editor", "compress-pdf", "split-pdf", "watermark-pdf", "encrypt-pdf", "rotate-pdf-pages", "ocr-pdf", "merge-pdf"].filter((id) => id !== tool.id);

      container.innerHTML = `
        <div class="tool-shell">
          <div class="results-panel">
            <div class="results-header">
              <div>
                <div style="display:flex;align-items:center;gap:8px;">
                  <span class="save-ready-check">${iconSvg("checkCircle", 20, "var(--success)")}</span>
                  <h2 style="margin:0;font-size:16px;font-weight:600;">Your file is ready</h2>
                </div>
                <p style="margin:4px 0 0;color:var(--text-secondary);font-size:12px;" class="tabular">
                  Generated ${outputs.length} file(s) locally
                  ${res.savedPercent !== undefined ? ` · Reduced <strong style="color:var(--success);">${res.savedPercent}%</strong> (${fmtBytes(res.originalSize)} → ${fmtBytes(res.outputSize)})` : ""}
                  ${res.recognizedWords !== undefined ? ` · Recognized <strong>${res.recognizedWords}</strong> words` : ""}
                </p>
              </div>
              <div class="field-row" style="flex-wrap:wrap;gap:8px;">
                ${primary ? `<button class="btn-primary" id="resSaveAs">${iconSvg("save", 14, "currentColor")} Save As…</button>` : ""}
                ${res.zipPath ? `<button class="btn-secondary" id="resSaveZip">${iconSvg("download", 14, "currentColor")} Save ZIP</button>` : ""}
                ${primary ? `<button class="btn-secondary" id="resOpenFolder">${iconSvg("folder", 14, "currentColor")} Show in folder</button>` : ""}
                ${primary ? `<button class="btn-secondary" id="resOpenApp">${iconSvg("external", 14, "currentColor")} Open</button>` : ""}
                <button class="btn-secondary" id="resStartOver">${iconSvg("refresh", 14, "currentColor")} New task</button>
              </div>
            </div>

            <div class="file-queue">
              ${outputs.slice(0, 12).map((o) => `
                <div class="file-row">
                  <div class="file-row-meta">
                    <div class="file-row-name">${escHtml(o.split(/[\\/]/).pop())}</div>
                    <div class="file-row-sub">${escHtml(o)}</div>
                  </div>
                  <button class="mini-btn" data-save="${escHtml(o)}">Save As</button>
                  <button class="mini-btn" data-open="${escHtml(o)}">Open</button>
                </div>
              `).join("")}
              ${outputs.length > 12 ? `<div class="field-label">+ ${outputs.length - 12} more output files saved to your output folder.</div>` : ""}
            </div>

            ${res.textPreview ? `
              <div style="background:var(--surface-input);border:1px solid var(--border-subtle);border-radius:4px;padding:12px;max-height:260px;overflow:auto;">
                <div class="field-row" style="justify-content:space-between;margin-bottom:8px;">
                  <span class="field-label">Extracted text preview</span>
                  <button class="mini-btn" id="resCopyTxt">${iconSvg("copy", 12, "currentColor")} Copy</button>
                </div>
                <pre style="margin:0;white-space:pre-wrap;font-family:var(--font-mono);font-size:12px;">${escHtml(res.textPreview)}</pre>
              </div>
            ` : ""}

            ${previewInfo ? `
              <div style="padding:16px;border-radius:4px;background:var(--workspace-bg);border:1px solid var(--border-subtle);text-align:center;">
                <div class="field-row" style="justify-content:center;margin-bottom:12px;">
                  <button class="mini-btn" id="pvPrev" aria-label="Previous page">${iconSvg("chevronLeft", 14, "currentColor")}</button>
                  <span id="pvCounter" class="field-label tabular" style="min-width:88px;">Page 1 / ${previewInfo.pageCount}</span>
                  <button class="mini-btn" id="pvNext" aria-label="Next page">${iconSvg("chevronRight", 14, "currentColor")}</button>
                </div>
                <img id="pvImg" alt="Output page preview" style="max-height:460px;max-width:100%;border-radius:2px;box-shadow:var(--paper-shadow);background:var(--paper-bg);" />
              </div>
            ` : ""}

            ${previewInfo ? `
              <div class="chain-strip">
                <div style="font-weight:600;font-size:12px;color:var(--text-secondary);">Continue with this output</div>
                <div class="chain-pills">
                  ${chainIds.map((cid) => {
                    const t = context.getToolById(cid);
                    return t ? `<button class="pill-toggle" data-chain="${cid}">${escHtml(t.name)}</button>` : "";
                  }).join("")}
                </div>
              </div>
            ` : ""}
          </div>
        </div>
      `;

      if (primary) {
        container.querySelector("#resSaveAs").onclick = async () => {
          const dest = await call("saveOutputAs", primary, primary.split(/[\\/]/).pop());
          if (dest) toast(`Saved to ${dest}`, "success");
        };
        container.querySelector("#resOpenFolder").onclick = () => call("openInExplorer", primary);
        container.querySelector("#resOpenApp").onclick = () => call("openExternal", primary);
      }
      const zipBtn = container.querySelector("#resSaveZip");
      if (zipBtn) {
        zipBtn.onclick = async () => {
          const dest = await call("saveOutputAs", res.zipPath, res.zipPath.split(/[\\/]/).pop());
          if (dest) toast(`ZIP saved to ${dest}`, "success");
        };
      }
      container.querySelector("#resStartOver").onclick = () => {
        releaseFiles(state.filesInfo);
        state.filesInfo = [];
        state.step = "landing";
        render();
      };
      container.querySelectorAll("[data-save]").forEach((b) => {
        b.onclick = async () => {
          const dest = await call("saveOutputAs", b.dataset.save, b.dataset.save.split(/[\\/]/).pop());
          if (dest) toast(`Saved to ${dest}`, "success");
        };
      });
      container.querySelectorAll("[data-open]").forEach((b) => { b.onclick = () => call("openExternal", b.dataset.open); });

      const copyBtn = container.querySelector("#resCopyTxt");
      if (copyBtn) {
        copyBtn.onclick = async () => {
          await navigator.clipboard.writeText(res.textPreview);
          toast("Copied to clipboard.", "success");
        };
      }

      if (previewInfo) {
        const updatePv = async () => {
          const img = container.querySelector("#pvImg");
          const ctr = container.querySelector("#pvCounter");
          img.src = await call("getPageUrl", primary, previewPage, 125, 0);
          ctr.textContent = `Page ${previewPage + 1} / ${previewInfo.pageCount}`;
        };
        container.querySelector("#pvPrev").onclick = () => { if (previewPage > 0) { previewPage--; updatePv(); } };
        container.querySelector("#pvNext").onclick = () => { if (previewPage < previewInfo.pageCount - 1) { previewPage++; updatePv(); } };
        updatePv();
        container.querySelectorAll("[data-chain]").forEach((b) => {
          b.onclick = () => context.launchTool(b.dataset.chain, [previewInfo]);
        });
      }
    }

    render();
  }

  return { openTool, handleDroppedFiles };
})();
