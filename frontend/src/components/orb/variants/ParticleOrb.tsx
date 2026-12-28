"use client";

import { useEffect, useRef, useState } from "react";
import type { OrbProps } from "../types";
import { createParticleFallback } from "./particleFallback";
import { createParticleSurface } from "../../../../lib/particleSphere";

export function ParticleOrb(props: OrbProps) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const [failed, setFailed] = useState(false);
  const playback = useRef(props);
  useEffect(() => { playback.current = props; }, [props]);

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
    let previous = 0;
    let peak = 0;
    let settled = false;

    const render = (now: number) => {
      frame = requestAnimationFrame(render);
      const { audio, reduceMotion, state } = playback.current;
      const active = state === "listening" || state === "demo";
      if (reduceMotion && !active && settled) return;
      const delta = now - last;
      if (last && delta < (reduceMotion ? 90 : active && surface ? 15 : 32)) return;
      if (last && !reduceMotion) elapsed += Math.min(delta, 70) / 1000;
      last = now;
      settled = reduceMotion && !active;
      // The analyser already smooths the signal. Use it directly to avoid extra lag.
      const { volume, bass, mid, treble } = audio.current;
      const level = active ? volume * (reduceMotion ? .13 : 1) : 0;
      peak = active && !reduceMotion ? Math.max(level - previous, peak * Math.exp(-delta / 100)) : 0;
      previous = level;
      if (surface) surface.draw(elapsed, level, bass, mid, treble, peak);
      else drawFallback?.(elapsed, level, bass, mid, treble);
    };

    const resize = () => {
      const ratio = Math.min(2, 1536 / Math.max(1, el.clientWidth, el.clientHeight));
      el.width = Math.max(1, Math.round(el.clientWidth * ratio));
      el.height = Math.max(1, Math.round(el.clientHeight * ratio));
      settled = false;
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
