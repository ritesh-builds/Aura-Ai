"use client";

import { useEffect, useRef, useState } from "react";
import type { OrbProps } from "../types";
import { createParticleFallback } from "./particleFallback";
import { particleFragment, particleVertex } from "./particleShaders";

function createProgram(gl: WebGL2RenderingContext) {
  const program = gl.createProgram();
  if (!program) return null;
  for (const [type, source] of [[gl.VERTEX_SHADER, particleVertex], [gl.FRAGMENT_SHADER, particleFragment]] as const) {
    const shader = gl.createShader(type);
    if (!shader) {
      gl.deleteProgram(program);
      return null;
    }
    gl.shaderSource(shader, source);
    gl.compileShader(shader);
    gl.attachShader(program, shader);
    gl.deleteShader(shader);
  }
  gl.linkProgram(program);
  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
    console.warn("Particle renderer could not link", gl.getProgramInfoLog(program));
    gl.deleteProgram(program);
    return null;
  }
  return program;
}

export function ParticleOrb(props: OrbProps) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const [failed, setFailed] = useState(false);
  const playback = useRef(props);
  useEffect(() => { playback.current = props; }, [props]);

  useEffect(() => {
    const el = canvas.current!;
    const gl = failed ? null : el.getContext("webgl2", { alpha: true, depth: false, antialias: false });
    const program = gl && createProgram(gl);
    if (!failed && (!gl || !program)) {
      setFailed(true);
      return;
    }
    const drawFallback = failed ? createParticleFallback(el) : null;
    const uniform = (name: string) => gl && program && gl.getUniformLocation(program, name);
    const viewport = uniform("viewport");
    const time = uniform("time");
    const sound = uniform("sound");
    const layer = uniform("layer");
    if (gl && program) {
      gl.useProgram(program);
      gl.enable(gl.BLEND);
      gl.blendFunc(gl.ONE, gl.ONE);
    }
    let frame = 0;
    let elapsed = 0;
    let last = 0;
    let settled = false;

    const render = (now: number) => {
      frame = requestAnimationFrame(render);
      const { audio, reduceMotion, state } = playback.current;
      const active = state === "listening" || state === "demo";
      if (reduceMotion && !active && settled) return;
      const delta = now - last;
      if (last && delta < (reduceMotion ? 90 : active ? 15 : 32)) return;
      if (last && !reduceMotion) elapsed += Math.min(delta, 70) / 1000;
      last = now;
      settled = reduceMotion && !active;
      const { volume, bass, mid, treble } = audio.current;
      const level = volume * (reduceMotion ? .13 : 1);
      if (!gl) {
        drawFallback?.(elapsed, level, bass, mid, treble);
        return;
      }
      gl.clear(gl.COLOR_BUFFER_BIT);
      gl.uniform1f(time, elapsed);
      gl.uniform4f(sound, level, level * bass, level * mid, level * treble);
      gl.uniform1i(layer, 0);
      gl.drawArrays(gl.POINTS, 0, 119 * 119);
      gl.uniform1i(layer, 1);
      gl.drawArrays(gl.POINTS, 0, 282 * 11);
    };

    const resize = () => {
      // Supersample the tiny dots even on standard-density laptop displays.
      const ratio = 2;
      el.width = Math.round(el.clientWidth * ratio);
      el.height = Math.round(el.clientHeight * ratio);
      gl?.viewport(0, 0, el.width, el.height);
      gl?.uniform2f(viewport, el.width, el.height);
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
      if (gl && program) gl.deleteProgram(program);
    };
  }, [failed]);

  // A WebGL canvas cannot be reused with a 2D context.
  const renderer = failed ? "particle-2d" : "particle";
  return <canvas key={renderer} ref={canvas} aria-hidden="true" data-renderer={renderer}/>;
}
