"use strict";
/**
 * PUTT — slingshot mini-golf. Touch anywhere, pull back and let go: the ball flies the opposite way,
 * harder the further you pull (a dotted line previews it). Walls bounce, sand slows, and from hole 4 one
 * wall slides. Hit the cup gently or it lips out.
 * You start with 10 strokes. Sinking it earns strokes back: +3 for a hole in one, +2 in two, +1 in three.
 * Out of strokes = game over.
 */
class PuttGame {
  static R = 3.5;           // ball radius
  static CUP = 7;           // cup radius
  static MAX_POWER = 340;   // px/s
  static PULL = 3.4;        // power per unit of pull
  static MAX_SINK_SPEED = 230;
  score = 0; status = Status.PLAYING;

  reset(seed) {
    this.rng = makeRng(seed);
    this.score = 0; this.hole = 0; this.strokes = 10;
    this.status = Status.PLAYING; this.juice = new Juice(); this.aim = null; this.wasTouching = false; this.t = 0;
    this.newHole();
  }

  newHole() {
    const r = this.rng, W = Screen.W, H = Screen.H;
    this.hole++; this.shots = 0; this.sinkT = 0; this.sunk = false;
    this.ball = { x: W / 2 + r.range(-W * 0.25, W * 0.25), y: H - 45, vx: 0, vy: 0 };
    this.cup = { x: r.range(28, W - 28), y: r.range(95, Math.max(110, H * 0.38)) };
    this.walls = []; this.sand = [];
    const n = Math.min(1 + Math.floor(this.hole / 1.5), 4), gapTop = this.cup.y + 24, gapBot = this.ball.y - 26;
    for (let k = 0; k < n; k++) {
      const y = gapTop + (gapBot - gapTop) * (k + 0.5) / n + r.range(-8, 8);
      const w = r.range(W * 0.3, W * 0.6), x = r.nextFloat() < 0.5 ? r.range(0, W * 0.15) : W - w - r.range(0, W * 0.15);
      const moving = this.hole >= 4 && k === 0;
      this.walls.push({ x, y, w, h: 6, baseX: x, moving, amp: (W - w) / 2, speed: r.range(0.8, 1.4), phase: r.range(0, TAU) });
    }
    if (this.hole >= 2 && r.nextFloat() < 0.7) {
      const w = r.range(30, 60), h = r.range(18, 34);
      this.sand.push({ x: r.range(10, W - w - 10), y: r.range(gapTop, gapBot - h), w, h });
    }
  }

  get moving() { return Math.hypot(this.ball.vx, this.ball.vy) > 0; }

  step(dt, input) {
    this.t += dt;
    for (const w of this.walls) if (w.moving) w.x = (Screen.W - w.w) / 2 + Math.sin(this.t * w.speed + w.phase) * w.amp;

    if (this.sinkT > 0) {
      this.sinkT -= dt;
      if (this.sinkT <= 0) this.newHole();
      this.wasTouching = input.touching;
      return;
    }

    if (this.moving) this.roll(dt);
    else this.handleAim(input);
    this.wasTouching = input.touching;

    if (!this.moving && !this.sunk && this.strokes <= 0) {
      this.status = Status.OVER; this.fx.vibrate(80); this.fx.shake(3);
    }
  }

  handleAim(input) {
    const P = PuttGame;
    if (input.touching && !this.wasTouching) this.aim = { sx: input.x, sy: input.y, x: input.x, y: input.y };
    if (this.aim && input.touching) { this.aim.x = input.x; this.aim.y = input.y; }
    if (this.aim && !input.touching) {
      const dx = this.aim.sx - this.aim.x, dy = this.aim.sy - this.aim.y, len = Math.hypot(dx, dy);
      this.aim = null;
      if (len < 8) return; // a tap or a tiny drag is a cancel, not a shot
      const power = Math.min(len * P.PULL, P.MAX_POWER);
      this.ball.vx = dx / len * power; this.ball.vy = dy / len * power;
      this.strokes--; this.shots++;
      this.juice.burst(this.ball.x, this.ball.y, "#ffffff", 5, 40, 1.5, 0.3);
      this.fx.vibrate(8 + Math.round(power / 40));
    }
  }

  roll(dt) {
    const P = PuttGame, b = this.ball, sub = 4, h = dt / sub;
    for (let k = 0; k < sub; k++) {
      b.x += b.vx * h; b.y += b.vy * h;
      if (b.x < P.R) { b.x = P.R; b.vx = Math.abs(b.vx) * 0.8; this.tick(); }
      if (b.x > Screen.W - P.R) { b.x = Screen.W - P.R; b.vx = -Math.abs(b.vx) * 0.8; this.tick(); }
      if (b.y < P.R + 52) { b.y = P.R + 52; b.vy = Math.abs(b.vy) * 0.8; this.tick(); }
      if (b.y > Screen.H - P.R) { b.y = Screen.H - P.R; b.vy = -Math.abs(b.vy) * 0.8; this.tick(); }
      for (const w of this.walls) this.collide(w);

      const d = Math.hypot(b.x - this.cup.x, b.y - this.cup.y), speed = Math.hypot(b.vx, b.vy);
      if (d < P.CUP * 2.2 && speed < 140) { // the cup's slope pulls slow balls in
        b.vx += (this.cup.x - b.x) * 9 * h; b.vy += (this.cup.y - b.y) * 9 * h;
      }
      if (d < P.CUP - 1) {
        if (speed < P.MAX_SINK_SPEED) return this.sink();
        // Too fast: lips out with a wobble.
        if (!this.lipped) { this.lipped = true; const a = Math.atan2(b.vy, b.vx) + (this.rng.nextFloat() - 0.5) * 0.8; b.vx = Math.cos(a) * speed * 0.7; b.vy = Math.sin(a) * speed * 0.7; this.fx.vibrate(10); }
      } else this.lipped = false;
    }
    const inSand = this.sand.some(s => b.x > s.x && b.x < s.x + s.w && b.y > s.y && b.y < s.y + s.h);
    const decay = Math.exp(-(inSand ? 5.5 : 1.25) * dt);
    b.vx *= decay; b.vy *= decay;
    const speed = Math.hypot(b.vx, b.vy), slow = Math.max(0, speed - 25 * dt);
    if (slow < 5) { b.vx = 0; b.vy = 0; } else { b.vx *= slow / speed; b.vy *= slow / speed; }
  }

  collide(w) {
    const P = PuttGame, b = this.ball;
    const nx = clamp(b.x, w.x, w.x + w.w), ny = clamp(b.y, w.y, w.y + w.h), dx = b.x - nx, dy = b.y - ny, d = Math.hypot(dx, dy);
    if (d >= P.R) return;
    if (d === 0) { b.vy = -b.vy; b.y += b.vy > 0 ? P.R : -P.R; return; }
    const ux = dx / d, uy = dy / d, dot = b.vx * ux + b.vy * uy;
    b.x = nx + ux * P.R; b.y = ny + uy * P.R;
    if (dot < 0) { b.vx -= 1.8 * dot * ux; b.vy -= 1.8 * dot * uy; this.tick(); }
  }

  tick() { this.fx.vibrate(4); }

  sink() {
    const b = this.ball, pts = this.shots === 1 ? 3 : this.shots === 2 ? 2 : 1, extra = Math.max(0, 4 - this.shots);
    b.vx = 0; b.vy = 0; b.x = this.cup.x; b.y = this.cup.y;
    this.sunk = true; this.sinkT = 1.0;
    this.score += pts; this.strokes += extra;
    const label = this.shots === 1 ? "HOLE IN ONE!" : this.shots === 2 ? "NICE SHOT" : "IN";
    this.juice.float(label, this.cup.x, this.cup.y - 16, this.shots === 1 ? Palette.GOLD : Palette.FG, this.shots === 1 ? 13 : 10);
    if (extra) this.juice.float(`+${extra} stroke${extra > 1 ? "s" : ""}`, this.cup.x, this.cup.y - 2, Palette.ACCENT, 9);
    this.juice.burst(this.cup.x, this.cup.y, Palette.GOLD, this.shots === 1 ? 40 : 18, this.shots === 1 ? 130 : 80, 2.5);
    this.fx.vibrate(this.shots === 1 ? 80 : 30); this.fx.shake(this.shots === 1 ? 4 : 1.5);
  }

  animate(dt) { this.juice.animate(dt); }

  render(c) {
    const P = PuttGame, W = Screen.W, H = Screen.H, b = this.ball;
    c.clear("#0E3B2C");
    for (let y = 52; y < H; y += 24) c.rect(0, y, W, 12, "#ffffff", 0.025);
    c.rect(0, 50, W, 2, "#ffffff", 0.15);
    for (const s of this.sand) { c.rect(s.x, s.y, s.w, s.h, "#C9AE6E", 0.85); c.rect(s.x + 2, s.y + 2, s.w - 4, s.h - 4, "#D8BF83", 0.6); }

    // Cup and flag.
    c.circle(this.cup.x, this.cup.y + 1, P.CUP + 1.5, "#000", 0.25);
    c.circle(this.cup.x, this.cup.y, P.CUP, "#06140f");
    if (!this.sunk) {
      c.line(this.cup.x, this.cup.y, this.cup.x, this.cup.y - 22, "#e8eef9", 1, 1);
      c.poly([this.cup.x, this.cup.y - 22, this.cup.x + 11 + Math.sin(this.t * 4), this.cup.y - 18, this.cup.x, this.cup.y - 14], Palette.WARN);
    }

    for (const w of this.walls) {
      c.rect(w.x, w.y + 2, w.w, w.h, "#000", 0.25);
      c.rect(w.x, w.y, w.w, w.h, w.moving ? "#9FD3FF" : "#E6D8B5");
      c.rect(w.x, w.y, w.w, 1.5, "#ffffff", 0.5);
    }

    if (this.aim) {
      const dx = this.aim.sx - this.aim.x, dy = this.aim.sy - this.aim.y, len = Math.hypot(dx, dy);
      if (len >= 8) {
        const power = Math.min(len * P.PULL, P.MAX_POWER) / P.MAX_POWER, ux = dx / len, uy = dy / len;
        const col = hsl(120 - power * 120, 80, 60), dots = 3 + Math.round(power * 9);
        for (let k = 1; k <= dots; k++) c.circle(b.x + ux * k * 7, b.y + uy * k * 7, 1.6, col, 1 - k / (dots + 2));
        c.ring(b.x, b.y, 7 + power * 5, col, 0.6, 1);
      }
    }

    if (!this.sunk || this.sinkT > 0.7) {
      c.circle(b.x + 1, b.y + 1.5, P.R, "#000", 0.3);
      c.circle(b.x, b.y, P.R, "#ffffff");
    }
    this.juice.render(c);

    // HUD: hole number and remaining strokes as balls.
    c.text(`HOLE ${this.hole}`, 8, 64, 7, Palette.FG, "left", 0.6);
    for (let k = 0; k < this.strokes; k++) c.circle(W - 10 - k * 8, 64, 2.6, "#ffffff", k < 12 ? 0.9 : 0);
  }
}
