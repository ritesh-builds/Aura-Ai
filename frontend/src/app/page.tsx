"use client";

import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { ArrowUpRight, AudioLines, Box, Brain, Check, CircleAlert, CircleHelp, Copy,
  Eye, HardDrive, Layers3, LoaderCircle, Monitor, Moon, Mountain, RefreshCw, Search, SlidersHorizontal,
  SquareStack, Sun, Wrench, X, Palette, LayoutGrid, type LucideIcon } from "lucide-react";
import { VoiceWorkspace } from "../components/VoiceWorkspace";
import { Chat } from "../components/Chat";
import { Memories } from "../components/Memories";
import { Bookmark, MessageCircle } from "lucide-react";
import { orbRegistry, resolveOrb, type OrbVariant } from "../components/orb/OrbRenderer";
import { Artwork, Mark, type Theme } from "./artwork";
import { contextSize, displayName, matches, resolveModel, storageSize, type Catalog, type Model } from "./models";

const themes = [
  { id: "dune", label: "Dune", icon: Mountain },
  { id: "pulse", label: "Pulse", icon: AudioLines },
  { id: "ink", label: "Ink", icon: Layers3 },
] as const;
const modes = [
  { id: "light", label: "Light", icon: Sun },
  { id: "dark", label: "Dark", icon: Moon },
  { id: "system", label: "System", icon: Monitor },
] as const;
type ModePreference = (typeof modes)[number]["id"];
type ResolvedMode = "light" | "dark";
const features: Record<string, LucideIcon> = { vision: Eye, tools: Wrench, thinking: Brain };

function ModelName({ model }: { model: Model }) {
  const { name, variant } = displayName(model);
  return <>{name}{variant && <span className="variant">{variant}</span>}</>;
}

function ModelDetails({ model, close }: { model: Model; close: () => void }) {
  const ref = useRef<HTMLDialogElement>(null);
  const [copy, setCopy] = useState("Copy tag");
  useEffect(() => { ref.current?.showModal(); }, []);
  const rows = [
    ["Ollama tag", model.name], ["Other tags", model.aliases.join(", ")],
    ["Parameters", model.parameterSize], ["Size on disk", storageSize(model)],
    ["Max. context", model.contextLength ? model.contextLength.toLocaleString("en") + " tokens" : null],
    ["Quantization", model.quantization], ["Capabilities", model.capabilities.join(", ")],
  ];
  return <dialog ref={ref} onClose={close} aria-labelledby="model-title"
    onClick={e => { if (e.target === ref.current) ref.current.close(); }}>
    <div className="sheet">
      <button aria-label="Close details" className="icon close" onClick={() => ref.current?.close()}><X/></button>
      <Mark model={model.name}/>
      <h2 id="model-title"><ModelName model={model}/></h2>
      <dl>{rows.map(([label, value]) => value &&
        <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}</dl>
      <button className="action" onClick={async () => {
        try { await navigator.clipboard.writeText(model.name); setCopy("Copied"); }
        catch { setCopy("Select the tag above to copy"); }
      }}>{copy} <Copy size={16}/></button>
    </div>
  </dialog>;
}

type View = "voice" | "chat" | "models" | "memories";

export default function Workspace() {
  const [theme, setTheme] = useState<Theme>("ink");
  const [modePref, setModePref] = useState<ModePreference>("system");
  const [systemMode, setSystemMode] = useState<ResolvedMode>("dark");
  const resolvedMode: ResolvedMode = modePref === "system" ? systemMode : modePref;
  const [preferredOrb, setOrb] = useState<OrbVariant>("particle");
  const orb = resolveOrb(preferredOrb);
  const [view, setView] = useState<View>("voice");
  const library = view === "models";
  const chat = view === "chat";
  const tabs = useRef<HTMLElement>(null);
  const appearance = useRef<HTMLDialogElement>(null);
  const [catalog, setCatalog] = useState<Catalog>();
  const [selected, setSelected] = useState<string | null>(null);
  const [query, setQuery] = useState("");
  const [details, setDetails] = useState<Model>();
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [revision, setRevision] = useState(0);
  const [chatOpened, setChatOpened] = useState(false);
  const [chatBusy, setChatBusy] = useState(false);
  const [newChatSignal, setNewChatSignal] = useState(0);
  const [filter, setFilter] = useState("");
  const [showFilters, setShowFilters] = useState(false);

  // The tab labels have different widths and can change when the font loads.
  useLayoutEffect(() => {
    const nav = tabs.current;
    const selected = nav?.querySelector<HTMLButtonElement>('button[aria-pressed="true"]');
    if (!nav || !selected) return;
    const alignIndicator = () => {
      nav.style.setProperty("--tab-x", selected.offsetLeft + "px");
      nav.style.setProperty("--tab-width", selected.offsetWidth + "px");
      nav.dataset.indicator = "ready";
    };
    alignIndicator();
    const observer = new ResizeObserver(alignIndicator);
    observer.observe(nav);
    nav.querySelectorAll("button").forEach(button => observer.observe(button));
    return () => observer.disconnect();
  }, [view]);

  useEffect(() => {
    const params = new URLSearchParams(location.search);
    const requested = params.get("theme") ?? localStorage.getItem("aura.theme");
    const nextTheme = themes.find(t => t.id === requested)?.id ?? "ink";
    const style = params.get("orb") ?? localStorage.getItem("aura.orb");
    const requestedMode = params.get("mode") ?? localStorage.getItem("aura.mode");
    const validMode = modes.find(m => m.id === requestedMode)?.id;
    const media = window.matchMedia("(prefers-color-scheme: dark)");
    const syncSystem = () => setSystemMode(media.matches ? "dark" : "light");
    syncSystem();
    media.addEventListener("change", syncSystem);
    setOrb(resolveOrb(style));
    setTheme(nextTheme);
    setModePref(validMode ?? (nextTheme === "pulse" ? "dark" : "system"));
    const initial = params.get("view");
    if (initial === "chat" || initial === "models" || initial === "memories") setView(initial);
    if (initial === "chat") setChatOpened(true);
    setSelected(localStorage.getItem("aura.model"));
    return () => media.removeEventListener("change", syncSystem);
  }, []);

  useEffect(() => {
    document.documentElement.dataset.mode = resolvedMode;
    document.documentElement.style.colorScheme = resolvedMode;
  }, [resolvedMode]);

  useEffect(() => {
    const request = new AbortController();
    setLoading(true);
    setError("");
    fetch("/api/v1/models", { signal: request.signal, cache: "no-store" })
      .then(async res => {
        const data = await res.json();
        if (!res.ok) throw new Error(data.message ?? "Could not load models.");
        if (!request.signal.aborted) setCatalog(data);
      })
      .catch(err => { if (!request.signal.aborted) setError(err.message); })
      .finally(() => { if (!request.signal.aborted) setLoading(false); });
    return () => request.abort();
  }, [revision]);

  useEffect(() => {
    if (!error || loading) return;
    const reconnect = () => { if (!document.hidden) setRevision(r => r + 1); };
    const timer = window.setTimeout(reconnect, 15000);
    window.addEventListener("online", reconnect);
    document.addEventListener("visibilitychange", reconnect);
    return () => {
      window.clearTimeout(timer);
      window.removeEventListener("online", reconnect);
      document.removeEventListener("visibilitychange", reconnect);
    };
  }, [error, loading]);

  const active = catalog && resolveModel(catalog, selected);
  const all = catalog?.models ?? [];
  const visible = all.filter(m => matches(m, query) && (!filter || m.capabilities.includes(filter)));
  const retry = () => setRevision(r => r + 1);
  const status = loading ? "Checking" : error ? "Offline" : "Ollama online";

  function selectModel(name: string) {
    setSelected(name);
    localStorage.setItem("aura.model", name);
  }

  const selection = { model: active, models: all, selectModel, openModels: () => navigate("models") };

  function navigate(next: View) {
    if (next === "chat") setChatOpened(true);
    setView(next);
    const url = new URL(location.href);
    if (next !== "voice") url.searchParams.set("view", next);
    else url.searchParams.delete("view");
    history.replaceState(null, "", url);
  }

  function updateMode(next: ModePreference) {
    setModePref(next);
    localStorage.setItem("aura.mode", next);
    const url = new URL(location.href);
    url.searchParams.set("mode", next);
    history.replaceState(null, "", url);
  }

  return <div className={`app ${theme} ${library || view === "memories" ? "library" : "orbPage"}`} data-orb={orb} data-view={view} data-mode={resolvedMode}>
    <header>
      <div className="wrap nav">
        <button type="button" className="brand motion-safe:transition-transform motion-safe:duration-150 motion-safe:active:scale-95"
          data-busy={chatBusy || undefined}
          title="New chat" aria-label="New chat"
          onClick={() => {
            navigate("chat");
            if (!chatBusy) setNewChatSignal(n => n + 1);
          }}>
          <svg width="36" height="32" viewBox="0 0 40 32" aria-hidden>
            <path className="auraBar1" fill="currentColor" d="M0 30 16 2h8L8 30z"/>
            <path className="auraBar2" fill="currentColor" d="M13 30L25 9l14 21h-9l-5-8-4 8Z"/>
          </svg>
          <span className="brandWordmark">AURA <span>AI</span></span>
        </button>
        <nav ref={tabs} className="views" aria-label="Workspace">
          <button className="motion-safe:transition-colors motion-safe:duration-200 motion-safe:active:scale-95" aria-pressed={view === "voice"} onClick={() => navigate("voice")}><AudioLines size={16}/> Voice</button>
          <button className="motion-safe:transition-colors motion-safe:duration-200 motion-safe:active:scale-95" aria-pressed={chat} onClick={() => navigate("chat")}><MessageCircle size={16}/> Chat</button>
          <button className="motion-safe:transition-colors motion-safe:duration-200 motion-safe:active:scale-95" aria-pressed={library} onClick={() => navigate("models")}><LayoutGrid size={15}/> Models</button>
          <button className="motion-safe:transition-colors motion-safe:duration-200 motion-safe:active:scale-95" aria-pressed={view === "memories"} onClick={() => navigate("memories")}><Bookmark size={15}/> Memories</button>
        </nav>
        <dialog className="appearance" ref={appearance} aria-label="Appearance">
          <h2>Appearance</h2>
          <button className="icon close motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" aria-label="Close" onClick={() => appearance.current?.close()}><X size={17}/></button>
          {Object.keys(orbRegistry).length > 1 && <>
          <h3>Voice visualization</h3>
          <div className="orbOptions" role="group" aria-label="Orb style">
            {(Object.keys(orbRegistry) as OrbVariant[]).map(key =>
              <button className="motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" key={key} data-variant={key} aria-pressed={orb === key} onClick={() => {
                setOrb(key);
                localStorage.setItem("aura.orb", key);
                const url = new URL(location.href);
                url.searchParams.set("orb", key);
                history.replaceState(null, "", url);
                appearance.current?.close();
              }}>
                <span aria-hidden="true"/>
                {orbRegistry[key].label}
                {orb === key && <Check size={16}/>}
              </button>
            )}
          </div>
          </>}
          <h3>Color mode</h3>
          <div className="themes" role="group" aria-label="Color mode">
          {modes.map(({id,label,icon:Icon}) => <button className="motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" key={id} aria-pressed={modePref === id}
            onClick={() => updateMode(id)}><Icon size={16}/>{label}</button>)}
          </div>
          <h3>Theme</h3>
          <div className="themes" role="group" aria-label="Visual theme">
          {themes.map(({id,label,icon:Icon}) => <button className="motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" key={id} aria-pressed={theme === id}
            onClick={() => {
              setTheme(id);
              localStorage.setItem("aura.theme", id);
              const url = new URL(location.href);
              url.searchParams.set("theme", id);
              history.replaceState(null, "", url);
              appearance.current?.close();
            }}><Icon size={16}/>{label}</button>)}
          </div>
        </dialog>
        <div className="connection">
          <span role="status" className={loading ? "pending" : error ? "offline" : ""}><i className={!loading && !error ? "motion-safe:animate-pulse-dot" : undefined}/>{status}</span>
          {(library || error || (!loading && !all.length)) && <button className="icon motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" aria-label="Refresh models" title={error || "Refresh models"} disabled={loading} onClick={retry}>
            <RefreshCw size={17} className={loading ? "spin" : ""}/>
          </button>}
          <button className="icon motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95"
            aria-label={resolvedMode === "dark" ? "Switch to light mode" : "Switch to dark mode"}
            title={resolvedMode === "dark" ? "Switch to light mode" : "Switch to dark mode"}
            onClick={() => updateMode(resolvedMode === "dark" ? "light" : "dark")}>
            {resolvedMode === "dark" ? <Sun key="sun" size={17} className="motion-safe:animate-pop"/> : <Moon key="moon" size={17} className="motion-safe:animate-pop"/>}
          </button>
          <button className="icon motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" aria-label="Appearance" title="Appearance" onClick={() => appearance.current?.showModal()}>
            <Palette size={18}/>
          </button>
        </div>
      </div>
    </header>

    {chatOpened && <Chat visible={chat} {...selection} modelError={error} retryModels={retry} onBusyChange={setChatBusy} newChatSignal={newChatSignal}/>}
    {view === "memories" ? <Memories/> : chat ? null : !library ? <VoiceWorkspace variant={orb} {...selection}/> :
    <main className="wrap motion-safe:animate-rise">
      <section className="hero motion-safe:animate-rise" aria-live="polite">
        <Artwork theme={theme}/>
        <div className="heroText">
          <div className="kicker"><Box size={16}/>{active ? "Selected model" : "Local workspace"}</div>
          {active ? <>
            <h1 key={active.name} className="motion-safe:animate-rise-fast"><ModelName model={active}/></h1>
            <div className="stats">
              <span><HardDrive/>{storageSize(active)}</span>
              {active.contextLength && <span><SquareStack/>{contextSize(active)} context</span>}
              {active.quantization && <span>{active.quantization}</span>}
            </div>
            <button className="action motion-safe:transition-all motion-safe:duration-200 motion-safe:ease-out motion-safe:active:scale-[0.97]" onClick={() => setDetails(active)}>Model details <ArrowUpRight size={17}/></button>
          </> : <>
            <h1 className="motion-safe:animate-rise-fast">Model library</h1>
            {loading ? <div className="loading"><LoaderCircle className="spin" size={18}/>Checking Ollama…</div>
              : <button className="action motion-safe:transition-all motion-safe:duration-200 motion-safe:ease-out motion-safe:active:scale-[0.97]" onClick={retry}>Refresh models <RefreshCw size={16}/></button>}
          </>}
        </div>
      </section>

      {error && <div className="notice motion-safe:animate-rise-fast" role="alert"><CircleAlert size={18}/>{error}
        {catalog && " Showing the last available models."}<button onClick={retry}>Retry</button></div>}
      {!!catalog?.unavailableCount && <p role="status">Could not inspect {catalog.unavailableCount} model(s). Try refreshing.</p>}

      <section aria-label="Local models">
        <div className="toolbar">
          <h2>Local models <span className="count">{all.length}</span></h2>
          <div className="controls">
            <label className="search motion-safe:transition-colors motion-safe:duration-200"><Search size={17}/>
              <input aria-label="Search models" type="search" placeholder="Search models" value={query}
                onChange={e => setQuery(e.target.value)}/>
            </label>
            <button className="icon filter motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" aria-label="Filter by capability" title="Filter by capability"
              aria-expanded={showFilters} aria-pressed={!!filter} onClick={() => setShowFilters(!showFilters)}>
              <SlidersHorizontal size={18}/>
            </button>
          </div>
        </div>
        {showFilters && <div className="filters motion-safe:animate-rise-fast">{["", ...Object.keys(features)].map(f =>
          <button className="motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" key={f} aria-pressed={filter === f} onClick={() => setFilter(f)}>{f || "All models"}</button>)}</div>}
        <div className="models">
          {visible.map((m, idx) => <button key={m.name} aria-pressed={m.name === active?.name}
            style={{ animationDelay: `${Math.min(idx, 5) * 28}ms` }}
            className="card motion-safe:animate-rise motion-safe:transition-all motion-safe:duration-250 motion-safe:ease-out motion-safe:active:scale-[0.99]" onClick={() => selectModel(m.name)}>
            <span className="identity">
              <span className="logo"><Mark model={m.name}/></span>
              <span className="cardText">
                <strong><ModelName model={m}/></strong>
                <span className="tag">{m.name}</span>
              </span>
              <span className="radio motion-safe:transition-colors motion-safe:duration-200">{m.name === active?.name && <Check size={15} strokeWidth={3} className="motion-safe:animate-pop"/>}</span>
            </span>
            <span className="cardFooter">
              {m.capabilities.filter(f => f !== "completion").map(f => {
                const Icon = features[f] ?? CircleHelp;
                return <span className="feature" key={f}><Icon size={14}/>{f}</span>;
              })}
              <span className="disk">{storageSize(m)}</span>
            </span>
          </button>)}
        </div>
        {!loading && !error && !visible.length && <div className="empty motion-safe:animate-rise-fast">
          {all.length ? <>No matching models.<button onClick={() => {setQuery(""); setFilter("");}}>Clear filters</button></>
            : "No local chat models found. Install a chat model in Ollama, then refresh."}
        </div>}
      </section>
    </main>}
    {details && <ModelDetails model={details} close={() => setDetails(undefined)}/>}
  </div>;
}
