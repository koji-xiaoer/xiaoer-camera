(() => {
  "use strict";

  const query = new URLSearchParams(location.search);
  const TOKEN = query.get("dtoken") || sessionStorage.getItem("hc_display_token") || "";
  if (query.get("dtoken")) sessionStorage.setItem("hc_display_token", query.get("dtoken"));

  const state = {
    photos: [],
    currentId: null,
    flipped: false,
    animating: false
  };

  const el = {
    grid: document.getElementById("displayGrid"),
    count: document.getElementById("displayCount"),
    empty: document.getElementById("displayEmpty"),
    viewer: document.getElementById("displayViewer"),
    title: document.getElementById("displayViewerTitle"),
    state: document.getElementById("displayViewerState"),
    prev: document.getElementById("displayPrev"),
    next: document.getElementById("displayNext"),
    close: document.getElementById("displayClose"),
    flipCard: document.getElementById("displayFlipCard"),
    flipFront: document.getElementById("displayFlipFront"),
    flipBack: document.getElementById("displayFlipBack"),
    image: document.getElementById("displayImage"),
    captionDate: document.getElementById("displayCaptionDate"),
    message: document.getElementById("displayMessage"),
    meta: document.getElementById("displayViewerMeta"),
    captionBtn: document.getElementById("displayCaptionBtn")
  };

  function escapeHtml(value) {
    return String(value == null ? "" : value).replace(/[&<>"']/g, (ch) => ({
      "&": "&amp;", "<": "&lt;", ">": "&gt;", "\"": "&quot;", "'": "&#39;"
    }[ch]));
  }

  function imageUrl(id, kind, size = 720) {
    const url = new URL(`/api/display/photos/${encodeURIComponent(id)}/${kind}`, location.origin);
    if (TOKEN) url.searchParams.set("dtoken", TOKEN);
    if (kind === "thumb") url.searchParams.set("s", String(size));
    return url.toString();
  }

  async function api(path) {
    const url = new URL(path, location.origin);
    if (TOKEN) url.searchParams.set("dtoken", TOKEN);
    const response = await fetch(url, { cache: "no-store" });
    let data = null;
    try {
      data = await response.json();
    } catch (ignored) {
    }
    if (!response.ok || (data && data.status === "ERROR")) {
      const error = new Error(data && data.msg ? data.msg : `请求失败（${response.status}）`);
      error.status = response.status;
      throw error;
    }
    return data;
  }

  function formatDate(ms) {
    if (!ms) return "";
    const date = new Date(ms);
    if (Number.isNaN(date.getTime())) return "";
    return date.toLocaleString("zh-CN", {
      month: "numeric", day: "numeric", hour: "2-digit", minute: "2-digit"
    });
  }

  function renderGrid() {
    el.count.textContent = state.photos.length ? `${state.photos.length} 张照片` : "";
    el.empty.hidden = state.photos.length > 0;
    if (!state.photos.length) {
      el.grid.innerHTML = "";
      return;
    }
    el.grid.innerHTML = state.photos.map((photo) => `
      <button class="display-card" type="button" data-id="${escapeHtml(photo.id)}">
        <div class="thumb">
          <img loading="lazy" src="${imageUrl(photo.id, "thumb", 720)}" alt="照片 ${escapeHtml(photo.id)}">
        </div>
        ${photo.caption ? `<div class="display-caption">${escapeHtml(photo.caption)}</div>` : ""}
        <div class="display-kicker">${escapeHtml(formatDate(photo.createdAt))}</div>
      </button>`).join("");
  }

  async function load() {
    try {
      const data = await api("/api/display/photos");
      state.photos = Array.isArray(data.photos) ? data.photos : [];
    } catch (e) {
      state.photos = [];
      el.empty.textContent = e.status === 401 ? "展示链接已失效，请从管理页重新生成。" : "读取照片失败。";
    }
    renderGrid();
  }

  function updateFlipUi(focus = false) {
    const flipped = state.flipped;
    if (!state.animating) el.flipCard.classList.toggle("flipped", flipped);
    el.captionBtn.textContent = flipped ? "翻回正面" : "翻看寄语";
    el.captionBtn.setAttribute("aria-expanded", String(flipped));
    el.flipFront.setAttribute("aria-hidden", String(flipped));
    el.flipBack.setAttribute("aria-hidden", String(!flipped));
    el.flipBack.inert = !flipped;
    if (focus) el.captionBtn.focus();
  }

  function resetFlip() {
    state.flipped = false;
    state.animating = false;
    el.flipCard.getAnimations().forEach((animation) => animation.cancel());
    el.flipCard.classList.remove("flipped");
  }

  function renderViewer() {
    if (state.currentId === null) return;
    const photo = state.photos.find((item) => item.id === state.currentId);
    if (!photo) {
      closeViewer();
      return;
    }
    const index = state.photos.findIndex((item) => item.id === photo.id);
    el.image.src = imageUrl(photo.id, "file");
    el.image.alt = `照片 ${photo.id}`;
    el.title.textContent = photo.id;
    el.state.textContent = formatDate(photo.createdAt);
    el.meta.textContent = formatDate(photo.createdAt);
    el.captionDate.textContent = formatDate(photo.createdAt);
    el.message.textContent = photo.caption || "这张照片还没有寄语。";
    el.message.classList.toggle("empty", !photo.caption);
    el.prev.disabled = index <= 0;
    el.next.disabled = index >= state.photos.length - 1;
    updateFlipUi(false);
  }

  function openViewer(id) {
    state.currentId = id;
    resetFlip();
    el.viewer.hidden = false;
    document.body.style.overflow = "hidden";
    renderViewer();
  }

  function closeViewer() {
    el.viewer.hidden = true;
    state.currentId = null;
    resetFlip();
    document.body.style.overflow = "";
  }

  function move(delta) {
    if (state.currentId === null || state.animating) return;
    const index = state.photos.findIndex((item) => item.id === state.currentId);
    const next = state.photos[index + delta];
    if (!next) return;
    state.currentId = next.id;
    resetFlip();
    renderViewer();
  }

  function setFlipped(toBack) {
    if (state.animating || state.flipped === toBack) return;
    const from = state.flipped ? 180 : 0;
    const target = toBack ? 180 : 0;
    const dir = toBack ? 1 : -1;
    const reduceMotion = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    el.flipCard.getAnimations().forEach((animation) => animation.cancel());
    if (reduceMotion) {
      state.flipped = toBack;
      updateFlipUi(true);
      return;
    }
    state.animating = true;
    state.flipped = toBack;
    el.captionBtn.disabled = true;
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
      el.captionBtn.disabled = false;
      updateFlipUi(true);
    }).catch(() => {
      state.animating = false;
      el.captionBtn.disabled = false;
    });
  }

  el.grid.addEventListener("click", (event) => {
    const card = event.target.closest("[data-id]");
    if (card) openViewer(card.dataset.id);
  });
  el.close.addEventListener("click", closeViewer);
  el.prev.addEventListener("click", () => move(-1));
  el.next.addEventListener("click", () => move(1));
  el.captionBtn.addEventListener("click", () => setFlipped(!state.flipped));
  el.viewer.addEventListener("click", (event) => {
    if (event.target === el.viewer) closeViewer();
  });
  document.addEventListener("keydown", (event) => {
    if (el.viewer.hidden) return;
    if (event.target && (event.target.tagName === "INPUT" || event.target.tagName === "TEXTAREA")) return;
    if (event.key === "Escape") {
      if (state.flipped) setFlipped(false);
      else closeViewer();
    } else if (event.key === "ArrowLeft") {
      event.preventDefault();
      move(-1);
    } else if (event.key === "ArrowRight") {
      event.preventDefault();
      move(1);
    }
  });

  load();
})();
