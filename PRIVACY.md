# Privacy

Where your words and data go when you use Pip with your own agent. This describes the code in this repository;
the maintainer's planned *Just Pip* service is not part of it and has its own terms.

| Where | What is kept | Where in the code |
|---|---|---|
| **Your phone** | The conversation, cards you kept, reminders, Pip's notes, your settings and the pairing secret. Kept in the app's private storage; the pairing secret is wrapped by a key in the phone's keystore. Android backup is switched off for the app. | `Store.kt`, `AndroidManifest.xml` |
| **Your computer** | The pairing secret and Pip's own small files, in the add-on's or bridge's data folder. Everything else (memory, past conversations, connected accounts) is your agent's, as before. | `addon/store.py`, `codex/pip_codex/store.py` |
| **The AI model your agent uses** | What you say to Pip, and what your agent sends it, as with any other chat with your agent. | your agent's settings |
| **The relay** | Sealed messages until they are collected (at most 14 days), room names, hashed tokens, the phone's push token, and timing and size of each message. It cannot read the messages. | `relay/src/index.js`, [SECURITY.md](SECURITY.md) |
| **Google, if push is set up** | Firebase Cloud Messaging carries sealed messages and a push token to wake the phone; Firebase also gives the app an installation id. Builds without Firebase settings have none of this. | `Notes.kt` |
| **Google, if you connect Gmail or Calendar** | Pip asks Google directly from the phone, only for what an answer needs. Nothing from your mail or calendar is stored by Pip. | [docs/CONNECTIONS.md](docs/CONNECTIONS.md) |

The app contains no analytics or advertising code.

To end it all: **Forget** in the app, or `hermes pip forget` / `pip-codex forget` on the computer, erases the room on
the relay and the pairing on both sides. Uninstalling the app removes what it kept on the phone.

When you report a fault, leave out anything personal: real names, addresses, messages, screenshots with
notifications, pairing links and logs with your home folder in them. See [CONTRIBUTING.md](CONTRIBUTING.md).
