# Plan Lekcji

Aplikacja na Androida do błyskawicznego sprawdzania planu lekcji: **co jest teraz, ile zostało do dzwonka i co dalej** — na widgecie, w powiadomieniu i w aplikacji. Plan, zastępstwa, odwołane lekcje i frekwencję pobiera automatycznie z **Librus Synergia**.

> Aplikacja nie jest związana z Librusem ani przez niego wspierana. Korzysta z tego samego, nieoficjalnego API co aplikacja mobilna Librusa, więc zmiana po stronie Librusa może czasowo zepsuć synchronizację (ostatnio pobrany plan zostaje w telefonie).

## Funkcje

- **Widget „Teraz”**: bieżąca lekcja, sala, odliczanie do dzwonka i następna lekcja; na przerwie — co i gdzie za chwilę.
- **Widget „Lekcje dnia”**: lista lekcji z podświetloną bieżącą, odwołane przekreślone, zastępstwa oznaczone.
- **Widok dnia i tygodnia** w aplikacji: oś dnia z przerwami, duża karta „Teraz” z odliczaniem, przesuwanie palcem między dniami. Tydzień obraca się do poziomu i mieści cały plan z pełnymi nazwami (można wyłączyć w ustawieniach).
- **Frekwencja**: łączna frekwencja i z każdego przedmiotu (od najniższej), liczba nieobecności nieusprawiedliwionych i usprawiedliwionych, spóźnień i zwolnień, lista nieobecności dzień po dniu, podział na semestry i ostrzeżenie przy frekwencji poniżej 75%.
- **Oceny**: średnia ważona z każdego przedmiotu i ogólna, ostatnie oceny, propozycje i oceny śródroczne oraz roczne i szczegóły oceny (kategoria, waga, nauczyciel, komentarz). Poprawy ocen jak w Librusie w nawiasie, np. „[1 4]”; do średniej liczy się poprawa zamiast poprawionej oceny. Powiadomienie o nowej ocenie.
- **Terminarz**: sprawdziany, kartkówki i inne wpisy klasy w zakładce „Oceny” i przy lekcji w planie dnia. Powiadomienie o nowym wpisie i przypomnienie o 18:00 dzień przed sprawdzianem lub kartkówką.
- **Karta „Jutro”**: po ostatniej lekcji ekran „Dziś” pokazuje następny dzień nauki: liczbę lekcji i godziny, pierwszy przedmiot, zastępstwa i odwołane lekcje, sprawdziany i szczęśliwy numerek.
- **Kafelek w szybkich ustawieniach**: bieżąca albo najbliższa lekcja z salą; dotknięcie otwiera aplikację.
- **Kolory przedmiotów**: każdy przedmiot ma automatycznie swój kolor — ten sam w aplikacji, w tygodniu i na widgetach.
- **Synchronizacja z Librusem**: bieżący i następny tydzień planu — w dni szkolne (6–17) co ~godzinę, poza tym co ~3 godziny, w nocy wcale; frekwencja co ~2 / ~6 godzin. W tle tylko z internetem i nie przy słabej baterii; dodatkowo przy otwarciu aplikacji i zakładki „Frekwencja” (przeciągnij w dół, żeby odświeżyć od razu). Do tego **szybkie sprawdzanie zmian** w dni z lekcjami: rano co 10 minut (najwyżej półtorej godziny przed pierwszą lekcją) i 2 minuty po każdym dzwonku pobiera sam plan bieżącego tygodnia, więc zastępstwo przychodzi po kilku minutach. Można je wyłączyć w ustawieniach.
- **Powiadomienia**: o zmianach w planie (zastępstwo, odwołana lekcja, zmiana sali), przypomnienie kilka minut przed lekcją, „lekcja na żywo” z odliczaniem i paskiem postępu całego dnia. Na Androidzie 16 to Live Update — chip z odliczaniem na pasku stanu (na HyperOS 3.1 w Super Island).
- **Szczęśliwy numerek** z Librusa w nagłówku, obok czasu synchronizacji (np. „🍀 12”, a po południu „🍀 jutro 7”).
- **Rozpiska sal klasy**: aplikacja pobiera z Librusa klasę ucznia, a z tego repozytorium plik [`presets/<klasa>.json`](presets/) z salami. Sale z rozpiski pokazują się w planie, na widgetach i w powiadomieniach zamiast sal z Librusa; grupę ucznia aplikacja rozpoznaje sama z jego planu. Przy zastępstwie zostaje sala podana przez Librusa. Dla klasy bez rozpiski ustawienia pokazują „Niewspierana klasa”. Jak edytować rozpiskę: [presets/README.md](presets/README.md).
- **Wygląd**: kolory systemu, „Granat i koral” albo AMOLED (czysta czerń); płynne animacje na dzwonku.
- **Aktualizacje z GitHuba**: przy każdym wejściu aplikacja sprawdza, czy jest nowa wersja — jeśli jest, od razu pyta, czy ją pobrać i zainstalować.

Widgety przełączają się równo z dzwonkiem bez zużywania baterii: odliczanie robi systemowy zegar, a aplikacja budzi się tylko na dzwonek.

## Instalacja

1. Pobierz plik `plan-lekcji-X.Y.Z.apk` z [najnowszego wydania](../../releases/latest) na telefonie.
2. Otwórz go i zezwól przeglądarce (lub menedżerowi plików) na instalowanie aplikacji.
3. Zaloguj się — aplikacja działa tylko z kontem Librus: **e-mailem konta Librus** albo **loginem Synergii** (np. `1234567u`) i hasłem.
4. Dodaj widgety: przytrzymaj palec na ekranie głównym → Widżety → Plan Lekcji.

Gdy pojawi się nowa wersja, aplikacja zapyta o nią przy wejściu (można też sprawdzić ręcznie: Ustawienia → Aktualizacje). Przy pierwszej aktualizacji Android poprosi o jednorazową zgodę na instalowanie aplikacji przez Plan Lekcji.

## Prywatność

- Hasło trafia **tylko do Librusa**. Domyślnie nie jest zapisywane — aplikacja przechowuje jedynie token sesji, zaszyfrowany kluczem z Android Keystore; kopia zapasowa aplikacji jest wyłączona.
- **„Zapamiętaj logowanie”** (pole przy logowaniu): login i hasło są zapisywane zaszyfrowane AES-256-GCM osobnym kluczem z Android Keystore (klucz nie opuszcza telefonu). Gdy Librus zakończy sesję, aplikacja sama loguje się ponownie. Zapisane dane usuwa „Zapomnij zapisane hasło” w ustawieniach konta albo wylogowanie.
- Aplikacja łączy się wyłącznie z serwerami Librusa (plan) i GitHuba (sprawdzanie aktualizacji). Nie ma reklam ani analityki.
- Aktualizacje są podpisane tym samym kluczem co aplikacja — Android nie zainstaluje podrobionego pliku jako aktualizacji.

## Dla programistów

Kotlin, Jetpack Compose, Jetpack Glance (widgety), Room, WorkManager, OkHttp.

```
./gradlew testDebugUnitTest    # testy
./gradlew assembleDebug        # wersja testowa (pl.planlekcji.debug, obok wydanej)
./gradlew assembleRelease      # wersja do wydania (wymaga klucza podpisu)
```

Wersja debug ma osobny identyfikator (`pl.planlekcji.debug`), więc da się ją zainstalować obok wydanej. Aktualizacje z GitHuba są w niej wyłączone. Testy bez czekania na dzwonek (tylko debug):

```
adb shell am broadcast -a pl.planlekcji.debug.DEMO -n pl.planlekcji.debug/pl.planlekcji.debug.DemoReceiver
```

| Akcja | Co robi |
|---|---|
| `DEMO` | krótkie lekcje na dziś zaczynające się teraz (odliczanie, dzwonki) |
| `RESET` | z powrotem prawdziwy plan z Librusa (albo przykładowy bez logowania) |
| `NOTIFY_CHANGE` | powiadomienie o udawanych zmianach w trzech najbliższych lekcjach |
| `REMIND` | przypomnienie o najbliższej lekcji od razu |

Kroki logowania i synchronizacji trafiają do logu systemowego (`adb logcat -s Librus`) — tylko adresy, kody odpowiedzi i nazwy pól JSON, bez loginu, hasła, tokenów i ciasteczek.

Logowanie loginem Synergii idzie przez formularz strony Librusa (OAuth, client 46), a plan przychodzi z `synergia.librus.pl/gateway/api/2.0` — ten sam JSON co API dla logowania e-mailem.

### Struktura

- `domain/` — model lekcji, `ScheduleCalculator` (stan „teraz”), `ScheduleDiff` (wykrywanie zmian), `ReminderPlanner`, `AttendanceStats` (frekwencja), `SyncPolicy` (kiedy synchronizować)
- `data/` — Room, `ScheduleRepository`, `AttendanceRepository`
- `librus/` — `LibrusClient` (logowanie i API), `LibrusParser`, `PortalHtml`, zaszyfrowana sesja, `LibrusSync`
- `widget/` — widgety, alarm na najbliższy dzwonek, `WidgetRefresher` (jedno „tyknięcie” planu: widgety, powiadomienie na żywo, przypomnienia)
- `notify/` — powiadomienia, przypomnienia, ustawienia
- `sync/` — synchronizacja w tle (WorkManager)
- `update/` — sprawdzanie GitHub Releases i instalacja aktualizacji
- `ui/` — ekrany Compose

### Wydanie nowej wersji

1. Upewnij się, że testy przechodzą.
2. Utwórz tag z numerem wersji i wypchnij go:
   ```
   git tag v0.5.0
   git push origin v0.5.0
   ```
3. Workflow [Wydanie](.github/workflows/release.yml) zbuduje podpisany APK i opublikuje go w GitHub Releases. Zainstalowane aplikacje znajdą go same.

Workflow potrzebuje sekretów repozytorium: `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`. Lokalnie klucz wskazuje plik `keystore.properties` (poza gitem). **Klucza nie wolno zgubić** — bez niego zainstalowanych aplikacji nie da się już zaktualizować.

Sposób logowania do Librusa podpatrzony w otwartej aplikacji [Szkolny.eu](https://github.com/szkolny-eu/szkolny-android).

## Licencja

[MIT](LICENSE)
