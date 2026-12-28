# Zorza AI

Prywatny, lokalny klient modeli AI na Androida (Kotlin + Jetpack Compose).
Bez konta, bez telemetrii, bez usług Google — docelowo z modelami GGUF uruchamianymi na telefonie przez llama.cpp.

## Stan projektu (1.4)

- Żywy ekran główny: tło-aurora w kolorach motywu, orba, kaskadowe podpowiedzi, morfujący przycisk Wyślij/Stop.
- Silnik llama.cpp (v1.1.1) jako natywny moduł JNI: ładowanie modeli GGUF, szablon czatu modelu, strumieniowanie tokenów, zatrzymywanie.
- Renderowanie Markdown w odpowiedziach: nagłówki, listy, cytaty, kod w linii, linki, bloki kodu z etykietą języka i kopiowaniem.
- Rozmowy w bazie Room: szuflada z listą, wyszukiwanie, zmiana nazwy, przypinanie, usuwanie, udostępnianie i eksport/import JSON, rozmowy tymczasowe, prompt systemowy (globalny i per rozmowa).
- Menedżer modeli: rekomendacje dopasowane do telefonu (RAM), pobieranie z Hugging Face z wznawianiem i weryfikacją SHA-256, metadane GGUF, benchmark tok/s, wybór modelu per rozmowa.
- Dwa warianty: pełny (z `INTERNET`) oraz **Zorza AI Offline** (bez `INTERNET`, import pliku GGUF).
- Wybór modelu GGUF w Ustawieniach (systemowy wybiórca plików, kopia do pamięci aplikacji), ładowanie w tle, status modelu na ekranie głównym.
- Wygląd: jasny/ciemny/systemowy, Material You (Android 12+), 5 palet kolorystycznych, AMOLED.
- Ustawienia animacji (wariant, prędkość, intensywność, miękkość, „Usuń animacje”) zapisywane w DataStore.
- Interfejs PL/EN wybierany automatycznie z języka systemu.
- Zarządzanie modelami (pobieranie z Hugging Face).
- Wyszukiwanie w internecie (etap 4): dostawcy DuckDuckGo HTML, SearXNG (API JSON), Tavily, Brave i Exa (klucze API w Android Keystore), pobieranie treści stron, przełącznik w polu wiadomości, wyniki w promptcie jako dane niezaufane z klikalnymi cytowaniami [1], [2] i listą źródeł; wariant offline bez sieci.

- Załączniki (etap 5, część 1): pliki tekstowe i PDF — treść trafia do promptu jako oznaczone dane z limitami znaków; obsługa obrazów/multimodalności (mmproj) w przygotowaniu.

## Wymagania

- Android 8.0+ (API 26), arm64-v8a z ARMv8.2-A (dotprod + FP16) — starsze ARMv8.0/8.1 pokazują komunikat zamiast uruchamiać silnik
- JDK 17+
- Android SDK z platformą `android-36` lub `android-37` (ścieżka w `local.properties`: `sdk.dir=...`)
- NDK 28.2.x i CMake 3.22.1 (do budowy natywnego silnika llama.cpp)
- Źródła llama.cpp są wbudowane w `third_party/llama.cpp` (z lokalną łatką pod bionic — patrz `PATCHES.md`)

## Budowanie

```bash
./gradlew assembleDebug            # APK debug w app/build/outputs/apk/debug/
./gradlew testDebugUnitTest        # testy jednostkowe
./gradlew exportUniversalApk       # APK/ZorzaAI-<wersja>-universal.apk (jeden APK, bez podziału na ABI)
```

## Wersjonowanie

- Schemat: `MAJOR.MINOR` (np. `0.1`, `0.2`, `1.0`).
- Duża aktualizacja — `MAJOR` + 1; mała aktualizacja — liczba po przecinku (`MINOR`) + 1.
- `versionName` i `versionCode` są w `gradle.properties` (`zorza.versionName`, `zorza.versionCode`); `versionCode` musi rosnąć monotonicznie (wymóg F-Droid).
- Zmiany opisujemy w `CHANGELOG.md`.

## Dystrybucja

- Każda wersja to **jeden uniwersalny APK** (bez podziału na ABI), eksportowany do katalogu `APK/` w projekcie oraz dodatkowo kopiowany do `~/Pobrane` (katalog można zmienić: `-Pzorza.downloadsDir=...`).
- Brak zależności własnościowych i usług Google — przygotowane pod przyszłą dystrybucję w F-Droid.

## Licencja

GPL-3.0-only — patrz [LICENSE](LICENSE).
