# 🤖 Fachkonzept: Geometrische Bot-Simulation & Kalibrierung (Walk-On App)

Dieses Dokument beschreibt das 2D-Dartboard-Simulationsmodell, die Zielauswahl (Checkout-Wege), die Tagesform- und Druckfaktoren sowie die Kalibrierung der CPU-Gegner in der **Walk-On App**.

---

## 🎯 1. Architektur-Grundsatz (Einheitlicher 2D-Bot)

* **Single Source of Truth (`BotThrowGenerator` in `domain/match/`):** Sowohl Live-Matches gegen den menschlichen Spieler (`LiveMatchViewModel`) als auch simulierte CPU-vs.-CPU-Matches (`CompleteMatchUseCase`) nutzen **exakt denselben geometrischen 2D-Wurfgenerator**.
* **Persistenz-Regel:**
  * **Live-Matches (`USER_ID` beteiligt):** Jeder geworfene Dart wird einzeln inklusive seiner normierten Board-Koordinaten `(hitX, hitY)` in `match_throws` gespeichert.
  * **Simulierte CPU-Matches:** Laufen zustandslos und ohne UI-Verzögerungen im Speicher ab; es werden **keine** `MatchThrowEntity`-Einzelwürfe in Room geschrieben (Vermeidung unnötiger Datenbankgröße), sondern ausschließlich das Endergebnis und die aus den echten Würfen berechneten aggregierten Kennzahlen in `match_player_stats`.

---

## 📐 2. 2D-Board-Geometrie & Streuungsmodell (in Millimetern)

Die Simulation arbeitet auf den offiziellen Turnier-Maßen eines Standard-Dartboards (bezogen auf den äußeren Double-Draht bei `170,0 mm` Radius):

| Zone / Ring | Radius in mm (vom Zentrum) | Normierter Radius (`170 mm = 1.0`) |
| :--- | :--- | :--- |
| **Bullseye (50)** | `0,00 mm – 6,35 mm` | `0.000 – 0.0374` |
| **Outer Bull (25)** | `6,35 mm – 15,90 mm` | `0.0374 – 0.0935` |
| **Inner Single** | `15,90 mm – 99,00 mm` | `0.0935 – 0.5824` |
| **Triple-Ring** | `99,00 mm – 107,00 mm` (Mitte: `103,0 mm`) | `0.5824 – 0.6294` |
| **Outer Single** | `107,00 mm – 162,00 mm` | `0.6294 – 0.9529` |
| **Double-Ring** | `162,00 mm – 170,00 mm` (Mitte: `166,0 mm`) | `0.9529 – 1.0000` |
| **Miss (Zahlenring)** | `> 170,00 mm` | `> 1.0000` |

* **2D-Normalverteilung:** Aus dem gewählten Zielpunkt $(x_{\text{ziel}}, y_{\text{ziel}})$ (in mm) und der effektiven Standardabweichung $\sigma_{\text{eff}}$ (in mm) wird der Einschlagpunkt per Box-Muller-Transformation ermittelt:
  $$x_{\text{hit}} = x_{\text{ziel}} + \mathcal{N}(0, \sigma_{\text{eff}}^2), \quad y_{\text{hit}} = y_{\text{ziel}} + \mathcal{N}(0, \sigma_{\text{eff}}^2)$$
  Dadurch ergeben sich Streuungen in Nachbarsektoren (z. B. S5/S1 oder 12/18 bei schwächeren Spielern), Single-Treffer statt Doppel (inkl. automatischem Herunterstellen) sowie versehentliche Treffer im Zahlenring organisch aus der Board-Geometrie.

---

## 🧠 3. Zielauswahl & Checkout-Logik

0. **Ausbullen (`BULL_OFF`):** Ziel ist `Bullseye` (`0, 0`) mit regulärer Tagesform-Streuung ($\sigma_{\text{base}} \cdot f_{\text{form}}$, Faktor `1.00`).
1. **Double-In-Phase (`SETS_DOUBLE_IN_OUT` und `needsDoubleIn == true`):** Ziel ist `D20` (Mitte bei `166,0 mm`, `-90°`).
2. **Direkter 1-Dart-Checkout (`50` oder gerade Zahl `2..40`):**
   * Bei `50`: Ziel ist `Bullseye` (`0, 0`).
   * Bei geradem Rest `2..40`: Ziel ist das entsprechende Doppelfeld `D(rest / 2)` (Mitte bei `166,0 mm`).
3. **Setup- & Checkout-Wege (`41..170` Rest über `checkout_routes.json`):**
   * Die vollständigen Wege werden beim App-Start (`WalkOnApp.onCreate`) fail-fast über den `CheckoutTableLoader` aus `app/src/main/assets/checkout_routes.json` geladen (basierend auf der Profi-Tabelle von Ken Berman / Guido Wessendorf).
   * **Abhängig von den verbleibenden Darts der Aufnahme (`dartsLeft`):**
     * **2 Darts übrig (`dartsLeft == 2`):** Es wird zuerst ein direkter 2-Dart-Finish-Weg (`twoDarts`) geprüft (z. B. `61` → `T11` für `D14` inkl. Bull-Ausweichweg, oder `82` → `Bull` für `D16`). Existiert kein 2-Dart-Finish (z. B. bei `99` oder `> 110`), greift der Setup-Shot aus `threeDarts`.
     * **3 Darts oder 1 Dart übrig (`dartsLeft == 3` oder `1`):** Es wird das erste Ziel aus `threeDarts` angespielt (z. B. `61` → `T15` für `D8`, `99` → `T19` für `10 + D16`, Bogey-Zahl `162` → `T19` als Setup).
   * Durch die 2D-Geometrie wird nach jedem einzelnen Dart der tatsächlich getroffene Reststand neu ausgewertet – Fehlwürfe in Nachbarfelder führen organisch zur passenden Folgeroute.
4. **Scoring-Phase (`> 170` Rest):**
   * Ziel ist `T20` (Mitte bei `103,0 mm`, `-90°`). *(Optionaler Ausbau: Wechsel auf `T19` als Cover-Shot).*

---

## 💓 4. Tagesform & Psychologische Druckfaktoren

Die effektive Streuung eines Wurfs berechnet sich aus der Basis-Streuung des Spielers ($\sigma_{\text{base}}$) multipliziert mit Tagesform und situativem Druck:

$$\sigma_{\text{eff}} = \sigma_{\text{base}} \cdot f_{\text{form}} \cdot f_{\text{druck}}$$

1. **Tagesform ($f_{\text{form}}$):** Wird einmalig pro Match und Bot gezogen (Normalverteilung um `1.00`, Standardabweichung `0.07`, begrenzt auf `[0.85, 1.15]`), sodass derselbe Gegner an verschiedenen Tagen spürbar besser oder schwächer wirft.
2. **Situativer Druck ($f_{\text{druck}}$):**

| Spielsituation | Multiplikator $f_{\text{druck}}$ | Wirkung auf das Wurfverhalten |
| :--- | :--- | :--- |
| **Scoring & Setup** (`> 50` bzw. kein 1-Dart-Finish) | `1.00` | Reguläre Grundstreuung ohne Zusatzdruck |
| **Double-In** (Leg-Eröffnung im Double-In-Format) | `1.03` | Leichte Anspannung beim Einstieg ins Leg |
| **Leg-Dart** (1-Dart-Checkout auf Doppel / Bull) | `1.08` | Spürbarer Finish-Druck (ca. −12 % relative Doppelquote) |
| **Set-Dart** (Doppel zum Satzgewinn im Set-Format) | `1.10` | Erhöhter Druck bei Satzentscheidung |
| **Match-Dart** (Doppel zum Matchgewinn) | `1.18` | Maximaler Druck (ca. −25 % relative Doppelquote) |

---

## 📊 5. Kalibrierungs-Zielkorridore (Abgleich mit realen Statistiken)

Die Zuordnung von `Career.level` (`1..25`) und `SkillLevel` (`1..10`) auf $\sigma_{\text{base}}$ (in mm) ist über Ankerpunkte im `BotThrowGenerator` kalibriert und wird im JVM-Test (`BotCalibrationTest` mit 1.000 Legs pro Stufe) gegen reale statistische Zielkorridore geprüft:

| Stufe (`Level` / `Skill`) | Kalibriertes $\sigma_{\text{base}}$ | Erwarteter 3-Dart-Avg | Erwartete Doppelquote | Einordnung |
| :--- | :--- | :--- | :--- | :--- |
| **Level 1 / Skill 5** | `34,00 mm` | `~ 25` (`20–30`) | `~ 3 % – 5 %` | Anfänger |
| **Level 4 / Skill 5** | `27,50 mm` | `~ 31 – 33` | `~ 5 % – 8 %` | Einsteiger |
| **Level 7 / Skill 5** | `21,93 mm` | `~ 38 – 41` | `~ 7 % – 11 %` | Hobbyspieler |
| **Level 10 / Skill 5** | `16,00 mm` | `~ 50` (`46–56`) | `~ 12 % – 16 %` | Untere Liga |
| **Level 13 / Skill 5** | `13,00 mm` | `~ 60 – 62` | `~ 18 % – 22 %` | Guter Vereinsspieler |
| **Level 16 / Skill 5** | `11,08 mm` | `~ 70` | `~ 23 % – 27 %` | Oberes Amateurniveau |
| **Level 19 / Skill 5** | `9,36 mm` | `~ 80` | `~ 28 % – 32 %` | Q-School / Semi-Profi |
| **Level 22 / Skill 5** | `8,04 mm` | `~ 85 – 86` | `~ 30 % – 35 %` | Tourcard-Niveau |
| **Level 25 / Skill 5** | `7,40 mm` | `~ 92` | `~ 33 % – 38 %` | PDC-Tour-Durchschnitt |
| **Level 25 / Skill 10** | `6,80 mm` | `~ 99 – 100` | `~ 37 % – 43 %` | Weltspitze |

---

## 🔜 6. Geplante Ausbaustufen (TODO)

* **Match-Phasen & Momentum (Psychologie Stufe 2):** Dynamische Formschwankungen innerhalb eines längeren Matches (z. B. nervöser Start in den ersten Legs, Aufholjagden oder Einbruch nach vergebenen Match-Darts).
* **Cover-Shots auf T19:** Intelligentes Ausweichen auf `T19`, wenn der erste Dart im `T20`-Bereich ungünstig liegt oder der Bot gezielt auf `19` wechselt.
