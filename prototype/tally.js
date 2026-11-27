"use strict";
/**
 * TALLY — number-path logic against the clock. Build a chain of neighbouring tiles (up/down/left/right)
 * whose digits add up to exactly the TARGET. Drag through tiles, or tap them one by one; drag back or
 * tap an earlier tile to shorten the chain. Hitting the target clears the chain (longer chains score
 * n²) and adds time; going over costs a second. New tiles fall in from above. The clock speeds up as you go.
 */
class TallyGame {
  static TIME0 = 45;
  static CLOCK_MAX = 60;
  static WEIGHTS = [0, 14, 14, 13, 12, 12, 10, 9, 8, 8]; // how common each digit is (small ones more so)
  score = 0; status = Status.PLAYING;

  reset(seed) {
    this.rng = makeRng(seed);
    // Grid shape follows the screen at the start of a round.
    this.cols = clamp(Math.round((Screen.W - 16) / 34), 5, 9);
    this.rows = clamp(Math.floor((Screen.H - 130) / 34), 5, 10);
    this.tiles = Array.from({ length: this.cols * this.rows }, () => ({ v: this.digit(), dy: 0, pop: 0 }));
    this.sel = []; this.score = 0; this.cleared = 0; this.timeLeft = TallyGame.TIME0;
    this.status = Status.PLAYING; this.juice = new Juice(); this.wasTouching = false; this.bust = 0; this.hitFlash = 0;
    this.newTarget();
  }

  digit() {
    const w = TallyGame.WEIGHTS, total = w.reduce((a, b) => a + b, 0);
    let x = this.rng.nextFloat() * total;
    for (let d = 1; d <= 9; d++) { x -= w[d]; if (x < 0) return d; }
    return 9;
  }

  newTarget() {
    for (let tries = 0; tries < 40; tries++) {
      const hi = 12 + Math.min(this.cleared, 10);
      const t = 10 + this.rng.nextInt(hi - 9);
      if (this.solvable(t)) { this.target = t; return; }
    }
    // Nothing fits: reshuffle the board and try again.
    for (const t of this.tiles) t.v = this.digit();
    this.newTarget();
  }

  /** Is there any chain of 2..7 neighbouring tiles summing to t? */
  solvable(t) {
    const n = this.tiles.length, used = new Array(n).fill(false);
    const dfs = (i, sum, len) => {
      if (sum === t && len >= 2) return true;
      if (sum >= t || len >= 7) return false;
      used[i] = true;
      for (const j of this.neighbours(i)) if (!used[j] && dfs(j, sum + this.tiles[j].v, len + 1)) { used[i] = false; return true; }
      used[i] = false;
      return false;
    };
    for (let i = 0; i < n; i++) if (dfs(i, this.tiles[i].v, 1)) return true;
    return false;
  }

  neighbours(i) {
    const x = i % this.cols, y = Math.floor(i / this.cols), out = [];
    if (x > 0) out.push(i - 1); if (x < this.cols - 1) out.push(i + 1);
    if (y > 0) out.push(i - this.cols); if (y < this.rows - 1) out.push(i + this.cols);
    return out;
  }
  adjacent(a, b) { return this.neighbours(a).includes(b); }
  get sum() { return this.sel.reduce((s, i) => s + this.tiles[i].v, 0); }

  layout() {
    const top = 100, cs = Math.min((Screen.W - 16) / this.cols, (Screen.H - top - 20) / this.rows, 42);
    return { cs, ox: (Screen.W - cs * this.cols) / 2, oy: top + (Screen.H - top - 20 - cs * this.rows) / 2 };
  }

  /** Tile under (x, y); `inner` < 1 shrinks the hit area so diagonal drags don't clip corners. */
  cellAt(x, y, inner) {
    const { cs, ox, oy } = this.layout();
    const fx = (x - ox) / cs, fy = (y - oy) / cs, cx = Math.floor(fx), cy = Math.floor(fy);
    if (cx < 0 || cy < 0 || cx >= this.cols || cy >= this.rows) return -1;
    const m = (1 - inner) / 2;
    if (fx - cx < m || fx - cx > 1 - m || fy - cy < m || fy - cy > 1 - m) return -1;
    return cy * this.cols + cx;
  }

  step(dt, input) {
    this.timeLeft -= dt * (1 + this.cleared * 0.025); // the clock speeds up as you progress
    if (this.timeLeft <= 0) { this.timeLeft = 0; this.status = Status.OVER; this.fx.vibrate(80); this.fx.shake(3); return; }

    const down = input.touching && !this.wasTouching, held = input.touching && this.wasTouching;
    this.wasTouching = input.touching;
    if (down) {
      const t = this.cellAt(input.x, input.y, 1);
      if (t < 0) return;
      const at = this.sel.indexOf(t), last = this.sel[this.sel.length - 1];
      if (at >= 0) this.sel.length = at + 1;                       // shorten back to that tile
      else if (last !== undefined && this.adjacent(last, t)) this.sel.push(t);
      else this.sel = [t];
      this.changed();
    } else if (held) {
      const t = this.cellAt(input.x, input.y, 0.72), last = this.sel[this.sel.length - 1];
      if (t < 0 || t === last || last === undefined) return;
      if (this.sel.length >= 2 && t === this.sel[this.sel.length - 2]) this.sel.pop();   // dragged back
      else if (!this.sel.includes(t) && this.adjacent(last, t)) this.sel.push(t);
      else return;
      this.changed();
    }
  }

  changed() {
    const s = this.sum;
    if (s === this.target && this.sel.length >= 2) return this.clearChain();
    if (s > this.target) {
      const { cs, ox, oy } = this.layout(), last = this.sel[this.sel.length - 1];
      this.juice.float("TOO MUCH  -1s", ox + (last % this.cols + 0.5) * cs, oy + Math.floor(last / this.cols) * cs, Palette.WARN, 9);
      this.sel = []; this.timeLeft -= 1; this.bust = 1;
      this.fx.vibrate(35); this.fx.shake(2);
      return;
    }
    this.fx.vibrate(4);
  }

  clearChain() {
    const { cs, ox, oy } = this.layout(), n = this.sel.length, pts = n * n, bonus = 0.8 + n * 0.5;
    this.score += pts; this.timeLeft += bonus; this.cleared++; this.hitFlash = 1;
    for (const i of this.sel) {
      this.juice.burst(ox + (i % this.cols + 0.5) * cs, oy + (Math.floor(i / this.cols) + 0.5) * cs, hsl(40 + this.tiles[i].v * 25, 85, 65), 8, 70, 2.5);
      this.tiles[i] = null;
    }
    const last = this.sel[n - 1];
    this.juice.float(n >= 4 ? `${n} CHAIN +${pts}` : `+${pts}`, ox + (last % this.cols + 0.5) * cs, oy + Math.floor(last / this.cols) * cs - 4, Palette.GOLD, 10 + Math.min(n, 5));
    this.sel = [];
    // Gravity: compact each column downward, refill from the top.
    for (let x = 0; x < this.cols; x++) {
      const col = [];
      for (let y = this.rows - 1; y >= 0; y--) { const t = this.tiles[y * this.cols + x]; if (t) col.push({ t, from: y }); }
      for (let y = this.rows - 1, k = 0; y >= 0; y--, k++) {
        if (k < col.length) { const { t, from } = col[k]; t.dy -= (y - from); this.tiles[y * this.cols + x] = t; }
        else this.tiles[y * this.cols + x] = { v: this.digit(), dy: -(this.rows - col.length) - 0.5, pop: 0 }; // falls in from above
      }
    }
    this.fx.vibrate(15 + n * 5); this.fx.shake(1 + n * 0.4);
    this.newTarget();
  }

  animate(dt) {
    this.juice.animate(dt);
    this.bust = Math.max(0, this.bust - dt * 3);
    this.hitFlash = Math.max(0, this.hitFlash - dt * 3);
    for (const t of this.tiles) if (t && t.dy < 0) t.dy = Math.min(0, t.dy + dt * 9);
  }

  render(c) {
    c.clear("#120E1C");
    const { cs, ox, oy } = this.layout(), T = TallyGame, s = this.sum;

    // Target and running sum.
    c.text("TARGET", Screen.W / 2 - 30, 70, 7, Palette.FG, "center", 0.6);
    c.text(String(this.target), Screen.W / 2 - 30, 84, 18, Palette.GOLD, "center", 1);
    c.text("CHAIN", Screen.W / 2 + 30, 70, 7, Palette.FG, "center", 0.6);
    c.text(this.sel.length ? String(s) : "–", Screen.W / 2 + 30 + (this.bust ? Math.sin(this.bust * 40) * 3 : 0), 84, 18,
      this.bust ? Palette.WARN : s === 0 ? "#555a70" : Palette.FG);

    // Clock bar.
    const frac = clamp(this.timeLeft / T.CLOCK_MAX, 0, 1), low = this.timeLeft < 6;
    c.rect(12, 56, Screen.W - 24, 3, Palette.DIM);
    c.rect(12, 56, (Screen.W - 24) * frac, 3, low ? Palette.WARN : Palette.ACCENT, low ? 0.6 + 0.4 * Math.sin(this.timeLeft * 12) : 1);

    // Chain line under the tiles.
    const center = (i) => [ox + (i % this.cols + 0.5) * cs, oy + (Math.floor(i / this.cols) + 0.5) * cs];
    for (let k = 1; k < this.sel.length; k++) {
      const [x1, y1] = center(this.sel[k - 1]), [x2, y2] = center(this.sel[k]);
      c.line(x1, y1, x2, y2, Palette.GOLD, 0.5, cs * 0.3);
    }

    for (let i = 0; i < this.tiles.length; i++) {
      const t = this.tiles[i]; if (!t) continue;
      const x = ox + (i % this.cols) * cs, y = oy + (Math.floor(i / this.cols) + t.dy) * cs;
      if (y + cs < oy - 2) continue;
      const on = this.sel.includes(i), pad = cs * 0.08;
      const hue = 200 + t.v * 18;
      c.rect(x + pad, y + pad, cs - pad * 2, cs - pad * 2, on ? Palette.GOLD : hsl(hue, 35, 22 + t.v * 1.5));
      c.rect(x + pad, y + cs - pad - 2, cs - pad * 2, 2, "#000", on ? 0.15 : 0.3);
      c.text(String(t.v), x + cs / 2, y + cs / 2 + 0.5, cs * 0.5, on ? "#1a1200" : hsl(hue, 70, 85));
    }
    if (this.hitFlash > 0) c.rect(ox, oy, cs * this.cols, cs * this.rows, Palette.GOLD, this.hitFlash * 0.12);
    this.juice.render(c);
  }
}
