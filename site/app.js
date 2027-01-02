"use strict";
const $ = (selector) => document.querySelector(selector);
const all = (selector) => [...document.querySelectorAll(selector)];
const root = document.documentElement;
const panel = $("#panel"),
  player = $("#player"),
  dialog = $("dialog");
const tabs = all("nav button").map((button) => button.dataset.tab);
const strokes = {
  back: "M9 5 3 11l6 6M3 11h12a6 6 0 0 1 6 6v2",
  sun: "M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1.5 1.5m11 11L19 19M5 19l1.5-1.5m11-11L19 5M17 12a5 5 0 1 1-10 0 5 5 0 1 1 10 0",
  work: "M3 7h18v14H3zM9 7V4h6v3M3 13h18M12 12v3",
  fuel: "M3 21h11M5 21V4h8v17M5 11h8m0 2h2q2 0 2 2v2a2 2 0 1 0 4 0V9l-4-5m4 7h-3V6",
  coffee: "M3 5h14v8a6 6 0 0 1-6 6H9a6 6 0 0 1-6-6zM17 7h2a3 3 0 1 1 0 6h-2M3 22h15",
  hospital: "M9 3h6v6h6v6h-6v6H9v-6H3V9h6Z",
  parking: "M7 21V4h6a5 5 0 0 1 0 10H7",
};
function icon(name) {
  const line = strokes[name];
  return line
    ? `<svg aria-hidden="true" viewBox="0 0 24 24"><path d="${line}" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"/></svg>`
    : `<svg aria-hidden="true" viewBox="0 -960 960 960"><path d="${symbols[name]}"/></svg>`;
}
all("[data-icon]").forEach((node) =>
  node.replaceWith(document.createRange().createContextualFragment(icon(node.dataset.icon))),
);
const defaults = {
  polarity: "night",
  style: "default",
  accent: "style",
  wallpaper: "none",
  radius: "rounded",
  opacity: "solid",
  scale: "standard",
  units: "km/h",
  temp: "°C",
  clock: "12 h",
};
const devices = ["iPhone", "Pixel 8", "Galaxy S24"];
const songs = [
  ["Coastline", "The Afterhours"],
  ["Northbound", "Twin Lakes"],
  ["Amber Sky", "Signal Park"],
];
const destinations = {
  Home: "home",
  Work: "work",
  Fuel: "fuel",
  Parking: "parking",
  Coffee: "coffee",
  Hospital: "hospital",
};
const settings = {
  "Phone & CarPlay": "phone_iphone",
  Navigation: "map",
  Audio: "music_note_fill",
  Display: "dark_mode",
  Look: "palette",
  Advanced: "tune",
  About: "info",
};
const apps = [
  ["Maps", "map_fill", "maps", "#278563"],
  ["Zlink", "cast", "projection", "#316ccc"],
  ["FM Radio", "radio", "fm", "#df6540"],
  ["Music", "music_note_fill", "audio", "#c74b80"],
  ["Bluetooth", "bluetooth", "phone", "#2476cc"],
  ["Files", "hard_drive", "files", "#b48123"],
  ["Trip", "speed", "trip", "#197f96"],
  ["Clock", "schedule", "time", "#4c5794"],
  ["Display", "dark_mode", "display", "#485261"],
  ["Look", "palette", "look", "#8b5eb3"],
  ["Settings", "settings_fill", "settings", "#576572"],
  ["ApexDrive", "home_fill", "home", "#17768d"],
];
let prefs = { ...defaults };
try {
  const saved = JSON.parse(localStorage.getItem("apex-look"));
  for (const key of Object.keys(defaults)) {
    if (typeof saved?.[key] === "string" && /^[a-z0-9°/ ]+$/i.test(saved[key])) prefs[key] = saved[key];
  }
} catch {}
const state = {
  tab: "home",
  group: "Look",
  device: 0,
  priority: 0,
  auto: false,
  gps: true,
  temperature: 26,
  speed: 68,
  volume: 38,
  trip: 12.4,
  seconds: 870,
  source: "Phone",
  track: 0,
  playing: false,
  elapsed: 49,
  frequency: 98.4,
  route: null,
  remaining: 0,
  query: "",
};
let playlist = [],
  historyStack = [],
  toastTimer,
  resetPoint;
const esc = (text) =>
  String(text)
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;");
const phone = () => devices[state.device] || "No phone";
const isRadio = () => state.source === "FM";
const isLocal = () => state.source === "Files";
const distance = (km) => km * (prefs.units === "mph" ? 0.621371 : 1);
const miles = () => (prefs.units === "mph" ? "mi" : "km");
const speed = () => Math.round(distance(state.speed));
const temp = () =>
  Math.round(prefs.temp === "°C" ? state.temperature : state.temperature * 1.8 + 32) + prefs.temp;
const status = (on) => `<b class="dot${on ? "" : " off"}"></b>`;
const action = (name, label, css = "pill") =>
  `<button class="${css}" data-action="${name}">${label}</button>`;
const key = (name, glyph, label) =>
  `<button class="circle" data-action="${name}" aria-label="${label}">${icon(glyph)}</button>`;
const heading = (glyph, text) => `<h3>${icon(glyph)}${text}</h3>`;
const row = (name, title, detail, glyph = "chevron_right") =>
  action(name, `<span>${title}<small>${detail}</small></span>${icon(glyph)}`, "item between");
const segment = (name, options, value = prefs[name]) =>
  `<div class="segments">${options.map((option) => `<button data-setting="${name}" data-value="${option}" aria-pressed="${value === option}">${option}</button>`).join("")}</div>`;
const range = (name, label, value, max, unit = "") =>
  `<label class="item column">${label}<output>${name === "speed" ? speed() + " " + prefs.units : value + unit}</output><input type="range" data-range="${name}" min="0" max="${max}" value="${value}"></label>`;
function notify(text, undo = false) {
  const box = $("#notice");
  clearTimeout(toastTimer);
  if (!undo) resetPoint = null;
  box.textContent = text;
  if (undo) box.insertAdjacentHTML("beforeend", action("undo", "Undo", "link"));
  box.hidden = false;
  toastTimer = setTimeout(
    () => {
      box.hidden = true;
      resetPoint = null;
    },
    undo ? 8000 : 2200,
  );
}
function modal(title, html) {
  $("#sheet").innerHTML =
    `<div class="between"><h2 id="sheetTitle">${title}</h2>${key("close", "close", "Close")}</div>${html}`;
  if (!dialog.open) dialog.showModal();
}
function appearance() {
  for (const name of Object.keys(defaults)) root.dataset[name] = prefs[name];
  $("[data-action=theme]").innerHTML = icon(prefs.polarity === "night" ? "sun" : "dark_mode");
  try {
    localStorage.setItem("apex-look", JSON.stringify(prefs));
  } catch {}
}
function readouts() {
  const time = new Date().toLocaleTimeString("en-US", {
    hour: prefs.clock === "24 h" ? "2-digit" : "numeric",
    minute: "2-digit",
    hour12: prefs.clock === "12 h",
  });
  all("time").forEach((el) => (el.textContent = time));
  $("#weather").textContent = temp();
  $("#phoneName").textContent = phone();
  $(".status [data-go=phone] .dot").classList.toggle("off", state.device < 0);
  $("[data-action=gps] .dot").classList.toggle("off", !state.gps);
  const values = {
    speed: state.gps ? speed() : "–",
    trip: `Trip ${distance(state.trip).toFixed(1)} ${miles()}`,
    avg: state.seconds ? `Avg ${Math.round((distance(state.trip) * 3600) / state.seconds)}` : "Avg –",
    minutes: Math.floor(state.seconds / 60) + " min",
    remaining: distance(state.remaining).toFixed(1) + " " + miles(),
    eta: state.speed && state.gps ? Math.ceil((state.remaining / state.speed) * 60) + " min" : "Paused",
  };
  all("[data-read]").forEach((el) => (el.textContent = values[el.dataset.read]));
  for (const id of ["speed", "volume"]) {
    const knob = $("#" + id);
    knob.value = state[id];
    knob.parentElement.style.setProperty("--angle", -139 + (278 * state[id]) / knob.max + "deg");
    knob.setAttribute("aria-valuetext", id === "speed" ? speed() + " " + prefs.units : state[id] + "%");
  }
  const duration = isLocal() ? player.duration : 209;
  const position = isLocal() ? player.currentTime : state.elapsed;
  all(".progress span").forEach(
    (bar) => (bar.style.transform = `scaleX(${isRadio() ? 1 : position / duration || 0})`),
  );
}
function destinationsList(limit = 6) {
  return `<div class="choices">${Object.entries(destinations)
    .slice(0, limit)
    .map(([name, glyph]) => `<button class="chip" data-destination="${name}">${icon(glyph)}${name}</button>`)
    .join("")}</div>`;
}
function media() {
  const [title, artist] = isRadio()
    ? ["FM " + state.frequency.toFixed(1), "Radio · MHz"]
    : isLocal()
      ? [playlist[state.track].name, "Local audio"]
      : songs[state.track];
  return `<div class="art ${isRadio() ? "radio" : ""}" data-track="${state.track % 3}">${isRadio() ? icon("radio") : ""}</div>
    <div class="column"><div><h2 title="${esc(title)}">${esc(title)}</h2><p>${artist}</p></div>
    <div class="progress"><span></span></div><div class="transport">${key("prev", "skip_previous_fill", "Previous")}${key("play", "play_arrow_fill", "Play")}${key("next", "skip_next_fill", "Next")}</div></div>`;
}
function home() {
  return `<div class="grid home">
    <section class="card drive">${heading("navigation", "Drive")}${destinationsList(3)}
      <button class="link start" data-go="maps">${icon("map")}${state.route ? "To " + state.route + ' · <span data-read="remaining"></span>' : "Open Maps"}</button>
    </section>
    <section class="card speed">${heading("speed", "Speed")}
      <div class="reading"><button data-action="trip" data-read="speed" aria-label="Adjust driving speed"></button><p>${prefs.units}</p></div>
      <button class="stat between" data-action="resetTrip" title="Reset trip"><span data-read="trip"></span><span data-read="avg"></span></button>
    </section>
    <section class="card media">${media()}</section>
    <section class="card phone"><button data-go="phone">${heading("smartphone", "Phone")}</button>
      <div><h2>${phone()}</h2><p>${status(state.device >= 0)}${state.device < 0 ? "Not connected" : "Connected"}</p></div>
      ${action("projection", icon("cast") + (state.device < 0 ? "Choose phone" : state.device === 0 ? "Open CarPlay" : "Android Auto"), "primary")}
    </section>
  </div>`;
}
function phones() {
  return `<div class="grid"><section class="card">${heading("smartphone", "Phone")}<h2>${phone()}</h2>
    <p>${state.device < 0 ? "Choose a paired device to connect." : "Connected · Calls and audio"}</p>
    ${action("projection", state.device < 0 ? "Connect priority phone" : state.device === 0 ? "Open CarPlay" : "Open Android Auto", "primary")}
    ${row("auto", "Open automatically", state.auto ? "On" : "Off", state.auto ? "check_circle" : "add")}
    ${state.device >= 0 ? action("disconnect", "Disconnect", "link") : ""}
    </section><section class="card">${heading("bluetooth", "Paired phones")}
    ${devices.map((d, i) => row("device" + i, d, [i === state.priority ? "Priority" : "", i === state.device ? "Connected" : "Connect"].filter(Boolean).join(" · "), i === state.device ? "check_circle" : "chevron_right")).join("")}
    ${row("priority", "Priority phone", devices[state.priority])}</section></div>`;
}
function maps() {
  return `<div class="grid"><section class="card destinations">${heading("navigation", "Where to?")}${destinationsList()}
    <div class="push stack">${state.route ? `<h2>${state.route}</h2><p><span data-read="remaining"></span> · <span data-read="eta"></span></p>${action("cancelRoute", "End route")}` : "<p>Choose a destination to start a simulated route.</p>"}</div></section>
    <section class="card map">${heading("my_location", state.gps ? "GPS fix" : "GPS off")}
    <div class="roads"><svg viewBox="0 0 420 230" aria-label="Simulated route">
      <defs><pattern id="blocks" width="49" height="38" patternUnits="userSpaceOnUse" patternTransform="rotate(25)"><rect width="45" height="34" fill="var(--inner)"/></pattern></defs>
      <rect width="420" height="230" fill="url(#blocks)"/><path fill="none" stroke="var(--color-canvas)" stroke-width="12" d="M-20 20L450 240M100 240L225 -20M300 250L420 0M0 192L230 142L420 44"/>
      <path id="route" d="M50 204L153 179 188 104 268 142 309 55 363 34" fill="none" stroke="var(--accent)" stroke-width="6" stroke-linejoin="round"/>
      <circle cx="363" cy="34" r="8" fill="var(--accent)"/><circle id="pin" r="10" fill="var(--a)" stroke="var(--text)" stroke-width="4"/>
    </svg></div>
    <div class="between"><span data-read="trip"></span><span data-read="minutes"></span></div>
    ${action("trip", "Trip controls", "primary")}</section></div>`;
}
function audioPage() {
  return `<div class="grid"><section class="card audio">${heading("music_note_fill", "Now playing")}
    <div class="media">${media()}</div>
    <div class="push stack">${segment("source", ["Phone", "FM", "Files"], state.source)}
    ${range("volume", "Volume", state.volume, 100, "%")}</div></section>
    <section class="card">${heading("radio", "Radio")}
    <div class="frequency">${state.frequency.toFixed(1)} <small>MHz</small></div>
    <p>${isRadio() && state.playing ? "Playing · FM simulation" : "Standby"}</p>
    <div class="between">${key("down", "chevron_left", "Tune down")}${action("fm", isRadio() && state.playing ? "Pause radio" : "Play radio", "primary")}${key("up", "chevron_right", "Tune up")}</div>
    <p class="push">Presets</p>${segment("station", ["87.5", "91.2", "98.4", "104.4"], state.frequency.toFixed(1))}
    ${action("files", "Open audio files", "link")}</section></div>`;
}
function appsPage() {
  return `<div class="stack app-list"><label class="search">${icon("search")}<input type="search" placeholder="Search apps" aria-label="Search apps" autocomplete="off" value="${esc(state.query)}"></label><div class="tiles"></div></div>`;
}
function filterApps() {
  const found = apps.filter(([name]) => name.toLowerCase().includes(state.query.trim().toLowerCase()));
  $(".tiles").innerHTML =
    found
      .map(
        ([name, glyph, target, color]) =>
          `<button data-action="${target}"><span style="background:${color}">${icon(glyph)}</span>${name}</button>`,
      )
      .join("") || `<div class="empty">No matching apps ${action("clear", "Clear search", "link")}</div>`;
}
function setup() {
  const group = state.group;
  const choice = (label, name, values) =>
    `<div class="stack item"><p>${label}</p>${segment(name, values)}</div>`;
  const sections = {
    Look:
      choice("Style", "style", ["default", "oled", "glass", "contrast", "warm"]) +
      `<div class="item stack"><p>Accent</p><div class="between swatches">${[
        "style",
        "teal",
        "amber",
        "blue",
        "green",
        "red",
        "violet",
        "rose",
        "platinum",
      ]
        .map(
          (name) =>
            `<button data-setting="accent" data-value="${name}" aria-label="${name}" aria-pressed="${prefs.accent === name}" style="background:var(--sw-${name})">${prefs.accent === name ? icon("check") : ""}</button>`,
        )
        .join("")}</div></div>` +
      choice("Wallpaper", "wallpaper", ["none", "dusk", "ocean", "forest", "ember"]) +
      choice("Corners", "radius", ["square", "crisp", "rounded", "round"]) +
      choice("Surfaces", "opacity", ["solid", "frosted", "clear"]) +
      choice("Text size", "scale", ["compact", "standard", "large"]) +
      action("resetLook", "Reset appearance", "link"),
    Display:
      choice("Theme", "polarity", ["day", "night"]) +
      choice("Speed", "units", ["km/h", "mph"]) +
      choice("Temperature", "temp", ["°C", "°F"]) +
      choice("Clock", "clock", ["12 h", "24 h"]),
    Navigation:
      row("gps", "GPS signal", state.gps ? "On" : "Off") +
      row("maps", "Destination", state.route || "Choose destination") +
      row("trip", "Trip computer", "Adjust speed or reset the trip") +
      row("temperature", "Outside temperature", temp()),
    Audio:
      row("audio", "Audio source", state.source) +
      range("volume", "Volume", state.volume, 100, "%") +
      row("files", "Play local audio", "Files stay in this browser"),
    "Phone & CarPlay":
      row("phone", "Paired phones", phone()) +
      row("priority", "Priority phone", devices[state.priority]) +
      row("auto", "Open automatically", state.auto ? "On" : "Off"),
    Advanced:
      row(
        "expand",
        "Screen only",
        document.body.classList.contains("expanded") ? "Exit expanded view" : "Expand launcher",
      ) +
      row("resetTrip", "Reset trip", "Includes an eight-second undo") +
      row("resetAll", "Restart demo", "Restore initial settings and trip"),
    About: `<h2>ApexDrive</h2><p>Interactive browser demo · 1024 × 600</p><p>Phone, GPS, radio and sample tracks are simulated. Choose Files in Audio to play your own music.</p><p>The Android download uses the public release key. Preview and local builds use different keys. Older reports may include a Bluetooth PIN.</p><a class="link" href="https://github.com/yvs1n/ApexDrive" target="_blank" rel="noopener">Source on GitHub ${icon("chevron_right")}</a>`,
  };
  return `<div class="grid setup"><section class="card groups">${Object.entries(settings)
    .map(
      ([name, glyph]) =>
        `<button data-group="${name}" aria-pressed="${name === group}">${icon(glyph)}${name}</button>`,
    )
    .join("")}</section>
    <section class="card details"><h2>${group}</h2>${sections[group]}</section></div>`;
}
function projection() {
  if (state.device < 0) return go("phone");
  modal(
    state.device === 0 ? "CarPlay" : "Android Auto",
    `<p>${phone()} · Simulated connection</p>
    <div class="tiles">${[apps[0], apps[3], apps[4]].map(([name, glyph, target, color]) => `<button data-go="${target}"><span style="background:${color}">${icon(glyph)}</span>${name}</button>`).join("")}</div>`,
  );
}
function movePin() {
  if (!$("#pin")) return;
  const path = $("#route");
  const point = path.getPointAtLength(
    state.route ? path.getTotalLength() * (1 - state.remaining / state.length) : 0,
  );
  $("#pin").setAttribute("cx", point.x);
  $("#pin").setAttribute("cy", point.y);
  path.style.opacity = state.route ? 1 : 0.18;
}
const pages = { home, phone: phones, maps, audio: audioPage, apps: appsPage, settings: setup };
function render(change = false) {
  const active = document.activeElement;
  const last = panel.contains(active)
    ? ["action", "setting", "value", "group"]
        .filter((k) => active.dataset[k])
        .map((k) => `[data-${k}="${active.dataset[k]}"]`)
        .join("")
    : "";
  const scroll = change ? 0 : $(".details")?.scrollTop;
  const offset = change ? 0 : $(".groups")?.scrollLeft;
  all("nav button").forEach((b) =>
    b.dataset.tab === state.tab ? b.setAttribute("aria-current", "page") : b.removeAttribute("aria-current"),
  );
  panel.innerHTML = pages[state.tab]();
  if (change) panel.scrollTop = 0;
  if (state.tab === "apps") filterApps();
  if ($(".details")) {
    $(".details").scrollTop = scroll || 0;
    $(".groups").scrollLeft = offset || 0;
    $(".groups [aria-pressed=true]").scrollIntoView({ block: "nearest", inline: "nearest" });
  }
  all("[data-action=play]").forEach((b) => {
    b.setAttribute("aria-label", state.playing ? "Pause" : "Play");
    b.innerHTML = icon(state.playing ? "pause_fill" : "play_arrow_fill");
  });
  if (last && !change) panel.querySelector(last)?.focus({ preventScroll: true });
  if (change && !matchMedia("(prefers-reduced-motion: reduce)").matches)
    panel.animate(
      [
        { opacity: 0.5, transform: "translateY(5px)" },
        { opacity: 1, transform: "none" },
      ],
      { duration: 165, easing: "ease-out" },
    );
  readouts();
  movePin();
}
function go(tab, record = true) {
  dialog.close();
  if (!resetPoint) $("#notice").hidden = true;
  if (record && state.tab !== tab) historyStack.push(state.tab);
  state.tab = tab;
  render(true);
}
function setGroup(group) {
  state.group = group;
  go("settings");
}
function changeTrack(dir) {
  if (isRadio()) return tune(dir);
  const list = isLocal() ? playlist : songs;
  state.track = (state.track + dir + list.length) % list.length;
  state.elapsed = 0;
  if (isLocal()) loadFile();
  render();
}
function tune(dir) {
  state.frequency = Number((state.frequency + dir * 0.1).toFixed(1));
  if (state.frequency > 108) state.frequency = 87.5;
  if (state.frequency < 87.5) state.frequency = 108;
  render();
}
function loadFile() {
  if (player.src) URL.revokeObjectURL(player.src);
  player.src = URL.createObjectURL(playlist[state.track]);
  if (state.playing) playFile();
}
async function playFile() {
  try {
    await player.play();
  } catch (error) {
    if (error.name === "AbortError" || !isLocal()) return;
    state.playing = false;
    render();
    notify("Cannot play this file");
  }
}
function source(name, play = true) {
  if (name === "Files" && !playlist.length) return $("#files").click();
  if (name === "Phone" && state.device < 0) return go("phone");
  player.pause();
  state.source = name;
  state.playing = play;
  state.track = state.elapsed = 0;
  if (isLocal()) loadFile();
  render();
}
function togglePlay() {
  if (state.source === "Phone" && state.device < 0) return go("phone");
  state.playing = !state.playing;
  if (isLocal()) state.playing ? playFile() : player.pause();
  if (state.playing && !isLocal())
    notify(isRadio() ? "FM demo · simulated audio" : "Demo track · open Audio to play a file");
  render();
}
function connect(index) {
  state.device = index;
  render();
  if (state.auto) projection();
  else notify(phone() + " connected");
}
function adjust(name, value) {
  const rangeEl = $("#" + name);
  state[name] = Math.max(0, Math.min(+rangeEl.max, Math.round(value)));
  if (name === "volume") player.volume = state.volume / 100;
  const text = name === "speed" ? speed() + " " + prefs.units : state.volume + "%";
  all("[data-range=" + name + "]").forEach((input) => {
    input.value = state[name];
    input.previousElementSibling.textContent = text;
  });
  readouts();
}
function temperature() {
  modal(
    "Outside temperature",
    `<div class="between">${key("cool", "chevron_left", "Decrease temperature")}<h2>${temp()}</h2>${key("heat", "chevron_right", "Increase temperature")}</div>${action("standardTemp", "Reset calibration", "link")}`,
  );
}
function resetTrip() {
  dialog.close();
  resetPoint = { trip: state.trip, seconds: state.seconds };
  state.trip = state.seconds = 0;
  readouts();
  notify("Trip reset", true);
}
function expand() {
  const full = document.body.classList.toggle("expanded");
  const button = $("[data-action=expand]");
  button.setAttribute("aria-label", full ? "Exit expanded view" : "Expand launcher");
  button.title = full ? "Exit expanded view (Esc)" : "Expand launcher (F)";
  if (state.tab === "settings") render();
}
function back() {
  if (dialog.open) return dialog.close();
  if (document.body.classList.contains("expanded")) return expand();
  go(historyStack.pop() || "home", false);
}
const actions = {
  back,
  expand,
  projection,
  resetTrip,
  temperature,
  time: () =>
    modal("Clock", `<h2><time>${$("time").textContent}</time></h2>${action("clock", "Switch format")}`),
  clock: () => {
    prefs.clock = prefs.clock === "12 h" ? "24 h" : "12 h";
    appearance();
    render();
  },
  trip: () =>
    modal(
      "Trip computer",
      `<p><span data-read="trip">${distance(state.trip).toFixed(1)} ${miles()}</span> · <span data-read="minutes">${Math.floor(state.seconds / 60)} min</span></p>${range("speed", "Simulated speed", state.speed, 160)}${action("resetTrip", "Reset trip")}`,
    ),
  gps: () => {
    state.gps = !state.gps;
    render();
    notify(state.gps ? "GPS restored" : "GPS signal lost");
  },
  cool: () => calibrate(-1),
  heat: () => calibrate(1),
  standardTemp: () => {
    state.temperature = 26;
    temperature();
    render();
  },
  close: () => dialog.close(),
  auto: () => {
    state.auto = !state.auto;
    render();
  },
  disconnect: () => {
    state.device = -1;
    if (state.source === "Phone") state.playing = false;
    render();
  },
  priority: () =>
    modal(
      "Priority phone",
      devices.map((d, i) => row("priority" + i, d, i === state.priority ? "Selected" : "Select")).join(""),
    ),
  prev: () => changeTrack(-1),
  next: () => changeTrack(1),
  play: togglePlay,
  up: () => tune(1),
  down: () => tune(-1),
  fm: () => {
    if (state.tab === "apps") go("audio");
    isRadio() ? togglePlay() : source("FM");
  },
  files: () => $("#files").click(),
  clear: () => {
    state.query = "";
    render();
    $(".search input").focus();
  },
  display: () => setGroup("Display"),
  look: () => setGroup("Look"),
  cancelRoute: () => {
    state.route = null;
    render();
  },
  theme: () => {
    prefs.polarity = prefs.polarity === "night" ? "day" : "night";
    appearance();
    render();
  },
  resetLook: () => {
    prefs = {
      ...defaults,
      polarity: prefs.polarity,
      clock: prefs.clock,
      temp: prefs.temp,
      units: prefs.units,
    };
    appearance();
    render();
  },
  resetAll: () => {
    try {
      localStorage.removeItem("apex-look");
    } catch {}
    location.reload();
  },
  undo: () => {
    if (resetPoint) {
      state.trip += resetPoint.trip;
      state.seconds += resetPoint.seconds;
      resetPoint = null;
      readouts();
      notify("Trip restored");
    }
  },
};
function calibrate(delta) {
  state.temperature = Math.min(
    60,
    Math.max(-40, state.temperature + delta * (prefs.temp === "°F" ? 5 / 9 : 1)),
  );
  temperature();
  render();
}
function setting(name, value) {
  if (name === "source") return source(value);
  if (name === "station") {
    state.frequency = Number(value);
    return source("FM");
  }
  if (name === "style")
    Object.assign(prefs, {
      wallpaper: value === "glass" ? "dusk" : "none",
      opacity: value === "glass" ? "frosted" : "solid",
      radius: value === "glass" ? "round" : "rounded",
      accent: "style",
    });
  prefs[name] = value;
  appearance();
  render();
}
document.addEventListener("click", (event) => {
  if (event.target === dialog) return dialog.close();
  const b = event.target.closest("button");
  if (!b) return;
  const { tab, go: jump, action: name, setting: key, value, destination, group } = b.dataset;
  if (tab || jump) return go(tab || jump);
  if (group) return setGroup(group);
  if (key) return setting(key, value);
  if (destination) {
    state.route = destination;
    if (!state.gps) notify("GPS is off · route paused");
    state.length = state.remaining = [7.3, 13.7, 2.1, 1.3, 3.6, 4.8][
      Object.keys(destinations).indexOf(destination)
    ];
    go("maps");
    return;
  }
  if (!name) return;
  if (tabs.includes(name)) return go(name);
  if (name.startsWith("device")) return connect(+name.slice(-1));
  if (/^priority\d$/.test(name)) {
    state.priority = +name.slice(-1);
    dialog.close();
    render();
    return;
  }
  if (name === "projection" && state.tab === "phone" && state.device < 0) return connect(state.priority);
  actions[name]();
});
document.addEventListener("input", (e) => {
  if (e.target.type === "search") {
    state.query = e.target.value;
    filterApps();
  }
  if (e.target.dataset.range) adjust(e.target.dataset.range, +e.target.value);
});
$("#files").onchange = (e) => {
  if (!e.target.files.length) return;
  playlist = [...e.target.files];
  e.target.value = "";
  go("audio");
  source("Files");
};
player.onended = () => changeTrack(1);
function adjacentTab(names, active, key) {
  const step = { ArrowUp: -1, ArrowLeft: -1, ArrowRight: 1, ArrowDown: 1 }[key];
  return step ? names[(names.indexOf(active) + step + names.length) % names.length] : null;
}
document.addEventListener("keydown", (e) => {
  if (e.key === "Escape" && !dialog.open) {
    e.preventDefault();
    back();
    return;
  }
  if (dialog.open || e.target.tagName === "INPUT" || e.metaKey || e.ctrlKey || e.altKey) return;
  if (e.key.toLowerCase() === "f") expand();
  if (!e.target.closest("nav")) return;
  const next = adjacentTab(tabs, e.target.dataset.tab, e.key);
  if (next) {
    e.preventDefault();
    go(next);
    $("[data-tab=" + next + "]").focus();
  }
});
for (const dial of all(".knob input")) {
  const name = dial.id;
  let drag;
  function turn(value) {
    adjust(name, value);
    notify(name === "volume" ? "Volume " + state.volume + "%" : "Speed " + speed() + " " + prefs.units);
  }
  dial.addEventListener(
    "wheel",
    (e) => {
      e.preventDefault();
      turn(state[name] - Math.sign(e.deltaY) * 2);
    },
    { passive: false },
  );
  dial.oninput = () => turn(+dial.value);
  dial.onpointerdown = (e) => {
    e.preventDefault();
    dial.focus();
    dial.setPointerCapture(e.pointerId);
    drag = { start: state[name], x: e.clientX, y: e.clientY };
  };
  dial.onpointermove = (e) => {
    if (drag) turn(drag.start + ((drag.y - e.clientY + e.clientX - drag.x) * dial.max) / 175);
  };
  dial.onpointerup = (e) => {
    if (drag && state[name] === drag.start) turn(state[name] + (e.offsetX > dial.clientWidth / 2 ? 5 : -5));
    drag = null;
  };
  dial.onlostpointercapture = () => (drag = null);
}
setInterval(() => {
  if (document.hidden) return;
  if (state.gps && state.speed) {
    const km = state.speed / 3600;
    state.trip += km;
    state.seconds++;
    if (state.route) {
      state.remaining = Math.max(0, state.remaining - km);
      if (!state.remaining) {
        notify("Arrived at " + state.route);
        state.route = null;
        state.speed = 0;
        render();
      }
    }
  }
  if (state.playing && state.source === "Phone" && ++state.elapsed >= 209) changeTrack(1);
  movePin();
  readouts();
}, 1000);
player.volume = state.volume / 100;
appearance();
render();

const unit = $(".unit");
const motion = matchMedia(
  "(hover:hover) and (pointer:fine) and (min-width:800px) and (min-height:561px) and (prefers-reduced-motion:no-preference)",
);
let settle;
function pose(pitch = 0, yaw = 0) {
  unit.style.setProperty("--pitch", pitch + "deg");
  unit.style.setProperty("--yaw", yaw + "deg");
}
document.addEventListener("pointermove", (e) => {
  if (!motion.matches || e.buttons || dialog.open || settle) return;
  if (e.target.closest(".screen")) return pose();
  pose((0.5 - e.clientY / innerHeight) * 4, (e.clientX / innerWidth - 0.5) * 6);
});
document.addEventListener("pointerleave", () => pose());
document.addEventListener(
  "wheel",
  (e) => {
    if (!motion.matches || dialog.open || e.target.closest(".screen,.knob") || e.ctrlKey) return;
    pose(Math.max(-5, Math.min(5, e.deltaY * 0.07)), (e.clientX / innerWidth - 0.5) * 5);
    clearTimeout(settle);
    settle = setTimeout(() => {
      pose();
      settle = null;
    }, 330);
  },
  { passive: true },
);
