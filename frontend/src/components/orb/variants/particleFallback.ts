import { contourProfile } from "./particleShaders";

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
    const position = (a / (Math.PI * 2) + 1) * contourProfile.length;
    const start = Math.floor(position);
    const u = position - start;
    const profile = contourProfile[start % 32] * (1 - u) + contourProfile[(start + 1) % 32] * u;
    return {
      x: Math.cos(a) * ring, y: Math.sin(a) * ring,
      phase: 5 * a + 4 * z, detail: 17 * a - 9 * z,
      radius: profile + (seed ** 6 - .15) * .14 * rim,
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
    const expansion = level * (.156 + .051 * bass) + .004 * Math.sin(t);
    for (const p of points) {
      const wave = Math.sin(p.phase + t) * (.014 + level * (.069 + .114 * mid))
                 + Math.sin(p.detail - t) * (.016 + high * level * .036);
      const r = el.height * .36 * Math.min(1.36, p.radius + expansion + wave);
      ctx.globalAlpha = Math.min(1, p.alpha * (1 + .72 * level));
      ctx.fillRect(r * p.x - dot / 2, r * p.y - dot / 2, dot, dot);
    }
    ctx.restore();
  };
}
