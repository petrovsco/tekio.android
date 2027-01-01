# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

**This is `petrovsco/tekio.android`, Tekiō's Android app** (`tekio.rfcs/rfcs/0096-mobile-apps.md`):
the web app's screens in Kotlin and Jetpack Compose. The API and every rule
behind it are in `petrovsco/tekio.api`, the web app in `petrovsco/tekio.web`, the
plan in `petrovsco/tekio.rfcs`. Read `tekio.rfcs/doctrine.md` before proposing a
feature and `tekio.rfcs/design-system.md` before drawing one.

## The two rules

- **Nothing is computed on the phone.** Every number, state and sentence about
  the body comes from an API view. If a screen needs something a view does not
  say, it is added to the view in `tekio.api`, where the web gets it too. The
  only words written here are the ones that depend on the phone's own clock and
  the sign-in's refusals ([Words.kt](api/src/main/kotlin/fyi/tekio/api/Words.kt)).
- **The web app is the design.** A screen here looks and reads as the web's does
  at 412 px, one CSS pixel to one dp. A difference is a decision, not a drift.

## Layout

- **`api/`** is plain Kotlin with no Android in it, so it builds and tests
  anywhere. The client is generated at build time from
  `api/spec/openapi.json`; `Tekio` is the one door to it, and implements `Person`,
  which is all the screens know.
- **`app/`** is the phone app: `AppModel` holds what is shown and makes the
  calls, `ui/` draws it. An `Ask` is a view and the call
  that answers it; whatever draws one takes it with `model.shown(ask)`, and a write
  reads again every ask that is on the screen.
- **`fixtures/views/`** are views the API's own code wrote from **invented**
  rows. The tests draw them, and a test build shows them as its sample data.
  Never a real reading.

**`api/spec/` is `tekio.api`'s**, at the commit `tekio.apiCommit` in
`gradle.properties` names. `scripts/api-spec.sh <full commit>` moves both files and
the pin together; the build fails when they disagree. An installed app lags the
API, so a route or a field it reads is never removed there while a released app
still asks for it.

**The Terms of Service are `tekio.web`'s words** (`tekio.rfcs/rfcs/0111-terms-of-service.md`):
`scripts/terms.sh <full commit>` takes them from there into
`api/src/main/resources/fyi/tekio/terms.json`, which is never edited by hand.

## The sign-in

`tekio.rfcs/rfcs/0119-own-sign-in.md`: a code by email, answered on the phone that
asked. The session's key and the phone's own are sealed with a key in the Android
Keystore ([SealedKeyStore.kt](app/src/main/kotlin/fyi/tekio/app/SealedKeyStore.kt)).

- **Only `SIGNED_OUT` signs the app out.** No connection, a 500 or any other 401
  leaves the session as it is (`Answers.kt`).
- **The API says when a proof is needed, never the phone.** A new address or a
  deletion is asked for first; `FRESH_SIGN_IN_NEEDED` brings up "Is it you?", and
  the right code there runs the same change again (`AccountForm.kt`).
- **A renewed key is kept before it is used.** The old one works until then.
- **A passkey's question and answer pass through as they are** ([Passkeys.kt](app/src/main/kotlin/fyi/tekio/app/Passkeys.kt)):
  the API writes the one, Android's Credential Manager the other, and nothing here
  reads them. A passkey is `tekio.fyi`'s, so Android gives it only to an app whose
  key `https://tekio.fyi/.well-known/assetlinks.json` names (`petrovsco/tekio.site`),
  and the API takes it only from a key in its `SIGNIN_ANDROID_KEYS`.
- A request must never carry `Origin` or `Sec-Fetch-Site`: the API would take the
  app for a browser and answer with a cookie.

## Health data waits for a yes

`tekio.rfcs/rfcs/0120-privacy-policy.md`: the API refuses a write that holds health
data with `CONSENT_NEEDED` until the person has agreed to the words it prints.
`AppModel.sent` asks over whatever is open and sends the same call again, so no
form knows about it, and every call that writes goes through `write`, `send` or
`work`. A call may therefore run twice: what it did before the refusal must not
be done again. The words are the API's, never the phone's.

## Two builds

| | Application id | API |
|---|---|---|
| debug, "the test build" | `fyi.tekio.app.test` | staging, **which shares its database with production** |
| release | `fyi.tekio.app` | `https://api.tekio.fyi` |

The test build's own key is a GitHub secret (`TEST_KEYSTORE`, base64, with
`TEST_KEYSTORE_PASSWORD`; the alias is `tekio-test`), and Gradle takes it from
`TEKIO_TEST_KEYSTORE`, a path, and `TEKIO_TEST_KEYSTORE_PASSWORD`. Without it a
test build is signed with `app/debug.keystore`, which is public: **that key is
never named in `assetlinks.json` or `SIGNIN_ANDROID_KEYS`**, or anybody could sign
an app that is handed people's passkeys, so such a build offers none
(`BuildConfig.PASSKEYS`). The release is signed with a key that never enters this
repository.

## Checks

```bash
./gradlew :api:test
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

`:app` is left out of the build where there is no Android SDK (`settings.gradle.kts`),
so a cloud session checks it through GitHub Actions
([android.yml](.github/workflows/android.yml)), which also keeps the test APK and
the pictures of every screen. **A changed screen is looked at beside the web's
before it is pushed to `develop`**: the pictures are the `screens` artifact.

## Branching and versioning

`develop` is where the next release is assembled; `master` moves only at a
release. Every push to `develop` bumps the patch digit of `tekio.version` in
`gradle.properties`, in the same commit. The minor and major digits are Peter's call.

## House rules (from modus)

Committed copies in [.claude/rules/modus/](.claude/rules/modus/). One in full,
because this repository is **public**: it holds product information and product
code, and nothing about the people who use it. No real body, health, money or
employment data; an invented figure is marked as invented. Never name a private
knowledge base.
