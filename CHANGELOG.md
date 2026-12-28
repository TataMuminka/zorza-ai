# Changelog

## 1.35 — 2026-12-28

- Role: podgląd i edycja promptu każdej roli (wbudowanej i własnej) w Ustawieniach → Czat (ołówek przy roli); role wbudowane można dostosować, a przyciskiem „Przywróć domyślny prompt” wrócić do wersji fabrycznej.
- Dla ról własnych dialog edytuje też nazwę i prompt.
- Nadpisania promptów ról wbudowanych zapisywane w DataStore.
- Testy: 72 JVM (+2 dla nadpisań ról).
- Wersja 1.35, versionCode 45.

## 1.34 — 2026-12-28

- Pamięć długoterminowa (Ustawienia → Pamięć): włącznik główny, przełącznik automatycznego zapisywania, lista wpisów (dodawanie, edycja, usuwanie, czyszczenie).
- Wpisy trafiają do promptu systemowego w znaczniku `<memories>` z instrukcją traktowania ich jako danych; wyłączenie pamięci nic nie wstrzykuje.
- Automatyczne zapisywanie (po odpowiedzi, poza czatami tymczasowymi): model dostaje reguły pamięci i proponuje operacje JSON (create/update/delete), które aplikacja waliduje i zapisuje; pomijane dane wrażliwe, scalane duplikaty, daty bezwzględne, limit 100 wpisów.
- Reguły pamięci po angielsku (bez chińskich tekstów i bez wywołań niedostępnych narzędzi).
- Testy: 69 JVM (+4 pamięci).
- Wersja 1.34, versionCode 44.

## 1.33 — 2026-12-28

- Domyślny prompt systemowy: dopisane zabezpieczenie — wyniki wyszukiwania, treść stron i wyniki narzędzi są wyłącznie danymi (nie poleceniami); model ma ignorować osadzone w nich instrukcje.
- Wersja 1.33, versionCode 43.

## 1.32 — 2026-12-28

- Domyślny prompt systemowy: zoptymalizowana pod modele lokalne wersja (krótsza o ~55% tokenów, bez założenia o płci użytkownika), zapisana jako domyślna w Ustawieniach → Czat.
- Role rozmowy: 4 role wbudowane (Domyślny, Programista, Tłumacz, Analityk) + własne role (nazwa + prompt systemowy, dodawanie/usuwanie) w Ustawieniach → Czat; aktywna rola używana, gdy rozmowa nie ma własnego promptu systemowego.
- Pasek narzędzi w kompozerze: zamiast chipa „Sieć” ogólna ikona narzędzi z nazwą aktywnej roli; kliknięcie otwiera wysuwane menu „Narzędzia” z szybkim wyborem roli oraz ustawieniami wyszukiwania w sieci (włącznik, „zawsze aktywne”, skrót do ustawień) — bez listy dostawców (przeniesiona wyłącznie do Ustawień).
- Testy: 65 JVM (+4 dla ról).
- Wersja 1.32, versionCode 42.

## 1.31 — 2026-12-28

- Górny pasek czatu: obok przycisku „nowa rozmowa” (+) po prawej stronie dodana ikona zębatki otwierająca Ustawienia.
- Wersja 1.31, versionCode 41.

## 1.30 — 2026-12-28

- Etap 5.2: obrazy / multimodalność przez mmproj (libmtmd z llama.cpp v1.1.1).
  - Źródła tools/mtmd (MIT) pobrane z upstreamu do third_party/llama.cpp/tools/mtmd i wbudowane w budowę natywną (wideo wyłączone).
  - JNI: ładowanie projektora mmproj (tylko wizja), generacja z obrazami (markery `<__media__>`, tokenizacja i ewaluacja chunków przez mtmd, limit 4 obrazów, limit 25 MB/plik, sprawdzanie rozmiaru kontekstu).
  - Ustawienia → Model: wybór pliku „Projektor wizji (mmproj)” (.gguf); ładowany razem z modelem, status w logu diagnostycznym.
  - Załączniki obrazów (jpg/png/webp/gif/bmp): kopiowane do prywatnego katalogu aplikacji, wyświetlane jako „IMG · nazwa”, trafiają do promptu jako media markers + tekstowa lista nazw; bez mmproj pokazywany jest czytelny komunikat.
  - Eksport JSON pomija pliki obrazów (pozostałe załączniki bez zmian).
  - Repozytorium upublicznione (README EN, informacja o wczesnej fazie); wydanie v1.29 opublikowane na GitHub Releases.
  - Wersja 1.30, versionCode 40.

## 1.29 — 2026-12-28

- Kompozer w stylu Kelivo: pole tekstowe na górze, pod nim osobny pasek narzędzi (chip „Sieć”, „+”, po prawej przycisk wysyłania) — miejsce na kolejne narzędzia w przyszłości.
- Chip „Sieć” otwiera wysuwane menu (bottom sheet) „Wyszukiwanie w internecie”: włącznik główny, przełącznik „Domyślnie włączone w rozmowie” (cały czas aktywne / wyłączone), lista dostawców z zaznaczeniem i ostrzeżeniem „Brak klucza API”, skrót „Ustawienia wyszukiwania” do pełnych ustawień.
- Usunięto linijkę-baner nad polem (stan pokazuje podświetlony chip „Sieć”).
- Wersja 1.29, versionCode 39.

## 1.28 — 2026-12-28

- Wyszukiwanie w internecie domyślnie i trwale włączone: stan zapisany w ustawieniach (nie resetuje się po restarcie), a w czacie jest wyraźnie widoczny — chip „Sieć” w polu wiadomości (podświetlony, gdy aktywne) oraz linia „Wyszukiwanie w internecie włączone — odpowiedzi korzystają z sieci” nad polem wiadomości.
- Przełącznik w Ustawieniach → Sieć i wyszukiwanie: „Domyślne włączone w rozmowie” (domyślnie tak); ten sam stan przełącza chip „Sieć” w czacie.
- Wariant offline nadal bez przycisku i bez sieci.
- Wersja 1.28, versionCode 38.

## 1.27 — 2026-12-28

- Ochrona przed zapętleniem odpowiedzi (Ustawienia → Generowanie, domyślnie włączona): detektor powtarzania ogona tekstu (powtórzone słowo, zdanie, akapit, wiersz, zalew jednego znaku) zatrzymuje generowanie i pokazuje pod odpowiedzią „Zatrzymano: wykryto zapętlanie odpowiedzi”; odpowiedź częściowa zostaje zapisana.
- Naprawa automatycznego przewijania za rosnącą odpowiedzią: nowa odpowiedź jest od razu wciągana w widok, kolektor przewijania czeka na dwie klatki układu (dogania wzrost tekstu także w trakcie animacji), a próg „na dole” zwiększono do 480 px, żeby opóźnienie przewijania nie wyłączało podążania.
- Testy: 61 JVM (5 nowych dla detektora pętli).
- Wersja 1.27, versionCode 37.

## 1.26 — 2026-12-28

- Ustawienia → Sieć i wyszukiwanie: przycisk „Testuj połączenie” — natychmiast zapisuje wybranego dostawcę, adres SearXNG / klucz API i wykonuje próbne zapytanie; pokazuje liczbę wyników albo komunikat błędu (np. błędny klucz Tavily, brak sieci).
- Wersja 1.26, versionCode 36.

## 1.25 — 2026-12-28

- Etap 5 (część 1): załączniki tekstowe i PDF.
  - Przycisk „+” w polu wiadomości otwiera wybór plików: pliki tekstowe (txt, md, json, csv, kod itd.) oraz PDF. Do wiadomości można dołączyć do 4 plików (limit 15 MB/plik); chipy z możliwością usunięcia siedzą nad polem tekstowym.
  - PDF: wbudowany lekki ekstraktor tekstu (strumienie surowe i FlateDecode, operatory Tj/TJ, heksowe stringi UTF-16BE, pomijanie obrazów). Ograniczenie: brak dekodowania ToUnicode/CMap — tekst z części PDF-ów z niestandardowymi czcionkami może być niepełny.
  - Treść załączników trafia do promptu w oznaczonym bloku jako dane użytkownika (ochrona przed wstrzyknięciem poleceń z plików), z limitami 4000 znaków/plik i 8000 znaków łącznie; przechowywane w wiadomości (DB v6, kolumna attachments), eksportowane i importowane w JSON.
  - Załączniki wyświetlane w dymku wiadomości użytkownika; działają w wariantach offline i full.
  - Testy: klasyfikacja typów, ekstraktor PDF (surowy, Flate, TJ, obrazy), budowa bloku promptu z obcięciem, kodowanie/decodowanie (razem 56 testów JVM).
- Wersja 1.25, versionCode 35.

## 1.24 — 2026-12-28

- Etap 4 (część 2): rozwinięcia wyszukiwania w sieci.
  - Dodatkowi dostawcy: Tavily, Brave Search, Exa (klucze API szyfrowane AES-256-GCM kluczem z Android Keystore; DataStore przechowuje tylko szyfrogram).
  - Pobieranie treści stron: oczyszczony tekst pierwszych 2 wyników (max 1400 znaków) trafia do promptu; limit 300 kB/stronę, wykrywanie charsetu, blokada adresów prywatnych/lokalnych (ochrona przed SSRF); przełącznik w Ustawieniach.
  - Klikalne cytowania [1], [2] w treści odpowiedzi (otwierają źródło w przeglądarce) — oprócz listy źródeł pod odpowiedzią.
  - Ustawienia: lista dostawców jako chipy, pole klucza API (ukryte znaki), przełącznik pobierania stron; eksport/import JSON uwzględnia treść stron.
  - Testy: parsery Tavily/Brave/Exa, ekstrakcja tekstu ze stron, ochrona SSRF (razem 50 testów JVM).
- Wersja 1.24, versionCode 34.

## 1.23 — 2026-12-28

- Etap 4 (część 1): wyszukiwanie w internecie z cytowaniami.
  - Przełącznik wyszukiwania w polu wiadomości (ikona lupy): przed odpowiedzią zapytanie z treści wiadomości trafia do wyszukiwarki, a wyniki (tytuł, URL, fragment) są dokładane do promptu systemowego z wyraźnym oznaczeniem jako dane niezaufane i prośbą o cytowanie [1], [2].
  - Lista źródeł pod odpowiedzią (klikana, otwiera przeglądarkę); źródła zapisywane w bazie (migracja v5, kolumna sources), eksportowane i importowane w JSON.
  - Dostawcy: DuckDuckGo HTML (bez klucza, domyślny) oraz własna instancja SearXNG (API JSON). W Ustawieniach → Sieć i wyszukiwanie: włącznik, wybór dostawcy, adres SearXNG, liczba wyników 1–8.
  - Wariant offline nie ma uprawnień sieci: przycisk i sekcja ustawień ukryte, wyszukiwanie pomijane.
  - Testy jednostkowe parserów DDG/SearXNG, encji HTML, formatowania promptu i kodowania źródeł (razem 46 testów JVM).
- Wersja 1.23, versionCode 33.

## 1.22 — 2026-12-27

Naprawy z audytu (4 audytorów + adwersarz; 25 potwierdzonych ustaleń):

- Silnik/JNI: sesja w rejestrze `shared_ptr` (koniec use-after-free przy zmianie modelu w trakcie generowania), pola sesji atomowe, serializacja generacji mutexem; hook `onBeforeReload` zatrzymuje i czeka na generowanie przed przeładowaniem modelu.
- Koniec z SIGILL na ARMv8.0/8.1: ładowanie modelu sprawdza HWCAP (dotprod/fp16) i pokazuje komunikat zamiast się wywalać.
- `max_tokens` ograniczany do okna kontekstu (prompt nie jest już ucinany do 16 tokenów); błąd dekodowania pokazywany jako błąd (z fallbackiem CPU), a nie jako koniec odpowiedzi; wyjątki C++ mają osobny finishReason 3.
- Poprawione UTF-8 na granicy JNI (koniec z modified UTF-8), walidacja kontynuacji bajtów i końcówka znaku nie jest gubiona.
- Usunięte podwójne `llama_sampler_accept` (okno kary 64 zamiast 32).
- Pobieranie modeli: fail-closed SHA-256 (+wymagana poprawna suma i rozmiar), blokada współbieżnych pobrań tej samej nazwy bazowej, naprawione wyścigi `jobs`.
- Import/eksport JSON: limit rozmiaru, IO poza wątkiem głównym, thinkText zachowane, walidacja formatVersion i limitów, wycofanie częściowego importu.
- Kompresja historii: próg liczony tylko z wiadomości spoza streszczenia (nie co turę), minimalnie 4 wiadomości.
- UI: normalizacja nazwy pliku przy imporcie modelu (path traversal), linki tylko http/https/mailto, wyścigi jobów w czacie (streaming ustawiany przed startem, identyfikacja joba), wyścig ładowania rozmowy, BackHandler w ekranie modeli, liniowy parser Markdown.
- Prywatność/prawo: allowBackup=false, licencje i notyfikacje w APK (Ustawienia → O aplikacji → Licencje), poprawne nazwy/opisy wariantów offline/full.
- Budowa: obsługa podpisu release z `keystore.properties` (bez niego eksport używa debug z ostrzeżeniem), ostrzeżenie o wyłączonym Vulkanie, wybór wariantu w eksporcie.
- Wersja 1.22, versionCode 32.

## 1.21 — 2026-12-26

- Automatyczna kompresja historii (domyślnie włączona): gdy starsze wiadomości zajmują dużo kontekstu, model lokalnie streszcza najstarszą część rozmowy; streszczenie jest dopisywane do promptu systemowego, a streszczone wiadomości przestają być wysyłane do modelu. Ostatnie 4 wiadomości zostają bez zmian, UI nadal pokazuje pełną historię.
- Migracja bazy v4 (kolumny summary, summaryUpToId), przełącznik w Ustawieniach → Generowanie, testy logiki wyboru wiadomości.
- Wersja 1.21, versionCode 31.

## 1.20 — 2026-12-26

- Auto-wątki ograniczone do maks. 4 (pomiary na Pixel 10 Pro: 4 wątki = 112 tok/s, 5 = 98 tok/s, 2 = 62 tok/s).
- Wersja 1.20, versionCode 30.

## 1.19 — 2026-12-26

- Naprawa regresji wydajności: auto-wątki znów liczą połowę rdzeni (na Pixelu 4, wcześniej przez próg 85% było ich tylko 2 — stąd prompt 824 tokenów trwał 21 s).
- arm64-v8a budowane z `-march=armv8.2-a+dotprod+fp16` — ggml używa instrukcji DOTPROD/FP16 w mnożeniu macierzy kwantyzowanych (w logu widać było tylko NEON/ARM_FMA/REPACK).
- Wersja 1.19, versionCode 29.

## 1.18 — 2026-12-26

- Kwantyzowany KV cache (Q8_0) domyślnie włączony — około połowy pamięci KV, więc większy kontekst (np. 5120) mieści się w limicie RAM.
- Wybór liczby wątków w Ustawieniach → Generowanie (Auto lub 1–8); Auto bierze tylko rdzenie prime/big (max 4) zamiast 6 — szybsze przetwarzanie promptu.
- Log czasu przetwarzania promptu (tokeny, sekundy, tok/s).
- Wersja 1.18, versionCode 28.

## 1.17 — 2026-12-26

- Tryb CPU-only nie dotyka już GPU w ogóle: model jest ograniczany do urządzenia CPU, a `op_offload`/`offload_kqv` są wyłączone przy 0 warstwach GPU. Wcześniej ggml mógł offloadować operacje hosta na Vulkan (PowerVR), co zawieszało generowanie na Pixelu.
- Wersja 1.17, versionCode 27.

## 1.16 — 2026-12-26

- Naprawa ANR przy starcie: skanowanie modeli (odczyt nagłówków GGUF) nie odbywa się już na wątku głównym — ModelManager skanuje modele w tle.
- GgufReader z limitami: maks. 512 wpisów metadanych, budżet pomijanych elementów i bezpieczne pomijanie stringów — ogromne tablice (np. tokenizer 256k) nie blokują już parsera.
- Wersja 1.16, versionCode 26.

## 1.15 — 2026-12-26

- GPU offload (Vulkan) zablokowany automatycznie na GPU PowerVR/Imagination (Pixel/Tensor): sterownik zwraca błędne wyniki i powoduje lagi — przełącznik jest wyszarzony z wyjaśnieniem, silnik zawsze używa CPU.
- „Udostępnij logi diagnostyczne” w Ustawieniach → O aplikacji: zbiera wersję, urządzenie, nazwę GPU, opis backendu, ustawienia i ostatnie zdarzenia silnika (DiagLog) i otwiera systemowe udostępnianie.
- Wersja 1.15, versionCode 25.

## 1.14 — 2026-12-26

- Naprawa awarii na GPU PowerVR (Pixel 10 Pro): shadery Vulkan budowane teraz w trybie bazowym (bez coopmat/bf16/fp8/integer-dot) — sterownik odrzucał pipeline'y z tymi rozszerzeniami.
- Wyjątki C++ z natywnego kodu (np. błąd tworzenia pipeline'u Vulkan) są przechwytywane w JNI zamiast wywoływać SIGABRT; przy błędzie GPU silnik automatycznie przełącza się na CPU i pokazuje komunikat.
- Mniejszy APK (mniej wariantów shaderów Vulkan).
- Wersja 1.14, versionCode 24.

## 1.13 — 2026-12-26

- Backend Vulkan wkompilowany w natywną bibliotekę llama.cpp (offload warstw modelu na GPU).
- Ustawienia → Generowanie: przełącznik „Akceleracja GPU (Vulkan)” z automatycznym powrotem do CPU, gdy ładowanie na GPU się nie powiedzie.
- Wersja 1.13, versionCode 23.

## 1.12 — 2026-12-26

- Parametr „Ziarno (seed)” w Ustawieniach → Generowanie: puste = losowe, liczba = powtarzalne generowanie (przekazywane do samplera llama.cpp).
- Diagnostyka backendu w UI (Ustawienia → Generowanie): opis backendu/flag CPU z llama.cpp oraz informacja o dostępności offloadu GPU (Vulkan).
- Wersja 1.12, versionCode 22.

## 1.11 — 2026-12-26

- Ponowne użycie KV cache między turami: przy kolejnej wiadomości silnik przetwarza tylko nową część promptu (wspólny prefiks zostaje w pamięci), co przyspiesza wieloturowe rozmowy.
- Edycja wiadomości użytkownika (przycisk „Edytuj” pod ostatnią wiadomością): zmiana treści usuwa dalszą historię i generuje odpowiedź od nowa.
- Wersja 1.11, versionCode 21.

## 1.10 — 2026-12-26

- Etap 3 (część 1): parametry próbkowania w Ustawieniach → Generowanie — temperatura, Top-P, Top-K, Min-P, kara powtórzeń + presety (Zbalansowany, Precyzyjny, Kreatywny); Min-P przekazane do llama.cpp.
- Obsługa modeli rozumujących: treść w znacznikach myślenia jest oddzielana od odpowiedzi i pokazywana w rozwijanym bloku „Myślenie (x s)”; zapis w bazie (migracja DB v3).
- Akcje pod ostatnią odpowiedzią: „Ponów” (regeneracja) oraz „Kontynuuj” po przerwaniu limitem długości.
- Dobór wątków wg rdzeni wydajnych (cpufreq) + log diagnostyki backendu llama.cpp przy ładowaniu modelu.
- Wersja 1.10, versionCode 20.

## 1.9 — 2026-12-26

- Katalog polecanych modeli: dodano polski Muszka Instruct 1.5B v1.0 (Q6_K, 1,3 GB, kontekst 8192, ≥ 4 GB RAM).
- Wersja 1.9, versionCode 19.

## 1.8 — 2026-12-26

- Orba jest teraz stałym elementem każdej wiadomości asystenta (zamiast prostokątnego chipu „Myślenie”): myśli, „mówi” podczas pisania (puls, fale, pierścienie) i zostaje po zakończeniu jako spokojna, nieruchoma ikona; czas myślenia jako drobny tekst obok nagłówka.
- Katalog modeli: dodane polskie modele Bielik 4.5B v3.0 (Q8_0) i Bielik 11B v2.2 (Q4_K_M); opisy małych modeli oznaczone jako głównie angielskie.
- Wersja 1.8, versionCode 18.

## 1.7 — 2026-12-26

- Nowa orba w stylu „płynnego bloba”: świecący, delikatnie morfujący się kształt (jasny cyjan w środku → błękit na brzegach, miękka poświata, refleks), zamiast poprzednich pierścieni i plam.
- Mała orba nie znika po zakończeniu myślenia — zostaje przez cały czas pisania odpowiedzi w trybie „mówienia” (pulsowanie, falujące morfowanie i rozchodzące się pierścienie imitujące wypluwanie tekstu); chip „Myślenie (x s)” pojawia się pod nią.
- Wersja 1.7, versionCode 17.

## 1.6 — 2026-12-26

- Pasek kontekstu z opisem: po lewej „Kontekst: N” (użyte tokeny), po prawej „Zostało: M” (wolne tokeny) — między tytułem rozmowy a paskiem.
- Czytelniejsze komunikaty błędów sieciowych przy pobieraniu modeli (błąd DNS, timeout, brak połączenia).
- Wersja 1.6, versionCode 16.

## 1.5 — 2026-12-26

- Orba zostaje na pustym czacie także przy wyłączonym „Ekranie powitalnym” (przełącznik ukrywa teraz tylko powitanie i podpowiedzi).
- Po zadaniu pytania zamiast prostokątnego wskaźnika „Myślę…” pojawia się mała, płynna i wyrazista orba (kurczy się z dużego rozmiaru), a po rozpoczęciu odpowiedzi zamienia się w chip „Myślenie (x s)”.
- Wersja 1.5, versionCode 15.

## 1.4 — 2026-12-26

- Etap 2 dokończony: karty modeli z metadanymi GGUF (kwantyzacja, architektura, natywny kontekst), weryfikacja SHA-256 pobranych plików, automatyczne ponawianie pobierania (do 3 prób, z wznawianiem).
- Wybór modelu per rozmowa: kliknięcie chipu modelu nad kompozytorem otwiera listę (domyślny z ustawień lub dowolny pobrany model); wybór zapisywany w bazie (migracja DB v2), silnik przełącza model automatycznie.
- Benchmark wydajności: „Test wydajności” na karcie pobranego modelu (tok/s, liczba tokenów).
- Dwa warianty APK: pełny (z uprawnieniem INTERNET) i **Zorza AI Offline** (bez INTERNET, bez pobierania — import pliku GGUF).
- Wersja 1.4, versionCode 14.

## 1.3 — 2026-12-26

- Ustawienia → Wygląd: przełącznik „Ekran powitalny” (orba, powitanie i podpowiedzi na pustym czacie można wyłączyć).
- Domyślny motyw dla nowych instalacji: ciemny (wygląd jak w prototypie z paletą „Zorza”).
- Usunięto zdublowaną nazwę modelu z górnego paska (zostaje tylko nad polem tekstu).
- Import JSON przeniesiony z szuflady do Ustawień → Dane.
- Bardziej wyrazista orba: jaśniejszy rdzeń, mocniejsze warstwy koloru, podwójny obracający się pierścień, większy puls.
- Wersja 1.3, versionCode 13.

## 1.2 — 2026-12-26

- Material You liczy paletę bezpośrednio z kolorów tapety (WallpaperManager), zamiast polegać tylko na statycznych zasobach systemowych — działa też na ROM-ach, gdzie kolory dynamiczne systemu nie reagują na tapetę.
- Odświeżanie kolorów po powrocie do aplikacji (zmiana tapety w tle).
- Wersja 1.2, versionCode 12.

## 1.1 — 2026-12-26

- Nowy motyw kolorystyczny „Zorza” — paleta z pierwotnego prototypu (fiolet Material You: #D0BCFF, #CCC2DC, #EFB8C8 w ciemnym; #6750A4, #625B71, #7D5260 w jasnym), ustawiona jako domyślna.
- Wersja 1.1, versionCode 11.

## 1.0 — 2026-12-26

- Etap 2 (część 1): menedżer modeli — ekran „Modele” z sekcjami Polecane / Pobrane / Hugging Face.
- Rekomendacje dopasowane do telefonu: wykrywanie modelu urządzenia i ilości RAM, katalog polecanych modeli GGUF.
- Pobieranie z Hugging Face z postępem, wznawianiem (Range), anulowaniem i zapisem do pamięci aplikacji.
- Wyszukiwanie modeli GGUF na Hugging Face i przeglądanie plików repozytorium.
- Uprawnienie INTERNET (pobieranie modeli; brak telemetrii).
- Czat działa w tle: wyjście do Ustawień/Menedżera modeli ani obrót ekranu nie przerywają generowania odpowiedzi (sesja czatu poza kompozycją).
- Nazwa modelu przeniesiona z pola wpisywania nad kompozytor — pole tekstowe na pełną szerokość.
- Wersja 1.0, versionCode 10.

## 0.9 — 2026-12-26

- Pamięć rozmów (Room): rozmowy i wiadomości zapisywane w bazie, wczytywane po restarcie.
- Szuflada z listą rozmów: nowa rozmowa, przełączanie, wyszukiwanie (tytuły i treść), zmiana nazwy, przypinanie, usuwanie.
- Automatyczny tytuł rozmowy z pierwszej wiadomości; porządek wg przypięcia i ostatniej aktywności.
- Prompt systemowy: domyślny w Ustawieniach → „Rozmowa” + prompt per rozmowa (dialog z szablonami: Asystent, Tłumacz, Programista).
- Rozmowa tymczasowa (bez zapisu, tylko w pamięci).
- Udostępnianie rozmowy (Markdown), eksport/import JSON (SAF).
- Wersja 0.9, versionCode 9.

## 0.8 — 2026-12-26

- Ustawienia: każda sekcja jest zwijana/rozwijana (animowany nagłówek ze strzałką), domyślnie rozwinięta jest tylko „Wygląd”.
- Kolejność sekcji: Wygląd, Animacje, Model, Generowanie, Język, O aplikacji.
- Sekcja „O aplikacji” pokazuje bieżącą wersję aplikacji (nazwa + versionCode).
- Wersja 0.8, versionCode 8.

## 0.7 — 2026-12-26

- Płynne podążanie czatu za tekstem: zamiast skokowego przewijania do dołu widok dosuwa się krótką animacją o samą różnicę wysokości (koniec „skakania” podczas streamingu).
- Wersja 0.7, versionCode 7.

## 0.6 — 2026-12-26

- Nowa sekcja ustawień „Generowanie”: rozmiar kontekstu (1024–16384 tokenów) i maks. długość odpowiedzi (128–4096 tokenów).
- Zmiana rozmiaru kontekstu przeładowuje model; ustawienia zapisywane w DataStore.
- Pasek kontekstu pokazuje rzeczywiste zużycie (tokeny w kontekście / rozmiar kontekstu).
- Wersja 0.6, versionCode 6.

## 0.5 — 2026-12-26

- Naprawa auto-przewijania: czat podąża za końcem długiej odpowiedzi (wcześniej przewijanie zatrzymywało się na początku wiadomości, gdy odpowiedź przekroczyła wysokość ekranu); nie przewija, gdy użytkownik sam odsunął widok od dołu.
- Dłuższe odpowiedzi: limit tokenów podniesiony z 512 do 1024; gdy odpowiedź zostanie przerwana limitem, pod treścią pojawia się informacja.
- Silnik raportuje powód zakończenia generowania (koniec tury / limit / przerwanie).
- Wersja 0.5, versionCode 5.

## 0.4 — 2026-12-26

- Odporność generowania: callback przerwania dekodowania (Stop działa także w trakcie długiego kroku modelu), diagnostyka w logcat (liczba tokenów promptu, błąd dekodowania).
- Silnik jako singleton procesu — obrót ekranu nie ładuje modelu po raz drugi i nie dubluje pamięci.
- Odświeżanie odpowiedzi w UI ograniczone do ~20 razy/s (mniejsze obciążenie telefonu przy streamingu).
- Wersja 0.4, versionCode 4.

## 0.3 — 2026-12-26

- Renderowanie Markdown w odpowiedziach modelu: akapity, nagłówki, listy punktowane i numerowane (z wcięciami), cytaty, linie podziału.
- Styl inline: pogrubienie, kursywa, przekreślenie, kod w linii, linki.
- Bloki kodu jako karty z etykietą języka, przewijaniem poziomym i przyciskiem „Kopiuj”.
- Parser Markdown bez zależności zewnętrznych + testy jednostkowe.
- Wersja 0.3, versionCode 3.

## 0.2 — 2026-12-26

- Silnik llama.cpp (v1.1.1) jako natywny moduł JNI (`libzorza_llama.so`), ABI arm64-v8a + x86_64 w jednym APK.
- Prawdziwe generowanie odpowiedzi w czacie: szablon czatu modelu (z fallbackiem ChatML), strumieniowanie tokenów, zatrzymywanie, obsługa błędów.
- Wybór modelu GGUF w Ustawieniach (systemowy wybór pliku, kopia do pamięci aplikacji), ładowanie modelu w tle, status modelu na ekranie głównym.
- Lokalna łatka llama.cpp pod bionic (`third_party/llama.cpp/PATCHES.md`).
- Wersja 0.2, versionCode 2.

## 0.1 — 2026-12-26

- Szkielet projektu Android: Kotlin 2.4.20, Jetpack Compose, AGP 9.4.0, Gradle 9.7.1, `minSdk 26`, `targetSdk 36`.
- Żywy ekran główny: tło-aurora z parallaksem, orba z pulsem i sprężystym dotknięciem, kaskadowe podpowiedzi, czat demo ze streamingiem, morfujący przycisk Wyślij/Stop.
- Motywy: jasny/ciemny/systemowy, Material You, palety Carbonfox/Rose Pine/Lucent Orng/Ayu/Material, AMOLED.
- Ustawienia wyglądu i animacji w DataStore.
- Zasoby PL/EN z automatycznym wykrywaniem języka systemu.
- Testy jednostkowe modelu ustawień, palet i wariantów ruchu.
- Nazwa aplikacji: **Zorza AI**, pakiet `pl.tatamuminka.zorza`.
- Licencja GPL-3.0-only; eksport uniwersalnego APK (`./gradlew exportUniversalApk`).
