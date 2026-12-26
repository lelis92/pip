# How releases reach people

Installed copies update themselves, so whatever is released runs on people's phones and computers. That is why only
the maintainer merges, and why nothing reaches anyone until it is tagged.

1. Changes land on `main` here through pull requests, after the checks pass. Merging does not release anything.
2. The maintainer tags a release (`vX.Y.Z`).
3. `tools/mirror.sh` copies that tag's `addon/` to [lelis92/pip-companion](https://github.com/lelis92/pip-companion)
   and `codex/` to [lelis92/pip-codex](https://github.com/lelis92/pip-codex), the addresses installed copies update
   from. The maintainer checks the commit and pushes it.
4. `halves.sh` records the new versions in the relay's `halves.json`; `release.sh` publishes the signed app on the
   relay. Phones only accept an app signed with the official key.

The mirrors take no pull requests; send changes here.
