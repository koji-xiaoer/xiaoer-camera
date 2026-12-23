(() => {
  "use strict";

  const query = new URLSearchParams(location.search);
  const TOKEN = query.get("token") || sessionStorage.getItem("xiaoer_token") || "";
  const EMBED = query.get("embed") === "1";
  if (query.get("token")) sessionStorage.setItem("xiaoer_token", query.get("token"));

  const FILTER_TITLES = {
    all: "全部照片",
    favorite: "收藏",
    trash: "回收站"
  };
  const DIMENSION_LABELS = {
    "minecraft:overworld": "主世界",
    "minecraft:the_nether": "下界",
    "minecraft:the_end": "末地"
  };
  const WEATHER_LABELS = { clear: "晴", rain: "雨", thunder: "雷暴" };
  const CAMERA_MODE_LABELS = {
    first_person: "第一人称",
    third_person_back: "第三人称（背后）",
    third_person_front: "第三人称（正面）"
  };
  const MISSING = "__missing__";
  const NO_SHADER = "__none__";

  const state = {
    photos: [],
    filter: "all",
    view: "grid",
    selectionMode: false,
    selected: new Set(),
    loading: true,
    currentId: null,
    flipped: false,
    animating: false,
    captionTimer: null,
    captionPending: null,
    captionChain: Promise.resolve(),
    closingPage: false,
    metaFilters: { dimension: "", weather: "", server: "", shader: "" },
    metaSort: "newest",
    lastWheelNav: 0,
    confirmResolve: null
  };

  const el = {
    countFavorite: document.getElementById("countFavorite"),
    countTrash: document.getElementById("countTrash"),
    refreshBtn: document.getElementById("refreshBtn"),
    displayLinkBtn: document.getElementById("displayLinkBtn"),
    openFolderBtn: document.getElementById("openFolderBtn"),
    closePageBtn: document.getElementById("closePageBtn"),
    pageTitle: document.getElementById("pageTitle"),
    pageMeta: document.getElementById("pageMeta"),
    viewToggle: document.getElementById("viewToggle"),
    selectModeBtn: document.getElementById("selectModeBtn"),
    primaryAction: document.getElementById("primaryAction"),
    filterDimension: document.getElementById("filterDimension"),
    filterWeather: document.getElementById("filterWeather"),
    filterServer: document.getElementById("filterServer"),
    filterShader: document.getElementById("filterShader"),
    sortBy: document.getElementById("sortBy"),
    clearMetaFilters: document.getElementById("clearMetaFilters"),
    gallery: document.getElementById("gallery"),
    selectionBar: document.getElementById("selectionBar"),
    selectionCount: document.getElementById("selectionCount"),
    selectionNote: document.getElementById("selectionNote"),
    selectionActions: document.getElementById("selectionActions"),
    viewer: document.getElementById("viewer"),
    viewerTitle: document.getElementById("viewerTitle"),
    viewerState: document.getElementById("viewerState"),
    viewerPrev: document.getElementById("viewerPrev"),
    viewerNext: document.getElementById("viewerNext"),
    viewerClose: document.getElementById("viewerClose"),
    flipCard: document.getElementById("flipCard"),
    flipFront: document.getElementById("flipFront"),
    flipBack: document.getElementById("flipBack"),
    viewerImage: document.getElementById("viewerImage"),
    captionDate: document.getElementById("captionDate"),
    captionInput: document.getElementById("captionInput"),
    captionCount: document.getElementById("captionCount"),
    captionSaveState: document.getElementById("captionSaveState"),
    backMeta: document.getElementById("backMeta"),
    viewerMeta: document.getElementById("viewerMeta"),
    viewerCaptionBtn: document.getElementById("viewerCaptionBtn"),
    viewerFavoriteBtn: document.getElementById("viewerFavoriteBtn"),
    viewerRestoreBtn: document.getElementById("viewerRestoreBtn"),
    viewerDeleteBtn: document.getElementById("viewerDeleteBtn"),
    confirmModal: document.getElementById("confirmModal"),
    confirmTitle: document.getElementById("confirmTitle"),
    confirmMessage: document.getElementById("confirmMessage"),
    confirmCancel: document.getElementById("confirmCancel"),
    confirmOk: document.getElementById("confirmOk"),
    displayModal: document.getElementById("displayModal"),
    displayClose: document.getElementById("displayClose"),
    displayLink: document.getElementById("displayLink"),
    copyDisplayLink: document.getElementById("copyDisplayLink"),
    displayDone: document.getElementById("displayDone"),
    toast: document.getElementById("toast"),
    toastText: document.getElementById("toastText"),
    toastAction: document.getElementById("toastAction")
  };

  let toastTimer = null;
  let toastActionFn = null;

  function escapeHtml(value) {
    return String(value == null ? "" : value).replace(/[&<>"']/g, (ch) => ({
      "&": "&amp;", "<": "&lt;", ">": "&gt;", "\"": "&quot;", "'": "&#39;"
    }[ch]));
  }

  function apiUrl(path) {
    return new URL(path, location.origin).toString();
  }

  function imageUrl(id, kind, size = 480) {
    const url = new URL(`/api/photos/${encodeURIComponent(id)}/${kind}`, location.origin);
    if (TOKEN) url.searchParams.set("token", TOKEN);
    if (kind === "thumb") url.searchParams.set("s", String(size));
    return url.toString();
  }

  async function api(path, options = {}) {
    const headers = { ...(options.headers || {}) };
    if (TOKEN) headers["X-Xiaoer-Token"] = TOKEN;
    const init = { method: options.method || "GET", headers, cache: "no-store" };
    if (options.keepalive) init.keepalive = true;
    if (options.body !== undefined) {
      headers["Content-Type"] = "application/json";
      init.body = JSON.stringify(options.body);
    }
    let response;
    try {
      response = await fetch(apiUrl(path), init);
    } catch (e) {
      const error = new Error("无法连接本机管理服务");
      error.cause = e;
      throw error;
    }
    let data = null;
    try {
      data = await response.json();
    } catch (ignored) {
    }
    if (!response.ok || (data && data.status === "ERROR")) {
      const error = new Error(data && data.msg ? data.msg : `请求失败（${response.status}）`);
      error.status = response.status;
      error.data = data;
      throw error;
    }
    return data;
  }

  function formatDate(ms, full = false) {
    if (!ms) return "未知时间";
    const date = new Date(ms);
    if (Number.isNaN(date.getTime())) return "未知时间";
    if (full) {
      return date.toLocaleString("zh-CN", {
        year: "numeric", month: "numeric", day: "numeric",
        hour: "2-digit", minute: "2-digit"
      });
    }
    const now = new Date();
    const startToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
    const startYesterday = startToday - 86400000;
    const time = date.toLocaleTimeString("zh-CN", { hour: "2-digit", minute: "2-digit" });
    if (ms >= startToday) return `今天 ${time}`;
    if (ms >= startYesterday) return `昨天 ${time}`;
    return `${date.getMonth() + 1}月${date.getDate()}日 ${time}`;
  }

  function formatBytes(bytes) {
    if (!Number.isFinite(bytes) || bytes <= 0) return "0 B";
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / 1024 / 1024).toFixed(2)} MB`;
  }

  function photoTime(photo) {
    const capturedAt = photo.metadata && photo.metadata.capturedAt;
    if (capturedAt) {
      const parsed = Date.parse(capturedAt);
      if (Number.isFinite(parsed)) return parsed;
    }
    return Number(photo.createdAt) || 0;
  }

  function photoResolution(photo) {
    const metadata = photo.metadata;
    if (metadata && metadata.width != null && metadata.height != null) {
      return { width: metadata.width, height: metadata.height };
    }
    if (photo.width > 0 && photo.height > 0) {
      return { width: photo.width, height: photo.height };
    }
    return null;
  }

  function present(value) {
    return value !== null && value !== undefined && value !== "";
  }

  function dimensionLabel(value) {
    if (!present(value)) return "未记录";
    return DIMENSION_LABELS[value] || value;
  }

  function weatherLabel(value) {
    if (!present(value)) return "未记录";
    return WEATHER_LABELS[value] || value;
  }

  function shaderLabel(photo) {
    if (!photo.metadata) return "未记录";
    return present(photo.metadata.shaderPack) ? photo.metadata.shaderPack : "无光影";
  }

  function cameraModeLabel(value) {
    if (!present(value)) return "未记录";
    return CAMERA_MODE_LABELS[value] || value;
  }

  function formatGameTime(metadata) {
    if (!metadata) return "未记录";
    const hasDay = metadata.day != null;
    const hasTicks = metadata.dayTime != null;
    if (!hasDay && !hasTicks) return "未记录";
    let timeText = "";
    if (hasTicks) {
      const ticks = ((metadata.dayTime % 24000) + 24000) % 24000;
      const totalMinutes = Math.floor(((ticks * 60) / 1000 + 360) % 1440);
      const hh = String(Math.floor(totalMinutes / 60)).padStart(2, "0");
      const mm = String(totalMinutes % 60).padStart(2, "0");
      timeText = `${hh}:${mm}`;
    }
    const dayNumber = hasDay ? metadata.day + 1
      : (hasTicks ? Math.floor(metadata.dayTime / 24000) + 1 : null);
    if (dayNumber !== null && timeText) return `第 ${dayNumber} 天 ${timeText}`;
    if (dayNumber !== null) return `第 ${dayNumber} 天`;
    return timeText || "未记录";
  }

  function sceneSummary(photo) {
    const metadata = photo.metadata;
    if (!metadata) return "";
    const parts = [];
    if (present(metadata.dimension)) parts.push(dimensionLabel(metadata.dimension));
    if (present(metadata.weather)) parts.push(weatherLabel(metadata.weather));
    if (metadata.fov != null) parts.push(`${Math.round(metadata.fov)}°`);
    return parts.join(" · ");
  }

  function metadataFilterValue(photo, field) {
    const metadata = photo.metadata;
    if (!metadata) return MISSING;
    if (field === "dimension") return present(metadata.dimension) ? String(metadata.dimension) : MISSING;
    if (field === "weather") return present(metadata.weather) ? String(metadata.weather) : MISSING;
    if (field === "server") return present(metadata.serverName) ? String(metadata.serverName) : MISSING;
    if (field === "shader") return present(metadata.shaderPack) ? String(metadata.shaderPack) : NO_SHADER;
    return MISSING;
  }

  function metaFilterLabel(field, value) {
    if (value === MISSING) return "未记录";
    if (field === "shader" && value === NO_SHADER) return "无光影";
    if (field === "dimension") return dimensionLabel(value);
    if (field === "weather") return weatherLabel(value);
    return value;
  }

  function metaFiltersActive() {
    return Object.values(state.metaFilters).some((value) => value !== "");
  }

  function sortPhotos(list) {
    const tie = (a, b) => (photoTime(b) - photoTime(a)) || a.id.localeCompare(b.id);
    const sorted = list.slice();
    if (state.metaSort === "oldest") {
      sorted.sort((a, b) => (photoTime(a) - photoTime(b)) || a.id.localeCompare(b.id));
      return sorted;
    }
    if (state.metaSort === "newest") {
      sorted.sort(tie);
      return sorted;
    }
    const numeric = (photo, key) => {
      const metadata = photo.metadata;
      if (!metadata) return null;
      if (key === "dayTime") {
        if (metadata.dayTime != null) return Number(metadata.dayTime);
        if (metadata.day != null) return Number(metadata.day) * 24000;
        return null;
      }
      return metadata[key] == null ? null : Number(metadata[key]);
    };
    const key = state.metaSort === "fovHigh" || state.metaSort === "fovLow" ? "fov" : "dayTime";
    const descending = state.metaSort === "fovHigh" || state.metaSort === "dayNew";
    sorted.sort((a, b) => {
      const av = numeric(a, key);
      const bv = numeric(b, key);
      if (av == null && bv == null) return tie(a, b);
      if (av == null) return 1;
      if (bv == null) return -1;
      if (av !== bv) return descending ? bv - av : av - bv;
      return tie(a, b);
    });
    return sorted;
  }

  function stateLabel(photo) {
    if (photo.trashed) return "已删除";
    if (photo.favorite) return "已收藏";
    return "";
  }

  function stateClass(photo) {
    if (photo.trashed) return "trashed";
    if (photo.favorite) return "favorite";
    return "";
  }

  function livePhotos() {
    return state.photos.filter((photo) => !photo.trashed);
  }

  function visiblePhotos() {
    const filter = state.filter;
    const filtered = state.photos.filter((photo) => {
      if (filter === "trash" ? !photo.trashed : photo.trashed) return false;
      if (filter === "favorite" && !photo.favorite) return false;
      for (const [field, value] of Object.entries(state.metaFilters)) {
        if (value && metadataFilterValue(photo, field) !== value) return false;
      }
      return true;
    });
    return sortPhotos(filtered);
  }

  function selectedRecords() {
    const map = new Map(state.photos.map((photo) => [photo.id, photo]));
    return Array.from(state.selected).map((id) => map.get(id)).filter(Boolean);
  }

  function pruneSelection() {
    const allowed = new Set(visiblePhotos().map((photo) => photo.id));
    for (const id of Array.from(state.selected)) {
      if (!allowed.has(id)) state.selected.delete(id);
    }
  }

  function renderSidebar() {
    const live = livePhotos();
    el.countFavorite.textContent = String(live.filter((photo) => photo.favorite).length);
    el.countTrash.textContent = String(state.photos.filter((photo) => photo.trashed).length);
    document.querySelectorAll(".nav-item").forEach((button) => {
      button.classList.toggle("active", button.dataset.filter === state.filter);
    });
  }

  function renderHeader() {
    const visible = visiblePhotos();
    const live = livePhotos();
    const favorites = live.filter((photo) => photo.favorite).length;
    const trashCount = state.photos.filter((photo) => photo.trashed).length;
    const filtered = metaFiltersActive();
    el.pageTitle.textContent = FILTER_TITLES[state.filter] || "照片";
    if (state.loading) {
      el.pageMeta.textContent = "正在读取照片…";
    } else if (state.filter === "all") {
      el.pageMeta.textContent = filtered
        ? `显示 ${visible.length} / ${live.length} 张`
        : `共 ${live.length} 张 · 收藏 ${favorites} 张`;
    } else if (state.filter === "favorite") {
      el.pageMeta.textContent = filtered ? `显示 ${visible.length} / ${favorites} 张` : `${favorites} 张收藏`;
    } else {
      el.pageMeta.textContent = filtered
        ? `显示 ${visible.length} / ${trashCount} 张`
        : `${trashCount} 张已删除 · 可恢复或永久删除`;
    }
    el.viewToggle.textContent = state.view === "grid" ? "列表视图" : "网格视图";
    el.viewToggle.hidden = visible.length === 0;
    el.selectModeBtn.textContent = state.selectionMode ? "完成" : "多选";
    el.selectModeBtn.hidden = visible.length === 0;
    el.primaryAction.hidden = !(state.filter === "trash" && visible.length > 0 && state.selected.size === 0);
    el.primaryAction.disabled = state.loading;
  }

  function metaSortValues(field, a, b) {
    const special = (value) => {
      if (value === MISSING) return 2;
      if (field === "shader" && value === NO_SHADER) return 1;
      return 0;
    };
    const sa = special(a);
    const sb = special(b);
    if (sa !== sb) return sa - sb;
    if (sa !== 0) return 0;
    if (field === "dimension") {
      const order = { "minecraft:overworld": 0, "minecraft:the_nether": 1, "minecraft:the_end": 2 };
      const oa = order[a] == null ? 3 : order[a];
      const ob = order[b] == null ? 3 : order[b];
      if (oa !== ob) return oa - ob;
    } else if (field === "weather") {
      const order = { clear: 0, rain: 1, thunder: 2 };
      const oa = order[a] == null ? 3 : order[a];
      const ob = order[b] == null ? 3 : order[b];
      if (oa !== ob) return oa - ob;
    }
    return a.localeCompare(b, "zh-CN");
  }

  function pruneMetaFilters() {
    for (const field of Object.keys(state.metaFilters)) {
      const value = state.metaFilters[field];
      if (!value) continue;
      if (!state.photos.some((photo) => metadataFilterValue(photo, field) === value)) {
        state.metaFilters[field] = "";
      }
    }
  }

  function renderMetaControls() {
    const fields = [
      ["dimension", el.filterDimension],
      ["weather", el.filterWeather],
      ["server", el.filterServer],
      ["shader", el.filterShader]
    ];
    for (const [field, select] of fields) {
      const values = new Set(state.photos.map((photo) => metadataFilterValue(photo, field)));
      const sorted = Array.from(values).sort((a, b) => metaSortValues(field, a, b));
      select.innerHTML = `<option value="">全部</option>`
        + sorted.map((value) => `<option value="${escapeHtml(value)}">${escapeHtml(metaFilterLabel(field, value))}</option>`).join("");
      select.value = state.metaFilters[field];
    }
    el.sortBy.value = state.metaSort;
    el.clearMetaFilters.hidden = !metaFiltersActive();
  }

  function cardHtml(photo) {
    const selected = state.selected.has(photo.id);
    const scene = sceneSummary(photo);
    const stateText = stateLabel(photo);
    const titleParts = [];
    if (photo.caption) titleParts.push(photo.caption);
    titleParts.push("左键查看", "右键复制图片");
    const captionTitle = ` title="${escapeHtml(titleParts.join(" · "))}"`;
    return `
      <article class="photo-card${selected ? " selected" : ""}${photo.trashed ? " trashed" : ""}" data-id="${escapeHtml(photo.id)}" role="button" tabindex="0" aria-label="打开照片 ${escapeHtml(photo.id)}"${captionTitle}>
        <div class="thumb">
          <img loading="lazy" src="${imageUrl(photo.id, "thumb", 480)}" alt="照片 ${escapeHtml(photo.id)}">
          <button class="check" type="button" data-check="${escapeHtml(photo.id)}" aria-label="选择照片 ${escapeHtml(photo.id)}" aria-pressed="${selected}">${selected ? "✓" : ""}</button>
        </div>
        <div class="card-meta">
          <span class="card-date">${escapeHtml(formatDate(photoTime(photo)))}</span>
          ${stateText ? `<span class="card-state ${stateClass(photo)}">${stateText}</span>` : ""}
        </div>
        ${scene ? `<div class="card-scene">${escapeHtml(scene)}</div>` : ""}
      </article>`;
  }

  function rowHtml(photo) {
    const selected = state.selected.has(photo.id);
    const scene = sceneSummary(photo);
    return `
      <div class="row${selected ? " selected" : ""}" data-id="${escapeHtml(photo.id)}" role="button" tabindex="0" aria-label="打开照片 ${escapeHtml(photo.id)}" title="右键复制图片">
        <button class="check row-check" type="button" data-check="${escapeHtml(photo.id)}" aria-label="选择照片 ${escapeHtml(photo.id)}" aria-pressed="${selected}">${selected ? "✓" : ""}</button>
        <div class="row-thumb">
          <img loading="lazy" src="${imageUrl(photo.id, "thumb", 480)}" alt="">
        </div>
        <div class="row-main">
          <span class="row-name">${escapeHtml(photo.id)}</span>
          ${photo.caption ? `<span class="row-caption">${escapeHtml(photo.caption)}</span>` : ""}
          ${scene ? `<span class="row-scene">${escapeHtml(scene)}</span>` : ""}
        </div>
        <span class="row-date">${escapeHtml(formatDate(photoTime(photo)))}</span>
        <span class="row-size">${escapeHtml(formatBytes(photo.sizeBytes))}</span>
        <span class="row-state ${stateClass(photo)}">${escapeHtml(stateLabel(photo))}</span>
      </div>`;
  }

  function renderGallery() {
    const visible = visiblePhotos();
    el.gallery.dataset.view = state.view;
    if (state.loading) {
      el.gallery.innerHTML = `<div class="empty-state"><strong>正在读取照片…</strong></div>`;
      return;
    }
    if (visible.length === 0) {
      let strong = "没有照片";
      let message = "还没有照片，按 P 取景拍一张试试。";
      if (metaFiltersActive()) {
        strong = "没有符合筛选条件的照片";
        message = "可以调整上方的元数据筛选条件。";
      } else if (state.filter === "trash") {
        strong = "回收站是空的";
        message = "删除的照片会先放在这里，避免误删。";
      } else if (state.filter === "favorite") {
        strong = "没有收藏的照片";
        message = "还没有收藏的照片。";
      }
      el.gallery.innerHTML = `<div class="empty-state"><strong>${strong}</strong><span>${escapeHtml(message)}</span></div>`;
      return;
    }
    if (state.view === "grid") {
      el.gallery.innerHTML = visible.map(cardHtml).join("");
    } else {
      el.gallery.innerHTML = `
        <div class="list-head" aria-hidden="true">
          <span></span><span>缩略图</span><span>文件名 / 寄语</span><span>拍摄时间</span><span>大小</span><span>状态</span>
        </div>
        ${visible.map(rowHtml).join("")}`;
    }
  }

  function renderSelectionBar() {
    const count = state.selected.size;
    el.selectionBar.hidden = count === 0;
    if (count === 0) {
      el.selectionActions.innerHTML = "";
      return;
    }
    el.selectionCount.textContent = `已选 ${count} 张`;
    el.selectionNote.textContent = state.filter === "trash" ? "可恢复或永久删除" : "可移入回收站";
    el.selectionNote.classList.remove("over");
    if (state.filter === "trash") {
      el.selectionActions.innerHTML = `
        <button class="btn btn-light" type="button" data-action="restore">恢复</button>
        <button class="btn btn-danger" type="button" data-action="permanent">永久删除</button>
        <button class="btn btn-outline-light" type="button" data-action="clear">取消</button>`;
    } else {
      el.selectionActions.innerHTML = `
        <button class="btn btn-danger" type="button" data-action="delete">删除</button>
        <button class="btn btn-outline-light" type="button" data-action="clear">取消</button>`;
    }
  }

  function renderAll() {
    pruneMetaFilters();
    renderSidebar();
    renderHeader();
    renderMetaControls();
    renderGallery();
    renderSelectionBar();
  }

  function showToast(text, actionLabel = null, actionFn = null, timeout = 5000) {
    if (toastTimer) clearTimeout(toastTimer);
    toastActionFn = actionFn;
    el.toastText.textContent = text;
    if (actionLabel && actionFn) {
      el.toastAction.hidden = false;
      el.toastAction.textContent = actionLabel;
    } else {
      el.toastAction.hidden = true;
      el.toastAction.textContent = "";
    }
    el.toast.hidden = false;
    toastTimer = setTimeout(hideToast, timeout);
  }

  function hideToast() {
    el.toast.hidden = true;
    el.toastAction.hidden = true;
    toastActionFn = null;
    if (toastTimer) {
      clearTimeout(toastTimer);
      toastTimer = null;
    }
  }

  function lockBodyIfNeeded() {
    const anyOpen = ["viewer", "confirmModal", "displayModal"]
      .some((id) => !document.getElementById(id).hidden);
    document.body.style.overflow = anyOpen ? "hidden" : "";
  }

  function confirmAction(title, message, okLabel = "确认", danger = true) {
    if (state.confirmResolve) {
      state.confirmResolve(false);
    }
    el.confirmTitle.textContent = title;
    el.confirmMessage.textContent = message;
    el.confirmOk.textContent = okLabel;
    el.confirmOk.className = `btn ${danger ? "btn-danger" : "btn-primary"}`;
    el.confirmModal.hidden = false;
    lockBodyIfNeeded();
    return new Promise((resolve) => {
      state.confirmResolve = resolve;
      el.confirmOk.focus();
    });
  }

  function resolveConfirm(value) {
    el.confirmModal.hidden = true;
    lockBodyIfNeeded();
    const resolve = state.confirmResolve;
    state.confirmResolve = null;
    if (resolve) resolve(value);
  }

  async function loadPhotos(showLoading = false) {
    if (showLoading) {
      state.loading = true;
      renderAll();
    }
    try {
      const data = await api("/api/photos");
      state.photos = Array.isArray(data.photos) ? data.photos : [];
    } catch (e) {
      showToast(`读取照片失败：${e.message}`);
    } finally {
      state.loading = false;
      pruneSelection();
      renderAll();
    }
  }

  function visibleList() {
    return visiblePhotos();
  }

  function photoById(id) {
    return state.photos.find((photo) => photo.id === id) || null;
  }

  function updateViewerFlipUi(focus = false) {
    const flipped = state.flipped;
    if (!state.animating) el.flipCard.classList.toggle("flipped", flipped);
    el.viewerCaptionBtn.textContent = flipped ? "翻回正面" : "翻看寄语";
    el.viewerCaptionBtn.setAttribute("aria-expanded", String(flipped));
    el.flipFront.setAttribute("aria-hidden", String(flipped));
    el.flipBack.setAttribute("aria-hidden", String(!flipped));
    el.flipBack.inert = !flipped;
    el.captionInput.tabIndex = flipped ? 0 : -1;
    if (focus) (flipped ? el.captionInput : el.viewerCaptionBtn).focus();
  }

  function resetFlipInstant() {
    state.animating = false;
    state.flipped = false;
    el.flipCard.getAnimations().forEach((animation) => animation.cancel());
    el.flipCard.classList.remove("flipped");
  }

  function renderBackMeta(photo) {
    const metadata = photo.metadata;
    if (!metadata) {
      el.backMeta.innerHTML = '<div class="back-meta-item"><dt>元数据</dt><dd>未记录（可能是旧版截图）</dd></div>';
      return;
    }
    const coordinates = metadata.x != null && metadata.y != null && metadata.z != null
      ? `${Number(metadata.x).toFixed(1)}, ${Number(metadata.y).toFixed(1)}, ${Number(metadata.z).toFixed(1)}`
      : "未记录";
    const items = [
      ["维度", dimensionLabel(metadata.dimension)],
      ["天气", weatherLabel(metadata.weather)],
      ["游戏内时间", formatGameTime(metadata)],
      ["视野", metadata.fov != null ? `${Math.round(metadata.fov)}°` : "未记录"],
      ["视角", cameraModeLabel(metadata.cameraMode)],
      ["玩家", present(metadata.playerName) ? metadata.playerName : "未记录"],
      ["服务器", present(metadata.serverName) ? metadata.serverName : "未记录"],
      ["光影包", shaderLabel(photo)],
      ["坐标", coordinates],
      ["分辨率", metadata.width != null && metadata.height != null ? `${metadata.width} × ${metadata.height}` : "未记录"]
    ];
    el.backMeta.innerHTML = items
      .map(([label, value]) => `<div class="back-meta-item"><dt>${escapeHtml(label)}</dt><dd>${escapeHtml(value)}</dd></div>`)
      .join("");
  }

  function renderViewer() {
    if (state.currentId === null) return;
    const photo = photoById(state.currentId);
    if (!photo) {
      closeViewer();
      return;
    }
    const list = visibleList();
    const index = list.findIndex((item) => item.id === photo.id);
    if (index === -1) {
      closeViewer();
      return;
    }
    el.viewerImage.src = imageUrl(photo.id, "file");
    el.viewerImage.alt = `照片 ${photo.id}`;
    el.viewerTitle.textContent = photo.id;
    const viewerState = [stateLabel(photo), sceneSummary(photo)].filter(Boolean).join(" · ");
    el.viewerState.textContent = viewerState || "本地照片";
    const resolution = photoResolution(photo);
    el.viewerMeta.textContent = `${formatDate(photoTime(photo), true)} · ${formatBytes(photo.sizeBytes)}${resolution ? ` · ${resolution.width} × ${resolution.height}` : ""}`;
    el.viewerPrev.disabled = index <= 0;
    el.viewerNext.disabled = index >= list.length - 1;
    el.viewerFavoriteBtn.textContent = photo.favorite ? "取消收藏" : "收藏";
    el.viewerRestoreBtn.hidden = !photo.trashed;
    el.viewerDeleteBtn.textContent = photo.trashed ? "永久删除" : "删除照片";
    el.captionDate.textContent = formatDate(photoTime(photo));
    if (document.activeElement !== el.captionInput) {
      el.captionInput.value = photo.caption || "";
    }
    el.captionCount.textContent = `${(photo.caption || "").length} / 200`;
    if (!state.captionPending) {
      el.captionSaveState.textContent = "本地自动保存";
    }
    renderBackMeta(photo);
    if (!state.animating) updateViewerFlipUi(false);
  }

  function openViewer(id) {
    state.currentId = id;
    resetFlipInstant();
    el.viewer.hidden = false;
    el.captionInput.value = "";
    el.captionSaveState.textContent = "本地自动保存";
    lockBodyIfNeeded();
    renderViewer();
  }

  function closeViewer() {
    flushCaptionSave();
    if (el.flipCard) {
      resetFlipInstant();
    }
    el.viewer.hidden = true;
    state.currentId = null;
    lockBodyIfNeeded();
  }

  function moveViewer(delta) {
    if (state.currentId === null || state.animating) return;
    flushCaptionSave();
    const list = visibleList();
    const index = list.findIndex((item) => item.id === state.currentId);
    const next = list[index + delta];
    if (!next) return;
    state.currentId = next.id;
    resetFlipInstant();
    renderViewer();
  }

  function scheduleCaptionFlush(delay = 350) {
    if (state.captionTimer) clearTimeout(state.captionTimer);
    state.captionTimer = setTimeout(() => {
      state.captionTimer = null;
      flushCaptionSave();
    }, delay);
  }

  function flushCaptionSave() {
    if (state.captionTimer) {
      clearTimeout(state.captionTimer);
      state.captionTimer = null;
    }
    const pending = state.captionPending;
    if (!pending) return;
    state.captionPending = null;
    state.captionChain = state.captionChain.then(async () => {
      try {
        await api(`/api/photos/${encodeURIComponent(pending.id)}/update`, {
          method: "POST",
          body: { caption: pending.value },
          keepalive: true
        });
        const photo = photoById(pending.id);
        if (photo) photo.caption = pending.value;
        if (state.currentId === pending.id && document.activeElement !== el.captionInput) {
          el.captionSaveState.textContent = "已保存到本地";
        } else if (state.currentId === pending.id) {
          el.captionSaveState.textContent = "已保存";
        }
      } catch (e) {
        if (state.currentId === pending.id) el.captionSaveState.textContent = "保存失败";
        showToast(`寄语保存失败：${e.message}`);
      }
      if (state.captionPending && !state.captionTimer) {
        scheduleCaptionFlush(0);
      }
    });
  }

  function flushCaptionWithBeacon() {
    const pending = state.captionPending;
    if (!pending) return;
    state.captionPending = null;
    if (state.captionTimer) {
      clearTimeout(state.captionTimer);
      state.captionTimer = null;
    }
    const url = new URL(`/api/photos/${encodeURIComponent(pending.id)}/update`, location.origin);
    if (TOKEN) url.searchParams.set("token", TOKEN);
    const payload = JSON.stringify({ caption: pending.value });
    const sendFallback = () => {
      fetch(url, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: payload,
        keepalive: true,
        cache: "no-store"
      }).catch(() => {});
    };
    try {
      if (navigator.sendBeacon
          && navigator.sendBeacon(url.toString(), new Blob([payload], { type: "application/json" }))) {
        return;
      }
      sendFallback();
    } catch (e) {
      sendFallback();
    }
  }

  async function requestClosePage() {
    if (!EMBED || state.closingPage) return;
    state.closingPage = true;
    flushCaptionSave();
    await state.captionChain;
    try {
      await api("/api/ui/close", { method: "POST", body: {} });
      showToast("正在关闭管理页…");
    } catch (e) {
      state.closingPage = false;
      showToast(`关闭失败：${e.message}`);
    }
  }

  function setFlipped(toBack, animate = true, focus = true) {
    if (state.animating || state.flipped === toBack) return;
    const from = state.flipped ? 180 : 0;
    const target = toBack ? 180 : 0;
    const dir = toBack ? 1 : -1;
    const reduceMotion = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    el.flipCard.getAnimations().forEach((animation) => animation.cancel());
    if (!animate || reduceMotion) {
      state.flipped = toBack;
      updateViewerFlipUi(focus);
      return;
    }
    state.animating = true;
    state.flipped = toBack;
    el.viewerCaptionBtn.disabled = true;
    el.flipCard.classList.remove("flipped");
    const frames = [
      { transform: `rotateY(${from}deg) translateY(0px) translateZ(0px) scale(1)`, easing: "cubic-bezier(0.2, 0.8, 0.2, 1)" },
      { offset: 0.14, transform: `rotateY(${from - 8 * dir}deg) translateY(1px) translateZ(6px) scale(0.992)`, easing: "cubic-bezier(0.45, 0.05, 0.2, 1)" },
      { offset: 0.56, transform: `rotateY(${from + 96 * dir}deg) translateY(-5px) translateZ(30px) scale(1.012)`, easing: "cubic-bezier(0.2, 0.8, 0.2, 1)" },
      { offset: 0.84, transform: `rotateY(${from + 186 * dir}deg) translateY(0px) translateZ(8px) scale(1.004)`, easing: "cubic-bezier(0.2, 0.8, 0.2, 1)" },
      { offset: 1, transform: `rotateY(${target}deg) translateY(0px) translateZ(0px) scale(1)` }
    ];
    const animation = el.flipCard.animate(frames, { duration: 760, fill: "both" });
    animation.finished.then(() => {
      animation.cancel();
      state.animating = false;
      el.viewerCaptionBtn.disabled = false;
      updateViewerFlipUi(focus);
    }).catch(() => {
      state.animating = false;
      el.viewerCaptionBtn.disabled = false;
    });
  }

  async function updatePhoto(id, patch) {
    const data = await api(`/api/photos/${encodeURIComponent(id)}/update`, { method: "POST", body: patch });
    return data.photo;
  }

  async function toggleFavoriteInViewer() {
    if (state.currentId === null || state.animating) return;
    const photo = photoById(state.currentId);
    if (!photo) return;
    flushCaptionSave();
    await state.captionChain;
    try {
      const updated = await updatePhoto(photo.id, { favorite: !photo.favorite });
      Object.assign(photo, updated);
      if (state.filter === "favorite" && !photo.favorite) {
        closeViewer();
        await loadPhotos();
        showToast("已取消收藏");
      } else {
        renderViewer();
        renderAll();
        showToast(photo.favorite ? "已收藏" : "已取消收藏");
      }
    } catch (e) {
      showToast(`收藏失败：${e.message}`);
    }
  }

  async function deleteCurrentFromViewer() {
    if (state.currentId === null || state.animating) return;
    const photo = photoById(state.currentId);
    if (!photo) return;
    flushCaptionSave();
    await state.captionChain;
    const list = visibleList();
    const index = list.findIndex((item) => item.id === photo.id);
    if (photo.trashed) {
      const ok = await confirmAction("永久删除照片？", `将永久删除「${photo.id}」，无法从回收站恢复。`, "永久删除");
      if (!ok) return;
      try {
        await api("/api/photos/permanent-delete", { method: "POST", body: { ids: [photo.id] } });
      } catch (e) {
        showToast(`删除失败：${e.message}`);
        return;
      }
    } else {
      try {
        await api("/api/photos/delete", { method: "POST", body: { ids: [photo.id] } });
      } catch (e) {
        showToast(`删除失败：${e.message}`);
        return;
      }
    }
    state.selected.delete(photo.id);
    await loadPhotos();
    const remaining = visibleList();
    if (remaining.length > 0) {
      const next = remaining[Math.min(index, remaining.length - 1)];
      openViewer(next.id);
    } else {
      closeViewer();
    }
    showToast(photo.trashed ? "已永久删除 1 张照片" : "已移入回收站 1 张");
  }

  async function restoreCurrentFromViewer() {
    if (state.currentId === null || state.animating) return;
    const photo = photoById(state.currentId);
    if (!photo) return;
    flushCaptionSave();
    await state.captionChain;
    try {
      await api("/api/photos/restore", { method: "POST", body: { ids: [photo.id] } });
    } catch (e) {
      showToast(`恢复失败：${e.message}`);
      return;
    }
    closeViewer();
    await loadPhotos();
    showToast("已恢复到照片库");
  }

  function idsOfSelected() {
    return Array.from(state.selected);
  }

  async function deleteSelected() {
    const ids = idsOfSelected();
    if (!ids.length) return;
    try {
      await api("/api/photos/delete", { method: "POST", body: { ids } });
    } catch (e) {
      showToast(`删除失败：${e.message}`);
      return;
    }
    state.selected.clear();
    state.selectionMode = false;
    await loadPhotos();
    showToast(`已移入回收站 ${ids.length} 张`, "撤销", async () => {
      try {
        await api("/api/photos/restore", { method: "POST", body: { ids } });
        await loadPhotos();
        showToast("已恢复");
      } catch (e) {
        showToast(`恢复失败：${e.message}`);
      }
    });
  }

  async function restoreSelected() {
    const ids = idsOfSelected();
    if (!ids.length) return;
    try {
      await api("/api/photos/restore", { method: "POST", body: { ids } });
    } catch (e) {
      showToast(`恢复失败：${e.message}`);
      return;
    }
    state.selected.clear();
    state.selectionMode = false;
    await loadPhotos();
    showToast(`已恢复 ${ids.length} 张`);
  }

  async function permanentDeleteSelected() {
    const ids = idsOfSelected();
    if (!ids.length) return;
    const ok = await confirmAction("永久删除照片？", `将永久删除选中的 ${ids.length} 张照片，无法恢复。`, "永久删除");
    if (!ok) return;
    try {
      await api("/api/photos/permanent-delete", { method: "POST", body: { ids } });
    } catch (e) {
      showToast(`删除失败：${e.message}`);
      return;
    }
    state.selected.clear();
    state.selectionMode = false;
    await loadPhotos();
    showToast(`已永久删除 ${ids.length} 张`);
  }

  async function emptyTrash() {
    const count = state.photos.filter((photo) => photo.trashed).length;
    if (count === 0) {
      showToast("回收站已经是空的");
      return;
    }
    const ok = await confirmAction("清空回收站？", `将永久删除回收站里的 ${count} 张照片，无法恢复。`, "清空回收站");
    if (!ok) return;
    try {
      await api("/api/photos/empty-trash", { method: "POST", body: {} });
    } catch (e) {
      showToast(`清空失败：${e.message}`);
      return;
    }
    state.selected.clear();
    await loadPhotos();
    showToast("回收站已清空");
  }

  function openViewerById(id) {
    const photo = photoById(id);
    if (!photo) return;
    openViewer(id);
  }

  function handleViewerKey(event) {
    if (el.viewer.hidden || !el.confirmModal.hidden || !el.displayModal.hidden) return;
    const target = event.target;
    if (target && (target.tagName === "TEXTAREA" || target.tagName === "INPUT" || target.isContentEditable)) {
      return;
    }
    if (event.ctrlKey || event.metaKey || event.altKey) return;
    const key = event.key.length === 1 ? event.key.toLowerCase() : event.key;
    if (key === "a" || key === "ArrowLeft") {
      event.preventDefault();
      moveViewer(-1);
    } else if (key === "d" || key === "ArrowRight") {
      event.preventDefault();
      moveViewer(1);
    }
  }

  function handleViewerWheel(event) {
    if (el.viewer.hidden || state.animating) return;
    if (!el.confirmModal.hidden || !el.displayModal.hidden) return;
    if (!event.target || !event.target.closest) return;
    if (event.target.closest("textarea, input")) return;
    if (!event.deltaY) return;
    const now = performance.now();
    if (now - state.lastWheelNav < 180) {
      event.preventDefault();
      return;
    }
    state.lastWheelNav = now;
    event.preventDefault();
    moveViewer(event.deltaY > 0 ? 1 : -1);
  }

  async function fetchPhotoBlob(id) {
    const url = new URL(`/api/photos/${encodeURIComponent(id)}/file`, location.origin);
    if (TOKEN) url.searchParams.set("token", TOKEN);
    const response = await fetch(url, { cache: "no-store" });
    if (!response.ok) throw new Error(`图片读取失败（${response.status}）`);
    return await response.blob();
  }

  async function blobToPng(blob) {
    if (blob.type === "image/png") return blob;
    const bitmap = await createImageBitmap(blob);
    try {
      const canvas = document.createElement("canvas");
      canvas.width = bitmap.width;
      canvas.height = bitmap.height;
      canvas.getContext("2d").drawImage(bitmap, 0, 0);
      const png = await new Promise((resolve) => canvas.toBlob(resolve, "image/png"));
      if (!png) throw new Error("无法转换为 PNG");
      return png;
    } finally {
      if (bitmap.close) bitmap.close();
    }
  }

  async function copyPhotoToClipboard(id) {
    const photo = photoById(id);
    if (!photo) return;
    try {
      const png = await blobToPng(await fetchPhotoBlob(id));
      if (navigator.clipboard && typeof ClipboardItem !== "undefined") {
        await navigator.clipboard.write([new ClipboardItem({ "image/png": png })]);
        showToast("照片已复制到剪贴板，可直接粘贴发送");
        return;
      }
    } catch (e) {
      // The in-game CEF build may not support the image clipboard API; use
      // the local server's OS clipboard fallback below.
    }
    try {
      await api(`/api/photos/${encodeURIComponent(id)}/copy`, { method: "POST", body: {} });
      showToast("照片已复制到剪贴板，可直接粘贴发送");
    } catch (e) {
      showToast(`复制失败：${e.message}`);
    }
  }

  function handlePhotoContextMenu(event) {
    if (!(event.target instanceof Element)) return;
    if (event.target.closest("button, input, textarea, a")) return;
    const item = event.target.closest("[data-id]");
    if (!item) return;
    event.preventDefault();
    copyPhotoToClipboard(item.dataset.id);
  }

  function handleViewerContextMenu(event) {
    if (el.viewer.hidden || state.currentId === null) return;
    if (!(event.target instanceof Element)) return;
    if (event.target.closest("button, input, textarea, a")) return;
    event.preventDefault();
    copyPhotoToClipboard(state.currentId);
  }

  function initEvents() {
    if (EMBED) {
      el.closePageBtn.hidden = false;
    }
    document.querySelectorAll(".nav-item").forEach((button) => {
      button.addEventListener("click", () => {
        if (state.filter === button.dataset.filter) return;
        state.filter = button.dataset.filter;
        state.selected.clear();
        state.selectionMode = false;
        renderAll();
      });
    });
    el.viewToggle.addEventListener("click", () => {
      state.view = state.view === "grid" ? "list" : "grid";
      renderAll();
    });
    el.selectModeBtn.addEventListener("click", () => {
      state.selectionMode = !state.selectionMode;
      renderAll();
    });
    el.primaryAction.addEventListener("click", () => {
      if (state.filter === "trash") emptyTrash();
    });
    const onMetaFilterChange = () => {
      state.metaFilters.dimension = el.filterDimension.value;
      state.metaFilters.weather = el.filterWeather.value;
      state.metaFilters.server = el.filterServer.value;
      state.metaFilters.shader = el.filterShader.value;
      state.selected.clear();
      state.selectionMode = false;
      renderAll();
    };
    for (const select of [el.filterDimension, el.filterWeather, el.filterServer, el.filterShader]) {
      select.addEventListener("change", onMetaFilterChange);
    }
    el.sortBy.addEventListener("change", () => {
      state.metaSort = el.sortBy.value;
      renderAll();
    });
    el.clearMetaFilters.addEventListener("click", () => {
      state.metaFilters = { dimension: "", weather: "", server: "", shader: "" };
      renderAll();
    });
    el.gallery.addEventListener("click", (event) => {
      const check = event.target.closest("[data-check]");
      if (check) {
        event.stopPropagation();
        const id = check.dataset.check;
        if (state.selected.has(id)) state.selected.delete(id);
        else state.selected.add(id);
        renderAll();
        return;
      }
      const item = event.target.closest("[data-id]");
      if (!item) return;
      const id = item.dataset.id;
      if (state.selectionMode) {
        if (state.selected.has(id)) state.selected.delete(id);
        else state.selected.add(id);
        renderAll();
      } else {
        openViewerById(id);
      }
    });
    el.gallery.addEventListener("keydown", (event) => {
      if (event.key !== "Enter" && event.key !== " ") return;
      if (event.target.closest("button")) return;
      const item = event.target.closest("[data-id]");
      if (!item) return;
      event.preventDefault();
      const id = item.dataset.id;
      if (state.selectionMode) {
        if (state.selected.has(id)) state.selected.delete(id);
        else state.selected.add(id);
        renderAll();
      } else {
        openViewerById(id);
      }
    });
    el.gallery.addEventListener("contextmenu", handlePhotoContextMenu);
    el.selectionActions.addEventListener("click", (event) => {
      const button = event.target.closest("[data-action]");
      if (!button) return;
      const action = button.dataset.action;
      if (action === "delete") deleteSelected();
      else if (action === "restore") restoreSelected();
      else if (action === "permanent") permanentDeleteSelected();
      else if (action === "clear") {
        state.selected.clear();
        state.selectionMode = false;
        renderAll();
      }
    });
    el.refreshBtn.addEventListener("click", () => {
      loadPhotos(true);
    });
    el.displayLinkBtn.addEventListener("click", async () => {
      try {
        const data = await api("/api/display-url");
        el.displayLink.value = data.url || "";
        el.displayModal.hidden = false;
        lockBodyIfNeeded();
      } catch (e) {
        showToast(`获取展示链接失败：${e.message}`);
      }
    });
    el.openFolderBtn.addEventListener("click", async () => {
      try {
        await api("/api/open-folder", { method: "POST", body: {} });
      } catch (e) {
        showToast(`打开文件夹失败：${e.message}`);
      }
    });
    el.closePageBtn.addEventListener("click", requestClosePage);
    el.confirmCancel.addEventListener("click", () => resolveConfirm(false));
    el.confirmOk.addEventListener("click", () => resolveConfirm(true));
    el.confirmModal.addEventListener("click", (event) => {
      if (event.target === el.confirmModal) resolveConfirm(false);
    });
    el.displayClose.addEventListener("click", () => {
      el.displayModal.hidden = true;
      lockBodyIfNeeded();
    });
    el.displayDone.addEventListener("click", () => {
      el.displayModal.hidden = true;
      lockBodyIfNeeded();
    });
    el.displayModal.addEventListener("click", (event) => {
      if (event.target === el.displayModal) {
        el.displayModal.hidden = true;
        lockBodyIfNeeded();
      }
    });
    el.copyDisplayLink.addEventListener("click", async () => {
      const value = el.displayLink.value;
      if (!value) return;
      try {
        await navigator.clipboard.writeText(value);
        showToast("展示链接已复制");
      } catch (e) {
        el.displayLink.focus();
        el.displayLink.select();
        try {
          document.execCommand("copy");
          showToast("展示链接已复制");
        } catch (ignored) {
          showToast("请手动选中并复制展示链接");
        }
      }
    });
    el.viewerClose.addEventListener("click", closeViewer);
    el.viewerPrev.addEventListener("click", () => moveViewer(-1));
    el.viewerNext.addEventListener("click", () => moveViewer(1));
    el.viewer.addEventListener("contextmenu", handleViewerContextMenu);
    el.viewer.addEventListener("wheel", handleViewerWheel, { passive: false });
    el.viewerCaptionBtn.addEventListener("click", () => setFlipped(!state.flipped));
    el.viewerFavoriteBtn.addEventListener("click", toggleFavoriteInViewer);
    el.viewerRestoreBtn.addEventListener("click", restoreCurrentFromViewer);
    el.viewerDeleteBtn.addEventListener("click", deleteCurrentFromViewer);
    el.captionInput.addEventListener("input", () => {
      if (state.currentId === null) return;
      const photo = photoById(state.currentId);
      if (!photo) return;
      const value = el.captionInput.value;
      photo.caption = value;
      el.captionCount.textContent = `${value.length} / 200`;
      el.captionSaveState.textContent = "保存中…";
      state.captionPending = { id: photo.id, value };
      scheduleCaptionFlush();
    });
    el.captionInput.addEventListener("blur", () => flushCaptionSave());
    document.addEventListener("keydown", handleViewerKey);
    el.toastAction.addEventListener("click", () => {
      if (toastActionFn) {
        const fn = toastActionFn;
        toastActionFn = null;
        fn();
      }
    });
    document.addEventListener("keydown", (event) => {
      if (event.key !== "Escape") return;
      if (!el.confirmModal.hidden) {
        event.preventDefault();
        resolveConfirm(false);
        return;
      }
      if (!el.displayModal.hidden) {
        event.preventDefault();
        el.displayModal.hidden = true;
        lockBodyIfNeeded();
        return;
      }
      if (!el.viewer.hidden) {
        event.preventDefault();
        if (state.flipped) setFlipped(false);
        else closeViewer();
        return;
      }
      if (state.selected.size > 0) {
        event.preventDefault();
        state.selected.clear();
        state.selectionMode = false;
        renderAll();
        return;
      }
      if (EMBED) {
        event.preventDefault();
        requestClosePage();
      }
    });
    window.addEventListener("pagehide", flushCaptionWithBeacon);
    document.addEventListener("visibilitychange", () => {
      if (document.visibilityState === "hidden") flushCaptionSave();
    });
  }

  function init() {
    initEvents();
    if (!TOKEN) {
      state.loading = false;
      state.photos = [];
      renderAll();
      showToast("缺少会话令牌，请从游戏内按 M 重新打开管理页", null, null, 7000);
      return;
    }
    renderAll();
    loadPhotos(false);
  }

  init();
})();
