"use client";

import { useEffect, useLayoutEffect, useMemo, useRef, useState, type RefObject } from "react";
import { ArrowLeft, Check, Ellipsis, MessageSquare, PanelLeftClose, Pencil, Pin, PinOff, Plus,
  RefreshCw, RotateCcw, Search, Trash2, X } from "lucide-react";
import { partitionChats, type ChatSummary, type HistoryAction } from "./chatHistoryStore";

type Menu = { item: ChatSummary; trigger: HTMLButtonElement };
type Confirmation =
  | { action: "TRASH" | "RENAME" | "PURGE"; item: ChatSummary }
  | { action: "DISCARD_PENDING"; item: ChatSummary }
  | { action: "BULK_TRASH"; items: ChatSummary[] }
  | { action: "CLEAR_TRASH"; items: ChatSummary[] };
export type StorageState = "checking" | "ready" | "disabled" | "offline";

type Props = {
  collapseButton: RefObject<HTMLButtonElement | null>;
  saved: ChatSummary[];
  pendingIds: Set<string>;
  manage: (item: ChatSummary, action: HistoryAction, title?: string) => Promise<void>;
  manageMany: (items: ChatSummary[], action: "TRASH" | "PURGE") => Promise<number>;
  discardPending: (localId: string) => Promise<void>;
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

function groupChats(items: ChatSummary[], today: number) {
  const start = new Date(today);
  start.setDate(start.getDate() - 1);
  const yesterday = start.getTime();
  start.setDate(start.getDate() - 6);
  const week = start.getTime();
  const groups: ChatSummary[][] = [[], [], [], []];
  for (const item of items) {
    const time = item.updatedAt;
    groups[time >= today ? 0 : time >= yesterday ? 1 : time >= week ? 2 : 3].push(item);
  }
  return groups;
}

const labels = ["Today", "Yesterday", "Previous 7 days", "Older"];

export function ChatHistory({ collapseButton, saved, local, selected, storage, atRisk, hasConflict,
  busy, close, start, open, refresh, pendingIds, manage, manageMany, discardPending }: Props) {
  const [filter, setFilter] = useState("");
  const [trashView, setTrashView] = useState(false);
  const [selecting, setSelecting] = useState(false);
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [menu, setMenu] = useState<Menu>();
  const [confirmation, setConfirmation] = useState<Confirmation>();
  const [name, setName] = useState("");
  const [feedback, setFeedback] = useState("");
  const panel = useRef<HTMLElement>(null);
  const actions = useRef<HTMLDivElement>(null);
  const dialog = useRef<HTMLDialogElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const query = filter.trim().toLowerCase();
  const today = new Date().setHours(0, 0, 0, 0);
  const { pinned, active, trash } = useMemo(() => partitionChats(saved, query), [saved, query]);
  const groups = useMemo(() => groupChats(active, today), [active, today]);
  const tab = local.filter(item => item.title.toLowerCase().includes(query));
  const selectable = useMemo(() => [...pinned, ...active].filter(item => !pendingIds.has(item.id)), [pinned, active, pendingIds]);
  const empty = trashView ? !trash.length : !tab.length && !pinned.length && !active.length;
  const disabled = busy || storage !== "ready";

  useLayoutEffect(() => {
    const box = actions.current;
    if (!menu || !box || !panel.current) return;
    const bounds = panel.current.getBoundingClientRect();
    const rect = menu.trigger.getBoundingClientRect();
    const above = rect.top - bounds.top - box.offsetHeight - 4;
    box.style.top = Math.max(4, rect.bottom + box.offsetHeight + 8 > bounds.bottom
      ? above : rect.bottom - bounds.top + 4) + "px";
    box.querySelector("button")?.focus({ preventScroll: true });
    const outside = (event: Event) => {
      const target = event.target as Node;
      if (!box.contains(target) && !menu.trigger.contains(target)) setMenu(undefined);
    };
    const dismiss = () => setMenu(undefined);
    document.addEventListener("pointerdown", outside);
    document.addEventListener("focusin", outside);
    window.addEventListener("resize", dismiss);
    return () => {
      document.removeEventListener("pointerdown", outside);
      document.removeEventListener("focusin", outside);
      window.removeEventListener("resize", dismiss);
    };
  }, [menu]);

  useEffect(() => {
    if (!confirmation) return;
    dialog.current?.showModal();
    input.current?.select();
  }, [confirmation]);

  function swapView() {
    setTrashView(value => !value);
    setSelecting(false);
    setSelectedIds(new Set());
    setFilter("");
    setFeedback("");
    setMenu(undefined);
  }

  function togglePick(id: string) {
    setSelectedIds(prev => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  async function run(item: ChatSummary, action: HistoryAction, title?: string) {
    setFeedback("");
    setMenu(undefined);
    try {
      await manage(item, action, title);
      setFeedback({ PIN: "Chat pinned", UNPIN: "Chat unpinned", RENAME: "Chat renamed",
        TRASH: "Moved to Trash", RESTORE: "Chat restored", PURGE: "Removed from Trash" }[action]);
      if (action === "RENAME") setFilter("");
      if (action === "RESTORE") { setTrashView(false); setFilter(""); }
    } catch (error) {
      setFeedback(error instanceof Error && error.name === "Error" ? error.message
        : "Could not confirm the change. Reload history.");
    } finally {
      setConfirmation(undefined);
    }
  }

  async function runConfirm() {
    if (!confirmation) return;
    setFeedback("");
    try {
      if (confirmation.action === "DISCARD_PENDING") {
        await discardPending(confirmation.item.id);
        setFeedback("Pending chat discarded");
      } else if (confirmation.action === "BULK_TRASH") {
        const count = await manageMany(confirmation.items, "TRASH");
        setSelecting(false);
        setSelectedIds(new Set());
        setFeedback(`Moved ${count} chat${count === 1 ? "" : "s"} to Trash`);
      } else if (confirmation.action === "CLEAR_TRASH") {
        const count = await manageMany(confirmation.items, "PURGE");
        setFeedback(`Cleared ${count} chat${count === 1 ? "" : "s"} from Trash`);
      } else {
        await run(confirmation.item, confirmation.action, name);
        return;
      }
    } catch (error) {
      setFeedback(error instanceof Error && error.name === "Error" ? error.message
        : "Could not confirm the change. Reload history.");
    } finally {
      setConfirmation(undefined);
    }
  }

  function confirm(action: "TRASH" | "RENAME" | "PURGE") {
    if (!menu) return;
    menu.trigger.focus({ preventScroll: true });
    setName(menu.item.title);
    setConfirmation({ action, item: menu.item });
    setMenu(undefined);
  }

  function list(label: string, items: ChatSummary[], pending = false) {
    if (!items.length) return null;
    return <div className="historyGroup motion-safe:animate-rise-fast [--rise:6px]" key={label}>
      <h3>{label}</h3>
      {items.map((item, idx) => <div key={item.id}
        style={{ animationDelay: `${Math.min(idx, 6) * 20}ms` }}
        className="historyRow group motion-safe:animate-rise-fast [--rise:4px] motion-safe:transition-all motion-safe:duration-200">
        {trashView ? <>
          <span className="trashedTitle" title={item.title}>{item.title}</span>
          <button className="rowAction motion-safe:transition-all motion-safe:duration-150 motion-safe:active:scale-90" disabled={disabled}
            aria-label={"Restore " + item.title} title="Restore chat"
            onClick={() => void run(item, "RESTORE")}><RotateCcw size={15}/></button>
          <button className="rowAction deleteChat motion-safe:transition-all motion-safe:duration-150 motion-safe:active:scale-90" disabled={disabled}
            aria-label={"Remove " + item.title} title="Remove from Trash"
            onClick={() => { setFeedback(""); setConfirmation({ action: "PURGE", item }); }}><Trash2 size={15}/></button>
        </> : pending ? <>
          <button className="openChat motion-safe:transition-transform motion-safe:duration-200 group-hover:translate-x-0.5" title={item.title} disabled={busy}
            aria-current={item.id === selected ? "true" : undefined} onClick={() => open(item)}>
            <MessageSquare size={15}/><span>{item.title}</span>
          </button>
          <button className="rowAction deleteChat opacity-75 group-hover:opacity-100 focus-visible:opacity-100 motion-safe:transition-all motion-safe:duration-150 motion-safe:active:scale-90"
            disabled={busy} aria-label={"Discard " + item.title} title="Discard pending chat"
            onClick={() => { setFeedback(""); setConfirmation({ action: "DISCARD_PENDING", item }); }}><Trash2 size={15}/></button>
        </> : selecting ? <>
          <button className="openChat" title={item.title} disabled={disabled || pendingIds.has(item.id)}
            role="checkbox" aria-checked={selectedIds.has(item.id)}
            onClick={() => togglePick(item.id)}>
            <span className={`historySelectBox ${selectedIds.has(item.id) ? "isSelected" : ""}`}>
              {selectedIds.has(item.id) && <Check size={11} strokeWidth={3}/>}
            </span>
            <span>{item.title}</span>
          </button>
        </> : <>
          <button className="openChat motion-safe:transition-transform motion-safe:duration-200 group-hover:translate-x-0.5" title={item.title} disabled={busy}
            aria-current={item.id === selected ? "true" : undefined} onClick={() => open(item)}>
            {item.pinnedAt != null ? <Pin size={14}/> : <MessageSquare size={15}/>}<span>{item.title}</span>
          </button>
          <button className="rowAction opacity-75 group-hover:opacity-100 focus-visible:opacity-100 motion-safe:transition-all motion-safe:duration-150 motion-safe:active:scale-90" disabled={disabled || pendingIds.has(item.id)}
            aria-label={"Actions for " + item.title} aria-expanded={menu?.item.id === item.id}
            title={pendingIds.has(item.id) ? "Waiting for sync" : "Chat actions"}
            onClick={event => {
              setFeedback("");
              setMenu(menu?.item.id === item.id ? undefined : { item, trigger: event.currentTarget });
            }}><Ellipsis size={17}/></button>
        </>}
      </div>)}
    </div>;
  }

  const pickedItems = selectable.filter(item => selectedIds.has(item.id));

  return <aside ref={panel} className="historyPanel" aria-label="Chat history">
    <div className="historyHeading">
      <h2>{trashView ? "Trash" : "Chats"}</h2>
      <div className="historyHeadingTools">
        {!trashView && selectable.length > 0 && (
          <button type="button" className="historySelectToggle motion-safe:transition-colors motion-safe:duration-150 motion-safe:active:scale-95" disabled={disabled}
            aria-pressed={selecting}
            onClick={() => { setSelecting(s => !s); setSelectedIds(new Set()); setMenu(undefined); }}>
            {selecting ? "Done" : "Select"}
          </button>
        )}
        <button className="chatIcon" ref={collapseButton} aria-label="Collapse chat history"
          onClick={() => { setMenu(undefined); close(); }}><PanelLeftClose size={18}/></button>
      </div>
    </div>
    {trashView ? (
      <div className="trashBar">
        <button className="newThread" onClick={swapView}><ArrowLeft size={17}/>Back to chats</button>
        {trash.length > 0 && (
          <button type="button" className="clearTrashBtn motion-safe:active:scale-95" disabled={disabled}
            onClick={() => { setFeedback(""); setConfirmation({ action: "CLEAR_TRASH", items: trash }); }}>
            <Trash2 size={15}/>Clear all
          </button>
        )}
      </div>
    ) : (
      <button className="newThread" onClick={() => { setFilter(""); setFeedback(""); setSelecting(false); setSelectedIds(new Set()); start(); }} disabled={busy}>
        <Plus size={17}/>New chat
      </button>
    )}
    <div className="historySearch">
      <Search size={15}/>
      <input aria-label={trashView ? "Search Trash" : "Search chats"} placeholder={trashView ? "Search Trash" : "Search chats"}
        value={filter} onChange={event => setFilter(event.target.value)}/>
      {filter && <button aria-label="Clear search" onClick={() => setFilter("")}><X size={15}/></button>}
    </div>
    <div className="historyList" tabIndex={0} aria-label="Conversations" role="region" key={String(trashView)}
      onScroll={() => { if (menu) setMenu(undefined); }}>
      {trashView ? list("Deleted chats", trash) : <>
        {list("Pinned", pinned)}
        {list("Pending sync", tab, true)}
        {groups.map((items, index) => list(labels[index], items))}
      </>}
      {empty && <p>{query ? "No matching chats" : storage === "checking" ? "Loading history…"
        : storage !== "ready" ? "History unavailable" : trashView ? "Trash is empty" : "No chats yet"}</p>}
    </div>
    {selecting && !trashView && (
      <div className="bulkTrashBar motion-safe:animate-rise-fast [--rise:4px]">
        <button type="button" onClick={() => {
          setSelectedIds(pickedItems.length === selectable.length ? new Set() : new Set(selectable.map(i => i.id)));
        }}>
          {pickedItems.length === selectable.length ? "Clear" : "Select all"}
        </button>
        <button type="button" className="danger" disabled={disabled || !pickedItems.length}
          onClick={() => setConfirmation({ action: "BULK_TRASH", items: pickedItems })}>
          <Trash2 size={14}/>Trash ({pickedItems.length})
        </button>
      </div>
    )}
    {feedback && <div className="historyFeedback motion-safe:animate-rise-fast [--rise:5px]" role="status">
      <span>{feedback}</span><button aria-label="Dismiss" onClick={() => setFeedback("")}><X size={14}/></button>
    </div>}
    {!trashView && <button className="trashLink" onClick={swapView}><Trash2 size={16}/>Trash</button>}
    <div className="historyFoot">
      <span role="status">{atRisk ? "Unsaved replies · Keep tab open" : hasConflict ? "Sync blocked · Check pending chats"
        : storage === "checking" ? "Checking MySQL…" : storage === "disabled" ? "History unavailable · Check MySQL profile"
        : storage === "offline" ? "History offline · Reconnecting" : local.length ? "Pending sync" : "MySQL connected"}</span>
      <button className="chatIcon" aria-label="Reload history" title="Reload history" disabled={busy || storage === "checking"}
        onClick={refresh}><RefreshCw size={15}/></button>
    </div>
    {menu && <div ref={actions} className="historyActions motion-safe:animate-rise-fast [--rise:5px]" role="group" aria-label="Chat actions"
      onKeyDown={event => {
        if (event.key === "Escape") {
          event.preventDefault();
          event.stopPropagation();
          menu.trigger.focus({ preventScroll: true });
          setMenu(undefined);
        }
      }}>
      <button disabled={disabled} onClick={() => void run(menu.item, menu.item.pinnedAt != null ? "UNPIN" : "PIN")}>
        {menu.item.pinnedAt != null ? <><PinOff size={15}/>Unpin</> : <><Pin size={15}/>Pin</>}
      </button>
      <button disabled={disabled} onClick={() => confirm("RENAME")}><Pencil size={15}/>Rename</button>
      <button disabled={disabled} className="deleteChat" onClick={() => confirm("TRASH")}><Trash2 size={15}/>Delete</button>
    </div>}
    {confirmation && <dialog ref={dialog} className="chatActionDialog" aria-labelledby="chat-action-title"
      onCancel={event => { event.preventDefault(); if (!busy) setConfirmation(undefined); }}>
      <form onSubmit={event => {
        event.preventDefault();
        if (confirmation.action === "DISCARD_PENDING" ? !busy : !disabled) void runConfirm();
      }}>
        <h2 id="chat-action-title">{
          confirmation.action === "RENAME" ? "Rename chat"
          : confirmation.action === "DISCARD_PENDING" ? "Discard pending chat?"
          : confirmation.action === "BULK_TRASH" ? `Move ${confirmation.items.length} chats to Trash?`
          : confirmation.action === "CLEAR_TRASH" ? `Remove ${confirmation.items.length} chats from Trash?`
          : confirmation.action === "PURGE" ? "Remove from Trash?"
          : "Delete chat?"
        }</h2>
        {confirmation.action === "RENAME" ? (
          <label>Chat title<input required maxLength={80} ref={input} value={name} disabled={busy}
            onChange={event => setName(event.target.value)}/></label>
        ) : confirmation.action === "DISCARD_PENDING" ? (
          <p>Discard unsynced chat <strong>“{confirmation.item.title}”</strong> from this browser?</p>
        ) : confirmation.action === "BULK_TRASH" ? (
          <p>Move {confirmation.items.length} selected chats to Trash? You can restore them later.</p>
        ) : confirmation.action === "CLEAR_TRASH" ? (
          <p>Remove all {confirmation.items.length} chats from Trash? They will no longer appear in your chat history. Saved memories stay available.</p>
        ) : confirmation.action === "PURGE" ? (
          <p>Remove <strong>“{confirmation.item.title}”</strong> from Trash? It will no longer appear in your chat history. Saved memories stay available.</p>
        ) : (
          <p>Move <strong>“{confirmation.item.title}”</strong> to Trash? You can restore it later. Saved memories stay available.</p>
        )}
        <div>
          <button className="motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" type="button" disabled={busy} onClick={() => setConfirmation(undefined)}>Cancel</button>
          <button type="submit" className={`${confirmation.action === "RENAME" ? "confirm" : "danger"} motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95`}
            disabled={(confirmation.action === "DISCARD_PENDING" ? busy : disabled)
              || (confirmation.action === "RENAME" && (!name.trim() || name.trim() === confirmation.item.title))}>
            {busy ? "Saving…"
              : confirmation.action === "RENAME" ? "Save"
              : confirmation.action === "DISCARD_PENDING" ? "Discard"
              : confirmation.action === "PURGE" || confirmation.action === "CLEAR_TRASH" ? "Remove"
              : "Move to Trash"}
          </button>
        </div>
      </form>
    </dialog>}
  </aside>;
}
