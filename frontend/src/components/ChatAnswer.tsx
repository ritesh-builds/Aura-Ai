import { Fragment, memo, type ReactNode } from "react";

// Render a small, text-only Markdown subset. React escapes all model content.
function inline(text: string): ReactNode {
  const pattern = /(`[^`\n]+`|\*\*[^*\n]+\*\*|\*[^*\n]+\*|~~[^~\n]+~~)/g;
  return text.split(pattern).map((part, i) => {
    if (i % 2 === 0) return part;
    if (part.startsWith("`")) return <code key={i}>{part.slice(1, -1)}</code>;
    if (part.startsWith("**")) return <strong key={i}>{part.slice(2, -2)}</strong>;
    if (part.startsWith("~~")) return <del key={i}>{part.slice(2, -2)}</del>;
    return <em key={i}>{part.slice(1, -1)}</em>;
  });
}

const bullet = /^\s*([-+*]|\d+\.)\s+(.+)/;
const heading = /^#{1,6}\s+(.+)/;

export const ChatAnswer = memo(function ChatAnswer({ text }: { text: string }) {
  const lines = text.split(/\r?\n/);
  const blocks: ReactNode[] = [];
  let i = 0;
  while (i < lines.length) {
    const key = i;
    const line = lines[i++];
    if (!line.trim()) continue;
    if (line.trimStart().startsWith("```")) {
      const start = i;
      while (i < lines.length && !lines[i].trimStart().startsWith("```")) i++;
      blocks.push(<pre key={key} tabIndex={0}><code>{lines.slice(start, i).join("\n")}</code></pre>);
      i++;
      continue;
    }
    const title = heading.exec(line);
    if (title) {
      blocks.push(<h3 key={key}>{inline(title[1])}</h3>);
      continue;
    }
    const first = bullet.exec(line);
    if (first) {
      const ordered = first[1].endsWith(".");
      const items = [<li key={key}>{inline(first[2])}</li>];
      while (i < lines.length) {
        const next = bullet.exec(lines[i]);
        if (!next || next[1].endsWith(".") !== ordered) break;
        items.push(<li key={i}>{inline(next[2])}</li>);
        i++;
      }
      blocks.push(ordered ? <ol key={key} start={parseInt(first[1], 10)}>{items}</ol> : <ul key={key}>{items}</ul>);
      continue;
    }
    const paragraph = [line];
    while (i < lines.length && lines[i].trim() && !bullet.test(lines[i]) && !heading.test(lines[i])
      && !lines[i].trimStart().startsWith("```")) paragraph.push(lines[i++]);
    blocks.push(<p key={key}>{paragraph.map((value, index) =>
      <Fragment key={index}>{index > 0 && <br/>}{inline(value)}</Fragment>)}</p>);
  }
  return <div className="answerText">{blocks}</div>;
});
