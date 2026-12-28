"use client";

import { useEffect, useRef, useState } from "react";
import { ChevronDown, LockKeyhole, Mic, Pause, Play, Square } from "lucide-react";
import { useAudioAnalyzer } from "../hooks/useAudioAnalyzer";
import { OrbRenderer, type OrbVariant } from "./orb/OrbRenderer";
import { displayName, type Model } from "../app/models";
import { Mark } from "../app/artwork";
import { VoiceStage } from "../../components/VoiceStage";
import type { OrbProps } from "./orb/types";

const titles = {
  idle: "Ready to listen",
  requesting: "Allow your microphone",
  listening: "Listening",
  demo: "Demo playing",
  error: "Microphone unavailable",
};

type Props = {
  variant: OrbVariant;
  model?: Model;
  openModels: () => void;
};

function InputLevel({ audio, preview }: Pick<OrbProps, "audio"> & { preview: boolean }) {
  const meter = useRef<HTMLMeterElement>(null);
  useEffect(() => {
    const timer = window.setInterval(() => {
      if (meter.current) meter.current.value = audio.current.volume;
    }, 40);
    return () => window.clearInterval(timer);
  }, [audio]);
  return <label className="orbLabel">{preview ? "Demo level" : "Mic input"}
    <meter ref={meter} min="0" max="1" value={0}/>
  </label>;
}

export function VoiceWorkspace({ model, variant, openModels }: Props) {
  const { audio, state, error, listen, demo, stop } = useAudioAnalyzer();
  const [reduced, setReduced] = useState(false);
  const mic = state === "listening" || state === "requesting";
  const preview = state === "demo";
  const name = model && displayName(model);

  useEffect(() => {
    const preference = window.matchMedia("(prefers-reduced-motion: reduce)");
    const sync = () => setReduced(preference.matches);
    sync();
    preference.addEventListener("change", sync);
    return () => preference.removeEventListener("change", sync);
  }, []);

  return <main className="voice">
    <button className="modelLink" onClick={openModels} aria-label="Open model library">
      {model && <Mark model={model.name}/>}
      <span>{name ? [name.name, name.variant].filter(Boolean).join(" ") : "Choose model"}</span>
      <ChevronDown size={15}/>
    </button>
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
        <button className="micAction" onClick={mic ? stop : listen}>
          {mic ? <Square size={15} fill="currentColor"/> : <Mic size={18}/>}
          {mic ? state === "requesting" ? "Cancel" : "Stop listening" : "Start listening"}
        </button>
        <button className="demoAction" onClick={preview ? stop : demo}>
          {preview ? <Square size={14} fill="currentColor"/> : <Play size={14} fill="currentColor"/>}
          {preview ? "Stop demo" : "Try demo"}
        </button>
      </>}
    />
    <footer>
      <span><LockKeyhole size={14}/> Audio stays on this device</span>
      <button onClick={() => setReduced(value => !value)} aria-pressed={reduced}>
        {reduced ? <Play size={14}/> : <Pause size={14}/>}
        {reduced ? "Full motion" : "Reduce motion"}
      </button>
    </footer>
  </main>;
}
