import { backend } from "../../backend";

export async function GET(request: Request) {
  const path = new URL(request.url).pathname;
  const history = /^\/api\/v1\/chat\/history(\/[a-f0-9-]{36})?$/.test(path);
  const suggestions = /^\/api\/v1\/chat\/[a-f0-9-]{36}\/suggestions$/.test(path);
  if ((!history && !suggestions) || (request.method === "PUT" && (suggestions || path.endsWith("history"))))
    return new Response(null,{status:404});
  try {
    const result = await fetch(new URL(path,backend), {
      method: request.method, cache:"no-store", signal:request.signal,
      headers:{"Content-Type":"application/json"},
      body: request.method==="PUT" ? await request.text() : undefined,
    });
    return new Response(result.ok ? result.body : null, {status:result.status,
      headers:{"Content-Type":"application/json","Cache-Control":"no-store"}});
  } catch { return new Response(null,{status:503}); }
}

export const PUT = GET;

export async function POST(request: Request) {
  const path = new URL(request.url).pathname;
  if (!/^\/api\/v1\/chat\/(stream|[a-f0-9-]{36}\/stop)$/.test(path)) return new Response(null,{status:404});
  try {
    const response = await fetch(new URL(path, backend), {
      method: "POST", body: await request.text(),
      headers: { "Content-Type": "application/json" },
      signal: request.signal, cache: "no-store",
    });
    if (response.status === 204 || !response.ok) return new Response(null, {status:response.status});
    return new Response(response.body, {headers: {
      "Content-Type":"text/event-stream", "Cache-Control":"no-store, no-transform",
    }});
  } catch {
    return new Response(null,{status:503});
  }
}
