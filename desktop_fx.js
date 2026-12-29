// SaveNook Desktop v3.5.0 Visual Effects Engine:
// 1. Live GPU Canvas Animated Themes (Starfall, Aurora, Synthwave, Embers, Deep Ocean)
// 2. Multi-color Artwork Palette Extractor (zero red flash!) + Pause-Aware Live Cover Flow
// 3. 4 Customizable Seekbar Styles (Sleek, SoundCloud Waveform, Squiggly, Slim)
// 4. Interactive Draggable Fast-Scrollbar for Library
// 5. Idle-aware 60 FPS loop (0 DOM writes when paused on static themes) + 64-entry LRU caches
window.SaveNookFX = (() => {
  const MAX_CACHE = 64;
  const paletteCache = new Map();
  const waveCache = new Map();
  const NEUTRAL_DARK = { c1: "10,10,16", c2: "14,14,22", c3: "10,10,16" };
  let curCover = { ...NEUTRAL_DARK };
  let flowPhase = 0;
  let studioFlowPhase = 0;
  let themePhase = 0;
  let squigPhase = 0;
  let squigAmp = 0;
  let studioSquigAmp = 1;
  let lastTs = performance.now();
  let animKind = "";
  let themeAccent = "#e5383b";
  let themeBg = "#141418";
  let reducedMotion = false;
  let studioPreviewPlaying = true;
  let needsCssInit = true;
  let needsSeekRedraw = true;
  let lastSeekKey = "";

  function lruSet(map, key, val) {
    if (map.has(key)) map.delete(key);
    map.set(key, val);
    while (map.size > MAX_CACHE) {
      const oldest = map.keys().next().value;
      map.delete(oldest);
    }
  }

  function rgbToHsv(r, g, b) {
    r /= 255; g /= 255; b /= 255;
    const mx = Math.max(r, g, b), mn = Math.min(r, g, b), d = mx - mn;
    let h = 0;
    if (d > 0) {
      if (mx === r) h = ((g - b) / d) % 6;
      else if (mx === g) h = (b - r) / d + 2;
      else h = (r - g) / d + 4;
      h = (h * 60 + 360) % 360;
    }
    return [h, mx === 0 ? 0 : d / mx, mx];
  }

  function hsvToRgb(h, s, v) {
    const c = v * s, x = c * (1 - Math.abs(((h / 60) % 2) - 1)), m = v - c;
    let r = 0, g = 0, b = 0;
    if (h < 60) [r, g, b] = [c, x, 0];
    else if (h < 120) [r, g, b] = [x, c, 0];
    else if (h < 180) [r, g, b] = [0, c, x];
    else if (h < 240) [r, g, b] = [0, x, c];
    else if (h < 300) [r, g, b] = [x, 0, c];
    else [r, g, b] = [c, 0, x];
    return [Math.round((r + m) * 255), Math.round((g + m) * 255), Math.round((b + m) * 255)];
  }

  function hexToRgbStr(hex) {
    const h = String(hex || "#e5383b").replace("#", "");
    if (h.length !== 6) return "229,56,59";
    return `${parseInt(h.slice(0, 2), 16)},${parseInt(h.slice(2, 4), 16)},${parseInt(h.slice(4, 6), 16)}`;
  }

  function applyCoverVars(pal) {
    curCover = pal;
    const r = document.documentElement.style;
    r.setProperty("--cov-c1", pal.c1);
    r.setProperty("--cov-c2", pal.c2);
    r.setProperty("--cov-c3", pal.c3);
  }

  function applyFlowVars(ph) {
    const r = document.documentElement.style;
    const x1 = 26 + 24 * Math.cos(ph * 0.9);
    const y1 = 26 + 18 * Math.sin(ph * 0.7);
    const x2 = 74 + 22 * Math.sin(ph * 0.8 + 1.4);
    const y2 = 68 + 20 * Math.cos(ph * 0.65 + 0.8);
    r.setProperty("--fx1", x1.toFixed(1) + "%");
    r.setProperty("--fy1", y1.toFixed(1) + "%");
    r.setProperty("--fx2", x2.toFixed(1) + "%");
    r.setProperty("--fy2", y2.toFixed(1) + "%");
  }

  let extractSeq = 0;

  function extractCoverPalette(imgUrl, fallbackAccent, fallbackAccent2, onDone) {
    const seq = ++extractSeq;
    const fb = {
      c1: hexToRgbStr(fallbackAccent),
      c2: hexToRgbStr(fallbackAccent2 || "#6366f1"),
      c3: "14,14,22",
    };
    if (!imgUrl) {
      applyCoverVars(fb);
      if (onDone) onDone(fb);
      return;
    }
    if (paletteCache.has(imgUrl)) {
      const p = paletteCache.get(imgUrl);
      lruSet(paletteCache, imgUrl, p);
      applyCoverVars(p);
      if (onDone) onDone(p);
      return;
    }
    // Start cleanly from dark neutral (never flash bright red while image decodes!)
    applyCoverVars(NEUTRAL_DARK);
    const img = new Image();
    img.crossOrigin = "anonymous";
    img.onload = () => {
      if (seq !== extractSeq) return;
      try {
        const cv = document.createElement("canvas");
        cv.width = 28; cv.height = 28;
        const ctx = cv.getContext("2d");
        ctx.drawImage(img, 0, 0, 28, 28);
        const d = ctx.getImageData(0, 0, 28, 28).data;
        const cnt = new Int32Array(12), sc = new Float32Array(12);
        const rs = new Float32Array(12), gs = new Float32Array(12), bs = new Float32Array(12);
        for (let i = 0; i < d.length; i += 4) {
          const r = d[i], g = d[i + 1], b = d[i + 2];
          const [h, s, v] = rgbToHsv(r, g, b);
          if (v >= 0.18 && v <= 0.95 && s >= 0.18) {
            const bk = Math.min(11, Math.floor(h / 30));
            cnt[bk]++;
            sc[bk] += s * 1.6 + (1 - Math.abs(v - 0.56));
            rs[bk] += r; gs[bk] += g; bs[bk] += b;
          }
        }
        const ranked = Array.from({ length: 12 }, (_, i) => i)
          .filter(i => cnt[i] > 0)
          .sort((a, b) => sc[b] - sc[a]);
        if (!ranked.length) {
          lruSet(paletteCache, imgUrl, fb);
          applyCoverVars(fb);
          if (onDone) onDone(fb);
          return;
        }
        const normBucket = (b) => {
          const [h, s, v] = rgbToHsv(rs[b] / cnt[b], gs[b] / cnt[b], bs[b] / cnt[b]);
          return hsvToRgb(h, Math.max(0.45, Math.min(0.88, s)), Math.max(0.42, Math.min(0.80, v)));
        };
        const rgb1 = normBucket(ranked[0]);
        const b2 = ranked.slice(1).find(b => Math.min(Math.abs(b - ranked[0]), 12 - Math.abs(b - ranked[0])) >= 2) ?? ranked[1];
        let rgb2;
        if (b2 !== undefined) {
          rgb2 = normBucket(b2);
        } else {
          const [h, s, v] = rgbToHsv(rgb1[0], rgb1[1], rgb1[2]);
          rgb2 = hsvToRgb((h + 38) % 360, s, Math.max(0.32, Math.min(0.72, v * 0.85)));
        }
        const rgb3 = [
          Math.round(rgb1[0] * 0.28 + 10 * 0.72),
          Math.round(rgb1[1] * 0.28 + 10 * 0.72),
          Math.round(rgb1[2] * 0.28 + 18 * 0.72),
        ];
        const res = { c1: rgb1.join(","), c2: rgb2.join(","), c3: rgb3.join(",") };
        lruSet(paletteCache, imgUrl, res);
        applyCoverVars(res);
        if (onDone) onDone(res);
      } catch (_) {
        applyCoverVars(fb);
        if (onDone) onDone(fb);
      }
    };
    img.onerror = () => {
      if (seq !== extractSeq) return;
      applyCoverVars(fb);
      if (onDone) onDone(fb);
    };
    img.src = imgUrl;
  }

  function placeholderWave(seedId, n = 56) {
    let h = 1337;
    const s = String(seedId || "savenook");
    for (let i = 0; i < s.length; i++) h = (Math.imul(h, 31) + s.charCodeAt(i)) >>> 0;
    const out = [];
    for (let i = 0; i < n; i++) {
      h = (Math.imul(h, 1664525) + 1013904223) >>> 0;
      const rnd = (h & 0xffff) / 65535;
      const env = Math.max(0.28, Math.sin((i / n) * Math.PI));
      out.push(Math.max(0.16, Math.min(0.96, 0.22 + rnd * 0.68 * env)));
    }
    return out;
  }

  async function loadWaveform(itemId, onReady) {
    if (!itemId) return placeholderWave("demo");
    if (waveCache.has(itemId)) {
      const w = waveCache.get(itemId);
      lruSet(waveCache, itemId, w);
      needsSeekRedraw = true;
      if (onReady) onReady(w);
      return w;
    }
    const ph = placeholderWave(itemId);
    needsSeekRedraw = true;
    if (onReady) onReady(ph);
    try {
      const r = await fetch(`/api/waveform/${encodeURIComponent(itemId)}`);
      if (r.ok) {
        const d = await r.json();
        if (d.bars && d.bars.length >= 16) {
          lruSet(waveCache, itemId, d.bars);
          needsSeekRedraw = true;
          if (onReady) onReady(d.bars);
          return d.bars;
        }
      }
    } catch (_) {}
    return ph;
  }

  function getCachedWave(itemId) {
    if (!itemId) return placeholderWave("demo");
    return waveCache.get(itemId) || placeholderWave(itemId);
  }

  function drawSeekCanvas(cv, opts) {
    if (!cv) return;
    const rect = cv.getBoundingClientRect();
    if (rect.width < 8 || rect.height < 8) return;
    const w = Math.round(rect.width);
    const h = Math.round(rect.height);
    const dpr = Math.min(2, window.devicePixelRatio || 1);
    if (cv.width !== Math.round(w * dpr) || cv.height !== Math.round(h * dpr)) {
      cv.width = Math.round(w * dpr);
      cv.height = Math.round(h * dpr);
    }
    const ctx = cv.getContext("2d");
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, w, h);

    const style = opts.style || "sleek";
    const frac = Math.max(0, Math.min(1, Number(opts.frac || 0)));
    const accent = opts.accent || themeAccent;
    const inactive = opts.inactive || "rgba(255,255,255,0.22)";
    const dragging = !!opts.dragging;
    const square = !!opts.square;
    const cy = h / 2;

    if (style === "waveform") {
      const bars = (opts.bars && opts.bars.length) ? opts.bars : placeholderWave("demo", 56);
      const n = bars.length;
      const gap = Math.max(1.5, (w / n) * 0.34);
      const bw = Math.max(2, (w - gap * (n - 1)) / n);
      const maxH = h * 0.88;
      const splitX = w * frac;
      for (let i = 0; i < n; i++) {
        const bx = i * (bw + gap);
        const bh = Math.max(3, bars[i] * maxH);
        const played = bx + bw * 0.5 <= splitX;
        const isCursor = dragging && Math.abs((bx + bw * 0.5) - splitX) <= (bw + gap) * 0.7;
        ctx.fillStyle = isCursor ? "#ffffff" : (played ? accent : inactive);
        if (square) {
          ctx.fillRect(bx, cy - bh / 2, bw, bh);
        } else {
          ctx.beginPath();
          ctx.roundRect(bx, cy - bh / 2, bw, bh, bw / 2);
          ctx.fill();
        }
      }
      if (dragging) {
        ctx.strokeStyle = "#ffffff";
        ctx.lineWidth = 2;
        ctx.beginPath();
        ctx.moveTo(splitX, 2);
        ctx.lineTo(splitX, h - 2);
        ctx.stroke();
      }
    } else if (style === "squiggly") {
      const pad = 8;
      const startX = pad, endX = Math.max(startX + 1, w - pad);
      const thumbX = startX + (endX - startX) * frac;
      const sw = opts.slim ? 2.8 : 3.6;
      if (endX - thumbX > 1) {
        ctx.strokeStyle = inactive;
        ctx.lineWidth = sw;
        ctx.lineCap = square ? "butt" : "round";
        ctx.beginPath();
        ctx.moveTo(thumbX, cy);
        ctx.lineTo(endX, cy);
        ctx.stroke();
      }
      if (thumbX - startX > 2) {
        ctx.strokeStyle = accent;
        ctx.lineWidth = sw;
        ctx.lineCap = square ? "butt" : "round";
        ctx.beginPath();
        const waveLen = opts.slim ? 16 : 22;
        const amp = (opts.slim ? 2.6 : 4.2) * (opts.amp ?? squigAmp);
        for (let x = startX; x <= thumbX; x += 2.5) {
          const y = cy + Math.sin((x / waveLen) * Math.PI * 2 - squigPhase) * amp;
          if (x === startX) ctx.moveTo(x, y);
          else ctx.lineTo(x, y);
        }
        ctx.stroke();
      }
      const ph = dragging ? (opts.slim ? 13 : 18) : (opts.slim ? 10 : 14);
      const pw = opts.slim ? 3.5 : 4.5;
      ctx.fillStyle = "#ffffff";
      if (square) {
        ctx.fillRect(thumbX - pw / 2, cy - ph / 2, pw, ph);
      } else {
        ctx.beginPath();
        ctx.roundRect(thumbX - pw / 2, cy - ph / 2, pw, ph, pw / 2);
        ctx.fill();
      }
    } else if (style === "slim") {
      const th = dragging ? (opts.slim ? 6 : 8) : (opts.slim ? 3.5 : 4.5);
      ctx.fillStyle = inactive;
      if (square) {
        ctx.fillRect(0, cy - th / 2, w, th);
      } else {
        ctx.beginPath();
        ctx.roundRect(0, cy - th / 2, w, th, th / 2);
        ctx.fill();
      }
      const aw = w * frac;
      if (aw > 1) {
        ctx.fillStyle = accent;
        if (square) {
          ctx.fillRect(0, cy - th / 2, aw, th);
        } else {
          ctx.beginPath();
          ctx.roundRect(0, cy - th / 2, aw, th, th / 2);
          ctx.fill();
        }
      }
      if (dragging) {
        ctx.fillStyle = "#ffffff";
        const cx = Math.max(5, Math.min(w - 5, aw));
        const r = opts.slim ? 5 : 6.5;
        if (square) {
          ctx.fillRect(cx - r / 2, cy - r, r, r * 2);
        } else {
          ctx.beginPath();
          ctx.arc(cx, cy, r, 0, Math.PI * 2);
          ctx.fill();
        }
      }
    }
  }

  function bindCanvasScrub(cv, onInputFrac, onCommitFrac) {
    if (!cv || cv._boundScrub) return;
    cv._boundScrub = true;
    let dragging = false;
    const calc = (e) => {
      const rect = cv.getBoundingClientRect();
      return Math.max(0, Math.min(1, (e.clientX - rect.left) / Math.max(1, rect.width)));
    };
    cv.addEventListener("pointerdown", (e) => {
      dragging = true;
      cv._dragging = true;
      needsSeekRedraw = true;
      cv.setPointerCapture(e.pointerId);
      onInputFrac(calc(e));
    });
    cv.addEventListener("pointermove", (e) => {
      if (!dragging) return;
      needsSeekRedraw = true;
      onInputFrac(calc(e));
    });
    const finish = (e) => {
      if (!dragging) return;
      dragging = false;
      cv._dragging = false;
      needsSeekRedraw = true;
      onCommitFrac(calc(e));
    };
    cv.addEventListener("pointerup", finish);
    cv.addEventListener("pointercancel", finish);
  }

  function drawThemeCanvas(cv, kind, phase) {
    if (!cv || !kind) return;
    const w = cv.clientWidth || window.innerWidth;
    const h = cv.clientHeight || window.innerHeight;
    if (w < 8 || h < 8) return;
    const dpr = Math.min(1.5, window.devicePixelRatio || 1);
    const cw = Math.max(10, Math.round(w * dpr));
    const ch = Math.max(10, Math.round(h * dpr));
    if (cv.width !== cw || cv.height !== ch) { cv.width = cw; cv.height = ch; }
    const ctx = cv.getContext("2d");
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.fillStyle = themeBg;
    ctx.fillRect(0, 0, w, h);

    if (kind === "starfall") {
      const g = ctx.createLinearGradient(0, 0, 0, h);
      g.addColorStop(0, "#050816"); g.addColorStop(0.55, "#0b132b"); g.addColorStop(1, "#070b18");
      ctx.fillStyle = g; ctx.fillRect(0, 0, w, h);
      for (let i = 0; i < 48; i++) {
        const sx = ((i * 73) % 97) / 97 * w;
        const sy = ((i * 41) % 89) / 89 * h;
        const tw = 0.32 + 0.68 * ((Math.sin(phase * (1.2 + (i % 5) * 0.35) + i * 1.7) + 1) * 0.5);
        ctx.fillStyle = i % 4 === 0 ? `rgba(96,165,250,${(tw * 0.85).toFixed(3)})` : `rgba(255,255,255,${(tw * 0.72).toFixed(3)})`;
        ctx.beginPath(); ctx.arc(sx, sy, 1 + (i % 3) * 0.65, 0, Math.PI * 2); ctx.fill();
      }
      for (let m = 0; m < 4; m++) {
        const cyc = (phase * 0.22 + m * 0.27) % 1;
        if (cyc < 0.42) {
          const prog = cyc / 0.42;
          const sx = w * (0.28 + m * 0.21), sy = h * (0.04 + (m % 2) * 0.16);
          const dx = -w * 0.45, dy = h * 0.36;
          const hx = sx + dx * prog, hy = sy + dy * prog;
          const tf = Math.max(0, prog - 0.16);
          const tx = sx + dx * tf, ty = sy + dy * tf;
          const a = Math.sin(prog * Math.PI) * 0.88;
          const lg = ctx.createLinearGradient(tx, ty, hx, hy);
          lg.addColorStop(0, "rgba(96,165,250,0)");
          lg.addColorStop(0.7, `rgba(96,165,250,${a.toFixed(3)})`);
          lg.addColorStop(1, `rgba(255,255,255,${a.toFixed(3)})`);
          ctx.strokeStyle = lg; ctx.lineWidth = 2.2; ctx.lineCap = "round";
          ctx.beginPath(); ctx.moveTo(tx, ty); ctx.lineTo(hx, hy); ctx.stroke();
          ctx.fillStyle = `rgba(255,255,255,${a.toFixed(3)})`;
          ctx.beginPath(); ctx.arc(hx, hy, 2.4, 0, Math.PI * 2); ctx.fill();
        }
      }
    } else if (kind === "aurora") {
      const blobs = [
        [w * (0.30 + 0.26 * Math.sin(phase * 0.45)), h * (0.24 + 0.10 * Math.cos(phase * 0.38)), Math.max(w, h) * 0.56, "16,185,129", 0.30],
        [w * (0.72 + 0.22 * Math.cos(phase * 0.40 + 1.2)), h * (0.38 + 0.14 * Math.sin(phase * 0.33 + 0.7)), Math.max(w, h) * 0.54, "139,92,246", 0.27],
        [w * (0.50 + 0.28 * Math.sin(phase * 0.35 + 2.4)), h * (0.72 + 0.12 * Math.cos(phase * 0.28)), Math.max(w, h) * 0.50, "45,212,191", 0.22],
      ];
      for (const [bx, by, rad, rgb, al] of blobs) {
        const rg = ctx.createRadialGradient(bx, by, 0, bx, by, rad);
        rg.addColorStop(0, `rgba(${rgb},${al})`); rg.addColorStop(1, `rgba(${rgb},0)`);
        ctx.fillStyle = rg; ctx.fillRect(0, 0, w, h);
      }
    } else if (kind === "synthwave") {
      const blobs = [
        [w * (0.24 + 0.24 * Math.cos(phase * 0.50)), h * (0.26 + 0.18 * Math.sin(phase * 0.42)), Math.max(w, h) * 0.52, "232,121,249", 0.28],
        [w * (0.78 + 0.20 * Math.sin(phase * 0.44 + 1.6)), h * (0.72 + 0.18 * Math.cos(phase * 0.48)), Math.max(w, h) * 0.50, "56,189,248", 0.26],
      ];
      for (const [bx, by, rad, rgb, al] of blobs) {
        const rg = ctx.createRadialGradient(bx, by, 0, bx, by, rad);
        rg.addColorStop(0, `rgba(${rgb},${al})`); rg.addColorStop(1, `rgba(${rgb},0)`);
        ctx.fillStyle = rg; ctx.fillRect(0, 0, w, h);
      }
    } else if (kind === "embers") {
      const g = ctx.createLinearGradient(0, 0, 0, h);
      g.addColorStop(0, "#140b09"); g.addColorStop(0.6, "#1e0f0b"); g.addColorStop(1, "#2b120b");
      ctx.fillStyle = g; ctx.fillRect(0, 0, w, h);
      const hg = ctx.createRadialGradient(w * 0.5, h * 1.02, 0, w * 0.5, h * 1.02, Math.max(w, h) * 0.58);
      hg.addColorStop(0, "rgba(234,88,12,0.28)"); hg.addColorStop(1, "rgba(234,88,12,0)");
      ctx.fillStyle = hg; ctx.fillRect(0, 0, w, h);
      for (let i = 0; i < 28; i++) {
        const sp = 0.08 + (i % 5) * 0.024;
        const prog = (phase * sp + i * 0.17) % 1;
        const ex = (((i * 59) % 97) / 97) * w + Math.sin(phase * 1.1 + i * 1.9) * 20;
        const ey = h * (1.04 - prog * 1.08);
        const a = Math.sin(prog * Math.PI) * 0.85;
        const r = 1.6 + (i % 3) * 0.8;
        const rgb = i % 3 === 0 ? "253,224,71" : "251,146,60";
        ctx.fillStyle = `rgba(${rgb},${(a * 0.35).toFixed(3)})`;
        ctx.beginPath(); ctx.arc(ex, ey, r * 2.8, 0, Math.PI * 2); ctx.fill();
        ctx.fillStyle = `rgba(${rgb},${a.toFixed(3)})`;
        ctx.beginPath(); ctx.arc(ex, ey, r, 0, Math.PI * 2); ctx.fill();
      }
    } else if (kind === "deep_ocean") {
      const blobs = [
        [w * (0.25 + 0.24 * Math.sin(phase * 0.40)), h * (0.20 + 0.15 * Math.cos(phase * 0.34)), Math.max(w, h) * 0.54, "34,211,238", 0.22],
        [w * (0.75 + 0.22 * Math.cos(phase * 0.34 + 2.0)), h * (0.68 + 0.18 * Math.sin(phase * 0.28)), Math.max(w, h) * 0.58, "2,132,199", 0.26],
      ];
      for (const [bx, by, rad, rgb, al] of blobs) {
        const rg = ctx.createRadialGradient(bx, by, 0, bx, by, rad);
        rg.addColorStop(0, `rgba(${rgb},${al})`); rg.addColorStop(1, `rgba(${rgb},0)`);
        ctx.fillStyle = rg; ctx.fillRect(0, 0, w, h);
      }
    }
  }

  function paintStaticThemeCanvases() {
    if (!animKind) return;
    const cv = document.getElementById("themeBgCanvas");
    if (cv) drawThemeCanvas(cv, animKind, themePhase);
    const pcv = document.getElementById("studioThemeCv");
    if (pcv) drawThemeCanvas(pcv, animKind, themePhase);
    const plcv = document.getElementById("playerThemeCv");
    if (plcv && !plcv.classList.contains("hidden")) drawThemeCanvas(plcv, animKind, themePhase);
  }

  function setThemeConfig(pal, redMotion) {
    animKind = pal && pal.animated ? (pal.anim_kind || "") : "";
    themeAccent = (pal && pal.accent) || "#e5383b";
    themeBg = (pal && pal.bg) || "#141418";
    reducedMotion = !!redMotion;
    needsSeekRedraw = true;
    const cv = document.getElementById("themeBgCanvas");
    if (cv) {
      cv.classList.toggle("hidden", !animKind);
    }
    paintStaticThemeCanvases();
  }

  function requestRedraw() {
    needsSeekRedraw = true;
    paintStaticThemeCanvases();
  }

  function startLoop(getStateFn) {
    applyCoverVars(NEUTRAL_DARK);
    applyFlowVars(0);
    needsCssInit = false;

    function tick(now) {
      const dt = Math.min(0.08, Math.max(0, (now - lastTs) / 1000));
      lastTs = now;
      if (!document.hidden && getStateFn) {
        const st = getStateFn();
        const red = !!st.reducedMotion;
        const studioOpen = !!st.studioOpen;

        // 1. Live Animated Theme Canvases (only animate when enabled & not reducedMotion)
        if (animKind && !red) {
          themePhase = (themePhase + dt * 0.65) % 628;
          const cv = document.getElementById("themeBgCanvas");
          if (cv) drawThemeCanvas(cv, animKind, themePhase);
          if (studioOpen) {
            const pcv = document.getElementById("studioThemeCv");
            if (pcv) drawThemeCanvas(pcv, animKind, themePhase);
          }
          if (st.playerThemeVisible) {
            const plcv = document.getElementById("playerThemeCv");
            if (plcv) drawThemeCanvas(plcv, animKind, themePhase);
          }
        }

        // 2. Pause-aware Live Cover Flow — ZERO DOM writes when idle!
        const fm = st.flowMotion || "playing";
        const activePlay = studioOpen ? studioPreviewPlaying : !!st.isPlaying;
        const flowActive = !red && fm !== "off" && (fm === "always" || activePlay);
        if (flowActive) {
          if (studioOpen) {
            studioFlowPhase = (studioFlowPhase + dt * 0.55) % 628;
            applyFlowVars(studioFlowPhase);
          } else {
            flowPhase = (flowPhase + dt * 0.55) % 628;
            applyFlowVars(flowPhase);
          }
        } else if (needsCssInit) {
          applyFlowVars(flowPhase);
          needsCssInit = false;
        }

        // 3. Squiggly + Waveform canvas redraw ONLY when dirty or animating
        const targetAmp = st.isPlaying ? 1 : 0;
        const targetStudioAmp = studioPreviewPlaying ? 1 : 0;
        const prevAmp = squigAmp, prevStAmp = studioSquigAmp;
        squigAmp += (targetAmp - squigAmp) * Math.min(1, dt * 8);
        studioSquigAmp += (targetStudioAmp - studioSquigAmp) * Math.min(1, dt * 8);
        if (Math.abs(squigAmp - targetAmp) < 0.005) squigAmp = targetAmp;
        if (Math.abs(studioSquigAmp - targetStudioAmp) < 0.005) studioSquigAmp = targetStudioAmp;

        const ampMoving = Math.abs(squigAmp - prevAmp) > 0.0005 || (studioOpen && Math.abs(studioSquigAmp - prevStAmp) > 0.0005);
        const squigAnimating = !red && ((st.isPlaying && st.hasSquiggly) || (studioOpen && studioPreviewPlaying && st.studioHasSquiggly));
        if (squigAnimating) {
          squigPhase = (squigPhase + dt * 5.0) % 628;
        }
        const seekKey = `${st.seekSig || ""}|${studioOpen ? 1 : 0}`;
        if (needsSeekRedraw || squigAnimating || ampMoving || seekKey !== lastSeekKey) {
          lastSeekKey = seekKey;
          needsSeekRedraw = false;
          if (st.drawSeekbars) st.drawSeekbars(squigAmp, studioSquigAmp);
        }
      }
      requestAnimationFrame(tick);
    }
    requestAnimationFrame(tick);
  }

  // 4. Interactive Library Fast-Scrollbar
  function initLibraryScrollbar(pageEl, barEl, thumbEl, bubbleEl, getItemsFn) {
    if (!pageEl || !barEl || !thumbEl) return;
    let hideTimer = null;
    let dragging = false;

    const update = () => {
      if (!pageEl.classList.contains("active")) {
        barEl.classList.add("hidden");
        return;
      }
      const sh = pageEl.scrollHeight, ch = pageEl.clientHeight;
      if (sh <= ch + 72) {
        barEl.classList.add("hidden");
        return;
      }
      barEl.classList.remove("hidden");
      const ratio = ch / sh;
      const trackH = barEl.clientHeight || ch;
      const thumbH = Math.max(38, Math.min(96, ratio * trackH));
      const maxScroll = Math.max(1, sh - ch);
      const frac = Math.max(0, Math.min(1, pageEl.scrollTop / maxScroll));
      const ty = frac * (trackH - thumbH);
      thumbEl.style.height = thumbH + "px";
      thumbEl.style.transform = `translateY(${ty.toFixed(1)}px)`;
      if (dragging && bubbleEl) {
        const items = getItemsFn ? getItemsFn() : [];
        const idx = Math.min(Math.max(0, items.length - 1), Math.round(frac * Math.max(0, items.length - 1)));
        const it = items[idx];
        bubbleEl.textContent = it ? `${idx + 1} / ${items.length}` : `${Math.round(frac * 100)}%`;
        bubbleEl.style.transform = `translateY(${Math.max(0, ty).toFixed(1)}px)`;
      }
    };

    const bump = () => {
      barEl.classList.add("active");
      clearTimeout(hideTimer);
      if (!dragging) hideTimer = setTimeout(() => barEl.classList.remove("active"), 1300);
    };

    pageEl.addEventListener("scroll", () => { update(); bump(); }, { passive: true });
    window.addEventListener("resize", update);

    const scrollToClientY = (cy) => {
      const rect = barEl.getBoundingClientRect();
      const thumbH = thumbEl.offsetHeight || 44;
      const usable = Math.max(1, rect.height - thumbH);
      const frac = Math.max(0, Math.min(1, (cy - rect.top - thumbH / 2) / usable));
      pageEl.scrollTop = frac * Math.max(0, pageEl.scrollHeight - pageEl.clientHeight);
      update();
    };

    barEl.addEventListener("pointerdown", (e) => {
      dragging = true;
      barEl.classList.add("dragging", "active");
      barEl.setPointerCapture(e.pointerId);
      scrollToClientY(e.clientY);
    });
    barEl.addEventListener("pointermove", (e) => {
      if (dragging) scrollToClientY(e.clientY);
    });
    const endDrag = () => {
      if (!dragging) return;
      dragging = false;
      barEl.classList.remove("dragging");
      bump();
    };
    barEl.addEventListener("pointerup", endDrag);
    barEl.addEventListener("pointercancel", endDrag);

    return { update };
  }

  return {
    extractCoverPalette,
    loadWaveform,
    getCachedWave,
    placeholderWave,
    drawSeekCanvas,
    bindCanvasScrub,
    setThemeConfig,
    paintStaticThemeCanvases,
    requestRedraw,
    startLoop,
    initLibraryScrollbar,
    getCover: () => curCover,
    getStudioPlaying: () => studioPreviewPlaying,
    toggleStudioPlaying: () => {
      studioPreviewPlaying = !studioPreviewPlaying;
      needsSeekRedraw = true;
      return studioPreviewPlaying;
    },
  };
})();
