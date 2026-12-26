# Building the app

You need **JDK 21**, the **Android SDK** with `platforms;android-37.2` and `build-tools;37.0.0`, **Gradle 9.9.4**
(the repository has no Gradle wrapper yet) and about 4 GB of free memory. The build also reads `addon/soul.py`, so
build from a full checkout.

```sh
cd android
gradle :app:assembleRelease          # android/app/build/outputs/apk/release/app-release.apk
gradle :app:assembleDebug            # a debug build
gradle :app:testDebugUnitTest        # the unit tests (connections against a fake Google, welcome rules)
```

If Gradle cannot find the SDK, set `ANDROID_HOME`, or write `sdk.dir=/path/to/Android/Sdk` in `android/local.properties`.

## What is switched off in your build

The app builds and works with your own agent without any of the maintainer's settings. These features stay off
until you give them your own values; nothing breaks, they just do not appear:

| Feature | Turned on by | Without it |
|---|---|---|
| Push notifications through Firebase | `fcm.app`, `fcm.key`, `fcm.project`, `fcm.sender` in `android/local.properties` (from your own Firebase project) | Messages arrive while the app is open and on its regular checks, not as instant pushes |
| Gmail and Google Calendar | `google.client` in `android/local.properties` ([CONNECTIONS.md](CONNECTIONS.md), section 8) | The Connections page is hidden |
| A local stand-in for Google (debug builds only) | `google.fake=http://127.0.0.1:8796` and `android/tools/fake_google.py` | — |
| Just Pip, the online brain | `-POWN_MIND=true -PBRAIN_URL=https://...` | Hidden. The brain service is not part of this repository, so there is nothing to point it at yet |
| Screen control (Accessibility) | on by default; `-Ppip.play=true` leaves it out, for Google Play | — |

`android/local.properties` is ignored by git. Keep it that way: never commit it, a keystore, `google-services.json`
or a service-account file.

## Signing, and why your build is a different app to Android

Release builds are signed with the **debug key of the computer that builds them** (`signingConfig` in
`android/app/build.gradle.kts`). Your build is signed with your key; official releases with the maintainer's. Its
certificate's SHA-256 fingerprint is in `release.sh`, so you can check an official file with
`apksigner verify --print-certs`.

Android installs an update only if it is signed with the same key as the app already installed. So:

- your build cannot be installed over the official app, and the official app cannot update yours. To switch, uninstall
  first; that deletes what Pip kept on the phone, including the pairing, so you pair again;
- both use the application id `com.arbos.pip`, so they cannot be installed side by side. To keep both, change
  `applicationId` in `android/app/build.gradle.kts` (a Google client for Connections must then use the new id);
- your build still looks for official updates at the official relay and may download one; Android will refuse to
  install it over yours. Turn it down in the app.

Never copy anyone's signing key, and do not publish builds that look like the official app (see
[TRADEMARKS.md](../TRADEMARKS.md)).

## The two computer halves

They need no build. Tests for both, with a relay on your own machine:

```sh
git clone https://github.com/NousResearch/hermes-agent /tmp/hermes-agent
HERMES_AGENT=/tmp/hermes-agent ci/test-computer-halves.sh
```

That needs Node.js (for the relay), [uv](https://docs.astral.sh/uv/) and, for the one test that drives a real Codex
with a scripted model, the `codex` program. The Codex bridge alone: `cd codex && uv run -q --isolated --no-project
--with pytest --with-editable . python -m pytest -q -p no:cacheprovider tests` (set `PIP_RELAY` to a local relay
first; the default is the official one).
