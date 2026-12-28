"use client";

import { useEffect, useLayoutEffect, useRef, useState } from "react";
import type { OrbProps } from "../types";
import { createParticleFallback } from "./particleFallback";
import { createParticleSurface } from "../../../../lib/particleSphere";

export function ParticleOrb(props: OrbProps) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const [failed, setFailed] = useState(false);
  const playback = useRef(props);
  useLayoutEffect(() => { playback.current = props; }, [props]);

  useEffect(() => {
    const el = canvas.current!;
    const gl = failed ? null : el.getContext("webgl", { alpha: false, depth: false, antialias: false });
    let surface: ReturnType<typeof createParticleSurface> | undefined;
    if (!failed) {
      try {
        if (gl) surface = createParticleSurface(gl);
      } catch {
        // A fresh canvas below can still render if the GPU rejects the shaders.
      }
      if (!surface) {
        setFailed(true);
        return;
      }
    }
    const drawFallback = failed ? createParticleFallback(el) : null;
    let frame = 0;
    let elapsed = 0;
    let last = 0;
    let nextDraw = 0;
    let wasActive = false;
    let releaseStart = 0;
    let previous = 0;
    // Keep only the last visual levels. The analyser can release the mic immediately.
    const levels = { volume: 0, bass: 0, mid: 0, treble: 0 };
    let peak = 0;
    let settled = false;

    const render = (now: number) => {
      frame = requestAnimationFrame(render);
      const { audio, reduceMotion, state } = playback.current;
      const active = state === "listening" || state === "demo";
      if (reduceMotion && !active && settled) return;
      if (active !== wasActive) {
        if (!active) releaseStart = now;
        wasActive = active;
        nextDraw = 0;
      }
      if (now < nextDraw - 1) return;
      const delta = last ? now - last : 0;
      if (!reduceMotion) elapsed += Math.min(delta, 70) / 1000;
      last = now;
      settled = reduceMotion && !active;

      // Live input is already smoothed by the analyser. Ease only the release.
      if (active) Object.assign(levels, audio.current);
      const progress = releaseStart ? Math.min(1, (now - releaseStart) / 240) : 1;
      const gain = active ? (reduceMotion ? .12 : 1) : reduceMotion ? 0 : (1 - progress) ** 2;
      const level = levels.volume * gain;
      const bass = levels.bass * gain;
      const mid = levels.mid * gain;
      const treble = levels.treble * gain;
      peak = reduceMotion ? 0 : Math.max(level - previous, peak * Math.exp(-delta / 90));
      previous = level;

      // Carry fractional frame time on high-refresh displays.
      const fps = reduceMotion ? 12 : (active || gain > 0) && surface ? 60 : 30;
      const interval = 1000 / fps;
      nextDraw = (nextDraw && now - nextDraw < interval ? nextDraw : now) + interval;
      if (surface) surface.draw(elapsed, level, bass, mid, treble, peak);
      else drawFallback?.(elapsed, level, bass, mid, treble);
    };

    const resize = () => {
      const ratio = Math.min(2, 1536 / Math.max(1, el.clientWidth, el.clientHeight));
      el.width = Math.max(1, Math.round(el.clientWidth * ratio));
      el.height = Math.max(1, Math.round(el.clientHeight * ratio));
      settled = false;
      nextDraw = 0;
      last = 0;
    };
    const observer = new ResizeObserver(resize);
    const fallback = () => setFailed(true);
    el.addEventListener("webglcontextlost", fallback);
    observer.observe(el);
    resize();
    frame = requestAnimationFrame(render);
    return () => {
      cancelAnimationFrame(frame);
      observer.disconnect();
      el.removeEventListener("webglcontextlost", fallback);
      surface?.dispose();
    };
  }, [failed]);

  // A WebGL canvas cannot be reused with a 2D context.
  const renderer = failed ? "particle-2d" : "particle";
  return <canvas key={renderer} ref={canvas} aria-hidden="true" data-renderer={renderer}/>;
}
