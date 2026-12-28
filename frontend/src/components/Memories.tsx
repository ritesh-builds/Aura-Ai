"use client";

import { useEffect, useRef, useState, type FormEvent } from "react";
import {
  Archive, ArchiveRestore, Bookmark, BriefcaseBusiness, ChevronLeft, ChevronRight,
  Folder, GraduationCap, Pencil, Plus, RefreshCw, Repeat, Search, SlidersHorizontal,
  Target, UserRound, X,
} from "lucide-react";

const types = {
  PERSONAL: UserRound, PREFERENCE: SlidersHorizontal, EDUCATION: GraduationCap,
  PROFESSIONAL: BriefcaseBusiness, PROJECT: Folder, GOAL: Target, HABIT: Repeat,
};
type Category = keyof typeof types;
type Status = "ACTIVE" | "ARCHIVED";
type Memory = {
  id: number; key: string; type: Category; content: string; importance: number;
  status: Status; updatedAt: string; revision: number;
};
type Result = { items: Memory[]; page: number; size: number; totalElements: number; totalPages: number };
type Command = { kind: "add" } | { kind: "edit" | "archive" | "restore"; item: Memory };

const endpoint = "/api/v1/memories";
const pretty = (name: string) => name[0] + name.slice(1).toLowerCase();
const categories = Object.keys(types).map(type => <option key={type} value={type}>{pretty(type)}</option>);
const date = new Intl.DateTimeFormat("en", { month: "short", day: "numeric", year: "numeric" });

function MemoryDialog({ command, close, done, storageError, checking, retry }: {
  storageError: string; checking: boolean; retry: () => void;
  command: Command; close: () => void; done: (message: string) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [conflict, setConflict] = useState(false);
  const { kind } = command;
  const item = command.kind === "add" ? undefined : command.item;
  const offline = kind === "add" && !!storageError;
  const editing = kind === "add" || kind === "edit";
  const [importance, setImportance] = useState(item?.importance ?? 5);
  const title = pretty(kind) + " memory";
  const submitLabel = kind === "edit" ? "Save changes" : kind === "add" ? "Save memory" : pretty(kind);

  useEffect(() => { dialog.current?.showModal(); }, []);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy || conflict || offline || checking) return;
    const form = new FormData(event.currentTarget);
    const url = item ? endpoint + "/" + item.id : endpoint;
    const suffix = !editing && item ? "/" + kind + "?revision=" + item.revision : "";
    const body = editing ? {
      key: item?.key ?? String(form.get("key")).trim(),
      content: String(form.get("content")).trim(),
      type: form.get("type"), importance, approved: true, revision: item?.revision,
    } : undefined;
    if (body && !body.content) { setError("Write a fact or preference before saving."); return; }
    setBusy(true);
    setError("");
    try {
      const response = await fetch(url + suffix, {
        method: editing ? (item ? "PUT" : "POST") : "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
      });
      if (response.status === 409 && !item) {
        setError("This key is already in use. Edit the active memory or restore it from Archived.");
      } else if (!item && (response.status === 404 || response.status === 503)) {
        setError("Save was not confirmed. Your draft is still here. Check for an existing memory before retrying.");
        retry();
      } else if (response.status === 409 || response.status === 404) {
        setConflict(true);
        setError("This memory has changed. Copy any unsaved text and reload the list.");
      } else if (response.status === 400) {
        setError("Check the key and content. Leave passwords, codes and API keys out of memories.");
      } else if (!response.ok) {
        setError("Could not confirm the change. Check the backend and refresh the list.");
      } else {
        done(editing ? "Memory saved" : kind === "archive" ? "Memory archived" : "Memory restored");
      }
    } catch {
      setError("Connection interrupted. Refresh the list before trying again.");
    } finally { setBusy(false); }
  }

  return <dialog className="memoryDialog" ref={dialog} aria-labelledby="memoryTitle"
    onCancel={event => { event.preventDefault(); if (!busy) close(); }}>
    <form onSubmit={submit}>
      <div className="memLine">
        <h2 id="memoryTitle">{title}</h2>
        <button type="button" className="icon" aria-label="Close" disabled={busy} onClick={close}><X size={18}/></button>
      </div>
      {kind === "add" && (offline || checking) && <div className="storageHelp" role="status">
        {checking ? "Checking storage…" : <>
          <p>{storageError} You can keep editing this draft while the form is open.</p>
          <button type="button" onClick={() => { setError(""); retry(); }}>Retry connection</button>
        </>}
      </div>}
      {editing ? <>
        <label>Memory key
          <input name="key" required readOnly={!!item} defaultValue={item?.key} maxLength={128}
            pattern="[a-zA-Z][a-zA-Z0-9]*([._\-][a-zA-Z0-9]+)*" placeholder="user.language"
            title="Start with a letter. Separate words with dots, hyphens or underscores."/>
        </label>
        <label>What should AURA AI remember?
          <textarea name="content" required maxLength={2000} rows={4} defaultValue={item?.content}
            placeholder="I prefer short replies in Hinglish."/>
        </label>
        <label>Category<select name="type" defaultValue={item?.type ?? "PREFERENCE"}>{categories}</select></label>
        <label>Importance · {importance}/10
          <input type="range" min="1" max="10" value={importance} onChange={e => setImportance(Number(e.target.value))}/>
        </label>
      </> : <>
        <p className="memQuote">{item?.content}</p>
        <p>{kind === "archive" ? "You can restore this memory from Archived at any time."
          : "This memory will reappear in your active list."}</p>
      </>}
      {error && !offline && !checking && <p role="alert">{error}</p>}
      <div className="memChoices">
        <button type="button" disabled={busy} onClick={close}>Cancel</button>
        {conflict ? <button className="memPrimary" type="button" onClick={() => done("List refreshed")}>Reload list</button>
          : <button className="memPrimary" type="submit" disabled={busy || offline || checking}>{busy ? "Saving…" : submitLabel}</button>}
      </div>
    </form>
  </dialog>;
}

export function Memories() {
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [query, setQuery] = useState("");
  const [type, setType] = useState("");
  const [sort, setSort] = useState("NEWEST");
  const [page, setPage] = useState(0);
  const [refresh, setRefresh] = useState(0);
  const [data, setData] = useState<Result>();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [command, setCommand] = useState<Command>();
  const [notice, setNotice] = useState("");
  const top = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError("");
    const timer = setTimeout(async () => {
      const params = new URLSearchParams({ status, sort, page: String(page), q: query.trim() });
      if (type) params.set("type", type);
      try {
        const response = await fetch(endpoint + "?" + params, { cache: "no-store", signal: AbortSignal.any([controller.signal, AbortSignal.timeout(10000)]) });
        if (controller.signal.aborted) return;
        if (response.status === 404) {
          setData(undefined);
          setError("Memory route unavailable (404). Check the backend URL and MySQL profile.");
        } else {
          if (!response.ok) throw Error();
          const result: Result = await response.json();
          if (controller.signal.aborted) return;
          const last = Math.max(0, result.totalPages - 1);
          if (page > last) { setPage(last); return; }
          setData(result);
        }
        setLoading(false);
      } catch {
        if (!controller.signal.aborted) {
          setData(undefined);
          setError("Could not load memories. Check the local backend and retry.");
          setLoading(false);
        }
      }
    }, query.trim() ? 240 : 0);
    return () => { clearTimeout(timer); controller.abort(); };
  }, [status, sort, page, query, type, refresh]);

  useEffect(() => {
    if (!notice) return;
    const timer = setTimeout(() => setNotice(""), 3500);
    return () => clearTimeout(timer);
  }, [notice]);

  function clearFilters() { setQuery(""); setType(""); setSort("NEWEST"); setPage(0); }
  function go(index: number) {
    setPage(index);
    top.current?.scrollIntoView({ block: "start" });
  }

  return <main className="memories wrap motion-safe:animate-rise">
    <div className="memLine memHeading">
      <h1>Memories</h1>
      <button className="memPrimary motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" onClick={() => setCommand({ kind: "add" })}><Plus size={17}/>Add memory</button>
    </div>
    <div className="memLine memTabs" ref={top}>
      <div role="group" aria-label="Memory status">
        {(["ACTIVE","ARCHIVED"] as const).map(value =>
          <button className="motion-safe:transition-colors motion-safe:duration-200" key={value} aria-pressed={status === value} onClick={() => {setStatus(value); setPage(0);}}>
            {pretty(value)}{status === value && data && !loading && <span className="motion-safe:animate-pop">{data.totalElements}</span>}
          </button>)}
      </div>
      <button aria-label="Refresh memories" title="Refresh memories" className="icon motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" disabled={loading}
        onClick={() => setRefresh(n=>n+1)}><RefreshCw size={16} className={loading ? "spin" : ""}/></button>
    </div>
    <div className="memFilters">
      <label><Search size={17}/><input type="search" aria-label="Search memories" placeholder="Search memories"
        maxLength={128} value={query} onChange={e=>{setQuery(e.target.value);setPage(0);}}/></label>
      <select aria-label="Filter category" value={type} onChange={e=>{setType(e.target.value);setPage(0);}}>
        <option value="">All categories</option>{categories}
      </select>
      <select aria-label="Sort memories" value={sort} onChange={e=>{setSort(e.target.value);setPage(0);}}>
        <option value="NEWEST">Recently updated</option><option value="OLDEST">Oldest updated</option>
        <option value="IMPORTANCE">Highest importance</option><option value="KEY">Key A–Z</option>
      </select>
    </div>
    {error && <p role="alert" className="notice">{error}<button onClick={()=>setRefresh(n=>n+1)}>Retry</button></p>}
    {!error && !data && <p role="status">Loading memories…</p>}
    {data && <div aria-busy={loading} className="memResults motion-safe:transition-opacity motion-safe:duration-200" inert={loading}>
      {!data.items.length && <div className="memEmpty motion-safe:animate-rise">
        <Bookmark size={30} strokeWidth={1.5}/>
        <h2>{query || type ? "No matching memories" : status === "ACTIVE" ? "No saved memories yet" : "No archived memories"}</h2>
        {query || type ? <button onClick={clearFilters}>Clear filters</button> :
          <p>{status === "ACTIVE" ? "Add a fact here or save a suggestion from chat." : "Archived memories will appear here."}</p>}
      </div>}
      {data.items.map((item, idx)=>{
        const Icon = types[item.type];
        return <article className="memRow motion-safe:animate-rise motion-safe:transition-colors motion-safe:duration-200"
          style={{ animationDelay: `${Math.min(idx, 5) * 28}ms` }} key={item.id}>
          <div className="memSymbol"><Icon size={19}/></div>
          <div className="memBody">
            <div className="memMeta"><strong>{pretty(item.type)}</strong><code>{item.key}</code></div>
            <p>{item.content}</p>
            <div className="memMeta"><span>Importance {item.importance}/10</span>
              <span>Updated {date.format(new Date(item.updatedAt + "Z"))}</span></div>
          </div>
          <div className="memTools">
            {item.status === "ACTIVE" ? <>
              <button onClick={()=>setCommand({kind:"edit",item})}><Pencil size={15}/>Edit</button>
              <button onClick={()=>setCommand({kind:"archive",item})}><Archive size={15}/>Archive</button>
            </> : <button onClick={()=>setCommand({kind:"restore",item})}><ArchiveRestore size={15}/>Restore</button>}
          </div>
        </article>;
      })}
      {data.totalPages > 1 && <div className="memLine memPager">
        <button disabled={!page} onClick={()=>go(page-1)}><ChevronLeft size={16}/>Previous</button>
        <span>Page {data.page+1} of {data.totalPages}</span>
        <button disabled={page+1>=data.totalPages} onClick={()=>go(page+1)}>Next<ChevronRight size={16}/></button>
      </div>}
    </div>}
    {command && <MemoryDialog command={command} storageError={error} checking={loading}
      retry={() => setRefresh(n => n + 1)} close={()=>setCommand(undefined)} done={message=>{
      if (command.kind==="add") { setStatus("ACTIVE"); clearFilters(); }
      setCommand(undefined); setNotice(message); setRefresh(n=>n+1);
    }}/>}
    {notice && <div role="status" className="memToast motion-safe:animate-rise">{notice}</div>}
  </main>;
}
