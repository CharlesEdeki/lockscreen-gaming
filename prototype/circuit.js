"use strict";
/**
 * CIRCUIT — rotation logic puzzle against the clock. Tap a tile to turn it a quarter clockwise.
 * Connect every tile to the power source (gold) so all lamps light up. Each solved board adds time
 * and the next board is bigger. The clock running out ends the round.
 * Boards are random spanning trees, so there is always a solution; any arrangement that powers every
 * tile counts.
 */
const N = 1, E = 2, S_ = 4, W_ = 8;
const DIRS = [[N, 0, -1], [E, 1, 0], [S_, 0, 1], [W_, -1, 0]];
const OPP = { [N]: S_, [E]: W_, [S_]: N, [W_]: E };
const rotCW = (m) => ((m << 1) | (m >> 3)) & 15;
const bits = (m) => (m & 1) + ((m >> 1) & 1) + ((m >> 2) & 1) + ((m >> 3) & 1);

class CircuitGame {
  static TIME0 = 40;      // seconds on the clock at the start
  static CLOCK_MAX = 60;  // the timer bar's full scale
  score = 0; status = Status.PLAYING;

  reset(seed) {
    this.rng = makeRng(seed);
    this.level = 0; this.score = 0; this.timeLeft = CircuitGame.TIME0;
    this.status = Status.PLAYING; this.juice = new Juice(); this.solvedT = 0; this.flash = 0;
    this.newBoard();
  }

  newBoard() {
    const r = this.rng;
    this.level++;
    // Aim for a cell count that grows with the level, shaped to the screen's free area.
    const target = Math.min(12 + this.level * 4, 42);
    const aw = Screen.W - 16, ah = Screen.H - 120;
    this.cols = clamp(Math.round(Math.sqrt(target * aw / ah)), 3, 9);
    this.rows = clamp(Math.round(target / this.cols), 3, 11);
    const n = this.cols * this.rows;

    // Random Prim's: spanning tree from the source, which favours branchy (more interesting) tiles.
    this.sol = new Array(n).fill(0);
    this.source = Math.floor(this.rows / 2) * this.cols + Math.floor(this.cols / 2);
    const inTree = new Array(n).fill(false), frontier = [];
    const addEdges = (i) => {
      const x = i % this.cols, y = Math.floor(i / this.cols);
      for (const [d, dx, dy] of DIRS) {
        const nx = x + dx, ny = y + dy;
        if (nx >= 0 && ny >= 0 && nx < this.cols && ny < this.rows) frontier.push([i, ny * this.cols + nx, d]);
      }
    };
    inTree[this.source] = true; addEdges(this.source);
    while (frontier.length) {
      const [a, b, d] = frontier.splice(r.nextInt(frontier.length), 1)[0];
      if (inTree[b]) continue;
      inTree[b] = true; this.sol[a] |= d; this.sol[b] |= OPP[d]; addEdges(b);
    }

    // Scramble rotations (and make sure it isn't already solved).
    this.mask = this.sol.map(m => { let v = m; for (let k = r.nextInt(4); k > 0; k--) v = rotCW(v); return v; });
    this.anim = new Array(n).fill(0);
    this.updatePower();
    let guard = 0;
    while (this.powered.every(Boolean) && guard++ < 50) {
      const i = r.nextInt(n); if (this.mask[i] !== 15 && this.mask[i] !== 5 && this.mask[i] !== 10) this.mask[i] = rotCW(this.mask[i]);
      this.updatePower();
    }
    this.litBefore = this.powered.filter(Boolean).length;
  }

  updatePower() {
    const n = this.cols * this.rows, on = new Array(n).fill(false), q = [this.source];
    on[this.source] = true;
    while (q.length) {
      const i = q.pop(), x = i % this.cols, y = Math.floor(i / this.cols);
      for (const [d, dx, dy] of DIRS) {
        const nx = x + dx, ny = y + dy, j = ny * this.cols + nx;
        if (nx < 0 || ny < 0 || nx >= this.cols || ny >= this.rows || on[j]) continue;
        if ((this.mask[i] & d) && (this.mask[j] & OPP[d])) { on[j] = true; q.push(j); }
      }
    }
    this.powered = on;
  }

  /** Board geometry for the current screen. */
  layout() {
    const top = 84, cs = Math.min((Screen.W - 16) / this.cols, (Screen.H - top - 24) / this.rows, 58);
    return { cs, ox: (Screen.W - cs * this.cols) / 2, oy: top + (Screen.H - top - 24 - cs * this.rows) / 2 };
  }

  step(dt, input) {
    if (this.solvedT > 0) {
      this.solvedT -= dt;
      if (this.solvedT <= 0) this.newBoard();
      return;
    }
    this.timeLeft -= dt;
    if (this.timeLeft <= 0) {
      this.timeLeft = 0; this.status = Status.OVER;
      this.fx.vibrate(80); this.fx.shake(3);
      return;
    }
    if (!input.tapped) return;
    const { cs, ox, oy } = this.layout();
    const cx = Math.floor((input.x - ox) / cs), cy = Math.floor((input.y - oy) / cs);
    if (cx < 0 || cy < 0 || cx >= this.cols || cy >= this.rows) return;
    const i = cy * this.cols + cx;
    this.mask[i] = rotCW(this.mask[i]);
    this.anim[i] -= Math.PI / 2;
    this.updatePower();
    const lit = this.powered.filter(Boolean).length;
    this.fx.vibrate(lit > this.litBefore ? 12 : 4);
    this.litBefore = lit;

    if (this.powered.every(Boolean)) {
      const n = this.cols * this.rows, gained = 10 + Math.floor(n / 2), bonus = 6 + Math.floor(n / 5);
      this.score += gained; this.timeLeft += bonus;
      this.solvedT = 0.9; this.flash = 1;
      for (let k = 0; k < n; k++) if (bits(this.sol[k]) === 1 && k !== this.source) {
        this.juice.burst(ox + (k % this.cols + 0.5) * cs, oy + (Math.floor(k / this.cols) + 0.5) * cs, Palette.GOLD, 8, 60, 2);
      }
      this.juice.float(`SOLVED +${gained}`, Screen.W / 2, oy - 4, Palette.GOLD, 12);
      this.juice.float(`+${bonus}s`, Screen.W / 2, oy + 12, Palette.ACCENT, 10);
      this.fx.vibrate(40); this.fx.shake(2);
    }
  }

  animate(dt) {
    this.juice.animate(dt);
    this.flash = Math.max(0, this.flash - dt * 2);
    const k = Math.min(1, dt * 18);
    for (let i = 0; i < this.anim.length; i++) this.anim[i] *= (1 - k);
  }

  render(c) {
    c.clear("#0A0F1E");
    const { cs, ox, oy } = this.layout();
    const C = CircuitGame;

    // Clock bar.
    const frac = clamp(this.timeLeft / C.CLOCK_MAX, 0, 1), low = this.timeLeft < 8;
    c.rect(12, 66, Screen.W - 24, 4, Palette.DIM);
    c.rect(12, 66, (Screen.W - 24) * frac, 4, low ? Palette.WARN : Palette.ACCENT, low ? 0.6 + 0.4 * Math.sin(this.timeLeft * 12) : 1);
    c.text(`BOARD ${this.level}`, 12, 77, 7, Palette.FG, "left", 0.6);
    c.text(`${Math.ceil(this.timeLeft)}s`, Screen.W - 12, 77, 7, Palette.FG, "right", 0.6);

    const pipeW = Math.max(3, cs * 0.2);
    for (let i = 0; i < this.mask.length; i++) {
      const x = ox + (i % this.cols) * cs, y = oy + Math.floor(i / this.cols) * cs, on = this.powered[i];
      c.rect(x + 1, y + 1, cs - 2, cs - 2, on ? "#13233a" : "#141a2e");
      c.push(x + cs / 2, y + cs / 2, this.anim[i]);
      const col = on ? Palette.ACCENT : "#3A4563";
      const m = this.mask[i];
      if (m & N) c.rect(-pipeW / 2, -cs / 2, pipeW, cs / 2 + pipeW / 2, col);
      if (m & S_) c.rect(-pipeW / 2, -pipeW / 2, pipeW, cs / 2 + pipeW / 2, col);
      if (m & E) c.rect(-pipeW / 2, -pipeW / 2, cs / 2 + pipeW / 2, pipeW, col);
      if (m & W_) c.rect(-cs / 2, -pipeW / 2, cs / 2 + pipeW / 2, pipeW, col);
      if (on) { // glow along the pipes
        if (m & N) c.rect(-pipeW, -cs / 2, pipeW * 2, cs / 2, col, 0.15);
        if (m & S_) c.rect(-pipeW, 0, pipeW * 2, cs / 2, col, 0.15);
        if (m & E) c.rect(0, -pipeW, cs / 2, pipeW * 2, col, 0.15);
        if (m & W_) c.rect(-cs / 2, -pipeW, cs / 2, pipeW * 2, col, 0.15);
      }
      c.pop();
      const cxp = x + cs / 2, cyp = y + cs / 2;
      if (i === this.source) {
        c.circle(cxp, cyp, cs * 0.3, Palette.GOLD, 0.25);
        c.circle(cxp, cyp, cs * 0.22, Palette.GOLD);
      } else if (bits(this.sol[i]) === 1) {
        if (on) c.circle(cxp, cyp, cs * 0.32, Palette.GOLD, 0.25);
        c.circle(cxp, cyp, cs * 0.2, on ? "#FFE29A" : "#2B3350");
        c.ring(cxp, cyp, cs * 0.2, on ? Palette.GOLD : "#4A5578", 1, 1);
      } else {
        c.circle(cxp, cyp, pipeW * 0.75, on ? Palette.ACCENT : "#3A4563");
      }
    }
    if (this.flash > 0) c.rect(ox, oy, cs * this.cols, cs * this.rows, "#ffffff", this.flash * 0.25);
    this.juice.render(c);
  }
}
