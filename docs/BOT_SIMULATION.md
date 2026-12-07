# 🎯 Fachkonzept: Geometrische Bot-Simulation & Kalibrierung (Walk-On App)

Dieses Dokument definiert das mathematische 2D-Geometriemodell, die Zielauswahl (Scoring, Setup, Checkouts), die psychologischen Streuungsfaktoren sowie die Kalibrierungs-Zielkorridore für den einheitlichen CPU-Bot (`BotThrowGenerator`).

---

## 🏗️ 1. Architektur-Grundsatz: Ein einziger geometrischer Bot

* **Single Source of Truth (`BotThrowGenerator`):** Sowohl Live-Matches gegen den menschlichen User (`LiveMatchViewModel`) als auch simulierte CPU-vs.-CPU-Turniermatches (`CompleteMatchUseCase`) nutzen **denselben** geometrischen 2D-Wurfsimulator.
* **Speicher- und Performance-Regel (Room DB):**
  * **Live-Matches (`USER_ID` beteiligt):** Jeder geworfene Dart (inkl. `hitX`, `hitY`) wird nach Abschluss einer Aufnahme in `match_throws` gespeichert (für Wurf-Historie, Rewind und Detail-Analysen) und bei Match-Ende in `match_player_stats` aggregiert.
  * **Simulierte CPU-vs.-CPU-Matches:** Schreiben **keine** Einzelwürfe in `match_throws` (verhindert zehntausende Datenbankzeilen pro Turnier), sondern speichern ausschließlich das Match-Ergebnis und die aus den simulierten Würfen aggregierten Kennzahlen in `match_player_stats`.

---

## 📐 2. 2D-Dartboard-Geometrie & Treffermodell (in Millimetern)

Die Simulation berechnet jeden Dart in echten Turnier-Millimetern (bezogen auf den äußeren Double-Draht bei `170,0 mm` Radius) und normiert die Einschlagkoordinaten anschließend auf `rDouble = 1.0f` für die Anzeige im `DartboardView` und `DartZoomView`:

| Zone / Ring | Radius in mm (`r_mm`) | Normierter Radius (`r / 170`) | Wertung |
| :--- | :--- | :--- | :--- |
| **Bullseye (Inner Bull)** | `0,0` bis `6,35 mm` | `0.000` bis `0.0374` | `50` (`"Bull"`) |
| **Outer Bull (Single Bull)** | `6,35` bis `15,9 mm` | `0.0374` bis `0.0935` | `25` (`"25"`) |
| **Inner Single** | `15,9` bis `99,0 mm` | `0.0935` bis `0.5824` | `1 × Sektor` |
| **Triple-Ring** | `99,0` bis `107,0 mm` | `0.5824` bis `0.6294` | `3 × Sektor` (Mitte: `103,0 mm`) |
| **Outer Single** | `107,0` bis `162,0 mm` | `0.6294` bis `0.9529` | `1 × Sektor` |
| **Double-Ring** | `162,0` bis `170,0 mm` | `0.9529` bis `1.0000` | `2 × Sektor` (Mitte: `166,0 mm`) |
| **Miss** | `> 170,0 mm` | `> 1.0000` | `0` (`"MISS"`) |

* **Sektor-Geometrie:** 20 gleich breite Segmente zu je `18°` (`20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5`), beginnend bei `-90°` (oben) für die `20`.
* **2D-Normalverteilung:** Aus dem gewählten Zielpunkt $(x_{	ext{ziel}}, y_{	ext{ziel}})$ (in mm) und der effektiven Standardabweichung $\sigma_{	ext{eff}}$ (in mm) wird der Einschlagpunkt per Box-Muller-Transformation ermittelt:
  $$x_{	ext{hit}} = x_{	ext{ziel}} + \mathcal{N}(0, \sigma_{	ext{eff}}^2), \quad y_{	ext{hit}} = y_{	ext{ziel}} + \mathcal{N}(0, \sigma_{	ext{eff}}^2)$$
  Dadurch ergeben sich Streuungen in Nachbarsektoren (z. B. S5/S1 oder 12/18 bei schwächeren Spielern), Single-Treffer statt Doppel (inkl. automatischem Herunterstellen) sowie versehentliche Treffer im Zahlenring organisch aus der Board-Geometrie.

---

## 🧠 3. Zielauswahl & Checkout-Logik

1. **Double-In-Phase (`SETS_DOUBLE_IN_OUT` und `!hasDoubledIn`):** Ziel ist `D20` (Mitte bei `166,0 mm`, `-90°`).
2. **Direkter 1-Dart-Checkout (`50` oder gerade Zahl `2..40`):**
   * Bei `50`: Ziel ist `Bullseye` (`0, 0`).
   * Bei geradem Rest `2..40`: Ziel ist das entsprechende Doppelfeld `D(rest / 2)` (Mitte bei `166,0 mm`).
3. **Setup-Phase (`41..170` Rest):**
   * Bei `41..60` (außer `50`): Ziel ist das Single-Feld `rest - 40` (um `D20` zu stellen; bei Fehlwurf in Nachbarfeld ergibt sich automatisch ein neuer Rest wie z. B. `36` / `D18` oder `32` / `D16`).
   * Bei `61..98`: Ziel ist das Triple- oder Single-Feld, das auf `D20` (`40`) oder `D16` (`32`) stellt (z. B. `T19` bei `97`, `T18` bei `94`, `S18` bei `58` -> `40`, `S19` bei `51` -> `32`).
   * Bei `99..170` (inkl. Bogey-Zahlen `159, 162, 163, 165, 166, 168, 169`): Ziel ist das optimale hohe Triple (`T20` bzw. `T19`), um einen Finish-Bereich zu erreichen.
4. **Scoring-Phase (`> 170` Rest):**
   * Ziel ist `T20` (Mitte bei `103,0 mm`, `-90°`). *(Optionaler Ausbau: Wechsel auf `T19` als Cover-Shot).*

---

## 💓 4. Tagesform & Psychologische Druckfaktoren

Die effektive Streuung eines Wurfs berechnet sich aus der Basis-Streuung des Spielers ($\sigma_{	ext{base}}$) multipliziert mit Tagesform und situativem Druck:

$$\sigma_{	ext{eff}} = \sigma_{	ext{base}} \cdot f_{	ext{form}} \cdot f_{	ext{druck}}$$

1. **Tagesform ($f_{	ext{form}}$):** Wird einmalig pro Match und Bot gezogen (Normalverteilung um `1.00`, Standardabweichung `0.07`, begrenzt auf `[0.85, 1.15]`), sodass derselbe Gegner an verschiedenen Tagen spürbar besser oder schwächer wirft.
2. **Situativer Druck ($f_{	ext{druck}}$):**

| Spielsituation | Multiplikator $f_{	ext{druck}}$ | Wirkung auf das Wurfverhalten |
| :--- | :--- | :--- |
| **Scoring & Setup** (`> 50` bzw. kein 1-Dart-Finish) | `1.00` | Reguläre Grundstreuung ohne Zusatzdruck |
| **Double-In** (Leg-Eröffnung im Double-In-Format) | `1.03` | Leichte Anspannung beim Einstieg ins Leg |
| **Leg-Dart** (1-Dart-Checkout auf Doppel / Bull) | `1.08` | Spürbarer Finish-Druck (ca. −12 % relative Doppelquote) |
| **Set-Dart** (Doppel zum Satzgewinn im Set-Format) | `1.10` | Erhöhter Druck bei Satzentscheidung |
| **Match-Dart** (Doppel zum Matchgewinn) | `1.18` | Maximaler Druck (ca. −25 % relative Doppelquote) |

---

## 📊 5. Kalibrierungs-Zielkorridore (Abgleich mit realen Statistiken)

Die Zuordnung von `Career.level` (`1..25`) und `SkillLevel` (`1..10`) auf $\sigma_{	ext{base}}$ (in mm) wird über einen JVM-Kalibrierungstest (`BotCalibrationTest`) gegen folgende statistische Referenzwerte geprüft:

| Ziel-Average (3-Dart) | Richtwert $\sigma_{	ext{base}}$ (mm) | Erwartete Doppelquote | Erwartete Ø Darts / Leg | Einordnung |
| :--- | :--- | :--- | :--- | :--- |
| **~ 35** | ~ `38 – 41 mm` | ~ `6 % – 8 %` | ~ `42 – 44` | Einsteiger (`Level 3–4`) |
| **~ 45** | ~ `29 – 31 mm` | ~ `10 % – 13 %` | ~ `33 – 35` | Hobbyspieler (`Level 7–8`) |
| **~ 50** | ~ `25 – 27 mm` | ~ `13 % – 16 %` | ~ `29 – 31` | Untere Liga (`Level 9–10`) |
| **~ 60** | ~ `20 – 22 mm` | ~ `18 % – 22 %` | ~ `24 – 26` | Guter Vereinsspieler (`Level 13`) |
| **~ 75** | ~ `14 – 16 mm` | ~ `27 % – 31 %` | ~ `19 – 21` | Oberes Amateurniveau (`Level 18`) |
| **~ 90** | ~ `10,5 – 11,5 mm` | ~ `36 % – 40 %` | ~ `16 – 17` | Tourcard-Niveau (`Level 23`) |
| **~ 98 – 102** | ~ `8,5 – 9,5 mm` | ~ `40 % – 45 %` | ~ `15 – 16` | Weltspitze (`Level 25`, `Skill 10`) |

---

## 🔜 6. Geplante Ausbaustufen (TODO)

* **Match-Phasen & Momentum (Psychologie Stufe 2):** Dynamische Formschwankungen innerhalb eines längeren Matches (z. B. nervöser Start in den ersten Legs, Aufholjagden oder Einbruch nach vergebenen Match-Darts).
* **Cover-Shots auf T19:** Intelligentes Ausweichen auf `T19`, wenn der erste Dart im `T20`-Bereich ungünstig liegt oder der Bot gezielt auf `19` wechselt.
