import type { Metadata } from "next";
import "@fontsource-variable/inter";
import "./globals.css";
import "./voice.css";
import "./memories.css";
import "./chat.css";

export const metadata: Metadata = {
  title: "AURA AI · Local workspace",
  description: "Chat with local models, manage saved memories and visualize your voice with the Particle Orb.",
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return <html lang="en"><body>{children}</body></html>;
}
