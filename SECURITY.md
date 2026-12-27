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

**Updates.** These run code on people's devices, so they are the most sensitive part of the project.

- The app offers new versions from the official relay; Android installs one only if it is signed with the same key as
  the installed app, and the app checks its SHA-256 against `app.json` first.
- The Hermes add-on and the Codex bridge install only releases the maintainer signed. This is described below.

Only the maintainer can merge into this repository or publish to the two mirrors.

## Signed releases of the computer halves

For every release of a computer half, the maintainer's `sign.py` writes a short statement: which half, its version,
the exact commit in its mirror ([lelis92/pip-companion](https://github.com/lelis92/pip-companion),
[lelis92/pip-codex](https://github.com/lelis92/pip-codex)), a SHA-256 digest of every file at that commit and of the
files an installation holds, when it was made, and a number that only ever rises. It is signed with an Ed25519 key that
stays on the maintainer's computer, and only after `sign.py` has checked that the mirror's commit holds exactly the
released tag's files. The relay serves it at `/signed/hermes.json` and `/signed/codex.json`, next to `halves.json`.

The public keys are written in the code (`KEYS` in `addon/signed.py`, copied to the bridge): the key in use and a spare
kept apart. An installed copy (`addon/renew.py`, `codex/pip_codex/renew.py`) checks the signature and refuses a
statement for the other half, a number lower than one it has already taken, and a version that is not newer than its
own. It then fetches exactly the named commit, never a branch, and compares every file with the digest before any of
it runs:

- **Hermes add-on.** Hermes' own installer clones that commit (`--ref`). The add-on compares the clone with the
  digest before Hermes scans it, prepares dependencies or loads it; Hermes' security scan and its rule that new tools
  or powers need the owner's yes apply as before. The installation is then held at that commit, so Hermes' own plugin
  updates no longer follow the mirror's branch.
- **Codex bridge.** It fetches the commit with git and compares every file before uv builds anything (building a
  Python package can run code from the repository). It installs it to the side, compares the installed files, starts
  it there, and only then installs it in place, pinned to that commit, compares again and hands over.

When anything fails, the installed version stays and keeps running. The computer's log gets one line, the phone is
not bothered, and `pip-codex doctor` says why. Installing by hand stays possible, as the READMEs say.

**What this protects against:**

- someone who can push to a mirror, or a GitHub account, token or workflow with that power: nothing on a branch is
  installed unless the maintainer signed that very commit;
- a change merged into this repository by mistake: merging is not releasing, and nothing is signed until the
  maintainer signs a release from a tag;
- a commit or download that does not hold the signed files: each file is compared after fetching and, for the
  bridge, again after installing;
- a relay that is taken over or answers wrongly: it cannot make or alter a statement, and a cut-off answer is refused;
- an old statement served again to bring back an old version.

**What it does not protect against:**

- theft or misuse of the maintainer's signing key, or of the computer it is on. Whoever holds the key can release.
  The key is kept outside every repository and only its owner can read it. With the spare, a stolen or lost key is
  replaced in the next release; copies that have not updated by then still trust the old key;
- a relay that holds statements back: copies then do not update, and keep what they have;
- the libraries the bridge installs from PyPI (`aiohttp`, `cryptography`, `qrcode`, and `hatchling` to build it),
  which uv resolves at install time and which the signature does not cover; and Hermes itself;
- copies older than the first signed release: they still follow the mirrors' main branch until they have updated
  once, and the first signed release reaches them that way;
- someone who already has access to the person's own computer.

## Keys and secrets

No key, token or Google/Firebase project id is committed here; of the release signing key only the public half is (`KEYS`). Builds read them from `android/local.properties`
(ignored by git) and the relay from Cloudflare secrets. If you find one in this repository or its history, report it
privately as above.
