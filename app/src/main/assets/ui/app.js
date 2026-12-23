// Fallback giả lập khi xem demo giao diện trên trình duyệt PC / IDE
if (typeof window.AndroidBridge === "undefined") {
  window.AndroidBridge = {
    openMidiPicker: () => showToast("Demo PC: Mở chọn file MIDI"),
    openAccessibilitySettings: () => showToast("Demo PC: Mở cài đặt Trợ năng"),
    openOverlaySettings: () => showToast("Demo PC: Mở cài đặt Cửa sổ nổi"),
    launchFloatingOverlay: () => showToast("Demo PC: Bật Thanh Điều Khiển Nổi"),
    loadSheetText: (text, bpm, title) =>
      JSON.stringify({ success: true, title, noteCount: text.trim().split(/\s+/).length, durationSec: 45, suggestedTranspose: 0 }),
    playSavedSong: () => JSON.stringify({ success: true, title: "Demo Song", noteCount: 42, durationSec: 30, suggestedTranspose: 0 }),
    removeSavedSong: () => {},
    clearSavedSongs: () => {},
    setSpeed: () => {},
    setTranspose: () => {},
    setMode36: () => {},
    setAutoFold: () => {},
    checkForUpdates: () => showToast("Demo PC: Đang dùng bản mới nhất v1.1.0"),
    requestStatus: () =>
      window.onStatusUpdate &&
      window.onStatusUpdate({ accOk: true, ovOk: true, tlX: 320, tlY: 520, brX: 1980, brY: 860 }),
  };
}

const SHARP_PCS = new Set([1, 3, 6, 8, 10]);
const OCTAVE_ROWS = [
  { label: "Cao", startMidi: 72 },
  { label: "Vừa", startMidi: 60 },
  { label: "Thấp", startMidi: 48 },
];
const KEY_LABELS = {
  48: "Z", 49: "Z#", 50: "X", 51: "X#", 52: "C", 53: "V", 54: "V#", 55: "B", 56: "B#", 57: "N", 58: "N#", 59: "M",
  60: "A", 61: "A#", 62: "S", 63: "S#", 64: "D", 65: "F", 66: "F#", 67: "G", 68: "G#", 69: "H", 70: "H#", 71: "J",
  72: "Q", 73: "Q#", 74: "W", 75: "W#", 76: "E", 77: "R", 78: "R#", 79: "T", 80: "T#", 81: "Y", 82: "Y#", 83: "U",
};

const SAMPLES = [
  { title: "Kiểm Tra 21 Phím (Thấp → Cao)", bpm: 140, fmt: "Phím Game", sheet: "Z X C V B N M A S D F G H J Q W E R T Y U" },
  { title: "Ánh Trăng Nói Hộ Lòng Tôi", bpm: 96, fmt: "Cổ Phổ (1-7)", sheet: "5. 1 3 5 1' - 7 6 5 - 3 4 5 6 5 - - - 5. 1 3 5 1' - 7 6 5 - 2 3 4 2 1 -" },
  { title: "Thanh Phong Ngâm", bpm: 108, fmt: "Cổ Phong", sheet: "(Z G) D S A G. - S D G H G - (X H) G D S A - G. A S D S - (C J) Q W E Q - H G D S A -" },
];

let currentSongMeta = null;
let playlist = [];

function showToast(msg) {
  const el = document.getElementById("toast");
  el.textContent = msg;
  el.classList.remove("hidden");
  clearTimeout(window._toastTimer);
  window._toastTimer = setTimeout(() => el.classList.add("hidden"), 2500);
}

function renderKeyboard() {
  const box = document.getElementById("liveKeyboard");
  box.innerHTML = "";
  for (const row of OCTAVE_ROWS) {
    const rowEl = document.createElement("div");
    rowEl.className = "octave-row";
    const lbl = document.createElement("div");
    lbl.className = "oct-label";
    lbl.textContent = row.label;
    rowEl.appendChild(lbl);

    for (let i = 0; i < 12; i++) {
      const m = row.startMidi + i;
      const cell = document.createElement("div");
      cell.className = `key-cell ${SHARP_PCS.has(m % 12) ? "sharp" : "natural"}`;
      cell.innerHTML = `<div class="key-dot"></div><div class="key-bind">${KEY_LABELS[m]}</div>`;
      rowEl.appendChild(cell);
    }
    box.appendChild(rowEl);
  }
}

function renderSamples() {
  const box = document.getElementById("sampleList");
  box.innerHTML = "";
  SAMPLES.forEach((s) => {
    const div = document.createElement("div");
    div.className = "sample-item";
    div.innerHTML = `<h4>${s.title}</h4><div class="meta-text">${s.fmt} • ${s.bpm} BPM</div>`;
    div.addEventListener("click", () => {
      document.getElementById("sheetTitleInput").value = s.title;
      document.getElementById("sheetBpm").value = s.bpm;
      document.getElementById("sheetTextarea").value = s.sheet;
      const alreadySaved = playlist.some((it) => it.title === s.title);
      const res = JSON.parse(AndroidBridge.loadSheetText(s.sheet, s.bpm, s.title, !alreadySaved));
      if (res.success) {
        onSongLoaded(res);
        switchTab("player");
        showToast(`Đã nạp & lưu: ${s.title}`);
      }
    });
    box.appendChild(div);
  });
}

function renderPlaylist() {
  const box = document.getElementById("playlistBox");
  if (!playlist.length) {
    box.innerHTML = `<div class="empty-state">Chưa có bài nào được lưu. Mở file MIDI hoặc nạp Sheet để tự động lưu.</div>`;
    return;
  }
  box.innerHTML = "";
  playlist.forEach((item, idx) => {
    const row = document.createElement("div");
    row.className = "playlist-item";
    const info = document.createElement("div");
    info.style.minWidth = "0";
    info.innerHTML = `<div><b>${idx + 1}. ${item.title}</b></div><div class="meta-text">${item.sourceType === "midi" ? "MIDI" : "Sheet"} • ${item.noteCount || 0} nốt</div>`;

    const rm = document.createElement("button");
    rm.className = "btn btn-danger-soft btn-xs";
    rm.textContent = "✕";
    rm.addEventListener("click", (e) => {
      e.stopPropagation();
      AndroidBridge.removeSavedSong(item.id);
    });

    row.appendChild(info);
    row.appendChild(rm);
    row.addEventListener("click", () => {
      const res = JSON.parse(AndroidBridge.playSavedSong(item.id));
      if (res.success) {
        onSongLoaded(res);
        showToast(`Đang chọn: ${item.title}`);
      } else {
        showToast(res.error || "Không mở được bài này");
      }
    });
    box.appendChild(row);
  });
}

window.onPlaylistLoaded = function (arr) {
  playlist = Array.isArray(arr) ? arr : [];
  renderPlaylist();
};

function switchTab(tabName) {
  document.querySelectorAll(".tab-btn").forEach((b) => {
    b.classList.toggle("active", b.dataset.tab === tabName);
  });
  document.querySelectorAll(".tab-panel").forEach((p) => {
    p.classList.toggle("active", p.id === `tab-${tabName}`);
  });
}

window.onSongLoaded = function (data) {
  currentSongMeta = data;
  document.getElementById("songTitle").textContent = data.title || "Bài nhạc";
  const tr = data.suggestedTranspose || 0;
  document.getElementById("songMeta").textContent = `${data.noteCount} nốt • ${Math.floor(data.durationSec)}s • Gợi ý Transpose: ${tr >= 0 ? "+" : ""}${tr}`;
  const trRange = document.getElementById("transposeRange");
  if (trRange) {
    trRange.value = String(tr);
    document.getElementById("transposeVal").textContent = tr >= 0 ? `+${tr}` : String(tr);
    AndroidBridge.setTranspose(tr);
  }
};

window.onStatusUpdate = function (st) {
  const headerBadge = document.getElementById("headerBadgeMobile");
  const accSide = document.getElementById("accBadgeSide");
  const ovSide = document.getElementById("ovBadgeSide");

  if (st.accOk && st.ovOk) {
    headerBadge.textContent = "✓ Sẵn sàng";
    headerBadge.className = "pill pill-ok mobile-only";
  } else {
    headerBadge.textContent = "Chưa đủ quyền";
    headerBadge.className = "pill pill-warn mobile-only";
  }

  accSide.textContent = st.accOk ? "✓ Trợ năng: Bật" : "⚠ Trợ năng: Tắt";
  accSide.className = st.accOk ? "pill pill-ok" : "pill pill-warn";
  ovSide.textContent = st.ovOk ? "✓ Nổi: Bật" : "⚠ Nổi: Tắt";
  ovSide.className = st.ovOk ? "pill pill-ok" : "pill pill-warn";

  document.getElementById("accStatusText").textContent = st.accOk ? "Đã bật dịch vụ tự chạm" : "Chưa bật dịch vụ tự chạm";
  document.getElementById("ovStatusText").textContent = st.ovOk ? "Đã cấp quyền cửa sổ nổi" : "Chưa cấp quyền cửa sổ nổi";
  document.getElementById("calibCoordsText").textContent = `Cao-Đô: (${st.tlX}, ${st.tlY}) • Thấp-Si: (${st.brX}, ${st.brY})`;
};

document.addEventListener("DOMContentLoaded", () => {
  renderKeyboard();
  renderSamples();

  document.querySelectorAll(".tab-btn").forEach((btn) => {
    btn.addEventListener("click", () => switchTab(btn.dataset.tab));
  });

  document.getElementById("btnOpenMidi").addEventListener("click", () => AndroidBridge.openMidiPicker());
  document.getElementById("btnEnableAcc").addEventListener("click", () => AndroidBridge.openAccessibilitySettings());
  document.getElementById("btnEnableOverlay").addEventListener("click", () => AndroidBridge.openOverlaySettings());

  const launchOverlay = () => AndroidBridge.launchFloatingOverlay();
  document.getElementById("btnLaunchOverlaySide").addEventListener("click", launchOverlay);
  document.getElementById("btnLaunchOverlayMobile").addEventListener("click", launchOverlay);

  document.getElementById("speedRange").addEventListener("input", (e) => {
    const v = parseFloat(e.target.value);
    document.getElementById("speedVal").textContent = `${v.toFixed(2)}x`;
    AndroidBridge.setSpeed(v);
  });

  document.getElementById("transposeRange").addEventListener("input", (e) => {
    const v = parseInt(e.target.value, 10);
    document.getElementById("transposeVal").textContent = v >= 0 ? `+${v}` : String(v);
    AndroidBridge.setTranspose(v);
  });

  document.getElementById("btnAutoTranspose").addEventListener("click", () => {
    const tr = currentSongMeta ? (currentSongMeta.suggestedTranspose || 0) : 0;
    document.getElementById("transposeRange").value = String(tr);
    document.getElementById("transposeVal").textContent = tr >= 0 ? `+${tr}` : String(tr);
    AndroidBridge.setTranspose(tr);
    showToast(`Đã chỉnh Transpose về ${tr >= 0 ? "+" : ""}${tr}`);
  });

  document.getElementById("chkMode36").addEventListener("change", (e) => AndroidBridge.setMode36(e.target.checked));
  document.getElementById("chkAutoFold").addEventListener("change", (e) => AndroidBridge.setAutoFold(e.target.checked));

  document.getElementById("btnLoadSheet").addEventListener("click", () => {
    const title = document.getElementById("sheetTitleInput").value || "Sheet Tự Nhập";
    const bpm = parseInt(document.getElementById("sheetBpm").value || "110", 10);
    const text = document.getElementById("sheetTextarea").value;
    const res = JSON.parse(AndroidBridge.loadSheetText(text, bpm, title, true));
    if (res.success) {
      res.sheet = text;
      res.bpm = bpm;
      onSongLoaded(res);
      switchTab("player");
      showToast(`Đã nạp & lưu ${res.noteCount} nốt!`);
    } else {
      showToast("Không tìm thấy nốt hợp lệ trong Sheet");
    }
  });

  document.getElementById("btnAddCurrentPlaylist").addEventListener("click", () => {
    if (!currentSongMeta || !currentSongMeta.sheet) {
      showToast("File MIDI đã được tự động lưu sẵn!");
      return;
    }
    AndroidBridge.loadSheetText(currentSongMeta.sheet, currentSongMeta.bpm || 110, currentSongMeta.title, true);
    showToast("Đã lưu vào danh sách phát");
  });

  document.getElementById("btnClearPlaylist").addEventListener("click", () => {
    AndroidBridge.clearSavedSongs();
    showToast("Đã xóa toàn bộ danh sách");
  });

  document.getElementById("btnCheckUpdateAndroid").addEventListener("click", () => {
    showToast("Đang kiểm tra bản mới...");
    AndroidBridge.checkForUpdates();
  });

  AndroidBridge.requestStatus();
});
