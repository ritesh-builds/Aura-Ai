import { test } from "node:test";
import assert from "node:assert/strict";
import { partitionChats, changeChat, groupPending, languageOrDefault, mergeTurns, pendingSummaries, syncHistory } from "../src/components/chatHistoryStore.ts";

// Volatile rows exercise the network path without opening the developer's IndexedDB.
function row(revision, branch = "a") {
  return {
    token: branch + revision, localId: "pending:" + branch, chatId: branch,
    turn: { question: "Q" + revision, answer: "A" + revision, model: "local" },
    title: "Chat " + branch, revision, updatedAt: 100 + revision, volatile: true, replace: false,
  };
}

function confirmation(change) {
  return Response.json({ id: change.chatId, revision: change.revision + 1, updatedAt: change.updatedAt, title: change.title });
}

test("an interrupted sync resumes at the first unconfirmed turn, in order", async t => {
  const first = row(-1);
  const second = row(0);
  const third = row(1);
  const sent = [];
  t.mock.method(globalThis, "fetch", async (url, init) => {
    assert.equal(url, "/api/v1/chat/history/a");
    const body = JSON.parse(init.body);
    sent.push(body.revision);
    if (sent.length === 2) throw Error("server unavailable");
    return confirmation(row(body.revision));
  });
  const stopped = await syncHistory([first, second, third]);
  assert.equal(stopped.offline, true);
  assert.deepEqual(stopped.pending, [second, third]);
  assert.equal(stopped.confirmed.size, 0);
  const resumed = await syncHistory(stopped.pending);
  assert.deepEqual(sent, [-1, 0, 0, 1]);
  assert.equal(resumed.confirmed.get(first.localId).revision, 2);
  assert.deepEqual(resumed.pending, []);
});

test("a conflict blocks that branch without overwriting another chat", async t => {
  const stale = row(3);
  const later = row(4);
  const other = row(-1, "b");
  const requests = t.mock.method(globalThis, "fetch", async url =>
    url.endsWith("/a") ? new Response(null, { status: 409 }) : confirmation(other));
  const result = await syncHistory([stale, later, other]);
  assert.equal(requests.mock.callCount(), 2);
  assert.equal(result.pending[0].conflict, true);
  assert.equal(result.pending[1], later);
  assert.equal(result.confirmed.get(other.localId).id, other.chatId);
  await syncHistory(result.pending);
  assert.equal(requests.mock.callCount(), 2);
});

test("a wrong confirmation leaves the original write queued", async t => {
  const pending = row(-1);
  t.mock.method(globalThis, "fetch", async () => confirmation(row(-1, "other")));
  const result = await syncHistory([pending]);
  assert.deepEqual(result.pending, [pending]);
  assert.equal(result.confirmed.size, 0);
});

test("multiple offline turns share one sidebar entry and keep the next revision", () => {
  const entries = [row(-1), row(0)];
  const summaries = pendingSummaries(groupPending(entries));
  assert.equal(summaries.length, 1);
  assert.equal(summaries[0].revision, 1);
  assert.deepEqual(mergeTurns([], entries), entries.map(item => item.turn));
});

test("queued turns keep their own language and older writes omit the field", async t => {
  const sent = [];
  t.mock.method(globalThis, "fetch", async (url, init) => {
    const body = JSON.parse(init.body);
    sent.push(body);
    return confirmation(row(body.revision));
  });
  const result = await syncHistory([row(-1), { ...row(0), conversationLanguage: "HINGLISH" },
    { ...row(1), conversationLanguage: "ENGLISH" }]);
  assert.equal(result.pending.length, 0);
  assert.equal("conversationLanguage" in sent[0], false);
  assert.deepEqual(sent.slice(1).map(body => body.conversationLanguage), ["HINGLISH", "ENGLISH"]);
  assert.equal(languageOrDefault("HINGLISH"), "HINGLISH");
  for (const value of [undefined, null, "toString", "unknown", 2]) {
    assert.equal(languageOrDefault(value), "DEFAULT");
  }
});

for (const status of [404, 503]) {
  test("history HTTP " + status + " keeps pending turns for recovery", async t => {
    const first = { ...row(-1), conversationLanguage: "HINGLISH" };
    const second = { ...row(0), conversationLanguage: "ENGLISH" };
    const sent = [];
    t.mock.method(globalThis, "fetch", async (url, init) => {
      const payload = JSON.parse(init.body);
      sent.push(payload);
      if (sent.length === 1) return new Response(null, { status });
      return confirmation(row(payload.revision));
    });
    const failed = await syncHistory([first, second]);
    assert.equal(failed.offline, true);
    assert.equal(failed.confirmed.size, 0);
    assert.deepEqual(failed.pending, [first, second]);
    assert.equal(sent.length, 1);

    const recovered = await syncHistory(failed.pending);
    assert.deepEqual(sent[1], sent[0]);
    assert.equal(sent[2].conversationLanguage, "ENGLISH");
    assert.equal(recovered.confirmed.get(first.localId).revision, 1);
    assert.deepEqual(recovered.pending, []);
    assert.equal(recovered.offline, false);
  });
}

test("pinned chats come first, Trash stays separate and search matches renamed titles", () => {
  const a = { id: "a", title: "Notes", updatedAt: 10, pinnedAt: 20 };
  const b = { id: "b", title: "Older notes", updatedAt: 30, pinnedAt: 15 };
  const c = { id: "c", title: "Lecture", updatedAt: 42 };
  const d = { ...b, id: "d", trashedAt: 50 };
  assert.deepEqual(partitionChats([b, c, d, a], ""), { pinned: [a, b], active: [c], trash: [d] });
  assert.deepEqual(partitionChats([c, a], " NOTES "), { pinned: [a], active: [], trash: [] });
});

test("chat edits send only the action, revision and trimmed rename title", async t => {
  const item = { id: "a", title: "Old", revision: 2, updatedAt: 20 };
  const calls = [];
  t.mock.method(globalThis, "fetch", async (url, init) => {
    calls.push([url, init.method, JSON.parse(init.body)]);
    const change = JSON.parse(init.body);
    return Response.json({ ...item, title: "New", revision: 3, trashedAt: change.action === "TRASH" ? 10 : null });
  });
  assert.equal((await changeChat(item, "RENAME", "  New  ")).title, "New");
  await changeChat(item, "TRASH", "ignored");
  await assert.rejects(changeChat(item, "RENAME", " "), /80 characters/);
  await assert.rejects(changeChat({ ...item, id: "pending:a" }, "PIN"), /sync/);
  assert.deepEqual(calls, [
    ["/api/v1/chat/history/a", "PATCH", { action: "RENAME", revision: 2, title: "New" }],
    ["/api/v1/chat/history/a", "PATCH", { action: "TRASH", revision: 2 }],
  ]);
});

test("stale chat changes are not retried automatically", async t => {
  const request = t.mock.method(globalThis, "fetch", async () => new Response(null, { status: 409 }));
  await assert.rejects(changeChat({ id: "a", revision: 3 }, "PIN"), /changed/);
  assert.equal(request.mock.callCount(), 1);
});

test("restoring the saved copy keeps an unsynced branch separate", async t => {
  const draft = { ...row(2), conflict: true };
  const saved = { id: "a", title: "Notes", revision: 3, updatedAt: 4, trashedAt: 8 };
  const request = t.mock.method(globalThis, "fetch", async () =>
    Response.json({ ...saved, revision: 4, trashedAt: null }));
  const restored = await changeChat(saved, "RESTORE");
  const sync = await syncHistory([draft]);
  assert.equal(restored.trashedAt, null);
  assert.deepEqual(sync.pending, [draft]);
  assert.equal(request.mock.callCount(), 1);
});

test("a successful HTTP status alone cannot confirm a move to Trash", async t => {
  const item = { id: "a", title: "Notes", revision: 1, updatedAt: 2 };
  t.mock.method(globalThis, "fetch", async () => Response.json(item));
  await assert.rejects(changeChat(item, "TRASH"), /Unexpected confirmation/);
});
