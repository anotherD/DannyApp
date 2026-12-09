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
* Ein Android-`WebView` lädt die offizielle Scolia-Web-App (`https://game.scoliadarts.com/game`) und hält dort ein Endlos-/Trainings-Spiel aktiv (bevorzugt ein **9999-Punkte-Spiel mit 1–8 Spielern**, wodurch bis zu 79.992 Punkte bzw. ~4.000 Darts ohne Neustart geworfen werden können).
* Das Scolia-Kamerasystem erfasst kontinuierlich alle Würfe am Board.
* Über einen injizierten JavaScript-Hook (`WebSocket Proxy` in `ScoliaWebViewManager.kt`) werden alle eintreffenden WebSocket-Nachrichten sowie Verbindungsstatus-Änderungen (`open`, `close`, `error`) in Echtzeit über `@JavascriptInterface` (`ScoliaRepository`) an Kotlin weitergeleitet.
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
                       [ ScoliaDomainMapper ] (Sektor-Vorrang & mm -> [-1..+1])
                                  │
                                  ▼
                       [ LiveMatchViewModel ]
                          ├── Ausbullen (BULL_OFF: ThrowDetected + TakeoutFinished)
                          ├── User-Zug (ThrowDetected -> Dart-Kachel 1..3, TakeoutFinished -> Fertig)
                          ├── Manuelle Korrektur (Antippen einer Dart-Kachel vor TakeoutFinished)
                          ├── Bot-Zug (Lokale 2D-Simulation, Scolia-Events ignoriert)
                          └── MatchEngine (Zentrale 501-Spiellogik & Room-Persistenz)
```

---

## 🛠️ Technische Umsetzung

### 1. WebSocket Proxy Hook (`webview/ScoliaWebViewManager.kt`)
* Injiziert einen `Proxy` um `window.WebSocket`, der sowohl `addEventListener('message', ...)` als auch `ws.onmessage = ...` (mit Duplikat-Schutz `event.__scoliaProcessed`) abfängt und an `window.AndroidApp.onScoliaMessage(event.data)` übergibt.
* Überwacht zusätzlich `open`, `close` und `error` Events und meldet den Verbindungszustand über `window.AndroidApp.onWebSocketStateChanged(isOpen)` an `ScoliaRepository`.
* **WebView-Konfiguration:** JavaScript & DOM Storage aktiv, Desktop-Chrome User-Agent, Cookie-Persistenz für den einmaligen Scolia-Login sowie AdBlocker für `posthog.com`.
* **WebView-Debugging:** `WebView.setWebContentsDebuggingEnabled(true)` ist ausschließlich in Debug-Builds (`FLAG_DEBUGGABLE`) aktiv (`chrome://inspect`).

### 2. Event-Verarbeitung, Status & Logging (`data/ScoliaRepository.kt`, `ScoliaEventParser.kt`, `ScoliaLogger.kt`, `ScoliaModels.kt`)
* `ScoliaRepository` wird zentral im `AppContainer` instanziiert und verwaltet sowohl den Event-Stream (`SharedFlow<ScoliaEvent>`, Puffergröße 256, `SUSPEND`) als auch den Verbindungsstatus (`StateFlow<ScoliaConnectionState>`: `DISCONNECTED`, `CONNECTED`, `IN_GAME`).
* `ScoliaLogger` schreibt alle empfangenen WebSocket-JSON-Pakete asynchron in `files/scolia_events.log` (in Android Studio einsehbar unter *Device File Explorer* → `data/data/com.walkon.app/files/scolia_events.log`).
* `ScoliaEventParser` wandelt das JSON in typsichere `ScoliaEvent`-Objekte um (`ThrowDetected`, `PhaseChanged`, `TakeoutStarted`, `TakeoutFinished`, `GameEnded`, `Pong`) und filtert künstliche Auffüll-Würfe (`throwMode == "AddedByTheGameService"`) heraus.

### 3. Domain-Mapping & Live-Match-Integration (`domain/match/ScoliaDomainMapper.kt`, `ui/match/LiveMatchViewModel.kt`, `ui/BaseActivity.kt`)
* **Sektor-Vorrang (`ScoliaDomainMapper`):** Der von Scolia gelieferte `sector`-String hat für Punkte- und Sektor-Wertung immer absoluten Vorrang vor den Koordinaten (`"S5"` → `"5"`, `"D1"` → `"D1"`, `"T20"` → `"T20"`, `"DB"`/`"Bull"` → `"Bull"`, `"SB"`/`"25"` → `"25"`, `"None"`/`"0"`/Bounceout → `"MISS"`), damit leichte Draht-Abweichungen niemals zu abweichenden Punkteständen führen.
* **Koordinaten-Normierung (nur für Visualisierung):** Millimeter-Koordinaten (`[-170..+170] mm`, mit `+Y` oben in Scolia) werden über `hitX = xMm / 170.0f` und `hitY = -yMm / 170.0f` (Vorzeichenumkehr für Android Canvas `-Y` oben) auf `DartHitPoint` abgebildet.
* **Toolbar-Status-Anzeige (`BaseActivity` / `include_toolbar.xml`):** Zeigt den aktuellen `ScoliaConnectionState` farbkodiert in der Top-Toolbar (Grau = getrennt, Gelb = verbunden/bereit, Grün = Match aktiv) inklusive Status-Dialog beim Antippen.

---

## ✅ Verifizierte Erkenntnisse aus Board-Tests

1. **Koordinatensystem:** Scolia liefert Millimeter-Koordinaten bezogen auf `(0, 0)` (äußerer Double-Draht = `170.0 mm`) mit `+X` rechts und `+Y` oben (z. B. `S5` oben links `[-42, 121]`, `S3` unten `[18, -142]`, `S6` rechts `[140, 0]`, `S11` links `[-126, -16]`).
2. **Vorzeitiges Takeout nach 1 oder 2 Darts (Bust / Checkout):** Zieht der Spieler nach 1 oder 2 Darts die Pfeile heraus, sendet Scolia `TAKEOUT_FINISHED` und füllt die restlichen Slots intern mit `"sector": "None"`, `"throwMode": "AddedByTheGameService"` auf. Durch das Herausfiltern von `AddedByTheGameService` im Parser beginnt Scolia danach nahtlos mit der nächsten Aufnahme.
3. **8-Spieler-9999-Modus:** Im 9999-Punkte-Modus lassen sich bis zu 8 Spieler (z. B. User + lokale Gäste) einstellen, was ~4.000 Darts ohne Spielneustart ermöglicht.
4. **Hintergrund-Aktivität:** Auch wenn innerhalb der Scolia-Web-App aus der Match-Ansicht zurücknavigiert wird, läuft die WebSocket-Verbindung im Hintergrund weiter und liefert Wurf- und Takeout-Events.

---

## 🚀 Geplante Ausbaustufen (TODOs)

* **Automatische Checkout-Darts-Auswertung:** Da Scolias 9999er-Modus keine Checkout-Versuche auf Doppel meldet, soll eine eigene Domain-Logik anhand der geworfenen Sektoren und Koordinaten (Abstand zum Zieldoppel) automatisch ermitteln, wie viele Darts auf Doppel geworfen wurden.
* **Scolia-Browser jederzeit erreichbar & Multi-Monitor-Betrieb:** Den Scolia-Browser über den Toolbar-Status-Dialog (oder eine eigene Steuer-Activity auf dem Smartphone-Display, während die Walk-On-App über `ExternalDisplayHelper` auf dem externen Monitor läuft) jederzeit ein- und ausblendbar machen, ohne die laufende WebView-Session zu unterbrechen.
* **JS-Automatisierung für Dauerbetrieb:** Automatisches Starten eines 9999er-Spiels (1–8 Spieler) nach Login sowie automatisches Rematch/Neustart bei `GAME_ENDED_STATISTICS` oder Reststand `< 200` per `evaluateJavascript(...)`.
* **Erweiterte Board- & Kamera-Status-Infos:** Auswertung von `boardCurrentStateUpdate` (`Online`, `Calibrating`, `Throw`, `Takeout`) im Status-Dialog der Toolbar.

---

## 📚 Weiterführende Dokumentation

* [🔬 Scolia WebSocket-Protokoll & Event-Referenz](SCOLIA_INTEGRATION_RESEARCH.md)
* [📊 Scolia Match 501 Guest Analysis](scolia_match_501_guest_analysis.md)
* [🎯 Live-Match & Match-Engine](LIVE_MATCH_UND_ENGINE.md)
