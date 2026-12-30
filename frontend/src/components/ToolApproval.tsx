import { useEffect, useState } from "react";
import { ShieldCheck } from "lucide-react";

export type PendingApproval = {
  requestId: string;
  id: string;
  source: "HISTORY" | "MODEL" | "REDIRECT";
  target: string;
  expiresAt: number;
  signal: AbortSignal;
};

const reasons = {
  HISTORY: "This link came from an earlier message.",
  MODEL: "The model requested another page.",
  REDIRECT: "The website redirected to a new address.",
};

export function ToolApproval({ pending }: { pending: PendingApproval }) {
  const [now, setNow] = useState(() => Date.now());
  const [state, setState] = useState<"ready" | "sending" | "closed" | "failed">("ready");
  const seconds = Math.max(0, Math.ceil((pending.expiresAt - now) / 1000));
  const disabled = !seconds || state === "sending" || state === "closed";

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 500);
    return () => window.clearInterval(timer);
  }, []);

  async function decide(decision: "APPROVE" | "DENY") {
    if (disabled || pending.signal.aborted || Date.now() >= pending.expiresAt) return;
    setState("sending");
    try {
      const response = await fetch(`/api/v1/chat/${pending.requestId}/approval`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ approvalId: pending.id, decision }),
        signal: pending.signal,
      });
      setState(response.ok || response.status === 409 ? "closed" : "failed");
    } catch {
      if (!pending.signal.aborted) setState("failed");
    }
  }

  return (
    <section className="toolApproval motion-safe:animate-rise-fast" aria-label="Web Read approval">
      <div className="approvalTitle">
        <ShieldCheck size={17} aria-hidden="true"/>
        <strong role="status">Allow Web Read to open this link?</strong>
        <span role="timer">{seconds}s</span>
      </div>
      <p>{reasons[pending.source]} Permission applies to one GET request.</p>
      <code dir="ltr" tabIndex={0}>{pending.target}</code>
      <div className="approvalActions">
        {state === "failed" && <small role="alert">Could not confirm. Try again.</small>}
        <button type="button" disabled={disabled} onClick={() => void decide("DENY")}>Deny</button>
        <button type="button" disabled={disabled} onClick={() => void decide("APPROVE")}>Approve once</button>
      </div>
    </section>
  );
}
