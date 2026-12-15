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

### 2. Event-Verarbeitung, Status, Watchdog & Logging (`data/ScoliaRepository.kt`, `ScoliaEventParser.kt`, `ScoliaLogger.kt`, `ScoliaModels.kt`)
* `ScoliaRepository` wird zentral im `AppContainer` instanziiert und verwaltet sowohl den Event-Stream (`SharedFlow<ScoliaEvent>`, Puffergröße 256, `SUSPEND`) als auch den Browser-Aktiv-Status (`isBrowserActive`) und den Verbindungsstatus (`StateFlow<ScoliaConnectionState>`: `DISCONNECTED`, `CONNECTED`, `IN_GAME`).
* **Heartbeat-Watchdog (`15 s` im Zustand `IN_GAME`):** Überwacht während eines aktiven Spiels (`IN_GAME`), ob spätestens alle 15 Sekunden ein Lebenszeichen (`PONG`, `ka` oder Spiel-Event) eintrifft; bei Timeout fällt der Status automatisch auf `DISCONNECTED` zurück.
* `ScoliaLogger` schreibt relevante WebSocket-JSON-Pakete asynchron in `files/scolia_events.log` (`ENABLE_VERBOSE_RAW_LOG = false` filtert `PONG`, `CAMERA_IMAGES`, `ka` und `lobbyCountsUpdate` heraus).
* `ScoliaEventParser` wandelt das JSON in typsichere `ScoliaEvent`-Objekte um (`ThrowDetected`, `GameStarted`, `PhaseChanged`, `TakeoutStarted`, `TakeoutFinished`, `GameEnded`, `Pong`) und filtert künstliche Auffüll-Würfe (`throwMode == "AddedByTheGameService"`) heraus.

### 3. Domain-Mapping, Checkout-Auswertung & UI-Integration
* **Sektor-Vorrang (`domain/match/ScoliaDomainMapper.kt`):** Der von Scolia gelieferte `sector`-String hat für Punkte- und Sektor-Wertung immer absoluten Vorrang vor den Koordinaten (`"S5"` → `"5"`, `"D1"` → `"D1"`, `"T20"` → `"T20"`, `"DB"`/`"Bull"` → `"Bull"`, `"SB"`/`"25"` → `"25"`, `"None"`/`"0"`/Bounceout → `"MISS"`), damit leichte Draht-Abweichungen niemals zu abweichenden Punkteständen führen.
* **Koordinaten-Normierung (nur für Visualisierung):** Millimeter-Koordinaten (`[-170..+170] mm`, mit `+Y` oben in Scolia) werden über `hitX = xMm / 170.0f` und `hitY = -yMm / 170.0f` (Vorzeichenumkehr für Android Canvas `-Y` oben) auf `DartHitPoint` abgebildet.
* **Automatische Checkout-Darts-Auswertung (`domain/match/MatchEngine.kt`):** Ermittelt beim Abschluss einer Aufnahme anhand vorberechneter Ziel-Kreise (`80,0 mm` Radius um Ziel-Doppel `166,0 mm` bzw. Bull `(0, 0)`) und Umstell-Kreise (`50,0 mm` Radius um äußere Single-Felder `134,5 mm`), ob ein Wurf bei möglichem 1-Dart-Finish ein echter Checkout-Versuch oder ein Umstellen auf ein Doppel war (inkl. Berücksichtigung manueller Korrekturen). Details siehe [LIVE_MATCH_UND_ENGINE.md](LIVE_MATCH_UND_ENGINE.md#33-automatische-checkout-darts-auswertung--live-statistiken).
* **Eigenständiger Scolia-Browser (`ui/scolia/ScoliaBrowserActivity.kt`):**
  * Läuft als eigener Task (`launchMode="singleTask"`, `taskAffinity="com.walkon.app.scolia"`) und deaktiviert das automatische External-Display-Routing (`allowExternalDisplayRouting = false`), sodass der Browser bei angeschlossenem externem Monitor auf dem Smartphone-Display bleibt, während die Walk-On-App auf dem großen Monitor läuft.
  * Über das Walk-On-Launcher-Icon in der Toolbar kehrt der User direkt zur laufenden Walk-On-Activity zurück (`moveTaskToBack(true)` bzw. `REORDER_TO_FRONT` inkl. `EXTRA_RETURN_EXTRAS`), während `WebView` und WebSocket-Session im Hintergrund weiterlaufen.
* **Toolbar-Status-Dialog & Live-Match-Warnung (`ui/BaseActivity.kt`, `ui/match/LiveMatchActivity.kt`, `dialog_scolia_status.xml`):**
  * Das Scolia-Logo in der Top-Toolbar visualisiert die drei Verbindungszustände (Graustufen = getrennt, gedämpft = verbunden/Lobby, voll grün = Spiel läuft).
  * Ein Klick auf das Logo öffnet den dreizeiligen Status-Dialog (**Browser**, **Login-Status**, **Spiel-Status** in Grün/Rot) samt Button **„Scolia Browser öffnen“**.
  * Im `LiveMatchActivity` warnt ein nicht-abbrechbarer **ACHTUNG-Dialog** beim Start (`onCreate` / `onResume`) sowie bei jedem Verbindungs- oder Spielabbruch während des Matches, solange `connectionState != IN_GAME` ist.
  * Zusätzlich löst `ScoliaRepository.lowScoreWarnings` im `LiveMatchActivity` denselben Warndialog (mit Buttons „Scolia Browser öffnen“ und „Ignorieren“) aus, sobald irgendein Spieler im aktiven Scolia-Spiel unter 200 Restpunkte (`1..199`) fällt.
---

## ✅ Verifizierte Erkenntnisse aus Board-Tests

1. **Koordinatensystem:** Scolia liefert Millimeter-Koordinaten bezogen auf `(0, 0)` (äußerer Double-Draht = `170.0 mm`) mit `+X` rechts und `+Y` oben (z. B. `S5` oben links `[-42, 121]`, `S3` unten `[18, -142]`, `S6` rechts `[140, 0]`, `S11` links `[-126, -16]`).
2. **Kein Wurf-Stream in der Lobby:** In der Scolia-Lobby (ohne gestartetes Spiel) sendet der WebSocket keine Board-Treffer; ein laufendes Spiel (z. B. **9999-Punkte-Spiel mit 1–8 Spielern**) ist zwingend erforderlich.
3. **Vorzeitiges Takeout nach 1 oder 2 Darts (Bust / Checkout):** Zieht der Spieler nach 1 oder 2 Darts die Pfeile heraus, sendet Scolia `TAKEOUT_FINISHED` und füllt die restlichen Slots intern mit `"sector": "None"`, `"throwMode": "AddedByTheGameService"` auf. Durch das Herausfiltern von `AddedByTheGameService` im Parser beginnt Scolia danach nahtlos mit der nächsten Aufnahme.
4. **8-Spieler-9999-Modus:** Im 9999-Punkte-Modus lassen sich bis zu 8 Spieler (z. B. User + lokale Gäste) einstellen, was ~4.000 Darts ohne Spielneustart ermöglicht.
5. **Hintergrund-Aktivität:** Auch wenn innerhalb der Scolia-Web-App aus der Match-Ansicht zurücknavigiert wird, läuft die WebSocket-Verbindung im Hintergrund weiter und liefert Wurf- und Takeout-Events.

---

## 🚀 Geplante Ausbaustufen (TODOs)
* **JS-Automatisierung für Dauerbetrieb:** Automatisches Starten eines 9999er-Spiels (1–8 Spieler) nach Login sowie automatisches Rematch/Neustart bei `GAME_ENDED_STATISTICS` per `evaluateJavascript(...)`.
* **Erweiterte Board- & Kamera-Status-Infos:** Auswertung von `boardCurrentStateUpdate` (`Online`, `Calibrating`, `Throw`, `Takeout`) im Status-Dialog der Toolbar.

---

## 📚 Weiterführende Dokumentation

* [🔬 Scolia WebSocket-Protokoll & Event-Referenz](SCOLIA_INTEGRATION_RESEARCH.md)
* [🎯 Live-Match & Match-Engine](LIVE_MATCH_UND_ENGINE.md)
