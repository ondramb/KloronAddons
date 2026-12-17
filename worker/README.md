# KloronAddons user list (Cloudflare Worker)

- `GET /users` - the public list, `{"users": [...], "styles": {"name": "rainbow-b"}}` (cached 5 minutes; `?fresh=1` skips the cache at most once per 30 seconds, any other query is ignored)
- `POST /register` / `POST /remove` - `{name, uuid, expiresAt, publicKey, keySignature, signature}`; `/register` may add `style` (a short code like `rainbow-b`, then signed as `...:<unix minute>:<style>`)

The mod only calls `/register` or `/remove` when the player turns "Show me to other users" on or
off. Ownership is proven with the account's chat-signing key: `publicKey` + `expiresAt` +
`keySignature` is the player certificate Mojang issued for that UUID, and `signature` is the
player's SHA256withRSA signature of `kloronaddons:<action>:<uuid>:<name lower-case>:<unix minute>`.
The worker checks Mojang's signature with Mojang's published player-certificate keys, then the
player's signature, then that the UUID's current name matches (Mojang's APIs block Cloudflare,
so the name comes from public mirrors: playerdb.co, minetools.eu). No login token is involved.

Deploy: `npx wrangler deploy` (KV binding `USERS`).
