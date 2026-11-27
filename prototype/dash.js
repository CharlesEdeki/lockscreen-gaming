"use strict";
/**
 * DASH — tap-to-strike action. Tap anywhere and your spark dashes toward that point, destroying every
 * enemy it passes through. While dashing you can't be hurt; standing still, one touch from an enemy ends it.
 * Several kills in one dash chain for more points (1 + 2 + 3 ...). Drifters chase you; from 8 s,
 * fast darts start crossing the arena too.
 */
class DashGame {
  static PR = 6;            // player radius
  static RANGE = 100;       // max dash length
  static DASH_SPEED = 650;  // px/s
  static HIT = 5;           // extra kill reach while dashing
  score = 0; status = Status.PLAYING;

  reset(seed) {
    this.rng = makeRng(seed);
    this.px = Screen.W / 2; this.py = Screen.H * 0.6;
    this.enemies = []; this.spawnT = 0.6; this.time = 0; this.dash = null; this.grace = 0;
    this.score = 0; this.juice = new Juice(); this.status = Status.PLAYING; this.target = null;
  }

  step(dt, input) {
    const D = DashGame;
    this.time += dt;

    if (input.tapped && !this.dash) {
      const dx = input.x - this.px, dy = input.y - this.py, d = Math.hypot(dx, dy);
      if (d > 3) {
        this.dash = { vx: dx / d, vy: dy / d, left: Math.min(d, D.RANGE), kills: 0 };
        this.target = { x: input.x, y: input.y, life: 0.25 };
        this.fx.vibrate(5);
      }
    }

    if (this.dash) {
      const k = this.dash, move = Math.min(D.DASH_SPEED * dt, k.left);
      this.px += k.vx * move; this.py += k.vy * move; k.left -= move;
      if (this.px < D.PR || this.px > Screen.W - D.PR || this.py < D.PR || this.py > Screen.H - D.PR) k.left = 0;
      this.px = clamp(this.px, D.PR, Screen.W - D.PR); this.py = clamp(this.py, D.PR, Screen.H - D.PR);
      this.juice.dot(this.px, this.py, Palette.ACCENT, 5, 0.25);

      for (const e of this.enemies) {
        if (e.dead || Math.hypot(e.x - this.px, e.y - this.py) > e.r + D.PR + D.HIT) continue;
        e.dead = true; k.kills++;
        this.score += k.kills;
        this.juice.burst(e.x, e.y, e.color, 16, 110, 3);
        this.juice.float(`+${k.kills}`, e.x, e.y - 10, k.kills > 1 ? Palette.GOLD : Palette.FG, 10 + Math.min(k.kills, 4) * 2);
        this.fx.shake(1.5 + k.kills); this.fx.vibrate(10 + k.kills * 6);
      }
      if (k.left <= 0) {
        if (k.kills >= 3) this.juice.float(`CHAIN ×${k.kills}`, this.px, this.py - 22, Palette.GOLD, 13);
        this.dash = null; this.grace = 0.08;
      }
    } else {
      this.grace -= dt;
    }
    this.enemies = this.enemies.filter(e => !e.dead);

    this.spawnT -= dt;
    if (this.spawnT <= 0) { this.spawn(); this.spawnT = Math.max(0.38, 1.05 - this.time * 0.018); }

    for (const e of this.enemies) {
      if (e.kind === "drifter") {
        const dx = this.px - e.x, dy = this.py - e.y, d = Math.hypot(dx, dy) || 1;
        e.vx += (dx / d * e.speed - e.vx) * Math.min(1, dt * 2);
        e.vy += (dy / d * e.speed - e.vy) * Math.min(1, dt * 2);
      }
      e.x += e.vx * dt; e.y += e.vy * dt; e.age += dt;
      if (!this.dash && this.grace <= 0 && Math.hypot(e.x - this.px, e.y - this.py) < e.r + D.PR - 1) {
        this.status = Status.OVER;
        this.juice.burst(this.px, this.py, Palette.ACCENT, 30, 120, 3, 0.9);
        this.fx.shake(6); this.fx.vibrate(90);
        return;
      }
    }
    this.enemies = this.enemies.filter(e => e.kind !== "dart" || (e.x > -30 && e.x < Screen.W + 30 && e.y > -30 && e.y < Screen.H + 30));
  }

  spawn() {
    const r = this.rng, side = r.nextInt(4);
    const x = side === 0 ? -10 : side === 1 ? Screen.W + 10 : r.range(0, Screen.W);
    const y = side === 2 ? -10 : side === 3 ? Screen.H + 10 : r.range(0, Screen.H);
    if (this.time > 8 && r.nextFloat() < 0.3) {
      const dx = this.px - x, dy = this.py - y, d = Math.hypot(dx, dy), s = r.range(75, 105);
      this.enemies.push({ kind: "dart", x, y, vx: dx / d * s, vy: dy / d * s, r: 5, color: Palette.GOLD, age: 0 });
    } else {
      const speed = 17 + Math.min(this.time * 0.7, 28) + r.range(0, 8);
      this.enemies.push({ kind: "drifter", x, y, vx: 0, vy: 0, speed, r: 7, color: Palette.WARN, age: r.range(0, 3) });
    }
  }

  animate(dt) {
    this.juice.animate(dt);
    if (this.target) { this.target.life -= dt; if (this.target.life <= 0) this.target = null; }
  }

  render(c) {
    const D = DashGame;
    c.clear("#0E0A16");
    for (let x = 0; x <= Screen.W; x += 20) c.rect(x, 0, 1, Screen.H, "#ffffff", 0.035);
    for (let y = 0; y <= Screen.H; y += 20) c.rect(0, y, Screen.W, 1, "#ffffff", 0.035);
    if (this.status === Status.PLAYING && !this.dash) c.ring(this.px, this.py, D.RANGE, Palette.ACCENT, 0.07, 1);
    if (this.target) c.ring(this.target.x, this.target.y, 4 + (0.25 - this.target.life) * 30, "#ffffff", this.target.life * 2.5, 1);
    for (const e of this.enemies) {
      const wob = e.kind === "drifter" ? Math.sin(e.age * 6) * 0.8 : 0;
      c.circle(e.x, e.y, e.r + 3, e.color, 0.18);
      c.circle(e.x, e.y, e.r + wob, e.color);
      c.circle(e.x, e.y, e.r * 0.4, "#000000", 0.35);
    }
    this.juice.render(c);
    if (this.status === Status.PLAYING) {
      c.circle(this.px, this.py, D.PR + 4, Palette.ACCENT, this.dash ? 0.4 : 0.15);
      c.circle(this.px, this.py, D.PR, this.dash ? "#ffffff" : Palette.ACCENT);
    }
  }
}
