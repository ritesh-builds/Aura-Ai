export type ChatSummary = {
  id: string; title: string; revision: number; updatedAt: number;
  pinnedAt?: number | null; trashedAt?: number | null; purgedAt?: number | null;
};
export type HistoryAction = "PIN" | "UNPIN" | "RENAME" | "TRASH" | "RESTORE" | "PURGE";

export const historyUrl = "/api/v1/chat/history";
export function partitionChats(items: ChatSummary[], query: string) {
  const pinned: ChatSummary[] = [], active: ChatSummary[] = [], trash: ChatSummary[] = [];
  const search = query.trim().toLowerCase();
  for (const item of items) {
    if (item.purgedAt != null || !item.title.toLowerCase().includes(search)) continue;
    if (item.trashedAt != null) trash.push(item);
    else if (item.pinnedAt != null) pinned.push(item);
    else active.push(item);
  }
  pinned.sort((a, b) => b.pinnedAt! - a.pinnedAt!);
  trash.sort((a, b) => b.trashedAt! - a.trashedAt!);
  active.sort((a, b) => b.updatedAt - a.updatedAt);
  return { pinned, active, trash };
}

export async function changeChat(item: ChatSummary, action: HistoryAction, title?: string): Promise<ChatSummary> {
  const name = action === "RENAME" ? title?.trim() : undefined;
  if (action === "RENAME" && (!name || name.length > 80)) throw Error("Use 1 to 80 characters.");
  if (item.id.startsWith("pending:")) throw Error("Wait for this chat to sync.");
  const response = await fetch(historyUrl + "/" + item.id, {
    method: "PATCH", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ action, revision: item.revision, title: name }),
    signal: AbortSignal.timeout(10000),
  });
  if (response.status === 409) throw Error("This chat changed. Reopen it before trying again.");
  if (response.status === 404) throw Error("Chat unavailable. Check the backend and reload history.");
  if (response.status === 400) throw Error("Invalid change. Use a single line for chat titles.");
  if (!response.ok) throw Error("Could not confirm the change. Reload history.");
  const updated: ChatSummary = await response.json();
  const applied = {
    PIN: updated.pinnedAt != null,
    UNPIN: updated.pinnedAt == null,
    RENAME: updated.title === name,
    TRASH: updated.trashedAt != null,
    RESTORE: updated.trashedAt == null,
    PURGE: updated.purgedAt != null,
  }[action];
  if (!applied || updated.id !== item.id || ![item.revision, item.revision + 1].includes(updated.revision)) {
    throw Error("Unexpected confirmation. Reload history.");
  }
  return updated;
}

export const languages = {
  DEFAULT: "Follow default", AUTO: "Auto-detect", HINGLISH: "Hinglish", HINDI: "Hindi", ENGLISH: "English",
} as const;
export type ResponseLanguage = keyof typeof languages;

export function languageOrDefault(value: unknown): ResponseLanguage {
  return typeof value === "string" && Object.hasOwn(languages, value) ? value as ResponseLanguage : "DEFAULT";
}

export type StoredTurn = { question: string; answer: string; model: string };

// Only completed normal turns awaiting confirmation belong in this store.
// localId distinguishes two tabs continuing the same conversation offline.
export type PendingTurn = {
  token: string;
  localId: string;
  chatId: string;
  title: string;
  updatedAt: number;
  turn: StoredTurn;
  conversationLanguage?: ResponseLanguage;
  revision: number;
  replace: boolean;
  volatile?: boolean;
  conflict?: boolean;
};

const storeName = "pendingTurns";

function transaction<T>(mode: IDBTransactionMode, action: (store: IDBObjectStore) => IDBRequest<T>) {
  return new Promise<T>((resolve, reject) => {
    const open = indexedDB.open("aura.history", 1);
    open.onupgradeneeded = () => open.result.createObjectStore(storeName, { keyPath: "token" });
    open.onerror = () => reject(open.error);
    open.onsuccess = () => {
      const db = open.result;
      try {
        const tx = db.transaction(storeName, mode);
        const operation = action(tx.objectStore(storeName));
        tx.oncomplete = () => resolve(operation.result);
        tx.onabort = () => reject(tx.error);
      } catch (error) {
        reject(error);
      } finally {
        db.close();
      }
    };
  });
}

export async function stageTurn(write: PendingTurn): Promise<PendingTurn> {
  try {
    await transaction("readwrite", store => store.add(write));
    return write;
  } catch {
    // Still attempt MySQL if site storage is blocked or full.
    return { ...write, volatile: true };
  }
}

export async function restoreTurns(): Promise<PendingTurn[]> {
  const rows = await transaction<PendingTurn[]>("readonly", store => store.getAll());
  return rows.sort((a, b) => a.revision - b.revision || a.updatedAt - b.updatedAt);
}

export async function discardPendingTurns(tokens: string[]): Promise<void> {
  if (!tokens.length) return;
  try {
    await new Promise<void>((resolve, reject) => {
      const open = indexedDB.open("aura.history", 1);
      open.onupgradeneeded = () => open.result.createObjectStore(storeName, { keyPath: "token" });
      open.onerror = () => reject(open.error);
      open.onsuccess = () => {
        const db = open.result;
        try {
          const tx = db.transaction(storeName, "readwrite");
          const store = tx.objectStore(storeName);
          for (const token of tokens) store.delete(token);
          tx.oncomplete = () => resolve();
          tx.onabort = () => reject(tx.error);
        } catch (error) {
          reject(error);
        } finally {
          db.close();
        }
      };
    });
  } catch {
    // Allow clearing volatile or blocked-storage pending turns.
  }
}

export function groupPending(rows: PendingTurn[]) {
  const groups = new Map<string, PendingTurn[]>();
  for (const row of rows) {
    const group = groups.get(row.localId);
    if (group) group.push(row);
    else groups.set(row.localId, [row]);
  }
  return groups;
}

export function pendingSummaries(groups: Map<string, PendingTurn[]>): ChatSummary[] {
  return Array.from(groups.values(), rows => {
    const last = rows[rows.length - 1];
    return { id: last.localId, title: last.title, updatedAt: last.updatedAt, revision: last.revision + 1 };
  }).sort((a, b) => b.updatedAt - a.updatedAt);
}

export function mergeTurns(prefix: StoredTurn[], changes: PendingTurn[]) {
  const result = [...prefix];
  for (const change of changes) {
    if (change.replace && result.length) result.pop();
    result.push(change.turn);
  }
  return result;
}

export async function syncHistory(rows: PendingTurn[], signal?: AbortSignal) {
  const pending: PendingTurn[] = [];
  const confirmed = new Map<string, ChatSummary>();
  let offline = false;
  for (const [localId, changes] of groupPending(rows)) {
    for (let index = 0; index < changes.length; index++) {
      const change = changes[index];
      if (offline || change.conflict) {
        pending.push(...changes.slice(index));
        break;
      }
      const { turn, revision, replace, chatId } = change;
      try {
        const timeout = AbortSignal.timeout(10000);
        const response = await fetch(historyUrl + "/" + chatId, {
          method: "PUT", headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ turn, revision, replace, conversationLanguage: change.conversationLanguage }),
          signal: signal ? AbortSignal.any([signal, timeout]) : timeout,
        });
        if (response.status === 409 || response.status === 400) {
          pending.push({ ...change, conflict: true }, ...changes.slice(index + 1));
          break;
        }
        if (!response.ok) throw Error("History unavailable");
        const saved: ChatSummary = await response.json();
        if (saved.id !== chatId || saved.revision !== revision + 1) throw Error("Invalid confirmation");
        if (!change.volatile) {
          await transaction("readwrite", store => store.delete(change.token));
        }
        if (index === changes.length - 1) confirmed.set(localId, saved);
      } catch {
        signal?.throwIfAborted();
        offline = true;
        pending.push(...changes.slice(index));
        break;
      }
    }
  }
  return { pending, confirmed, offline };
}
