/* Unified tool workflow runner: Dropzone -> Visual/Batch Workspace -> Progress -> Results & Chaining */

window.PrismRunner = (() => {
  const { call, runTool, toast, escHtml, fmtBytes } = window.PrismClient;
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

    function render() {
      if (state.step === "landing") renderLanding();
      else if (state.step === "workspace") renderWorkspace();
    }

    async function loadPaths(paths) {
      if (!paths || !paths.length) return;
      const inspected = await call("inspectFiles", JSON.stringify(paths));
      const valid = inspected.filter((f) => !f.error);
      inspected.filter((f) => f.error).forEach((f) => toast(`${f.name}: ${f.error}`, "error"));
      if (!valid.length) return;

      if (tool.multiple) {
        state.filesInfo = [...state.filesInfo, ...valid];
      } else {
        releaseFiles(state.filesInfo);
        state.filesInfo = [valid[0]];
      }
      state.step = "workspace";
      render();
    }

    activeDropHandler = (paths) => {
      if (state.step === "landing" || (state.step === "workspace" && tool.multiple)) {
        loadPaths(paths);
      } else {
        toast("Reset or go back before dropping a new file into this single-file tool.");
      }
    };

    function renderLanding() {
      if (window.PrismChrome) window.PrismChrome.setDocState("", "clean", "");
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
              <button class="btn-secondary" id="tlBack">${iconSvg("arrowLeft", 14, "currentColor")} Workspace</button>
              <div class="tool-tile-icon" style="width:36px;height:36px;color:var(--accent);">${iconSvg(tool.icon, 18, "currentColor")}</div>
              <div>
                <h1>${escHtml(tool.name)}</h1>
                <p>${escHtml(tool.subtitle)}</p>
              </div>
            </div>
            <span class="mono" style="font-size:10.5px;color:var(--text-muted);text-transform:uppercase;letter-spacing:0.06em;">
              ${tool.batch ? "Batch queue ready" : "Local offline engine"}
            </span>
          </div>

          <div class="dropzone-panel reg-frame">
            <div class="reg-corners" style="position:static;display:flex;flex-direction:column;align-items:center;gap:14px;">
              <div class="dropzone-icon">${iconSvg(tool.icon, 24, "currentColor")}</div>
              <div>
                <h2 style="margin:0 0 5px;font-family:var(--font-display);font-size:18px;font-weight:650;">Drop ${escHtml(acceptLabel)} here</h2>
                <p style="margin:0;color:var(--text-secondary);font-size:13px;">Files stay on this PC with no page count, size, or hourly caps.</p>
              </div>
              <div class="dropzone-actions">
                <button class="btn-primary" id="tlPickBtn">${iconSvg("folder", 15, "currentColor")} Select ${tool.multiple ? "Files" : "File"}</button>
                ${tool.inputKind === "pdf_or_blank" ? `<button class="btn-secondary" id="tlBlankBtn">${iconSvg("blankPage", 15, "currentColor")} Start Blank PDF</button>` : ""}
              </div>
            </div>
          </div>

          ${history.length && tool.inputKind.includes("pdf") ? `
            <div class="recent-ledger" style="margin-top:20px;">
              <div class="ledger-head"><span>Continue with a recent document</span></div>
              <div>
                ${history.slice(0, 6).map((h) => `
                  <button class="ledger-row" data-recpath="${escHtml(h.primaryOutput)}">
                    <div class="ledger-row-name">${iconSvg("file", 14, "var(--text-muted)")}<span>${escHtml(h.primaryName)}</span></div>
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
          const info = await call("createBlankDocument", "A4");
          state.filesInfo = [info];
          state.step = "workspace";
          render();
        };
      }
      container.querySelectorAll("[data-recpath]").forEach((b) => {
        b.onclick = () => loadPaths([b.dataset.recpath]);
      });
    }

    function renderWorkspace() {
      if (tool.workspace === "editor" || tool.workspace === "fill_sign" || tool.workspace === "form_builder") {
        activeDropHandler = null;
        window.PrismEditor.renderStudio(
          container,
          tool,
          state.filesInfo[0],
          (payload) => executeJob(payload),
          () => {
            releaseFiles(state.filesInfo);
            if (window.PrismChrome) window.PrismChrome.setDocState("", "clean", "");
            state.step = "landing";
            state.filesInfo = [];
            render();
          }
        );
        return;
      }

      if (window.PrismChrome && state.filesInfo.length) {
        window.PrismChrome.setDocState(
          state.filesInfo.length > 1 ? `${state.filesInfo.length} files queued` : state.filesInfo[0].name,
          "clean",
          ""
        );
      }

      container.innerHTML = `
        <div class="tool-shell">
          <div class="tool-header">
            <div class="tool-header-left">
              <button class="btn-secondary" id="wsBack">${iconSvg("arrowLeft", 14, "currentColor")} Back</button>
              <div class="tool-tile-icon" style="width:34px;height:34px;color:var(--accent);">${iconSvg(tool.icon, 17, "currentColor")}</div>
              <div>
                <h1>${escHtml(tool.name)}</h1>
                <p>${escHtml(tool.subtitle)}</p>
              </div>
            </div>
            <button class="btn-secondary" id="wsChangeFile">Change Files</button>
          </div>

          <div class="workspace-grid">
            <div class="workspace-stage" id="wsStage"></div>
            <aside class="workspace-sidebar" id="wsSidebar"></aside>
          </div>
        </div>
      `;

      container.querySelector("#wsBack").onclick = () => {
        activeDropHandler = null;
        releaseFiles(state.filesInfo);
        context.goHome();
      };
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
            <div style="font-weight:600;font-size:13px;" class="tabular">Queued Files (${state.filesInfo.length})</div>
            ${tool.multiple ? `<button class="btn-secondary" id="stdAddMore">${iconSvg("plus", 13, "currentColor")} Add Files</button>` : ""}
          </div>
          <div class="file-queue">
            ${state.filesInfo.map((f, idx) => `
              <div class="file-row">
                <div class="file-row-meta">
                  <div class="file-row-name">${escHtml(f.name)}</div>
                  <div class="file-row-sub">
                    ${f.pageCount} page(s) · ${fmtBytes(f.sizeBytes)}
                    ${f.annotationsCount ? ` · ${f.annotationsCount} annotations` : ""}
                    ${f.encrypted ? " · Encrypted" : ""}
                  </div>
                </div>
                ${state.filesInfo.length > 1 ? `<button class="mini-btn" data-rm="${idx}" title="Remove">${iconSvg("x", 12, "currentColor")}</button>` : ""}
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
        stage.querySelectorAll("[data-rm]").forEach((b) => {
          b.onclick = () => {
            const [removed] = state.filesInfo.splice(Number(b.dataset.rm), 1);
            if (removed) releaseFiles([removed]);
            drawQueue();
          };
        });
      }

      sidebar.innerHTML = `<div class="insp-title">${escHtml(tool.name)} Options</div>`;
      schema.fields.forEach((f) => {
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
            <div style="display:flex;flex-direction:column;gap:5px;">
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
        zipGrp.innerHTML = `<label class="checkbox-row"><input type="checkbox" id="batchZip" /> Bundle batch outputs into ZIP</label>`;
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
      activeDropHandler = null;
      state.step = "processing";
      if (window.PrismChrome && state.filesInfo[0]) {
        window.PrismChrome.setDocState(state.filesInfo[0].name, "saving", "Saving…");
      }
      container.innerHTML = `
        <div class="progress-panel">
          <div class="dropzone-icon" style="margin:0 auto 14px;">${iconSvg(tool.icon, 24, "currentColor")}</div>
          <h2 style="margin:0 0 6px;font-family:var(--font-display);font-size:18px;">Processing ${escHtml(tool.name)}</h2>
          <p id="progMsg" style="margin:0;color:var(--text-secondary);font-size:13px;">Running local offline engine…</p>
          <div class="progress-track"><div class="progress-fill" id="progBar"></div></div>
          <div id="progPct" class="tabular" style="font-size:12px;color:var(--text-muted);font-weight:600;">0%</div>
        </div>
      `;

      try {
        const res = await runTool(
          tool.id,
          { ...payload, toolName: tool.name },
          (pct, msg) => {
            const bar = container.querySelector("#progBar");
            const lbl = container.querySelector("#progMsg");
            const num = container.querySelector("#progPct");
            if (bar) bar.style.width = `${pct}%`;
            if (lbl && msg) lbl.textContent = msg;
            if (num) num.textContent = `${pct}%`;
          }
        );
        if (res.history) context.setHistory(res.history);
        if (window.PrismChrome) {
          const nm = res.result?.outputs?.[0]?.split(/[\\/]/).pop() || "";
          window.PrismChrome.setDocState(nm, "saved", "Saved");
        }
        renderResults(res);
      } catch (err) {
        if (window.PrismChrome && state.filesInfo[0]) {
          window.PrismChrome.setDocState(state.filesInfo[0].name, "dirty", "Unsaved");
        }
        toast(err.message || "Processing failed.", "error", 5000);
        state.step = "workspace";
        render();
      }
    }

    async function renderResults(data) {
      state.step = "results";
      const res = data.result || {};
      const outputs = res.outputs || [];
      const primary = outputs[0] || "";
      const previewInfo = data.previewInfo;
      let previewPage = 0;

      const chainIds = ["pdf-editor", "compress-pdf", "split-pdf", "watermark-pdf", "encrypt-pdf", "rotate-pdf-pages", "ocr-pdf", "merge-pdf"].filter((id) => id !== tool.id);

      container.innerHTML = `
        <div class="tool-shell">
          <div class="results-panel">
            <div class="results-header">
              <div>
                <div style="display:flex;align-items:center;gap:8px;">
                  <span style="color:var(--success);display:grid;place-items:center;">${iconSvg("checkCircle", 18, "var(--success)")}</span>
                  <h2 style="margin:0;font-family:var(--font-display);font-size:18px;">Saved successfully</h2>
                </div>
                <p style="margin:4px 0 0;color:var(--text-secondary);font-size:12.5px;" class="tabular">
                  Generated ${outputs.length} file(s) locally
                  ${res.savedPercent !== undefined ? ` · Reduced <strong style="color:var(--success);">${res.savedPercent}%</strong> (${fmtBytes(res.originalSize)} → ${fmtBytes(res.outputSize)})` : ""}
                  ${res.recognizedWords !== undefined ? ` · Recognized <strong>${res.recognizedWords}</strong> words` : ""}
                </p>
              </div>
              <div class="field-row" style="flex-wrap:wrap;gap:8px;">
                ${primary ? `<button class="btn-primary" id="resSaveAs">${iconSvg("save", 14, "currentColor")} Save As…</button>` : ""}
                ${res.zipPath ? `<button class="btn-secondary" id="resSaveZip">${iconSvg("download", 14, "currentColor")} Save ZIP</button>` : ""}
                ${primary ? `<button class="btn-secondary" id="resOpenFolder">${iconSvg("folder", 14, "currentColor")} Show in Folder</button>` : ""}
                ${primary ? `<button class="btn-secondary" id="resOpenApp">${iconSvg("external", 14, "currentColor")} Open</button>` : ""}
                <button class="btn-secondary" id="resStartOver">${iconSvg("refresh", 14, "currentColor")} New Task</button>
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
              <div style="background:var(--surface-input);border:1px solid var(--border-subtle);border-radius:var(--radius-sm);padding:12px;max-height:260px;overflow:auto;">
                <div class="field-row" style="justify-content:space-between;margin-bottom:8px;">
                  <span class="field-label">Extracted Text Preview</span>
                  <button class="mini-btn" id="resCopyTxt">${iconSvg("copy", 12, "currentColor")} Copy</button>
                </div>
                <pre style="margin:0;white-space:pre-wrap;font-family:var(--font-mono);font-size:12px;">${escHtml(res.textPreview)}</pre>
              </div>
            ` : ""}

            ${previewInfo ? `
              <div style="padding:16px;border-radius:var(--radius-sm);background:var(--workspace-bg);border:1px solid var(--border-subtle);text-align:center;">
                <div class="field-row" style="justify-content:center;margin-bottom:10px;">
                  <button class="mini-btn" id="pvPrev">${iconSvg("chevronLeft", 13, "currentColor")}</button>
                  <span id="pvCounter" class="field-label tabular" style="min-width:84px;">Page 1 / ${previewInfo.pageCount}</span>
                  <button class="mini-btn" id="pvNext">${iconSvg("chevronRight", 13, "currentColor")}</button>
                </div>
                <img id="pvImg" style="max-height:460px;max-width:100%;border-radius:2px;box-shadow:var(--paper-shadow);background:#fff;" />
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
          toast("Text copied to clipboard.", "success");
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
