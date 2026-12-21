import type { Metadata } from "next";
import "@fontsource-variable/inter";
import "./globals.css";
import "./voice.css";
import "./memories.css";

export const metadata: Metadata = {
  title: "AURA · Personal AI",
  description: "Explore the voice-reactive Neural Orb and choose a local Ollama model.",
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return <html lang="en"><body>{children}</body></html>;
}
