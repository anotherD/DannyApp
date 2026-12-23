# 📱 Fachkonzept: Turnier-UI, Simulation & Ranglisten-Ansicht

Dieses Dokument beschreibt die Benutzeroberfläche und den Interaktions-Flow für den Saisonkalender, den Turnierverlauf, die Ranglisten sowie die Spieler-Konfiguration in der **Walk-On App**.

---

## 🧭 1. Navigation & Einstieg aus der Karriere-Ansicht

* **Zentraler Navigationsbaum (`AppScreen`):** Alle App-Screens sind hierarchisch in `AppScreen` definiert. Der Toolbar-Pfeil oben links folgt immer der festen Eltern-Beziehung (`parent` mit `CLEAR_TOP`), während die System-Zurück-Geste/Taste chronologisch arbeitet. In den Einstellungen (`SettingsActivity`, `SettingsPlayersActivity`) ist das Zahnrad-Icon ausgeblendet, um Endlos-Schleifen zu verhindern.
* **Top-Bar & Breadcrumbs:** Jede Unterseite zeigt als Titel den gewählten Bereich (z. B. `Saisonkalender`, `Turnieransicht`, `Ranglisten`) und als Subtitel den automatischen Breadcrumb-Pfad aus `AppScreen` (z. B. `Karrieren > <Karrierename> (Saison X)` bzw. mit Kalender-Icon in der Turnieransicht).
* **Karrieren-Kacheln & Übersicht:** Zeigen Karrierename, aktuelle Saison, Level, Profilname sowie Spielername inklusive Landesflagge. Über das Kontextmenü (Long-Press) lassen sich bestehende Karrieren umbenennen oder löschen.
* **Eigenständige Seiten aus der Karriere-Ansicht (`CareerDetailActivity`):**
    1. **Karriere-Übersicht (`CareerDetailActivity`):** Kompakte Karriere-Infos, klickbare Anzeige der eigenen Positionen und Preisgelder in allen 4 Ranglisten (`OOM`, `PT OOM`, `PC OOM`, `ET OOM`), Schnellzugriffs-Kacheln rechts daneben (oben: Saisonkalender, unten: Statistiken) sowie Direktzugriff auf das aktuelle oder nächste Turnier. Ist in den Einstellungen die Option **„Schnelle Turniersteuerung“** (`showNextMatchCard`, Standard: aus) aktiviert, erscheint an der aktiven bzw. nächsten Turnier-Kachel direkt der aktuelle Fortschritts-Button (`TournamentAdvanceAction`: *Turnier starten*, *CPU simulieren*, *Match starten* / *Match fortsetzen* samt eingebetteter Match-Kachel, *Nächste Runde*, *Turnier abschließen*). Sind alle Turniere der Saison beendet, erscheint stattdessen der Hinweis *„Alle Turniere wurden gespielt, die Saison ist beendet“* mit dem Button **„Saison beenden“**.
    2. **Saisonabschluss (`SeasonSummaryActivity`):** Vollbild-Zusammenfassung der abgelaufenen Saison (persönliche Bilanz und Saison-Highlights) mit dem Button **„Nächste Saison (X) starten“**, der vor dem Saisonwechsel einen Dialog zur optionalen Anpassung des Karriere-Levels öffnet.
    3. **Saisonkalender (`SeasonCalendarActivity`):** Chronologische Übersicht aller Turniere der aktiven Saison (ebenfalls mit direkter Schneller Turniersteuerung, sofern in den Einstellungen aktiviert).
    4. **Ranglisten (`OrderOfMeritActivity`):** Auswahl der 4 dynamischen Ranglisten (`OOM`, `PT OOM`, `PC OOM`, `ET OOM`) mit direkter Vorauswahl beim Klick aus der Karriere-Übersicht.

---

## 📅 2. Saisonkalender

* **Anzeige:** Chronologische Liste aller Saisonturniere mit Turniernummer, Name, lokalisiertem Turniertyp-Badge, Status-Badge und Austragungsort (Landesflagge + Stadtname).
* **Fokus & Hervorhebung:** Das aktive oder nächste geplante Turnier ist optisch hervorgehoben. Beim Öffnen scrollt die Liste automatisch zu diesem Turnier.
* **Strikte Turnier-Sperre (Sequenzieller Ablauf):** Es darf immer nur ein Turnier gleichzeitig aktiv sein. Ein neues Turnier kann erst gestartet werden, wenn das vorherige abgeschlossen ist.
* **Status-Zustände:**
    * **Abgeschlossen:** Zeigt bei Einzelsieger-Turnieren den Turniersieger an. Bei Multi-Sieger-Qualifiern (`QUALIFIER_ET`, `QUALIFIER_GRAND_SLAM`, `QUALIFIER_WM`, `QUALIFIER_WORLD_MASTERS`) steht im Kalender nur *„Abgeschlossen“* ohne Einzel-Pokal und ohne Gewinnerliste (diese wird erst im Turnier-Rückblick gezeigt).
    * **Aktiv:** Zeigt die aktuell laufende Turnierrunde an.
    * **Geplant:** Das nächste anstehende Turnier bietet den Button **„Turnier starten“** einheitlich in der Turnier-Hero-Box (entfällt in der Kalender-Kachel).
* **Debug-Funktion:** Bei aktiviertem Debug-Modus (`debugMode == true`) steht an jedem nicht abgeschlossenen Turnier ein kompakter Fast-Forward-Button (`⏩`) zur Verfügung, der alle offenen Turniere der Saison chronologisch bis einschließlich zum gewählten Turnier mit Fortschritts-Overlay durchsimuliert.

---

## 🎯 3. Turnieransicht & Match-Steuerung

### 3.1 Die 3 Zustände der Turnieransicht

1. **Vorschau-Modus (Geplantes Turnier):**
    * Zeigt Turnierkopfzeile, Gesamtpreisgeld sowie ein Info-Icon für den Turnier-Info-Dialog.
    * Ist es das nächste anstehende Turnier, kann es über den einheitlichen **„Turnier starten“**-Button in der Turnier-Hero-Box gestartet werden.
2. **Aktiver Turnier-Modus (Laufendes Turnier):**
    * **Farbliche Akzentuierung:** Die obere Steuerungskarte ist je nach Turniertyp (Major, Major-Qualifier, European Tour, ET-Qualifier, Players Championship) farblich abgesetzt.
    * **Runden-Navigation & Grand Slam:** Gemeinsamer Inhaltsbereich (`layoutTournamentContent`) für aktiven Modus und Rückblick. Horizontale Runden-Pillen (`8dp` Eckenradius, Hintergrund kodiert nach *Abgeschlossen*, *Aktiv* und *Ausstehend*, aktive Auswahl mit weißem `2dp`-Rahmen und automatischer mittiger Zentrierung) sowie horizontale Wischgesten (Swipe links/rechts). Beim **Grand Slam of Darts** erscheint in der Gruppenphase eine 2-zeilige Gruppen-Auswahl (`A–H` oben, `I–P` unten, je 8 gleich breite Pillen mit weißem Auswahlrahmen) sowie direkt darunter die vergrößerte **Gruppentabelle** oberhalb der 3 Gruppen-Matches.
    * **Vorab-Turnierbaum vs. Freie Auslosung:**
        * Turniere mit festem Turnierbaum zeigen alle Runden vorab an und tragen feststehende Sieger sowie gesetzte Einsteiger (z. B. Top 16 OOM in Runde 2 der European Tour oder Freilos-Spieler in Runde 1 der Qualifier) direkt ein.
        * Bei Turnieren mit offener Runden-Auslosung (`UK Open` und `European Open`) zeigen noch nicht ausgeloste Folgerunden einen Hinweis auf den Auslosungszeitpunkt samt Liste der bereits qualifizierten Einsteiger.
    * **Match-Karten, Match-Nummerierung & Drei-Stufen-Namenskürzung:** Jedes Match trägt eine eindeutige Kennung mit Runden-Präfix (z. B. `#L64-1`, in Gruppen z. B. `Gruppe A • #GRP-1`). Zeigen Setzlisten-Nummer, Landesflagge, Spielername und Spielstand. Passt ein Name nicht vollständig, wird zuerst der Vorname abgekürzt (`M.van Gerwen`) und bei weiterem Platzmangel nur der Namensteil gekürzt (`M.van Ger...`), damit Setzlisten-Nummern und Flaggen niemals abgeschnitten werden.
    * **Match-Statistik-Dialog (`MatchStatsDialog`):** Ein Klick auf ein abgeschlossenes, reguläres Match (ausgenommen Freilose) in der Rundenliste oder im Turnierbaum öffnet den scrollbaren 5-Kachel-Statistik-Dialog (*Übersicht*, *Ergebnis & Legs*, *Averages*, *Scoring*, *Checkouts*).
    * **Turnier-Info-Dialog (Über das Info-Icon in allen 3 Modi erreichbar):**
        * **Tab 1 – Preisgelder & Distanzen:** Zeigt Gesamtpreisgeld, Runden-Preisgelder, Match-Distanzen sowie turnierspezifische Ranglisten-Ausnahmen (z. B. £0 bei Auftaktniederlage gesetzter Spieler auf der European Tour bzw. £0 in Runde 1 bei PC/UK Open/European Open).
        * **Tab 2 – Teilnehmer:** Zeigt Qualifikationsregeln, alle qualifizierten Teilnehmer gruppiert nach Qualifikationsweg samt Setzposition sowie einen Hinweis, ob das Teilnehmerfeld noch vorläufig oder bereits eingefroren ist (inkl. offener Qualifier-Plätze).
    * **Simulations-Sperre, Vollbild-Lade-Overlay & Batch-Simulation:** Während aktiver Runden- oder Turniersimulationen blockiert ein Vollbild-Lade-Overlay (`include_loading_overlay.xml` / `UIHelper.bindLoadingOverlay`) die Eingabe und Zurück-Navigation mit einem pulsierenden App-Emblem (`ic_launcher_foreground`). Im regulären Spielbetrieb zeigt das Overlay *„Andere Matches laufen…“* samt einzeiligem Live-Ergebnis-Ticker der simulierten CPU-Partien (`CompleteMatchUseCase.simulateAllOpenCpuMatches` wertet Partien gebündelt im Speicher aus und schreibt sie gesammelt in Room, während UI-Neuberechnungen des Saisonkalenders pausieren); bei Debug-Schnellsimulationen wird der Fortschritt ohne Ticker-Overhead angezeigt.
3. **Rückblick-Modus (Abgeschlossenes Turnier):**
    * Zeigt oben die Zusammenfassungskarte (`cardReviewSummary`) mit Turniersieger (bzw. Qualifier-Gewinnern), eigener erreichter Runde und gewonnenem Preisgeld.
    * Nutzt darunter denselben gemeinsamen Inhaltsbereich (`layoutTournamentContent`) wie der aktive Modus (inkl. Runden-Pillen, Grand-Slam-Gruppenauswahl in 2x8er-Reihen + Gruppentabelle sowie Qualifier-Board-Filter im Turnierbaum), jedoch vollständig schreibgeschützt (`read-only`).

### 3.2 Simulations-Steuerung, Settings & Button-Matrix (Single Source of Truth)

In der aktiven Runde führt ein einzelner primärer Fortschritts-Button (`TournamentAdvanceAction`) schrittweise durch **`CPU simulieren`** (bis zum nächsten User-Match) ➔ **`Match starten`** ➔ **`Nächste Runde`** / **`Turnier abschließen`**, ergänzt um den kompakten Fast-Forward-Button (`btnSimulateComplete`) im Debug-Modus. Vorzeitige User-Matches sind bis zu ihrem Aufruf gesperrt. Bei aktivierter Einstellung **„Schnelle Turniersteuerung“** (`showNextMatchCard == true`) steht dieselbe Fortschrittssteuerung samt Match-Kachel auch direkt in der Karriere-Übersicht und im Saisonkalender bereit.

Jeder Simulations-Button hängt an genau einer Einstellung in `SettingsManager`:

| Button / Aktion                                                                                                                     | Ort                                                                            | Abhängiges Setting                                           | Sichtbarkeits- & Aktivierungsbedingung                                                                                                                                              |
|:------------------------------------------------------------------------------------------------------------------------------------|:-------------------------------------------------------------------------------|:-------------------------------------------------------------|:------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **Primärer Fortschritts-Button** (`Turnier starten` / `CPU simulieren` / `Match starten` / `Nächste Runde` / `Turnier abschließen`) | Turnier-Hero-Box (und Turnier-Kachel bei aktiver *Schneller Turniersteuerung*) | `autoSimulateCpu` / `autoAdvanceRound` / `showNextMatchCard` | Führt schrittweise durch `Turnier starten` -> `CPU simulieren` -> `Match starten` -> `Nächste Runde` / `Turnier abschließen`. Vorzeitige User-Matches sind bis zum Aufruf gesperrt. |
| **`Turnier simulieren`**                                                                                                            | Turnieransicht (Aktiv)                                                         | `debugMode`                                                  | Sichtbar nur im Debug-Modus (`debugMode == true`). Simuliert das komplette Turnier inkl. User-Matches bis zum Ende.                                                                 |
| **`⏩` (Bis hier simulieren)**                                                                                                      | Saisonkalender & Übersicht                                                     | `debugMode`                                                  | Sichtbar nur im Debug-Modus (`debugMode == true`) bei noch nicht abgeschlossenen Turnieren (`status != COMPLETED`).                                                                 |
| **`Sieger festlegen (Sieg/Niederlage)`**                                                                                            | User-Match-Dialog                                                              | `debugMode`                                                  | Sichtbar nur im Debug-Modus (`debugMode == true`).                                                                                                                                  |
| **`Turnier starten`**                                                                                                               | Turnier-Hero-Box (Vorschau)                                                    | —                                                            | Einheitlich in der Turnier-Hero-Box beim nächsten geplanten Turnier (`isNextPlanned == true`) platziert (entfällt in Kalender-Kacheln).                                             |

**Trigger-Zeitpunkte für automatische Abläufe (Domain-Layer `TournamentProgressionUseCase`):**
* **`autoSimulateCpu == true`:** Löst die Simulation aller offenen CPU-Matches der aktuellen Runde automatisch aus:
  1. Unmittelbar nach dem **Start eines Turniers** (egal ob aus Kalender, Übersicht oder Vorschau gestartet).
  2. Unmittelbar nach jedem **Rundenwechsel** (egal ob manuell per Button oder über `autoAdvanceRound`).
  3. Unmittelbar beim **Zurückkehren aus den Einstellungen** (`onResume`), falls `autoSimulateCpu` nachträglich eingeschaltet wurde.
* **`autoAdvanceRound == true`:** Schaltet automatisch in die nächste Runde weiter (bzw. schließt das Turnier nach dem Finale ab), sobald alle Matches einer Runde abgeschlossen sind – ebenfalls auch beim Zurückkehren aus den Einstellungen (`onResume`), falls das Setting nachträglich aktiviert wurde.

### 3.3 Turnierbaum-Ansicht (Bracket View) & Schwebe-Buttons
* **Schwebe-Buttons unten:** Im aktiven Modus und im Rückblick ermöglichen zwei runde Buttons das Zentrieren auf das eigene Match in der aktuellen Runde (deaktiviert/ausgegraut, falls der User in dieser Runde nicht spielt) sowie das Umschalten zwischen **Rundenliste** und **Turnierbaum**.
* **Turnierbaum & Layout-Regeln:**
    * Zeigt alle Runden nebeneinander mit synchronem vertikalem Scrollen, Verbindungslinien (mit Hervorhebung eigener Siege) und kompakten Matchkacheln.
    * **Header-Runden-Pillen:** Einheitliche Pillen (`8dp` Eckenradius, `2dp` weißer Rahmen bei Auswahl, `1dp` dunkler Rahmen unselektiert), die sich beim Tippen oder horizontalen Wischen flüssig in der Bildschirmmitte zentrieren.
    * **1:1-Vorrunden-Ausrichtung (`QUAL_PRELIM` → `QUAL_R1`, European Tour `L48` → `L32`):** Vorrunden-Kacheln stehen unabhängig von der fokussierten Runde immer exakt auf derselben vertikalen Höhe links vor ihrem zugehörigen Ziel-Match in der Folgerunde (gerade 1:1-Verbindungslinie, Lücken zwischen nicht belegten Runde-1-Matches bleiben erhalten, kein vertikales Springen beim Rundenwechsel).
    * **Grand Slam of Darts (Gruppenphase → K.o.-Runde):** In der Gruppenphase werden die 16 Gruppentabellen (`A–P`) angezeigt; je zwei benachbarte Gruppen (`A+B`, `C+D`, …, `O+P`) führen mit 2:1-Verbindungslinien zu ihrem Achtelfinal-Match (`L16`).
    * **Offene Auslosungen (`UK Open` & `European Open`):** Solange die Folgerunde noch nicht ausgelost ist, wird eine Info-Karte angezeigt; sobald die Paarungen gelost wurden, ordnet die Turnierbaum-Ansicht alle vorherigen Runden rückwärts passend zu den ausgelosten Ziel-Matches an, sodass alle 1:1- und 2:1-Verbindungslinien kreuzungsfrei verlaufen.
* **Sonderformate:** Im Grand Slam of Darts werden in der Gruppenphase kompakte Gruppentabellen mit dem Gruppennamen als vertikalem Streifen links sowie einem gemeinsamen Spaltenkopf (`Sp`, `Diff`, `Pkt`) oberhalb der Gruppen-Spalte angezeigt; bei Qualifiern lassen sich einzelne Boards (`Board 1..K` oder `Alle`) über einheitlich gestylte, mittig zentrierte Filter-Pillen filtern.

---

## 🏆 4. Ranglisten-Ansicht

* **Auswahl & Wischgeste:** 4 Filter-Pillen für *Order of Merit (OOM)*, *Pro Tour (PT OOM)*, *Players Championship (PC OOM)* und *European Tour (ET OOM)* sowie horizontales Durchwischen (`ViewPager2`) zwischen allen 4 Ranglisten. Die aktive Pille wird mit einem weißen `2dp`-Rahmen markiert und automatisch mittig zentriert.
* **Darstellung:** Liste mit Rang, Landesflagge, Spielername und Preisgeld. Die Zeile des Users ist farblich hervorgehoben.
* **Spieler-Detail-Dialog (`OomPlayerDetailDialog`):** Ein Klick auf eine Spielerkachel öffnet einen Info-Dialog mit den gewerteten Turnierergebnissen des Spielers für die aktuell ausgewählte Rangliste (`GetOrderOfMeritUseCase.getPlayerBreakdown`), chronologisch absteigend gruppiert nach Saison (`Saison <X>`). Zwei optionale Filter-Chips (*„Qualifier“* und *„Kein Preisgeld“*, standardmäßig deaktiviert) erlauben das Einblenden von £0- und Qualifikationsergebnissen.
* **Sticky-User-Karte:** Scrollt der User aus dem sichtbaren Bereich heraus, erscheint oben bzw. unten direkt in der jeweiligen Rangliste eine schwebende Karte mit seiner aktuellen Platzierung. Ein Klick darauf scrollt direkt zur eigenen Position.

---

## ⚙️ 5. Einstellungen & Spieler-Verwaltung

* **Einstellungen:** Zentrale Schalter für Gameplay (*Automatische Simulation*, *Automatisch zur nächsten Runde*, *Live Scores*, *Schnelle Turniersteuerung*), Design (*Dartboard 2-farbig*, *CPU-Wurf Animation*, *CPU-Darts bleiben*), Bot-Verzögerung und Entwickler (*Debug-Modus*).
* **Spieler-Übersicht:** Liste aller hinterlegten Profis mit Landesflagge, Tourcard-Symbolen und farbkodierter Spielstärke (`L1–L10`). Umschaltbare Sortierung nach Spielstärke oder Name (per Button oder horizontaler Wischgeste).
