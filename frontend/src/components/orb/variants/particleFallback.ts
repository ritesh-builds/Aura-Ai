// Precompute the projected grid once. Fewer points keep the software path light.
export function createParticleFallback(el: HTMLCanvasElement) {
  const ctx = el.getContext("2d");
  if (!ctx) return null;
  const points = Array.from({ length: 91 * 91 }, (_, i) => {
    const x = i % 91 - 45;
    const y = Math.floor(i / 91) - 45;
    const a = Math.atan2(y, x);
    const angle = Math.max(Math.abs(x), Math.abs(y)) * .037;
    const z = Math.cos(angle);
    const ring = Math.sin(angle);
    const rim = Math.exp(-16 * z * z);
    const seed = Math.abs(Math.sin(i * 117.3) * 4511) % 1;
    return {
      x: Math.cos(a) * ring, y: Math.sin(a) * ring,
      phase: 5 * a + 4 * z, detail: 17 * a - 9 * z,
      radius: 1 + (seed ** 6 - .15) * .11 * rim,
      alpha: (.06 + .125 * ring + .58 * rim) * (.32 + seed),
    };
  });
  return (t: number, level: number, bass: number, mid: number, high: number) => {
    ctx.clearRect(0, 0, el.width, el.height);
    ctx.save();
    ctx.translate(el.width / 2, el.height / 2);
    ctx.fillStyle = "white";
    ctx.globalCompositeOperation = "lighter";
    const dot = el.height * .005 * (1 + .2 * level);
    for (const p of points) {
      const wave = Math.sin(p.phase + t * 0.5) * (.014 + level * (.045 + .04 * mid))
                 + Math.sin(p.phase * 0.6 - t * 2.4) * level * .044 * bass
                 + Math.sin(p.detail - t) * (.016 + high * level * .036);
      const r = Math.min(el.width, el.height) * .385 * Math.min(1.28, p.radius + wave);
      ctx.globalAlpha = Math.min(1, p.alpha * (1 + .72 * level));
      ctx.beginPath();
      ctx.arc(r * p.x, r * p.y, dot / 2, 0, Math.PI * 2);
      ctx.fill();
    }
    ctx.restore();
  };
}
