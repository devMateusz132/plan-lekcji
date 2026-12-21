# Rozpiski sal

Rozpiska sal klasy leży w pliku `<klasa>/<rok>.json`, np. [`4Tc/2027.json`](4Tc/2027.json) to plan 4Tc na 2027 rok. Gdy nie ma pliku na dany rok, aplikacja bierze `<klasa>.json`, np. [`4Tc.json`](4Tc.json). Plik na nowy rok zaczyna działać 25 grudnia, w przerwie świątecznej. Wersje aplikacji do 0.10.0 znają tylko `<klasa>.json`.

Aplikacja pobiera klasę ucznia z Librusa, a potem plik z gałęzi `main`. Nowa wersja aplikacji nie jest potrzebna: zmiana zapisana na GitHubie trafia do telefonów przy najbliższym otwarciu aplikacji, w tle najpóźniej po około 3 godzinach, albo od razu po stuknięciu „Odśwież rozpiskę” w ustawieniach. GitHub może podawać starą wersję pliku jeszcze przez kilka minut po zapisaniu zmiany.

## Szybka zmiana sali

1. Otwórz plik klasy na github.com (działa też w przeglądarce w telefonie i w aplikacji GitHub).
2. Kliknij ołówek („Edit this file”).
3. Popraw salę w odpowiednim wierszu i zmień datę w `"updated"` na dzisiejszą.
4. Kliknij „Commit changes”.
5. Po kilku minutach sprawdź w zakładce **Actions**, czy workflow „CI” ma zielony znaczek. Czerwony krzyżyk oznacza błąd w pliku; jego opis jest w logu kroku „Testy i wersja debug”.

## Format

```json
{
  "class": "4Tc",
  "updated": "2026-12-03",
  "lessons": [
    { "day": "pon", "lesson": 3, "subject": "Mat.", "teacher": "Mańka", "room": "108" },
    { "day": "pon", "lesson": 5, "subject": "tworz. str. i aplik. inter.", "teacher": "Lorenc", "room": "208", "group": 1 },
    { "day": "pon", "lesson": 5, "subject": "WF", "teacher": "Stępień A", "room": "hala", "group": 2 },
    { "day": "pon", "lesson": 1, "subject": "Zajęcia dodatkowe", "name": "Zajęcia dodatkowe", "room": null }
  ]
}
```

| Pole | Znaczenie |
|---|---|
| `class` | nazwa klasy, taka sama jak nazwa folderu (albo pliku bez roku) |
| `updated` | data ostatniej zmiany (RRRR-MM-DD), pokazywana w ustawieniach |
| `day` | `pon`, `wt`, `śr`, `czw`, `pt` (albo `sob`) |
| `lesson` | numer lekcji jak w planie szkoły (1 to 8:00-8:45) |
| `subject` | przedmiot, wystarczy skrót z planu szkoły, np. `Jęz. ang.` |
| `teacher` | nazwisko nauczyciela, przy dwóch o tym samym nazwisku z inicjałem imienia, np. `Stępień A` |
| `room` | sala jako tekst, np. `"107"` albo `"f1 104 j"`; `null` oznacza lekcję bez sali |
| `group` | `1` albo `2` przy lekcjach w grupach, przy całej klasie pole pomijamy |
| `name` | opcjonalnie: nazwa pokazywana w aplikacji zamiast nazwy z Librusa |

Grupy nie trzeba nigdzie ustawiać. Plan z Librusa ma tylko lekcje danego ucznia, więc gdy w rozpisce są dwa wpisy na tę samą lekcję, aplikacja wybiera ten, którego nauczyciel i przedmiot pasują do Librusa. Gdy nie da się tego rozstrzygnąć, zostaje sala z Librusa.

## Nowa klasa

Dodaj plik `<klasa>/<rok>.json`, np. `3Ta/2027.json`, z `"class": "3Ta"`. Nazwa musi być taka jak w Librusie (numer i symbol klasy).
