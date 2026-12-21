import { forwardMemory } from "../proxy";

export function PUT(request: Request) {
  const match = new URL(request.url).pathname.match(/^\/api\/v1\/memories(\/\d+)$/);
  return match ? forwardMemory(request, match[1]) : new Response(null, { status: 404 });
}

export function PATCH(request: Request) {
  const match = new URL(request.url).pathname.match(/^\/api\/v1\/memories(\/\d+\/(?:archive|restore))$/);
  return match ? forwardMemory(request, match[1]) : new Response(null, { status: 404 });
}
