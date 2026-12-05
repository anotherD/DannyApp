# 🎯 Fachkonzept: Live-Match & Match-Engine (Walk-On App)

Dieses Dokument definiert die Architektur, die Interaktionsabläufe und die Fachregeln für das **Live-Match**, die **manuelle Dart-Eingabe**, die **Match-Engine** sowie die spätere **Bot- und Scolia-Anbindung** in der **Walk-On App**.

---

## 🏗️ 1. Architektur-Grundprinzip (Single Entry Point)

Alle drei Eingabequellen eines Matches – **manuelle Dart-Eingabe**, **Bot-Simulation** und **Scolia-Kamera** – nutzen **ein und denselben Eingang** in der zentralen `MatchEngine` (`domain/`):

```
[ Manuelle Eingabe (Touch-Board) ] ──┐
[ Bot-Simulator (CPU-Würfe)      ] ──┼──▶ [ MatchEngine (domain/) ] ──▶ [ LiveMatchViewModel / UI ]
[ Scolia WebSocket (Live-Sensor) ] ──┘
```

* **Einzel-Dart-Tracking:** Jeder Dart wird einzeln mit Sektor (`"T20"`, `"D16"`, `"S5"`, `"25"`, `"Bull"`, `"MISS"`), Punktzahl und normierten Dartboard-Koordinaten `(x, y)` verarbeitet.
* **Korrekturfähigkeit:** Innerhalb einer laufenden 3-Dart-Aufnahme lassen sich bereits erfasste Darts jederzeit antippen und korrigieren, bevor die Aufnahme abgeschlossen wird (identisch für manuelle Eingabe und Scolia-Fehlwürfe).

---

## 📱 2. Stufe 1: Manuelle Dart-Eingabe & Live-Match-UI

### 2.1 Die 3 Wurfpunkte-Kacheln (`cardDart1`, `cardDart2`, `cardDart3`)
Die drei Kacheln unterhalb des Dartboards steuern den Zustand der aktuellen 3-Dart-Aufnahme:

1. **Zustand „Offen / Noch nicht erfasst“:**
   * Dunkler/schwarzer Hintergrund (`@color/anthrazit_container`) mit rotem Rahmen (`@color/rot_haupt`).
   * Zeigt keinen Punktwert bzw. einen Platzhalter (`-`).
2. **Zustand „Erfasst“:**
   * Roter Hintergrund (`bg_dart_card_red.xml`).
   * Zeigt die erzielten Punkte (z. B. `60`) und den getroffenen Sektor (z. B. `T20`).
3. **Zustand „Aktiv in Bearbeitung“ (Fokus):**
   * Die Kachel, für die gerade das Eingabe-Dartboard geöffnet ist (`activeDartIndex = 0, 1` oder `2`), wird optisch **vergrößert und hervorgehoben** (z. B. leichte Skalierung + weißer/heller Rahmen), damit eindeutig erkennbar ist, welcher Dart erfasst oder korrigiert wird.
4. **Interaktion & Korrektur:**
   * **Jede** der 3 Kacheln ist jederzeit klickbar – sowohl im offenen Zustand (Ersterfassung) als auch im bereits roten Zustand (nachträgliche Korrektur eines einzelnen Darts).
   * Beim Antippen einer Kachel öffnet sich das Eingabe-Dartboard gezielt für diesen Dart (`dartIndex`).

### 2.2 Vollbild-Eingabe-Dartboard (Finger-optimierte Trefferzonen)
Beim Antippen einer Dart-Kachel öffnet sich ein großflächiges Eingabe-Dartboard über die volle Bildschirmbreite. Damit Doppelfelder, Triple-Felder und Bullseye zuverlässig mit dem Finger getroffen werden können, verwendet das Eingabe-Board **künstlich verbreiterte Trefferzonen** (normierter Radius `r` vom Mittelpunkt, wobei `r = 1.00` dem äußeren Rand des Double-Rings entspricht):

| Ring / Zone | Normierter Radius `r` | Ring-Breite | Wertung |
| :--- | :--- | :--- | :--- |
| **Bullseye** | `0.00` bis `0.12` | `0.12` | `50` (`"Bull"`) |
| **Outer Bull** | `0.12` bis `0.24` | `0.12` | `25` (`"25"`) |
| **Inner Single** | `0.24` bis `0.50` | `0.26` | `1 × Sektor` |
| **Triple-Ring** | `0.50` bis `0.62` | `0.12` | `3 × Sektor` |
| **Outer Single** | `0.62` bis `0.88` | `0.26` | `1 × Sektor` |
| **Double-Ring** | `0.88` bis `1.00` | `0.12` | `2 × Sektor` |
| **Miss** | `> 1.00` (Zahlenring) | — | `0` (`"MISS"`) |

* **Sektor-Berechnung:** Der Winkel um den Mittelpunkt bestimmt wie beim Standard-Dartboard einen der 20 Sektoren (`20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5`, jeweils `18°` breit, mit der `20` mittig oben bei `-90°`).
* **Trefferpunkt-Mapping auf das Anzeige-Board:** Damit der gesetzte Dart auf dem kleinen Haupt-Dartboard (`DartboardView`) und in der Zoom-Kachel (`DartZoomView`) optisch im richtigen Ring landet, wird der normierte Radius beim Speichern des `DartHitPoint` auf die echten Board-Proportionen gemappt.

### 2.3 Ablauf beim Antippen & Auto-Advance
1. Tippt der User auf das Eingabe-Dartboard, wird der getroffene Sektor/Score sofort für den aktuell gewählten `activeDartIndex` übernommen (inkl. Aktualisierung der Dart-Kachel, des Haupt-Dartboards und der Zoom-Kachel).
2. **Automatischer Sprung zum nächsten offenen Dart:** Gibt es in der aktuellen Aufnahme noch mindestens einen weiteren **offenen** Dart (z. B. Dart 1 wurde erfasst ➔ Dart 2 ist noch offen; oder Dart 2 wurde erfasst ➔ Dart 3 ist noch offen), bleibt das Eingabe-Dartboard geöffnet und wechselt direkt auf den nächsten offenen Dart (inkl. Hervorhebung der entsprechenden Kachel).
3. **Automatisches Schließen:** Sind nach der Eingabe alle 3 Darts erfasst (oder wurde ein bereits erfasster Dart korrigiert, während alle anderen schon erfasst waren), schließt sich das Eingabe-Dartboard automatisch.

### 2.4 Abschluss der Aufnahme („Fertig“-Button)
* Sobald **alle 3 Dart-Kacheln erfasst (rot)** sind, erscheint unterhalb der 3 Dart-Kacheln der primäre Spielfortschritts-Button **„Fertig“** (`@style/Widget.WalkOn.Button.AdvanceGame`).
* Solange weniger als 3 Darts erfasst sind, bleibt der „Fertig“-Button ausgeblendet.
* Beim Klick auf **„Fertig“** wird die 3-Dart-Aufnahme abgeschlossen (in Stufe 1 vorerst über eine dedizierte Controller-/ViewModel-Methode mit `TODO`-Hook für die spätere `MatchEngine` und DB-Persistenz; die 3 Kacheln werden danach wieder auf den offenen Zustand zurückgesetzt).

---

## 🔜 3. Ausblick: Nächste Ausbaustufen (Noch zu spezifizieren)

Die folgenden Bausteine werden schrittweise nach Umsetzung und Test von Stufe 1 ergänzt:

* **Stufe 2 – `MatchEngine` & 501-Regelwerk:**
  * Restpunkte-Berechnung (`501`), Bust-Regel, Double-In / Double-Out (gemäß `MatchFormatType.SETS_DOUBLE_IN_OUT`), Legs & Sets (gemäß `MatchDistance` und `twoClearLegsRule`), Anwurf-Reihenfolge (Bull-Off / Wechsel) sowie Live-Statistiken (3-Dart-Average, First-9-Average, Checkout-Quote).
  * Datenbank-Persistenz bei Match-Ende (`CompleteMatchUseCase`).
* **Stufe 3 – Bot-Wurf-Engine:**
  * Realistische 3-Dart-Aufnahmen des CPU-Gegners gesteuert über `Career.level` und `SkillLevel` mit Streuungsmodell und Trefferpunkten auf dem Board.
* **Stufe 4 – Scolia Hardware-Integration:**
  * Anbindung der `ScoliaEvent`-Streams (`ThrowDetected`, `TakeoutFinished`, `GameEnded`) an dieselbe `MatchEngine` inklusive manueller Korrekturmöglichkeit über die 3 Dart-Kacheln.
