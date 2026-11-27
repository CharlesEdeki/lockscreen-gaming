"use strict";
// The original three games (games/snake, games/bricks, games/dodge), with layouts that follow Screen.W/H.

// ---------- games/snake ----------
class SnakeGame {
  static CELL = 15;
  score = 0; status = Status.PLAYING; body = []; dx = 1; dy = 0; food = 0; timer = 0;
  reset(seed) {
    // Grid fills the screen at the start of a round; it stays fixed (and centred) if the screen changes mid-round.
    this.cols = Math.floor(Screen.W / SnakeGame.CELL); this.rows = Math.floor(Screen.H / SnakeGame.CELL);
    const COLS = this.cols;
    this.rng = makeRng(seed); this.body = [];
    const cy = Math.floor(this.rows / 2);
    for (let x = 3; x <= 5; x++) this.body.push(cy * COLS + x);
    this.dx = 1; this.dy = 0; this.score = 0; this.timer = 0; this.status = Status.PLAYING;
    this.placeFood();
  }
  step(dt, input) {
    const COLS = this.cols, ROWS = this.rows;
    if (input.swipeX !== 0 && this.dx === 0) { this.dx = input.swipeX; this.dy = 0; }
    else if (input.swipeY !== 0 && this.dy === 0) { this.dy = input.swipeY; this.dx = 0; }
    this.timer += dt;
    const interval = Math.max(0.07, 0.14 - 0.003 * this.score);
    if (this.timer < interval) return;
    this.timer -= interval;
    const head = this.body[this.body.length - 1];
    const nx = head % COLS + this.dx, ny = Math.floor(head / COLS) + this.dy;
    if (nx < 0 || nx >= COLS || ny < 0 || ny >= ROWS) { this.status = Status.OVER; this.fx.vibrate(60); return; }
    const next = ny * COLS + nx, growing = next === this.food;
    if (this.body.includes(next) && !(next === this.body[0] && !growing)) { this.status = Status.OVER; this.fx.vibrate(60); return; }
    this.body.push(next);
    if (growing) { this.score++; this.placeFood(); this.fx.vibrate(10); } else this.body.shift();
  }
  placeFood() {
    const free = [];
    for (let c = 0; c < this.cols * this.rows; c++) if (!this.body.includes(c)) free.push(c);
    if (!free.length) { this.status = Status.OVER; return; }
    this.food = free[this.rng.nextInt(free.length)];
  }
  render(c) {
    const COLS = this.cols, CELL = SnakeGame.CELL;
    const ox = (Screen.W - COLS * CELL) / 2, oy = (Screen.H - this.rows * CELL) / 2;
    c.clear(Palette.BG);
    c.rect(ox, oy, COLS * CELL, this.rows * CELL, Palette.DIM, 0.25);
    c.rect(ox + (this.food % COLS) * CELL + 3, oy + Math.floor(this.food / COLS) * CELL + 3, CELL - 6, CELL - 6, Palette.GOLD);
    this.body.forEach((cell, i) => {
      const color = i === this.body.length - 1 ? Palette.FG : Palette.ACCENT;
      c.rect(ox + (cell % COLS) * CELL + 1, oy + Math.floor(cell / COLS) * CELL + 1, CELL - 2, CELL - 2, color);
    });
  }
}

// ---------- games/bricks ----------
class BricksGame {
  static COLS = 8; static ROWS = 5; static BRICK_H = 10; static TOP = 70;
  static PADDLE_H = 6; static RADIUS = 3; static BASE_SPEED = 140;
  get brickW() { return Screen.W / BricksGame.COLS; }
  get paddleW() { return Math.max(38, Screen.W * 0.21); }
  get paddleY() { return Screen.H - 24; }
  score = 0; status = Status.PLAYING; alive = new Array(8 * 5).fill(true);
  reset(seed) {
    const B = BricksGame, rng = makeRng(seed);
    this.score = 0; this.speed = B.BASE_SPEED * Math.max(1, Screen.H / 320) ** 0.5; this.status = Status.PLAYING;
    this.paddleX = Screen.W / 2; this.alive.fill(true);
    this.bx = this.paddleX; this.by = this.paddleY - 10;
    this.vx = this.speed * (rng.nextFloat() * 0.8 - 0.4); this.vy = -this.speed;
  }
  step(dt, input) {
    const B = BricksGame, R = B.RADIUS, PW = this.paddleW, PY = this.paddleY;
    if (input.touching) this.paddleX = clamp(input.x, PW / 2, Screen.W - PW / 2);
    this.bx += this.vx * dt; this.by += this.vy * dt;
    if (this.bx < R) { this.bx = R; this.vx = Math.abs(this.vx); }
    if (this.bx > Screen.W - R) { this.bx = Screen.W - R; this.vx = -Math.abs(this.vx); }
    if (this.by < R) { this.by = R; this.vy = Math.abs(this.vy); }
    if (this.vy > 0 && this.by + R >= PY && this.by - R <= PY + B.PADDLE_H && Math.abs(this.bx - this.paddleX) <= PW / 2 + R) {
      const offset = clamp((this.bx - this.paddleX) / (PW / 2), -1, 1);
      this.vx = this.speed * offset * 0.9;
      this.vy = -Math.sqrt(Math.max(this.speed * this.speed - this.vx * this.vx, this.speed * this.speed * 0.25));
      this.by = PY - R;
      this.fx.vibrate(5);
    }
    const col = Math.trunc(this.bx / this.brickW), row = Math.trunc((this.by - B.TOP) / B.BRICK_H);
    if (this.by >= B.TOP && col >= 0 && col < B.COLS && row >= 0 && row < B.ROWS && this.alive[row * B.COLS + col]) {
      this.alive[row * B.COLS + col] = false; this.vy = -this.vy; this.score += 10; this.fx.vibrate(8);
      if (!this.alive.some(Boolean)) {
        this.speed *= 1.1; this.alive.fill(true);
        this.vx = clamp(this.vx, -this.speed, this.speed); this.vy = -this.speed;
      }
    }
    if (this.by > Screen.H + R) { this.status = Status.OVER; this.fx.vibrate(60); }
  }
  render(c) {
    const B = BricksGame, BW = this.brickW;
    c.clear(Palette.BG);
    const colors = [Palette.WARN, Palette.GOLD, Palette.ACCENT, Palette.FG, Palette.DIM];
    for (let r = 0; r < B.ROWS; r++) for (let col = 0; col < B.COLS; col++)
      if (this.alive[r * B.COLS + col]) c.rect(col * BW + 1, B.TOP + r * B.BRICK_H + 1, BW - 2, B.BRICK_H - 2, colors[r % colors.length]);
    c.rect(this.paddleX - this.paddleW / 2, this.paddleY, this.paddleW, B.PADDLE_H, Palette.FG);
    c.circle(this.bx, this.by, B.RADIUS, Palette.GOLD);
  }
}

// ---------- games/dodge ----------
class DodgeGame {
  static MAX = 64; static SIZE = 12;
  get playerY() { return Screen.H - 30; }
  status = Status.PLAYING; survived = 0;
  hx = new Float32Array(64); hy = new Float32Array(64); hw = new Float32Array(64); hv = new Float32Array(64); live = new Array(64).fill(false);
  get score() { return Math.trunc(this.survived * 10); }
  reset(seed) {
    this.rng = makeRng(seed); this.survived = 0; this.spawnTimer = 0; this.playerX = Screen.W / 2;
    this.live.fill(false); this.status = Status.PLAYING;
  }
  step(dt, input) {
    const D = DodgeGame, PY = this.playerY;
    this.survived += dt;
    if (input.touching) this.playerX = clamp(input.x, D.SIZE / 2, Screen.W - D.SIZE / 2);
    this.spawnTimer -= dt;
    if (this.spawnTimer <= 0) {
      this.spawn();
      // Wider screens get proportionally more hazards.
      this.spawnTimer = Math.max(0.55 - this.survived * 0.006, 0.18) * (180 / Screen.W);
    }
    const left = this.playerX - D.SIZE / 2;
    for (let i = 0; i < D.MAX; i++) {
      if (!this.live[i]) continue;
      this.hy[i] += this.hv[i] * dt;
      if (this.hy[i] > Screen.H) { this.live[i] = false; continue; }
      if (this.hy[i] + D.SIZE > PY && this.hy[i] < PY + D.SIZE && this.hx[i] + this.hw[i] > left && this.hx[i] < left + D.SIZE) {
        this.status = Status.OVER; this.fx.vibrate(60); return;
      }
    }
  }
  spawn() {
    const D = DodgeGame, i = this.live.indexOf(false);
    if (i < 0) return;
    const w = 12 + this.rng.nextFloat() * 22;
    this.hw[i] = w; this.hx[i] = this.rng.nextFloat() * (Screen.W - w); this.hy[i] = -D.SIZE;
    this.hv[i] = (90 + this.survived * 3 + this.rng.nextFloat() * 40) * Math.max(1, Screen.H / 320) ** 0.5; this.live[i] = true;
  }
  render(c) {
    const D = DodgeGame;
    c.clear(Palette.BG);
    for (let i = 0; i < D.MAX; i++) if (this.live[i]) c.rect(this.hx[i], this.hy[i], this.hw[i], D.SIZE, Palette.WARN);
    c.rect(this.playerX - D.SIZE / 2, this.playerY, D.SIZE, D.SIZE, Palette.ACCENT);
  }
}
