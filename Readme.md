# 🎯 Walk-On App (Profi-Darts-Karriere-Simulation)

## 📌 Über das Projekt
Die **Walk-On App** ist eine umfassende Android-App zur Simulation einer eigenständigen, professionellen Dart-Karriere. Das Projekt verbindet realistische Bot-Gegner, ein ausgeklügeltes Saison- und Tourcard-System mit einem Saison-Kalender mit Turnieren, Caller- und Sound-Engines sowie Statistiken mit einer nahtlosen **Scolia-Kamera-Integration** als Hardware-Sensor zur automatischen Treffererkennung.

---

## 🏗️ Kernmodule & Architektur

- 🏛️ **Gesamtarchitektur & Room-Datenbank:** MVVM-Pattern, Coroutines/Flow, Room DB (siehe [ARCHITEKTUR.md](docs/ARCHITEKTUR.md)).
- 🎯 **Saison- & Tourcard-Logik:** 128er-Regel, User-Platzierung, Auffüll- & Kürzungslogik, Order of Merit (siehe [SAISON_LOGIK.md](docs/SAISON_LOGIK.md)).
- 🔌 **Scolia-Integration:** Nutzung des Scolia-Kamerasystems als reiner Hardware-Sensor über WebView & WebSocket Proxy (siehe [Scolia Architektur & Kernkonzept](docs/SCOLIA_ARCHITEKTUR_UND_KERNKONZEPT.md)).

---

## 📖 Projektdokumentation (`docs/`)

Ausführliche Fachkonzepte, Forschungsberichte und Architekturbeschreibungen befinden sich im [`docs/`](docs/) Ordner:

- 🏛️ **[System-Architektur & Datenmodell](docs/ARCHITEKTUR.md)**: MVVM-Struktur, Room DB Schema.
- 🎯 **[Scolia Architektur & Kernkonzept](docs/SCOLIA_ARCHITEKTUR_UND_KERNKONZEPT.md)**: Hardware-Sensor-Prinzip, WebSocket Proxy, WebView-Debugging & Logging.
- 🔬 **[Scolia Integration & Research](docs/SCOLIA_INTEGRATION_RESEARCH.md)**: Technische API-Analyse und WebSocket-Protokolle.
- 🎯 **[Saisons & Tourcards](docs/SAISON_LOGIK.md)**: Turnierlogik und Saisonsystem.
- 📅 **[Saisonkalender, Turniere & Preisgeld](docs/SAISON_KALENDER_UND_TURNIERE.md)**: Detailliertes Fachkonzept der Pro Tour und Major-Turniere, K.o.- & Gruppen-Systeme, Setzlisten-Logik, Use-Case-Architektur und PDC-Preisgeldsonderregeln.
- 📱 **[Turnier-UI, Simulation & Ranglisten-Ansicht](docs/TURNIER_UI_UND_FLOW.md)**: Benutzeroberfläche, Interaktions-Flow, Test-Modi und Order of Merit Ansicht.
- 🔍 **[PDC-Regel- & Kalender-Update-Checkliste](docs/PDC_REGEL_UPDATE_CHECKLISTE.md)**: Offene 2027er-Reformen und Prompt-Vorlage für zukünftige PDC-Regelprüfungen.
- 🔍 **[Live-Match & Engine](docs/LIVE_MATCH_UND_ENGINE.md)**: Architektur, die Interaktionsabläufe und die Fachregeln für das **Live-Match**, die **manuelle Dart-Eingabe**, die **Match-Engine** sowie die **Bot- und Scolia-Anbindung**.
- 🤖 **[Geometrische Bot-Simulation & Kalibrierung](docs/BOT_SIMULATION.md)**: 2D-Dartboard-Geometrie in Millimetern, Checkout-Wege, Tagesform- & Druckfaktoren sowie Kalibrierungs-Zielkorridore.

---

## 🛠️ Aktueller Status & Kern-TODOs (MVP)

### ✅ Bereits umgesetzt
- [x] **Scolia Hardware-Sensor (Basis & Live-Match):** WebView mit WebSocket-Proxy (`open`/`close`/`onmessage`), Tracking-Blocker, JSON-Parser (inkl. Filterung von `AddedByTheGameService`), Event-Logger (`scolia_events.log`), Domain-Mapper (`ScoliaDomainMapper`), Toolbar-Statusanzeige mit Browser-Zugriff (`BaseActivity`) und Live-Match-Anbindung (`LiveMatchViewModel` für Ausbullen, Würfe & `TakeoutFinished`).
- [x] **Stammdaten & Profile:** User-Profile anlegen/bearbeiten/löschen, CSV-Spielerimport (`darts_rankings.csv`), Spieler-Übersicht.
- [x] **Karriere & Saison-Basis:** Karrieren anlegen, 128er-Tourcard-Vergabe für Saison 1 (`USER_ID = -1L`), Room DB.
- [x] **Turnier-Engine & Kalender (2027):** Zentrale JSON-Konfiguration (`season_calendar_2027.json`) für alle Saisonturniere (PC, ET, Majors & TCH-Qualifier), Auslosung, Runden-Progression, Preisgeld-Ausnahmen & 4 dynamische Orders of Merit.
- [x] **Turnier- & Ranglisten-UI:** Saisonkalender, Ranglisten-Ansicht mit 4 dynamischen Ranglisten (inkl. Spieler-Detail-Dialog mit gewerteten Turnierergebnissen pro Rangliste), Turnieransicht (Vorschau, Aktiv, Rückblick) inkl. Test-Modi.
- [x] **Saison-Abschluss & Folgesaisons (Basis):**
  - [x] Berechnung der Tourcards für Saison N+1 anhand der 2-Jahres-Order-of-Merit (Top 64 behalten Card, 2. Jahr verfällt).
  - [x] Rudimentäre Q-School-Simulation (User gewinnt garantiert bei Card-Verlust; freie CPU-Plätze nach Spielstärke mit Zufallsauswahl bei Gleichstand) sowie Saison-Zusammenfassung und Level-Anpassung beim Saisonwechsel.
- [x] **Lokales ZIP-Backup (Manuell & Automatisch):**
  - [x] Manueller Export und Import (`walkon_database` + `profile_avatars/`, inkl. App-Cache-Bereinigung bei Erhalt der Einstellungen) über den Android-Dateidialog (SAF, kompatibel mit lokalem Speicher und Google Drive).
  - [x] Automatische Sicherung nach jedem abgeschlossenen User-Match und jedem beendeten Turnier in einen gewählten Backup-Ordner.
  - [x] ~~DB in Cloud speichern / Firebase Einrichtung~~ *(bewusst verworfen: App ist ein rein privates Offline-Projekt mit lokalem Crash-Handler; Cloud-DB und Firebase Crashlytics wären unnötiger Overhead).*
- [x] **Spieler-Detailansicht:** Klick auf einen Spielernamen (in Turnieren, Ranglisten oder Spielerliste) öffnet die Detailseite mit Karriere-Stats und Erfolgen.
- [x] **Match-Detailansicht:** Klick auf ein abgeschlossenes Match (in Rundenliste oder Turnierbaum) öffnet den scrollbaren 5-Kachel-Statistik-Dialog (`MatchStatsDialog`).
- [x] **Turnier-Details, Infos & Rückblick:**
  - [x] Modifizierbare Match-Distanzen vor Karrierestart (z. B. 25% / 50 % / 75 % / 100 % Distanz für kürzere Spielzeiten).
  - [x] Turnier-Beschreibungen in der Vorschau um Qualifikations-Boni ergänzen (z. B. *„Sieger qualifiziert sich für Grand Slam of Darts“*).
  - [x] Turnier-Info-Dialog erweitern:
    - [x] Teilnehmerliste mit Qualifikationsweg und Setzposition pro Spieler anzeigen (live aktualisiert für bereits fix qualifizierte Spieler + temporärer Stand).
    - [x] Bei den Runden-Preisgeldern die Ranglisten-Ausnahmen anzeigen (z. B. £0 bei Auftaktniederlage gesetzter Spieler auf der European Tour).
- [x] **Detaillierte Match- & Spieler-Statistiken:** 3-Dart-Average, Checkout-Quote, 180er-Zähler für User und detaillierte CPU-Simulation.

### 🚧 Nächste Schritte (Kern-Funktionen)
- [ ] **Live-Match & Scolia-Anbindung:**
    - [x] User-Match Live-Ansicht (Scoreboard, Restpunkte, Legs/Sets gemäß `MatchDistance` & Double-In/Out, manuelle Eingabe über Touch-Dartboard).
    - [x] Spielsteuerung & Match-Engine (PDC-Ausbullen, Wurf-Verarbeitung, Bot-Wurf-Engine mit konfigurierbarer Verzögerung, Persistenz in Room).
    - [x] Dynamische Checkout-Vorschläge im Live-Match (in den Einstellungen konfigurierbar).
    - [x] Scolia-Integration im Live-Match & Multi-Monitor-Betrieb (`ScoliaBrowserActivity` mit Toolbar-Umschalter, einheitlicher live-reaktiver vierzeiliger Status- & Warndialog mit Board-Anzeige, Headless-WebView mit Cookie-Persistenz, Auto-Login über Einstellungen, **„Autostart Scolia Match“** mit Gelb-Fortschrittsanzeige und DOM-Match-Erkennung sowie Warnungen bei fehlender/abgebrochener Session und `< 200` Restpunkten).
    - [x] Automatische Checkout-Darts-Auswertung (geometrische Kreis-Erkennung mit `80,0 mm`-Zielkreis und `50,0 mm`-Umstellkreisen für Scolia- & Touch-Würfe inkl. Korrekturen).
    - [x] Caller-Engine im Live-Match (`CallerVoiceEngine` mit sequenzieller Warteschlange, dynamischen Asset-Callern, Match-Persistenz & Scolia-Stummschaltung).
    - [ ] Scolia-JS-Automatisierung (automatisches Rematch bei Spielende & erweiterte Board-Status-Meldungen im Status-Dialog).
- [ ] **Karriere-Verwaltung & Übersicht ausbauen:**
    - [x] Auf der Karrieren-Liste (`CareersActivity`) zusätzlich anzeigen, bei welchem Turnier und welcher Runde die Karriere aktuell steht.
    - [x] Karriere-Name nachträglich bearbeitbar machen.
    - [x] Karriere-Level hochsetzen ermöglichen (beim Saisonwechsel über die Saison-Zusammenfassung, damit die Karriere bei steigendem eigenem Können spannend bleibt).
    - [ ] Karriere-Übersicht um zentrale Infos ergänzen:
        - [x] Direktanzeige „Nächstes Match“ & Schnelle Turniersteuerung zum schnellen Losspielen (über Einstellungen ein-/ausschaltbar, um das Turnier-Feeling bei Bedarf zu erhalten).
        - [x] Aktuelle Saison sowie eigene Positionen in den Ranglisten (`OOM`, `PT OOM`, `PC OOM`, `ET OOM`).
        - [ ] Turnier-Qualifikationsübersicht mit Ampelstatus (Grün = fix qualifiziert, Gelb = aktuell drin/unsicher, Rot = nicht qualifiziert) – mit Caching/Performance-Fokus.
        - [ ] Eigener 3-Dart-Average (sobald Spielstatistiken erfasst werden).
- [ ] **UI-Polish, Navigation & Branding:**
    - [ ] Finaler App-Name, eigenes Launcher-Icon und überarbeitete, moderne Startseite (`MainActivity`). Sound fehlt noch.
    - [x] Match-Nummer-Badge als echte integrierte Ausbeulung der Match-Kachel gestalten (statt darübergelagertem Badge).
    - [x] Eindeutige Match-Nummerierung einführen (mit Runden-Präfix wie `#L64-1` inkl. Platzhalter-Verweisen).
    - [x] Horizontales Ausfaden (`fadingEdge`) an den Bildschirmrändern links/rechts für horizontal scrollbare Elemente (Runden-Pills, Board-Pills, Gruppen-Pills, Ranglisten-Pills).
    - [x] Einheitliches Chip-Auswahl-Verhalten angleichen: Runden-Chips (aktuell Rahmen = Auswahl, Hintergrund = Status) und Ranglisten-Chips (Hintergrund = Auswahl) auf einen konsistenten Android-Standard bringen.
    - [ ] Material 3 Expressive Motion: Taktilen Spring-/Jump-Effekt (`SpringAnimation` zentral in `UIHelper`) gezielt für primäre Buttons, FABs und Filter-Chips einbauen (nicht für scrollbare Listen-Kacheln).
    - [x] Toasts durch einheitliche UI-Hinweise (z. B. Material `Snackbar` oder eigene Status-Banner) ersetzen.
- [ ] Entwicklungs-Hinweis zu DB-Fallbacks aus INSTRUCTIONS.md entfernen, sobald Produktiv-Migrationen greifen

---

## 🚀 Geplante Ausbaustufen (Roadmap)

### 1. Realismus, Simulation & Karrieretiefe
- [x] **Initiale Order of Merit (Karrierestart):** Checkbox beim Anlegen einer Karriere (Standard: aktiv), um mit realen `darts_rankings.csv`-Preisgeldern zu starten und Vorjahrespreisgelder (`yeartodate2025`) über die Saison hinweg anteilig (mit Major-Gewichtung) abzuschmelzen.
- [ ] **Erweiterte Simulations-Anzeige (Konfigurierbar):**
    - [ ] Im Simulations-Overlay anzeigen, welche Runde gerade simuliert wird (in den Einstellungen ein-/ausschaltbar).
    - [ ] Optionale (Settings) Live-Simulation der CPU-Matches: Match wird markiert, Ergebnis poppt auf, konfigurierbare Wartezeit (z. B. 1–3 Sekunden oder deaktivierbar), weiter zum nächsten Match.
- [ ] **Turnier-Absagen & Antritts-Logik:**
    - [ ] Option für den User, einzelne Turniere abzusagen (inkl. Nachrücker-Regelung).
    - [ ] Dynamische CPU-Absagen (Top-Stars lassen öfter Players Championships aus; Spieler spielen häufiger, wenn ihre Major-Qualifikation oder Tourcard wackelt).
- [ ] **Erweiterte Q-School & Saison-Warnungen:**
    - [ ] Spielbare Q-School am Saisonende für User (bei Tourcard-Verlust) statt automatischem Gewinn der Tourcard.
    - [ ] Saison-Warnung im 2. Tourcard-Jahr: Anzeige, wie viel Preisgeld zum sicheren Erhalt der Tourcard (Top 64) fehlt.
    - [x] Zu beginn der neuen Saision die gewinner der Tourcards anzeigen.
- [ ] **Saison-Historie & Erfolge:** Übersicht abgeschlossener Saisons mit Titeln, besten Major-Resultaten und Karriere-Meilensteinen des Users.
- [ ] **Optionale Non-Ranking-Events:** Integration von *Premier League*, *World Masters* und *World Series of Darts (inkl. Finals)*.
- [ ] **Stats Ranglisten:** Saisonstatistiken/Ranglisten zeigen Spieler Sortiert nach AVG, first 9, score-to-170, checkout-%, 180er.
- [ ] **Weitere Spiele implementieren:**
  - [ ] Bulls-eye Challenge
  - [ ] 121 - mit Speicher-Funktion und niedrigen Start (1, 21, 41) und Statistik-Speicherung
- [ ] Live Auslosungen bei open draw turnieren (UK Open, European Open)
- [ ] Head-to-Head Historie, bei noch nicht gespielten spielen
- [ ] Bei noch nicht gestarteten turnieren eine Leere dunkle Halle anzeigen
- [ ] Turnierdatum anzeigen

### 2. Spielerdatenbank & CSV-Pipeline (`scripts/`)
- [ ] **Python-Generator-Script ins Repo aufnehmen (`scripts/`):**
    - [ ] Gewichtete Skill-Berechnung aus den Preisgeldern der letzten Jahre statt reiner Gesamtsumme.
    - [ ] Manuelle Skill-Overrides im Script oder bessere Logik der Skillberechnung (z. B. für Top-Spieler mit wenig Turnierteilnahmen wie Gary Anderson).
- [ ] **Spieler-Verwaltung in der App & Import-Logik:**
    - [ ] Spieler in der App bearbeitbar machen & eigene Custom-Spieler anlegen (`is_custom` / `manual_skill_override` schützen vor CSV-Überschreibung). Spieler-Stärken in der app durch hoch/runterschieben. So bleiben die Anzahl Spieler pro Level immer gleich.
    - [ ] Spieler-Profile erweitern (Geburtsdatum, Spielerbild/Avatar).
    - [x] Soft-Delete (`is_active = false`) beim CSV-Import für ausgeschiedene Spieler (Tourcard in Stammdaten entziehen, laufende Karrieren sauber auslaufen lassen).
    - [ ] Erweiterte regionale Qualifier-Pools für die WM und weitere Turniere (Women's Series, Asian Tour, African Qualifier, Challenge/Development Tour).

---

## 📊 CSV-Spielerdatenbank & Updates (`darts_rankings.csv`)

Die App importiert beim ersten Start die Spielerdaten aus `app/src/main/assets/darts_rankings.csv` und  `app/src/main/assets/initial_placements.csv` in die lokale Room-Datenbank.
- 💡 **Anleitung für Updates:** Wie du die CSV Dateien aktualisiert und die `CURRENT_CSV_VERSION` in `AppDatabase.kt` anpasst, findest du direkt in der [System-Architektur & Datenmodell Dokumentation (Abschnitt 3.1)](docs/ARCHITEKTUR.md#31-anleitung-so-führst-du-ein-update-der-spielerdaten-durch).
