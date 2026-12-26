# Pip

A face for your AI agent, on Android. Pip, unit 972: 36 by 27 lights that listen, think, talk and show cards
when your agent needs a yes from you.

<p>
<img src="docs/screenshots/home.png" width="200" alt="Pip's face, resting">
<img src="docs/screenshots/hello.png" width="200" alt="First start: Pip asks what to call you">
<img src="docs/screenshots/play.png" width="200" alt="Pastimes: breathe, garden, sky, sand, humming">
<img src="docs/screenshots/settings.png" width="200" alt="Settings: five groups with pixel icons">
</p>

Pip is free and open source when you bring your own agent: [Hermes](https://github.com/NousResearch/hermes-agent)
or [Codex](https://github.com/openai/codex) on your own computer. *Just Pip*, a paid subscription where Pip thinks
with an online brain run by the maintainer, is planned for people without an agent; it is not part of this repository.

## What is here

| Folder | What it is | Runs on |
|---|---|---|
| `android/` | The app (Kotlin, Jetpack Compose) | Android 13 or newer |
| `addon/` | The Hermes add-on, also published as [lelis92/pip-companion](https://github.com/lelis92/pip-companion) | your computer, inside Hermes |
| `codex/` | The Codex bridge, also published as [lelis92/pip-codex](https://github.com/lelis92/pip-codex) | your computer, next to Codex |
| `relay/` | The relay both sides call out to (a Cloudflare Worker) | Cloudflare, or your own machine for tests |
| `docs/` | Building, running your own relay, mail and calendar connections | |

The phone and your computer never connect to each other directly. Both call out to the relay, which passes on
sealed messages it cannot read ([SECURITY.md](SECURITY.md), [PRIVACY.md](PRIVACY.md)).

## Use it

1. Install the app from [pip.arbos.workers.dev](https://pip.arbos.workers.dev), or build it yourself ([docs/BUILDING.md](docs/BUILDING.md)).
2. Ask your agent to connect, using the words the app gives you. For Hermes, see [addon/README.md](addon/README.md);
   for Codex, [codex/README.md](codex/README.md).
3. Open the link your agent sends you on the phone.

## Build and test

- The app: [docs/BUILDING.md](docs/BUILDING.md). It builds without any of the maintainer's keys; notifications
  through Firebase and Gmail/Calendar connections are simply switched off then.
- Your own relay: [docs/RELAY.md](docs/RELAY.md).
- Tests for the two computer halves and the relay: `ci/test-computer-halves.sh` (what GitHub Actions runs).

## Taking part

Fault reports, ideas and pull requests are welcome, from people and from AI agents. Read
[CONTRIBUTING.md](CONTRIBUTING.md) first. Security problems go through
private reporting, never a public issue: [SECURITY.md](SECURITY.md).

How Pip should look and behave is described in [DESIGN.md](DESIGN.md).

## Licence

Pip's code is free software under the GNU Affero General Public License, version 3 only ([LICENSE](LICENSE)),
with an additional permission for Google's closed libraries ([NOTICE](NOTICE)).
Copyright © 2026 lelis92 and the Pip contributors. Fonts, pictures and libraries from others keep their own
licences ([THIRD_PARTY.md](THIRD_PARTY.md)). The name Pip and Pip's face are not covered by the code licence
([TRADEMARKS.md](TRADEMARKS.md)).
