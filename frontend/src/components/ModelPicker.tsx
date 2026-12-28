"use client";

import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import { Check, ChevronDown, LayoutGrid } from "lucide-react";
import { Mark } from "../app/artwork";
import { displayName, type Model } from "../app/models";

export type ModelSelection = {
  model?: Model;
  models: Model[];
  selectModel: (name: string) => void;
  openModels: () => void;
};

export function MenuPanel({ label, trigger, children, className }: {
  label: string;
  trigger: ReactNode;
  children: (close: () => void) => ReactNode;
  className: string;
}) {
  const id = useId();
  const root = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const [open, setOpen] = useState(false);
  useEffect(() => {
    if (!open) return;
    const outside = (event: Event) => {
      if (!root.current?.contains(event.target as Node)) setOpen(false);
    };
    document.addEventListener("pointerdown", outside);
    document.addEventListener("focusin", outside);
    return () => {
      document.removeEventListener("pointerdown", outside);
      document.removeEventListener("focusin", outside);
    };
  }, [open]);
  function close() {
    setOpen(false);
    button.current?.focus();
  }
  return <div className={"menuAnchor " + className} ref={root} onKeyDown={event => {
    if (event.key === "Escape" && open) {
      event.stopPropagation();
      close();
    }
  }}>
    <button type="button" ref={button} className="motion-safe:transition-all motion-safe:duration-200 motion-safe:active:scale-95" onClick={() => setOpen(value => !value)}
      aria-label={label} title={label} aria-expanded={open} aria-controls={id}>
      {trigger}
    </button>
    <div id={id} className="menuPanel" role="group" aria-label={label} inert={!open} hidden={!open}>
      {children(close)}
    </div>
  </div>;
}

export function ModelPicker({ model, models, selectModel, openModels }: ModelSelection) {
  const current = model && displayName(model);
  return <MenuPanel className="modelPicker" label={model ? "Change model, " + model.name : "Choose model"}
    trigger={<>
      {model && <Mark model={model.name}/>}
      <span>{current ? [current.name, current.variant].filter(Boolean).join(" ") : "Choose model"}</span>
      <ChevronDown size={15}/>
    </>}>
    {close => <>
      <strong>Local models</strong>
      {!models.length && <p>No models available. Check Ollama in Models.</p>}
      {models.map(item => {
        const { name, variant } = displayName(item);
        return <button key={item.name} aria-pressed={item.name === model?.name} onClick={() => {
          selectModel(item.name);
          close();
        }}>
          <Mark model={item.name}/>
          <span>{name} {variant}<small>{item.name}</small></span>
          {item.name === model?.name && <Check size={16}/>}
        </button>;
      })}
      <button className="manageModels" onClick={() => { close(); openModels(); }}>
        <LayoutGrid size={16}/> Manage models
      </button>
    </>}
  </MenuPanel>;
}
