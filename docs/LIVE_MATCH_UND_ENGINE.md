# 🎯 Fachkonzept: Live-Match & Match-Engine (Walk-On App)

Dieses Dokument definiert die Architektur, die Interaktionsabläufe und die Fachregeln für das **Live-Match**, die **manuelle Dart-Eingabe**, die **Match-Engine** sowie die **Bot- und Scolia-Anbindung** in der **Walk-On App**.

---

## 🏗️ 1. Architektur-Grundprinzip (Single Entry Point)

Alle drei Eingabequellen eines Matches – **manuelle Dart-Eingabe**, **Bot-Simulation** und **Scolia-Kamera** – nutzen **ein und denselben Eingang** in der zentralen `MatchEngine` (`domain/match/`):

```
[ Manuelle Eingabe (Touch-Board) ] ──┐
[ Bot-Simulator (CPU-Würfe)      ] ──┼──▶ [ MatchEngine (domain/match/) ] ──▶ [ LiveMatchViewModel / UI ]
[ Scolia WebSocket (Live-Sensor) ] ──┘
```

* **Einzel-Dart-Tracking:** Jeder Dart wird einzeln mit Sektor (`"T20"`, `"D16"`, `"5"`, `"25"`, `"Bull"`, `"MISS"`), Punktzahl und normierten Dartboard-Koordinaten `(x, y)` verarbeitet.
* **Korrekturfähigkeit:** Innerhalb einer laufenden 3-Dart-Aufnahme lassen sich bereits erfasste Darts jederzeit antippen und korrigieren, bevor die Aufnahme abgeschlossen wird (identisch für manuelle Eingabe und Scolia-Fehlwürfe).

---

## 📱 2. Stufe 1: Manuelle Dart-Eingabe & Live-Match-UI

### 2.1 Die 3 Wurfpunkte-Kacheln (`cardDart1`, `cardDart2`, `cardDart3`)
Die drei Kacheln unterhalb des Dartboards steuern den Zustand der aktuellen 3-Dart-Aufnahme:

1. **Zustand „Offen / Noch nicht erfasst“:**
   * Dunkler/schwarzer Hintergrund (`@color/anthrazit_container`) mit rotem Rahmen (`@color/rot_haupt`).
   * Zeigt keinen Punktwert bzw. einen Platzhalter (`-`) oder – bei aktivierten Checkout-Vorschlägen – den empfohlenen Zielsektor.
2. **Zustand „Erfasst“:**
   * Roter Hintergrund (`bg_dart_card_red.xml`).
   * Zeigt die erzielten Punkte (z. B. `60`) und den getroffenen Sektor (z. B. `T20`).
3. **Zustand „Aktiv in Bearbeitung“ (Fokus):**
   * Die Kachel, für die gerade das Eingabe-Dartboard geöffnet ist (`activeDartInputIndex = 0, 1` oder `2`), wird optisch **vergrößert und hervorgehoben**, damit eindeutig erkennbar ist, welcher Dart erfasst oder korrigiert wird.
4. **Interaktion & Korrektur:**
   * **Jede** der 3 Kacheln ist jederzeit klickbar – sowohl im offenen Zustand (Ersterfassung) als auch im bereits roten Zustand (nachträgliche Korrektur eines einzelnen Darts).
   * Beim Antippen einer Kachel öffnet sich das Eingabe-Dartboard gezielt für diesen Dart (`dartIndex`).

### 2.2 Vollbild-Eingabe-Dartboard (`InputDartboardView`)
Beim Antippen einer Dart-Kachel öffnet sich ein großflächiges Eingabe-Dartboard über die volle Bildschirmbreite. Damit Doppelfelder, Triple-Felder und Bullseye zuverlässig mit dem Finger getroffen werden können, verwendet das Eingabe-Board **künstlich verbreiterte Trefferzonen** (normierter Radius `r` vom Mittelpunkt, wobei `r = 1.00` dem äußeren Rand des Double-Rings entspricht):

| Ring / Zone      | Normierter Radius `r` | Ring-Breite | Wertung         |
|:-----------------|:----------------------|:------------|:----------------|
| **Bullseye**     | `0.00` bis `0.12`     | `0.12`      | `50` (`"Bull"`) |
| **Outer Bull**   | `0.12` bis `0.24`     | `0.12`      | `25` (`"25"`)   |
| **Inner Single** | `0.24` bis `0.50`     | `0.26`      | `1 × Sektor`    |
| **Triple-Ring**  | `0.50` bis `0.62`     | `0.12`      | `3 × Sektor`    |
| **Outer Single** | `0.62` bis `0.88`     | `0.26`      | `1 × Sektor`    |
| **Double-Ring**  | `0.88` bis `1.00`     | `0.12`      | `2 × Sektor`    |
| **Miss**         | `> 1.00` (Zahlenring) | —           | `0` (`"MISS"`)  |

* **Bull-Off-Modus (`isBullOffMode == true`):** Während des Ausbullens zeigt `InputDartboardView` ausschließlich Bullseye, Outer Bull (25) und den äußeren Miss-Ring in derselben absoluten Größe; jeder Treffer außerhalb des Outer Bull zählt als `MISS` (`0`).
* **Sektor-Berechnung:** Der Winkel um den Mittelpunkt bestimmt wie beim Standard-Dartboard einen der 20 Sektoren (`20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5`, jeweils `18°` breit, mit der `20` mittig oben bei `-90°`).
* **Trefferpunkt-Mapping auf das Anzeige-Board:** Damit der gesetzte Dart auf dem kleinen Haupt-Dartboard (`DartboardView`) und in der Zoom-Kachel (`DartZoomView`) optisch im richtigen Ring landet, wird der normierte Radius beim Speichern des `DartHitPoint` auf die echten Board-Proportionen gemappt.

### 2.3 Ablauf beim Antippen & Vorwärts-Sprung
1. Tippt der User auf das Eingabe-Dartboard, wird der getroffene Sektor/Score sofort für den aktuell gewählten `activeDartInputIndex` übernommen (inkl. Aktualisierung der Dart-Kachel, des Haupt-Dartboards und der Zoom-Kachel).
2. **Automatischer Vorwärts-Sprung (ohne Rückwärts-Schleife):**
   * Nach Dart 1 (`index == 0`), wenn Dart 2 (`index == 1`) noch offen ist ➔ weiter zu Dart 2.
   * Nach Dart 2 (`index == 1`), wenn Dart 3 (`index == 2`) noch offen ist ➔ weiter zu Dart 3.
   * Nach Dart 3 (`index == 2`) oder wenn der direkte Nachfolger bereits erfasst war ➔ Eingabe-Overlay schließt sich automatisch.

### 2.4 Abschluss der Aufnahme („Fertig“-Button & automatisches Scolia-Takeout)
* **Manuelle Eingabe:** Sobald **alle 3 Dart-Kacheln erfasst (rot)** sind oder durch Checkout/Bust ein **vorzeitiges Leg-Ende** eintritt, erscheint unterhalb der 3 Dart-Kacheln der primäre Spielfortschritts-Button **„Fertig“** (`@style/Widget.WalkOn.Button.AdvanceGame`).
* **Scolia-Sensor:** Sobald `ScoliaEvent.TakeoutFinished` eintrifft und mindestens ein Dart in der laufenden Aufnahme erfasst ist (und kein manuelles Touch-Overlay geöffnet ist), wird die Aufnahme automatisch abgeschlossen.

### 2.5 Korrektur vorheriger Aufnahmen im laufenden Leg (Rewind via Long-Click)
* **Auslöser:** Ein langer Druck (Long-Click) auf eine bereits abgeschlossene eigene Aufnahme in der Leg-Wurf-Historie (gesperrt während eines laufenden Bot-Zugs) öffnet einen Bestätigungsdialog.
* **Ablauf & Wiederherstellung:** Nach Bestätigung werden alle Würfe ab einschließlich der gewählten Aufnahme im aktuellen Satz und Leg aus `match_throws` gelöscht, der Spielstand deterministisch über `MatchEngine.restoreFromThrows` rekonstruiert und die bis zu 3 Darts der gewählten Aufnahme wieder in die Dart-Kacheln geladen, sodass einzelne Darts direkt korrigiert werden können.

---

## ⚙️ 3. Stufe 2: `MatchEngine`, PDC-Ausbullen & 501-Regelwerk

### 3.1 PDC-Ausbullen (`MatchPhase.BULL_OFF`)
* **Wer wirft zuerst?** Gemäß PDC-Regeln wirft der in der aktuellen **Order of Merit (`OOM`) höher platzierte Spieler** beim Ausbullen zuerst auf das Bull (bei gleichem/keinem Rang `player1Id`).
* **Wertung:** Es zählen ausschließlich **`Bull` (`50`)** und **`25` (`25`)**. Jeder andere Treffer auf dem Eingabe-Board wird beim Ausbullen als **`MISS` (`0`)** gewertet.
* **Scolia-Ausbullen:** Wirft der User beim Ausbullen über Scolia, setzt `ThrowDetected` den Treffer in die Vorschau und schließt das Eingabe-Overlay; `TakeoutFinished` (nach dem Herausziehen des Pfeils) bestätigt den Ausbull-Wurf in der `MatchEngine`.
* **Visuelle Runden-Leiste & Bot-Timing:** Jede Ausbull-Runde zeigt oben unter den Spieler-Kacheln mittig die Treffer-Grafiken beider Spieler (Fragezeichen für ausstehenden Wurf, farbig hervorgehobenes Bull/25 bzw. ausgegrautes Miss; ältere Runden wandern bei Gleichstand animiert nach außen). Wirft die CPU, greifen die konfigurierten Verzögerungen (`botDelayFirstDartMs` vor dem Wurf und `botDelayTakeoutMs` vor dem Spieler-/Rundenwechsel); nach einem User-Wurf erfolgt kein künstlicher Takeout-Delay.
* **Persistenz des Ausbull-Siegers:** Sobald das Ausbullen entschieden ist, wird `starterPlayerId` direkt am `TournamentMatch` in Room gespeichert (`MatchEngine.startMatchWithStarter`), sodass ein verlassenes Match ohne erneutes Ausbullen fortgesetzt wird.
* **Gleichstand-Regel:** Werfen beide Spieler denselben Wert (`50 vs. 50`, `25 vs. 25` oder `0 vs. 0`), wird das Ausbullen in **umgekehrter Wurf-Reihenfolge** wiederholt, bis ein eindeutiger Sieger feststeht.
* **Anwurf-Wechsel:** Der Gewinner des Ausbullens startet Leg 1 (und Satz 1). Danach wechselt der Anwurf durchgehend Leg für Leg (bzw. Satz für Satz) ab – **kein erneutes Ausbullen vor dem Entscheidungs-Leg**.

### 3.2 501-Regeln, Double-In / Double-Out & Vorzeitiges Leg-Ende
* **Double-In (`MatchFormatType.SETS_DOUBLE_IN_OUT`, World Grand Prix):** Zu Beginn jedes Legs werden geworfene Punkte erst gezählt, sobald ein Dart ein **Doppelfeld (`D1..D20`)** oder **Bullseye (`50`)** trifft (dieser Dart zählt bereits mit).
* **Double-Out (alle Formate):** Ein Leg kann nur mit einem **Doppelfeld (`D1..D20`)** oder **Bullseye (`50`)** beendet werden (`25` zählt *nicht* als Double-Out).
* **Bust-Regel:** Fällt der Reststand auf `< 0`, `== 1` oder `== 0` ohne gültiges Doppel, wird die gesamte Aufnahme als **BUST** gewertet (`0` Punkte, Reststand wird auf den Stand vor der Aufnahme zurückgesetzt, `3` geworfene Darts werden gezählt).
* **Vorzeitiges Leg-Ende:** Tritt bereits mit dem **1. oder 2. Dart** ein Checkout oder Bust ein, schließt sich das Eingabe-Board sofort und der **„Fertig“**-Button erscheint (bzw. bei Scolia erfolgt der Abschluss automatisch bei `TakeoutFinished`).
* **Legs, Sets & Two-Clear-Legs-Regel:** Gemäß `MatchDistance` (`bestOf`, `legsPerSet`, `twoClearLegsRule` mit max. 3 Verlängerungs-Legs bis Sudden Death).

### 3.3 Automatische Checkout-Darts-Auswertung & Live-Statistiken
* **Einheitliche geometrische Erkennung (`MatchEngine.isCheckoutAttemptDart`):** Sowohl für Scolia-Würfe als auch für manuelle Touch-Eingaben und Korrekturen ermittelt `MatchEngine.evaluateCurrentTurn` (`estimatedCheckoutDarts`) automatisch ohne Dialog, wie viele Darts einer Aufnahme auf ein Doppel bzw. Bullseye geworfen wurden (ausgewertet erst beim Abschluss der Aufnahme, sodass nachträgliche Korrekturen an den Dart-Kacheln immer exakt berücksichtigt werden):
  1. **1-Dart-Finish-Voraussetzung:** Unmittelbar vor dem Dart muss ein 1-Dart-Checkout möglich gewesen sein (`remainingBefore == 50` oder gerade Zahl `2..40`, und `!needsDoubleIn`).
  2. **Stufe 1 – Zielkreis des direkten Doppels (`80,0 mm` Radius):** Liegt der Einschlagpunkt innerhalb eines Kreises mit Radius `80,0 mm` um das direkte Ziel-Doppel (`(0, 0)` bei `50` Rest bzw. `DOUBLE_CENTERS_MM[remainingBefore / 2]` bei `166,0 mm`), wird der Dart sofort als **Checkout-Versuch (`true`)** gewertet (so zählt z. B. ein Fehlwurf in die `2` direkt neben `D17` bei `34` Rest korrekt als Checkout-Versuch).
  3. **Stufe 2 – Umstell-Kreise auf Doppel (`50,0 mm` Radius um äußere Single-Mitte `134,5 mm`):** Liegt der Dart nicht im Zielkreis des direkten Doppels, aber innerhalb eines `50,0 mm`-Kreises um den äußeren Single-Mittelpunkt eines Sektors `s` (`1..20`), der einen geraden Rest `remainingBefore - s` im Bereich `2..40` (ein echtes Doppel `D1..D20`) hinterlässt, wird der Dart als **Stellen (`false`)** und **nicht** als Checkout-Versuch gewertet.
  4. **Fallback:** Alle übrigen Würfe bei möglichem 1-Dart-Finish (oder Würfe ohne Koordinaten) zählen als **Checkout-Versuch (`true`)**.
* **Erfasste Live-Statistiken:** 3-Dart-Average, First-9-Average (erste 3 Aufnahmen pro Leg), aufnahmebasierte Scoring-Averages (`beginnScore > 170` und `> 100`, inkl. Bust-Aufnahmen mit 3 Darts / 0 Punkten), Checkout-Treffer/Versuche & Quote (`%`), exklusive Score-Klassen (`60–79`, `80–99`, `100–119`, `120–139`, `140–159`, `160–179`, `180`), High Finish, `100+ Finishes`, gewonnene/verlorene Sets & Legs, Breaks (gewonnene Legs gegen den Anwurf) sowie Best-/Worst-Leg-Darts für gewonnene Legs.
* **Datenbank-Abschluss & Auswertung:** Sobald ein Spieler die benötigten Legs/Sets erreicht hat (`MatchPhase.MATCH_FINISHED`), wird das Match-Ergebnis samt Spielerstatistiken über `CompleteMatchUseCase.completeLiveMatch(...)` atomar gespeichert (Turnierbaum & Preisgeld werden automatisch fortgeschrieben) und über `MatchStatsDialog` angezeigt.
* **Persistenz in Room (`match_throws` & `match_player_stats`):**
  * Jeder geworfene Dart eines Live-Matches wird unmittelbar nach Abschluss einer Aufnahme (`commitTurn`) mit Sektor, Punktzahl, normierten Board-Koordinaten `(hitX, hitY)`, Reststand vor/nach dem Wurf, Anwurf-Kennzeichnung (`isLegStarter`) sowie Bust-/Checkout-/Checkout-Versuchs-Markierung in `match_throws` gespeichert (`LiveMatchViewModel`).
  * Bei Match-Ende (`finalizeMatch`) werden die aggregierten Spielerstatistiken atomar in `match_player_stats` gespeichert.
  * Simulierte CPU-vs.-CPU-Matches (`CompleteMatchUseCase`) nutzen denselben geometrischen `BotThrowGenerator`, schreiben aber wegen der Datenmenge **keine** Einzelwürfe in `match_throws`, sondern speichern ausschließlich die aggregierten Match-Statistiken in `match_player_stats`.

---

## 🤖 4. Stufe 3: Geometrische Bot-Wurf-Engine & Animation

* **2D-Wurf-Simulation (siehe [BOT_SIMULATION.md](BOT_SIMULATION.md)):** `BotThrowGenerator` (`domain/match/`) erzeugt über ein 2D-Millimeter-Streuungsmodell (inkl. Tagesform und situativen Druckfaktoren) realistische 3-Dart-Aufnahmen samt Board-Koordinaten `(hitX, hitY)` und `checkoutDartsInTurn` für Live-Matches und CPU-Turniersimulationen. `LiveMatchViewModel` steuert im Live-Match den zeitlichen Ablauf über die in `SettingsManager` konfigurierbaren Verzögerungen (`Erster Dart`, `Folgedarts`, `Herausziehen`) und sperrt währenddessen die manuelle Eingabe.
* **CPU-Wurf-Animation & Takeout-Anzeige (Konfigurierbar in `SettingsManager`):**
  * Bei aktivierter Einstellung *„CPU-Wurf Animation“* (`showCpuThrowAnimation`, Standard: `true`) fliegt bei Bot-Würfen (inkl. CPU-Ausbullen) ein perspektivischer 2D-Dart ins Anzeige-Dartboard, sofern die jeweilige Wurf-Verzögerung (`botDelayFirstDartMs` bzw. `botDelayNextDartMs`) mindestens `400 ms` beträgt (darunter wird die Animation übersprungen).
  * Bei zusätzlich aktiver Option *„CPU-Darts bleiben“* (`keepCpuDartsInBoard`, Standard: `true`) bleiben die getroffenen Bot-Darts ohne zusätzliche Treffermarkierung im Board stecken, bis die Pfeile herausgezogen werden (in den Zoom-Kacheln bleiben die Trefferpunkte sichtbar).

---

## 🎯 5. Stufe 4: Scolia Hardware-Integration

* **Sensor-Anbindung (siehe [SCOLIA_ARCHITEKTUR_UND_KERNKONZEPT.md](SCOLIA_ARCHITEKTUR_UND_KERNKONZEPT.md)):** `LiveMatchViewModel` abonniert `scoliaRepository.scoliaEvents`, wandelt Treffer über `ScoliaDomainMapper` in `DartThrowInput` um (mit Vorrang des Sektor-Strings vor den Millimeter-Koordinaten), verarbeitet Ausbullen (`BULL_OFF`) und reguläre Aufnahmen (`IN_PROGRESS`), sperrt Scolia-Events während laufender Bot-Züge (`_isBotTurnActive`) und schließt die User-Aufnahme bei `ScoliaEvent.TakeoutFinished` automatisch ab. Der Scolia-Browser selbst wird dauerhaft stummgeschaltet (`ScoliaWebViewManager`), damit eigene Caller-Ansagen nicht überlagert werden.

---

## 🔊 6. Stufe 5: Caller-Sprachansagen (`CallerVoiceEngine`)

* **Dynamische Caller-Auswahl & Persistenz:** `CallerVoiceEngine` (`audio/`) scannt alle Unterordner unter `assets/caller/<CallerName>/`, wählt vor dem Match zufällig einen Caller aus und speichert diesen am `TournamentMatch.callerName`, sodass unterbrochene Matches mit derselben Stimme fortgesetzt werden (über `SettingsManager.callerVoiceEnabled` ein-/ausschaltbar, Standard: aktiv).
* **Sequenzielle Wiedergabe & Ansage-Regeln:** Eine FIFO-Warteschlange spielt alle WAV-Ansagen strikt nacheinander ohne Überlappung ab (fehlende Dateien werden still übersprungen):
  * **Anwurf-Ansage (`tf_player1.wav` / `tf_player2.wav`):** Zu Beginn von Leg 1 (nach Ausbullen) sowie zu Beginn jedes weiteren Legs/Sets.
  * **Punkte-Ansage (`announce/<score>.wav` & zufällige `180v1..3.wav`):** Mit `0,2 s` Verzögerung, sobald alle 3 Darts stecken, ein Bust vorliegt oder ein Dart korrigiert wurde (entfällt bei Checkout).
  * **Checkout-Anforderung (`you_require/<rest>.wav`):** Bei Zugwechsel auf ein gültiges Finish (`2..170` ohne Bogey-Zahlen).
  * **Leg-, Satz- & Match-Gewinn (`game_shot/gl_*.wav`, `gls_*.wav`, `gsm.wav`):** Exklusiv für die höchste erreichte Stufe (Match vor Satz vor Leg; Leg-Zählung startet pro Satz neu), gefolgt von `0,5 s` Pause vor der nächsten Anwurf-Ansage.
