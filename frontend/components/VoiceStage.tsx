import type { ReactNode } from "react";
import styles from "./VoiceStage.module.css";

type VoiceStageProps = {
  visual: ReactNode;
  status: string;
  detail: string;
  active: boolean;
  meter: ReactNode;
  controls: ReactNode;
};

export function VoiceStage({ visual, status, detail, active, meter, controls }: VoiceStageProps) {
  return (
    <section className={styles.stage} aria-label="AURA AI voice" data-active={active}>
      <div className={`${styles.visual} ${active ? "motion-safe:before:animate-halo" : ""}`} aria-hidden="true">{visual}</div>
      <div className={styles.panel}>
        <div className={styles.level}>{meter}</div>
        <div role="status">
          <h1 key={status} className={`${styles.title} motion-safe:animate-rise-fast`}>{status}</h1>
          <p key={detail} className={`${styles.detail} motion-safe:animate-rise-fast [animation-delay:35ms]`}>{detail}</p>
        </div>
        <div className={styles.controls}>{controls}</div>
      </div>
    </section>
  );
}
