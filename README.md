# Klient AI

Prywatny, lokalny klient modeli AI na Androida (Kotlin + Jetpack Compose).
Bez konta, bez telemetrii, bez usług Google — docelowo z modelami GGUF uruchamianymi na telefonie przez llama.cpp.

## Stan projektu (0.1)

- Żywy ekran główny: tło-aurora w kolorach motywu, orba, kaskadowe podpowiedzi, animowany czat demo, morfujący przycisk Wyślij/Stop.
- Wygląd: jasny/ciemny/systemowy, Material You (Android 12+), 5 palet kolorystycznych, AMOLED.
- Ustawienia animacji (wariant, prędkość, intensywność, miękkość, „Usuń animacje”) zapisywane w DataStore.
- Interfejs PL/EN wybierany automatycznie z języka systemu.
- Silnik modeli (llama.cpp JNI) i menedżer modeli — w przygotowaniu; odpowiedź w czacie jest na razie symulacją demo.

## Wymagania

- JDK 17+
- Android SDK z platformą `android-36` lub `android-37` (ścieżka w `local.properties`: `sdk.dir=...`)

## Budowanie

```bash
./gradlew assembleDebug            # APK debug w app/build/outputs/apk/debug/
./gradlew testDebugUnitTest        # testy jednostkowe
./gradlew exportUniversalApk       # APK/KlientAI-<wersja>-universal.apk (jeden APK, bez podziału na ABI)
```

## Wersjonowanie

- Schemat: `MAJOR.MINOR` (np. `0.1`, `0.2`, `1.0`).
- Duża aktualizacja — `MAJOR` + 1; mała aktualizacja — liczba po przecinku (`MINOR`) + 1.
- `versionName` i `versionCode` są w `gradle.properties` (`klientai.versionName`, `klientai.versionCode`); `versionCode` musi rosnąć monotonicznie (wymóg F-Droid).
- Zmiany opisujemy w `CHANGELOG.md`.

## Dystrybucja

- Każda wersja to **jeden uniwersalny APK** (bez podziału na ABI), eksportowany do katalogu `APK/` (poza repozytorium).
- Brak zależności własnościowych i usług Google — przygotowane pod przyszłą dystrybucję w F-Droid.

## Licencja

GPL-3.0-only — patrz [LICENSE](LICENSE).
