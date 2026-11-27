"use strict";
/**
 * HOP — one-tap timing with aim. You circle a planet; tap to let go and fly off along the tangent.
 * Pass close enough to another planet and its orbit catches you. Fly off the screen and you're lost.
 * A faint aim line shows where you'll go. Skipping a planet scores extra; orbits speed up as you climb.
 */
class HopGame {
  static SPEED = 190;         // launch speed, px/s
  static CATCH = 9;           // extra capture margin beyond the orbit radius
  static get CAM_AT() { return Screen.H - 85; } // screen y the current planet settles at
  static MAX_FLIGHT = 2.2;    // seconds in flight before you're lost in space
  score = 0; status = Status.PLAYING;

  reset(seed) {
    this.rng = makeRng(seed);
    this.nextId = 0; this.planets = [];
    this.cx = Screen.W / 2;
    this.addPlanet(this.cx, Screen.H - 70);
    while (this.planets.length < 6) this.addPlanet();
    this.cur = this.planets[0]; this.cur.visited = true;
    this.ang = -Math.PI / 2; this.flying = false; this.from = null; this.flyTime = 0;
    this.px = 0; this.py = 0; this.vx = 0; this.vy = 0;
    this.camY = this.cur.y - HopGame.CAM_AT;
    this.score = 0; this.juice = new Juice(); this.status = Status.PLAYING; this.pulse = 0;
    this.stars = Array.from({ length: 120 }, () => ({ x: Math.random(), y: Math.random(), d: 0.15 + Math.random() * 0.5 }));
    this.place();
  }

  addPlanet(x, y) {
    const last = this.planets[this.planets.length - 1], r = this.rng;
    if (y === undefined) {
      y = last.y - r.range(88, 120);
      const half = Math.min(Screen.W / 2 - 32, 110); // central band, so wide screens don't stretch the jumps
      do x = r.range(this.cx - half, this.cx + half); while (Math.abs(x - last.x) < 30);
    }
    const rad = r.range(9, 16);
    const spin = 2.0 + Math.min(this.nextId * 0.07, 1.9);
    this.planets.push({ id: this.nextId++, x, y, r: rad, orbit: rad + 15, dir: r.nextFloat() < 0.5 ? 1 : -1, spin, hue: r.nextInt(360), visited: false });
  }

  /** Device rotated or resized: keep the planets centred. */
  resize() {
    const dx = Screen.W / 2 - this.cx;
    this.cx = Screen.W / 2;
    for (const p of this.planets) p.x += dx;
    this.px += dx;
  }

  place() { const p = this.cur; this.px = p.x + Math.cos(this.ang) * p.orbit; this.py = p.y + Math.sin(this.ang) * p.orbit; }

  step(dt, input) {
    const H = HopGame;
    if (!this.flying) {
      const p = this.cur;
      this.ang += p.dir * p.spin * dt;
      this.place();
      if (input.tapped) {
        this.flying = true; this.from = p; this.flyTime = 0;
        this.vx = -Math.sin(this.ang) * p.dir * H.SPEED;
        this.vy = Math.cos(this.ang) * p.dir * H.SPEED;
        this.juice.burst(this.px, this.py, hsl(p.hue, 80, 70), 6, 40, 2);
        this.fx.vibrate(6);
      }
      return;
    }

    this.px += this.vx * dt; this.py += this.vy * dt; this.flyTime += dt;
    this.juice.dot(this.px, this.py, Palette.FG, 2, 0.35);

    for (const p of this.planets) {
      if (p === this.from && this.flyTime < 0.3) continue;
      if (Math.hypot(this.px - p.x, this.py - p.y) < p.orbit + H.CATCH) { this.land(p); return; }
    }

    // Lost: off either side, off the bottom, or drifting through empty space for too long.
    const sy = this.py - this.camY;
    if (this.px < -12 || this.px > Screen.W + 12 || sy > Screen.H + 12 || this.flyTime > HopGame.MAX_FLIGHT) {
      this.status = Status.OVER;
      this.fx.shake(4); this.fx.vibrate(70);
    }
  }

  land(p) {
    this.flying = false; this.cur = p;
    this.ang = Math.atan2(this.py - p.y, this.px - p.x);
    this.place();
    if (!p.visited) {
      p.visited = true;
      const gained = Math.max(1, p.id - this.from.id);
      this.score += gained;
      this.pulse = 1;
      this.juice.burst(this.px, this.py, hsl(p.hue, 85, 70), 14 + gained * 6, 80, 2.5);
      if (gained > 1) this.juice.float(`SKIP +${gained}`, p.x, p.y - p.orbit - 8, Palette.GOLD, 11);
      this.fx.vibrate(gained > 1 ? 30 : 16); this.fx.shake(gained > 1 ? 2.5 : 1);
      while (this.planets[this.planets.length - 1].y > this.camY - Screen.H) this.addPlanet();
    }
  }

  animate(dt) {
    this.juice.animate(dt);
    while (this.planets[this.planets.length - 1].y > this.camY - Screen.H) this.addPlanet();
    this.pulse = Math.max(0, this.pulse - dt * 2.5);
    if (this.status === Status.PLAYING && !this.flying) {
      this.camY += (this.cur.y - HopGame.CAM_AT - this.camY) * Math.min(1, dt * 3);
    } else if (this.flying) {
      // Follow upward flights so far-away planets scroll into view.
      this.camY += (Math.min(this.camY, this.py - 110) - this.camY) * Math.min(1, dt * 6);
    }
    this.planets = this.planets.filter(p => p === this.cur || p === this.from || p.y - this.camY < Screen.H + 80);
  }

  render(c) {
    const oy = -this.camY;
    c.clear("#070A16");
    for (const s of this.stars) {
      const y = (((s.y * Screen.H - this.camY * s.d) % Screen.H) + Screen.H) % Screen.H;
      c.rect(s.x * Screen.W, y, 1, 1, "#ffffff", 0.25 + s.d);
    }
    for (const p of this.planets) {
      const y = p.y + oy;
      if (y < -60 || y > Screen.H + 60) continue;
      const here = p === this.cur && !this.flying;
      c.ring(p.x, y, p.orbit, hsl(p.hue, 70, 70), here ? 0.55 : 0.18, 1);
      if (here && this.pulse > 0) c.ring(p.x, y, p.orbit + (1 - this.pulse) * 14, hsl(p.hue, 80, 75), this.pulse * 0.8, 2);
      c.circle(p.x, y, p.r + 3, hsl(p.hue, 70, 55), 0.25);
      c.circle(p.x, y, p.r, hsl(p.hue, 60, p.visited ? 45 : 58));
      c.circle(p.x - p.r * 0.3, y - p.r * 0.3, p.r * 0.35, "#ffffff", 0.18);
    }
    if (this.status === Status.PLAYING && !this.flying) {
      // Aim line: dots along the launch direction.
      const p = this.cur, dx = -Math.sin(this.ang) * p.dir, dy = Math.cos(this.ang) * p.dir;
      for (let k = 1; k <= 6; k++) c.rect(this.px + dx * k * 9 - 1, this.py + oy + dy * k * 9 - 1, 2, 2, "#ffffff", 0.45 - k * 0.06);
    }
    this.juice.render(c, 0, oy);
    if (this.status === Status.PLAYING || this.flying) {
      c.circle(this.px, this.py + oy, 7, Palette.FG, 0.15);
      c.circle(this.px, this.py + oy, 4, Palette.FG);
    }
  }
}
