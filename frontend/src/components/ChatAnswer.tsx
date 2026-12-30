import { Fragment, memo, useState, type ReactNode } from "react";
import { Check, Copy, ListChecks } from "lucide-react";
import { MermaidDiagram } from "./MermaidDiagram";
import { ChecklistCard, type ChecklistItem } from "./ChecklistCard";

function CodeBlock({ language, code }: { language: string; code: string }) {
  const [copied, setCopied] = useState(false);
  async function copy() {
    try {
      await navigator.clipboard.writeText(code);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    } catch {
      setCopied(false);
    }
  }
  return (
    <div className="codeBlock">
      <div className="codeHead">
        <span>{language || "code"}</span>
        <button type="button" className="motion-safe:transition-colors motion-safe:duration-150 motion-safe:active:scale-95" onClick={() => void copy()}>
          {copied ? <Check size={13} className="motion-safe:animate-pop"/> : <Copy size={13}/>}
          {copied ? "Copied" : "Copy"}
        </button>
      </div>
      <pre tabIndex={0}><code>{code}</code></pre>
    </div>
  );
}

// Keep word keys stable across token updates, even as the animated window moves.
function revealWords(value: string, skip: number) {
  const start = skip > 0 ? value.indexOf(" ", skip) + 1 : 0;
  if (skip > 0 && !start) return value;
  const tail = value.slice(start);
  return <>{value.slice(0, start)}{Array.from(tail.matchAll(/\s+|\S+/gu), match =>
    match[0].trim() ? <span className="answerWord" key={start + match.index}>{match[0]}</span> : match[0]
  )}</>;
}

// Render a safe Markdown subset. React escapes all text and links allow http/https only.
function inline(text: string, reveal: boolean): ReactNode {
  const pattern = /(`[^`\n]+`|\*\*[^*\n]+\*\*|\*[^*\n]+\*|~~[^~\n]+~~|\[[^\]\n]+\]\(https?:\/\/[^)\s]+\))/g;
  const revealFrom = reveal ? Math.max(0, text.length - 180) : text.length;
  let offset = 0;
  return text.split(pattern).map((part, i) => {
    const start = offset;
    offset += part.length;
    if (i % 2 === 0) {
      if (offset <= revealFrom) return part;
      return <Fragment key={i}>{revealWords(part, revealFrom - start)}</Fragment>;
    }
    if (part.startsWith("`")) return <code key={i}>{part.slice(1, -1)}</code>;
    if (part.startsWith("**")) return <strong key={i}>{part.slice(2, -2)}</strong>;
    if (part.startsWith("~~")) return <del key={i}>{part.slice(2, -2)}</del>;
    if (part.startsWith("[")) {
      const split = part.indexOf("](");
      if (split > 1) {
        const label = part.slice(1, split);
        const href = part.slice(split + 2, -1);
        return <a key={i} href={href} target="_blank" rel="noopener noreferrer">{label}</a>;
      }
    }
    return <em key={i}>{part.slice(1, -1)}</em>;
  });
}

const bullet = /^\s*([-+*•]|\d+\.)\s+(.+)/;
const taskLine = /^\s*(?:(?:[-+*•]|\d+\.)\s+)?\[([ xX])\]\s+(.+)/;
const heading = /^#{1,6}\s+(.+)/;
const quote = /^>\s?(.*)/;
const rule = /^\s*(?:---|\*\*\*|___)\s*$/;
const tableSeparator = /^\s*\|?(?:\s*:?-{2,}:?\s*\|)+\s*:?-{2,}:?\s*\|?\s*$/;

function parseCells(line: string) {
  return line.trim().replace(/^\|/, "").replace(/\|$/, "").split("|").map(cell => cell.trim());
}

function splitTag(raw: string): { text: string; tag?: string } {
  const sep = raw.lastIndexOf("|");
  if (sep > 0) {
    const text = raw.slice(0, sep).trim();
    const tag = raw.slice(sep + 1).trim();
    if (text && tag) return { text, tag };
  }
  const dash = /^(.+?)\s+[—–-]\s+((?:Notes?|Lec(?:ture)?\s*[\d,\s+–—-]+|Ch(?:apter)?\s*\d+.*))$/i.exec(raw);
  if (dash) return { text: dash[1].replace(/\*\*/g, "").trim(), tag: dash[2].trim() };
  return { text: raw.trim() };
}

function ConvertibleList({ ordered, start, rawItems, revealFrom }: {
  ordered: boolean; start: number; rawItems: string[]; revealFrom: number;
}) {
  const [asChecklist, setAsChecklist] = useState(false);
  if (asChecklist) {
    return (
      <ChecklistCard
        title="Checklist"
        items={rawItems.map(item => splitTag(item.replace(/\*\*/g, "")))}
      />
    );
  }
  const listEl = ordered
    ? <ol start={start}>{rawItems.map((item, idx) => <li key={idx}>{inline(item, idx >= revealFrom)}</li>)}</ol>
    : <ul>{rawItems.map((item, idx) => <li key={idx}>{inline(item, idx >= revealFrom)}</li>)}</ul>;
  if (rawItems.length < 3) return listEl;
  return (
    <div className="listWrap group">
      <button type="button"
        className="listConvertBtn select-none opacity-0 group-hover:opacity-100 focus-visible:opacity-100 motion-safe:transition-all motion-safe:duration-150 motion-safe:active:scale-95"
        onClick={() => setAsChecklist(true)}>
        <ListChecks size={13}/>Checklist
      </button>
      {listEl}
    </div>
  );
}

function parseChecklistBlock(code: string) {
  let title = "Checklist";
  const items: ChecklistItem[] = [];
  for (const rawLine of code.split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line) continue;
    const h = heading.exec(line);
    if (h && !items.length) {
      title = h[1].trim();
      continue;
    }
    const task = taskLine.exec(line);
    if (task) {
      items.push({ ...splitTag(task[2]), checked: task[1].toLowerCase() === "x" });
      continue;
    }
    const b = bullet.exec(line);
    items.push(splitTag(b ? b[2] : line));
  }
  return { title, items };
}

export const ChatAnswer = memo(function ChatAnswer({
  text, entering, streaming,
}: { text: string; entering?: boolean; streaming?: boolean }) {
  const lines = text.split(/\r?\n/);
  // Only recent prose needs animation. Older lines and code keep their normal DOM.
  const revealFrom = entering && streaming ? Math.max(0, lines.length - 3) : lines.length;
  const blocks: ReactNode[] = [];
  let i = 0;
  while (i < lines.length) {
    const key = i;
    const line = lines[i++];
    if (!line.trim()) continue;
    if (line.trimStart().startsWith("```")) {
      const lang = line.trimStart().slice(3).trim().split(/\s+/)[0]?.toLowerCase() ?? "";
      const start = i;
      while (i < lines.length && !lines[i].trimStart().startsWith("```")) i++;
      const closed = i < lines.length;
      const code = lines.slice(start, i).join("\n");
      if (closed) i++;
      if (lang === "mermaid") {
        blocks.push(<MermaidDiagram key={key} code={code} streaming={!closed && !!streaming}/>);
      } else if (lang === "checklist" || lang === "tasks" || lang === "todo") {
        const parsed = parseChecklistBlock(code);
        if (parsed.items.length) {
          blocks.push(<ChecklistCard key={key} title={parsed.title} items={parsed.items}/>);
        }
      } else {
        blocks.push(<CodeBlock key={key} language={lang} code={code}/>);
      }
      continue;
    }
    if (rule.test(line)) {
      blocks.push(<hr key={key}/>);
      continue;
    }
    const title = heading.exec(line);
    if (title) {
      blocks.push(<h3 key={key}>{inline(title[1], key >= revealFrom)}</h3>);
      continue;
    }
    if (line.includes("|") && i < lines.length && tableSeparator.test(lines[i])) {
      const headers = parseCells(line);
      i++;
      const rows: string[][] = [];
      while (i < lines.length && lines[i].includes("|") && lines[i].trim()) {
        rows.push(parseCells(lines[i++]));
      }
      blocks.push(
        <div key={key} className="tableWrap">
          <table>
            <thead><tr>{headers.map((h, idx) => <th key={idx}>{inline(h, key >= revealFrom)}</th>)}</tr></thead>
            <tbody>{rows.map((r, rIdx) => <tr key={rIdx}>{headers.map((_, cIdx) =>
              <td key={cIdx}>{inline(r[cIdx] ?? "", key + 2 + rIdx >= revealFrom)}</td>)}</tr>)}</tbody>
          </table>
        </div>
      );
      continue;
    }
    const quoted = quote.exec(line);
    if (quoted) {
      const qLines = [quoted[1]];
      while (i < lines.length) {
        const next = quote.exec(lines[i]);
        if (!next) break;
        qLines.push(next[1]);
        i++;
      }
      blocks.push(<blockquote key={key}>{qLines.map((v, idx) =>
        <Fragment key={idx}>{idx > 0 && <br/>}{inline(v, key + idx >= revealFrom)}</Fragment>)}</blockquote>);
      continue;
    }
    const firstTask = taskLine.exec(line);
    if (firstTask) {
      const items: ChecklistItem[] = [{ ...splitTag(firstTask[2]), checked: firstTask[1].toLowerCase() === "x" }];
      while (i < lines.length) {
        const next = taskLine.exec(lines[i]);
        if (!next) break;
        items.push({ ...splitTag(next[2]), checked: next[1].toLowerCase() === "x" });
        i++;
      }
      blocks.push(<ChecklistCard key={key} title="Checklist" items={items}/>);
      continue;
    }
    const first = bullet.exec(line);
    if (first) {
      const ordered = first[1].endsWith(".");
      const rawItems = [first[2]];
      while (i < lines.length) {
        const next = bullet.exec(lines[i]);
        if (!next || next[1].endsWith(".") !== ordered) break;
        rawItems.push(next[2]);
        i++;
      }
      blocks.push(<ConvertibleList key={key} ordered={ordered} start={parseInt(first[1], 10)} rawItems={rawItems} revealFrom={revealFrom - key}/>);
      continue;
    }
    const paragraph = [line];
    while (i < lines.length && lines[i].trim() && !bullet.test(lines[i]) && !taskLine.test(lines[i]) && !heading.test(lines[i])
      && !quote.test(lines[i]) && !rule.test(lines[i]) && !lines[i].trimStart().startsWith("```")
      && !(lines[i].includes("|") && i + 1 < lines.length && tableSeparator.test(lines[i + 1]))) {
      paragraph.push(lines[i++]);
    }
    blocks.push(<p key={key}>{paragraph.map((value, index) =>
      <Fragment key={index}>{index > 0 && <br/>}{inline(value, key + index >= revealFrom)}</Fragment>)}</p>);
  }
  return <div className="answerText" data-entering={entering || undefined} data-streaming={streaming || undefined}>
    {blocks}
  </div>;
});
