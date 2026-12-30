"use client";

import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import { Check, Code2, Copy, Download, GitBranch, Maximize2, RotateCcw, X, ZoomIn, ZoomOut } from "lucide-react";

const BLOCKED_TAGS = new Set([
  "script", "iframe", "object", "embed", "link", "meta", "base", "form", "input", "textarea", "button",
]);
const URL_ATTRS = new Set(["href", "xlink:href", "src"]);

/** Quote unquoted LLM node labels containing nested parentheses, quotes, or colons. */
function normalizeMermaid(source: string): string {
  return source
    .replace(/\b([A-Za-z0-9_.-]+)\[(?!\[|")([^[\]\n]+)\]/g, (full, id, label: string) => {
      if (!/[():"',]/.test(label)) return full;
      return `${id}["${label.trim().replace(/"/g, "'")}"]`;
    })
    .replace(/\b([A-Za-z0-9_.-]+)\{(?!\{|")([^{}\n]+)\}/g, (full, id, label: string) => {
      if (!/[():"',]/.test(label)) return full;
      return `${id}{"${label.trim().replace(/"/g, "'")}"}`;
    })
    .replace(/"[^"\n]*"|\b([A-Za-z0-9_.-]+)\((?![(["])((?:[^()\n]|\([^()\n]*\))+)\)/g, (full, id, label?: string) => {
      if (!id || !label) return full;
      if (!/[():"',/]/.test(label)) return full;
      return `${id}("${label.trim().replace(/"/g, "'")}")`;
    });
}

type Diagram = { svg: string; width: number; height: number };

function sanitizeSvg(raw: string): Diagram {
  let doc = new DOMParser().parseFromString(raw, "image/svg+xml");
  let root: Element = doc.documentElement;
  if (!root || root.tagName.toLowerCase() !== "svg" || doc.querySelector("parsererror")) {
    doc = new DOMParser().parseFromString(raw, "text/html");
    const found = doc.querySelector("svg");
    if (!found) throw new Error("Invalid diagram SVG");
    root = found;
  }
  const nodes = [root, ...Array.from(root.querySelectorAll("*"))];
  for (const el of nodes) {
    if (BLOCKED_TAGS.has(el.tagName.toLowerCase())) {
      el.remove();
      continue;
    }
    for (const attr of Array.from(el.attributes)) {
      const name = attr.name.toLowerCase();
      const value = attr.value.trim().toLowerCase();
      if (name.startsWith("on")) {
        el.removeAttribute(attr.name);
      } else if (URL_ATTRS.has(name) && (value.startsWith("javascript:") || value.startsWith("data:") || value.startsWith("vbscript:"))) {
        el.removeAttribute(attr.name);
      }
    }
  }
  if (!root.getAttribute("xmlns")) root.setAttribute("xmlns", "http://www.w3.org/2000/svg");
  const box = root.getAttribute("viewBox")?.trim().split(/[\s,]+/).map(Number);
  const width = box?.[2] ?? 0;
  const height = box?.[3] ?? 0;
  return {
    svg: root.outerHTML,
    width: Number.isFinite(width) && width > 0 ? width : 0,
    height: Number.isFinite(height) && height > 0 ? height : 0,
  };
}

function DiagramView({ diagram, expanded = false, children }: {
  diagram: Diagram; expanded?: boolean; children: ReactNode;
}) {
  const stage = useRef<HTMLDivElement>(null);
  const [viewport, setViewport] = useState({ width: 0, height: 0 });
  const [zoom, setZoom] = useState<"auto" | "fit" | number>("auto");

  useEffect(() => {
    const element = stage.current;
    if (!element) return;
    const observer = new ResizeObserver(([entry]) => {
      const { width, height } = entry.contentRect;
      if (width > 0) setViewport({ width, height });
    });
    observer.observe(element);
    return () => observer.disconnect();
  }, []);

  // Preserve label size on long diagrams. Fit is an explicit overview mode.
  const naturalWidth = diagram.width || viewport.width;
  const fitWidth = viewport.width && naturalWidth ? viewport.width / naturalWidth : 1;
  const fitHeight = expanded && diagram.height && viewport.height
    ? viewport.height / diagram.height : Infinity;
  const fit = Math.min(fitWidth, fitHeight);
  const initial = Math.min(expanded ? 2 : 1.5, Math.max(.9, fit));
  const scale = zoom === "fit" ? fit : zoom === "auto" ? initial : zoom;
  const minimum = Math.min(.25, fit);
  const maximum = Math.max(3, fit);
  const width = naturalWidth ? naturalWidth * scale : "100%";

  function resetView(mode: "auto" | "fit") {
    stage.current?.scrollTo({ top: 0, left: 0 });
    setZoom(mode);
  }

  return (
    <>
      <div className="mermaidHead">
        <span className="mermaidTitle"><GitBranch size={14}/> Diagram</span>
        <div className="mermaidTools">
          <button type="button" aria-label="Zoom out" title="Zoom out" disabled={scale <= minimum}
            onClick={() => setZoom(Math.max(minimum, scale / 1.25))}>
            <ZoomOut size={15}/>
          </button>
          <button type="button" aria-label="Reset zoom" title="Reset to readable size" onClick={() => resetView("auto")}>
            <RotateCcw size={14}/>
          </button>
          <button type="button" aria-label="Zoom in" title="Zoom in" disabled={scale >= maximum}
            onClick={() => setZoom(Math.min(maximum, scale * 1.25))}>
            <ZoomIn size={15}/>
          </button>
          <button type="button" title={expanded ? "Fit diagram" : "Fit to width"}
            aria-pressed={zoom === "fit"} onClick={() => resetView(zoom === "fit" ? "auto" : "fit")}>
            Fit
          </button>
          {children}
        </div>
      </div>
      <div className={expanded ? "diagramModalBody" : "mermaidStage"} ref={stage}
        role="region" aria-label="Diagram preview" tabIndex={0}>
        <div className="mermaidCanvas" style={{ width }} dangerouslySetInnerHTML={{ __html: diagram.svg }}/>
      </div>
    </>
  );
}

function currentMode(): "light" | "dark" {
  return typeof document !== "undefined" && document.documentElement.dataset.mode === "light" ? "light" : "dark";
}

export function MermaidDiagram({ code, streaming = false }: { code: string; streaming?: boolean }) {
  const uid = useId().replace(/[^a-zA-Z0-9_-]/g, "");
  const [mode, setMode] = useState<"light" | "dark">(currentMode);
  const [diagram, setDiagram] = useState<Diagram | null>(null);
  const [errorDetail, setErrorDetail] = useState("");
  const [failed, setFailed] = useState(false);
  const [showCode, setShowCode] = useState(false);
  const [copied, setCopied] = useState(false);
  const [expanded, setExpanded] = useState(false);
  const modalRef = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const observer = new MutationObserver(() => setMode(currentMode()));
    observer.observe(document.documentElement, { attributes: true, attributeFilter: ["data-mode"] });
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    if (streaming || !code.trim()) return;
    let active = true;
    const renderId = `aura-mermaid-${uid}-${Date.now()}`;
    setFailed(false);
    setErrorDetail("");
    import("mermaid")
      .then(async ({ createMermaid, default: mermaid }) => {
        const engine = typeof createMermaid === "function" ? createMermaid() : mermaid;
        engine.initialize({
          startOnLoad: false,
          securityLevel: "strict",
          theme: mode === "dark" ? "dark" : "default",
        });
        const raw = code.trim();
        let rendered;
        try {
          rendered = await engine.render(renderId, raw);
        } catch {
          const repaired = normalizeMermaid(raw);
          if (repaired === raw) throw new Error("Could not parse diagram syntax.");
          rendered = await engine.render(`${renderId}-fix`, repaired);
        }
        const clean = sanitizeSvg(rendered.svg);
        if (active) setDiagram(clean);
      })
      .catch((err: unknown) => {
        if (active) {
          setDiagram(null);
          setFailed(true);
          setErrorDetail(err instanceof Error ? err.message : "Syntax error");
        }
      });
    return () => { active = false; };
  }, [code, mode, streaming, uid]);

  useEffect(() => {
    if (expanded) modalRef.current?.showModal();
  }, [expanded]);

  async function copyCode() {
    try {
      await navigator.clipboard.writeText(code);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    } catch {
      setCopied(false);
    }
  }

  function downloadSvg() {
    if (!diagram) return;
    const blob = new Blob([diagram.svg], { type: "image/svg+xml;charset=utf-8" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = "aura-diagram.svg";
    link.click();
    URL.revokeObjectURL(url);
  }

  if (streaming) {
    return (
      <div className="mermaidCard motion-safe:animate-rise-fast" aria-busy="true">
        <div className="mermaidHead">
          <span className="mermaidTitle"><GitBranch size={14}/> Diagram</span>
          <button type="button" onClick={() => setShowCode(v => !v)}>
            <Code2 size={14}/>{showCode ? "Preview" : "Code"}
          </button>
        </div>
        {showCode ? (
          <pre tabIndex={0}><code>{code}</code></pre>
        ) : (
          <div className="mermaidSkeleton">
            <div className="mermaidNodes" aria-hidden="true">
              <span className="mermaidShimmer w-24 h-8 rounded-lg"/>
              <span className="mermaidConnector"/>
              <span className="mermaidShimmer w-28 h-8 rounded-lg"/>
              <span className="mermaidConnector"/>
              <span className="mermaidShimmer w-24 h-8 rounded-lg"/>
            </div>
          </div>
        )}
      </div>
    );
  }

  if (failed) {
    return (
      <div className="codeBlock motion-safe:animate-rise-fast">
        <div className="codeHead">
          <span title={errorDetail}>diagram</span>
          <button type="button" onClick={() => void copyCode()}>
            {copied ? <Check size={14} className="motion-safe:animate-pop"/> : <Copy size={14}/>}
            {copied ? "Copied" : "Copy"}
          </button>
        </div>
        <pre tabIndex={0}><code>{code}</code></pre>
      </div>
    );
  }

  const codeActions = (
    <>
      <button type="button" onClick={() => void copyCode()}>
        {copied ? <Check size={14} className="motion-safe:animate-pop"/> : <Copy size={14}/>}
        {copied ? "Copied" : "Copy"}
      </button>
      <button type="button" onClick={() => setShowCode(v => !v)}>
        <Code2 size={14}/>{showCode ? "Diagram" : "Code"}
      </button>
    </>
  );

  return (
    <>
      <div className="mermaidCard motion-safe:animate-rise">
        {diagram && !showCode ? (
          <DiagramView diagram={diagram} key={code}>
            <button type="button" aria-label="Expand diagram" title="Expand diagram" onClick={() => setExpanded(true)}>
              <Maximize2 size={14}/>
            </button>
            <button type="button" aria-label="Download SVG" title="Download SVG" onClick={downloadSvg}>
              <Download size={14}/>
            </button>
            {codeActions}
          </DiagramView>
        ) : (
          <>
            <div className="mermaidHead">
              <span className="mermaidTitle"><GitBranch size={14}/> Diagram</span>
              <div className="mermaidTools">{codeActions}</div>
            </div>
            {showCode ? <pre tabIndex={0}><code>{code}</code></pre> : (
              <div className="mermaidSkeleton">
                <div className="mermaidNodes" aria-hidden="true">
                  <span className="mermaidShimmer w-24 h-8 rounded-lg"/>
                  <span className="mermaidConnector"/>
                  <span className="mermaidShimmer w-28 h-8 rounded-lg"/>
                  <span className="mermaidConnector"/>
                  <span className="mermaidShimmer w-24 h-8 rounded-lg"/>
                </div>
              </div>
            )}
          </>
        )}
      </div>
      {expanded && diagram && (
        <dialog ref={modalRef} className="diagramModal" aria-label="Expanded diagram"
          onClose={() => setExpanded(false)}
          onClick={e => { if (e.target === modalRef.current) modalRef.current.close(); }}>
          <DiagramView diagram={diagram} expanded>
            <button type="button" onClick={downloadSvg}><Download size={14}/>SVG</button>
            <button type="button" aria-label="Close" onClick={() => modalRef.current?.close()}><X size={16}/></button>
          </DiagramView>
        </dialog>
      )}
    </>
  );
}
