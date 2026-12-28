"use client";

import { useEffect, useId, useRef, useState } from "react";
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

function sanitizeSvg(raw: string): string {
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
  return root.outerHTML;
}

function currentMode(): "light" | "dark" {
  return typeof document !== "undefined" && document.documentElement.dataset.mode === "light" ? "light" : "dark";
}

export function MermaidDiagram({ code, streaming = false }: { code: string; streaming?: boolean }) {
  const uid = useId().replace(/[^a-zA-Z0-9_-]/g, "");
  const [mode, setMode] = useState<"light" | "dark">(currentMode);
  const [svg, setSvg] = useState("");
  const [errorDetail, setErrorDetail] = useState("");
  const [failed, setFailed] = useState(false);
  const [showCode, setShowCode] = useState(false);
  const [zoom, setZoom] = useState(1);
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
        if (active) setSvg(clean);
      })
      .catch((err: unknown) => {
        if (active) {
          setSvg("");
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
    if (!svg) return;
    const blob = new Blob([svg], { type: "image/svg+xml;charset=utf-8" });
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

  return (
    <>
      <div className="mermaidCard motion-safe:animate-rise">
        <div className="mermaidHead">
          <span className="mermaidTitle"><GitBranch size={14}/> Diagram</span>
          <div className="mermaidTools">
            {!showCode && svg && (
              <>
                <button type="button" aria-label="Zoom out" title="Zoom out"
                  onClick={() => setZoom(z => Math.max(0.5, Number((z - 0.15).toFixed(2))))}>
                  <ZoomOut size={14}/>
                </button>
                <button type="button" aria-label="Reset zoom" title="Reset zoom"
                  onClick={() => setZoom(1)}>
                  <RotateCcw size={13}/>
                </button>
                <button type="button" aria-label="Zoom in" title="Zoom in"
                  onClick={() => setZoom(z => Math.min(2, Number((z + 0.15).toFixed(2))))}>
                  <ZoomIn size={14}/>
                </button>
                <button type="button" aria-label="Expand diagram" title="Expand diagram"
                  onClick={() => setExpanded(true)}>
                  <Maximize2 size={14}/>
                </button>
                <button type="button" aria-label="Download SVG" title="Download SVG"
                  onClick={downloadSvg}>
                  <Download size={14}/>
                </button>
              </>
            )}
            <button type="button" onClick={() => void copyCode()}>
              {copied ? <Check size={14} className="motion-safe:animate-pop"/> : <Copy size={14}/>}
              {copied ? "Copied" : "Copy"}
            </button>
            <button type="button" onClick={() => setShowCode(v => !v)}>
              <Code2 size={14}/>{showCode ? "Diagram" : "Code"}
            </button>
          </div>
        </div>
        {showCode ? (
          <pre tabIndex={0}><code>{code}</code></pre>
        ) : !svg ? (
          <div className="mermaidSkeleton">
            <div className="mermaidNodes" aria-hidden="true">
              <span className="mermaidShimmer w-24 h-8 rounded-lg"/>
              <span className="mermaidConnector"/>
              <span className="mermaidShimmer w-28 h-8 rounded-lg"/>
              <span className="mermaidConnector"/>
              <span className="mermaidShimmer w-24 h-8 rounded-lg"/>
            </div>
          </div>
        ) : (
          <div className="mermaidStage">
            <div className="mermaidCanvas motion-safe:transition-transform motion-safe:duration-200 motion-safe:ease-out"
              style={{ transform: `scale(${zoom})`, transformOrigin: "top center" }}
              dangerouslySetInnerHTML={{ __html: svg }}/>
          </div>
        )}
      </div>
      {expanded && svg && (
        <dialog ref={modalRef} className="diagramModal" aria-label="Expanded diagram"
          onClose={() => setExpanded(false)}
          onClick={e => { if (e.target === modalRef.current) modalRef.current.close(); }}>
          <div className="mermaidHead">
            <span className="mermaidTitle"><GitBranch size={15}/> Diagram</span>
            <div className="mermaidTools">
              <button type="button" onClick={downloadSvg}><Download size={14}/>SVG</button>
              <button type="button" aria-label="Close" onClick={() => modalRef.current?.close()}><X size={16}/></button>
            </div>
          </div>
          <div className="diagramModalBody">
            <div className="mermaidCanvas" dangerouslySetInnerHTML={{ __html: svg }}/>
          </div>
        </dialog>
      )}
    </>
  );
}
