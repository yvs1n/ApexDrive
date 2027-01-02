"use strict";
(() => {
  const chapters = [
    [
      "home",
      "Home",
      "Take the wheel.",
      "Change the speed and watch the trip counter. Scroll to explore the launcher or tap a control to take over.",
      "Change speed",
      () => {
        go("home", false);
        adjust("speed", state.speed > 80 ? 42 : 104);
        readouts();
      },
    ],
    [
      "phone",
      "Phone",
      "Switch drivers.",
      "Choose a paired phone, then open the projection preview. Switch back to see how the controls change.",
      "Switch phone",
      () => {
        go("phone", false);
        connect((state.device + 1) % devices.length);
      },
    ],
    [
      "maps",
      "Maps",
      "Coffee stop.",
      "Pick a destination and follow the moving marker. Switch GPS off to pause the trip, then turn it back on.",
      "Route to coffee",
      () => {
        go("maps", false);
        state.gps = true;
        if (!state.speed) adjust("speed", 68);
        $('[data-destination="Coffee"]').click();
      },
    ],
    [
      "audio",
      "Audio",
      "Find a station.",
      "Tune the FM simulator or choose Files to play audio from your device. Your files stay in this browser.",
      "Tune FM",
      () => {
        go("audio", false);
        source("FM");
        tune(1);
      },
    ],
    [
      "apps",
      "Apps",
      "Find your apps.",
      "Search the launcher or tap a shortcut. Try Trip to check how far you’ve travelled since the start.",
      "Find Trip",
      () => {
        state.query = state.query === "Trip" ? "" : "Trip";
        go("apps", false);
      },
    ],
    [
      "settings",
      "Look",
      "Make it yours.",
      "Try a different finish, accent or wallpaper. Head back to Home to see your changes. This browser remembers your choices.",
      "Cycle styles",
      () => {
        setGroup("Look");
        const list = ["default", "glass", "warm", "contrast", "oled"];
        setting("style", list[(list.indexOf(prefs.style) + 1) % list.length]);
      },
    ],
  ];
  const reduced = matchMedia("(prefers-reduced-motion: reduce)");
  const stage = $("#stage"),
    stops = $("#stops"),
    chapter = $("#chapter"),
    task = $("#task"),
    drive = $("#drive"),
    advance = $("#advance");
  let demoTimer;
  let current = -1,
    progress = 0,
    auto = false,
    started = 0,
    from = 0,
    frame = 0,
    last = 0,
    road = 0;
  const full = () => document.body.classList.contains("expanded");
  const length = () => Math.max(1, $("#journey").offsetHeight - innerHeight);
  const jump = (i) => {
    stop();
    scrollTo({
      top: (length() * i) / 5,
      behavior: reduced.matches ? "instant" : "smooth",
    });
  };
  chapters.forEach((c, i) => {
    const b = document.createElement("button");
    b.textContent = c[1];
    b.onclick = () => jump(i);
    b.setAttribute("aria-label", "Show " + c[1]);
    stops.append(b);
  });
  function cue() {
    stage.dataset.cue =
      current >= 0 && state.tab === chapters[current][0]
        ? chapters[current][0]
        : "";
  }
  function enter(i) {
    current = i;
    const [tab, label, title, body, action] = chapters[i];
    if (tab === "settings") state.group = "Look";
    if (state.tab !== tab || tab === "settings") go(tab, false);
    if (auto) demonstrate();
    chapter.innerHTML = `<small>0${i + 1} / ${label}</small><h2>${title}</h2><p>${body}</p>`;
    task.textContent = action + "   ↗";
    cue();
    advance.textContent = i === 5 ? "Start again ↑" : "Scroll to drive ↓";
    [...stops.children].forEach((b, k) =>
      b.setAttribute("aria-current", k === i),
    );
    if (!reduced.matches)
      chapter.animate(
        [
          { opacity: 0.1, transform: "translateY(10px)" },
          { opacity: 1, transform: "none" },
        ],
        { duration: 230, easing: "ease-out" },
      );
  }
  // Auto mode demonstrates the controls without overwriting saved styles or interrupting local playback.
  function demonstrate() {
    clearTimeout(demoTimer);
    demoTimer = setTimeout(() => {
      if (!auto || dialog.open || state.tab !== chapters[current][0]) return;
      if (current === 0) adjust("speed", state.speed > 90 ? 62 : 96);
      if (current === 1 && !state.auto && !isLocal())
        connect((state.device + 1) % devices.length);
      if (current === 2 && !state.route && state.gps)
        $('[data-destination="Coffee"]').click();
      if (current === 3 && !isLocal() && !state.playing) tune(1);
      if (current === 4 && !state.query) {
        state.query = "Trip";
        render();
        demoTimer = setTimeout(() => {
          if (auto && state.tab === "apps") {
            state.query = "";
            render();
          }
        }, 2700);
      }
      cue();
    }, 1800);
  }
  function stop() {
    clearTimeout(demoTimer);
    auto = false;
    drive.textContent = "▷  Play tour";
    drive.setAttribute("aria-pressed", "false");
  }
  function sync() {
    progress = Math.max(0, Math.min(1, scrollY / length()));
    const next = Math.round(progress * 5);
    if (!full() && current !== next) enter(next);
    stops.style.setProperty("--progress", progress);
    draw();
  }
  task.onclick = () => {
    stop();
    chapters[current][5]();
    cue();
  };
  advance.onclick = () => jump((current + 1) % 6);
  drive.onclick = () => {
    if (auto) return stop();
    if (progress > 0.98) {
      scrollTo(0, 0);
      sync();
    }
    started = performance.now();
    from = progress;
    auto = true;
    if (state.tab !== chapters[current][0]) enter(current);
    else demonstrate();
    drive.textContent = "Ⅱ  Pause";
    drive.setAttribute("aria-pressed", "true");
    schedule();
  };
  for (const event of ["wheel", "touchstart", "keydown", "pointerdown"])
    addEventListener(
      event,
      (e) => {
        if (auto && !drive.contains(e.target)) stop();
      },
      { passive: true },
    );
  addEventListener("scroll", sync, { passive: true });
  addEventListener("resize", () => {
    size();
    sync();
  });
  document.addEventListener("visibilitychange", () => {
    if (document.hidden) stop();
    else schedule();
  });
  // Paint the sky and ridgelines once per change of scene. Only the lane markings
  // need to move at cruising speed.
  const canvas = $("#pass"),
    ctx = canvas.getContext("2d");
  const scene = document.createElement("canvas"),
    g = scene.getContext("2d");
  let w,
    h,
    dpr,
    cache = -1;
  function size() {
    dpr = Math.min(1.5, devicePixelRatio);
    w = innerWidth;
    h = innerHeight;
    canvas.width = scene.width = Math.round(w * dpr);
    canvas.height = scene.height = Math.round(h * dpr);
    g.scale(dpr, dpr);
    ctx.scale(dpr, dpr);
    cache = -1;
  }
  function scenery(p) {
    const sky = g.createLinearGradient(0, 0, 0, h * 0.8);
    sky.addColorStop(0, "#071424");
    sky.addColorStop(0.55, `hsl(${210 + 32 * p} 35% ${26 - 10 * p}%)`);
    sky.addColorStop(1, `hsl(${20 + 170 * p} 67% ${69 - 32 * p}%)`);
    g.fillStyle = sky;
    g.fillRect(0, 0, w, h);
    for (let i = 1; i < 175; i++) {
      g.fillStyle = `rgba(217,246,255,${(i % 7) / 15})`;
      g.fillRect((i * 81.28) % w, (i * i * 59.61) % (h * 0.53), 1.3, 1.3);
    }
    const x = w * (0.26 + p * 0.48),
      y = h * (0.65 - 0.4 * p),
      r = Math.min(w, h) * 0.057;
    const glow = g.createRadialGradient(x, y, 0, x, y, r * 5);
    glow.addColorStop(0, "#ffdeb78c");
    glow.addColorStop(1, "#ffdeb700");
    g.fillStyle = glow;
    g.fillRect(x - 5 * r, y - 5 * r, r * 10, r * 10);
    g.fillStyle = "#ffe9ca";
    g.beginPath();
    g.arc(x, y, r, 0, Math.PI * 2);
    g.fill();
    ["#536175", "#344659", "#1a3042", "#0b1c29"].forEach((color, k) => {
      g.fillStyle = color;
      g.beginPath();
      g.moveTo(0, h);
      for (let i = 0; i <= w + 3; i += 3) {
        const u = i / w + p * 0.06 * (k + 1) + k * 1.91;
        const a =
          Math.sin(u * 13) * 0.055 +
          Math.cos(u * 37) * 0.019 +
          Math.sin(u * 81) * 0.009 +
          Math.cos(u * 171) * 0.004 +
          Math.sin(u * 514) * 0.002;
        g.lineTo(i, h * (0.71 + 0.033 * k + a - 0.14 * Math.abs(i / w - 0.43)));
      }
      g.lineTo(w, h);
      g.closePath();
      g.fill();
    });
    g.fillStyle = "#08121d";
    g.fillRect(0, h * 0.83, w, h * 0.17);
    g.beginPath();
    g.moveTo(0.43 * w, 0.83 * h);
    g.lineTo(-w * 0.2, h);
    g.lineTo(w, h);
    g.fillStyle = "#141f29";
    g.fill();
  }
  function draw() {
    if (full() || document.hidden) return;
    const key = Math.round(progress * 180);
    if (key !== cache) {
      scenery(key / 180);
      cache = key;
    }
    ctx.drawImage(scene, 0, 0, w, h);
    for (const lane of [-0.55, -0.28, 0.05, 0.45]) {
      ctx.beginPath();
      ctx.moveTo(0.43 * w, 0.83 * h);
      ctx.lineTo((0.43 + lane) * w, h);
      ctx.lineWidth = lane === -0.55 || lane === 0.45 ? 2 : 3;
      ctx.strokeStyle = "#8eb7c339";
      ctx.setLineDash(lane === -0.55 || lane === 0.45 ? [] : [24, 42]);
      ctx.lineDashOffset = -road;
      ctx.stroke();
    }
  }
  function schedule() {
    if (!frame && !document.hidden) frame = requestAnimationFrame(tick);
  }
  function tick(t) {
    frame = 0;
    if (auto && full()) stop();
    if (auto) {
      const fraction = from + (t - started) / 42000;
      const next = reduced.matches ? Math.round(fraction * 5) / 5 : fraction;
      scrollTo(0, Math.min(1, next) * length());
      if (fraction >= 1) stop();
    }
    if (!reduced.matches && !full() && state.speed && t - last > 40) {
      road = (road + Math.min(80, t - last) * state.speed * 0.00055) % 66;
      last = t;
      draw();
    }
    if (auto || (!reduced.matches && !full() && state.speed)) schedule();
  }
  document.addEventListener("click", schedule);
  document.addEventListener("input", schedule);
  document.addEventListener("keyup", schedule);
  size();
  sync();
  schedule();
})();
