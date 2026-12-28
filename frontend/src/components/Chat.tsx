"use client";
import { useEffect, useRef, useState } from "react";
import { ArrowUp, Square, Plus, ChevronDown, Bookmark } from "lucide-react";
import { MemorySuggestions } from "./MemorySuggestions";

type Fact = { key:string; content:string };
type Turn = {
  question:string; answer:string; model:string; error?:string; saved?:boolean;
  suggestionId?:string; source?:string; memoriesUsed?:Fact[]; memoryStatus?:"USED"|"NONE"|"UNAVAILABLE";
};
type ChatSummary = {id:string;title:string;revision:number};
const historyUrl = "/api/v1/chat/history";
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

export function Chat({model,models,openModels,visible}:{model?:string;models:string[];openModels:()=>void;visible:boolean}) {
  const [extraction,setExtraction] = useState("");
  const [useMemory,setUseMemory] = useState(false);
  useEffect(()=>{
    setExtraction(localStorage.getItem("aura.extractionModel") ?? "");
    setUseMemory(localStorage.getItem("aura.useMemory")!=="off");
  },[]);
  const unavailable = !!extraction && extraction!=="off" && !models.includes(extraction);
  const [turns,setTurns] = useState<Turn[]>([]);
  const [draft,setDraft] = useState("");
  const [busy,setBusy] = useState(false);
  const [catalog,setCatalog] = useState<ChatSummary[]>([]);
  const [current,setCurrent] = useState<ChatSummary>();
  const [storage,setStorage] = useState("Checking history…");
  const [saving,setSaving] = useState(false);
  useEffect(()=>{
    const controller = new AbortController();
    fetch(historyUrl,{cache:"no-store",signal:controller.signal}).then(async response=>{
      if(response.status===404) return setStorage("Tab only");
      if(!response.ok) throw Error();
      setCatalog(await response.json());
      setStorage("Saved chats");
    }).catch(()=>{if(!controller.signal.aborted) setStorage("History offline · Tab only");});
    return ()=>controller.abort();
  },[]);

  async function reopen(id:string) {
    const chat = catalog.find(c=>c.id===id);
    if(!chat || busy) return;
    setBusy(true);
    try {
      const response = await fetch(historyUrl+"/"+id,{cache:"no-store"});
      if(!response.ok) throw Error();
      const data = await response.json();
      setCurrent({...chat,revision:data.revision});
      setTurns(data.turns.map((t:Turn)=>({...t,saved:true})));
      setDraft("");
      setStorage("Saved chats");
    } catch { setStorage("Open failed · Tab only"); }
    finally { setBusy(false); }
  }
  const active = useRef<Job|null>(null);
  const end = useRef<HTMLDivElement>(null);
  useEffect(()=>()=>{if(active.current) cancel(active.current);},[]);
  useEffect(()=>{if(visible) end.current?.scrollIntoView({block:"nearest"});},[turns,visible]);

  async function send(question = draft.trim(), previous = turns) {
    if(!model || !question || active.current || busy || storage==="Checking history…") return;
    const job = {id:crypto.randomUUID(),controller:new AbortController(),extraction:unavailable?"off":extraction,
      memoryEnabled:useMemory && storage!=="Tab only"};
    active.current = job;
    const replace = previous !== turns && !!turns.at(-1)?.saved;
    const turn:Turn = {question,answer:"",model,saved:replace};
    const update = () => setTurns([...previous,{...turn}]);
    setBusy(true);
    if(previous===turns) setDraft("");
    update();
    try {
      await stream(job,turn,previous,text=>{turn.answer+=text;update();});
      if(storage==="Saved chats") {
        setSaving(true);
        try {
          const result = await fetch(historyUrl+"/"+(current?.id ?? job.id),{
            method:"PUT",headers:{"Content-Type":"application/json"},
            body:JSON.stringify({turn:{question,answer:turn.answer,model},revision:current?.revision ?? -1,replace})
          });
          if(!result.ok) throw Error();
          const chat:ChatSummary = await result.json();
          setCurrent(chat);
          setCatalog(old=>[chat,...old.filter(c=>c.id!==chat.id)]);
          turn.source=chat.id;
          turn.saved=true;
        } catch { setStorage("Save failed · Tab only"); }
        finally { setSaving(false); }
      }
      if(job.extraction!=="off") turn.suggestionId=job.id;
      update();
    } catch(error) {
      turn.error = job.controller.signal.aborted ? "Stopped" : (error as Error).message;
      update();
    } finally { active.current=null;setBusy(false); }
  }

  return <main className="chat" hidden={!visible}>
    <div className="chatTop">
      <button className="modelLink" onClick={openModels}><span>{model || "Choose model"}</span> <ChevronDown size={15}/></button>
      <button type="button" className="memorySwitch" role="switch" aria-label="Use saved memories"
        title={storage==="Tab only" ? "Saved memories require database storage" : "Use saved facts in the next reply. Extraction is separate."}
        aria-checked={useMemory && storage!=="Tab only"} disabled={storage==="Tab only" || storage==="Checking history…"}
        onClick={()=>{
          localStorage.setItem("aura.useMemory",useMemory?"off":"on");
          setUseMemory(!useMemory);
        }}>
        Memory <span aria-hidden="true"/>
      </button>
      <button disabled={busy} onClick={()=>{setTurns([]);setDraft("");setCurrent(undefined);
        if(catalog.length || storage.startsWith("Save failed")) setStorage("Saved chats");
      }}><Plus size={16}/> New chat</button>
    </div>
    <div className="chatOptions">
      <select aria-label="Chat history" disabled={busy || !catalog.length} value="" onChange={e=>void reopen(e.target.value)}>
        <option value="" disabled>{storage}{storage==="Saved chats" && current ? " · "+current.title : ""}</option>
        {catalog.map(c=><option key={c.id} value={c.id}>{c.title}</option>)}
      </select>
      <label className="memoryModel">Memory extraction
        <select value={extraction} onChange={e=>{
          setExtraction(e.target.value);
          localStorage.setItem("aura.extractionModel",e.target.value);
        }}>
          <option value="">Follow chat model</option>
          <option value="off">Off</option>
          {unavailable && <option value={extraction} disabled>Unavailable · Off</option>}
          {models.map(name=><option key={name} value={name}>{name}</option>)}
        </select>
      </label>
    </div>
    <div className="thread">
      {!turns.length && <section><span className="chatEmblem" aria-hidden="true"/><h1>Ask AURA AI</h1><p>Local chat · {storage}</p></section>}
      {turns.map((t,i)=><article key={i}>
        <p className="question">{t.question}</p>
        <small>AURA AI · {t.model}</small>
        <p>{t.answer || (!t.error && "Thinking…")}</p>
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
        {i===turns.length-1 && !busy && <button onClick={()=>send(t.question,turns.slice(0,-1))}>Retry</button>}
      </article>)}
      <div ref={end}/>
    </div>
    <form onSubmit={e=>{e.preventDefault();void send();}}>
      <textarea aria-label="Message" placeholder="Message AURA AI…" rows={2} maxLength={16000}
        value={draft} onChange={e=>setDraft(e.target.value)} onKeyDown={e=>{
          if(e.key==="Enter"&&!e.shiftKey&&!e.nativeEvent.isComposing){ e.preventDefault(); void send(); }
        }}/>
      {busy ? <button key="stop" type="button" disabled={saving || !active.current} aria-label="Stop" onClick={()=>active.current && cancel(active.current)}><Square size={16} fill="currentColor"/></button>
        : <button key="send" aria-label="Send" disabled={!model||!draft.trim()}><ArrowUp/></button>}
    </form>
  </main>;
}
