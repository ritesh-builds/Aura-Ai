import { backend } from "../backend";

export async function GET() {
  try {
    const response = await fetch(new URL("/api/v1/models", backend), {
      cache: "no-store",
      signal: AbortSignal.timeout(15000),
    });
    const data = await response.json().catch(() => null);
    if (!data || (response.ok && !Array.isArray(data.models))) {
      return Response.json({
        errorCode: "INVALID_CATALOG_RESPONSE",
        message: "Unexpected model response. Check the AURA AI backend URL.",
      }, { status: response.ok ? 502 : response.status, headers: { "Cache-Control": "no-store" } });
    }
    return Response.json(data, {
      status: response.status,
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    const timeout = error instanceof Error && error.name === "TimeoutError";
    return Response.json({
      errorCode: timeout ? "CATALOG_TIMEOUT" : "BACKEND_UNAVAILABLE",
      message: timeout ? "Model discovery timed out. Please retry." : "Start the AURA AI backend and try again.",
    }, { status: timeout ? 504 : 503 });
  }
}
