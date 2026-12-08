# 🎯 Scolia-Architektur & Kernkonzept

Dieses Dokument beschreibt die Architektur und das Kernkonzept der Scolia-Hardware-Anbindung in der **Walk-On App**.

---

## 📌 Motivation & Zielsetzung

Das Scolia-Kamerasystem bietet eine hochpräzise Hardware zur automatischen Treffererkennung per Kamera. Allerdings sind die integrierten Software-Funktionen und Bots auf der offiziellen Scolia-Plattform limitiert, und ein offizieller API-Zugriff für eigene Apps wird von Scolia nicht oder nur zu sehr hohen monatlichen B2B-Kosten angeboten.

**Ziel der Scolia-Integration:**
Nutzung des Scolia-Kamerasystems als reiner, lokaler **Hardware-Sensor zur Wurferkennung** für unsere eigenständige Dart-App.

---

## 🏗️ Architektur & Funktionsweise

### 1. Scolia als reiner Hardware-Sensor (Einweg-Kommunikation)
* Ein Android-`WebView` lädt die offizielle Scolia-Web-App (`https://game.scoliadarts.com/game`) und hält dort ein Endlos-/Trainings-Spiel aktiv (geplant: **9999-Punkte-Solo-Spiel**, alternativ Power Scoring – siehe Verifikations-Checkliste unten).
* Das Scolia-Kamerasystem erfasst kontinuierlich alle Würfe am Board.
* Über einen injizierten JavaScript-Hook (`WebSocket Proxy` in `ScoliaWebViewManager.kt`) werden alle eintreffenden WebSocket-Nachrichten in Echtzeit über `@JavascriptInterface` (`ScoliaRepository`) an Kotlin weitergeleitet.
* **Vorteil:** Es müssen **keine** Bot-Würfe oder Steuerbefehle an das Scolia-Backend zurückgesendet werden. Die App verarbeitet die gesamte 501-Spiellogik, Bot-Gegner und Turnierbaum-Progression lokal in der `MatchEngine` und ist dadurch 100 % unabhängig und zukunftssicher.

### 2. Datenfluss (Single Entry Point)
```
[ Scolia Kameras ] ──▶ [ Scolia WebApp (WebView) ]
                                  │
                                  │ (WebSocket Proxy Hook -> @JavascriptInterface)
                                  ▼
                       [ ScoliaRepository / Parser ]
                                  │
                                  ▼
                       [ LiveMatchViewModel / Bridge ]
                          ├── User-Zug (Scolia-Würfe & TakeoutFinished)
                          ├── Manuelle Korrektur (3 Dart-Kacheln)
                          ├── Bot-Zug (Lokale 2D-Simulation, Scolia-Events ignoriert)
                          └── MatchEngine (Zentrale 501-Spiellogik & Room-Persistenz)
```

---

## 🛠️ Technische Umsetzung (PoC & Ziel-Architektur)

### 1. WebSocket Proxy Hook (`webview/ScoliaWebViewManager.kt`)
* Injiziert einen `Proxy` um `window.WebSocket`, der `message`-Events abfängt und unverändert an `window.AndroidApp.onScoliaMessage(event.data)` übergibt.
* **WebView-Konfiguration:** JavaScript & DOM Storage aktiv, Desktop-Chrome User-Agent, Cookie-Persistenz für den einmaligen Scolia-Login sowie AdBlocker für `posthog.com`.
* **WebView-Debugging:** `WebView.setWebContentsDebuggingEnabled(true)` ist ausschließlich in Debug-Builds (`FLAG_DEBUGGABLE`) aktiv (`chrome://inspect`).

### 2. Event-Verarbeitung & Logging (`data/ScoliaRepository.kt`, `ScoliaEventParser.kt`, `ScoliaLogger.kt`)
* `ScoliaLogger` schreibt alle empfangenen WebSocket-JSON-Pakete asynchron in `files/scolia_events.log` (in Android Studio einsehbar unter *Device File Explorer* → `data/data/com.walkon.app/files/scolia_events.log`).
* `ScoliaEventParser` wandelt das JSON in typsichere `ScoliaEvent`-Objekte um (`ThrowDetected`, `PhaseChanged`, `TakeoutStarted`, `TakeoutFinished`, `GameEnded`, `Pong`).

### 3. Ziel-Integration in `LiveMatch` (Nächste Ausbaustufe)
* **Zentrale Bereitstellung:** `ScoliaRepository` wird über `AppContainer` verwaltet und an ViewModels injiziert.
* **Sektor- & Koordinaten-Mapping:** Umwandlung von `DartThrow` (`"s5"` → `"5"`, `"None"` → `"MISS"`, `"DB"` → `"Bull"`, `"SB"` → `"25"`, Millimeter-Koordinaten `/ 170.0f` normiert auf `[-1.0f .. +1.0f]`) in `DartThrowInput` / `DartHitPoint`.
* **Sichtbarkeit & Multi-Monitor:** Falls die `WebView` im Hintergrund gedrosselt wird, kann sie auf dem Smartphone-Display aktiv bleiben, während die Walk-On-App über `ExternalDisplayHelper` auf dem externen Monitor läuft (alternativ unsichtbar/minimiert im Vordergrund-Container).

---

## 🧪 Offene Verifikationspunkte (9999er-Solo-Testplan)

Vor der finalen Anbindung an `LiveMatchViewModel` werden folgende Punkte über ein kurzes Test-Log (`scolia_events.log`) am echten Board verifiziert:
1. **Koordinaten-Vorzeichen:** Treffer oben (`20`) vs. unten (`3`) prüfen, ob die Y-Achse in Scolia positiv nach oben (`+y`) oder negativ nach oben (`-y`) verläuft.
2. **Verhalten bei 1- oder 2-Dart-Takeout (Bust / Checkout in Walk-On):** Prüfen, ob Scolias 9999er-Solo-Spiel nach dem Herausziehen von nur 1 Dart (`TAKEOUT_FINISHED`) automatisch eine neue 3-Dart-Aufnahme startet oder ob ein JS-Reset/Skip nötig ist.
3. **Spielende / Auto-Rematch im 9999er-Modus:** Prüfen, welches Event bei Reststand `< 200` bzw. `0` gesendet wird und wie ein automatischer Neustart der Solo-Partie per JS ausgelöst wird.
4. **Hintergrund-Aktivität der `WebView`:** Prüfen, ob `scolia_events.log` weiter mitschreibt, wenn die `WebView` ausgeblendet ist oder die Activity gewechselt wird.

---

## 📚 Weiterführende Dokumentation

* [🔬 Scolia WebSocket-Protokoll & Event-Referenz](SCOLIA_INTEGRATION_RESEARCH.md)
* [📊 Scolia Match 501 Guest Analysis](scolia_match_501_guest_analysis.md)
* [🎯 Live-Match & Match-Engine](LIVE_MATCH_UND_ENGINE.md)
