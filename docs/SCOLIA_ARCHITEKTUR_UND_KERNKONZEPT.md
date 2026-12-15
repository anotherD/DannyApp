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
* Ein zentral im `AppContainer` gehaltener Headless-Android-`WebView` (`ScoliaWebViewManager`) lädt die offizielle Scolia-Web-App (`https://game.scoliadarts.com/game`) im Hintergrund und hält dort ein Endlos-/Trainings-Spiel aktiv (bevorzugt ein **9999-Punkte-Spiel mit 1–8 Spielern**, wodurch bis zu 79.992 Punkte bzw. ~4.000 Darts ohne Neustart geworfen werden können).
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

### 1. WebSocket Proxy Hook, Auto-Login & Headless-Autostart (`webview/ScoliaWebViewManager.kt`)
* Injiziert einen `Proxy` um `window.WebSocket`, der sowohl `addEventListener('message', ...)` als auch `ws.onmessage = ...` (mit Duplikat-Schutz `event.__scoliaProcessed`) abfängt und an `window.AndroidApp.onScoliaMessage(event.data)` übergibt.
* Überwacht zusätzlich `open`, `close` und `error` Events sowie den verbundenen Board-Namen im DOM (`.styles_boardInfo__i6EQ9` -> `Board-Name:`) und meldet Änderungen über `onWebSocketStateChanged` bzw. `onBoardNameChanged` an `ScoliaRepository`.
* **WebView-Konfiguration & Cookie-Persistenz:** JavaScript, DOM Storage & WebSQL/Database aktiv, Desktop-Chrome User-Agent, sofortiges `CookieManager.getInstance().flush()` nach Seitenladen und beim Verlassen des Browsers sowie AdBlocker für `posthog.com`.
* **Optionaler Auto-Login & „Autostart Scolia Match“:** Sind in `SettingsManager` E-Mail und Passwort hinterlegt, füllt `tryAutoLogin()` die Scolia-Loginseite (`#email`, `#password`) automatisch aus und sendet sie ab. Über **„Autostart Scolia Match“** steuert `startAutoMatch()` den Headless-WebView vollautomatisch im Hintergrund (Login-Prüfung → `/game` → Board-Beitritt mit `10 s` Online-Timeout → `X01` wählen → `9999`-Preset starten). Sobald das Match im DOM (`button[data-game-action="calibrate"]`) oder über WebSocket-Events aktiv ist, meldet `onMatchStartedInDom()` sofort `ScoliaConnectionState.IN_GAME`.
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
  * Hängt die zentrale `WebView`-Instanz aus `AppContainer.scoliaWebViewManager` beim Öffnen in `scoliaWebViewContainer` ein und beim Schließen wieder aus, ohne sie zu zerstören. Über das Walk-On-Launcher-Icon in der Toolbar kehrt der User direkt zur laufenden Walk-On-Activity zurück (`moveTaskToBack(true)` bzw. `REORDER_TO_FRONT` inkl. `EXTRA_RETURN_EXTRAS`), während `WebView` und WebSocket-Session im Hintergrund weiterlaufen.
* **Toolbar-Status-Dialog & Live-Match-Warnung (`ui/BaseActivity.kt`, `ui/match/LiveMatchActivity.kt`, `dialog_scolia_status.xml`):**
  * Das Scolia-Logo in der Top-Toolbar visualisiert die drei Verbindungszustände (Graustufen = getrennt, gedämpft = verbunden/Lobby, voll grün = Spiel läuft).
  * Ein Klick auf das Logo öffnet den einheitlichen, live-reaktiven vierzeiligen Status-Dialog (**Browser**, **Login-Status**, **Board**, **Spiel-Status** in Grün/Gelb/Rot) samt Buttons **„Autostart Scolia Match“** und **„Scolia Browser öffnen“**. Beim Start von **„Autostart Scolia Match“** bleibt der Dialog offen, zeigt den laufenden Schritt in Gelb an und schließt sich im Warnmodus automatisch, sobald `IN_GAME` erreicht ist.
  * Im `LiveMatchActivity` öffnet `showScoliaWarningDialog(...)` denselben zentralen Status-Dialog im nicht-abbrechbaren Warnmodus (`ACHTUNG – Scolia nicht bereit`) beim Start (`onCreate` / `onResume`) sowie bei jedem Verbindungs- oder Spielabbruch während des Matches, solange `connectionState != IN_GAME` ist.
  * Zusätzlich löst `ScoliaRepository.lowScoreWarnings` im `LiveMatchActivity` denselben Dialog aus, sobald irgendein Spieler im aktiven Scolia-Spiel unter 200 Restpunkte (`1..199`) fällt.

---

## ✅ Verifizierte Erkenntnisse aus Board-Tests

1. **Koordinatensystem:** Scolia liefert Millimeter-Koordinaten bezogen auf `(0, 0)` (äußerer Double-Draht = `170.0 mm`) mit `+X` rechts und `+Y` oben (z. B. `S5` oben links `[-42, 121]`, `S3` unten `[18, -142]`, `S6` rechts `[140, 0]`, `S11` links `[-126, -16]`).
2. **Kein Wurf-Stream in der Lobby:** In der Scolia-Lobby (ohne gestartetes Spiel) sendet der WebSocket keine Board-Treffer; ein laufendes Spiel (z. B. **9999-Punkte-Spiel mit 1–8 Spielern**) ist zwingend erforderlich.
3. **Vorzeitiges Takeout nach 1 oder 2 Darts (Bust / Checkout):** Zieht der Spieler nach 1 oder 2 Darts die Pfeile heraus, sendet Scolia `TAKEOUT_FINISHED` und füllt die restlichen Slots intern mit `"sector": "None"`, `"throwMode": "AddedByTheGameService"` auf. Durch das Herausfiltern von `AddedByTheGameService` im Parser beginnt Scolia danach nahtlos mit der nächsten Aufnahme.
4. **8-Spieler-9999-Modus:** Im 9999-Punkte-Modus lassen sich bis zu 8 Spieler (z. B. User + lokale Gäste) einstellen, was ~4.000 Darts ohne Spielneustart ermöglicht.
5. **Hintergrund-Aktivität:** Auch wenn innerhalb der Scolia-Web-App aus der Match-Ansicht zurücknavigiert wird, läuft die WebSocket-Verbindung im Hintergrund weiter und liefert Wurf- und Takeout-Events.

---

## 🚀 Geplante Ausbaustufen (TODOs)
* **JS-Automatisierung für Rematch:** Automatisches Rematch/Neustart bei `GAME_ENDED_STATISTICS` per `evaluateJavascript(...)`.
* **Erweiterte Board- & Kamera-Status-Infos:** Auswertung von `boardCurrentStateUpdate` (`Online`, `Calibrating`, `Throw`, `Takeout`) im Status-Dialog der Toolbar.

---

## 📚 Weiterführende Dokumentation

* [🔬 Scolia WebSocket-Protokoll & Event-Referenz](SCOLIA_INTEGRATION_RESEARCH.md)
* [🎯 Live-Match & Match-Engine](LIVE_MATCH_UND_ENGINE.md)
