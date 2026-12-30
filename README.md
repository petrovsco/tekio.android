# Tekiō — Android app

A tool for hunting body adaptations. This is its Android app, in Kotlin and
Jetpack Compose: one client of the Tekiō API in
[petrovsco/tekio.api](https://github.com/petrovsco/tekio.api), with the same
screens as the web app in
[petrovsco/tekio.web](https://github.com/petrovsco/tekio.web). The plan lives in
[petrovsco/tekio.rfcs](https://github.com/petrovsco/tekio.rfcs).

```bash
./gradlew :api:test              # the client and the sign-in; no Android SDK needed
./gradlew :app:testDebugUnitTest # draws every screen into app/build/shots
./gradlew :app:assembleDebug     # the test build
```

Every push builds a test APK, the `tekio-test-apk` artifact of its run under
Actions. See [CLAUDE.md](CLAUDE.md) for how the app is put together.

## License

Apache License 2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE).
