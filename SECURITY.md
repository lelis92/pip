# Security

## Reporting a problem

Please report security problems **privately**, through GitHub: on this repository's page, open **Security**, then
**Report a vulnerability**. Only the maintainer sees the report. Do not open a public issue, pull request or
discussion for a security problem, and do not test against other people's phones, computers or relay rooms.

Say what you found, how to reproduce it with your own devices or a relay on your own machine
([docs/RELAY.md](docs/RELAY.md)), and what you think it allows. You will get an answer as soon as the maintainer
can; this is a small project without a fixed response time or a bounty.

Supported: the newest release of the app, the add-on and the Codex bridge. Older versions update themselves.

## What protects what

This section says only what the code in this repository does. Nothing here has had an independent review.

**Between the phone and your computer.** Messages are sealed with AES-GCM (`addon/seal.py`, `codex/pip_codex/seal.py`,
`android/.../Seal.kt`). The keys come from a lasting secret made at pairing from two things: the secret in the pairing
link and an X25519 key exchange whose private keys never leave the phone and the computer (`seal.agree`). Each
direction has its own key, and every envelope is bound to its message id.

**The relay** (`relay/src/index.js`) passes envelopes on and keeps them until they are collected. From the code, it:

- never receives a key: it gets room names (derived from the secret), tokens it keeps only as SHA-256 hashes, and
  sealed text;
- sees which room is used, which side (phone or computer) calls, when, how often, how big each envelope is, and the
  callers' IP addresses (used for its rate limit of 240 calls a minute per address);
- deletes an envelope once the other side confirms it, and any envelope older than 14 days; erases a room unused for
  90 days, a pairing room after 20 minutes, and a room at once when either side ends the connection on purpose;
- can delay, drop or hold back envelopes, like any server in the middle; it cannot read or alter them unnoticed;
- keeps the phone's Firebase push token, if the app has one, so it can wake the phone. Then the sealed envelope
  (when under 3,000 characters), its number and id also pass through Google's Firebase Cloud Messaging.

`relay/wrangler.jsonc` switches Cloudflare's Worker logs off. What Cloudflare itself keeps about requests is outside
this code.

**Pairing links.** The secret sits after the `#` in the link, which browsers do not send to the server. But the page
that reads it (`relay/src/page.js`) is served by the relay. Someone who controls the relay could serve a different
page, learn the secret of a link while it is open (at most 20 minutes, once), and try to sit in the middle of that one
pairing. A pairing that already happened is not affected. If you cannot trust
the official relay, run your own ([docs/RELAY.md](docs/RELAY.md)).

**Your agent.** Pip gives your agent a face and hands on the phone (the `pip_phone` tool, and screen control if you
switch it on under Accessibility). The phone enforces its own limits in code (`Hands.kt`, `Screen.kt`): it asks you the
first time for each kind of action, and paying, sending, posting or deleting needs a held press on a card the phone
draws itself. Your agent and the model it uses see what you say to Pip.

**Updates.** These run code on people's devices, so they are the most sensitive part of the project:

- The Hermes add-on updates itself through Hermes' plugin updates from the main branch of
  [lelis92/pip-companion](https://github.com/lelis92/pip-companion), with Hermes' security scan; an update that
  asks for new tools or permissions waits for the owner's yes.
- The Codex bridge fetches new versions from [lelis92/pip-codex](https://github.com/lelis92/pip-codex) when the relay's
  `halves.json` says a newer one exists, and runs it without asking (unless started with `--no-update`).
- The app offers new versions from the official relay; Android installs one only if it is signed with the same key as
  the installed app, and the app checks its SHA-256 against `app.json` first.

Only the maintainer can merge into this repository or publish to those two repositories.

## Keys and secrets

No key, token or Google/Firebase project id is committed here. Builds read them from `android/local.properties`
(ignored by git) and the relay from Cloudflare secrets. If you find one in this repository or its history, report it
privately as above.
