# 🏛️ System-Architektur & Datenmodell

Dieses Dokument bietet einen Gesamtüberblick über die Schichtenarchitektur, zentrale Architektur-Entscheidungen, technische Abläufe sowie die Daten-Pipelines der **Walk-On App**.

---

## 📐 1. Gesamtarchitektur (MVVM + Repository Pattern)

Die App folgt dem **Model-View-ViewModel (MVVM)** Muster mit **Kotlin Coroutines / Flow** und strikter Schichten-Trennung:

```
[ UI Layer: ui/ (Activities, Fragments, ViewModels, Adapter in feature sub-packages: career/, profile/, oom/, tournament/, settings/, navigation/, model/, enums/) ]
                              │
                              ▼
[ Domain Layer: domain/ (UseCases, Models, Enums, Config, Strategy) ]
                              │
                              ▼
[ Data Layer: data/ (Repositories, Room DB in data/db/) ]
```

* **Schichtenregel:** `ui` greift ausschließlich auf `domain` (und lesende Repositories) zu; `domain` enthält keinerlei Android-UI-Imports (`R.drawable`, `R.color`, `Context`).
* **Reaktive UI:** Änderungen in der Room-Datenbank werden über `Flow` beobachtet, sodass sich Kalender, Turnieransicht und Ranglisten automatisch aktualisieren.
* **Audio-Layer (`audio/`):** `CallerVoiceEngine` verwaltet und serialisiert Caller-Sprachansagen aus `assets/caller/<CallerName>/` über eine sequenzielle Wiedergabe-Warteschlange.
* **Repository-Pflicht (Kein direkter DAO-Zugriff in UI & Domain):** Neue Datenbank-Zugriffe werden ausschließlich über Repositories (`data/db/*Repository.kt`) gekapselt, die garantierte non-null Verträge (`requireNotNull`) und zusammengesetzte Transaktionen bereitstellen – `ui/` und `domain/` greifen niemals direkt auf rohe DAOs zu.
* **Zentrale Baum-Navigation (`AppScreen` & `BaseActivity`):** Alle Screens, deren Hierarchie (`parent`), Breadcrumb-Sichtbarkeit (`includeInBreadcrumb`, `breadcrumbIconResId`) sowie Zahnrad-Menü-Sichtbarkeit (`showSettingsMenu`) sind zentral im Enum `ui/navigation/AppScreen.kt` definiert. `BaseActivity.setupNavigationToolbar(...)` und `setupCareerNavigationToolbar(...)` steuern Breadcrumb und hierarchische Up-Navigation (`FLAG_ACTIVITY_CLEAR_TOP | FLAG_ACTIVITY_SINGLE_TOP` bzw. `finish()` beim Einstellungs-Baum).

---

## 🗄️ 2. Zentrale Datenquellen & Konventionen

* **Lokale Datenbank (`data/db/AppDatabase.kt`):** Alle Room-Entitäten, DAOs, Repositories und Migrationen liegen zentral im Paket `data/db/`.
* **Saison-Konfiguration (`assets/season_calendar_2027.json` & `TournamentConfigLoader`):** Single Source of Truth für alle Saisonturniere (`slotKey`, Datum, Austragungsorte), Runden-Preisgelder und Match-Distanzen (inkl. Fail-Fast-Validierung beim Laden). Jede angelegte Saison speichert ihren Kalender und den `events`-Regelblock (`Season.events_config_json`) als unveränderlichen Snapshot in der Datenbank, sodass Updates erst ab der nächsten Saison greifen.
* **Eingefrorene Turnier-Setzlisten (`tournament_participants`):** Beim Turnierstart (`GenerateBracketUseCase`) – bzw. bei vorgeschalteten Qualifiern bereits beim Qualifier-Start (`PreQualifyMainTournamentUseCase`) – werden qualifizierte Teilnehmer, ihre Setzlistenposition sowie erreichte Runden und Preisgelder gespeichert, damit sich der Turnierbaum während eines laufenden Turniers nicht mehr verschiebt.
* **Match-Statistiken & Einzelwürfe (`match_player_stats` & `match_throws`):** Aggregierte Spielerstatistiken (Averages, Scoring-Averages bis 170/100, exklusive Ton-Plus-Verteilung `60+` bis `180`, High Finish, `count_100_plus_finishes`, Checkouts, gewonnene/verlorene Sets & Legs, Breaks `legs_won_against_throw` sowie Best-/Worst-Leg-Darts) werden für alle abgeschlossenen Matches in `match_player_stats` gespeichert; bei gespielten Live-Matches wird zusätzlich jeder geworfene Dart einzeln nach Aufnahme-Abschluss in `match_throws` protokolliert (inkl. `is_leg_starter` zur Auswertung von Statistiken bei eigenem/gegnerischem Anwurf). **Simulierte CPU-vs.-CPU-Matches schreiben wegen der Datenmenge bewusst keine Einzelwürfe in `match_throws`, sondern ausschließlich das Match-Ergebnis und die aggregierten Kennzahlen in `match_player_stats`.** Der Gewinner des Ausbullens (`TournamentMatch.starter_player_id`) sowie der gewählte Match-Caller (`TournamentMatch.callerName`) werden direkt am Match persistiert, sodass ein unterbrochenes Match ohne erneutes Ausbullen und mit demselben Caller fortgesetzt wird.
* **Globale Konventionen:**
    * `USER_ID = -1L`: Feste ID für den menschlichen Spieler in Tourcards, Matches und Preisgeld-Platzierungen.
    * `SkillLevel`: Spielstärken von `1` bis `10` (Default: `5`).
    * `Country`: ISO-3-Ländercodes (inkl. Home Nations `ENG`, `SCO`, `WAL`, `NIR`; Fallback `XYZ`, User-Default `DEU`).
* **Fail-Fast-Prinzip:** Interne Pflichtfelder (z. B. `Career.level`, `Career.matchDistancePreset`, Turnier-Runden, Setzlisten) und Domain-Übergänge verwenden keine stillen Fallbacks, sondern lösen bei Inkonsistenzen sofort eine `IllegalStateException` aus.
* **Karriere-Level vs. Skill-Level (Schwierigkeits- & Simulationsmodell):**
    * `Career.level` (`1..25`) und `SkillLevel` (`1..10`): Steuern die Basis-Streuung $\sigma_{\text{base}}$ (in mm) im geometrischen 2D-Bot (Details siehe `BOT_SIMULATION.md`). Der menschliche User selbst spielt live ohne festen Skill-Wert (für Schnell-Simulationen wird der User bis zur finalen Game-Engine als neutraler Durchschnitt `SkillLevel.DEFAULT` gewertet).
    * `SkillLevel` (`1..10`, Default: `5`): Relatives Leistungsgefälle der CPU-Spieler untereinander innerhalb der durch das Karriere-Level vorgegebenen Streuungs- und Average-Spanne (z. B. `Skill 10` wie Luke Littler am oberen Rand, `Skill 5` wie Rob Cross im Zentrum).
* **Modifizierbare Match-Distanzen (`MatchDistancePreset` & `Career.matchDistancePreset`):**
    * Beim Anlegen einer Karriere wird verbindlich eines der 4 Distanz-Presets (`ORIGINAL` = 100 %, `SHORTENED` = 75 %, `COMPACT` = 50 %, `RAPID` = 25 %) gewählt und dauerhaft an der `Career`-Entity gespeichert.
    * `TournamentEvent.getMatchDistance(round, preset)` liest die Distanz für das gewählte Preset direkt aus `TournamentConfigLoader` / `season_calendar_2027.json` (Single Source of Truth mit Fail-Fast-Validierung beim App-Start).

---

## 🔄 3. CSV-Spielerimport & Synchronisation

* Stammdaten der CPU-Spieler liegen in `app/src/main/assets/darts_rankings.csv`, historische Einzelergebnisse der letzten 24 Monate in `app/src/main/assets/initial_placements.csv` (erzeugt durch `scripts/downloadOOMasCSV.py` als reiner Rohdaten-Fetcher ohne App-Mapping-Logik).
* Beim ersten Start oder bei Erhöhung von `CURRENT_CSV_VERSION` in `AppDatabase.kt` führt `syncPlayersFromCsv` neue Spieler hinzu und aktualisiert bestehende Stammdaten, ohne deren Datenbank-ID zu verändern.
* Beim Anlegen einer neuen Karriere mit aktiver Option *„Order of Merit vorbefüllen“* importiert die App `initial_placements.csv` in zwei abgeschlossene historische Vor-Saisons (`seasonNumber = -1` und `0`) und übernimmt das Turnier-Mapping sowie den anteiligen Preisgeld-Fallback für Spieler ohne Detailseite.

### 3.1 Anleitung: Update der Spielerdaten durchführen
Wenn du `initial_placements.csv` in den Assets bearbeitest:

1. Öffne `app/src/main/java/com/walkon/app/data/db/AppDatabase.kt`.
2. Erhöhe die Konstante `CURRENT_CSV_VERSION` um `1`:
   ```kotlin
   companion object {
       private const val PREFS_NAME = "app_db_prefs"
       private const val KEY_CSV_DATA_VERSION = "csv_data_version"
       private const val CURRENT_CSV_VERSION = 2 // 👈 Hier jeweils um 1 erhöhen
   }
   ```
3. Beim nächsten App-Start erkennt die App automatisch die neuere CSV-Version und synchronisiert die Daten einmalig.

#### Auswirkungen eines CSV-Updates auf laufende Karrieren
* **Spielstärke (`skill`) & Land (`country_code`):** Wirken **sofort** auf alle noch nicht simulierten Matches und UI-Anzeigen, da bestehende Datenbank-IDs erhalten bleiben (`csvUpdatePlayerStats`).
* **Tourcards (`tour_card_year`) & historische OOM (`initial_placements.csv`):** Laufende Saisons behalten ihre vergebenen Tourcards (`tour_cards`) und historischen Platzierungen unverändert. Änderungen daran greifen erst beim Anlegen einer **neuen Karriere**.
* **Neue Spieler:** Stehen in laufenden Karrieren sofort als Nicht-Tourcard-Holder (`tour_card_year == 0`) für regionale/internationale Qualifier und künftige Q-Schools bereit.
* **Soft-Delete ausgeschiedener Spieler (`is_active = false`):** `syncPlayersFromCsv` löscht keine Datensätze aus der Datenbank (historische Match-Ergebnisse bleiben konsistent), setzt aber Spieler, die nicht mehr in `darts_rankings.csv` stehen, auf `is_active = false`. Sie spielen ihre laufende Saison noch zu Ende, verlieren am Saisonende jedoch garantiert ihre Tourcard und stehen in zukünftigen Q-Schools und Qualifiern nicht mehr zur Verfügung. Bestehende Spielernamen in `darts_rankings.csv` daher nicht umbenennen, da sonst ein zweiter Datensatz angelegt wird.

---

## 🌳 4. Persistente Turnierbaum-Speicherung & Fortschrittssteuerung

* **Vollständige Baum-Generierung (`GenerateBracketUseCase` & `TournamentRuleStrategyRegistry`):**
  * Turnierspezifische Match-Generierungs- und Qualifier-Übernahmeregeln sind als `TournamentRuleStrategy` unter `domain/strategy/` gekapselt.
  * Für alle Turniere mit festem Turnierbaum werden beim Turnierstart bereits **alle Runden** (von Runde 1 bis Finale bzw. Gruppenphase bis Finale) in `tournament_matches` angelegt.
  * Noch nicht feststehende Paarungen nutzen Platzhalter-IDs (`PLACEHOLDER_PREVIOUS_WINNER_ID = -999L`, `PLACEHOLDER_OPEN_DRAW_ID = -998L`, Gruppen-Sieger-IDs `-9000L..` oder Vorrunden-Platzhalter `-1000L..`).
  * `UK_OPEN` und `EUROPEAN_OPEN` nutzen ab Runde 2 eine offene Runden-für-Runden-Auslosung ohne Vorab-Generierung der Folgerunden.
  * **Persistente Startrunde:** Unmittelbar nach der Bracket-Erzeugung wird die erste tatsächlich angelegte Runde als aktive Startrunde direkt am Turnier gespeichert (`Tournament.currentRound`).
  * **Gewinner-basiertes Preisgeld-Modell:** Alle qualifizierten Teilnehmer erhalten ihr garantiertes Einstiegspreisgeld (inkl. gestaffelt einsteigender gesetzter Spieler bei `UK_OPEN` und `EUROPEAN_OPEN`, aber unter Beachtung der £0-Auftaktniederlagen-Regel für vorqualifizierte European-Tour-Seeds) **sofort beim Turnierstart** gutgeschrieben.
* **Sofortige Gewinner-Hochstufung (`AdvanceTournamentRoundUseCase.propagateWinnerOnMatchCompleted`):**
  * Sobald ein Match abgeschlossen ist, wird der Gewinner sofort in den entsprechenden Slot der Folgerunde eingetragen und im Preisgeld-Placement unmittelbar auf die erreichte Folgerunde hochgestuft (wodurch z. B. vorqualifizierte ET-Seeds nach ihrem Auftaktsieg automatisch von £0 auf das reguläre Rundenpreisgeld steigen).
  * Beim *Grand Slam of Darts* werden nach Abschluss der Gruppenphase Gruppenzweite und Gruppensieger automatisch auf ihre entsprechenden Platzierungs-Preisgelder hochgestuft.
* **Zentrale Zustandsmaschine & Rundenfortschritt (`AdvanceTournamentRoundUseCase`):**
  * Ermittelt über `evaluateTournamentState(...)` als *Single Source of Truth* den Rundenstatus: Die **aktive Runde wird direkt vom Turnier selbst gelesen** (`tournament.currentRound`).
  * Alle Runden vor der aktiven Runde gelten als abgeschlossen, alle danach als ausstehend – einheitlich für alle Turnierarten inkl. Qualifier, ohne gesonderte Sonderbehandlung.
  * Die Preisgelder jeder abgeschlossenen Runde werden **sofort** beim Rundenwechsel verbucht; nach dem Finale wird das Sieger-Preisgeld eingetragen, das Turnier als abgeschlossen markiert und die aktive Runde am Turnier gelöscht (`currentRound = null`).
  * Bei Qualifiern (`QUALIFIER_ET` = 10, `QUALIFIER_GRAND_SLAM` = 8, `QUALIFIER_WM` = 2) wird das Turnier nach Abschluss des Qualifikationsfinales ohne Preisgeldbuchung (`£0`) beendet; die erreichten Runden (`QUAL_R1` bis `WINNER`) werden dennoch für alle Teilnehmer in `tournament_participants` protokolliert.
  * Das Weiterschalten erfolgt entweder manuell nach Abschluss aller Matches einer Runde oder bei aktivem Schnellfortschritt automatisch.

---

## 📚 5. Domain-Komponenten & UI-Helper

### 5.1 Domain Config, Models & UseCases (`domain/`)
* **`TournamentConfigLoader` & `season_calendar_2027.json`**: Zentraler Loader inkl. Fail-Fast-Validierung für Kalender, Preisgelder und Match-Distanzen.
* **`TournamentEvent` & `TournamentRound` & `MatchDistance` & `MatchDistancePreset`**: Enums und Datenmodelle für Turniertypen, Rundenfolgen, Preisgeld-Auszahlungen pro Runde, Best-of-Legs/Sets, Two-Clear-Legs-Regeln sowie karrierespezifische Distanz-Presets.
* **`TournamentRuleStrategy` & `TournamentRuleStrategyRegistry`**: Kapselt turnierspezifische Match-Generierungs- und Qualifier-Übernahmeregeln unter `domain/strategy/`.
* **`GenerateSeasonCalendarUseCase`**: Erzeugt die chronologische Liste aller Saisonturniere aus `season_calendar_2027.json`.
* **`GenerateBracketUseCase` & `BracketGenerator`**: Erzeugt Setzlisten, Erstrunden-Paarungen (inkl. dynamischer Qualifikanten-Brackets mit Vorrunden/Freilosen), speichert Teilnehmer/Setzlisten (`tournament_participants`) und verbucht das garantierte Einstiegspreisgeld.
* **`CompleteMatchUseCase` & `MatchScoreValidator`**: Einheitlicher UseCase für Live-Match-Abschluss (`completeLiveMatch`), Match-Simulation, Score-Validierung und Debug-Abschluss basierend auf Skill und Wahrscheinlichkeiten.
* **`AdvanceTournamentRoundUseCase`**: Zentrale Zustandsmaschine für Gewinner-Hochstufung, Rundenfortschritt und Turnierabschluss.
* **`TournamentProgressionUseCase`**: Verwaltet den Gesamtfortschritt eines Turniers und steuert über `simulateCompleteTournament(...)` die komplette Turniersimulation zentral von der Bracket-Erstellung über realistische CPU- und User-Matches bis zum Turnierabschluss.
* **`TournamentQualificationUseCase` & `QualificationHelper`**: Zentrale Logik für Qualifikationspools, Setzlisten, OOM-Sortierung, Qualifier-Board-Zuordnung und Vorschau-Paarungen.
* **`PreQualifyMainTournamentUseCase`**: Ermittelt die 1:1-Zuordnung zwischen vorgeschaltetem Qualifier und Hauptturnier (`QUALIFIER_ET` ↔ `EUROPEAN_TOUR`, `QUALIFIER_GRAND_SLAM` ↔ `GRAND_SLAM_OF_DARTS`, `QUALIFIER_WM` ↔ `WORLD_CHAMPIONSHIP`) und friert alle vorqualifizierten Hauptfeld-Teilnehmer bereits beim Qualifier-Start idempotent in `tournament_participants` ein.
* **`GrandSlamQualificationResolver`**: Kapselt die Prioritäts-Qualifikation des Grand Slam of Darts (Majors, Additional Qualifiers, ET-/PC-Saisonsieger vor dem Qualifier sowie Auffüllen mit Qualifier-Siegern und Topf-1–3-Setzliste beim Hauptturnier-Start).
* **`ResolveNonSimulatedQualifiersUseCase`**: Zentrale Ermittlung nicht-simulierter regionaler und internationaler Qualifier-Pools (ISO-3-Regionen nach OOM sowie Sekundärtouren/Damen/Youth).
* **`CalculateGroupStandingsUseCase`**: Single Source of Truth für Grand-Slam-Gruppentabellen und Tabellenberechnung.
* **`GetTournamentSummaryUseCase`**: Einheitliche Zustandsermittlung (`COMPLETED`/`ACTIVE`/`PLANNED`), Sieger- & User-Platzierungs-Zusammenfassung für den Saisonkalender und die Detailansicht.
* **`GetOrderOfMeritUseCase`**: Berechnet und liefert die 4 dynamischen Ranglisten (`OOM`, `PT OOM`, `PC OOM`, `ET OOM`).
* **`GetSeasonSummaryUseCase`**: Berechnet nach Abschluss aller Saisonturniere die persönliche Bilanz (Endplatzierungen, Match-Bilanz, bestes Ergebnis, Tourcard-Status) sowie die Saison-Highlights (Weltmeister, Major-Sieger, OOM-Spitzenreiter, Aufsteiger der Saison).
* **`AdvanceSeasonUseCase`**: Schließt die aktuelle Saison atomar in einer Transaktion ab, vergibt die 128 Tourcards für Saison N+1 (Top 64 OOM + Q-School-Simulation), aktualisiert `Career.season` sowie optional `Career.level` und erzeugt den neuen Saisonkalender.
* **`GetPlayersUseCase`**: Reaktiver Zugriff auf sortierte Spielerlisten für die Spielerkonfiguration (`SettingsPlayersActivity`).
* **`MatchEngine` & `BotThrowGenerator` (`domain/match/`)**: Zentrale 501-Match-Engine (PDC-Ausbullen, Double-In/Double-Out, vorzeitiges Leg-Ende, Live-Statistiken) sowie einheitliche geometrische 2D-Bot-Simulation für Live-Matches und CPU-Turniersimulation (siehe [BOT_SIMULATION.md](BOT_SIMULATION.md)).

### 5.2 UI-Paketstruktur & Helper (`ui/`)
* **`ui/UIHelper.kt`**: Zentrale Helper für Flaggen-Rendering (`formatFlagAndText`), dynamische Namenskürzungen (`bindSmartPlayerName`) und Match-Kachel-Stile (`applyMatchCardStyle`).
* **`ui/match/MatchStatsDialog.kt`**: Wiederverwendbarer, scrollbarer Statistik-Dialog (5 Kategorien: Übersicht, Ergebnis & Legs, Averages, Scoring, Checkouts) für abgeschlossene Matches.
* **`ui/navigation/`**: Zentraler Navigationsbaum (`AppScreen`) für Up-Navigation, Breadcrumbs, Menü-Sichtbarkeit sowie `ExternalDisplayHelper` (Routing von Activities auf verbundene externe Displays via `launchDisplayId`, Ausblenden der Systemleisten, `FLAG_KEEP_SCREEN_ON` sowie Schutz laufender externer Sessions vor versehentlichen Launcher-Starts auf dem Hauptdisplay).
* **`ui/career/`**: Karrieren-Übersicht, Detailansicht und Pager.
* **`ui/profile/`**: Profilverwaltung und -auswahl.
* **`ui/oom/`**: Order of Merit Container, Fragmente und Adapter.
* **`ui/tournament/`**: Turnierkalender, Turnierdetails, ViewModel, Mapper, Bracket-View und UI-Helper (`TournamentUiHelper`, `TournamentDetailUiHelper`, `TournamentBracketCardBuilder`, `TournamentDialogs`).
* **`ui/settings/`**: App-Einstellungen und Spielerkonfiguration.

### 5.3 Responsive Skalierung (`values/dimens.xml` & `scripts/generate_dimens.py`)
* **Single Source of Truth (`app/src/main/res/values/dimens.xml`):** Alle Basiswerte (ausgelegt auf `360dp` Breite) werden ausschließlich in `values/dimens.xml` gepflegt. Die generierten Ordner `values-sw420dp` bis `values-sw1440dp` werden **niemals manuell bearbeitet**.
* **Kurven-Steuerung per Kommentar-Tag:**
  * Block-Kommentar setzt die Standard-Kurve für alle nachfolgenden Zeilen: `<!-- ==================== 4. Bereich [curve=sqrt] ==================== -->`
  * Zeilen-Kommentar überschreibt die Kurve für genau eine Zeile: `<dimen name="screen_margin_h">8dp</dimen> <!-- [curve=linear] -->`
* **Verfügbare Kurven (`CURVES` in `scripts/generate_dimens.py`):**
  * `none`: Faktor `1.0` (konstante Werte)
  * `ultra_flat`: `(Breite / 360)^0.22` (sehr flache Kurve für Block 8 / OOM)
  * `flat`: `(Breite / 360)^0.35` (dichte Tabellen & Listen wie Ranglisten/Turnierbaum)
  * `sqrt`: `√(Breite / 360)` (Standard-Kurve für Karten, Dialoge, Kalender; 2x Breite ≈ 1,41x, 4x Breite = 2,0x)
  * `medium`: `(Breite / 360)^0.65` (Zwischenstufe)
  * `linear`: `Breite / 360` (1:1 Skalierung für Startseite & Heros)
* **Neue Formel ergänzen & ausführen:** In `scripts/generate_dimens.py` im Dictionary `CURVES` einen neuen Eintrag (`"mein_name": lambda ratio: ...`) hinzufügen. Beim Gradle-Build (`preBuild`) wird das Skript automatisch ausgeführt, sobald sich `values/dimens.xml` geändert hat (oder manuell per `python scripts/generate_dimens.py`).
* **Schriftgrößen in `dp` & zentrierte Maximalbreiten:** Alle Schriftgrößen in `dimens.xml` und Layouts verwenden bewusst `dp` statt `sp` (damit verstellte System-Schriftgrößen keine engen Layouts sprengen). Vertikale Listen- und Einstellungs-Container (`big_card_list_content_max_width`, `oom_content_max_width`, `settings_content_max_width`, `player_content_max_width`) werden auf breiten Monitoren per `app:layout_constraintWidth_max` mittig zentriert, statt über die volle Bildschirmbreite gestreckt zu werden.

---

## 📚 6. Weiterführende Dokumentation

* [🎯 Fachkonzept & Saison-Logik](SAISON_LOGIK.md)
* [📅 Saisonkalender, Turniere & Preisgeld](SAISON_KALENDER_UND_TURNIERE.md)
* [📱 Turnier-UI, Simulation & Ranglisten-Ansicht](TURNIER_UI_UND_FLOW.md)
* [🤖 Geometrische Bot-Simulation & Kalibrierung](BOT_SIMULATION.md)
* [🎯 Scolia Architektur & Kernkonzept](SCOLIA_ARCHITEKTUR_UND_KERNKONZEPT.md)
* [🔬 Scolia Integration & Research](SCOLIA_INTEGRATION_RESEARCH.md)
