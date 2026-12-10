/**
 * KloronAddons users list (opt-in).
 *
 * GET  /users     -> {"users": ["Name", ...]}           (public, cached for 5 minutes)
 * POST /register  {"name": "...", "serverId": "..."}    -> adds the player
 * POST /remove    {"name": "...", "serverId": "..."}    -> removes the player
 *
 * Ownership check: before calling us, the mod calls Mojang's join endpoint with the player's own
 * session (the same call the game makes when joining any server) for a serverId that is
 * sha1("kloronaddons:<action>:<name lower-case>:<unix minute>"). We then ask Mojang's
 * hasJoined endpoint whether that player really did so. The player's token never reaches us.
 */
const NAME = /^[A-Za-z0-9_]{3,16}$/;
const HEX = /^[0-9a-f]{40}$/;
const WINDOW_MINUTES = 5;

function json(status, data, extra = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json", ...extra },
  });
}

async function sha1Hex(text) {
  const digest = await crypto.subtle.digest("SHA-1", new TextEncoder().encode(text));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

/** The serverId must be one the mod could have made in the last few minutes for this action and name. */
async function serverIdValid(action, name, serverId) {
  const minute = Math.floor(Date.now() / 60000);
  for (let m = minute - WINDOW_MINUTES; m <= minute + 1; m++) {
    if ((await sha1Hex(`kloronaddons:${action}:${name.toLowerCase()}:${m}`)) === serverId) return true;
  }
  return false;
}

/** Asks Mojang whether this player joined with this serverId. Returns the canonical name or null. */
async function mojangName(name, serverId) {
  const url = `https://sessionserver.mojang.com/session/minecraft/hasJoined?username=${encodeURIComponent(name)}&serverId=${serverId}`;
  const res = await fetch(url);
  if (res.status !== 200) return null;
  const profile = await res.json();
  return profile && typeof profile.name === "string" && profile.name.toLowerCase() === name.toLowerCase() ? profile.name : null;
}

async function rebuild(env, changedLower, canonical) {
  const names = new Map();
  let cursor;
  do {
    const page = await env.USERS.list({ prefix: "u:", cursor });
    for (const key of page.keys) names.set(key.name.slice(2), key.metadata?.name ?? key.name.slice(2));
    cursor = page.list_complete ? undefined : page.cursor;
  } while (cursor);
  // listing can lag a little behind the write we just did
  if (canonical) names.set(changedLower, canonical);
  else names.delete(changedLower);
  const list = [...names.values()].sort((a, b) => a.localeCompare(b));
  await env.USERS.put("all", JSON.stringify(list));
  return list.length;
}

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);

    if (request.method === "GET" && url.pathname === "/users") {
      const cache = caches.default;
      const cached = await cache.match(request);
      if (cached) return cached;
      const users = JSON.parse((await env.USERS.get("all")) ?? "[]");
      const response = json(200, { users }, { "cache-control": "public, max-age=300" });
      ctx.waitUntil(cache.put(request, response.clone()));
      return response;
    }

    if (request.method === "POST" && (url.pathname === "/register" || url.pathname === "/remove")) {
      const action = url.pathname.slice(1);
      let body;
      try {
        body = await request.json();
      } catch {
        return json(400, { error: "bad request" });
      }
      const name = String(body?.name ?? "");
      const serverId = String(body?.serverId ?? "");
      if (!NAME.test(name) || !HEX.test(serverId)) return json(400, { error: "bad request" });
      if (!(await serverIdValid(action, name, serverId))) return json(403, { error: "expired" });
      const canonical = await mojangName(name, serverId);
      if (!canonical) return json(403, { error: "not verified" });

      const lower = canonical.toLowerCase();
      if (action === "register") {
        await env.USERS.put(`u:${lower}`, "", { metadata: { name: canonical } });
        const count = await rebuild(env, lower, canonical);
        return json(200, { ok: true, name: canonical, count });
      }
      await env.USERS.delete(`u:${lower}`);
      const count = await rebuild(env, lower, null);
      return json(200, { ok: true, removed: canonical, count });
    }

    return json(404, { error: "not found" });
  },
};
