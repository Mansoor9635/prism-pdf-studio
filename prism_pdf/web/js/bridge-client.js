/* QWebChannel client bridge + async search + cancellable jobs + context menu + modal/toast utilities */

window.PrismClient = (() => {
  let bridge = null;
  const readyWaiters = [];
  const jobCallbacks = new Map();
  const searchCallbacks = new Map();
  const dropListeners = new Set();
  const openFileListeners = new Set();
  const winStateListeners = new Set();
  const winActiveListeners = new Set();
  const updateProgressListeners = new Set();
  const updateCheckListeners = new Set();
  const updateDownloadListeners = new Set();
  const closeReqListeners = new Set();

  function safeParse(raw) {
    try {
      return typeof raw === "string" ? JSON.parse(raw) : raw;
    } catch (_) {
      return null;
    }
  }

  function initChannel() {
    if (typeof QWebChannel === "undefined" || !window.qt || !window.qt.webChannelTransport) {
      return;
    }
    new QWebChannel(window.qt.webChannelTransport, (channel) => {
      bridge = channel.objects.prismBridge;
      bridge.jobProgress.connect((jobId, pct, msg) => {
        const cb = jobCallbacks.get(jobId);
        if (cb && cb.onProgress) cb.onProgress(pct, msg);
      });
      bridge.jobCompleted.connect((jobId, payloadJson) => {
        const cb = jobCallbacks.get(jobId);
        if (!cb) return;
        jobCallbacks.delete(jobId);
        const data = safeParse(payloadJson);
        if (!data) return cb.reject(new Error("Unexpected response from engine. Try running the action again."));
        if (data.ok) cb.resolve(data);
        else cb.reject(new Error(data.error || "Operation failed. Please check the file and try again."));
      });
      if (bridge.searchProgress) {
        bridge.searchProgress.connect((sid, pct) => {
          const cb = searchCallbacks.get(sid);
          if (cb && cb.onProgress) cb.onProgress(pct);
        });
      }
      if (bridge.searchResult) {
        bridge.searchResult.connect((sid, payloadJson) => {
          const cb = searchCallbacks.get(sid);
          if (!cb) return;
          searchCallbacks.delete(sid);
          const data = safeParse(payloadJson);
          if (data && data.ok !== false) cb.resolve(data);
          else cb.reject(new Error(data?.error || "Search failed."));
        });
      }
      bridge.filesDropped.connect((pathsJson) => {
        const paths = safeParse(pathsJson);
        if (paths) dropListeners.forEach((fn) => fn(paths));
      });
      bridge.openFileRequested.connect((pathsJson) => {
        const paths = safeParse(pathsJson);
        if (paths) openFileListeners.forEach((fn) => fn(paths));
      });
      if (bridge.windowStateChanged) {
        bridge.windowStateChanged.connect((maximized) => {
          winStateListeners.forEach((fn) => fn(Boolean(maximized)));
        });
      }
      if (bridge.windowActiveChanged) {
        bridge.windowActiveChanged.connect((active) => {
          winActiveListeners.forEach((fn) => fn(Boolean(active)));
        });
      }
      if (bridge.updateProgress) {
        bridge.updateProgress.connect((pct, msg) => {
          updateProgressListeners.forEach((fn) => fn(pct, msg));
        });
      }
      if (bridge.updateCheckResult) {
        bridge.updateCheckResult.connect((payloadJson) => {
          const data = safeParse(payloadJson);
          if (data) updateCheckListeners.forEach((fn) => fn(data));
        });
      }
      if (bridge.updateDownloadResult) {
        bridge.updateDownloadResult.connect((payloadJson) => {
          const data = safeParse(payloadJson);
          if (data) updateDownloadListeners.forEach((fn) => fn(data));
        });
      }
      if (bridge.closeRequested) {
        bridge.closeRequested.connect(() => {
          closeReqListeners.forEach((fn) => fn());
        });
      }
      while (readyWaiters.length) readyWaiters.shift()(bridge);
    });
  }

  function whenReady() {
    if (bridge) return Promise.resolve(bridge);
    return new Promise((resolve) => readyWaiters.push(resolve));
  }

  function invokeSync(method, ...args) {
    if (!bridge || typeof bridge[method] !== "function") return false;
    try {
      bridge[method](...args);
      return true;
    } catch (_) {
      return false;
    }
  }

  async function call(method, ...args) {
    const b = await whenReady();
    if (typeof b[method] !== "function") {
      throw new Error(`Bridge method unavailable: ${method}`);
    }
    const res = await b[method](...args);
    if (typeof res === "string" && (res.startsWith("{") || res.startsWith("["))) {
      try {
        return JSON.parse(res);
      } catch (_) {
        return res;
      }
    }
    return res;
  }

  async function runTool(toolId, payload, onProgress, onJobId) {
    const b = await whenReady();
    const jobId = `job_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
    if (onJobId) onJobId(jobId);
    return new Promise((resolve, reject) => {
      jobCallbacks.set(jobId, { resolve, reject, onProgress });
      b.runTool(jobId, toolId, JSON.stringify(payload || {}));
    });
  }

  async function cancelJob(jobId) {
    const b = await whenReady();
    if (jobId && typeof b.cancelJob === "function") b.cancelJob(jobId);
  }

  async function searchDocumentAsync(path, query, matchCase, onProgress) {
    const b = await whenReady();
    if (typeof b.startSearchDocument !== "function") {
      return call("searchDocumentText", path, query, Boolean(matchCase));
    }
    const sid = `srch_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
    return new Promise((resolve, reject) => {
      searchCallbacks.set(sid, { resolve, reject, onProgress });
      b.startSearchDocument(sid, path, query, Boolean(matchCase));
    });
  }

  async function cancelSearch() {
    const b = await whenReady();
    if (typeof b.cancelSearch === "function") b.cancelSearch();
    searchCallbacks.clear();
  }

  function subscribe(set, fn) {
    set.add(fn);
    return () => set.delete(fn);
  }

  function toast(message, kind = "info", durationMs = 3400) {
    const stack = document.getElementById("toastStack");
    if (!stack) return;
    const el = document.createElement("div");
    el.className = `toast ${kind}`;
    el.setAttribute("role", kind === "error" ? "alert" : "status");
    el.setAttribute("aria-live", kind === "error" ? "assertive" : "polite");
    el.textContent = message;
    stack.appendChild(el);
    setTimeout(() => {
      el.classList.add("toast-leaving");
      const reduced = document.documentElement.getAttribute("data-reduced-motion") === "true"
        || window.matchMedia("(prefers-reduced-motion: reduce)").matches;
      setTimeout(() => el.remove(), reduced ? 0 : 160);
    }, durationMs);
  }

  function showModal(htmlContent, onMount) {
    const backdrop = document.getElementById("appModal");
    const card = document.getElementById("appModalCard");
    card.innerHTML = htmlContent;
    backdrop.classList.remove("hidden");
    const close = () => {
      backdrop.classList.add("hidden");
      window.removeEventListener("keydown", onEsc);
    };
    const onEsc = (e) => {
      if (e.key === "Escape") { e.preventDefault(); close(); }
    };
    window.addEventListener("keydown", onEsc);
    backdrop.onclick = (e) => {
      if (e.target === backdrop) close();
    };
    if (onMount) onMount(card, close);
    return close;
  }

  function hideModal() {
    document.getElementById("appModal").classList.add("hidden");
  }

  /* Custom Fluent Right-Click Context Menu */
  function hideContextMenu() {
    const menu = document.getElementById("contextMenu");
    if (menu) { menu.classList.add("hidden"); menu.innerHTML = ""; }
  }

  function showContextMenu(items, clientX, clientY) {
    const menu = document.getElementById("contextMenu");
    if (!menu) return;
    menu.innerHTML = "";
    items.forEach((it) => {
      if (it.separator) {
        const sep = document.createElement("div");
        sep.className = "ctx-sep";
        menu.appendChild(sep);
        return;
      }
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = `ctx-item ${it.danger ? "danger" : ""}`;
      btn.setAttribute("role", "menuitem");
      btn.disabled = Boolean(it.disabled);
      const iconHtml = it.icon && window.PrismCatalogUI ? window.PrismCatalogUI.iconSvg(it.icon, 14, "currentColor") : "";
      btn.innerHTML = `
        <span class="ctx-item-left">${iconHtml}<span>${escHtml(it.label)}</span></span>
        ${it.shortcut ? `<span class="ctx-shortcut mono">${escHtml(it.shortcut)}</span>` : ""}
      `;
      btn.onclick = (e) => {
        e.stopPropagation();
        hideContextMenu();
        if (it.action) it.action();
      };
      menu.appendChild(btn);
    });
    menu.classList.remove("hidden");
    const rect = menu.getBoundingClientRect();
    const x = Math.min(window.innerWidth - rect.width - 8, Math.max(8, clientX));
    const y = Math.min(window.innerHeight - rect.height - 8, Math.max(8, clientY));
    menu.style.left = `${x}px`;
    menu.style.top = `${y}px`;

    const dismiss = (e) => {
      if (!menu.contains(e.target)) {
        hideContextMenu();
        window.removeEventListener("mousedown", dismiss, true);
      }
    };
    setTimeout(() => window.addEventListener("mousedown", dismiss, true), 0);
  }

  function fmtBytes(bytes) {
    if (!bytes && bytes !== 0) return "";
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
  }

  function escHtml(str) {
    return String(str ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  initChannel();

  return {
    whenReady,
    call,
    invokeSync,
    runTool,
    cancelJob,
    searchDocumentAsync,
    cancelSearch,
    onFilesDropped: (fn) => subscribe(dropListeners, fn),
    onOpenFileRequested: (fn) => subscribe(openFileListeners, fn),
    onWindowStateChanged: (fn) => subscribe(winStateListeners, fn),
    onWindowActiveChanged: (fn) => subscribe(winActiveListeners, fn),
    onUpdateProgress: (fn) => subscribe(updateProgressListeners, fn),
    onUpdateCheckResult: (fn) => subscribe(updateCheckListeners, fn),
    onUpdateDownloadResult: (fn) => subscribe(updateDownloadListeners, fn),
    onCloseRequested: (fn) => subscribe(closeReqListeners, fn),
    toast,
    showModal,
    hideModal,
    showContextMenu,
    hideContextMenu,
    fmtBytes,
    escHtml,
  };
})();
