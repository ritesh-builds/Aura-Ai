const backend = process.env.AURA_BACKEND_URL ?? "http://127.0.0.1:8080";

export async function GET() {
  try {
    const response = await fetch(new URL("/api/v1/models", backend), {
      cache: "no-store",
      signal: AbortSignal.timeout(15000),
    });
    return Response.json(await response.json(), {
      status: response.status,
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    const timeout = error instanceof Error && error.name === "TimeoutError";
    return Response.json({
      errorCode: timeout ? "CATALOG_TIMEOUT" : "BACKEND_UNAVAILABLE",
      message: timeout ? "Model discovery timed out. Please retry." : "Start the AURA backend and try again.",
    }, { status: timeout ? 504 : 503 });
  }
}
