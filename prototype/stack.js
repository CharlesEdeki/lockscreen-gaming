"use strict";
/**
 * STACK — one-tap timing. A slab slides back and forth over the tower; tap to drop it.
 * Whatever hangs over the edge is sliced off and falls, so the tower narrows.
 * Land within PERFECT px of the slab below for a perfect: no slice, bonus point, and from the
 * third perfect in a row the slab grows back a little. Miss the tower entirely and it's over.
 */
class StackGame {
  static H = 14;          // slab height
  static START_W = 96;
  static PERFECT = 3;     // px tolerance for a perfect drop
  static GROW = 6;        // width regained per perfect from the 3rd in a row
  score = 0; status = Status.PLAYING;

  reset(seed) {
    const S = StackGame;
    this.rng = makeRng(seed);
    this.hue0 = this.rng.nextInt(360);
    this.cx = Screen.W / 2;
    this.tower = [{ x: this.cx - S.START_W / 2, w: S.START_W }];
    this.score = 0; this.combo = 0; this.camY = 0; this.flash = 0;
    this.debris = []; this.juice = new Juice();
    this.status = Status.PLAYING;
    this.spawn();
  }

  get speed() { return Math.min(70 + this.tower.length * 3.5, 185); }
  hue(i) { return this.hue0 + i * 9; }
  get baseY() { return Screen.H - 20; } // world y of the tower's base
  topY(i) { return this.baseY - (i + 1) * StackGame.H; } // world y of slab i's top edge

  /** Device rotated or resized: keep the tower centred and the slide range sane. */
  resize() {
    const dx = Screen.W / 2 - this.cx;
    this.cx = Screen.W / 2;
    for (const t of this.tower) t.x += dx;
    for (const d of this.debris) d.x += dx;
    this.cur.x += dx; this.lo += dx; this.hi += dx;
  }

  spawn() {
    const top = this.tower[this.tower.length - 1];
    const fromLeft = this.tower.length % 2 === 0;
    // Slide across a 228-unit band centred on the screen (the full width on a 180-wide phone, plus overshoot).
    this.lo = this.cx - 114; this.hi = this.cx + 114 - top.w;
    this.cur = { x: fromLeft ? this.lo : this.hi, w: top.w, dir: fromLeft ? 1 : -1 };
  }

  step(dt, input) {
    const c = this.cur;
    c.x += c.dir * this.speed * dt;
    if (c.x > this.hi) { c.x = this.hi; c.dir = -1; }
    if (c.x < this.lo) { c.x = this.lo; c.dir = 1; }
    if (input.tapped) this.drop();
  }

  drop() {
    const S = StackGame, top = this.tower[this.tower.length - 1], c = this.cur, i = this.tower.length;
    const y = this.topY(i);
    const left = Math.max(c.x, top.x), right = Math.min(c.x + c.w, top.x + top.w), overlap = right - left;

    if (overlap <= 0) {
      this.debris.push({ x: c.x, y, w: c.w, vx: c.dir * 40, vy: -20, rot: 0, hue: this.hue(i) });
      this.status = Status.OVER;
      this.fx.shake(5); this.fx.vibrate(70);
      return;
    }

    if (Math.abs(c.x - top.x) <= S.PERFECT) {
      this.combo++;
      let w = top.w, x = top.x;
      if (this.combo >= 3) { w = Math.min(S.START_W, w + S.GROW); x = top.x - (w - top.w) / 2; }
      this.tower.push({ x, w });
      this.score += 2;
      this.flash = 1;
      this.juice.burst(x + w / 2, y + S.H / 2, Palette.GOLD, 10 + this.combo * 4, 70 + this.combo * 10, 2.5);
      this.juice.float(this.combo > 1 ? `PERFECT ×${this.combo}` : "PERFECT", Screen.W / 2, y - 10, Palette.GOLD, 11);
      this.fx.vibrate(12 + Math.min(this.combo, 5) * 4);
    } else {
      this.combo = 0;
      this.tower.push({ x: left, w: overlap });
      this.score += 1;
      // The sliced-off part falls away.
      const cutX = c.x < top.x ? c.x : right, cutW = c.w - overlap;
      this.debris.push({ x: cutX, y, w: cutW, vx: (c.x < top.x ? -1 : 1) * 35, vy: -30, rot: 0, hue: this.hue(i) });
      this.juice.burst(c.x < top.x ? left : right, y + S.H / 2, hsl(this.hue(i), 70, 75), 6, 50, 2);
      this.fx.vibrate(8); this.fx.shake(1.2);
    }
    this.spawn();
  }

  animate(dt) {
    this.juice.animate(dt);
    this.flash = Math.max(0, this.flash - dt * 3);
    for (const d of this.debris) { d.vy += 700 * dt; d.x += d.vx * dt; d.y += d.vy * dt; d.rot += d.vx * 0.02 * dt; }
    this.debris = this.debris.filter(d => d.y - this.camY < Screen.H + 80);
    // Keep the slab being placed around 40% down the screen.
    const target = Math.min(0, this.topY(this.tower.length) - Screen.H * 0.38);
    this.camY += (target - this.camY) * Math.min(1, dt * 5);
  }

  render(c) {
    const S = StackGame, n = this.tower.length, oy = -this.camY;
    c.clear(hsl(this.hue(n), 35, 9));
    // Soft glow band behind the top of the tower.
    for (let k = 0; k < 4; k++) c.rect(0, this.topY(n) + oy - 50 + k * 12, Screen.W, 140 - k * 24, hsl(this.hue(n), 50, 20), 0.1);

    const slab = (x, top, w, hue, alpha = 1) => {
      c.rect(x, top, w, S.H, hsl(hue, 65, 60), alpha);
      c.rect(x, top + S.H - 3, w, 3, hsl(hue, 55, 42), alpha);
      c.rect(x, top, w, 1, hsl(hue, 80, 80), alpha * 0.8);
    };
    for (let i = 0; i < n; i++) {
      const top = this.topY(i) + oy;
      if (top > Screen.H) continue;
      if (i === 0) c.rect(this.tower[0].x, top, this.tower[0].w, Screen.H, hsl(this.hue(0), 40, 30));
      slab(this.tower[i].x, top, this.tower[i].w, this.hue(i));
    }
    if (this.flash > 0) {
      const t = this.tower[n - 1];
      c.rect(t.x - 2, this.topY(n - 1) + oy - 2, t.w + 4, S.H + 4, "#fff", this.flash * 0.6);
    }
    if (this.status === Status.PLAYING) slab(this.cur.x, this.topY(n) + oy, this.cur.w, this.hue(n));
    for (const d of this.debris) slab(d.x, d.y + oy, d.w, d.hue, 0.9);
    this.juice.render(c, 0, oy);
  }
}
