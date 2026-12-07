* **2D-Normalverteilung:** Aus dem gewählten Zielpunkt $(x_{\text{ziel}}, y_{\text{ziel}})$ (in mm) und der effektiven Standardabweichung $\sigma_{\text{eff}}$ (in mm) wird der Einschlagpunkt per Box-Muller-Transformation ermittelt:
  $$x_{\text{hit}} = x_{\text{ziel}} + \mathcal{N}(0, \sigma_{\text{eff}}^2), \quad y_{\text{hit}} = y_{\text{ziel}} + \mathcal{N}(0, \sigma_{\text{eff}}^2)$$
  Dadurch ergeben sich Streuungen in Nachbarsektoren (z. B. S5/S1 oder 12/18 bei schwächeren Spielern), Single-Treffer statt Doppel (inkl. automatischem Herunterstellen) sowie versehentliche Treffer im Zahlenring organisch aus der Board-Geometrie.

---

## 🧠 3. Zielauswahl & Checkout-Logik

1. **Double-In-Phase (`SETS_DOUBLE_IN_OUT` und `!hasDoubledIn`):** Ziel ist `D20` (Mitte bei `166,0 mm`, `-90°`).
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