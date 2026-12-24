# Third-party notices

IslandRight itself is licensed under the MIT + NO CLAUDE License (MITNC-1.0); see `LICENSE`.

The app bundles the following third-party open-source components:

## Miuix

- Project: https://github.com/compose-miuix-ui/miuix
- Copyright: compose-miuix-ui contributors
- License: Apache License 2.0 (full text in `licenses/Apache-2.0.txt`)
- Usage: Compose settings UI (`top.yukonga.miuix.kmp:*` 0.9.5-rc06)

## libxposed API / service

- Project: https://github.com/libxposed/api
- License: Apache License 2.0 (full text in `licenses/Apache-2.0.txt`)
- Usage: LSPosed module entry, hook API and RemotePreferences service bridge
  (`io.github.libxposed:api` / `io.github.libxposed:service` 102.0.0)

## AndroidX / Jetpack Compose / Kotlin

The APK also contains transitive dependencies of Miuix and the above libraries,
including AndroidX Activity, Jetpack Compose, Kotlin stdlib and kotlinx.coroutines.
Each is distributed under its respective open-source license (Apache 2.0 or MIT).
