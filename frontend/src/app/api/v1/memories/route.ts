import { forwardMemory } from "./proxy";

export function GET(request: Request) {
  return forwardMemory(request, "/search");
}

export function POST(request: Request) {
  return forwardMemory(request, "");
}
