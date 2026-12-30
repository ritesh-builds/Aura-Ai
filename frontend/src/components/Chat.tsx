"use client";
import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { ArrowDown, ArrowUp, Bookmark, Check, ChevronDown, CircleDashed, Copy, GitBranch, Globe, ListChecks, PanelLeft, Pencil, Plus, RotateCcw, SlidersHorizontal, Square } from "lucide-react";
import { ChatHistory, type StorageState } from "./ChatHistory";
import { ModelPicker, MenuPanel, type ModelSelection } from "./ModelPicker";
import { AuraMark } from "../app/artwork";
import { ChatAnswer } from "./ChatAnswer";
import { ToolApproval, type PendingApproval } from "./ToolApproval";
import { changeChat, type ChatSummary, discardPendingTurns, type HistoryAction, groupPending, historyUrl, mergeTurns, pendingSummaries, restoreTurns, stageTurn, syncHistory,
  languages, languageOrDefault, type ResponseLanguage, type PendingTurn } from "./chatHistoryStore";
import { MemorySuggestions } from "./MemorySuggestions";

type Fact = { key:string; content:string };
type VisitedPage = { url:string; title:string; linkCount:number };
type Turn = {
  question:string; answer:string; model:string; error?:string; motionId?:string;
  suggestionId?:string; source?:string; memoriesUsed?:Fact[]; memoryStatus?:"USED"|"NONE"|"UNAVAILABLE";
  websitesVisited?:VisitedPage[]; webStatus?:"USED"|"NONE"|"BLOCKED"|"UNAVAILABLE";
};
type Session = { language?: ResponseLanguage; turns: Turn[]; current?: ChatSummary; draft: string };
type Job = { id:string; controller:AbortController; extraction:string; memoryEnabled:boolean;
  webAccessEnabled:boolean; conversationLanguage:ResponseLanguage; temporary:boolean };

function ThinkingMark({ waiting }: { waiting: boolean }) {
  const [played, setPlayed] = useState(false);

  useEffect(() => {
    // Let both strokes finish a beat even for instant replies.
    const timer = window.setTimeout(() => setPlayed(true), 1600);
    return () => window.clearTimeout(timer);
  }, []);

  return (
    <div className="auraThinking" data-ready={!waiting || undefined} data-finished={!waiting && played || undefined}
      role={waiting ? "status" : undefined} aria-label={waiting ? "Generating response" : undefined}
      aria-hidden={!waiting}>
      <AuraMark busy/>
    </div>
  );
}

function cancel(job:Job) {
  job.controller.abort();
  void fetch("/api/v1/chat/"+job.id+"/stop", {method:"POST",keepalive:true}).catch(()=>{});
}

async function stream(job:Job, turn:Turn, previous:Turn[], append:(text:string)=>void,
                      onApproval:(approval:PendingApproval | null)=>void) {
  const history = previous.filter(t=>!t.error && t.answer).slice(-6)
    .map(({question,answer})=>({question,answer:answer.slice(0,16000)}));
  const response = await fetch("/api/v1/chat/stream", {
    method:"POST", headers:{"Content-Type":"application/json"},signal:job.controller.signal,
    body:JSON.stringify({id:job.id, message:turn.question, model:turn.model, history, memoryEnabled:job.memoryEnabled,
      webAccessEnabled:job.webAccessEnabled, conversationLanguage:job.conversationLanguage, temporary:job.temporary,
      extractionEnabled:job.extraction!=="off", extractionModel:job.extraction==="off" ? undefined : job.extraction || undefined})
  });
  if (response.status === 400) throw Error("Invalid message or chat settings. Check your input.");
  if (response.status === 404) throw Error("Chat route unavailable. Check the backend URL.");
  if (response.status === 409) throw Error("A reply is already running for this request.");
  if (!response.ok || !response.body) throw Error("Cannot reach chat. Check the backend and Ollama.");
  const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
  let buffer = "";
  try {
    while(true) {
      const {done,value} = await reader.read();
      if(done) throw Error("Connection interrupted.");
      buffer += value;
      const events = buffer.split(/\r?\n\r?\n/);
      buffer = events.pop()!;
      for(const event of events) {
        const line = event.split(/\r?\n/).find(l=>l.startsWith("data:"));
        if(!line) continue;
        const chunk = JSON.parse(line.slice(5));
        if (chunk.type === "approval") {
          onApproval({ ...chunk.approval, requestId: job.id, signal: job.controller.signal });
          continue;
        }
        if (chunk.type === "approval_closed") {
          onApproval(null);
          continue;
        }
        if(chunk.type==="complete") {
          turn.memoryStatus=chunk.memoryStatus;
          turn.memoriesUsed=chunk.memoriesUsed;
          turn.webStatus=chunk.webStatus;
          turn.websitesVisited=chunk.websitesVisited;
          return {
            conversationLanguage: languageOrDefault(chunk.conversationLanguage ?? job.conversationLanguage),
            preferenceStatus: chunk.preferenceStatus,
          };
        }
        if(chunk.type==="error") throw Error(chunk.text);
        if(chunk.type==="token") append(chunk.text);
      }
    }
  } finally { await reader.cancel().catch(()=>{}); }
}

export function Chat({ visible, modelError, retryModels, onBusyChange, newChatSignal, ...selection }: ModelSelection & {
  visible: boolean; modelError: string; retryModels: () => void; onBusyChange?: (busy: boolean) => void; newChatSignal?: number;
}) {
  const model = selection.model?.name;
  const [extraction, setExtraction] = useState("");
  const [useMemory, setUseMemory] = useState(false);
  const [useWeb, setUseWeb] = useState(false);
  const [temporary, setTemporary] = useState(false);
  const [language, setLanguage] = useState<ResponseLanguage>("DEFAULT");
  const previousSession = useRef<Session | null>(null);
  const [turns, setTurns] = useState<Turn[]>([]);
  const [threadKey, setThreadKey] = useState(0);
  const [approval, setApproval] = useState<PendingApproval | null>(null);
  const [enteringId, setEnteringId] = useState<string>();
  const [draft, setDraft] = useState("");
  const [busy, setBusy] = useState(false);
  const [saving, setSaving] = useState(false);
  const [catalog, setCatalog] = useState<ChatSummary[]>([]);
  const [queue, setQueue] = useState<PendingTurn[]>([]);
  const pending = useRef<PendingTurn[]>([]);
  const snapshots = useRef(new Map<string, Turn[]>());
  const groups = useMemo(() => groupPending(queue), [queue]);
  const local = useMemo(() => pendingSummaries(groups), [groups]);
  const pendingIds = useMemo(() => new Set(queue.map(row => row.chatId)), [queue]);
  const listed = useMemo(() => {
    const hidden = new Set([...groups.values()].filter(rows => !rows[0].conflict).map(rows => rows[0].chatId));
    return catalog.filter(chat => !hidden.has(chat.id));
  }, [groups, catalog]);
  const remember = useCallback((rows: PendingTurn[]) => {
    pending.current = rows;
    setQueue(rows);
  }, []);
  const [current, setCurrent] = useState<ChatSummary>();
  const [storage, setStorage] = useState<StorageState>("checking");
  const [reload, setReload] = useState(0);
  const [notice, setNotice] = useState("");
  const [collapsed, setCollapsed] = useState(false);
  const expandButton = useRef<HTMLButtonElement>(null);
  const collapseButton = useRef<HTMLButtonElement>(null);
  const wasCollapsed = useRef(false);
  const [away, setAway] = useState(false);
  const [copiedTurn, setCopiedTurn] = useState<number | null>(null);
  const [copiedPrompt, setCopiedPrompt] = useState<number | null>(null);
  const [editingIndex, setEditingIndex] = useState<number | null>(null);
  const [editDraft, setEditDraft] = useState("");
  const thread = useRef<HTMLDivElement>(null);
  const composerRef = useRef<HTMLTextAreaElement>(null);
  const follow = useRef(true);
  const [mobile, setMobile] = useState(false);
  const drawer = useRef<HTMLDialogElement>(null);
  const active = useRef<Job | null>(null);
  const changes = current && groups.get(current.id);
  const localThread = !!changes;
  const conflict = changes?.some(row => row.conflict);
  const tabOnly = changes?.some(row => row.volatile);
  const canSave = storage === "ready" && !temporary && !localThread;
  const checking = !temporary && storage === "checking";
  const unavailable = !!extraction && extraction !== "off" && !selection.models.some(item => item.name === extraction);

  useEffect(() => {
    setExtraction(localStorage.getItem("aura.extractionModel") ?? "");
    setUseMemory(localStorage.getItem("aura.useMemory") !== "off");
    setUseWeb(localStorage.getItem("aura.useWeb") !== "off");
    return () => { if (active.current) cancel(active.current); };
  }, []);

  useEffect(() => {
    onBusyChange?.(busy);
    return () => onBusyChange?.(false);
  }, [busy, onBusyChange]);

  const refresh = useCallback(() => {
    if (active.current) return;
    setStorage("checking");
    setReload(n => n + 1);
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    const signal = controller.signal;
    async function reconnect() {
      if (reload === 0) {
        try {
          const restored = await restoreTurns();
          if (signal.aborted) return;
          remember(restored);
        } catch {
          if (signal.aborted) return;
          setNotice("Browser storage is unavailable. Keep this tab open until MySQL confirms your saves.");
        }
      }
      const response = await fetch(historyUrl + "?includeTrashed=true", {
        cache: "no-store", signal: AbortSignal.any([signal, AbortSignal.timeout(8000)]),
      });
      if (signal.aborted) return;
      if (response.status === 404) { setStorage("disabled"); return; }
      if (!response.ok) throw Error();
      const list: ChatSummary[] = await response.json();
      if (signal.aborted) return;
      const result = await syncHistory(pending.current, signal);
      if (signal.aborted) return;
      remember(result.pending);
      const latest = new Map(list.map(chat => [chat.id, chat]));
      for (const [localId, saved] of result.confirmed) {
        latest.set(saved.id, saved);
        snapshots.current.delete(localId);
        setCurrent(item => item?.id === localId ? saved : item);
        const session = previousSession.current;
        if (session?.current?.id === localId) session.current = saved;
      }
      setCatalog([...latest.values()].sort((a, b) => b.updatedAt - a.updatedAt));
      setStorage(result.offline ? "offline" : "ready");
    }
    void reconnect().catch(() => { if (!signal.aborted) setStorage("offline"); });
    return () => controller.abort();
  }, [reload, remember]);

  useEffect(() => {
    if (busy || storage === "checking") return;
    const waiting = [...groups.values()].some(rows => !rows[0].conflict);
    if (storage === "ready" && !waiting) return;
    // A missing collection route needs a profile change. Keep pending writes recoverable.
    if (!visible && !waiting) return;
    const retry = () => { if (!document.hidden) refresh(); };
    const timer = storage === "disabled" && !waiting ? undefined
      : window.setInterval(retry, storage === "disabled" ? 60000 : 15000);
    window.addEventListener("online", retry);
    document.addEventListener("visibilitychange", retry);
    return () => {
      window.clearInterval(timer);
      window.removeEventListener("online", retry);
      document.removeEventListener("visibilitychange", retry);
    };
  }, [busy, storage, groups, refresh, visible]);

  useEffect(() => {
    if (!visible) setEnteringId(undefined);
    const desktop = window.matchMedia("(min-width: 901px)");
    const close = () => { drawer.current?.close(); setMobile(!desktop.matches); };
    close();
    desktop.addEventListener("change", close);
    return () => desktop.removeEventListener("change", close);
  }, [visible]);

  const scrollToLatest = useCallback((smooth = false) => {
    follow.current = true;
    setAway(false);
    if (!thread.current) return;
    if (smooth) thread.current.scrollTo({ top: thread.current.scrollHeight, behavior: "smooth" });
    else thread.current.scrollTop = thread.current.scrollHeight;
  }, []);

  useEffect(() => {
    if (visible && follow.current) scrollToLatest();
  }, [turns, visible, scrollToLatest]);

  const show = useCallback((session: Session, isTemporary = false) => {
    drawer.current?.close();
    setCurrent(session.current);
    setEnteringId(undefined);
    setEditingIndex(null);
    setThreadKey(k => k + 1);
    setTurns(session.turns);
    setDraft(session.draft);
    setLanguage(session.language ?? "DEFAULT");
    setNotice("");
    setTemporary(isTemporary);
    if (!isTemporary) previousSession.current = null;
    scrollToLatest();
  }, [scrollToLatest]);

  const newChat = useCallback(() => {
    if (!busy) show({ turns: [], draft: "" });
  }, [busy, show]);

  const lastNewChatSignal = useRef(newChatSignal ?? 0);
  useEffect(() => {
    if (newChatSignal !== undefined && newChatSignal !== lastNewChatSignal.current) {
      lastNewChatSignal.current = newChatSignal;
      newChat();
    }
  }, [newChatSignal, newChat]);

  function toggleTemporary() {
    if (busy) return;
    if (temporary) {
      show(previousSession.current ?? { turns: [], draft: "" });
    } else {
      previousSession.current = { turns, current, draft, language };
      show({ turns: [], draft: "" }, true);
    }
  }

  const reopen = useCallback(async (item: ChatSummary) => {
    if (busy) return;
    drawer.current?.close();
    const waiting = groups.get(item.id);
    if (waiting) {
      const snapshot = snapshots.current.get(item.id);
      const available = snapshot ?? mergeTurns([], waiting);
      show({ current: item, turns: available, draft: "", language: languageOrDefault(waiting.at(-1)?.conversationLanguage) });
      if (!snapshot && waiting[0].revision >= 0) {
        setNotice("Showing pending replies only. Reopen this chat after sync for the full conversation.");
      }
      return;
    }
    setBusy(true);
    try {
      const response = await fetch(historyUrl + "/" + item.id, { cache: "no-store", signal: AbortSignal.timeout(8000) });
      if (response.status === 404) {
        setNotice("This chat is unavailable. Check the MySQL profile and reload history.");
        return;
      }
      if (!response.ok) throw Error();
      const data = await response.json();
      show({ current: { ...item, revision: data.revision },
        turns: data.turns, draft: "", language: languageOrDefault(data.conversationLanguage) });
      setStorage("ready");
    } catch {
      setNotice("Could not open this chat. Reload history and try again.");
    } finally { setBusy(false); }
  }, [busy, groups, show]);

  async function send(question = draft.trim(), previous = turns, replaceLast = false) {
    if (!model || !question || active.current || busy || checking || conflict) return;
    setEditingIndex(null);
    const job: Job = {
      id: crypto.randomUUID(), controller: new AbortController(),
      extraction: !canSave || unavailable ? "off" : extraction,
      memoryEnabled: canSave && useMemory,
      webAccessEnabled: useWeb,
      conversationLanguage: language, temporary,
    };
    active.current = job;
    // Keep a stable key while tokens arrive. Motion state stays out of saved history.
    const turn: Turn = { question, answer: "", model, motionId: job.id };
    setEnteringId(job.id);
    const update = () => setTurns([...previous, { ...turn }]);
    setBusy(true);
    setNotice("");
    scrollToLatest();
    if (previous === turns) setDraft("");
    update();
    try {
      const completion = await stream(job, turn, previous, text => { turn.answer += text; update(); }, setApproval);
      setLanguage(completion.conversationLanguage);
      if (completion.preferenceStatus === "SAVED") {
        setNotice("Default language saved · " + languages[completion.conversationLanguage]);
      } else if (completion.preferenceStatus === "NOT_SAVED") {
        setNotice("Language changed for this chat only. MySQL could not save your default.");
      } else if (completion.preferenceStatus === "TEMPORARY") {
        setNotice("Language changed for this temporary chat only.");
      }
      if (!temporary) {
        setSaving(true);
        try {
          // A failed save keeps the server UUID. The sidebar key is private to this pending branch.
          const write = await stageTurn({
            token: job.id,
            chatId: changes?.[0].chatId ?? current?.id ?? job.id,
            localId: changes?.[0].localId ?? "pending:" + job.id,
            title: current?.title ?? question.split("\n")[0].slice(0, 80),
            updatedAt: Date.now(),
            turn: { question, answer: turn.answer, model },
            conversationLanguage: completion.conversationLanguage,
            revision: current?.revision ?? -1,
            replace: replaceLast,
          });
          const batch = [...(changes ?? []), write];
          const result = storage === "ready"
            ? await syncHistory(batch)
            : { pending: batch, confirmed: new Map<string, ChatSummary>(), offline: false };
          remember([...pending.current.filter(row => row.localId !== write.localId), ...result.pending]);
          if (result.offline) setStorage("offline");
          const saved = result.confirmed.get(write.localId);
          if (saved) {
            snapshots.current.delete(write.localId);
            setCurrent(saved);
            setCatalog(old => [saved, ...old.filter(chat => chat.id !== saved.id)]);
            turn.source = saved.id;
            if (job.extraction !== "off") turn.suggestionId = job.id;
          } else {
            snapshots.current.set(write.localId, [...previous, { ...turn }]);
            setCurrent({ id: write.localId, title: write.title, updatedAt: write.updatedAt, revision: write.revision + 1 });
          }
        } finally { setSaving(false); }
      }
      update();
    } catch (error) {
      turn.error = job.controller.signal.aborted ? "Stopped" : (error as Error).message;
      update();
    } finally { setApproval(null); active.current = null; setBusy(false); }
  }

  useLayoutEffect(() => {
    if (wasCollapsed.current === collapsed) return;
    wasCollapsed.current = collapsed;
    const target = collapsed ? expandButton : collapseButton;
    target.current?.focus({ preventScroll: true });
  }, [collapsed]);

  const manage = useCallback(async (item: ChatSummary, action: HistoryAction, title?: string) => {
    if (busy || active.current || storage !== "ready" || (action !== "RESTORE" && action !== "PURGE" && pendingIds.has(item.id))) {
      throw Error("Wait for chat history to sync.");
    }
    setBusy(true);
    try {
      const updated = await changeChat(item, action, title);
      // The server copy can be restored even when a stale, unsynced branch needs manual review.
      // Keep that branch separate and never replay it against the restored revision.
      setCatalog(old => updated.purgedAt != null
        ? old.filter(entry => entry.id !== updated.id)
        : old.map(entry => entry.id === updated.id ? updated : entry));
      const suspended = previousSession.current;
      if (suspended?.current?.id === updated.id) {
        if (updated.trashedAt != null) previousSession.current = { turns: [], draft: suspended.draft };
        else if (suspended.current.revision === item.revision) suspended.current = updated;
      }
      if (current?.id === updated.id) {
        if (updated.trashedAt != null) {
          setCurrent(undefined);
          setTurns([]);
          setLanguage("DEFAULT");
          setNotice("");
        } else if (current.revision === item.revision) {
          setCurrent(updated);
        } else {
          setNotice("This conversation changed in another tab. Reopen it before continuing.");
        }
      }
    } catch (error) {
      refresh();
      throw error;
    } finally {
      setBusy(false);
    }
  }, [busy, current, pendingIds, refresh, storage]);

  const manageMany = useCallback(async (items: ChatSummary[], action: "TRASH" | "PURGE") => {
    if (busy || active.current || storage !== "ready") throw Error("Wait for chat history to sync.");
    setBusy(true);
    let done = 0;
    try {
      const updatedMap = new Map<string, ChatSummary>();
      for (const item of items) {
        if (action === "TRASH" && pendingIds.has(item.id)) continue;
        const updated = await changeChat(item, action);
        updatedMap.set(updated.id, updated);
        done++;
      }
      if (updatedMap.size) {
        setCatalog(old => old.flatMap(entry => {
          const next = updatedMap.get(entry.id);
          if (!next) return [entry];
          return next.purgedAt != null ? [] : [next];
        }));
        const suspended = previousSession.current;
        if (suspended?.current && updatedMap.has(suspended.current.id)) {
          previousSession.current = { turns: [], draft: suspended.draft };
        }
        if (current && updatedMap.has(current.id)) {
          setCurrent(undefined);
          setTurns([]);
          setLanguage("DEFAULT");
          setNotice("");
        }
      }
      return done;
    } catch (error) {
      refresh();
      throw error;
    } finally {
      setBusy(false);
    }
  }, [busy, current, pendingIds, refresh, storage]);

  const discardPending = useCallback(async (localId: string) => {
    if (busy || active.current) throw Error("Wait for the active reply to finish.");
    const rows = pending.current.filter(row => row.localId === localId);
    const tokens = rows.filter(row => !row.volatile).map(row => row.token);
    await discardPendingTurns(tokens);
    remember(pending.current.filter(row => row.localId !== localId));
    snapshots.current.delete(localId);
    if (current?.id === localId) {
      setCurrent(undefined);
      setTurns([]);
      setLanguage("DEFAULT");
      setNotice("");
    }
  }, [busy, current?.id, remember]);

  async function copyAnswer(index: number, text: string) {
    try {
      await navigator.clipboard.writeText(text);
      setCopiedTurn(index);
      window.setTimeout(() => setCopiedTurn(curr => curr === index ? null : curr), 1800);
    } catch {
      setCopiedTurn(null);
    }
  }

  function insertPromptPrefix(prefix: string) {
    setDraft(currentDraft => {
      const trimmed = currentDraft.trimStart();
      if (trimmed.toLowerCase().startsWith(prefix.toLowerCase())) return currentDraft;
      return trimmed ? `${prefix}${trimmed}` : prefix;
    });
    window.requestAnimationFrame(() => {
      const el = composerRef.current;
      if (el) {
        el.focus();
        el.setSelectionRange(el.value.length, el.value.length);
      }
    });
  }

  async function copyPrompt(index: number, text: string) {
    try {
      await navigator.clipboard.writeText(text);
      setCopiedPrompt(index);
      window.setTimeout(() => setCopiedPrompt(curr => curr === index ? null : curr), 1800);
    } catch {
      setCopiedPrompt(null);
    }
  }

  function startEdit(index: number, text: string) {
    const turn = turns[index];
    const canEditInPlace = index === turns.length - 1 && (temporary || !!turn?.error);
    if (canEditInPlace) {
      setEditingIndex(index);
      setEditDraft(text);
    } else {
      setDraft(text);
      composerRef.current?.focus();
    }
  }

  // Keep the history tree stable while tokens stream or the draft changes.
  const sidebar = useMemo(() => <ChatHistory collapseButton={collapseButton}
    saved={listed} local={local} selected={current?.id} pendingIds={pendingIds} manage={manage}
    manageMany={manageMany} discardPending={discardPending}
    storage={storage} busy={busy || storage === "checking"} start={newChat} open={reopen}
    close={() => mobile ? drawer.current?.close() : setCollapsed(true)}
    refresh={refresh} atRisk={queue.some(row => row.volatile)} hasConflict={queue.some(row => row.conflict)}
  />, [listed, local, queue, current?.id, storage, busy, newChat, reopen, mobile, refresh, manage, manageMany, discardPending, pendingIds]);

  const mode = temporary ? "No history or saved memories"
    : saving ? "Saving…" : checking ? "Checking MySQL…"
    : conflict ? "Sync blocked. The saved version differs or the change was rejected. Copy your reply into a new chat."
    : tabOnly ? "Not saved · Keep this tab open until MySQL reconnects"
    : localThread ? "Pending sync · Stored in this browser"
    : storage === "disabled" ? "History route unavailable (404) · Check the MySQL profile. New replies will wait in this browser."
    : storage === "offline" ? "History unavailable · Check the backend. New replies will wait in this browser."
    : current ? "Saved to MySQL" : "MySQL connected";

  return <main className="chat" hidden={!visible}>
    {!mobile && <div className="desktopHistory" inert={collapsed} data-collapsed={collapsed}>
      {sidebar}
    </div>}
    <dialog className="historyDrawer" ref={drawer} aria-label="Chat history"
      onClick={event => { if (event.target === event.currentTarget) event.currentTarget.close(); }}>
      {mobile && sidebar}
    </dialog>
    <div className="chatMain" data-empty={!turns.length || undefined}>
      <div className="chatTop">
        <button className="chatIcon mobileHistory motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" aria-label="Show chat history"
          onClick={() => drawer.current?.showModal()}><PanelLeft size={19}/></button>
        {!mobile && <button className="chatIcon desktopHistory motion-safe:active:scale-95" aria-label="Show chat history"
          ref={expandButton} inert={!collapsed}
          onClick={() => setCollapsed(false)}><PanelLeft size={19}/></button>}
        <ModelPicker {...selection}/>
        <button className="tempToggle motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" role="switch" aria-checked={temporary} disabled={busy}
          title={temporary ? "Leave temporary chat and return to your previous conversation" : "Start a fresh chat without saved history or memory"}
          aria-label="Temporary chat" onClick={toggleTemporary}>
          <CircleDashed size={17}/><span>Temporary chat</span><i aria-hidden="true"/>
        </button>
        <MenuPanel label="Chat settings" className="chatSettings" trigger={<SlidersHorizontal size={17}/>}>
          {() => <>
            <strong>Chat settings</strong>
            <p>{mode}</p>
            <label>Response language
              <select disabled={busy} value={temporary && language === "DEFAULT" ? "AUTO" : language}
                onChange={event => setLanguage(languageOrDefault(event.target.value))}>
                {Object.entries(languages).map(([key, label]) => temporary && key === "DEFAULT" ? null :
                  <option key={key} value={key}>{label}</option>)}
              </select>
            </label>
            <p>{temporary ? "Applies only until you leave this temporary chat."
              : "Applies to this chat with your next reply. To set a default, say “Remember to reply in Hinglish.”"}</p>
            <label>Use saved memories
              <input type="checkbox" disabled={!canSave} checked={canSave && useMemory}
                onChange={event => {
                  setUseMemory(event.target.checked);
                  localStorage.setItem("aura.useMemory", event.target.checked ? "on" : "off");
                }}/>
            </label>
            <label>Memory extraction
              <select disabled={!canSave} value={canSave ? extraction : "off"} onChange={event => {
                setExtraction(event.target.value);
                localStorage.setItem("aura.extractionModel", event.target.value);
              }}>
                <option value="">Follow chat model</option>
                <option value="off">Off</option>
                {unavailable && <option value={extraction} disabled>Unavailable · Off</option>}
                {selection.models.map(item => <option key={item.name} value={item.name}>{item.name}</option>)}
              </select>
            </label>
          </>}
        </MenuPanel>
        <button className="chatIcon quickNew motion-safe:active:scale-95" inert={!mobile && !collapsed} disabled={busy} onClick={newChat} title="New chat" aria-label="New chat">
          <Plus size={19}/>
        </button>
      </div>
      {modelError && <div className="chatNotice motion-safe:animate-rise-fast" role="alert">
        {modelError} <button type="button" onClick={retryModels}>Refresh models</button>
      </div>}
      {notice && <div className="chatNotice motion-safe:animate-rise-fast" role="status">{notice}</div>}
      <div className="thread" ref={thread} role="region" aria-label="Messages" tabIndex={0}
        onScroll={event => {
          const el = event.currentTarget;
          follow.current = el.scrollHeight - el.scrollTop - el.clientHeight < 60;
          setAway(!follow.current);
        }}>
        <div key={threadKey} className="threadInner motion-safe:animate-rise-fast [--rise:6px]">
          {!turns.length && <section className="motion-safe:animate-rise-fast">
            {temporary && <CircleDashed size={42} className="motion-safe:animate-pop"/>}
            <h1>{temporary ? "Temporary chat" : "How can I help?"}</h1>
            <p>{temporary ? "This chat stays out of history. It won’t read or create memories."
              : (storage === "ready" && !conflict && !tabOnly && !localThread) ? "Local models, private history & saved memories" : mode}</p>
          </section>}
          {turns.map((t,i)=>{
            const entering = !!(enteringId && enteringId === t.motionId);
            const isLast = i === turns.length - 1;
            const streamingTurn = busy && !saving && isLast && !t.error && !!t.motionId && t.motionId === active.current?.id;
            const hasAnswer = !!t.answer.trimStart();
            return <article key={t.motionId ?? i}
            data-entering={entering ? "true" : undefined}>
            {editingIndex === i ? (
              <form className="inlineEdit motion-safe:animate-rise-fast" onSubmit={e => {
                e.preventDefault();
                const next = editDraft.trim();
                if (next) void send(next, turns.slice(0, i), false);
              }}>
                <textarea rows={2} maxLength={16000} value={editDraft}
                  aria-label="Edit message"
                  onChange={e => setEditDraft(e.target.value)}
                  onKeyDown={e => { if (e.key === "Escape") setEditingIndex(null); }}/>
                <div>
                  <button type="button" onClick={() => setEditingIndex(null)}>Cancel</button>
                  <button type="submit" className="confirm" disabled={!editDraft.trim() || busy}>Send</button>
                </div>
              </form>
            ) : (
              <div className="questionRow group">
                <div className="questionActions opacity-0 group-hover:opacity-100 focus-within:opacity-100 motion-safe:transition-opacity motion-safe:duration-150">
                  <button type="button" className="questionAction motion-safe:active:scale-90"
                    title={copiedPrompt === i ? "Copied" : "Copy prompt"}
                    aria-label="Copy prompt"
                    onClick={() => void copyPrompt(i, t.question)}>
                    {copiedPrompt === i ? <Check size={13} className="motion-safe:animate-pop"/> : <Copy size={13}/>}
                  </button>
                  {!busy && !checking && !conflict && (
                    <button type="button" className="questionAction motion-safe:active:scale-90"
                      title={isLast && (temporary || !!t.error) ? "Edit and resend" : "Edit in composer"}
                      aria-label="Edit prompt"
                      onClick={() => startEdit(i, t.question)}>
                      <Pencil size={13}/>
                    </button>
                  )}
                </div>
                <p className={`question ${entering ? "motion-safe:animate-rise-fast" : ""}`}>{t.question}</p>
              </div>
            )}
            {isLast && (entering || streamingTurn) && !t.error && !approval &&
              <ThinkingMark waiting={streamingTurn && !hasAnswer}/>}
            {hasAnswer && <ChatAnswer text={t.answer} entering={entering} streaming={streamingTurn}/>}
            {t.memoryStatus==="UNAVAILABLE" && <small role="status">Saved memories unavailable for this reply.</small>}
            {t.memoryStatus==="NONE" && <small className="noMemory">No saved memories used</small>}
            {t.memoryStatus==="USED" && !!t.memoriesUsed?.length &&
              <details className="usedMemories">
                <summary><Bookmark size={14}/> Memories used ({t.memoriesUsed.length}) <ChevronDown size={14}/></summary>
                <small>Sent to the model with this question</small>
                <ul>{t.memoriesUsed.map(fact=><li key={fact.key}>
                  <code>{fact.key}</code><p>{fact.content}</p>
                </li>)}</ul>
              </details>}
            {t.webStatus==="BLOCKED" && <small role="status">Web Read skipped a blocked or unapproved visit.</small>}
            {t.webStatus==="UNAVAILABLE" && <small role="status">Could not read the requested website.</small>}
            {t.webStatus==="USED" && !!t.websitesVisited?.length &&
              <details className="usedMemories">
                <summary><Globe size={14}/> Websites read ({t.websitesVisited.length}) <ChevronDown size={14}/></summary>
                <small>Read-only HTTP GET content used for this reply</small>
                <ul>{t.websitesVisited.map(site=><li key={site.url}>
                  <code>{site.title || site.url}</code>
                  <p><a href={site.url} target="_blank" rel="noopener noreferrer">{site.url}</a> ({site.linkCount} links)</p>
                </li>)}</ul>
              </details>}
            {t.error && <div className="motion-safe:animate-rise-fast" role="status">{t.error}</div>}
            {!streamingTurn && t.answer && (
              <div className="msgActions">
                <button type="button" className="motion-safe:transition-all motion-safe:duration-150 motion-safe:active:scale-95"
                  onClick={() => void copyAnswer(i, t.answer)}>
                  {copiedTurn === i ? <Check size={14} className="motion-safe:animate-pop"/> : <Copy size={14}/>}
                  {copiedTurn === i ? "Copied" : "Copy"}
                </button>
                {isLast && !t.error && !busy && !conflict && !checking && (
                  <button type="button" className="group motion-safe:transition-all motion-safe:duration-150 motion-safe:active:scale-95"
                    onClick={() => void send(t.question, turns.slice(0, -1), !temporary)}>
                    <RotateCcw size={14} className="motion-safe:transition-transform motion-safe:duration-300 group-hover:-rotate-45"/>Regenerate
                  </button>
                )}
              </div>
            )}
            {t.suggestionId && <MemorySuggestions key={t.suggestionId} requestId={t.suggestionId} source={t.source}/>}
            {isLast && t.error && !busy && !conflict && !checking &&
              <button className="group motion-safe:animate-rise-fast motion-safe:transition-colors motion-safe:duration-200 motion-safe:active:scale-95"
                onClick={()=>send(t.question,turns.slice(0,-1), false)}>
                <RotateCcw size={14} className="motion-safe:transition-transform motion-safe:duration-300 group-hover:-rotate-45"/>Retry
              </button>}
          </article>;
          })}
        </div>
      </div>
      <div className="composeArea">
        {approval && <ToolApproval key={approval.id} pending={approval}/>}
        {away && <button className="jumpLatest motion-safe:animate-rise-fast motion-safe:transition-all motion-safe:duration-200 motion-safe:ease-out motion-safe:active:scale-95" aria-label="Jump to latest message" onClick={() => scrollToLatest(true)}>
          <ArrowDown size={17}/>
        </button>}
        <form className="composeBox motion-safe:transition-colors motion-safe:duration-250 motion-safe:ease-out"
          onSubmit={event => { event.preventDefault(); void send(); }}>
          <textarea ref={composerRef} aria-label="Message" placeholder={temporary ? "Ask anything in temporary chat…" : "Ask AURA AI anything…"}
            rows={1} maxLength={16000} autoComplete="off" value={draft} onChange={e => setDraft(e.target.value)}
            onKeyDown={e => {
              if (e.key === "Enter" && !e.shiftKey && !e.nativeEvent.isComposing) {
                e.preventDefault();
                void send();
              }
            }}/>
          <div className="composeBar">
            <div className="composePills">
              <button type="button" className="composePill motion-safe:transition-all motion-safe:duration-150 motion-safe:active:scale-95"
                aria-pressed={canSave && useMemory} disabled={!canSave}
                title={canSave ? "Include saved memories in replies" : "Saved memories unavailable in this mode"}
                onClick={() => {
                  const next = !useMemory;
                  setUseMemory(next);
                  localStorage.setItem("aura.useMemory", next ? "on" : "off");
                }}>
                <Bookmark size={13}/><span>Memory</span>
              </button>
              <button type="button" className="composePill motion-safe:transition-all motion-safe:duration-150 motion-safe:active:scale-95"
                aria-pressed={useWeb} disabled={busy}
                title="Read links from this message. Other visits need approval."
                onClick={() => {
                  const next = !useWeb;
                  setUseWeb(next);
                  localStorage.setItem("aura.useWeb", next ? "on" : "off");
                }}>
                <Globe size={13}/><span>Web Read</span>
              </button>
              <button type="button" className="composePill motion-safe:transition-all motion-safe:duration-150 motion-safe:active:scale-95"
                disabled={busy} title="Insert diagram prompt"
                onClick={() => insertPromptPrefix("Draw a diagram for ")}>
                <GitBranch size={13}/><span>Diagram</span>
              </button>
              <button type="button" className="composePill motion-safe:transition-all motion-safe:duration-150 motion-safe:active:scale-95"
                disabled={busy} title="Insert study checklist prompt"
                onClick={() => insertPromptPrefix("Create a checklist with Lec and Notes tags for ")}>
                <ListChecks size={13}/><span>Checklist</span>
              </button>
            </div>
            <div className="composeRight">
              {draft.length > 500 && <span className="composeHint">{draft.length}/16000</span>}
              {busy && active.current
                ? <button className="composeAction stopBtn motion-safe:transition-all motion-safe:duration-200 motion-safe:ease-out enabled:hover:scale-105 motion-safe:active:scale-95" key="stop" type="button" disabled={saving || !active.current} aria-label="Stop"
                    onClick={() => active.current && cancel(active.current)}><Square size={14} fill="currentColor" className="motion-safe:animate-pop"/></button>
                : <button className="composeAction sendBtn motion-safe:transition-all motion-safe:duration-200 motion-safe:ease-out enabled:hover:scale-105 motion-safe:active:scale-95" key="send" aria-label="Send" disabled={busy || checking || conflict || !model || !draft.trim()}><ArrowUp size={17} className="motion-safe:animate-pop"/></button>}
            </div>
          </div>
        </form>
        {turns.length > 0 && (!busy || saving) && <small role="status">{mode}
          {localThread && !conflict && !checking && !busy && <button type="button" onClick={refresh}>Sync now</button>}
        </small>}
      </div>
      <div className="composeSpacer" aria-hidden="true"/>
    </div>
  </main>;
}
