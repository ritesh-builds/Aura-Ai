export type Model = {
  name: string;
  aliases: string[];
  sizeBytes: number | null;
  parameterSize: string | null;
  quantization: string | null;
  contextLength: number | null;
  capabilities: string[];
};

export type Catalog = {
  models: Model[];
  defaultModel: string | null;
  unavailableCount: number;
};

export function displayName(model: Model) {
  const [family, tag] = model.name.split(":");
  const name = family.replace(/^(qwen|gemma|llama|phi|mistral)(?=\d)/i, "$1 ")
    .replaceAll("-", " ").replace(/\b[a-z]/g, c => c.toUpperCase());
  const match = tag?.match(/^(\d+(?:\.\d+)?b)(?:-|$)/i);
  return { name, variant: match?.[1].toUpperCase() ?? model.parameterSize };
}

export const storageSize = (m: Model) => m.sizeBytes
  ? m.sizeBytes >= 1e9 ? (m.sizeBytes / 1e9).toFixed(2) + " GB" : Math.round(m.sizeBytes / 1e6) + " MB"
  : "Unknown";

export const contextSize = (m: Model) => m.contextLength
  ? Intl.NumberFormat("en", { notation: "compact", maximumFractionDigits: 0 }).format(m.contextLength)
  : "Unknown";

export function matches(m: Model, query: string) {
  return [displayName(m).name, m.name, ...m.aliases, ...m.capabilities]
    .join(" ").toLowerCase().includes(query.trim().toLowerCase());
}

export function resolveModel(catalog: Catalog, name: string | null) {
  return catalog.models.find(m => m.name === name || (!!name && m.aliases.includes(name)))
    ?? catalog.models.find(m => m.name === catalog.defaultModel)
    ?? catalog.models[0];
}
