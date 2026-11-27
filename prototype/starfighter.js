"use strict";
/**
 * STARFIGHTER — vertical space shooter. Drag anywhere to fly: the ship follows your finger's movement
 * (not its position), so your thumb never covers it. Guns fire on their own.
 * Scouts weave down in formations, rocks drift through, gunners park and shoot aimed bolts (they flash
 * just before firing). Destroyed enemies sometimes drop P (more guns, up to 3) or S (a shield that absorbs one hit).
 */
class StarfighterGame {
  static FIRE_EVERY = 0.14;
  static BULLET_SPEED = 330;
  static HITBOX = 3;      // the ship's hitbox is much smaller than it looks, as players expect
  score = 0; status = Status.PLAYING;

  reset(seed) {
    this.rng = makeRng(seed);
    this.ship = { x: Screen.W / 2, y: Screen.H - 50 };
    this.bullets = []; this.foes = []; this.shots = []; this.drops = [];
    this.power = 1; this.shield = false; this.inv = 0; this.fireT = 0; this.spawnT = 0.8; this.time = 0;
    this.wasTouching = false; this.lastX = 0; this.lastY = 0; this.flame = 0;
    this.score = 0; this.status = Status.PLAYING; this.juice = new Juice();
    this.stars = Array.from({ length: 90 }, () => ({ x: Math.random(), y: Math.random(), s: 20 + Math.random() * 90 }));
  }

  step(dt, input) {
    const S = StarfighterGame, ship = this.ship, r = this.rng;
    this.time += dt; this.inv = Math.max(0, this.inv - dt);

    if (input.touching) {
      if (this.wasTouching) { ship.x += (input.x - this.lastX) * 1.25; ship.y += (input.y - this.lastY) * 1.25; }
      this.lastX = input.x; this.lastY = input.y;
    }
    this.wasTouching = input.touching;
    ship.x = clamp(ship.x, 8, Screen.W - 8);
    ship.y = clamp(ship.y, Screen.H * 0.3, Screen.H - 14);

    this.fireT -= dt;
    if (this.fireT <= 0) { this.fireT = S.FIRE_EVERY; this.fire(); }
    for (const b of this.bullets) { b.x += b.vx * dt; b.y += b.vy * dt; }

    this.spawnT -= dt;
    if (this.spawnT <= 0) {
      this.spawnWave();
      this.spawnT = Math.max(0.32, 1.3 - this.time * 0.03) * Math.pow(180 / Screen.W, 0.7);
    }

    for (const f of this.foes) this.moveFoe(f, dt);

    // Our bullets against enemies.
    for (const b of this.bullets) {
      if (b.dead) continue;
      for (const f of this.foes) {
        if (f.dead || Math.hypot(b.x - f.x, b.y - f.y) > f.r + 2) continue;
        b.dead = true; f.hp--; f.flash = 0.06;
        this.juice.dot(b.x, b.y - 2, "#ffffff", 3, 0.12);
        if (f.hp <= 0) this.kill(f);
        break;
      }
    }

    for (const d of this.drops) {
      d.y += 45 * dt; d.t += dt;
      if (Math.hypot(d.x - ship.x, d.y - ship.y) < 13) {
        d.dead = true;
        if (d.kind === "P") { this.power = Math.min(3, this.power + 1); this.juice.float(this.power === 3 ? "MAX POWER" : "POWER UP", ship.x, ship.y - 18, Palette.GOLD, 10); }
        else { this.shield = true; this.juice.float("SHIELD", ship.x, ship.y - 18, "#7cc8ff", 10); }
        this.fx.vibrate(20);
      }
    }

    for (const s of this.shots) {
      s.x += s.vx * dt; s.y += s.vy * dt;
      if (Math.hypot(s.x - ship.x, s.y - ship.y) < S.HITBOX + 2.5) { s.dead = true; this.hit(); }
    }
    for (const f of this.foes) if (!f.dead && Math.hypot(f.x - ship.x, f.y - ship.y) < f.r * 0.8 + S.HITBOX) this.hit(f);

    const on = (o, m = 30) => !o.dead && o.y < Screen.H + m && o.y > -60 && o.x > -m && o.x < Screen.W + m;
    this.bullets = this.bullets.filter(b => on(b, 10));
    this.foes = this.foes.filter(f => on(f, 40));
    this.shots = this.shots.filter(s => on(s, 10));
    this.drops = this.drops.filter(d => on(d, 10));
  }

  fire() {
    const S = StarfighterGame, { x, y } = this.ship, v = S.BULLET_SPEED;
    const add = (dx, ang) => this.bullets.push({ x: x + dx, y: y - 8, vx: Math.sin(ang) * v, vy: -Math.cos(ang) * v });
    if (this.power === 1) add(0, 0);
    else if (this.power === 2) { add(-4, 0); add(4, 0); }
    else { add(0, 0); add(-4, -0.17); add(4, 0.17); }
    this.flame = 1;
  }

  spawnWave() {
    const r = this.rng, W = Screen.W, t = this.time;
    const roll = r.nextFloat();
    if (t < 6 || roll < 0.45) {
      // Scout formation: a V or a line, weaving.
      const n = 3 + r.nextInt(t < 6 ? 2 : 4), cx = r.range(30, W - 30), vee = r.nextFloat() < 0.5;
      const amp = r.range(10, 30), freq = r.range(1.5, 3);
      for (let k = 0; k < n; k++) {
        const off = k - (n - 1) / 2;
        this.foes.push({ kind: "scout", baseX: clamp(cx + off * 16, 10, W - 10), x: 0, y: -12 - (vee ? Math.abs(off) * 12 : k * 16),
          vy: 55 + Math.min(t, 60) * 0.6, amp, freq, phase: k * 0.5, r: 6, hp: 1, pts: 10, age: 0 });
      }
    } else if (roll < 0.75) {
      const rad = r.range(7, 13), pts = [];
      for (let k = 0; k < 9; k++) { const a = k / 9 * TAU, m = rad * r.range(0.72, 1.08); pts.push(Math.cos(a) * m, Math.sin(a) * m); }
      this.foes.push({ kind: "rock", x: r.range(10, W - 10), y: -rad - 5, vx: r.range(-20, 20), vy: r.range(40, 70) + Math.min(t, 90) * 0.5, rot: 0, spin: r.range(-2, 2),
        r: rad, hp: Math.round(rad / 3), pts: Math.round(rad * 2), shape: pts, age: 0 });
    } else {
      this.foes.push({ kind: "gunner", x: r.range(25, W - 25), y: -14, vx: (r.nextFloat() < 0.5 ? -1 : 1) * r.range(25, 45),
        stopY: r.range(40, Screen.H * 0.35), r: 9, hp: 4 + Math.floor(t / 30), pts: 40, age: 0, shootT: 1.2, life: 7 });
    }
  }

  moveFoe(f, dt) {
    f.age += dt; f.flash = Math.max(0, (f.flash || 0) - dt);
    if (f.kind === "scout") {
      f.y += f.vy * dt;
      f.x = f.baseX + Math.sin(f.age * f.freq + f.phase) * f.amp;
      // From 20 s in, scouts sometimes fire once, straight down.
      if (this.time > 20 && !f.fired && f.y > 30 && f.y < this.ship.y - 60 && this.rng.nextFloat() < dt * 0.5) {
        f.fired = true;
        this.shots.push({ x: f.x, y: f.y + 6, vx: 0, vy: 110 + Math.min(this.time, 90) * 0.5 });
      }
    } else if (f.kind === "rock") {
      f.x += f.vx * dt; f.y += f.vy * dt; f.rot += f.spin * dt;
    } else {
      if (f.y < f.stopY && f.age < f.life) f.y += 60 * dt;
      else if (f.age >= f.life) f.y += 80 * dt;     // leaves after a while
      else {
        f.x += f.vx * dt;
        if (f.x < 12 || f.x > Screen.W - 12) f.vx = -f.vx;
        f.shootT -= dt;
        if (f.shootT <= 0) {
          f.shootT = Math.max(0.7, 1.7 - this.time * 0.02);
          const dx = this.ship.x - f.x, dy = this.ship.y - f.y, d = Math.hypot(dx, dy) || 1, v = 95 + Math.min(this.time, 60) * 0.5;
          this.shots.push({ x: f.x, y: f.y + 6, vx: dx / d * v, vy: dy / d * v });
        }
      }
    }
  }

  kill(f) {
    f.dead = true;
    this.score += f.pts;
    const color = f.kind === "rock" ? "#c9a27a" : f.kind === "gunner" ? "#c77dff" : Palette.WARN;
    this.juice.burst(f.x, f.y, color, f.kind === "gunner" ? 26 : 14, f.kind === "gunner" ? 120 : 90, 2.5);
    this.juice.burst(f.x, f.y, "#ffffff", 5, 50, 2, 0.25);
    this.fx.shake(f.kind === "gunner" ? 3 : 1); this.fx.vibrate(f.kind === "gunner" ? 25 : 8);
    if (f.kind === "gunner") this.juice.float(`+${f.pts}`, f.x, f.y - 12, Palette.GOLD, 10);
    const r = this.rng, chance = f.kind === "gunner" ? 0.6 : 0.07;
    if (r.nextFloat() < chance) {
      const kind = this.power < 3 && (this.shield || r.nextFloat() < 0.65) ? "P" : "S";
      this.drops.push({ kind, x: f.x, y: f.y, t: 0 });
    }
  }

  hit(f) {
    if (this.inv > 0) return;
    if (f && f.kind !== "gunner") this.kill(f);
    if (this.shield) {
      this.shield = false; this.inv = 1.2;
      this.juice.burst(this.ship.x, this.ship.y, "#7cc8ff", 20, 90, 2.5);
      this.fx.shake(3); this.fx.vibrate(40);
      return;
    }
    this.status = Status.OVER;
    this.juice.burst(this.ship.x, this.ship.y, Palette.ACCENT, 40, 140, 3, 1);
    this.juice.burst(this.ship.x, this.ship.y, Palette.GOLD, 20, 90, 2, 0.7);
    this.fx.shake(7); this.fx.vibrate(110);
  }

  animate(dt) {
    this.juice.animate(dt);
    this.flame = Math.max(0, this.flame - dt * 10);
    for (const s of this.stars) s.y = (s.y + s.s * dt / Screen.H) % 1;
  }

  render(c) {
    c.clear("#05060F");
    for (const s of this.stars) c.rect(s.x * Screen.W, s.y * Screen.H, 1, s.s > 70 ? 3 : 1, "#ffffff", 0.15 + s.s / 160);

    for (const d of this.drops) {
      const col = d.kind === "P" ? Palette.GOLD : "#7cc8ff", bob = Math.sin(d.t * 6) * 1.5;
      c.circle(d.x, d.y + bob, 8, col, 0.2); c.ring(d.x, d.y + bob, 6, col, 0.9, 1.5);
      c.text(d.kind, d.x, d.y + bob + 0.5, 8, col);
    }

    for (const f of this.foes) {
      const white = f.flash > 0;
      if (f.kind === "scout") {
        c.push(f.x, f.y);
        c.poly([0, 7, 7, -5, 0, -2, -7, -5], white ? "#fff" : Palette.WARN);
        c.pop();
      } else if (f.kind === "rock") {
        c.push(f.x, f.y, f.rot);
        c.poly(f.shape, white ? "#fff" : "#8a6f55");
        c.circle(f.r * 0.2, -f.r * 0.2, f.r * 0.25, "#000", 0.2);
        c.pop();
      } else {
        const aboutToFire = f.y >= f.stopY && f.age < f.life && f.shootT < 0.3;
        c.push(f.x, f.y);
        c.poly([-10, -3, -5, -8, 5, -8, 10, -3, 6, 6, -6, 6], white ? "#fff" : "#9d4edd");
        c.circle(0, 1, 3, aboutToFire ? "#fff" : "#e0aaff", aboutToFire ? 1 : 0.8);
        c.pop();
        if (aboutToFire) c.circle(f.x, f.y + 1, 6, "#ffffff", 0.3);
      }
    }

    for (const b of this.bullets) c.rect(b.x - 1, b.y - 4, 2, 7, Palette.GOLD);
    for (const s of this.shots) { c.circle(s.x, s.y, 4, Palette.WARN, 0.3); c.circle(s.x, s.y, 2.2, "#ffd0d8"); }

    this.juice.render(c);

    if (this.status === Status.PLAYING && !(this.inv > 0 && Math.floor(this.inv * 12) % 2)) {
      const { x, y } = this.ship;
      c.push(x, y);
      c.poly([-3, 6, 3, 6, 0, 10 + this.flame * 4 + Math.random() * 2], "#ff9f1c", 0.9);
      c.poly([0, -10, 7, 6, 0, 3, -7, 6], Palette.ACCENT);
      c.poly([0, -6, 2, 0, -2, 0], "#ffffff", 0.8);
      c.pop();
      if (this.shield) c.ring(x, y, 13, "#7cc8ff", 0.6 + 0.3 * Math.sin(this.time * 8), 1.5);
    }
    // Power pips, bottom-left.
    for (let k = 0; k < 3; k++) c.rect(6 + k * 7, Screen.H - 10, 5, 4, k < this.power ? Palette.GOLD : Palette.DIM);
  }
}
