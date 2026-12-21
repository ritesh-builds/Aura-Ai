import { backend } from "../backend";

export async function forwardMemory(request: Request, suffix: string) {
  const url = new URL("/api/v1/memories" + suffix, backend);
  url.search = new URL(request.url).search;
  try {
    const response = await fetch(url, {
      method: request.method,
      headers: { "Content-Type": "application/json" },
      body: ["PUT", "POST"].includes(request.method) ? await request.text() : undefined,
      signal: request.signal,
      cache: "no-store",
    });
    return new Response(response.ok ? response.body : null, {
      status: response.status,
      headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
    });
  } catch {
    return new Response(null, { status: 503 });
  }
}
