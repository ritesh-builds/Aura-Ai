"use client";

import { useMemo, useState } from "react";
import { MessageSquare, PanelLeftClose, Plus, RefreshCw, Search, X } from "lucide-react";

export type ChatSummary = { id: string; title: string; revision: number; updatedAt: number };
export type StorageState = "checking" | "ready" | "disabled" | "offline";

type Props = {
  saved: ChatSummary[];
  local: ChatSummary[];
  selected?: string;
  storage: StorageState;
  atRisk: boolean;
  hasConflict: boolean;
  busy: boolean;
  close: () => void;
  start: () => void;
  open: (item: ChatSummary) => void;
  refresh: () => void;
};

function groupChats(items: ChatSummary[], query: string, today: number) {
  const start = new Date(today);
  start.setDate(start.getDate() - 1);
  const yesterday = start.getTime();
  start.setDate(start.getDate() - 6);
  const week = start.getTime();
  const groups: ChatSummary[][] = [[], [], [], []];
  for (const item of items) {
    if (!item.title.toLowerCase().includes(query)) continue;
    const time = item.updatedAt;
    groups[time >= today ? 0 : time >= yesterday ? 1 : time >= week ? 2 : 3].push(item);
  }
  return groups;
}

const labels = ["Today", "Yesterday", "Previous 7 days", "Older"];

export function ChatHistory({ saved, local, selected, storage, atRisk, hasConflict, busy, close, start, open, refresh }: Props) {
  const [filter, setFilter] = useState("");
  const query = filter.trim().toLowerCase();
  const today = new Date().setHours(0, 0, 0, 0);
  const groups = useMemo(() => groupChats(saved, query, today), [saved, query, today]);
  const tab = local.filter(item => item.title.toLowerCase().includes(query));
  const empty = !tab.length && groups.every(group => !group.length);

  function list(label: string, items: ChatSummary[]) {
    if (!items.length) return null;
    return <div className="historyGroup" key={label}>
      <h3>{label}</h3>
      {items.map(item => <button key={item.id} title={item.title} disabled={busy}
        aria-current={item.id === selected ? "true" : undefined} onClick={() => open(item)}>
        <MessageSquare size={15}/><span>{item.title}</span>
      </button>)}
    </div>;
  }

  return <aside className="historyPanel" aria-label="Chat history">
    <div className="historyHeading">
      <h2>Chats</h2>
      <button className="chatIcon" aria-label="Collapse chat history" onClick={close}><PanelLeftClose size={18}/></button>
    </div>
    <button className="newThread" onClick={() => { setFilter(""); start(); }} disabled={busy}>
      <Plus size={17}/>New chat
    </button>
    <div className="historySearch">
      <Search size={15}/>
      <input aria-label="Search chats" placeholder="Search chats" value={filter}
        onChange={event => setFilter(event.target.value)}/>
      {filter && <button aria-label="Clear search" onClick={() => setFilter("")}><X size={15}/></button>}
    </div>
    <div className="historyList" tabIndex={0} aria-label="Conversations" role="region">
      {list("Pending sync", tab)}
      {groups.map((items, index) => list(labels[index], items))}
      {empty && <p>{query ? "No matching chats" : storage === "checking" ? "Loading history…" : "No chats yet"}</p>}
    </div>
    <div className="historyFoot">
      <span role="status">{atRisk ? "Unsaved replies · Keep tab open" : hasConflict ? "Sync blocked · Check pending chats"
        : storage === "checking" ? "Checking MySQL…" : storage === "disabled" ? "MySQL profile disabled"
        : storage === "offline" ? "MySQL offline · Reconnecting" : local.length ? "Pending sync" : "MySQL connected"}</span>
      <button className="chatIcon" aria-label="Reload history" title="Reload history" disabled={busy || storage === "checking"}
        onClick={refresh}><RefreshCw size={15}/></button>
    </div>
  </aside>;
}
