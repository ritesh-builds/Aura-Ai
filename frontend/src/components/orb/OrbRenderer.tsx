import { ParticleOrb } from "./variants/ParticleOrb";
import type { OrbProps } from "./types";
import type { ComponentType } from "react";

export const orbRegistry = {
  particle: { label: "Particle Orb", render: ParticleOrb },
} satisfies Record<string, { label: string; render: ComponentType<OrbProps> }>;

export type OrbVariant = keyof typeof orbRegistry;

export function resolveOrb(key: string | null): OrbVariant {
  return key && Object.hasOwn(orbRegistry, key) ? key as OrbVariant : "particle";
}

export function OrbRenderer({ variant = "particle", ...props }: OrbProps & { variant?: OrbVariant }) {
  const Renderer = orbRegistry[variant].render;
  return <Renderer {...props}/>;
}
