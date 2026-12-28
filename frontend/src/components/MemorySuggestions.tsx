"use client";

import { useEffect, useState } from "react";
import { Bookmark, Check, X } from "lucide-react";

type Suggestion = { key: string; type: string; content: string; importance: number };
type Result = { state: "PENDING" | "READY" | "FAILED" | "BUSY"; suggestions: Suggestion[] };

function Fact({ fact, source, dismiss, index }: {
  fact: Suggestion; source?: string; dismiss: () => void; index: number;
}) {
  const [status, setStatus] = useState("");
  const saving = status === "Saving…";
  const saved = status === "Saved";
  const conflict = status === "Key already in use";
  async function save() {
    if (!source || saving || saved || conflict) return;
    setStatus("Saving…");
    try {
      const result = await fetch("/api/v1/memories", {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ ...fact, sourceConversationId: source, approved: true }),
      });
      if (result.ok) setStatus("Saved");
      else if (result.status === 409) setStatus("Key already in use");
      else setStatus("Could not save");
    } catch {
      setStatus("Could not save");
    }
  }

  return <div className="memoryFact motion-safe:animate-rise-fast [--rise:5px]"
    style={{ animationDelay: `${Math.min(index, 4) * 45}ms` }}>
    <small>{fact.type.toLowerCase()} · {fact.key}</small>
    <p>{fact.content}</p>
    <div className="memoryActions">
      {!saved && !conflict && <button className="motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" disabled={!source || saving} onClick={save}>
        <Bookmark size={14}/>Save
      </button>}
      {status && <span className={saved ? "motion-safe:animate-pop" : undefined} role="status">{saved && <Check size={14}/>}{status}</span>}
      <button className="motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" onClick={dismiss} disabled={saving}><X size={14}/>{saved ? "Close" : "Dismiss"}</button>
    </div>
  </div>;
}

export function MemorySuggestions({ requestId, source }: { requestId: string; source?: string }) {
  const [facts, setFacts] = useState<Suggestion[]>([]);
  const [notice, setNotice] = useState("");
  useEffect(() => {
    const controller = new AbortController();
    const started = Date.now();
    let timer: ReturnType<typeof setTimeout>;
    async function poll() {
      try {
        const response = await fetch("/api/v1/chat/" + requestId + "/suggestions", {
          signal: controller.signal, cache: "no-store",
        });
        if (controller.signal.aborted) return;
        if (response.status === 204) { setNotice(""); return; }
        if (!response.ok) throw Error();
        const data: Result = await response.json();
        if (controller.signal.aborted) return;
        if (data.state === "READY") {
          setNotice("");
          setFacts(data.suggestions);
          timer = setTimeout(() => setFacts([]), 5 * 60_000);
        } else if (data.state === "PENDING" && Date.now() - started < 65_000) {
          setNotice("Checking for memories…");
          timer = setTimeout(poll, 1200);
        } else {
          setNotice(data.state === "BUSY" ? "Memory check skipped · Busy" : "Memory check unavailable");
        }
      } catch {
        if (!controller.signal.aborted) setNotice("Memory check unavailable");
      }
    }
    void poll();
    return () => { controller.abort(); clearTimeout(timer); };
  }, [requestId]);

  if (notice) return <small role="status">{notice}</small>;
  if (!facts.length) return null;
  return <aside className="suggestions motion-safe:animate-rise-fast" aria-label="Memory suggestions">
    <strong>Remember this?</strong>
    {!source && <small>Saved chat history is required to save memories.</small>}
    {facts.map((fact, index) => <Fact key={fact.key} index={index} fact={fact} source={source}
      dismiss={() => setFacts(old => old.filter(item => item.key !== fact.key))}/>)}
  </aside>;
}
