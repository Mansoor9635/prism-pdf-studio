/* QWebChannel client bridge + global UI modal/toast utilities */

window.PrismClient = (() => {
  let bridge = null;
  const readyWaiters = [];
  const jobCallbacks = new Map();
  const dropListeners = new Set();
  const openFileListeners = new Set();
  const winStateListeners = new Set();
  const winActiveListeners = new Set();
  const updateProgressListeners = new Set();
  const updateCheckListeners = new Set();
  const updateDownloadListeners = new Set();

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
        if (!data) return cb.reject(new Error("Invalid response payload"));
        if (data.ok) cb.resolve(data);
        else cb.reject(new Error(data.error || "Operation failed"));
      });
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
      while (readyWaiters.length) readyWaiters.shift()(bridge);
    });
  }

  function whenReady() {
    if (bridge) return Promise.resolve(bridge);
    return new Promise((resolve) => readyWaiters.push(resolve));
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

  async function runTool(toolId, payload, onProgress) {
    const b = await whenReady();
    const jobId = `job_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
    return new Promise((resolve, reject) => {
      jobCallbacks.set(jobId, { resolve, reject, onProgress });
      b.runTool(jobId, toolId, JSON.stringify(payload || {}));
    });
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
    el.textContent = message;
    stack.appendChild(el);
    setTimeout(() => {
      el.style.opacity = "0";
      el.style.transform = "translateY(6px)";
      el.style.transition = "all 180ms ease";
      setTimeout(() => el.remove(), 200);
    }, durationMs);
  }

  function showModal(htmlContent, onMount) {
    const backdrop = document.getElementById("appModal");
    const card = document.getElementById("appModalCard");
    card.innerHTML = htmlContent;
    backdrop.classList.remove("hidden");
    const close = () => backdrop.classList.add("hidden");
    backdrop.onclick = (e) => {
      if (e.target === backdrop) close();
    };
    if (onMount) onMount(card, close);
    return close;
  }

  function hideModal() {
    document.getElementById("appModal").classList.add("hidden");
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
    runTool,
    onFilesDropped: (fn) => subscribe(dropListeners, fn),
    onOpenFileRequested: (fn) => subscribe(openFileListeners, fn),
    onWindowStateChanged: (fn) => subscribe(winStateListeners, fn),
    onWindowActiveChanged: (fn) => subscribe(winActiveListeners, fn),
    onUpdateProgress: (fn) => subscribe(updateProgressListeners, fn),
    onUpdateCheckResult: (fn) => subscribe(updateCheckListeners, fn),
    onUpdateDownloadResult: (fn) => subscribe(updateDownloadListeners, fn),
    toast,
    showModal,
    hideModal,
    fmtBytes,
    escHtml,
  };
})();
