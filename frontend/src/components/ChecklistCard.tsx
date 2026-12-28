"use client";

import { useEffect, useMemo, useState } from "react";
import { Check } from "lucide-react";

export type ChecklistItem = {
  text: string;
  tag?: string;
  checked?: boolean;
};

function hashText(value: string): string {
  let hash = 2166136261;
  for (let i = 0; i < value.length; i++) {
    hash ^= value.charCodeAt(i);
    hash = Math.imul(hash, 16777619);
  }
  return (hash >>> 0).toString(36);
}

export function ChecklistCard({ title, items }: { title: string; items: ChecklistItem[] }) {
  const storageKey = useMemo(() => {
    const signature = `${title}|${items.map(i => i.text).join("|")}`;
    return `aura.checklist.${hashText(signature)}`;
  }, [title, items]);

  const [checks, setChecks] = useState<Record<string, boolean>>({});

  useEffect(() => {
    try {
      const saved = localStorage.getItem(storageKey);
      if (saved) setChecks(JSON.parse(saved) as Record<string, boolean>);
    } catch {
      // Keep interactive in-memory state if localStorage is unavailable.
    }
  }, [storageKey]);

  function toggle(item: ChecklistItem) {
    setChecks(prev => {
      const current = prev[item.text] ?? !!item.checked;
      const next = { ...prev, [item.text]: !current };
      try {
        localStorage.setItem(storageKey, JSON.stringify(next));
      } catch {
        // Ignore storage quota errors.
      }
      return next;
    });
  }

  const doneCount = items.reduce((sum, item) => sum + ((checks[item.text] ?? !!item.checked) ? 1 : 0), 0);
  const progress = items.length ? Math.round((doneCount / items.length) * 100) : 0;

  return (
    <section className="checklistCard motion-safe:animate-rise-fast" aria-label={title}>
      <div className="checklistHead">
        <strong>{title}</strong>
        <span className="checklistCount">{doneCount}/{items.length}</span>
      </div>
      <div className={`checklistBar ${doneCount > 0 ? "isVisible" : ""}`} aria-hidden="true">
        <span style={{ width: `${progress}%` }}/>
      </div>
      <div className="checklistList" role="group" aria-label={title}>
        {items.map((item, idx) => {
          const isChecked = checks[item.text] ?? !!item.checked;
          return (
            <button key={`${idx}-${item.text}`} type="button" role="checkbox" aria-checked={isChecked}
              className={`checklistRow motion-safe:transition-colors motion-safe:duration-150 motion-safe:active:scale-[0.99] ${isChecked ? "isChecked" : ""}`}
              onClick={() => toggle(item)}>
              <span className="checkCircle motion-safe:transition-all motion-safe:duration-200">
                {isChecked && <Check size={12} strokeWidth={3} className="motion-safe:animate-pop"/>}
              </span>
              <span className="checkText">{item.text}</span>
              {item.tag && <span className="checkTag">{item.tag}</span>}
            </button>
          );
        })}
      </div>
    </section>
  );
}
