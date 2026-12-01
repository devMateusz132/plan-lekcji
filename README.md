# Plan Lekcji

Aplikacja na Androida do szybkiego sprawdzania planu lekcji: co jest teraz, ile zostało do dzwonka i co jest dalej. Docelowo z widgetem i synchronizacją z Librus Synergia.

## Stan

- [x] Krok 1: logika „co jest teraz” (z testami), baza Room, przykładowy plan, ekran „Dziś”
- [x] Krok 2: widgety „Teraz” i „Lekcje dnia” (odliczanie do dzwonka, odświeżanie na granicach lekcji). Sprawdzone na telefonie z HyperOS (Android 16): przełączanie na dzwonku działa bez otwierania aplikacji.

Test widgetów bez czekania do rana (tylko wersja debug) — krótkie lekcje zaczynające się teraz, i powrót do przykładowego planu:

```
adb shell am broadcast -a pl.planlekcji.debug.DEMO -n pl.planlekcji/.debug.DemoReceiver
adb shell am broadcast -a pl.planlekcji.debug.RESET -n pl.planlekcji/.debug.DemoReceiver
adb shell am broadcast -a pl.planlekcji.debug.NOTIFY_CHANGE -n pl.planlekcji/.debug.DemoReceiver
adb shell am broadcast -a pl.planlekcji.debug.REMIND -n pl.planlekcji/.debug.DemoReceiver
```
- [x] Krok 3: logowanie i synchronizacja z Librusem (konto Librus → konto ucznia → plan na bieżący i następny tydzień; sprawdzone na prawdziwym koncie)
- [x] Krok 4: powiadomienia (zmiany w planie po synchronizacji, przypomnienie przed lekcją, lekcja na żywo z odliczaniem) i widok tygodnia; sprawdzone na telefonie. Kafelek w szybkich ustawieniach — jeszcze nie.
- [ ] Krok 5: podpisany APK do rozesłania klasie

## Uruchomienie

1. Zainstaluj [Android Studio](https://developer.android.com/studio) (zawiera Android SDK i emulator).
2. Otwórz ten folder w Android Studio i poczekaj na synchronizację Gradle.
3. Uruchom konfigurację `app` na emulatorze albo na telefonie z włączonym debugowaniem USB.

Testy logiki (bez emulatora):

```
./gradlew test
```

## Struktura

- `app/src/main/java/pl/planlekcji/domain/`: model lekcji, `ScheduleCalculator` (stan „teraz”), formatowanie czasu, przykładowy plan
- `app/src/main/java/pl/planlekcji/data/`: Room (lekcje), `ScheduleRepository`
- `app/src/main/java/pl/planlekcji/ui/`: ekran „Dziś” w Jetpack Compose
- `app/src/main/java/pl/planlekcji/librus/`: klient Librusa (`LibrusClient`), parsowanie odpowiedzi (`LibrusParser`, `PortalHtml`), zaszyfrowana sesja (`SessionStore`), synchronizacja (`LibrusSync`)
- `app/src/main/java/pl/planlekcji/sync/`: synchronizacja w tle (WorkManager, co ~6 h)
- `app/src/main/java/pl/planlekcji/notify/`: powiadomienia (`Notifications`), przypomnienia przed lekcją (`LessonReminders`), ustawienia (`SettingsStore`); wykrywanie zmian to `domain/ScheduleDiff`
- `app/src/main/java/pl/planlekcji/widget/`: widgety (Jetpack Glance), alarm na najbliższy dzwonek (`BellAlarm`), odświeżanie (`WidgetRefresher`, `RefreshReceiver`)

## Librus

Librus nie ma publicznego API — aplikacja loguje się tak jak oficjalna aplikacja mobilna (sposób podpatrzony w otwartej aplikacji Szkolny.eu), więc zmiana po stronie Librusa może zepsuć synchronizację. Wtedy zostaje ostatnio pobrany plan, a aplikacja pokazuje błąd.

- Hasło trafia tylko do Librusa i nie jest zapisywane; przechowywany jest token sesji zaszyfrowany kluczem z Android Keystore. Kopia zapasowa aplikacji jest wyłączona.
- W wersji debug kroki logowania trafiają do logu (`adb logcat -s Librus`): tylko adresy i kody odpowiedzi, bez e-maila, hasła i tokenów.

## Jak widget nadąża za czasem

- Odliczanie (`Koniec za 12:34`) to systemowy `Chronometer`, który tyka sam, bez budzenia aplikacji.
- Aplikacja ustawia jeden alarm na najbliższy dzwonek albo na północ. Po nim przerysowuje widgety i ustawia kolejny alarm.
- Alarm jest „nie budzący” (RTC): przy wyłączonym ekranie czeka, aż telefon się obudzi.
- Bez zgody „Alarmy i przypomnienia” Android może opóźnić przełączenie o kilka minut, dlatego aplikacja prosi o tę zgodę, gdy na ekranie jest widget.
