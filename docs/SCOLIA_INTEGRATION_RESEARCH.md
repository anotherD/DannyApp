# 🔬 Scolia WebSocket-Protokoll & Event-Referenz

Dieses Dokument fasst die technischen Erkenntnisse zum WebSocket-Protokoll der Scolia-Web-App (`https://game.scoliadarts.com`) für den **WebView-Proxy-Ansatz** zusammen (siehe [SCOLIA_ARCHITEKTUR_UND_KERNKONZEPT.md](SCOLIA_ARCHITEKTUR_UND_KERNKONZEPT.md)).

> **Hinweis zur Architektur-Entscheidung:** Frühere Überlegungen zur Nutzung fremder Partner-Tokens (MyDartTraining) oder manueller Browser-Token-Extraktion wurden verworfen, da Session-Tokens ablaufen und nur eine parallele WebSocket-Verbindung erlaubt ist. Die Walk-On App nutzt ausschließlich die eingebettete `WebView` mit dem `WebSocket Proxy` als passiven Hardware-Sensor.

---

## 1. Grundprinzip des Scolia-Systems

* **Scolia ist spiel-agnostisch:** Die Kamera-Hardware sendet lediglich erkannte Board-Treffer und Takeout-Zustände an die aktive Web-Session.
* **100 % Spiellogik in Walk-On:** Punktezählung (501 Double-In/Double-Out), Spielerwechsel (User vs. Bot), Legs/Sets, Checkouts und Busts werden ausschließlich in der lokalen `MatchEngine` berechnet.

---

## 2. Relevante WebSocket-Events (Scolia Web-App)

Die Web-App kommuniziert über JSON-Nachrichten mit dem Feld `type`. Für die Walk-On App sind folgende Event-Typen relevant (vollständige Beispiel-Payloads siehe [scolia_match_501_guest_analysis.md](scolia_match_501_guest_analysis.md)):

| Event-Typ (`type`) | Bedeutung | Verwendung in Walk-On |
| :--- | :--- | :--- |
| `API::GAME::GAME_STATE_CHANGED` | Enthält in `payload.state.game.lastTriplets` die geworfenen Darts (`sector`, `score`, `coordinates` in mm, `bounceout`, `detectionTime`) sowie `currentGamePhase`. | **Primäres Wurf-Event:** Liefert jeden einzelnen Dart im User-Zug (wird während Bot-Zügen ignoriert). |
| `API::COMMON::TAKEOUT_STARTED` | Spieler greift ans Board / zieht Darts heraus. | Optionaler Status-Hinweis („Darts werden gezogen“). |
| `API::COMMON::TAKEOUT_FINISHED` | Darts wurden vollständig aus dem Board gezogen (`falseTakeout: false`). | **Aufnahme-Abschluss:** Schließt den aktuellen User-Zug in der `MatchEngine` ab und startet den Bot-Zug. |
| `API::COMMON::PUBLISH` | Enthält u. a. `boardCurrentStateUpdate` (`Online`, `Calibrating`, `Throw`, `Takeout`). | Live-Verbindungs- und Kamera-Statusanzeige im Match-Header. |
| `API::GAME::GAME_ENDED_STATISTICS` / `API::X01::GAME_DELETED` | Spiel in der Scolia-Web-App wurde beendet. | Trigger für automatisches Rematch / Neustart des 9999er-Solo-Spiels. |
| `API::COMMON::PONG` | WebSocket-Heartbeat. | Verbindungstest / Online-Status. |

---

## 3. Sektor- & Koordinaten-Format von Scolia

* **Sektoren (`sector`):**
  * Single: `"s20"` oder `"S20"` (Achtung: in Scolia oft kleingeschriebenes `s` → in Walk-On auf `"20"` normieren).
  * Double / Triple: `"D20"`, `"T20"`.
  * Bull: `"Bull"` oder `"DB"` (50 Punkte), `"25"` oder `"SB"` (25 Punkte).
  * Fehlwurf / außerhalb: `"None"` oder `"0"` (0 Punkte → in Walk-On `"MISS"`).
* **Koordinaten (`coordinates: [x, y]`):**
  * Angaben in **Millimetern** bezogen auf den Board-Mittelpunkt `(0, 0)` (äußerer Double-Draht = `170.0 mm`).
  * Für `DartHitPoint` / `DartThrowInput` werden die Werte durch `170.0f` geteilt (`[-1.0f .. +1.0f]`).
  * **Noch zu prüfen (9999er-Test):** Vorzeichen der Y-Achse (`+y` oben vs. `-y` oben) im realen Log abgleichen.

---

## 4. Bekannte Rahmenbedingungen & Lösungsansätze

1. **Nur eine aktive WebSocket-Verbindung pro Board:** Während die Walk-On App verbunden ist, darf Scolia nicht parallel in einem anderen Browser/Tab geöffnet sein.
2. **Einmaliger Login:** Der User loggt sich einmalig in der `WebView` ein; Cookies und `domStorage` halten die Session dauerhaft aktiv.
3. **JS-Automatisierung für Dauerbetrieb:** Damit das 9999er-Solo-Spiel ohne manuelles Eingreifen am Tablet läuft, kann per `evaluateJavascript(...)` automatisch ein neues 9999er-Spiel gestartet werden, sobald `GAME_ENDED_STATISTICS` eintritt oder der Reststand unter `200` fällt.
