"use client";

import { useEffect, useRef } from "react";
import type { AudioFeatures, OrbProps } from "../types";

const tau = Math.PI * 2;
const { sin, cos, PI } = Math;
const segments = Array.from({ length: 144 }, (_, i) => {
  const a = i * tau / 144;
  return { x: cos(a), z: sin(a), a };
});

// A deterministic distribution keeps the particles stable across repaints.
const particles = Array.from({ length: 1500 }, (_, i) => {
  const seed = Math.abs(sin(i * 117.3) * 4511) % 1;
  const y = (i + 0.5) / 750 - 1;
  return { y, radius: Math.sqrt(1 - y * y), angle: i * 2.39996, seed };
});

function drawOrb(ctx: CanvasRenderingContext2D, t: number, audio: AudioFeatures, ink: string, reduced: boolean) {
  const strength = reduced ? 0.12 : 1;
  const energy = audio.volume * strength;
  const bass = audio.bass * energy;
  const mid = audio.mid * energy;
  const high = audio.treble * energy;
  const radius = 120 + 2 * sin(t * 1.4) + 17 * energy;
  const light = "#fff4bf";

  function orbit(layer: number, front: boolean) {
    const phase = layer * 1.95 + t * 0.16;
    const width = 217 - layer * 20 + 20 * bass;
    const height = 44 + 17 * layer + 10 * sin(phase) + 29 * mid;
    const angle = [-0.29, 0.24, -0.79][layer] + 0.17 * sin(phase);
    ctx.save();
    ctx.rotate(angle);
    ctx.lineWidth = layer === 0 ? 0.92 : 0.68;
    if (layer === 1) ctx.setLineDash([1.6, 4]);
    const start = front ? 0 : PI;
    for (const halo of [false, true]) {
      if (halo && !front) break;
      ctx.strokeStyle = halo ? light : ink;
      ctx.globalAlpha = halo ? 0.63 : 0.51;
      ctx.beginPath();
      const end = halo ? Math.acos(Math.min(1, Math.sqrt(Math.max(0,
        (radius ** 2 - height ** 2) / (width ** 2 - height ** 2))))) : 0;
      ctx.ellipse(0, 0, width, height, 0, start + end, start + PI - end);
      ctx.stroke();
    }
    const pos = t * (0.39 + layer * 0.07) + [3.68, 0.49, 5.5][layer];
    if ((sin(pos) > 0) === front) {
      ctx.setLineDash([]);
      ctx.globalAlpha = 1;
      ctx.beginPath();
      ctx.arc(width * cos(pos), height * sin(pos), 3.8 - layer * 0.6 + high * 2, 0, tau);
      ctx.fillStyle = ink;
      ctx.fill();
      ctx.strokeStyle = light;
      ctx.stroke();
    }
    ctx.restore();
  }

  function cloud(front: boolean) {
    for (const p of particles) {
      const azimuth = p.angle + t * (0.13 + p.seed * 0.16);
      const depth = sin(azimuth) * p.radius;
      if ((depth > 0) !== front) continue;
      const gap = p.seed ** 3;
      const distance = radius + 6 + gap * (62 + 55 * high) + 9 * sin(azimuth * 3 + t);
      const x = cos(azimuth) * p.radius * distance * (1 + 0.28 * gap);
      const y = p.y * distance * 0.96;
      const inside = x*x + y*y < radius*radius;
      ctx.globalAlpha = (inside ? 0.19 : 0.7) * (1 - 0.75 * gap) + high * 0.12;
      ctx.fillStyle = inside && front ? light : ink;
      const size = (p.seed > 0.94 ? 1.95 : 1.12) * (1 + 0.4 * depth);
      ctx.fillRect(x, y, size, size);
    }
    ctx.globalAlpha = 1;
  }

  cloud(false);
  for (let i = 0; i < 3; i++) orbit(i, false);

  // Stack projected latitude contours back to front. Tilt the pole toward the
  // camera so each filled section hides the rear edge of the previous section.
  ctx.save();
  ctx.rotate(-0.46 + 0.16 * sin(t * 0.35));
  const tilt = 0.56 + 0.2 * sin(t * 0.47);
  // Moving bands of gold and bronze reflect across the curved surface.
  const shift = radius * (0.09 * sin(t * 0.86) + mid * 0.16);
  const metal = ctx.createLinearGradient(-radius + shift, -radius * 0.36,
                                        radius + shift, radius * 0.55);
  metal.addColorStop(0, "#794104");
  metal.addColorStop(0.15, "#dc9518");
  metal.addColorStop(0.27, "#ffdc74");
  metal.addColorStop(0.33, "#fff3b2");
  metal.addColorStop(0.43, "#e9ad34");
  metal.addColorStop(0.63, ink);
  metal.addColorStop(0.78, "#663203");
  metal.addColorStop(0.92, "#f5c451");
  metal.addColorStop(1, "#915307");
  const shade = ctx.createLinearGradient(-radius, -radius, radius, radius);
  shade.addColorStop(0, "#7b4102");
  shade.addColorStop(0.28, "#a4600a");
  shade.addColorStop(0.57, "#fff6bc");
  shade.addColorStop(0.85, "#efb33d");
  shade.addColorStop(1, light);
  ctx.fillStyle = metal;
  ctx.strokeStyle = shade;
  for (let i = 0; i <= 112; i++) {
    const latitude = PI * (i / 112 - 0.5);
    const ring = cos(latitude);
    const y = sin(latitude);
    ctx.beginPath();
    for (const v of segments) {
      const phase = v.a + t * 0.32;
      const fold = sin(3 * phase + 4.2 * y + 0.9 * sin(2 * phase - t * 0.61));
      const ripple = sin(6 * phase - 6.5 * y - t * 1.1);
      const deformation = ring * (fold * (0.025 + 0.19 * bass)
        + ripple * (0.011 + 0.11 * high) + 0.023 * sin(phase - 5 * y));
      const r = radius * (1 + deformation);
      const py = y + ring * (fold * (0.061 + mid * 0.14) + 0.033 * sin(2 * phase - t * 0.67 + y * 6));
      const z = v.z * ring;
      const depth = py * sin(tilt) + z * cos(tilt);
      const scale = r / (1 - depth * 0.08);
      ctx.lineTo(v.x * ring * scale, (py * cos(tilt) - z * sin(tilt)) * scale);
    }
    ctx.closePath();
    ctx.fill();
    ctx.lineWidth = 0.72 + 0.46 * mid;
    ctx.globalAlpha = 0.82;
    ctx.stroke();
    ctx.globalAlpha = 1;
  }
  ctx.restore();
  cloud(true);
  for (let i = 0; i < 3; i++) orbit(i, true);
}

export function NeuralOrb({ audio, state, color, reduceMotion }: OrbProps) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const time = useRef(0);

  useEffect(() => {
    const el = canvas.current!;
    const ctx = el.getContext("2d");
    if (!ctx) return;
    let frame = 0;
    let last = 0;
    const live = state === "demo" || state === "listening";

    function render(now: number) {
      if (!reduceMotion || live) frame = requestAnimationFrame(render);
      if (last && now - last < (reduceMotion ? 90 : live ? 20 : 36)) return;
      if (!reduceMotion && last) time.current += Math.min(70, now - last) / 1000;
      last = now;
      const scale = el.width / 560;
      ctx!.setTransform(1, 0, 0, 1, 0, 0);
      ctx!.clearRect(0, 0, el.width, el.height);
      ctx!.setTransform(scale, 0, 0, scale, el.width / 2, el.height / 2);
      drawOrb(ctx!, time.current, audio.current, color, reduceMotion);
    }

    function resize() {
      const ratio = Math.min(2, window.devicePixelRatio || 1);
      el.width = Math.round(el.clientWidth * ratio);
      el.height = Math.round(el.clientHeight * ratio);
      cancelAnimationFrame(frame);
      last = 0;
      render(performance.now());
    }
    const observer = new ResizeObserver(resize);
    observer.observe(el);
    return () => { cancelAnimationFrame(frame); observer.disconnect(); };
  }, [audio, color, reduceMotion, state]);

  return <canvas ref={canvas} aria-hidden="true"/>;
}
