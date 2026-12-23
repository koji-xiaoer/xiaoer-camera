(() => {
  "use strict";

  const query = new URLSearchParams(location.search);
  const TOKEN = query.get("token") || sessionStorage.getItem("hc_token") || "";
  const EMBED = query.get("embed") === "1";
  if (query.get("token")) sessionStorage.setItem("hc_token", query.get("token"));

  const FILTER_TITLES = {
    all: "全部照片",
    pending: "未上传",
    uploaded: "已上传",
    favorite: "收藏",
    trash: "回收站"
  };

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
    uploadInFlight: false,
    closingPage: false,
    siteStatus: null,
    confirmResolve: null
  };

  const el = {
    countPending: document.getElementById("countPending"),
    countTrash: document.getElementById("countTrash"),
    siteLoginBtn: document.getElementById("siteLoginBtn"),
    siteStatusText: document.getElementById("siteStatusText"),
    siteStatusDetail: document.getElementById("siteStatusDetail"),
    refreshBtn: document.getElementById("refreshBtn"),
    displayLinkBtn: document.getElementById("displayLinkBtn"),
    openFolderBtn: document.getElementById("openFolderBtn"),
    closePageBtn: document.getElementById("closePageBtn"),
    pageTitle: document.getElementById("pageTitle"),
    pageMeta: document.getElementById("pageMeta"),
    viewToggle: document.getElementById("viewToggle"),
    selectModeBtn: document.getElementById("selectModeBtn"),
    primaryAction: document.getElementById("primaryAction"),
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
    viewerMeta: document.getElementById("viewerMeta"),
    viewerCaptionBtn: document.getElementById("viewerCaptionBtn"),
    viewerFavoriteBtn: document.getElementById("viewerFavoriteBtn"),
    viewerRestoreBtn: document.getElementById("viewerRestoreBtn"),
    viewerDeleteBtn: document.getElementById("viewerDeleteBtn"),
    loginModal: document.getElementById("loginModal"),
    loginClose: document.getElementById("loginClose"),
    loginForm: document.getElementById("loginForm"),
    loginUsername: document.getElementById("loginUsername"),
    loginPassword: document.getElementById("loginPassword"),
    loginError: document.getElementById("loginError"),
    loginCancel: document.getElementById("loginCancel"),
    loginSubmit: document.getElementById("loginSubmit"),
    uploadModal: document.getElementById("uploadModal"),
    uploadClose: document.getElementById("uploadClose"),
    uploadCount: document.getElementById("uploadCount"),
    uploadError: document.getElementById("uploadError"),
    reviewGrid: document.getElementById("reviewGrid"),
    batchNote: document.getElementById("batchNote"),
    approveUpload: document.getElementById("approveUpload"),
    uploadCancel: document.getElementById("uploadCancel"),
    uploadConfirm: document.getElementById("uploadConfirm"),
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
    if (TOKEN) headers["X-HC-Token"] = TOKEN;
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

  function stateLabel(photo) {
    if (photo.trashed) return "已删除";
    return photo.uploaded ? "已上传" : "未上传";
  }

  function stateClass(photo) {
    if (photo.trashed) return "trashed";
    return photo.uploaded ? "uploaded" : "pending";
  }

  function livePhotos() {
    return state.photos.filter((photo) => !photo.trashed);
  }

  function visiblePhotos() {
    const filter = state.filter;
    return state.photos.filter((photo) => {
      if (filter === "trash") return photo.trashed;
      if (photo.trashed) return false;
      if (filter === "pending") return !photo.uploaded;
      if (filter === "uploaded") return photo.uploaded;
      if (filter === "favorite") return photo.favorite;
      return true;
    }).sort((a, b) => (b.createdAt - a.createdAt) || a.id.localeCompare(b.id));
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
    el.countPending.textContent = String(live.filter((photo) => !photo.uploaded).length);
    el.countTrash.textContent = String(state.photos.filter((photo) => photo.trashed).length);
    document.querySelectorAll(".nav-item").forEach((button) => {
      button.classList.toggle("active", button.dataset.filter === state.filter);
    });
  }

  function renderHeader() {
    const visible = visiblePhotos();
    const live = livePhotos();
    el.pageTitle.textContent = FILTER_TITLES[state.filter] || "照片";
    if (state.filter === "all") {
      el.pageMeta.textContent = state.loading
        ? "正在读取照片…"
        : `共 ${live.length} 张 · 未上传 ${live.filter((p) => !p.uploaded).length} 张`;
    } else if (state.filter === "pending") {
      el.pageMeta.textContent = `${visible.length} 张未上传`;
    } else if (state.filter === "uploaded") {
      el.pageMeta.textContent = `${visible.length} 张已上传`;
    } else if (state.filter === "favorite") {
      el.pageMeta.textContent = `${visible.length} 张收藏`;
    } else {
      el.pageMeta.textContent = `${visible.length} 张已删除 · 可恢复或永久删除`;
    }

    el.viewToggle.textContent = state.view === "grid" ? "列表视图" : "网格视图";
    el.viewToggle.hidden = visible.length === 0;
    el.selectModeBtn.textContent = state.selectionMode ? "完成" : "多选";
    el.selectModeBtn.hidden = visible.length === 0;

    if (state.filter === "trash") {
      el.primaryAction.classList.remove("btn-primary");
      el.primaryAction.classList.add("btn-danger");
      el.primaryAction.textContent = "清空回收站";
      el.primaryAction.hidden = visible.length === 0 || state.selected.size > 0;
    } else {
      el.primaryAction.classList.add("btn-primary");
      el.primaryAction.classList.remove("btn-danger");
      el.primaryAction.textContent = "选择并上传";
      el.primaryAction.hidden = state.selected.size > 0 || visible.length === 0;
    }
    el.primaryAction.disabled = state.loading;
  }

  function cardHtml(photo) {
    const selected = state.selected.has(photo.id);
    const captionTitle = photo.caption ? ` title="${escapeHtml(photo.caption)}"` : "";
    return `
      <article class="photo-card${selected ? " selected" : ""}${photo.trashed ? " trashed" : ""}" data-id="${escapeHtml(photo.id)}" role="button" tabindex="0" aria-label="打开照片 ${escapeHtml(photo.id)}"${captionTitle}>
        <div class="thumb">
          <img loading="lazy" src="${imageUrl(photo.id, "thumb", 480)}" alt="照片 ${escapeHtml(photo.id)}">
          <button class="check" type="button" data-check="${escapeHtml(photo.id)}" aria-label="选择照片 ${escapeHtml(photo.id)}" aria-pressed="${selected}">${selected ? "✓" : ""}</button>
        </div>
        <div class="card-meta">
          <span class="card-date">${escapeHtml(formatDate(photo.createdAt))}</span>
          <span class="card-state ${stateClass(photo)}">${stateLabel(photo)}</span>
        </div>
      </article>`;
  }

  function rowHtml(photo) {
    const selected = state.selected.has(photo.id);
    return `
      <div class="row${selected ? " selected" : ""}" data-id="${escapeHtml(photo.id)}" role="button" tabindex="0" aria-label="打开照片 ${escapeHtml(photo.id)}">
        <button class="check row-check" type="button" data-check="${escapeHtml(photo.id)}" aria-label="选择照片 ${escapeHtml(photo.id)}" aria-pressed="${selected}">${selected ? "✓" : ""}</button>
        <div class="row-thumb">
          <img loading="lazy" src="${imageUrl(photo.id, "thumb", 480)}" alt="">
        </div>
        <div class="row-main">
          <span class="row-name">${escapeHtml(photo.id)}</span>
          ${photo.caption ? `<span class="row-caption">${escapeHtml(photo.caption)}</span>` : ""}
        </div>
        <span class="row-date">${escapeHtml(formatDate(photo.createdAt))}</span>
        <span class="row-size">${escapeHtml(formatBytes(photo.sizeBytes))}</span>
        <span class="row-state ${stateClass(photo)}">${stateLabel(photo)}</span>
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
      let message = "还没有照片，按 P 取景拍一张试试。";
      if (state.filter === "trash") message = "删除的照片会先放在这里，避免误删。";
      else if (state.filter === "pending") message = "没有未上传的照片。";
      else if (state.filter === "uploaded") message = "还没有上传过照片。";
      else if (state.filter === "favorite") message = "还没有收藏的照片。";
      el.gallery.innerHTML = `<div class="empty-state"><strong>${state.filter === "trash" ? "回收站是空的" : "没有照片"}</strong><span>${escapeHtml(message)}</span></div>`;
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
    const over = count > 30;
    const liveSelected = selectedRecords().filter((photo) => !photo.trashed);
    const uploadedSelected = liveSelected.filter((photo) => photo.uploaded).length;
    let blocked = false;
    if (state.filter === "trash") {
      el.selectionNote.textContent = "可恢复或永久删除";
    } else if (uploadedSelected > 0) {
      el.selectionNote.textContent = "含已上传照片，不能再次上传";
      blocked = true;
    } else if (over) {
      el.selectionNote.textContent = "超过单次上限 30 张";
      blocked = true;
    } else {
      el.selectionNote.textContent = "单次最多 30 张";
    }
    el.selectionNote.classList.toggle("over", blocked);
    if (state.filter === "trash") {
      el.selectionActions.innerHTML = `
        <button class="btn btn-light" type="button" data-action="restore">恢复</button>
        <button class="btn btn-danger" type="button" data-action="permanent">永久删除</button>
        <button class="btn btn-outline-light" type="button" data-action="clear">取消</button>`;
    } else {
      el.selectionActions.innerHTML = `
        <button class="btn btn-light" type="button" data-action="upload"${blocked ? " disabled" : ""}>上传到网站 (${count})</button>
        <button class="btn btn-danger" type="button" data-action="delete">删除</button>
        <button class="btn btn-outline-light" type="button" data-action="clear">取消</button>`;
    }
  }

  function renderAll() {
    renderSidebar();
    renderHeader();
    renderGallery();
    renderSelectionBar();
  }

  function renderSiteStatus() {
    const status = state.siteStatus;
    if (!status) {
      el.siteStatusText.textContent = "检查中…";
      el.siteStatusDetail.innerHTML = "目标：和谐小镇日记 · 游戏摄影相册<br>每批最多 30 张";
      el.siteLoginBtn.textContent = "登录";
      return;
    }
    if (status.loggedIn) {
      el.siteStatusText.textContent = `已连接：${status.username || "站点账号"}`;
      el.siteStatusDetail.innerHTML = "目标：和谐小镇日记 · 游戏摄影相册<br>每批最多 30 张";
      el.siteLoginBtn.textContent = "退出";
    } else {
      el.siteStatusText.textContent = status.message && status.message.includes("无法连接") ? "无法连接网站" : "未登录";
      el.siteStatusDetail.innerHTML = status.message
        ? `${escapeHtml(status.message)}<br>每批最多 30 张`
        : "目标：和谐小镇日记 · 游戏摄影相册<br>每批最多 30 张";
      el.siteLoginBtn.textContent = "登录";
    }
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
    const anyOpen = ["viewer", "loginModal", "uploadModal", "confirmModal", "displayModal"]
      .some((id) => !document.getElementById(id).hidden);
    document.body.style.overflow = anyOpen ? "hidden" : "";
  }

  function openLoginModal() {
    el.loginError.hidden = true;
    el.loginPassword.value = "";
    el.loginModal.hidden = false;
    lockBodyIfNeeded();
    el.loginUsername.focus();
  }

  function closeLoginModal() {
    el.loginModal.hidden = true;
    el.loginPassword.value = "";
    lockBodyIfNeeded();
  }

  function openUploadModal() {
    const items = selectedRecords().filter((photo) => !photo.trashed);
    if (items.length === 0) {
      showToast("请先选择要上传的照片");
      return;
    }
    const uploadedCount = items.filter((photo) => photo.uploaded).length;
    el.reviewGrid.innerHTML = items
      .sort((a, b) => b.createdAt - a.createdAt)
      .map((photo) => `
        <div class="review-item">
          <div class="review-thumb"><img loading="lazy" src="${imageUrl(photo.id, "thumb", 480)}" alt=""></div>
          <div class="review-name">${escapeHtml(photo.id)}</div>
          <div class="review-caption">${photo.caption ? escapeHtml(photo.caption) : "未填写寄语"}</div>
        </div>`).join("");
    el.uploadCount.textContent = `已选 ${items.length} / 30`;
    el.uploadError.hidden = true;
    el.uploadError.textContent = "";
    if (items.length > 30) {
      el.uploadError.hidden = false;
      el.uploadError.textContent = `已选择 ${items.length} 张，超过单次上限 30 张。请返回取消部分选择。`;
    } else if (uploadedCount > 0) {
      el.uploadError.hidden = false;
      el.uploadError.textContent = `所选照片中有 ${uploadedCount} 张已经上传过，不能再次上传。请返回取消选择这些照片。`;
    }
    el.approveUpload.checked = false;
    el.batchNote.value = "";
    el.uploadConfirm.textContent = `确认上传 ${items.length} 张`;
    el.uploadConfirm.disabled = items.length > 30;
    el.uploadClose.disabled = false;
    el.uploadCancel.disabled = false;
    el.uploadModal.hidden = false;
    lockBodyIfNeeded();
    updateUploadConfirm();
  }

  function closeUploadModal() {
    if (state.uploadInFlight) return;
    el.uploadModal.hidden = true;
    lockBodyIfNeeded();
  }

  function updateUploadConfirm() {
    const items = selectedRecords().filter((photo) => !photo.trashed);
    const blocked = items.length === 0 || items.length > 30 || items.some((photo) => photo.uploaded);
    el.uploadConfirm.disabled = state.uploadInFlight || !el.approveUpload.checked || blocked;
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

  async function loadSiteStatus(force = false) {
    try {
      const data = await api("/api/site/status");
      state.siteStatus = {
        loggedIn: !!data.loggedIn,
        username: data.username || "",
        message: data.message || ""
      };
    } catch (e) {
      state.siteStatus = { loggedIn: false, username: "", message: e.message };
    }
    renderSiteStatus();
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
    el.viewerState.textContent = `${stateLabel(photo)}${photo.favorite ? " · 已收藏" : ""}`;
    el.viewerMeta.textContent = `${formatDate(photo.createdAt, true)} · ${formatBytes(photo.sizeBytes)}${photo.width > 0 ? ` · ${photo.width} × ${photo.height}` : ""}`;
    el.viewerPrev.disabled = index <= 0;
    el.viewerNext.disabled = index >= list.length - 1;
    el.viewerFavoriteBtn.textContent = photo.favorite ? "取消收藏" : "收藏";
    el.viewerRestoreBtn.hidden = !photo.trashed;
    el.viewerDeleteBtn.textContent = photo.trashed ? "永久删除" : "删除照片";
    el.captionDate.textContent = formatDate(photo.createdAt);
    if (document.activeElement !== el.captionInput) {
      el.captionInput.value = photo.caption || "";
    }
    el.captionCount.textContent = `${(photo.caption || "").length} / 200`;
    if (!state.captionPending) {
      el.captionSaveState.textContent = "本地自动保存";
    }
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
    if (state.currentId === null || state.animating || state.uploadInFlight) return;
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

  async function submitLogin(event) {
    event.preventDefault();
    el.loginError.hidden = true;
    const username = el.loginUsername.value.trim();
    const password = el.loginPassword.value;
    if (!username || !password) {
      el.loginError.hidden = false;
      el.loginError.textContent = "请输入账号和密码";
      return;
    }
    el.loginSubmit.disabled = true;
    el.loginSubmit.textContent = "登录中…";
    try {
      const data = await api("/api/site/login", { method: "POST", body: { username, password } });
      state.siteStatus = { loggedIn: true, username: data.username || username, message: "" };
      renderSiteStatus();
      el.loginPassword.value = "";
      closeLoginModal();
      showToast("已连接网站账号");
    } catch (e) {
      el.loginError.hidden = false;
      el.loginError.textContent = e.message;
    } finally {
      el.loginSubmit.disabled = false;
      el.loginSubmit.textContent = "登录";
    }
  }

  async function logoutSite() {
    const ok = await confirmAction("退出网站账号？", "退出后需要重新登录才能上传照片。", "退出", false);
    if (!ok) return;
    try {
      await api("/api/site/logout", { method: "POST", body: {} });
      state.siteStatus = { loggedIn: false, username: "", message: "" };
      renderSiteStatus();
      showToast("已退出网站账号");
    } catch (e) {
      showToast(`退出失败：${e.message}`);
    }
  }

  async function submitUpload() {
    if (state.uploadInFlight) return;
    const items = selectedRecords().filter((photo) => !photo.trashed);
    if (items.length === 0 || items.length > 30 || items.some((photo) => photo.uploaded)
        || !el.approveUpload.checked) return;
    state.uploadInFlight = true;
    el.uploadError.hidden = true;
    el.uploadConfirm.disabled = true;
    el.uploadConfirm.textContent = "上传中…";
    el.uploadClose.disabled = true;
    el.uploadCancel.disabled = true;
    const ids = items.map((photo) => photo.id);
    const note = el.batchNote.value;
    try {
      flushCaptionSave();
      await state.captionChain;
      const data = await api("/api/site/upload", {
        method: "POST",
        body: { ids, note, approved: true }
      });
      state.uploadInFlight = false;
      el.uploadModal.hidden = true;
      state.selected.clear();
      state.selectionMode = false;
      lockBodyIfNeeded();
      await loadPhotos();
      showToast(`已上传 ${data.uploaded} 张到「游戏摄影」相册`, null, null, 6500);
    } catch (e) {
      state.uploadInFlight = false;
      el.uploadClose.disabled = false;
      el.uploadCancel.disabled = false;
      el.uploadConfirm.textContent = `确认上传 ${items.length} 张`;
      if (e.status === 401) {
        el.uploadModal.hidden = true;
        lockBodyIfNeeded();
        state.siteStatus = { loggedIn: false, username: "", message: "请先登录网站" };
        renderSiteStatus();
        openLoginModal();
        showToast("请先登录网站后再上传");
      } else {
        el.uploadError.hidden = false;
        el.uploadError.textContent = e.message;
      }
      updateUploadConfirm();
    }
  }

  function openViewerById(id) {
    const photo = photoById(id);
    if (!photo) return;
    openViewer(id);
  }

  function handleViewerKey(event) {
    if (el.viewer.hidden || !el.confirmModal.hidden || !el.loginModal.hidden
        || !el.uploadModal.hidden || !el.displayModal.hidden) return;
    if (event.target && (event.target.tagName === "TEXTAREA" || event.target.tagName === "INPUT")) return;
    if (event.key === "ArrowLeft") {
      event.preventDefault();
      moveViewer(-1);
    } else if (event.key === "ArrowRight") {
      event.preventDefault();
      moveViewer(1);
    }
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
      if (state.filter === "trash") {
        emptyTrash();
        return;
      }
      if (state.selected.size > 0) {
        openUploadModal();
        return;
      }
      state.selectionMode = true;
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
    el.selectionActions.addEventListener("click", (event) => {
      const button = event.target.closest("[data-action]");
      if (!button) return;
      const action = button.dataset.action;
      if (action === "upload") openUploadModal();
      else if (action === "delete") deleteSelected();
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
      loadSiteStatus(true);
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
    el.siteLoginBtn.addEventListener("click", () => {
      if (state.siteStatus && state.siteStatus.loggedIn) logoutSite();
      else openLoginModal();
    });
    el.loginForm.addEventListener("submit", submitLogin);
    el.loginClose.addEventListener("click", closeLoginModal);
    el.loginCancel.addEventListener("click", closeLoginModal);
    el.loginModal.addEventListener("click", (event) => {
      if (event.target === el.loginModal) closeLoginModal();
    });
    el.uploadClose.addEventListener("click", closeUploadModal);
    el.uploadCancel.addEventListener("click", closeUploadModal);
    el.uploadModal.addEventListener("click", (event) => {
      if (event.target === el.uploadModal) closeUploadModal();
    });
    el.approveUpload.addEventListener("change", updateUploadConfirm);
    el.uploadConfirm.addEventListener("click", submitUpload);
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
      if (!el.loginModal.hidden) {
        event.preventDefault();
        closeLoginModal();
        return;
      }
      if (!el.uploadModal.hidden) {
        event.preventDefault();
        if (!state.uploadInFlight) closeUploadModal();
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
    loadSiteStatus(false);
    loadPhotos(false);
  }

  init();
})();
