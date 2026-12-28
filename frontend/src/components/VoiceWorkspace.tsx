"use client";

import { useEffect, useRef, useState } from "react";
import { LockKeyhole, Mic, Pause, Play, Square } from "lucide-react";
import { useAudioAnalyzer } from "../hooks/useAudioAnalyzer";
import { OrbRenderer, type OrbVariant } from "./orb/OrbRenderer";
import { ModelPicker, type ModelSelection } from "./ModelPicker";
import { VoiceStage } from "../../components/VoiceStage";
import type { OrbProps } from "./orb/types";

const titles = {
  idle: "Ready to listen",
  requesting: "Allow your microphone",
  listening: "Listening",
  demo: "Demo playing",
  error: "Microphone unavailable",
};

type Props = ModelSelection & { variant: OrbVariant };

function InputLevel({ audio, preview }: Pick<OrbProps, "audio"> & { preview: boolean }) {
  const meter = useRef<HTMLMeterElement>(null);
  useEffect(() => {
    const timer = window.setInterval(() => {
      if (meter.current) meter.current.value = audio.current.volume;
    }, 40);
    return () => window.clearInterval(timer);
  }, [audio]);
  return <label className="orbLabel motion-safe:animate-rise-fast">{preview ? "Demo level" : "Mic input"}
    <meter ref={meter} min="0" max="1" value={0}/>
  </label>;
}

export function VoiceWorkspace({ variant, ...selection }: Props) {
  const { audio, state, error, listen, demo, stop } = useAudioAnalyzer();
  const [reduced, setReduced] = useState(false);
  const mic = state === "listening" || state === "requesting";
  const preview = state === "demo";

  useEffect(() => {
    const preference = window.matchMedia("(prefers-reduced-motion: reduce)");
    const sync = () => setReduced(preference.matches);
    sync();
    preference.addEventListener("change", sync);
    return () => preference.removeEventListener("change", sync);
  }, []);

  return <main className="voice motion-safe:animate-rise" data-reduced={reduced}>
    <ModelPicker {...selection}/>
    <VoiceStage
      visual={<OrbRenderer variant={variant} audio={audio} state={state}
        reduceMotion={reduced} color="#ffffff"/>}
      status={titles[state]}
      active={state === "listening" || preview}
      detail={error || (preview ? "Simulated input · Microphone off"
        : state === "requesting" ? "Allow access in your browser to start."
        : mic ? "Press Esc to stop listening."
        : "Watch the particles respond to your voice.")}
      meter={preview || state === "listening" ? <InputLevel audio={audio} preview={preview}/> : null}
      controls={<>
        <button className="micAction motion-safe:transition-all motion-safe:duration-200 motion-safe:ease-out motion-safe:hover:-translate-y-0.5 motion-safe:active:scale-[0.97]" onClick={mic ? stop : listen}>
          {mic ? <Square size={15} fill="currentColor"/> : <Mic size={18}/>}
          {mic ? state === "requesting" ? "Cancel" : "Stop listening" : "Start listening"}
        </button>
        <button className="demoAction motion-safe:transition-all motion-safe:duration-200 motion-safe:ease-out motion-safe:hover:-translate-y-0.5 motion-safe:active:scale-[0.97]" onClick={preview ? stop : demo}>
          {preview ? <Square size={14} fill="currentColor"/> : <Play size={14} fill="currentColor"/>}
          {preview ? "Stop demo" : "Try demo"}
        </button>
      </>}
    />
    <footer>
      <span><LockKeyhole size={14}/> Audio stays on this device</span>
      <button className="motion-safe:transition-colors motion-safe:duration-200 motion-safe:active:scale-95" onClick={() => setReduced(value => !value)} aria-pressed={reduced}>
        {reduced ? <Play size={14}/> : <Pause size={14}/>}
        {reduced ? "Full motion" : "Reduce motion"}
      </button>
    </footer>
  </main>;
}
