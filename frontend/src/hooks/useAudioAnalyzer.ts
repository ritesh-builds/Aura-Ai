"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import type { AudioFeatures, OrbState } from "../components/orb/types";

const silence = (): AudioFeatures => ({ volume: 0, bass: 0, mid: 0, treble: 0 });

function microphoneReader(context: AudioContext, stream: MediaStream) {
  const input = context.createMediaStreamSource(stream);
  const analyser = context.createAnalyser();
  analyser.fftSize = 1024;
  analyser.smoothingTimeConstant = 0.32;
  input.connect(analyser); // No connection to the speakers.
  const samples = new Float32Array(analyser.fftSize);
  const bins = new Uint8Array(analyser.frequencyBinCount);
  const hz = context.sampleRate / analyser.fftSize;

  function band(low: number, high: number) {
    const start = Math.ceil(low / hz);
    const end = Math.min(bins.length, Math.ceil(high / hz));
    let sum = 0;
    for (let i = start; i < end; i++) sum += bins[i];
    return sum / (255 * Math.max(1, end - start));
  }

  return (): AudioFeatures => {
    analyser.getFloatTimeDomainData(samples);
    analyser.getByteFrequencyData(bins);
    let power = 0;
    for (const sample of samples) power += sample * sample;
    const rms = Math.sqrt(power / samples.length);
    // Map speech across a 46 dB range so quiet syllables still drive motion.
    const decibels = 20 * Math.log10(Math.max(rms, 1e-6));
    const volume = Math.min(1, Math.max(0, (decibels + 63) / 46));
    return { volume, bass: band(60, 260), mid: band(260, 2200), treble: band(2200, 8000) };
  };
}

function demoReader(seconds: number): AudioFeatures {
  // A silent series of syllable-like pulses with rests.
  const pulse = Math.sin(seconds * 9) ** 2;
  const envelope = Math.max(0, Math.sin(seconds * 2.3) + 0.35);
  const volume = Math.min(1, envelope * (0.26 + pulse * 0.55));
  return {
    volume, bass: volume * 0.84,
    mid: volume * (0.65 + 0.32 * Math.sin(seconds * 6)),
    treble: volume * pulse,
  };
}

export function useAudioAnalyzer() {
  const [state, setState] = useState<OrbState>("idle");
  const [error, setError] = useState("");
  const audio = useRef(silence());
  const session = useRef(0);
  const stream = useRef<MediaStream | null>(null);
  const context = useRef<AudioContext | null>(null);
  const frame = useRef(0);

  const release = useCallback(() => {
    session.current++;
    cancelAnimationFrame(frame.current);
    stream.current?.getTracks().forEach(track => track.stop());
    stream.current = null;
    if (context.current) void context.current.close().catch(() => {});
    context.current = null;
    audio.current = silence();
  }, []);

  const stop = useCallback(() => {
    release();
    setState("idle");
    setError("");
  }, [release]);

  useEffect(() => {
    const hide = () => { if (document.hidden) stop(); };
    const escape = (e: KeyboardEvent) => { if (e.key === "Escape") stop(); };
    document.addEventListener("visibilitychange", hide);
    window.addEventListener("pagehide", stop);
    window.addEventListener("keydown", escape);
    return () => {
      document.removeEventListener("visibilitychange", hide);
      window.removeEventListener("pagehide", stop);
      window.removeEventListener("keydown", escape);
      release();
    };
  }, [release, stop]);

  function sample(read: (seconds: number) => AudioFeatures) {
    const start = performance.now();
    let previous = start;
    const tick = (now: number) => {
      const next = read((now - start) / 1000);
      const current = audio.current;
      // Short attack and slower release in milliseconds, independent of frame rate.
      const elapsed = Math.max(0, now - previous);
      previous = now;
      for (const key of ["volume", "bass", "mid", "treble"] as const) {
        const smoothing = 1 - Math.exp(-elapsed / (next[key] > current[key] ? 12 : 62));
        current[key] += (next[key] - current[key]) * smoothing;
      }
      frame.current = requestAnimationFrame(tick);
    };
    frame.current = requestAnimationFrame(tick);
  }

  function demo() {
    stop();
    setState("demo");
    sample(demoReader);
  }

  async function listen() {
    stop();
    const id = session.current;
    setState("requesting");
    function fail(message: string) {
      if (id !== session.current) return;
      release();
      setError(message);
      setState("error");
    }
    if (!navigator.mediaDevices?.getUserMedia || !window.AudioContext) {
      fail("Microphone access needs a supported browser on localhost or HTTPS.");
      return;
    }
    try {
      const engine = new AudioContext();
      context.current = engine;
      await engine.resume();
      if (id !== session.current) return;
      const input = await navigator.mediaDevices.getUserMedia({ audio: true });
      // The permission prompt can resolve after Stop or navigation.
      if (id !== session.current) {
        input.getTracks().forEach(track => track.stop());
        return;
      }
      stream.current = input;
      input.getAudioTracks().forEach(track => {
        track.onended = () => fail("Microphone disconnected. Reconnect it to try again.");
      });
      sample(microphoneReader(engine, input));
      setState("listening");
    } catch (cause) {
      const name = cause instanceof DOMException ? cause.name : "";
      fail(name === "NotAllowedError" ? "Allow microphone access in your browser, then try again."
        : name === "NotFoundError" ? "No microphone found. Connect one or try the demo."
        : "Microphone unavailable. Check your input device or try the demo.");
    }
  }

  return { state, audio, error, listen, demo, stop };
}
