"use client";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { ArrowDown, ArrowUp, Bookmark, ChevronDown, CircleDashed, PanelLeft, Plus, RotateCcw, SlidersHorizontal, Square } from "lucide-react";
import { ChatHistory, type ChatSummary, type StorageState } from "./ChatHistory";
import { ModelPicker, MenuPanel, type ModelSelection } from "./ModelPicker";
import { ChatAnswer } from "./ChatAnswer";
import { groupPending, historyUrl, mergeTurns, pendingSummaries, restoreTurns, stageTurn, syncHistory,
  type PendingTurn } from "./chatHistoryStore";
import { MemorySuggestions } from "./MemorySuggestions";

type Fact = { key:string; content:string };
type Turn = {
  question:string; answer:string; model:string; error?:string;
  suggestionId?:string; source?:string; memoriesUsed?:Fact[]; memoryStatus?:"USED"|"NONE"|"UNAVAILABLE";
};
type Session = { turns: Turn[]; current?: ChatSummary; draft: string };
type Job = { id:string; controller:AbortController; extraction:string; memoryEnabled:boolean };

function cancel(job:Job) {
  job.controller.abort();
  void fetch("/api/v1/chat/"+job.id+"/stop", {method:"POST",keepalive:true}).catch(()=>{});
}

async function stream(job:Job, turn:Turn, previous:Turn[], append:(text:string)=>void) {
  const history = previous.filter(t=>!t.error && t.answer).slice(-6)
    .map(({question,answer})=>({question,answer:answer.slice(0,16000)}));
  const response = await fetch("/api/v1/chat/stream", {
    method:"POST", headers:{"Content-Type":"application/json"},signal:job.controller.signal,
    body:JSON.stringify({id:job.id, message:turn.question, model:turn.model, history, memoryEnabled:job.memoryEnabled,
      extractionEnabled:job.extraction!=="off", extractionModel:job.extraction==="off" ? undefined : job.extraction || undefined})
  });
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
        if(chunk.type==="complete") {
          turn.memoryStatus=chunk.memoryStatus;
          turn.memoriesUsed=chunk.memoriesUsed;
          return;
        }
        if(chunk.type==="error") throw Error(chunk.text);
        if(chunk.type==="token") append(chunk.text);
      }
    }
  } finally { await reader.cancel().catch(()=>{}); }
}

export function Chat({ visible, ...selection }: ModelSelection & { visible: boolean }) {
  const model = selection.model?.name;
  const [extraction, setExtraction] = useState("");
  const [useMemory, setUseMemory] = useState(false);
  const [temporary, setTemporary] = useState(false);
  const previousSession = useRef<Session | null>(null);
  const [turns, setTurns] = useState<Turn[]>([]);
  const [draft, setDraft] = useState("");
  const [busy, setBusy] = useState(false);
  const [saving, setSaving] = useState(false);
  const [catalog, setCatalog] = useState<ChatSummary[]>([]);
  const [queue, setQueue] = useState<PendingTurn[]>([]);
  const pending = useRef<PendingTurn[]>([]);
  const snapshots = useRef(new Map<string, Turn[]>());
  const groups = useMemo(() => groupPending(queue), [queue]);
  const local = useMemo(() => pendingSummaries(groups), [groups]);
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
  const [away, setAway] = useState(false);
  const thread = useRef<HTMLDivElement>(null);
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
    return () => { if (active.current) cancel(active.current); };
  }, []);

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
      const response = await fetch(historyUrl, {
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
    const retry = () => { if (!document.hidden) refresh(); };
    const timer = window.setInterval(retry, 15000);
    window.addEventListener("online", retry);
    document.addEventListener("visibilitychange", retry);
    return () => {
      window.clearInterval(timer);
      window.removeEventListener("online", retry);
      document.removeEventListener("visibilitychange", retry);
    };
  }, [busy, storage, groups, refresh]);

  useEffect(() => {
    const desktop = window.matchMedia("(min-width: 901px)");
    const close = () => { drawer.current?.close(); setMobile(!desktop.matches); };
    close();
    desktop.addEventListener("change", close);
    return () => desktop.removeEventListener("change", close);
  }, [visible]);

  const scrollToLatest = useCallback(() => {
    follow.current = true;
    setAway(false);
    if (thread.current) thread.current.scrollTop = thread.current.scrollHeight;
  }, []);

  useEffect(() => {
    if (visible && follow.current) scrollToLatest();
  }, [turns, visible, scrollToLatest]);

  const show = useCallback((session: Session, isTemporary = false) => {
    drawer.current?.close();
    setCurrent(session.current);
    setTurns(session.turns);
    setDraft(session.draft);
    setNotice("");
    setTemporary(isTemporary);
    if (!isTemporary) previousSession.current = null;
    scrollToLatest();
  }, [scrollToLatest]);

  const newChat = useCallback(() => {
    if (!busy) show({ turns: [], draft: "" });
  }, [busy, show]);

  function toggleTemporary() {
    if (busy) return;
    if (temporary) {
      show(previousSession.current ?? { turns: [], draft: "" });
    } else {
      previousSession.current = { turns, current, draft };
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
      show({ current: item, turns: available, draft: "" });
      if (!snapshot && waiting[0].revision >= 0) {
        setNotice("Showing pending replies only. Reopen this chat after sync for the full conversation.");
      }
      return;
    }
    setBusy(true);
    try {
      const response = await fetch(historyUrl + "/" + item.id, { cache: "no-store" });
      if (!response.ok) throw Error();
      const data = await response.json();
      show({ current: { ...item, revision: data.revision },
        turns: data.turns, draft: "" });
      setStorage("ready");
    } catch {
      setNotice("Could not open this chat. Reload history and try again.");
    } finally { setBusy(false); }
  }, [busy, groups, show]);

  async function send(question = draft.trim(), previous = turns) {
    if (!model || !question || active.current || busy || checking || conflict) return;
    const job: Job = {
      id: crypto.randomUUID(), controller: new AbortController(),
      extraction: !canSave || unavailable ? "off" : extraction,
      memoryEnabled: canSave && useMemory,
    };
    active.current = job;
    const turn: Turn = { question, answer: "", model };
    const update = () => setTurns([...previous, { ...turn }]);
    setBusy(true);
    setNotice("");
    scrollToLatest();
    if (previous === turns) setDraft("");
    update();
    try {
      await stream(job, turn, previous, text => { turn.answer += text; update(); });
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
            revision: current?.revision ?? -1,
            replace: false,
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
    } finally { active.current = null; setBusy(false); }
  }

  // Keep the history tree stable while tokens stream or the draft changes.
  const sidebar = useMemo(() => <ChatHistory
    saved={listed} local={local} selected={current?.id}
    storage={storage} busy={busy || storage === "checking"} start={newChat} open={reopen}
    close={() => mobile ? drawer.current?.close() : setCollapsed(true)}
    refresh={refresh} atRisk={queue.some(row => row.volatile)} hasConflict={queue.some(row => row.conflict)}
  />, [listed, local, queue, current?.id, storage, busy, newChat, reopen, mobile, refresh]);

  const mode = temporary ? "No history or saved memories"
    : saving ? "Saving…" : checking ? "Checking MySQL…"
    : conflict ? "Sync blocked. The saved version differs or the change was rejected. Copy your reply into a new chat."
    : tabOnly ? "Not saved · Keep this tab open until MySQL reconnects"
    : localThread ? "Pending sync · Stored in this browser"
    : storage === "disabled" ? "MySQL profile disabled · New replies will wait in this browser"
    : storage === "offline" ? "MySQL unavailable · New replies will wait in this browser"
    : current ? "Saved to MySQL" : "MySQL connected";

  return <main className="chat" hidden={!visible}>
    {!mobile && !collapsed && <div className="desktopHistory">
      {sidebar}
    </div>}
    <dialog className="historyDrawer" ref={drawer} aria-label="Chat history"
      onClick={event => { if (event.target === event.currentTarget) event.currentTarget.close(); }}>
      {mobile && sidebar}
    </dialog>
    <div className="chatMain">
      <div className="chatTop">
        <button className="chatIcon mobileHistory" aria-label="Show chat history"
          onClick={() => drawer.current?.showModal()}><PanelLeft size={19}/></button>
        {!mobile && collapsed && <button className="chatIcon desktopHistory" aria-label="Show chat history"
          onClick={() => setCollapsed(false)}><PanelLeft size={19}/></button>}
        <ModelPicker {...selection}/>
        <button className="tempToggle" role="switch" aria-checked={temporary} disabled={busy}
          title={temporary ? "Leave temporary chat and return to your previous conversation" : "Start a fresh chat without saved history or memory"}
          aria-label="Temporary chat" onClick={toggleTemporary}>
          <CircleDashed size={17}/><span>Temporary chat</span><i aria-hidden="true"/>
        </button>
        <MenuPanel label="Chat settings" className="chatSettings" trigger={<SlidersHorizontal size={17}/>}>
          {() => <>
            <strong>Chat settings</strong>
            <p>{mode}</p>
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
        <button className="chatIcon quickNew" disabled={busy} onClick={newChat} title="New chat" aria-label="New chat">
          <Plus size={19}/>
        </button>
      </div>
      {notice && <div className="chatNotice" role="status">{notice}</div>}
      <div className="thread" ref={thread} role="region" aria-label="Messages" tabIndex={0}
        onScroll={event => {
          const el = event.currentTarget;
          follow.current = el.scrollHeight - el.scrollTop - el.clientHeight < 60;
          setAway(!follow.current);
        }}>
        {!turns.length && <section>
          {temporary ? <CircleDashed size={46}/> : <span className="chatEmblem" aria-hidden="true"/>}
          <h1>{temporary ? "Temporary chat" : "Ask AURA AI"}</h1>
          <p>{temporary ? "This chat stays out of history. It won’t read or create memories." : mode}</p>
        </section>}
        {turns.map((t,i)=><article key={i}>
          <p className="question">{t.question}</p>
          <small>AURA AI · {t.model}</small>
          {t.answer ? <ChatAnswer text={t.answer}/> : !t.error && <p>Thinking…</p>}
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
          {t.error && <div role="status">{t.error}</div>}
          {t.suggestionId && <MemorySuggestions key={t.suggestionId} requestId={t.suggestionId} source={t.source}/>}
          {i===turns.length-1 && t.error && !busy && !conflict && !checking && <button onClick={()=>send(t.question,turns.slice(0,-1))}><RotateCcw size={14}/>Retry</button>}
        </article>)}
      </div>
      <div className="composeArea">
        {away && <button className="jumpLatest" aria-label="Jump to latest message" onClick={scrollToLatest}>
          <ArrowDown size={17}/>
        </button>}
        <form onSubmit={event => { event.preventDefault(); void send(); }}>
          <textarea aria-label="Message" placeholder={temporary ? "Message in temporary chat…" : "Message AURA AI…"}
            rows={1} maxLength={16000} autoComplete="off" value={draft} onChange={e => setDraft(e.target.value)}
            onKeyDown={e => {
              if (e.key === "Enter" && !e.shiftKey && !e.nativeEvent.isComposing) {
                e.preventDefault();
                void send();
              }
            }}/>
          {busy
            ? <button key="stop" type="button" disabled={saving || !active.current} aria-label="Stop"
                onClick={() => active.current && cancel(active.current)}><Square size={15} fill="currentColor"/></button>
            : <button key="send" aria-label="Send" disabled={checking || conflict || !model || !draft.trim()}><ArrowUp/></button>}
        </form>
        {turns.length > 0 && (!busy || saving) && <small role="status">{mode}
          {localThread && !conflict && !checking && !busy && <button type="button" onClick={refresh}>Sync now</button>}
        </small>}
      </div>
    </div>
  </main>;
}
