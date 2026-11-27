"use strict";
// Browser mirror of core/engine. Keep in sync with the Kotlin sources.
// New here, not yet in Kotlin: Fx (shake + haptics), Game.animate(dt), Juice (particles + floating text),
// circle/ring/text drawing, swallowing the tap that starts a game, and a retry delay after game over.

/**
 * The game area adapts to the device: it is always at least MIN_W x MIN_H units and stretches along
 * whichever side has room (taller on tall phones, wider on tablets and in landscape). Games must read
 * Screen.W / Screen.H every frame rather than caching them: they change when the device rotates.
 */
const Screen = { W: 180, H: 320, MIN_W: 180, MIN_H: 320 };
/** Sets Screen.W/H for a surface of pxW x pxH pixels; returns pixels per unit. */
function fitScreen(pxW, pxH) {
  const scale = Math.min(pxW / Screen.MIN_W, pxH / Screen.MIN_H);
  Screen.W = pxW / scale; Screen.H = pxH / scale;
  return scale;
}
const Status = { PLAYING: "PLAYING", OVER: "OVER" };
const Palette = { BG:"#0B0F1A", FG:"#E8EEF9", ACCENT:"#39D98A", WARN:"#FF5C7A", GOLD:"#FFC857", DIM:"#2A3350" };
const TAU = Math.PI * 2;
const clamp = (v, lo, hi) => Math.min(Math.max(v, lo), hi);
const hsl = (h, s, l) => `hsl(${((h % 360) + 360) % 360} ${s}% ${l}%)`;

class InputState {
  touching = false; x = Screen.W / 2; y = Screen.H / 2;
  tapped = false; swipeX = 0; swipeY = 0;
  consumeEvents() { this.tapped = false; this.swipeX = 0; this.swipeY = 0; }
}

function makeRng(seed) { // mulberry32 (the phone uses kotlin.random.Random)
  let a = (seed >>> 0) || 1;
  const nextFloat = () => {
    a = (a + 0x6D2B79F5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
  return { nextFloat, nextInt: (n) => Math.floor(nextFloat() * n), range: (lo, hi) => lo + nextFloat() * (hi - lo) };
}

/**
 * Fixed-timestep driver.
 * - Starts waiting: frozen until the first touch/tap/swipe. A starting swipe reaches the game (Snake turns),
 *   but the tap that ends the starting touch does not, so tap games don't fire on the start tap.
 * - After game over, taps are ignored for RETRY_DELAY so frantic tapping doesn't skip the result screen.
 * - game.animate(dt), if present, runs every step, even while waiting or over (particles, camera, debris).
 */
class GameRunner {
  static STEP = 1 / 60; static MAX_FRAME = 0.1; static MAX_STEPS = 6; static RETRY_DELAY = 0.6;
  constructor(game, seedSource = () => (Math.random() * 2 ** 32) >>> 0) {
    this.game = game; this.input = new InputState(); this.seedSource = seedSource;
    this.acc = 0; this.waiting = true; this.startTouch = false; this.shakeAmt = 0;
    game.fx = {
      shake: (px) => { this.shakeAmt = Math.max(this.shakeAmt, px); },
      vibrate: (ms) => { // browsers only allow it after a real tap; skip quietly until then
        const ua = navigator.userActivation;
        if (navigator.vibrate && (!ua || ua.hasBeenActive)) try { navigator.vibrate(ms); } catch {}
      },
    };
    this.reset();
  }
  reset() { this.seed = this.seedSource(); this.game.reset(this.seed); this.playTime = 0; this.overTime = 0; this.recorded = false; }
  advance(frameSeconds) {
    this.acc += clamp(frameSeconds, 0, GameRunner.MAX_FRAME);
    let steps = 0;
    while (this.acc >= GameRunner.STEP && steps < GameRunner.MAX_STEPS) {
      const i = this.input;
      if (this.waiting && (i.touching || i.tapped || i.swipeX !== 0 || i.swipeY !== 0)) {
        this.waiting = false;
        this.startTouch = i.touching;
        i.tapped = false;
      }
      if (this.startTouch) { i.tapped = false; if (!i.touching) this.startTouch = false; }

      if (this.game.animate) this.game.animate(GameRunner.STEP);
      if (this.waiting) { /* frozen */ }
      else if (this.game.status === Status.OVER) {
        this.overTime += GameRunner.STEP;
        if (i.tapped && this.overTime >= GameRunner.RETRY_DELAY) this.reset();
      } else { this.game.step(GameRunner.STEP, i); this.playTime += GameRunner.STEP; }

      this.shakeAmt *= 0.86;
      i.consumeEvents();
      this.acc -= GameRunner.STEP; steps++;
    }
    if (steps === GameRunner.MAX_STEPS) this.acc = 0;
  }
  get retryReady() { return this.overTime >= GameRunner.RETRY_DELAY; }
}

class GestureTracker {
  constructor(input, swipeThreshold = 14) { this.input = input; this.th = swipeThreshold; this.ox = 0; this.oy = 0; this.moved = false; }
  down(x, y) { const i = this.input; i.touching = true; i.x = x; i.y = y; this.ox = x; this.oy = y; this.moved = false; }
  move(x, y) {
    const i = this.input; i.x = x; i.y = y;
    const dx = x - this.ox, dy = y - this.oy;
    if (Math.abs(dx) >= this.th || Math.abs(dy) >= this.th) {
      this.moved = true;
      if (Math.abs(dx) > Math.abs(dy)) { i.swipeX = dx > 0 ? 1 : -1; i.swipeY = 0; }
      else { i.swipeY = dy > 0 ? 1 : -1; i.swipeX = 0; }
      this.ox = x; this.oy = y;
    }
  }
  up(x, y) { const i = this.input; i.x = x; i.y = y; i.touching = false; if (!this.moved) i.tapped = true; }
}

class GameCatalog {
  constructor(games) { this.games = games; }
  /** Random pick from the featured games, never the one shown last time. */
  pickRandom(excludeId) {
    const featured = this.games.filter(g => !g.classic);
    const pool = featured.length > 1 ? featured.filter(g => g.id !== excludeId) : featured;
    return pool[Math.floor(Math.random() * pool.length)];
  }
}

/** Particles and floating text, in the game's world coordinates. Cosmetic only, so it uses Math.random. */
class Juice {
  parts = []; texts = [];
  burst(x, y, color, n = 12, speed = 80, size = 2, life = 0.6) {
    for (let k = 0; k < n; k++) {
      const a = Math.random() * TAU, s = speed * (0.3 + Math.random() * 0.9), l = life * (0.6 + Math.random() * 0.6);
      this.parts.push({ x, y, vx: Math.cos(a) * s, vy: Math.sin(a) * s, life: l, max: l, color, size });
    }
  }
  dot(x, y, color, size = 2, life = 0.3) { this.parts.push({ x, y, vx: 0, vy: 0, life, max: life, color, size }); }
  float(text, x, y, color = Palette.FG, size = 12) { this.texts.push({ text, x, y, life: 0.9, color, size }); }
  animate(dt) {
    const damp = Math.pow(0.04, dt);
    for (const p of this.parts) { p.x += p.vx * dt; p.y += p.vy * dt; p.vx *= damp; p.vy *= damp; p.life -= dt; }
    for (const t of this.texts) { t.y -= 24 * dt; t.life -= dt; }
    this.parts = this.parts.filter(p => p.life > 0);
    this.texts = this.texts.filter(t => t.life > 0);
  }
  render(c, dx = 0, dy = 0) {
    for (const p of this.parts) {
      const a = p.life / p.max, s = p.size * (0.5 + a * 0.5);
      c.rect(p.x + dx - s / 2, p.y + dy - s / 2, s, s, p.color, a);
    }
    for (const t of this.texts) c.text(t.text, t.x + dx, t.y + dy, t.size, t.color, "center", Math.min(1, t.life * 2));
  }
}
