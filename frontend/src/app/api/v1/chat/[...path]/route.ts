import { backend } from "../../backend";

export async function GET(request: Request) {
  const incoming = new URL(request.url);
  const path = incoming.pathname;
  const history = /^\/api\/v1\/chat\/history(\/[a-f0-9-]{36})?$/.test(path);
  const suggestions = /^\/api\/v1\/chat\/[a-f0-9-]{36}\/suggestions$/.test(path);
  const write = request.method === "PUT" || request.method === "PATCH";
  if ((!history && !suggestions) || (write && (suggestions || path.endsWith("history"))))
    return new Response(null,{status:404});
  try {
    const target = new URL(path, backend);
    if (path === "/api/v1/chat/history" && incoming.searchParams.get("includeTrashed") === "true") {
      target.searchParams.set("includeTrashed", "true");
    }
    const result = await fetch(target, {
      method: request.method, cache:"no-store", signal:request.signal,
      headers:{"Content-Type":"application/json"},
      body: write ? await request.text() : undefined,
    });
    return new Response(result.ok ? result.body : null, {status:result.status,
      headers:{"Content-Type":"application/json","Cache-Control":"no-store"}});
  } catch { return new Response(null,{status:503}); }
}

export const PUT = GET;
export const PATCH = GET;

export async function POST(request: Request) {
  const path = new URL(request.url).pathname;
  if (!/^\/api\/v1\/chat\/(stream|[a-f0-9-]{36}\/(?:stop|approval))$/.test(path)) return new Response(null,{status:404});
  if (path.endsWith("/approval")) {
    const site = request.headers.get("sec-fetch-site");
    if (site && site !== "same-origin") return new Response(null, {status:403});
    if (request.headers.get("content-type")?.split(";")[0].trim() !== "application/json")
      return new Response(null, {status:415});
  }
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
