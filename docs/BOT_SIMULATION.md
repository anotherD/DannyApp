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

| Zone / Ring           | Radius in mm (vom Zentrum)                  | Normierter Radius (`170 mm = 1.0`) |
|:----------------------|:--------------------------------------------|:-----------------------------------|
| **Bullseye (50)**     | `0,00 mm – 6,35 mm`                         | `0.000 – 0.0374`                   |
| **Outer Bull (25)**   | `6,35 mm – 15,90 mm`                        | `0.0374 – 0.0935`                  |
| **Inner Single**      | `15,90 mm – 99,00 mm`                       | `0.0935 – 0.5824`                  |
| **Triple-Ring**       | `99,00 mm – 107,00 mm` (Mitte: `103,0 mm`)  | `0.5824 – 0.6294`                  |
| **Outer Single**      | `107,00 mm – 162,00 mm`                     | `0.6294 – 0.9529`                  |
| **Double-Ring**       | `162,00 mm – 170,00 mm` (Mitte: `166,0 mm`) | `0.9529 – 1.0000`                  |
| **Miss (Zahlenring)** | `> 170,00 mm`                               | `> 1.0000`                         |

* **2D-Normalverteilung & Effektives Level:** Aus dem gewählten Zielpunkt $(x_{\text{ziel}}, y_{\text{ziel}})$ (in mm) und der effektiven Standardabweichung $\sigma_{\text{eff}}$ (in mm) wird der Einschlagpunkt per Box-Muller-Transformation ermittelt:
  $$x_{\text{hit}} = x_{\text{ziel}} + \mathcal{N}(0, \sigma_{\text{eff}}^2), \quad y_{\text{hit}} = y_{\text{ziel}} + \mathcal{N}(0, \sigma_{\text{eff}}^2)$$
  Das effektive Level berechnet sich dynamisch aus Karriere-Level und CPU-Skill:
  $$\text{skillWeight} = 0.35 + \frac{\text{careerLevel} - 1}{24.0} \cdot 0.65$$
  $$\text{effectiveLevel} = \left(\text{careerLevel} + (\text{cpuSkill} - 5) \cdot \text{skillWeight}\right).\text{coerceIn}(1.0, 28.0)$$
  Dabei dienen folgende 8 Ankerpunkte ($\text{effectiveLevel} \rightarrow \sigma_{\text{base}}$) als Interpolationsbasis:
  * `1.0 \rightarrow 34.0`
  * `4.0 \rightarrow 26.0`
  * `7.0 \rightarrow 20.0`
  * `10.0 \rightarrow 15.6`
  * `15.0 \rightarrow 12.0`
  * `21.0 \rightarrow 9.1`
  * `25.0 \rightarrow 7.9`
  * `28.0 \rightarrow 6.8`
  Dadurch ergeben sich Streuungen in Nachbarsektoren, Single-Treffer statt Doppel sowie versehentliche Treffer im Zahlenring organisch aus der Board-Geometrie.

---

## 🧠 3. Zielauswahl & Checkout-Logik

1. **Ausbullen (`BULL_OFF`):** Ziel ist `Bullseye` (`0, 0`) mit regulärer Tagesform-Streuung ($\sigma_{\text{base}} \cdot f_{\text{form}}$, Faktor `1.00`).
2. **Double-In-Phase (`SETS_DOUBLE_IN_OUT` und `needsDoubleIn == true`):** Ziel ist `D20` (Mitte bei `166,0 mm`, `-90°`).
3. **Direkter 1-Dart-Checkout (`50` oder gerade Zahl `2..40`):**
   * Bei `50`: Ziel ist `Bullseye` (`0, 0`).
   * Bei geradem Rest `2..40`: Ziel ist das entsprechende Doppelfeld `D(rest / 2)` (Mitte bei `166,0 mm`).
4. **Setup- & Checkout-Wege (`41..170` Rest über `checkout_routes.json`):**
   * Die vollständigen Wege werden beim App-Start (`WalkOnApp.onCreate`) fail-fast über den `CheckoutTableLoader` aus `app/src/main/assets/checkout_routes.json` geladen (basierend auf der Profi-Tabelle von Ken Berman / Guido Wessendorf).
   * **Abhängig von den verbleibenden Darts der Aufnahme (`dartsLeft`):**
     * **2 Darts übrig (`dartsLeft == 2`):** Es wird zuerst ein direkter 2-Dart-Finish-Weg (`twoDarts`) geprüft (z. B. `61` → `T11` für `D14` inkl. Bull-Ausweichweg, oder `82` → `Bull` für `D16`). Existiert kein 2-Dart-Finish (z. B. bei `99` oder `> 110`), greift der Setup-Shot aus `threeDarts`.
     * **3 Darts oder 1 Dart übrig (`dartsLeft == 3` oder `1`):** Es wird das erste Ziel aus `threeDarts` angespielt (z. B. `61` → `T15` für `D8`, `99` → `T19` für `10 + D16`, Bogey-Zahl `162` → `T19` als Setup).
   * Durch die 2D-Geometrie wird nach jedem einzelnen Dart der tatsächlich getroffene Reststand neu ausgewertet – Fehlwürfe in Nachbarfelder führen organisch zur passenden Folgeroute.
5. **Scoring-Phase (`> 170` Rest):**
   * Ziel ist `T20` (Mitte bei `103,0 mm`, `-90°`). *(Optionaler Ausbau: Wechsel auf `T19` als Cover-Shot).*

---

## 💓 4. Tagesform & Psychologische Druckfaktoren

Die effektive Streuung eines Wurfs berechnet sich aus der Basis-Streuung des Spielers ($\sigma_{\text{base}}$) multipliziert mit Tagesform und situativem Druck:

$$\sigma_{\text{eff}} = \sigma_{\text{base}} \cdot f_{\text{form}} \cdot f_{\text{druck}}$$

1. **Tagesform ($f_{\text{form}}$):** Wird einmalig pro Match und Bot gezogen (Normalverteilung um `1.00`, Standardabweichung `0.07`, begrenzt auf `[0.85, 1.15]`), sodass derselbe Gegner an verschiedenen Tagen spürbar besser oder schwächer wirft.
2. **Situativer Druck ($f_{\text{druck}}$):**

| Spielsituation                                       | Multiplikator $f_{\text{druck}}$ | Wirkung auf das Wurfverhalten                           |
|:-----------------------------------------------------|:---------------------------------|:--------------------------------------------------------|
| **Scoring & Setup** (`> 50` bzw. kein 1-Dart-Finish) | `1.00`                           | Reguläre Grundstreuung ohne Zusatzdruck                 |
| **Double-In** (Leg-Eröffnung im Double-In-Format)    | `1.03`                           | Leichte Anspannung beim Einstieg ins Leg                |
| **Leg-Dart** (1-Dart-Checkout auf Doppel / Bull)     | `1.08`                           | Spürbarer Finish-Druck (ca. −12 % relative Doppelquote) |
| **Set-Dart** (Doppel zum Satzgewinn im Set-Format)   | `1.10`                           | Erhöhter Druck bei Satzentscheidung                     |
| **Match-Dart** (Doppel zum Matchgewinn)              | `1.18`                           | Maximaler Druck (ca. −25 % relative Doppelquote)        |

---

## 📊 5. Kalibrierungs-Referenztabelle (25 Stufen)

Vollständige 25-Stufen-Referenztabelle (gemessene Averages aus `BotCalibrationTest` für Skill 1, Skill 5 und Skill 10):

| Karriere-Level | Skill 1 (3-Dart-Avg) | Skill 5 (3-Dart-Avg) | Skill 10 (3-Dart-Avg) |
|:---------------|:---------------------|:---------------------|:----------------------|
| **Level 1**    | 25.9                 | 26                   | 30.1                  |
| **Level 2**    | 25.9                 | 28                   | 33.4                  |
| **Level 3**    | 26.8                 | 31                   | 36.4                  |
| **Level 4**    | 28.9                 | 34                   | 40.0                  |
| **Level 5**    | 31.1                 | 36                   | 44.1                  |
| **Level 6**    | 33.9                 | 39                   | 48.1                  |
| **Level 7**    | 36.1                 | 43                   | 52.7                  |
| **Level 8**    | 39.0                 | 47                   | 56.4                  |
| **Level 9**    | 42.3                 | 50                   | 59.4                  |
| **Level 10**   | 45.2                 | 55                   | 62.8                  |
| **Level 11**   | 48.3                 | 57                   | 66.0                  |
| **Level 12**   | 52.0                 | 60                   | 69.8                  |
| **Level 13**   | 55.3                 | 63                   | 72.6                  |
| **Level 14**   | 57.6                 | 66                   | 75.4                  |
| **Level 15**   | 60.1                 | 69                   | 78.5                  |
| **Level 16**   | 62.8                 | 72                   | 81.7                  |
| **Level 17**   | 65.3                 | 74                   | 85.1                  |
| **Level 18**   | 68.5                 | 77                   | 87.2                  |
| **Level 19**   | 70.9                 | 79                   | 89.5                  |
| **Level 20**   | 73.1                 | 82                   | 91.8                  |
| **Level 21**   | 75.3                 | 85                   | 94.5                  |
| **Level 22**   | 77.8                 | 87                   | 97.5                  |
| **Level 23**   | 80.0                 | 89                   | 100.6                 |
| **Level 24**   | 82.8                 | 91                   | 101.5                 |
| **Level 25**   | 85.5                 | 93                   | 101.5                 |

---

## 🔜 6. Geplante Ausbaustufen (TODO)

* **Match-Phasen & Momentum (Psychologie Stufe 2):** Dynamische Formschwankungen innerhalb eines längeren Matches (z. B. nervöser Start in den ersten Legs, Aufholjagden oder Einbruch nach vergebenen Match-Darts).
* **Cover-Shots auf T19:** Intelligentes Ausweichen auf `T19`, wenn der erste Dart im `T20`-Bereich ungünstig liegt oder der Bot gezielt auf `19` wechselt.
