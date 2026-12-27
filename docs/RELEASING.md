# How releases reach people

Installed copies update themselves, so whatever is released runs on people's phones and computers. That is why only
the maintainer merges, why nothing reaches anyone until it is tagged, and why the computer halves install only what
the maintainer signed ([SECURITY.md](../SECURITY.md#signed-releases-of-the-computer-halves)).

1. Changes land on `main` here through pull requests, after the checks pass. Merging does not release anything.
2. The maintainer tags a release (`vX.Y.Z`).
3. `tools/mirror.sh` copies that tag's `addon/` to [lelis92/pip-companion](https://github.com/lelis92/pip-companion)
   and `codex/` to [lelis92/pip-codex](https://github.com/lelis92/pip-codex), the addresses installed copies update
   from. It only commits there.
4. `sign.py release TAG hermes|codex --public . --mirror <clone>` checks that the mirror's new commit holds exactly
   the tag's files and signs a release statement for it into `relay/public/signed/`. A version that is not newer, a
   mirror that differs from the tag, or code that would not trust the signing key are refused.
5. The maintainer pushes the mirrors. `halves.sh` then checks both statements against what GitHub really holds (the
   signature, the commit at the tip of each mirror's `main`, every file, the version) and only then writes
   `halves.json`, which copies from before signed updates still read. `release.sh` (with a new app) or
   `halves.sh --deploy` (computer halves alone) deploys the relay and waits until it serves exactly these files.
   So a release is never half signed: without both statements nothing is deployed.

Phones only accept an app signed with the official key. The mirrors take no pull requests; send changes here.

## The signing key

- **Making it, once:** `sign.py key` writes `~/.config/pip-release/release-key.pem`, readable only by its owner and
  outside every repository, and prints only the public half (`--passphrase` encrypts it). Make a spare the same way
  (`--key` elsewhere), on a stick kept apart. Both public keys go into `KEYS` in `addon/signed.py` (then
  `codex/sync.sh`), and that version is released before anything is signed: `sign.py` refuses to sign code that does
  not trust its key.
- **Backup:** copies of both key files in two places off the computer (an encrypted stick, a password manager), and
  `sequence.json` next to the key. `sign.py public` shows a key's public half and id again.
- **Replacing a key:** make the new one, release a version whose `KEYS` hold it (signed with the old key), then sign
  with the new one; drop the old key from `KEYS` in a later release.
- **A lost or stolen key:** sign the next release with the spare, with `KEYS` naming the spare and a new spare only.
  Copies that update take it and from then on refuse the lost key. If both are lost, installed copies can no longer
  update by themselves; people reinstall by hand as the READMEs say.
