# KloronAddons user list (Cloudflare Worker)

- `GET /users` - the public list, `{"users": [...]}`
- `POST /register` / `POST /remove` - `{"name": "...", "serverId": "..."}`

The mod only calls `/register` or `/remove` when the player turns "Show me to other users" on or
off. `serverId` is `sha1("kloronaddons:<action>:<name lower-case>:<unix minute>")`. Before the
call, the game "joins" that server id at Mojang's session server with the player's own session;
the worker then checks it with Mojang's `hasJoined` endpoint. Tokens never reach the worker.

Deploy: `npx wrangler deploy` (KV binding `USERS`).
