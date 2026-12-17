/**
 * KloronAddons users list (opt-in).
 *
 * GET  /users     -> {"users": ["Name", ...], "styles": {"name": "rainbow-b"}}   (public, cached for 5 minutes)
 *                     ?fresh=<anything> skips the cache, at most once per 30 s (any other query is ignored)
 * POST /register  -> adds the player
 * POST /remove    -> removes the player
 *
 * POST body: {name, uuid, expiresAt, publicKey, keySignature, signature[, style]}
 * A register with a style signs "...:<unix minute>:<style>"; the style is a short code the mod draws itself.
 *
 * Ownership check, without any login token: every Minecraft account gets a chat-signing key pair
 * from Mojang, and Mojang signs the public half together with the player's UUID ("player
 * certificate"). The mod sends that public key with Mojang's signature, plus a signature of
 * "kloronaddons:<action>:<uuid>:<name lower-case>:<unix minute>" made with the private key.
 * We check Mojang's signature with Mojang's published keys, then the player's signature, then
 * that the name belongs to that UUID. (Mojang's own APIs block Cloudflare, so the name lookup
 * uses public mirrors of Mojang's profile data.)
 */
const NAME = /^[A-Za-z0-9_]{3,16}$/;
const UUID = /^[0-9a-f]{32}$/;
const WINDOW_MINUTES = 5;
const STYLE = /^[a-z0-9_-]{1,24}$/;

// https://api.minecraftservices.com/publickeys -> playerCertificateKeys
const MOJANG_CERT_KEYS = [
  "MIICIjANBgkqhkiG9w0BAQEFAAOCAg8AMIICCgKCAgEAylB4B6m5lz7jwrcFz6Fd/fnfUhcvlxsTSn5kIK/2aGG1C3kMy4VjhwlxF6BFUSnfxhNswPjh3ZitkBxEAFY25uzkJFRwHwVA9mdwjashXILtR6OqdLXXFVyUPIURLOSWqGNBtb08EN5fMnG8iFLgEJIBMxs9BvF3s3/FhuHyPKiVTZmXY0WY4ZyYqvoKR+XjaTRPPvBsDa4WI2u1zxXMeHlodT3lnCzVvyOYBLXL6CJgByuOxccJ8hnXfF9yY4F0aeL080Jz/3+EBNG8RO4ByhtBf4Ny8NQ6stWsjfeUIvH7bU/4zCYcYOq4WrInXHqS8qruDmIl7P5XXGcabuzQstPf/h2CRAUpP/PlHXcMlvewjmGU6MfDK+lifScNYwjPxRo4nKTGFZf/0aqHCh/EAsQyLKrOIYRE0lDG3bzBh8ogIMLAugsAfBb6M3mqCqKaTMAf/VAjh5FFJnjS+7bE+bZEV0qwax1CEoPPJL1fIQjOS8zj086gjpGRCtSy9+bTPTfTR/SJ+VUB5G2IeCItkNHpJX2ygojFZ9n5Fnj7R9ZnOM+L8nyIjPu3aePvtcrXlyLhH/hvOfIOjPxOlqW+O5QwSFP4OEcyLAUgDdUgyW36Z5mB285uKW/ighzZsOTevVUG2QwDItObIV6i8RCxFbN2oDHyPaO5j1tTaBNyVt8CAwEAAQ==",
  "MIICIjANBgkqhkiG9w0BAQEFAAOCAg8AMIICCgKCAgEAt4t9NPuu7cktclnaH7eZj0omkLcJHeLz5MKsyJEntHZ0INtuBjSSul3Pp3pBeJN8k3ADdcdBLUN90bcAi7WsQqTx3Ft363q3W7TbM8j2iTEdp/0uVspoRt/DP1tkaWFs/w2WwUv9jbVoBUzfUc4pSTIxRwdjmqjZQfvjwKNDbOx3IhP2H0WXodbISejPi1wBZqNW4m1rnZAXp/EpUguxA8mobCa4vUCBkyFDyXdl69/wUSJHyCPmgcMJ364OlAhIqtwVPShBZObvrK/f0BYk6ShJD3N7TFDatSYsIIdcTKRknaIm91s+EsMrdB9U4Yw+ZJ/pyCB4S3vk8zfDCnb0DWIxYH3/EMzaxl77djmTmMzi/JDITup5z3jfWtRZmrAhU2/+W5IO5hEpo3/bCS9PXIY5xb41Lmp2ZO8dXKtyD66Chchy0W129n8vPl2GIruOdrxsjZAHnneyAb9jm0uaGaphwnEnuecX/qgHY6ZMtayvLLsPst8PO6R1vufMy8WqjK+j7LnC1krL7CPDg0NEhyQTmw5l+NCNjSlvB1juM9V4PARg0bYCOkGXm7ydRCjSSH8CJXZpwnd5cBB5WKAX3KPzutRgMi/LFwNSMZzFuUyXaYOZPpD259yqph1LmGqegEdDriACVU+dVEONFMm8eIuBofe7ljmsAFKW9BINwK0CAwEAAQ=="
];

function json(status, data, extra = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json", ...extra },
  });
}

const b64 = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));

function uuidBytes(hex) {
  return Uint8Array.from(hex.match(/../g).map((h) => parseInt(h, 16)));
}

/** uuid (16 bytes) + expiresAt (8 bytes, big endian ms) + public key (X.509 DER), as the game signs it. */
function certificatePayload(uuid, expiresAt, publicKey) {
  const out = new Uint8Array(24 + publicKey.length);
  out.set(uuidBytes(uuid), 0);
  new DataView(out.buffer).setBigInt64(16, BigInt(expiresAt));
  out.set(publicKey, 24);
  return out;
}

async function verify(spki, hash, signature, data) {
  const key = await crypto.subtle.importKey("spki", spki, { name: "RSASSA-PKCS1-v1_5", hash }, false, ["verify"]);
  return crypto.subtle.verify("RSASSA-PKCS1-v1_5", key, signature, data);
}

async function mojangSigned(uuid, expiresAt, publicKey, keySignature) {
  const payload = certificatePayload(uuid, expiresAt, publicKey);
  for (const k of MOJANG_CERT_KEYS) {
    try {
      if (await verify(b64(k), "SHA-1", keySignature, payload)) return true;
    } catch {}
  }
  return false;
}

async function playerSigned(action, uuid, name, publicKey, signature, style) {
  const minute = Math.floor(Date.now() / 60000);
  for (let m = minute - WINDOW_MINUTES; m <= minute + 1; m++) {
    const text = new TextEncoder().encode(`kloronaddons:${action}:${uuid}:${name.toLowerCase()}:${m}` + (style ? `:${style}` : ""));
    try {
      if (await verify(publicKey, "SHA-256", signature, text)) return true;
    } catch {
      return false;
    }
  }
  return false;
}

/** Current name of this UUID, from public mirrors of Mojang's profile data. */
async function currentName(uuid) {
  try {
    const r = await fetch(`https://playerdb.co/api/player/minecraft/${uuid}`, { headers: { "User-Agent": "KloronAddons-UserList/1.0" } });
    if (r.ok) {
      const d = await r.json();
      const n = d?.data?.player?.username;
      if (typeof n === "string") return n;
    }
  } catch {}
  try {
    const r = await fetch(`https://api.minetools.eu/uuid/${uuid}`, { headers: { "User-Agent": "KloronAddons-UserList/1.0" } });
    if (r.ok) {
      const d = await r.json();
      if (typeof d?.name === "string") return d.name;
    }
  } catch {}
  return null;
}

async function rebuild(env, changedLower, canonical, style) {
  const names = new Map();
  const styles = {};
  let cursor;
  do {
    const page = await env.USERS.list({ prefix: "u:", cursor });
    for (const key of page.keys) {
      const lower = key.name.slice(2);
      names.set(lower, key.metadata?.name ?? lower);
      if (key.metadata?.style && key.metadata.style !== "none") styles[lower] = key.metadata.style;
    }
    cursor = page.list_complete ? undefined : page.cursor;
  } while (cursor);
  // listing can lag a little behind the write we just did
  delete styles[changedLower];
  if (canonical) {
    names.set(changedLower, canonical);
    if (style && style !== "none") styles[changedLower] = style;
  } else names.delete(changedLower);
  const list = [...names.values()].sort((a, b) => a.localeCompare(b));
  await env.USERS.put("all", JSON.stringify(list));
  await env.USERS.put("styles", JSON.stringify(styles));
  return list.length;
}

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);

    if (request.method === "GET" && url.pathname === "/users") {
      const cache = caches.default;
      // one cache entry whatever the query: "?anything" must not skip the cache (every miss reads KV)
      const key = new Request(url.origin + "/users");
      // "?fresh=..." (/ka users reload) skips it at most once per 30 s, whoever asks
      if (url.searchParams.has("fresh")) {
        const gate = new Request(url.origin + "/__fresh-gate");
        if (!(await cache.match(gate))) {
          await cache.put(gate, new Response("1", { headers: { "cache-control": "public, max-age=30" } }));
          await cache.delete(key);
        }
      }
      const cached = await cache.match(key);
      if (cached) return cached;
      const users = JSON.parse((await env.USERS.get("all")) ?? "[]");
      const styles = JSON.parse((await env.USERS.get("styles")) ?? "{}");
      const response = json(200, { users, styles }, { "cache-control": "public, max-age=300" });
      ctx.waitUntil(cache.put(key, response.clone()));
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
      const uuid = String(body?.uuid ?? "").replace(/-/g, "").toLowerCase();
      const expiresAt = Number(body?.expiresAt);
      let publicKey, keySignature, signature;
      try {
        publicKey = b64(String(body.publicKey));
        keySignature = b64(String(body.keySignature));
        signature = b64(String(body.signature));
      } catch {
        return json(400, { error: "bad request" });
      }
      const style = action === "register" && body?.style != null ? String(body.style) : null;
      if (!NAME.test(name) || !UUID.test(uuid) || !Number.isSafeInteger(expiresAt)) return json(400, { error: "bad request" });
      if (style !== null && !STYLE.test(style)) return json(400, { error: "bad request" });
      if (expiresAt < Date.now()) return json(403, { error: "key expired" });
      if (!(await mojangSigned(uuid, expiresAt, publicKey, keySignature))) return json(403, { error: "key not signed by Mojang" });
      if (!(await playerSigned(action, uuid, name, publicKey, signature, style))) return json(403, { error: "bad signature" });
      const canonical = await currentName(uuid);
      if (!canonical) return json(503, { error: "name lookup unavailable" });
      if (canonical.toLowerCase() !== name.toLowerCase()) return json(403, { error: "name does not match account" });

      const lower = canonical.toLowerCase();
      if (action === "register") {
        // an older mod sends no style: keep the one stored
        const old = style === null ? (await env.USERS.getWithMetadata(`u:${lower}`)).metadata?.style : null;
        const kept = style ?? old ?? undefined;
        await env.USERS.put(`u:${lower}`, "", { metadata: { name: canonical, uuid, style: kept } });
        const count = await rebuild(env, lower, canonical, kept);
        return json(200, { ok: true, name: canonical, count });
      }
      await env.USERS.delete(`u:${lower}`);
      const count = await rebuild(env, lower, null);
      return json(200, { ok: true, removed: canonical, count });
    }

    return json(404, { error: "not found" });
  },
};
