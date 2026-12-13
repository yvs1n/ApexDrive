(() => {
  "use strict";

  const root = document.documentElement;
  root.classList.add("js");

  const PRESETS = {
    "night-default": {
      polarity: "night",
      style: "default",
      accent: "style",
      wallpaper: "none",
      radius: "rounded",
      opacity: "solid",
      scale: "standard"
    },
    "day-crisp": {
      polarity: "day",
      style: "default",
      accent: "style",
      wallpaper: "none",
      radius: "rounded",
      opacity: "solid",
      scale: "standard"
    },
    "glass-dusk": {
      polarity: "night",
      style: "glass",
      accent: "teal",
      wallpaper: "dusk",
      radius: "round",
      opacity: "frosted",
      scale: "standard"
    },
    "oled-pitch": {
      polarity: "night",
      style: "oled",
      accent: "style",
      wallpaper: "graphite",
      radius: "crisp",
      opacity: "solid",
      scale: "standard"
    },
    "warm-amber": {
      polarity: "night",
      style: "warm",
      accent: "amber",
      wallpaper: "ember",
      radius: "rounded",
      opacity: "solid",
      scale: "standard"
    }
  };

  const TRACKS = [
    {
      title: "Night Drive (Synthesized Session)",
      artist: "ApexDrive Test Stream",
      palette: ["var(--color-accent)", "var(--color-surface-3)"]
    },
    {
      title: "Al Qudra Loop After Dusk",
      artist: "Offline Lossless Player",
      palette: ["var(--color-ok)", "var(--color-surface-3)"]
    },
    {
      title: "Coastal Highway 04",
      artist: "Phone MediaSession Bridge",
      palette: ["var(--color-caution)", "var(--color-surface-3)"]
    }
  ];

  const APPS = [
    { name: "OsmAnd", action: "maps", hidden: false },
    { name: "FM Radio", action: "audio", hidden: false },
    { name: "ZLINK CarPlay", action: "phone", hidden: false },
    { name: "Phone Media", action: "audio", hidden: false },
    { name: "Equalizer", action: "toast", note: "Launched OEM DSP Equalizer", hidden: false },
    { name: "Look Setup", action: "settings", hidden: false },
    { name: "AUX Video", action: "toast", note: "No composite CVBS signal on CAM-IN", hidden: false },
    { name: "Dashcam DVR", action: "toast", note: "USB UVC recorder idle", hidden: false },
    { name: "TPMS Monitor", action: "toast", note: "All four tires nominal (35 PSI)", hidden: false },
    { name: "File Manager", action: "toast", note: "USB storage /mnt/usb_storage0 ready", hidden: false }
  ];

  const DEVICES = [
    { id: "iphone", name: "Yassin's iPhone", role: "CarPlay + HFP + A2DP" },
    { id: "pixel", name: "Pixel 8 Pro", role: "A2DP Audio Sink" },
    { id: "passenger", name: "Passenger BT", role: "Audio Only" }
  ];

  const state = {
    look: { ...PRESETS["night-default"] },
    activePreset: "night-default",
    activeTab: "home",
    setupTab: "look",
    speedKmh: 84,
    tripKm: 18.4,
    avgKmh: 68,
    peakKmh: 112,
    tempBaseC: 29,
    tempOffsetC: 0,
    speedUnit: "kmh",
    tempUnit: "c",
    clockFormat: "24h",
    onlineWeather: true,
    tiles: { speed: true, weather: true, media: true, shortcuts: true },
    sourceMode: "phone",
    phonePlaying: true,
    radioPlaying: false,
    radioFreq: "104.4",
    radioName: "Virgin FM",
    trackIdx: 0,
    notifAccess: true,
    btState: "idle",
    selectedDeviceId: "iphone",
    btTimer: null,
    toastTimer: null,
    appQuery: ""
  };

  function $(id) {
    return document.getElementById(id);
  }

  function showToast(message, kind = "info") {
    const box = $("hu-notifier");
    const text = $("hu-notifier-text");
    if (!box || !text) return;
    box.hidden = false;
    box.dataset.kind = kind;
    text.textContent = message;
    box.classList.add("is-visible");
    if (state.toastTimer) clearTimeout(state.toastTimer);
    state.toastTimer = setTimeout(() => {
      box.classList.remove("is-visible");
      setTimeout(() => {
        if (!box.classList.contains("is-visible")) box.hidden = true;
      }, 250);
    }, 3200);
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

    // Header polarity button
    const navPolBtn = $("nav-polarity-btn");
    if (navPolBtn) {
      navPolBtn.setAttribute("aria-pressed", String(l.polarity === "night"));
    }

    // Preset pills
    document.querySelectorAll("[data-preset]").forEach((btn) => {
      const active = btn.dataset.preset === state.activePreset;
      btn.classList.toggle("is-active", active);
      btn.setAttribute("aria-pressed", String(active));
    });

    // External Look Studio & Internal Settings active markers
    const syncGroup = (attr, val) => {
      document.querySelectorAll(`[${attr}]`).forEach((btn) => {
        btn.classList.toggle("is-active", btn.getAttribute(attr) === val);
      });
    };

    syncGroup("data-ctrl-style", l.style);
    syncGroup("data-sim-style", l.style);
    syncGroup("data-ctrl-accent", l.accent);
    syncGroup("data-ctrl-wallpaper", l.wallpaper);
    syncGroup("data-ctrl-radius", l.radius);
    syncGroup("data-ctrl-opacity", l.opacity);
    syncGroup("data-sim-opacity", l.opacity);
    syncGroup("data-ctrl-scale", l.scale);
    syncGroup("data-sim-polarity", l.polarity);

    renderSolarLabel();
  }

  function formatSpeed(kmh) {
    return state.speedUnit === "mph" ? Math.round(kmh * 0.621371) : Math.round(kmh);
  }

  function formatTemp(c) {
    const calibrated = c + state.tempOffsetC;
    return state.tempUnit === "f"
      ? Math.round((calibrated * 9) / 5 + 32)
      : Math.round(calibrated);
  }

  function renderClock() {
    const el = $("hu-clock");
    if (!el) return;
    const now = new Date();
    let h = now.getHours();
    const m = String(now.getMinutes()).padStart(2, "0");
    if (state.clockFormat === "12h") {
      const suffix = h >= 12 ? " PM" : " AM";
      h = h % 12 || 12;
      el.textContent = `${h}:${m}${suffix}`;
    } else {
      el.textContent = `${String(h).padStart(2, "0")}:${m}`;
    }
  }

  function renderSolarLabel() {
    const badge = $("hu-solar-badge");
    if (!badge) return;
    badge.textContent =
      state.look.polarity === "day" ? "Solar Day (Sunrise 06:44)" : "Solar Night (Sunset 17:38)";
  }

  function renderTelemetry() {
    const spd = formatSpeed(state.speedKmh);
    const avg = formatSpeed(state.avgKmh);
    const peak = formatSpeed(state.peakKmh);
    const unit = state.speedUnit === "mph" ? "mph" : "km/h";
    const dist =
      state.speedUnit === "mph"
        ? `${(state.tripKm * 0.621371).toFixed(1)} mi`
        : `${state.tripKm.toFixed(1)} km`;

    if ($("hu-speed-value")) $("hu-speed-value").textContent = String(spd);
    if ($("hu-speed-unit")) $("hu-speed-unit").textContent = unit;
    if ($("hu-trip-dist")) $("hu-trip-dist").textContent = `Trip ${dist}`;
    if ($("hu-trip-avg")) $("hu-trip-avg").textContent = `Avg ${avg} ${unit}`;
    if ($("hu-trip-peak")) $("hu-trip-peak").textContent = `Peak ${peak}`;
    if ($("drive-speed-val")) $("drive-speed-val").textContent = `${spd} ${unit}`;

    const tVal = formatTemp(state.tempBaseC);
    const tUnit = state.tempUnit === "f" ? "F" : "C";
    if ($("hu-temp-pill")) $("hu-temp-pill").textContent = `${tVal}°${tUnit} Exterior`;
    if ($("hu-weather-temp")) $("hu-weather-temp").textContent = `${tVal}°`;
    if ($("hu-weather-unit")) $("hu-weather-unit").textContent = tUnit;
    if ($("ambient-offset-val")) {
      const sign = state.tempOffsetC > 0 ? "+" : "";
      $("ambient-offset-val").textContent = `${sign}${state.tempOffsetC}°C`;
    }

    const wStatus = $("hu-weather-status");
    if (wStatus) {
      wStatus.textContent = state.onlineWeather
        ? "Clear coastal sky (Dubai)"
        : "Offline mode (GPS weather paused)";
    }

    const wBtn = $("hu-online-weather-btn");
    if (wBtn) {
      wBtn.textContent = state.onlineWeather ? "Enabled" : "Disabled (Offline)";
    }
  }

  function renderArtworkSvg(track) {
    return `
      <svg viewBox="0 0 64 64" width="100%" height="100%" aria-hidden="true">
        <rect width="64" height="64" fill="${track.palette[1]}" />
        <circle cx="44" cy="20" r="18" fill="${track.palette[0]}" opacity="0.88" />
        <circle cx="22" cy="44" r="24" fill="var(--color-ink-1)" opacity="0.12" />
        <path d="M18 44 Q32 22 48 40" stroke="var(--color-ink-1)" stroke-width="2.5" fill="none" opacity="0.72" />
      </svg>
    `;
  }

  function renderAudio() {
    const track = TRACKS[state.trackIdx];
    const artHtml = renderArtworkSvg(track);
    if ($("hu-home-art")) $("hu-home-art").innerHTML = artHtml;
    if ($("hu-audio-art")) $("hu-audio-art").innerHTML = artHtml;

    const isRadio = state.sourceMode === "radio";
    if ($("hu-home-source-label")) {
      $("hu-home-source-label").textContent = isRadio ? "FM Radio (Topway)" : "Phone Media";
    }
    if ($("hu-toggle-source-btn")) {
      $("hu-toggle-source-btn").textContent = isRadio ? "Switch to Phone" : "Switch to Radio";
    }

    if ($("hu-home-track")) {
      $("hu-home-track").textContent = isRadio ? `${state.radioName} (${state.radioFreq} MHz)` : track.title;
    }
    if ($("hu-home-artist")) {
      $("hu-home-artist").textContent = isRadio
        ? state.radioPlaying
          ? "Tuner Active"
          : "Tuner Paused"
        : state.notifAccess
          ? track.artist
          : "Grant Notification Access for media";
    }

    if ($("hu-audio-track")) $("hu-audio-track").textContent = track.title;
    if ($("hu-audio-artist")) {
      $("hu-audio-artist").textContent = state.notifAccess ? track.artist : "Notification Access Off";
    }

    const activePlay = isRadio ? state.radioPlaying : state.phonePlaying;
    if ($("hu-home-play")) $("hu-home-play").textContent = activePlay ? "Pause" : "Play";
    if ($("hu-audio-play")) $("hu-audio-play").textContent = state.phonePlaying ? "Pause" : "Play";
    if ($("hu-radio-toggle-btn")) {
      $("hu-radio-toggle-btn").textContent = state.radioPlaying ? "Mute Tuner" : "Start Radio";
    }
    if ($("hu-radio-freq")) $("hu-radio-freq").textContent = state.radioFreq;
    if ($("hu-notif-access-btn")) {
      $("hu-notif-access-btn").textContent = state.notifAccess ? "Access Granted" : "Enable Access";
    }

    document.querySelectorAll("#hu-radio-presets .hu-freq-btn").forEach((btn) => {
      btn.classList.toggle("is-active", btn.dataset.freq === state.radioFreq);
    });
  }

  function renderPhoneLink() {
    const list = $("hu-device-list");
    const statusPill = $("hu-status-phone");
    const statusLabel = $("hu-status-phone-label");
    const railDot = $("hu-phone-dot");
    const carplayPill = $("hu-carplay-pill");
    const carplayDesc = $("hu-carplay-desc");

    if (list) {
      list.innerHTML = DEVICES.map((d) => {
        const selected = d.id === state.selectedDeviceId;
        let btnLabel = "Connect";
        if (selected && state.btState === "connecting") btnLabel = "Connecting…";
        else if (selected && state.btState === "ready") btnLabel = "Connected";
        else if (selected && state.btState === "failed") btnLabel = "Retry";
        return `
          <div class="hu-device-row ${selected && state.btState !== "idle" ? "is-active" : ""}">
            <div>
              <strong>${d.name}</strong>
              <div style="font-size:0.78em;color:var(--color-ink-3);">${d.role}</div>
            </div>
            <button type="button" class="hu-btn ${selected && state.btState === "ready" ? "hu-btn-accent" : ""}" data-bt-device="${d.id}">
              ${btnLabel}
            </button>
          </div>
        `;
      }).join("");
    }

    const tone =
      state.btState === "ready"
        ? "ok"
        : state.btState === "connecting"
          ? "caution"
          : state.btState === "failed"
            ? "alert"
            : "neutral";

    const label =
      state.btState === "ready"
        ? "CarPlay Ready"
        : state.btState === "connecting"
          ? "Connecting…"
          : state.btState === "failed"
            ? "Link Failed"
            : "Disconnected";

    if (statusPill) statusPill.dataset.tone = tone;
    if (statusLabel) statusLabel.textContent = state.btState === "idle" ? "Phone Link" : label;
    if (railDot) railDot.dataset.state = state.btState;
    if (carplayPill) {
      carplayPill.dataset.tone = tone;
      carplayPill.textContent = label;
    }
    if (carplayDesc) {
      if (state.btState === "connecting") {
        carplayDesc.textContent =
          "Verifying active Bluetooth profile handshake before auto-launching ZLINK.";
      } else if (state.btState === "ready") {
        carplayDesc.textContent =
          "Active link confirmed on selected phone. ZLINK CarPlay can now open cleanly.";
      } else if (state.btState === "failed") {
        carplayDesc.textContent =
          "Bluetooth handshake timed out. CarPlay stays closed instead of forcing a blank link screen.";
      } else {
        carplayDesc.textContent =
          "Select a paired device on the left to send an active Bluetooth link request before launching ZLINK.";
      }
    }
  }

  function startBtConnect(deviceId, simulateFailure = false) {
    if (state.btTimer) clearTimeout(state.btTimer);
    state.selectedDeviceId = deviceId;
    state.btState = "connecting";
    renderPhoneLink();
    const device = DEVICES.find((d) => d.id === deviceId);
    showToast(`Connecting to ${device ? device.name : "device"}…`, "caution");

    state.btTimer = setTimeout(() => {
      if (simulateFailure) {
        state.btState = "failed";
        showToast("Bluetooth connection failed — CarPlay auto-launch aborted", "alert");
      } else {
        state.btState = "ready";
        showToast(`${device ? device.name : "Phone"} linked — CarPlay Ready`, "ok");
      }
      renderPhoneLink();
    }, 950);
  }

  function renderApps() {
    const grid = $("hu-apps-grid");
    const count = $("hu-app-count");
    if (!grid) return;
    const q = state.appQuery.trim().toLowerCase();
    const filtered = APPS.filter((a) => a.name.toLowerCase().includes(q));
    if (count) count.textContent = `${filtered.length} Shown`;
    grid.innerHTML = filtered
      .map(
        (app) => `
      <button type="button" class="hu-app-tile ${app.hidden ? "is-hidden-app" : ""}" data-app-name="${app.name}">
        <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="var(--color-accent-text)" stroke-width="2" aria-hidden="true">
          <rect x="4" y="4" width="16" height="16" rx="4" />
          <circle cx="12" cy="12" r="3" />
        </svg>
        <span>${app.name}</span>
      </button>
    `
      )
      .join("");
  }

  function renderHomeTiles() {
    document.querySelectorAll("#hu-home-tiles [data-tile]").forEach((tile) => {
      const key = tile.dataset.tile;
      tile.hidden = !state.tiles[key];
    });
    document.querySelectorAll("[data-toggle-tile]").forEach((btn) => {
      const key = btn.dataset.toggleTile;
      btn.textContent = state.tiles[key] ? "Shown" : "Hidden";
      btn.classList.toggle("hu-btn-accent", state.tiles[key]);
    });
  }

  function renderReport() {
    const box = $("hu-report-output");
    if (!box) return;
    const report = {
      app: "com.apexdrive.launcher",
      hardware: "Allwinner T3L (ARMv7-a) · 1024x600",
      canProfile: "Simple Soft (XP) HYUNDAI / KIA 2013",
      activeLook: state.look,
      units: { speed: state.speedUnit, temp: state.tempUnit, tempOffsetC: state.tempOffsetC },
      btLinkState: state.btState,
      onlineWeatherAllowed: state.onlineWeather
    };
    box.textContent = JSON.stringify(report, null, 2);
  }

  function switchTab(tab) {
    state.activeTab = tab;
    document.querySelectorAll(".hu-rail-btn").forEach((btn) => {
      const active = btn.dataset.tab === tab;
      btn.classList.toggle("is-active", active);
      btn.setAttribute("aria-current", active ? "page" : "false");
    });
    document.querySelectorAll(".hu-panel").forEach((panel) => {
      panel.classList.toggle("is-active", panel.dataset.panel === tab);
    });
  }

  function switchSetupSubtab(sub) {
    state.setupTab = sub;
    document.querySelectorAll(".hu-setup-tab").forEach((btn) => {
      const active = btn.dataset.setup === sub;
      btn.classList.toggle("is-active", active);
      btn.setAttribute("aria-selected", String(active));
    });
    ["look", "tiles", "display", "about"].forEach((key) => {
      const card = $(`hu-setup-${key}`);
      if (card) card.hidden = key !== sub;
    });
    if (sub === "about") renderReport();
  }

  function bindEvents() {
    // Top bar Day/Night quick button
    $("nav-polarity-btn")?.addEventListener("click", () => {
      state.look.polarity = state.look.polarity === "night" ? "day" : "night";
      state.activePreset = "";
      applyLook();
    });

    // Quick hero presets
    document.querySelectorAll("[data-preset]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const preset = PRESETS[btn.dataset.preset];
        if (!preset) return;
        state.look = { ...preset };
        state.activePreset = btn.dataset.preset;
        applyLook();
      });
    });

    // External Look Studio + Internal Settings Style/Accent/Wallpaper/Radius/Opacity/Scale
    const bindLookControl = (attr, key) => {
      document.querySelectorAll(`[${attr}]`).forEach((btn) => {
        btn.addEventListener("click", () => {
          state.look[key] = btn.getAttribute(attr);
          state.activePreset = "";
          if (key === "style" && state.look.style === "glass" && state.look.opacity === "solid") {
            state.look.opacity = "frosted";
            if (state.look.wallpaper === "none") state.look.wallpaper = "dusk";
          }
          applyLook();
          renderReport();
        });
      });
    };

    bindLookControl("data-ctrl-style", "style");
    bindLookControl("data-sim-style", "style");
    bindLookControl("data-ctrl-accent", "accent");
    bindLookControl("data-ctrl-wallpaper", "wallpaper");
    bindLookControl("data-ctrl-radius", "radius");
    bindLookControl("data-ctrl-opacity", "opacity");
    bindLookControl("data-sim-opacity", "opacity");
    bindLookControl("data-ctrl-scale", "scale");
    bindLookControl("data-sim-polarity", "polarity");

    // Rail & shortcut navigation
    document.querySelectorAll(".hu-rail-btn").forEach((btn) => {
      btn.addEventListener("click", () => switchTab(btn.dataset.tab));
    });
    document.querySelectorAll("[data-jump]").forEach((btn) => {
      btn.addEventListener("click", () => switchTab(btn.dataset.jump));
    });
    $("hu-status-phone")?.addEventListener("click", () => switchTab("phone"));

    // Setup subtabs
    document.querySelectorAll(".hu-setup-tab").forEach((btn) => {
      btn.addEventListener("click", () => switchSetupSubtab(btn.dataset.setup));
    });

    // Home tile visibility toggles
    document.querySelectorAll("[data-toggle-tile]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const key = btn.dataset.toggleTile;
        state.tiles[key] = !state.tiles[key];
        renderHomeTiles();
      });
    });

    // Units & clock inside simulator
    document.querySelectorAll("[data-sim-speed]").forEach((btn) => {
      btn.addEventListener("click", () => {
        state.speedUnit = btn.dataset.simSpeed;
        document.querySelectorAll("[data-sim-speed]").forEach((b) =>
          b.classList.toggle("is-active", b.dataset.simSpeed === state.speedUnit)
        );
        renderTelemetry();
      });
    });
    document.querySelectorAll("[data-sim-temp]").forEach((btn) => {
      btn.addEventListener("click", () => {
        state.tempUnit = btn.dataset.simTemp;
        document.querySelectorAll("[data-sim-temp]").forEach((b) =>
          b.classList.toggle("is-active", b.dataset.simTemp === state.tempUnit)
        );
        renderTelemetry();
      });
    });
    document.querySelectorAll("[data-sim-clock]").forEach((btn) => {
      btn.addEventListener("click", () => {
        state.clockFormat = btn.dataset.simClock;
        document.querySelectorAll("[data-sim-clock]").forEach((b) =>
          b.classList.toggle("is-active", b.dataset.simClock === state.clockFormat)
        );
        renderClock();
      });
    });

    $("hu-online-weather-btn")?.addEventListener("click", () => {
      state.onlineWeather = !state.onlineWeather;
      renderTelemetry();
    });
    $("hu-weather-sync-btn")?.addEventListener("click", () => {
      state.onlineWeather = true;
      renderTelemetry();
      showToast("GPS coordinates synced and weather updated", "ok");
    });

    // Speed & temp telemetry sliders
    $("drive-speed-range")?.addEventListener("input", (e) => {
      state.speedKmh = Number(e.target.value);
      if (state.speedKmh > state.peakKmh) state.peakKmh = state.speedKmh;
      renderTelemetry();
    });
    $("ambient-offset-range")?.addEventListener("input", (e) => {
      state.tempOffsetC = Number(e.target.value);
      renderTelemetry();
    });
    $("trigger-toast-btn")?.addEventListener("click", () => {
      showToast("Simple Soft CAN: Exterior temp offset calibrated", "ok");
    });

    // Media & Radio controls
    $("hu-toggle-source-btn")?.addEventListener("click", () => {
      state.sourceMode = state.sourceMode === "phone" ? "radio" : "phone";
      renderAudio();
    });
    const toggleActivePlay = () => {
      if (state.sourceMode === "radio") {
        state.radioPlaying = !state.radioPlaying;
      } else {
        state.phonePlaying = !state.phonePlaying;
      }
      renderAudio();
    };
    $("hu-home-play")?.addEventListener("click", toggleActivePlay);
    $("hu-audio-play")?.addEventListener("click", () => {
      state.phonePlaying = !state.phonePlaying;
      renderAudio();
    });
    $("hu-radio-toggle-btn")?.addEventListener("click", () => {
      state.radioPlaying = !state.radioPlaying;
      showToast(state.radioPlaying ? `Radio playing ${state.radioFreq} MHz` : "FM tuner muted", "info");
      renderAudio();
    });

    const stepTrack = (delta) => {
      state.trackIdx = (state.trackIdx + delta + TRACKS.length) % TRACKS.length;
      renderAudio();
    };
    $("hu-home-prev")?.addEventListener("click", () => stepTrack(-1));
    $("hu-home-next")?.addEventListener("click", () => stepTrack(1));
    $("hu-audio-prev")?.addEventListener("click", () => stepTrack(-1));
    $("hu-audio-next")?.addEventListener("click", () => stepTrack(1));

    $("hu-notif-access-btn")?.addEventListener("click", () => {
      state.notifAccess = !state.notifAccess;
      renderAudio();
      showToast(
        state.notifAccess ? "Notification Access active for MediaSession" : "Phone media artwork listener paused",
        state.notifAccess ? "ok" : "caution"
      );
    });

    document.querySelectorAll("#hu-radio-presets .hu-freq-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        state.radioFreq = btn.dataset.freq;
        state.radioName = btn.dataset.name;
        if (!state.radioPlaying) state.radioPlaying = true;
        renderAudio();
        showToast(`Tuned ${state.radioName} (${state.radioFreq} MHz)`, "ok");
      });
    });

    // Phone & CarPlay controls
    $("hu-device-list")?.addEventListener("click", (e) => {
      const btn = e.target.closest("[data-bt-device]");
      if (!btn) return;
      startBtConnect(btn.dataset.btDevice, false);
    });
    $("hu-bt-scan-btn")?.addEventListener("click", () => {
      showToast("Scanning bonded Bluetooth devices…", "info");
    });
    $("hu-launch-carplay-btn")?.addEventListener("click", () => {
      if (state.btState !== "ready") {
        showToast("CarPlay blocked: establish active Bluetooth link first", "alert");
        return;
      }
      showToast("Launching ZLINK CarPlay session…", "ok");
    });
    $("hu-fail-bt-btn")?.addEventListener("click", () => {
      startBtConnect(state.selectedDeviceId, true);
    });

    // Maps controls
    $("hu-open-osmand-btn")?.addEventListener("click", () => {
      showToast("Opening OsmAnd offline Gulf / UAE map…", "ok");
    });
    $("hu-sync-gps-btn")?.addEventListener("click", () => {
      showToast("GPS locked: 25.2048° N, 55.2708° E", "ok");
    });
    $("hu-poi-grid")?.addEventListener("click", (e) => {
      const btn = e.target.closest("[data-poi]");
      if (!btn) return;
      showToast(`OsmAnd query: ${btn.dataset.poi}`, "info");
    });

    // Apps filter & launch
    $("hu-app-search")?.addEventListener("input", (e) => {
      state.appQuery = e.target.value;
      renderApps();
    });
    $("hu-apps-grid")?.addEventListener("click", (e) => {
      const tile = e.target.closest("[data-app-name]");
      if (!tile) return;
      const app = APPS.find((a) => a.name === tile.dataset.appName);
      if (!app) return;
      if (app.action === "toast") showToast(app.note, "info");
      else switchTab(app.action);
    });

    // Report refresh
    $("hu-generate-report-btn")?.addEventListener("click", () => {
      renderReport();
      showToast("Diagnostic zip snapshot updated", "ok");
    });

    // Real Android Screenshot Tabs
    document.querySelectorAll(".screen-tab-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        document.querySelectorAll(".screen-tab-btn").forEach((b) => b.classList.remove("is-active"));
        btn.classList.add("is-active");
        const img = $("real-screen-img");
        const cap = $("real-screen-caption");
        if (img) {
          img.src = btn.dataset.shot;
          img.alt = btn.querySelector(".screen-tab-name")?.textContent || "ApexDrive capture";
        }
        if (cap) cap.textContent = btn.dataset.caption;
      });
    });
  }

  function init() {
    applyLook();
    renderClock();
    renderTelemetry();
    renderAudio();
    renderPhoneLink();
    renderApps();
    renderHomeTiles();
    renderReport();
    bindEvents();
    setInterval(renderClock, 15000);
  }

  init();
})();
