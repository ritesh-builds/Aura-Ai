import type { RefObject } from "react";

export type AudioFeatures = {
  volume: number;
  bass: number;
  mid: number;
  treble: number;
};

export type OrbState = "idle" | "requesting" | "listening" | "demo" | "error";

export type OrbProps = {
  audio: RefObject<AudioFeatures>;
  state: OrbState;
  reduceMotion: boolean;
  color: string;
};
