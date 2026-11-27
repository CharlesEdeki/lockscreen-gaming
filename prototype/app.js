"use strict";
// ---------- app/ArcadeApp: the catalog ----------
const catalog = new GameCatalog([
  { id: "stack",  title: "Stack",  hint: "Tap to drop. Line it up perfectly.",  create: () => new StackGame() },
  { id: "hop",    title: "Hop",    hint: "Tap to leap to the next planet.",     create: () => new HopGame() },
  { id: "dash",   title: "Dash",   hint: "Tap where to strike. Don't get hit.", create: () => new DashGame() },
  { id: "starfighter", title: "Starfighter", hint: "Drag to fly. Guns fire on their own.", create: () => new StarfighterGame() },
  { id: "circuit", title: "Circuit", hint: "Tap tiles to turn them. Light every lamp.", create: () => new CircuitGame() },
  { id: "tally",  title: "Tally",  hint: "Chain neighbours that add up to the target.", create: () => new TallyGame() },
  { id: "putt",   title: "Putt",   hint: "Pull back and let go to shoot.", create: () => new PuttGame() },
  { id: "snake",  title: "Snake",  hint: "Swipe to turn.",   classic: true, create: () => new SnakeGame() },
  { id: "bricks", title: "Bricks", hint: "Drag the paddle.", classic: true, create: () => new BricksGame() },
  { id: "dodge",  title: "Dodge",  hint: "Drag to dodge.",   classic: true, create: () => new DodgeGame() },
]);

// ---------- feature/lockscreen: GameView + LockGameActivity ----------
const $ = (id) => document.getElementById(id);
const cv = $("cv"), ctx = cv.getContext("2d");
let scale = 1, offX = 0, offY = 0, runner = null, gestures = null, info = null, paused = false, last = 0, clock = 0;
let lastGameId = localStorage.getItem("lsg.last_game");
const best = JSON.parse(localStorage.getItem("lsg.best") || "{}");

{
  const featured = document.createElement("optgroup"); featured.label = "New";
  const classic = document.createElement("optgroup"); classic.label = "Classic (not in the random rotation)";
  for (const g of catalog.games) (g.classic ? classic : featured).appendChild(new Option(g.title, g.id));
  $("pick").append(featured, classic);
}

function resize() {
  const dpr = window.devicePixelRatio || 1, r = cv.getBoundingClientRect();
  if (!r.width || !r.height) return;
  cv.width = Math.round(r.width * dpr); cv.height = Math.round(r.height * dpr);
  scale = fitScreen(cv.width, cv.height); // no letterbox: the game area grows to fill the device
  offX = 0; offY = 0;
  if (runner && runner.game.resize) runner.game.resize();
  $("sSize").textContent = `${Math.round(Screen.W)} × ${Math.round(Screen.H)} units (${Math.round(r.width)}×${Math.round(r.height)} px)`;
  if (runner) draw();
}
new ResizeObserver(() => { resize(); noteManualResize(); }).observe(cv);

// ---------- device shapes (prototype only) ----------
const phone = $("phone");
let applied = null; // the size we last set, to tell our changes from the user dragging the corner
function applyDevice() {
  const v = $("device").value;
  if (v === "custom") return;
  const [aw, ah] = v.split(",").map(Number);
  const maxW = Math.min(innerWidth - 40, 900), maxH = Math.min(innerHeight - 48, 760);
  const k = Math.min(maxW / aw, maxH / ah);
  applied = [Math.round(aw * k), Math.round(ah * k)];
  phone.style.width = applied[0] + "px"; phone.style.height = applied[1] + "px";
  phone.style.borderRadius = Math.min(applied[0], applied[1]) * 0.09 + "px";
  localStorage.setItem("lsg.device", v);
}
function noteManualResize() {
  if (!applied) return;
  const w = parseFloat(phone.style.width), h = parseFloat(phone.style.height);
  if (Math.abs(w - applied[0]) > 2 || Math.abs(h - applied[1]) > 2) { $("device").value = "custom"; applied = null; }
}
$("device").value = localStorage.getItem("lsg.device") || "9,19.5";
$("device").onchange = applyDevice;
addEventListener("resize", applyDevice);
applyDevice();

const FONT = "ui-monospace, Consolas, monospace";
const adapter = {
  clear(color) { ctx.globalAlpha = 1; ctx.fillStyle = color; ctx.fillRect(0, 0, Screen.W, Screen.H); },
  rect(x, y, w, h, color, alpha = 1) { ctx.globalAlpha = alpha; ctx.fillStyle = color; ctx.fillRect(x, y, w, h); ctx.globalAlpha = 1; },
  circle(x, y, r, color, alpha = 1) {
    ctx.globalAlpha = alpha; ctx.fillStyle = color; ctx.beginPath(); ctx.arc(x, y, Math.max(r, 0), 0, TAU); ctx.fill(); ctx.globalAlpha = 1;
  },
  ring(x, y, r, color, alpha = 1, width = 1) {
    ctx.globalAlpha = alpha; ctx.strokeStyle = color; ctx.lineWidth = width;
    ctx.beginPath(); ctx.arc(x, y, Math.max(r, 0), 0, TAU); ctx.stroke(); ctx.globalAlpha = 1;
  },
  /** Filled polygon from a flat [x0, y0, x1, y1, ...] list. */
  poly(pts, color, alpha = 1) {
    ctx.globalAlpha = alpha; ctx.fillStyle = color; ctx.beginPath(); ctx.moveTo(pts[0], pts[1]);
    for (let k = 2; k < pts.length; k += 2) ctx.lineTo(pts[k], pts[k + 1]);
    ctx.closePath(); ctx.fill(); ctx.globalAlpha = 1;
  },
  line(x1, y1, x2, y2, color, alpha = 1, width = 1) {
    ctx.globalAlpha = alpha; ctx.strokeStyle = color; ctx.lineWidth = width; ctx.lineCap = "round";
    ctx.beginPath(); ctx.moveTo(x1, y1); ctx.lineTo(x2, y2); ctx.stroke(); ctx.globalAlpha = 1;
  },
  /** Draw in a local frame: origin at (x, y), rotated by angle (radians), scaled by s. Pair with pop(). */
  push(x, y, angle = 0, s = 1) { ctx.save(); ctx.translate(x, y); if (angle) ctx.rotate(angle); if (s !== 1) ctx.scale(s, s); },
  pop() { ctx.restore(); },
  text(s, x, y, size, color, align = "center", alpha = 1) {
    ctx.globalAlpha = alpha; ctx.fillStyle = color; ctx.font = `bold ${size}px ${FONT}`;
    ctx.textAlign = align; ctx.textBaseline = "middle"; ctx.fillText(s, x, y); ctx.globalAlpha = 1;
  },
};

function drawOverlay() {
  const c = adapter, g = runner.game, W = Screen.W, M = Screen.H / 2 - 160, pulse = 0.55 + 0.45 * Math.sin(clock * 5);
  if (runner.waiting) {
    c.rect(0, 0, W, Screen.H, "#000", 0.45);
    c.text(info.title.toUpperCase(), W / 2, M + 118, 26, Palette.FG);
    c.text(info.hint, W / 2, M + 142, 8, Palette.FG, "center", 0.75);
    c.text("TAP TO START", W / 2, M + 232, 12, Palette.FG, "center", pulse);
    if (best[info.id]) c.text(`BEST ${best[info.id]}`, W / 2, M + 252, 9, Palette.GOLD, "center", 0.8);
    return;
  }
  if (g.status === Status.OVER) {
    const t = Math.min(1, runner.overTime / 0.25);
    c.rect(0, 0, W, Screen.H, "#000", 0.55 * t);
    c.text("GAME OVER", W / 2, M + 108, 12, Palette.FG, "center", 0.7 * t);
    c.text(String(g.score), W / 2, M + 150, 46, Palette.FG, "center", t);
    if (runner.newBest) c.text("NEW BEST!", W / 2, M + 186, 12, Palette.GOLD, "center", t * (0.6 + 0.4 * Math.sin(clock * 8)));
    else c.text(`BEST ${best[info.id] || 0}`, W / 2, M + 186, 10, Palette.GOLD, "center", 0.8 * t);
    if (runner.retryReady) c.text("tap to retry", W / 2, M + 236, 10, Palette.FG, "center", pulse);
    return;
  }
  c.text(String(g.score), W / 2, 40, 28, Palette.FG, "center", 0.85);
}

function draw() {
  ctx.setTransform(1, 0, 0, 1, 0, 0);
  ctx.fillStyle = "#000"; ctx.fillRect(0, 0, cv.width, cv.height);
  if (!runner) return;
  const s = runner.shakeAmt, sx = (Math.random() * 2 - 1) * s, sy = (Math.random() * 2 - 1) * s;
  ctx.setTransform(scale, 0, 0, scale, offX, offY);
  ctx.save(); ctx.beginPath(); ctx.rect(0, 0, Screen.W, Screen.H); ctx.clip();
  ctx.save(); ctx.translate(sx, sy);
  runner.game.render(adapter);
  ctx.restore();
  drawOverlay();
  if (paused) adapter.text("PAUSED", Screen.W / 2, 80, 12, Palette.FG);
  ctx.restore();
}

function frame(t) {
  const dt = last ? (t - last) / 1000 : 0;
  if (runner && !paused) { runner.advance(dt); clock += dt; }
  last = t;
  if (runner) {
    const g = runner.game;
    if (g.status === Status.OVER && !runner.recorded) {
      runner.recorded = true;
      runner.newBest = g.score > (best[info.id] || 0);
      if (runner.newBest) { best[info.id] = g.score; localStorage.setItem("lsg.best", JSON.stringify(best)); }
    }
    $("sScore").textContent = g.score + (g.status === Status.OVER ? " (over)" : runner.waiting ? " (waiting)" : "");
    $("sBest").textContent = best[info.id] || 0;
    $("sSeed").textContent = runner.seed;
    $("sTime").textContent = runner.playTime.toFixed(1) + " s";
  }
  draw();
  requestAnimationFrame(frame);
}
requestAnimationFrame(frame);

function show(state) { // "off" | "lock" | "game"
  $("off").classList.toggle("hidden", state !== "off");
  $("lock").classList.toggle("hidden", state !== "lock");
  $("unlock").classList.toggle("hidden", state !== "game");
  if (state !== "game") {
    runner = null; $("sGame").textContent = "–";
    for (const k of ["sScore", "sBest", "sSeed", "sTime"]) $(k).textContent = "–";
  }
}

function wake() { // ScreenWatchService SCREEN_ON -> LockGameActivity.onCreate
  const choice = $("pick").value;
  info = choice === "random" ? catalog.pickRandom(lastGameId) : catalog.games.find(g => g.id === choice);
  lastGameId = info.id; localStorage.setItem("lsg.last_game", info.id);
  runner = new GameRunner(info.create());
  gestures = new GestureTracker(runner.input);
  paused = false; $("pause").textContent = "Pause";
  $("sGame").textContent = info.title;
  show("game");
}

$("wake").onclick = wake;
$("sleep").onclick = () => show("off");
$("unlock").onclick = () => show("lock"); // on the phone: requestDismissKeyguard -> PIN/fingerprint
$("restart").onclick = () => { if (runner) { runner.reset(); runner.waiting = true; } }; // like a fresh wake
$("pause").onclick = () => { paused = !paused; $("pause").textContent = paused ? "Resume" : "Pause"; };

function toVirtual(e) {
  const r = cv.getBoundingClientRect(), dpr = cv.width / r.width;
  return [((e.clientX - r.left) * dpr - offX) / scale, ((e.clientY - r.top) * dpr - offY) / scale];
}
cv.addEventListener("pointerdown", e => { if (!gestures) return; cv.setPointerCapture(e.pointerId); gestures.down(...toVirtual(e)); });
cv.addEventListener("pointermove", e => { if (gestures && runner.input.touching) gestures.move(...toVirtual(e)); });
const up = e => { if (gestures && runner.input.touching) gestures.up(...toVirtual(e)); };
cv.addEventListener("pointerup", up); cv.addEventListener("pointercancel", up);

addEventListener("keydown", e => {
  if (e.target.tagName === "SELECT") return;
  const k = e.key.toLowerCase();
  if (k === "w") return wake();
  if (k === "p") return $("pause").click();
  if (!runner) return;
  const i = runner.input;
  if (e.key === "ArrowLeft")       { i.swipeX = -1; i.swipeY = 0; }
  else if (e.key === "ArrowRight") { i.swipeX = 1;  i.swipeY = 0; }
  else if (e.key === "ArrowUp")    { i.swipeY = -1; i.swipeX = 0; }
  else if (e.key === "ArrowDown")  { i.swipeY = 1;  i.swipeX = 0; }
  else if (e.key === " ") i.tapped = true;
  else return;
  e.preventDefault();
});

function tick() {
  const d = new Date();
  $("clock").textContent = d.toLocaleTimeString([], { hour: "numeric", minute: "2-digit" }).replace(/\s?[AP]M/i, "");
  $("date").textContent = d.toLocaleDateString([], { weekday: "long", month: "long", day: "numeric" });
}
tick(); setInterval(tick, 10000);
show("lock");
