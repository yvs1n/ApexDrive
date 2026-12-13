(() => {
  "use strict";

  const root = document.documentElement;
  root.classList.add("js");

  const PRESETS = {
    "night-default": { polarity: "night", style: "default", accent: "style", wallpaper: "none", radius: "rounded", opacity: "solid", scale: "standard" },
    "day-crisp": { polarity: "day", style: "default", accent: "style", wallpaper: "none", radius: "rounded", opacity: "solid", scale: "standard" },
    "glass-dusk": { polarity: "night", style: "glass", accent: "teal", wallpaper: "dusk", radius: "round", opacity: "frosted", scale: "standard" },
    "oled-pitch": { polarity: "night", style: "oled", accent: "style", wallpaper: "none", radius: "rounded", opacity: "solid", scale: "standard" },
    "warm-amber": { polarity: "night", style: "warm", accent: "amber", wallpaper: "ember", radius: "rounded", opacity: "solid", scale: "standard" }
  };

  const STYLE_LABELS = {
    default: "Default",
    oled: "OLED",
    glass: "Glass",
    contrast: "Contrast",
    warm: "Warm"
  };

  const STYLE_NOTES = {
    default: "The standard ApexDrive look",
    oled: "True black background for night clarity",
    glass: "Frosted translucent panels over wallpaper",
    contrast: "Crisp rules and high-contrast ink",
    warm: "Easy-on-the-eyes amber cabin tone"
  };

  const ACCENT_NOTES = {
    style: "From the style",
    teal: "Electric automotive teal",
    amber: "Warm instrument amber",
    blue: "Cobalt navigation blue",
    green: "Signal green",
    red: "Crimson sport accent",
    violet: "Deep dusk violet",
    rose: "Coral rose",
    platinum: "Monochrome slate"
  };

  const TRACKS = [
    { title: "Midnight Cruise", artist: "Spotify on iPhone", color: "#1db954" },
    { title: "Al Qudra Loop", artist: "Phone MediaSession", color: "#45c4d8" },
    { title: "Coastal Highway 04", artist: "Offline Lossless USB", color: "#e5a93c" }
  ];

  const RADIO_STATIONS = ["87.5", "92.0", "93.9", "104.4", "105.2"];

  const APPS = [
    { name: "OsmAnd", tab: "maps", color: "#f59e0b" },
    { name: "Radio", tab: "audio", color: "#06b6d4" },
    { name: "Zlink 5.3", tab: "phone", color: "#3b82f6" },
    { name: "Music", tab: "audio", color: "#10b981" },
    { name: "Settings", tab: "settings", color: "#64748b" },
    { name: "Files", toast: "Opened USB File Manager (/mnt/usb_storage0)", color: "#3b82f6" },
    { name: "Equalizer", toast: "Opened OEM Allwinner DSP Equalizer", color: "#8b5cf6" },
    { name: "DVR", toast: "USB Dashcam stream active", color: "#ef4444" },
    { name: "TPMS", toast: "Tire pressures normal (35 PSI all around)", color: "#22c55e" },
    { name: "Gallery", toast: "Opened screenshots viewer", color: "#ec4899" }
  ];

  const DEVICES = [
    { id: "iphone", name: "iPhone", role: "Calls and audio · CarPlay in Zlink 5.3" },
    { id: "pixel", name: "Pixel 8 Pro", role: "Audio and calls" }
  ];

  const CHECK_SVG = `<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="3" aria-hidden="true"><polyline points="20 6 9 17 4 12"/></svg>`;

  const state = {
    look: { ...PRESETS["night-default"] },
    activePreset: "night-default",
    tab: "home",
    setup: "look",
    speedKmh: 0,
    tripKm: 0.0,
    avgKmh: 0,
    tempBaseC: 29,
    tempOffsetC: 0,
    speedUnit: "kmh",
    tempUnit: "c",
    clock24: false,
    autoSolar: true,
    onlineWeather: false,
    autoCarplay: false,
    source: "phone",
    playing: false,
    trackIdx: 0,
    radioPlaying: false,
    radioIdx: 0,
    btState: "ready",
    activeDevice: "iphone",
    appSearch: "",
    toastTimer: null,
    btTimer: null
  };

  const $ = (id) => document.getElementById(id);

  function showToast(msg, kind = "ok") {
    const el = $("hu-notifier");
    const txt = $("hu-notifier-text");
    if (!el || !txt) return;
    el.hidden = false;
    el.dataset.kind = kind;
    txt.textContent = msg;
    el.classList.add("is-visible");
    if (state.toastTimer) clearTimeout(state.toastTimer);
    state.toastTimer = setTimeout(() => {
      el.classList.remove("is-visible");
      setTimeout(() => {
        if (!el.classList.contains("is-visible")) el.hidden = true;
      }, 240);
    }, 3000);
  }

  function applyLook() {
    const l = state.look;
    root.dataset.polarity = l.polarity;
    root.dataset.style = l.style;
    root.dataset.accent = l.accent;
    root.dataset.wallpaper = l.wallpaper;
    root.dataset.radius = l.radius;
    root.dataset.opacity = l.opacity;
    root.dataset.scale = l.scale;

    const navSwitch = $("nav-night-switch");
    if (navSwitch) navSwitch.setAttribute("aria-checked", String(l.polarity === "night"));

    document.querySelectorAll("[data-preset]").forEach((btn) => {
      const on = btn.dataset.preset === state.activePreset;
      btn.classList.toggle("is-active", on);
      btn.setAttribute("aria-pressed", String(on));
    });

    const mark = (attr, val) => {
      document.querySelectorAll(`[${attr}]`).forEach((btn) => {
        const on = btn.getAttribute(attr) === val;
        btn.classList.toggle("is-active", on);
        if (btn.classList.contains("accent-dot-btn")) {
          btn.innerHTML = on ? CHECK_SVG : "";
          btn.style.color = l.accent === "platinum" && l.polarity === "night" ? "#0b0e12" : "#ffffff";
        }
      });
    };

    mark("data-ctrl-style", l.style);
    mark("data-ctrl-accent", l.accent);
    mark("data-ctrl-wallpaper", l.wallpaper);
    mark("data-ctrl-radius", l.radius);
    mark("data-ctrl-opacity", l.opacity);

    if ($("look-style-note")) $("look-style-note").textContent = STYLE_NOTES[l.style] || "";
    if ($("look-accent-note")) $("look-accent-note").textContent = ACCENT_NOTES[l.accent] || "";

    syncBrowserChrome();
    if (state.tab === "settings") renderSettingsPanel();
  }

  function syncBrowserChrome() {
    const cs = getComputedStyle(root);
    const bg = (cs.getPropertyValue("--color-canvas") || "#0b0e12").trim();
    const accent = (cs.getPropertyValue("--color-accent") || "#45c4d8").trim();
    const stroke = state.look.polarity === "day" ? "#0e1116" : "#ffffff";

    const meta = $("meta-theme-color");
    if (meta) meta.content = bg;

    const fav = $("dynamic-favicon");
    if (fav) {
      const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108"><rect x="2" y="2" width="104" height="104" rx="26" fill="${bg}"/><rect x="2.5" y="2.5" width="103" height="103" rx="25.5" fill="none" stroke="${stroke}" stroke-opacity="0.16" stroke-width="2"/><path d="M33,76 L54,30 L75,76 L60.5,76 L54,60 L47.5,76 Z" fill="${accent}"/></svg>`;
      fav.href = `data:image/svg+xml,${encodeURIComponent(svg)}`;
    }
  }

  function renderClock() {
    const el = $("hu-clock");
    if (!el) return;
    const now = new Date();
    const m = String(now.getMinutes()).padStart(2, "0");
    if (state.clock24) {
      el.textContent = `${String(now.getHours()).padStart(2, "0")}:${m}`;
    } else {
      const ampm = now.getHours() >= 12 ? "PM" : "AM";
      const h = now.getHours() % 12 || 12;
      el.textContent = `${h}:${m} ${ampm}`;
    }
  }

  function renderTelemetry() {
    const spd = state.speedUnit === "mph" ? Math.round(state.speedKmh * 0.621371) : state.speedKmh;
    const unit = state.speedUnit === "mph" ? "mph" : "km/h";
    if ($("hu-speed-num")) $("hu-speed-num").textContent = String(spd);
    if ($("hu-speed-unit")) $("hu-speed-unit").textContent = unit;
    if ($("sim-speed-readout")) $("sim-speed-readout").textContent = `${spd} ${unit}`;

    const dist = state.speedKmh > 0 ? Math.max(1.2, state.speedKmh * 0.18).toFixed(1) : "0.0";
    const avgTxt = state.speedKmh > 0 ? `Avg ${Math.round(spd * 0.78)} ${unit}` : "Avg -";
    if ($("hu-trip-dist")) $("hu-trip-dist").textContent = `Trip ${dist} ${state.speedUnit === "mph" ? "mi" : "km"}`;
    if ($("hu-trip-avg")) $("hu-trip-avg").textContent = avgTxt;
    if ($("hu-heading-val")) $("hu-heading-val").textContent = state.speedKmh > 0 ? "NE 42°" : "N 0°";
    if ($("hu-maps-trip")) $("hu-maps-trip").textContent = `Trip ${dist} ${state.speedUnit === "mph" ? "mi" : "km"}   ${state.speedKmh > 0 ? 12 : 0} min`;

    const cal = state.tempBaseC + state.tempOffsetC;
    const tempVal = state.tempUnit === "f" ? Math.round((cal * 9) / 5 + 32) : cal;
    const tSym = state.tempUnit === "f" ? "F" : "C";
    if ($("hu-temp-readout")) $("hu-temp-readout").textContent = `${tempVal}°${tSym} - Car sensor`;
    if ($("sim-temp-readout")) $("sim-temp-readout").textContent = `${tempVal}°${tSym}`;
  }

  function renderMedia() {
    const hasTrack = state.playing || state.source !== "phone";
    const track = TRACKS[state.trackIdx];
    const playGlyph = state.playing
      ? `<svg width="16" height="16" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M6 19h4V5H6v14zm8-14v14h4V5h-4z"/></svg>`
      : `<svg class="play-icon-shift" width="16" height="16" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M8 5v14l11-7z"/></svg>`;

    const homeTitle = state.source === "radio"
      ? `FM ${RADIO_STATIONS[state.radioIdx]} MHz`
      : hasTrack
        ? track.title
        : "Nothing playing";
    const homeSub = state.source === "radio"
      ? (state.radioPlaying ? "Radio active" : "Radio in standby")
      : hasTrack
        ? track.artist
        : "Play something on your phone";

    if ($("hu-home-track")) $("hu-home-track").textContent = homeTitle;
    if ($("hu-home-artist")) $("hu-home-artist").textContent = homeSub;
    if ($("hu-home-play")) $("hu-home-play").innerHTML = playGlyph;

    if ($("hu-audio-track")) $("hu-audio-track").textContent = hasTrack ? track.title : "Nothing playing";
    if ($("hu-audio-artist")) $("hu-audio-artist").textContent = hasTrack ? track.artist : "Choose a source below";
    if ($("hu-audio-play")) $("hu-audio-play").innerHTML = playGlyph;

    const artMarkup = hasTrack
      ? `<svg viewBox="0 0 64 64" width="100%" height="100%"><rect width="64" height="64" fill="var(--color-surface-3)"/><circle cx="36" cy="28" r="18" fill="${track.color}" opacity="0.88"/><circle cx="22" cy="42" r="12" fill="var(--color-accent)" opacity="0.55"/></svg>`
      : `<svg width="42" height="42" viewBox="0 0 24 24" fill="var(--color-ink-3)"><path d="M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z"/></svg>`;

    if ($("hu-home-art")) $("hu-home-art").innerHTML = artMarkup;
    if ($("hu-audio-art")) $("hu-audio-art").innerHTML = artMarkup;

    if ($("hu-radio-freq")) $("hu-radio-freq").textContent = RADIO_STATIONS[state.radioIdx];
    if ($("hu-radio-state")) $("hu-radio-state").textContent = state.radioPlaying ? "Playing" : "Standby";
    if ($("hu-radio-play-btn")) {
      $("hu-radio-play-btn").textContent = state.radioPlaying ? "Pause radio" : "Play radio";
      $("hu-radio-play-btn").classList.toggle("hu-pill-btn--accent", state.radioPlaying);
    }

    document.querySelectorAll("#hu-audio-sources .seg-item").forEach((b) => {
      b.classList.toggle("is-active", b.dataset.source === state.source);
    });
  }

  function renderPhone() {
    const dev = DEVICES.find((d) => d.id === state.activeDevice) || DEVICES[0];
    const tone = state.btState === "ready" ? "ok" : state.btState === "connecting" ? "caution" : "alert";
    const statusText =
      state.btState === "ready" ? "Connected" : state.btState === "connecting" ? "Connecting…" : "Connection failed";

    if ($("hu-status-phone-dot")) $("hu-status-phone-dot").dataset.tone = tone;
    if ($("hu-status-phone-name")) $("hu-status-phone-name").textContent = dev.name;
    if ($("hu-home-phone-dot")) $("hu-home-phone-dot").dataset.tone = tone;
    if ($("hu-home-phone-name")) $("hu-home-phone-name").textContent = dev.name;
    if ($("hu-home-phone-state")) $("hu-home-phone-state").textContent = statusText;

    if ($("hu-phone-headline")) {
      $("hu-phone-headline").textContent =
        state.btState === "ready"
          ? `${dev.name} is connected`
          : state.btState === "connecting"
            ? `Connecting to ${dev.name}…`
            : `${dev.name} failed to link`;
    }
    if ($("hu-phone-main-dot")) $("hu-phone-main-dot").dataset.tone = tone;
    if ($("hu-phone-sub")) {
      $("hu-phone-sub").textContent =
        state.btState === "ready" ? "Calls and audio" : state.btState === "connecting" ? "Sending active Bluetooth request" : "CarPlay auto-launch blocked";
    }

    const list = $("hu-device-list");
    if (list) {
      list.innerHTML = DEVICES.map((d) => `
        <button type="button" class="hu-row-well" data-connect-dev="${d.id}">
          <div class="hu-row-well-left">
            <div style="text-align:left;">
              <p class="hu-row-well-title">${d.name}</p>
              <p class="hu-row-well-sub">${d.role}</p>
            </div>
          </div>
          <span class="hu-dot" data-tone="${d.id === state.activeDevice ? tone : "idle"}"></span>
        </button>
      `).join("");
    }
  }

  function renderApps() {
    const grid = $("hu-apps-grid");
    if (!grid) return;
    const q = state.appSearch.trim().toLowerCase();
    grid.innerHTML = APPS.filter((a) => a.name.toLowerCase().includes(q))
      .map((a) => `
        <button type="button" class="hu-app-tile" data-app="${a.name}">
          <span style="width:42px;height:42px;border-radius:12px;background:${a.color};display:grid;place-items:center;color:#fff;font-weight:700;font-size:1.1em;">
            ${a.name[0]}
          </span>
          <span>${a.name}</span>
        </button>
      `).join("");
  }

  function renderSettingsPanel() {
    const body = $("hu-setup-body");
    if (!body) return;

    document.querySelectorAll("[data-setup]").forEach((b) => {
      b.classList.toggle("is-active", b.dataset.setup === state.setup);
    });

    if (state.setup === "look") {
      body.innerHTML = `
        <p class="hu-media-title">Look</p>
        <div class="hu-row-well" style="display:grid;grid-template-columns:1fr 1fr;gap:10px;">
          <div style="background:var(--ad-card-fill);padding:12px;border-radius:16px;border:1px solid var(--color-edge);">
            <p class="hu-row-well-sub">Speed</p>
            <strong style="font-size:1.4em;">48</strong>
          </div>
          <div style="background:var(--ad-card-fill);padding:12px;border-radius:16px;border:1px solid var(--color-edge);display:flex;flex-direction:column;justify-content:space-between;">
            <p class="hu-row-well-sub">Phone</p>
            <span style="background:var(--color-accent);color:var(--color-accent-ink);padding:4px 10px;border-radius:999px;font-size:0.78em;font-weight:600;text-align:center;">Open CarPlay</span>
          </div>
        </div>
        <div class="hu-row-well" style="flex-direction:column;align-items:stretch;gap:8px;">
          <div style="display:flex;justify-content:space-between;"><strong class="hu-row-well-title">Style</strong><span class="hu-row-well-sub">${STYLE_NOTES[state.look.style]}</span></div>
          <div class="ad-seg-track">
            ${["default", "oled", "glass", "contrast", "warm"].map((s) => `<button type="button" class="seg-item ${state.look.style === s ? "is-active" : ""}" data-sim-style="${s}">${STYLE_LABELS[s]}</button>`).join("")}
          </div>
        </div>
        <div class="hu-row-well" style="flex-direction:column;align-items:stretch;gap:8px;">
          <div style="display:flex;justify-content:space-between;"><strong class="hu-row-well-title">Accent</strong><span class="hu-row-well-sub">${ACCENT_NOTES[state.look.accent]}</span></div>
          <div class="accent-circle-row">
            ${["style", "teal", "amber", "blue", "green", "red", "violet", "rose", "platinum"].map((a) => `<button type="button" class="accent-dot-btn ${state.look.accent === a ? "is-active" : ""}" data-dot="${a}" data-sim-accent="${a}" aria-label="${a}">${state.look.accent === a ? CHECK_SVG : ""}</button>`).join("")}
          </div>
        </div>
      `;
    } else if (state.setup === "display") {
      body.innerHTML = `
        <p class="hu-media-title">Display</p>
        <div class="hu-row-well">
          <div><p class="hu-row-well-title">Automatic Day and Night</p><p class="hu-row-well-sub">Night 5:46 PM, Day 6:20 AM</p></div>
          <button type="button" class="ad-switch" id="sim-auto-solar" role="switch" aria-checked="${state.autoSolar}" aria-label="Automatic Day and Night"></button>
        </div>
        <div class="hu-row-well">
          <div><p class="hu-row-well-title">Night theme</p><p class="hu-row-well-sub">Dark surfaces for driving at night</p></div>
          <button type="button" class="ad-switch" id="sim-night-switch" role="switch" aria-checked="${state.look.polarity === "night"}" aria-label="Night theme"></button>
        </div>
        <div class="hu-row-well">
          <div><p class="hu-row-well-title">Units</p><p class="hu-row-well-sub">Speed and exterior temperature</p></div>
          <div class="ad-seg-track">
            <button type="button" class="seg-item ${state.speedUnit === "kmh" ? "is-active" : ""}" data-sim-speed="kmh">km/h</button>
            <button type="button" class="seg-item ${state.speedUnit === "mph" ? "is-active" : ""}" data-sim-speed="mph">mph</button>
            <button type="button" class="seg-item ${state.tempUnit === "c" ? "is-active" : ""}" data-sim-temp="c">°C</button>
            <button type="button" class="seg-item ${state.tempUnit === "f" ? "is-active" : ""}" data-sim-temp="f">°F</button>
          </div>
        </div>
        <div class="hu-row-well">
          <div><p class="hu-row-well-title">24-hour clock</p><p class="hu-row-well-sub">Shows 17:30 instead of 5:30 PM</p></div>
          <button type="button" class="ad-switch" id="sim-24h-switch" role="switch" aria-checked="${state.clock24}" aria-label="24-hour clock"></button>
        </div>
      `;
    } else if (state.setup === "about") {
      body.innerHTML = `
        <p class="hu-media-title">About</p>
        <div class="hu-row-well"><div><p class="hu-row-well-title">Version</p><p class="hu-row-well-sub">1.0.0 - release build (ARMv7-a)</p></div></div>
        <div class="hu-row-well"><div><p class="hu-row-well-title">Hardware</p><p class="hu-row-well-sub">Allwinner T3L - 1024×600 - Simple Soft XP CAN</p></div></div>
        <div class="hu-row-well"><div><p class="hu-row-well-title">Licence</p><p class="hu-row-well-sub">MIT - Fonts: Atkinson Hyperlegible Next (SIL OFL)</p></div></div>
      `;
    } else {
      const titles = { phone: "Phone & CarPlay", navigation: "Navigation", audio: "Audio" };
      const notes = {
        phone: "Auto-launch CarPlay only activates after Bluetooth handshake confirms ready.",
        navigation: "OsmAnd offline UAE/Gulf maps primary; online weather disabled until toggled.",
        audio: "Notification Access reads Spotify/Apple Music metadata and artwork safely."
      };
      body.innerHTML = `
        <p class="hu-media-title">${titles[state.setup] || "Setup"}</p>
        <div class="hu-row-well"><div><p class="hu-row-well-title">${titles[state.setup]} Status</p><p class="hu-row-well-sub">${notes[state.setup]}</p></div></div>
      `;
    }
  }

  function connectBt(devId, fail = false) {
    if (state.btTimer) clearTimeout(state.btTimer);
    state.activeDevice = devId;
    state.btState = "connecting";
    renderPhone();
    showToast(`Sending Bluetooth connect request to ${devId}…`, "caution");
    state.btTimer = setTimeout(() => {
      state.btState = fail ? "failed" : "ready";
      renderPhone();
      showToast(fail ? "Bluetooth failed — CarPlay aborted" : "Bluetooth active — CarPlay ready", fail ? "alert" : "ok");
    }, 900);
  }

  function switchTab(tab) {
    state.tab = tab;
    document.querySelectorAll(".hu-rail-btn").forEach((b) => {
      const on = b.dataset.tab === tab;
      b.classList.toggle("is-active", on);
      b.setAttribute("aria-current", on ? "page" : "false");
    });
    document.querySelectorAll(".hu-panel").forEach((p) => {
      p.classList.toggle("is-active", p.dataset.panel === tab);
    });
    if (tab === "settings") renderSettingsPanel();
  }

  function bind() {
    $("nav-night-switch")?.addEventListener("click", () => {
      state.look.polarity = state.look.polarity === "night" ? "day" : "night";
      state.activePreset = "";
      applyLook();
    });

    document.querySelectorAll("[data-preset]").forEach((b) => {
      b.addEventListener("click", () => {
        const p = PRESETS[b.dataset.preset];
        if (!p) return;
        state.look = { ...p };
        state.activePreset = b.dataset.preset;
        applyLook();
      });
    });

    const bindAttr = (attr, key) => {
      document.querySelectorAll(`[${attr}]`).forEach((b) => {
        b.addEventListener("click", () => {
          state.look[key] = b.getAttribute(attr);
          state.activePreset = "";
          if (key === "style" && state.look.style === "glass") {
            if (state.look.opacity === "solid") state.look.opacity = "frosted";
            if (state.look.wallpaper === "none") state.look.wallpaper = "dusk";
          }
          applyLook();
        });
      });
    };

    bindAttr("data-ctrl-style", "style");
    bindAttr("data-ctrl-accent", "accent");
    bindAttr("data-ctrl-wallpaper", "wallpaper");
    bindAttr("data-ctrl-radius", "radius");
    bindAttr("data-ctrl-opacity", "opacity");

    document.querySelectorAll(".hu-rail-btn").forEach((b) =>
      b.addEventListener("click", () => switchTab(b.dataset.tab))
    );
    document.querySelectorAll("[data-jump]").forEach((b) =>
      b.addEventListener("click", () => switchTab(b.dataset.jump))
    );
    $("hu-status-phone-btn")?.addEventListener("click", () => switchTab("phone"));

    document.querySelectorAll("[data-setup]").forEach((b) => {
      b.addEventListener("click", () => {
        state.setup = b.dataset.setup;
        renderSettingsPanel();
      });
    });

    // Dynamic Settings panel delegation
    $("hu-setup-body")?.addEventListener("click", (e) => {
      const s = e.target.closest("[data-sim-style]");
      if (s) {
        state.look.style = s.dataset.simStyle;
        state.activePreset = "";
        if (state.look.style === "glass" && state.look.wallpaper === "none") {
          state.look.wallpaper = "dusk";
          state.look.opacity = "frosted";
        }
        applyLook();
        return;
      }
      const a = e.target.closest("[data-sim-accent]");
      if (a) {
        state.look.accent = a.dataset.simAccent;
        state.activePreset = "";
        applyLook();
        return;
      }
      if (e.target.closest("#sim-night-switch")) {
        state.look.polarity = state.look.polarity === "night" ? "day" : "night";
        applyLook();
        return;
      }
      if (e.target.closest("#sim-auto-solar")) {
        state.autoSolar = !state.autoSolar;
        renderSettingsPanel();
        return;
      }
      if (e.target.closest("#sim-24h-switch")) {
        state.clock24 = !state.clock24;
        renderClock();
        renderSettingsPanel();
        return;
      }
      const spd = e.target.closest("[data-sim-speed]");
      if (spd) {
        state.speedUnit = spd.dataset.simSpeed;
        renderTelemetry();
        renderSettingsPanel();
        return;
      }
      const tmp = e.target.closest("[data-sim-temp]");
      if (tmp) {
        state.tempUnit = tmp.dataset.simTemp;
        renderTelemetry();
        renderSettingsPanel();
      }
    });

    // Media & Radio
    const togglePlay = () => {
      state.playing = !state.playing;
      renderMedia();
    };
    const stepTrack = (d) => {
      state.playing = true;
      state.trackIdx = (state.trackIdx + d + TRACKS.length) % TRACKS.length;
      renderMedia();
    };
    $("hu-home-play")?.addEventListener("click", togglePlay);
    $("hu-audio-play")?.addEventListener("click", togglePlay);
    $("hu-home-prev")?.addEventListener("click", () => stepTrack(-1));
    $("hu-home-next")?.addEventListener("click", () => stepTrack(1));
    $("hu-audio-prev")?.addEventListener("click", () => stepTrack(-1));
    $("hu-audio-next")?.addEventListener("click", () => stepTrack(1));

    $("hu-audio-sources")?.addEventListener("click", (e) => {
      const btn = e.target.closest("[data-source]");
      if (!btn) return;
      state.source = btn.dataset.source;
      renderMedia();
    });

    $("hu-radio-play-btn")?.addEventListener("click", () => {
      state.radioPlaying = !state.radioPlaying;
      renderMedia();
      showToast(state.radioPlaying ? `Radio playing ${RADIO_STATIONS[state.radioIdx]} MHz` : "Radio paused", "ok");
    });
    $("hu-radio-up")?.addEventListener("click", () => {
      state.radioIdx = (state.radioIdx + 1) % RADIO_STATIONS.length;
      if (!state.radioPlaying) state.radioPlaying = true;
      renderMedia();
    });
    $("hu-radio-down")?.addEventListener("click", () => {
      state.radioIdx = (state.radioIdx - 1 + RADIO_STATIONS.length) % RADIO_STATIONS.length;
      if (!state.radioPlaying) state.radioPlaying = true;
      renderMedia();
    });
    $("hu-open-radio-app-btn")?.addEventListener("click", () => showToast("Opened FM Radio app", "ok"));

    // Phone & CarPlay
    const openCarplay = () => {
      if (state.btState !== "ready") {
        showToast("CarPlay blocked: connect Bluetooth first", "alert");
      } else {
        showToast("Opening Zlink 5.3 CarPlay session…", "ok");
      }
    };
    $("hu-home-carplay-btn")?.addEventListener("click", openCarplay);
    $("hu-phone-carplay-btn")?.addEventListener("click", openCarplay);
    $("hu-auto-carplay-switch")?.addEventListener("click", () => {
      state.autoCarplay = !state.autoCarplay;
      $("hu-auto-carplay-switch").setAttribute("aria-checked", String(state.autoCarplay));
    });
    $("hu-phone-test-fail-btn")?.addEventListener("click", () => connectBt(state.activeDevice, true));
    $("hu-device-list")?.addEventListener("click", (e) => {
      const row = e.target.closest("[data-connect-dev]");
      if (row) connectBt(row.dataset.connectDev, false);
    });
    $("hu-bt-help-btn")?.addEventListener("click", () => showToast("Pair phone in Android Settings before Zlink launch", "caution"));

    // Maps POI
    document.querySelectorAll("[data-poi]").forEach((b) =>
      b.addEventListener("click", () => showToast(b.dataset.poi, "ok"))
    );
    $("hu-open-map-btn")?.addEventListener("click", () => showToast("Launching OsmAnd Offline Maps…", "ok"));
    $("hu-sync-gps-btn")?.addEventListener("click", () => showToast("GPS synced: 25.2048° N, 55.2708° E", "ok"));

    // Apps
    $("hu-app-search")?.addEventListener("input", (e) => {
      state.appSearch = e.target.value;
      renderApps();
    });
    $("hu-apps-grid")?.addEventListener("click", (e) => {
      const tile = e.target.closest("[data-app]");
      if (!tile) return;
      const app = APPS.find((a) => a.name === tile.dataset.app);
      if (!app) return;
      if (app.tab) switchTab(app.tab);
      else showToast(app.toast, "ok");
    });

    // External Telemetry Controls
    $("sim-speed-slider")?.addEventListener("input", (e) => {
      state.speedKmh = Number(e.target.value);
      renderTelemetry();
    });
    $("sim-temp-slider")?.addEventListener("input", (e) => {
      state.tempOffsetC = Number(e.target.value);
      renderTelemetry();
    });
    $("sim-demo-track-btn")?.addEventListener("click", () => {
      state.source = "phone";
      state.playing = true;
      state.trackIdx = (state.trackIdx + 1) % TRACKS.length;
      renderMedia();
      showToast(`Playing "${TRACKS[state.trackIdx].title}"`, "ok");
    });

    // Real Screenshot Captures Switcher
    document.querySelectorAll("[data-shot]").forEach((btn) => {
      btn.addEventListener("click", () => {
        document.querySelectorAll("[data-shot]").forEach((b) => b.classList.remove("is-active"));
        btn.classList.add("is-active");
        if ($("real-screen-img")) {
          $("real-screen-img").src = btn.dataset.shot;
          $("real-screen-img").alt = btn.textContent;
        }
        if ($("real-screen-caption")) $("real-screen-caption").textContent = btn.dataset.caption;
      });
    });
  }

  applyLook();
  renderClock();
  renderTelemetry();
  renderMedia();
  renderPhone();
  renderApps();
  bind();
  setInterval(renderClock, 15000);
})();
