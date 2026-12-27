# Running your own relay

The relay (`relay/`) is a Cloudflare Worker with one Durable Object (SQLite) per paired phone. Both the phone and the
computer call out to it; it passes on sealed messages and holds them until they are collected. What it can and
cannot see is in [SECURITY.md](../SECURITY.md).

## On your own machine (for tests)

```sh
cd relay
npx --yes wrangler@4.177.0 dev --ip 127.0.0.1 --port 8972
curl http://127.0.0.1:8972/health        # {"ok":true,"push":false}
```

The tests use it through `PIP_RELAY=http://127.0.0.1:8972` (`ci/test-computer-halves.sh` starts and stops one for
you). A phone can only reach it if it can reach that address, for example an emulator with `adb reverse`.

## On Cloudflare

1. Make a Cloudflare account and sign wrangler in: `npx wrangler login`.
2. In `relay/wrangler.jsonc`, change `name` (it becomes `https://<name>.<your-subdomain>.workers.dev`) and, if you
   like, the rate limit (240 calls a minute per address).
3. `cd relay && npx wrangler deploy`.
4. Optional, for push notifications: a Firebase project of your own, a build of the app with its settings
   ([BUILDING.md](BUILDING.md)), and the project's service-account JSON as a secret:
   `npx wrangler secret put FCM_KEY`. Without it the relay works, without pushes.

`relay/public/` is served as static files. `signed/hermes.json` and `signed/codex.json` are the maintainer's signed
release statements; installed computer halves update only to what they name, from whichever relay they use, so a
relay of your own serves the ones that were in `relay/public/signed/` when you deployed it (copy newer ones over to
pass on newer releases; nobody can alter them). `halves.json` is for copies from before signed updates; `release.sh`
and `halves.sh` write the official one. The official relay also serves the signed app (`pip.apk`, `app.json`); a relay
of your own does not need them.

## Using it

The relay is chosen on the computer, and the phone takes it from the pairing link:

- Hermes: `hermes config set plugins.entries.pip-companion.settings.relay https://your-relay.example`, then make a
  new link.
- Codex: `pip-codex connect --relay https://your-relay.example`.

A phone paired through one relay stays with it; to move, forget the pairing and pair again.
