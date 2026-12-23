# 🔬 Scolia WebSocket-Protokoll & Event-Referenz

Dieses Dokument fasst die technischen Erkenntnisse zum WebSocket-Protokoll der Scolia-Web-App (`https://game.scoliadarts.com`) für den **WebView-Proxy-Ansatz** zusammen (siehe [SCOLIA_ARCHITEKTUR_UND_KERNKONZEPT.md](SCOLIA_ARCHITEKTUR_UND_KERNKONZEPT.md)).

> **Architektur-Entscheidung:** Frühere Machbarkeitsüberlegungen zur Nutzung fremder Partner-Tokens (MyDartTraining) oder manueller Browser-Token-Extraktion wurden verworfen, da Session-Tokens ablaufen und nur eine parallele WebSocket-Verbindung pro Board erlaubt ist. Die Walk-On App nutzt ausschließlich die eingebettete `WebView` mit dem `WebSocket Proxy` als passiven Hardware-Sensor.

---

## 1. Grundprinzip des Scolia-Systems

* **Scolia ist spiel-agnostisch:** Die Kamera-Hardware sendet lediglich erkannte Board-Treffer und Takeout-Zustände an die aktive Web-Session.
* **100 % Spiellogik in Walk-On:** Punktezählung (501 Double-In/Double-Out), Spielerwechsel (User vs. Bot), Legs/Sets, Checkouts und Busts werden ausschließlich in der lokalen `MatchEngine` berechnet.

---

## 2. Relevante WebSocket-Events (Scolia Web-App)

Die Web-App kommuniziert über JSON-Nachrichten mit dem Feld `type`. Für die Walk-On App sind folgende Event-Typen relevant:

| Event-Typ (`type`)                                            | Bedeutung                                                                                                                                                                       | Verwendung in Walk-On                                                                                                                                                          |
|:--------------------------------------------------------------|:--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|:-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `API::GAME::GAME_STATE_CHANGED` / `GAME_CURRENT_STATE`        | Enthält in `payload.state.game.lastTriplets` die geworfenen Darts (`sector`, `score`, `coordinates` in mm, `bounceout`, `throwMode`, `detectionTime`) sowie `currentGamePhase`. | **Primäres Wurf-Event:** Liefert jeden einzelnen Dart im User-Zug (wird während Bot-Zügen ignoriert; Einträge mit `throwMode == "AddedByTheGameService"` werden ausgefiltert). |
| `API::X01::GAME_STARTED`                                      | Spiel in der Scolia-Web-App wurde gestartet.                                                                                                                                    | Setzt `ScoliaConnectionState.IN_GAME` sofort noch vor dem ersten Wurf.                                                                                                         |
| `API::COMMON::TAKEOUT_STARTED`                                | Spieler greift ans Board / zieht Darts heraus.                                                                                                                                  | Setzt `ScoliaConnectionState.IN_GAME`.                                                                                                                                         |
| `API::COMMON::TAKEOUT_FINISHED`                               | Darts wurden vollständig aus dem Board gezogen (`falseTakeout: false`).                                                                                                         | **Aufnahme-Abschluss:** Schließt den aktuellen User-Zug (inkl. Ausbullen) in der `MatchEngine` ab.                                                                             |
| `API::COMMON::PUBLISH`                                        | Enthält u. a. `boardCurrentStateUpdate` (`Online`, `Calibrating`, `Throw`, `Takeout`).                                                                                          | Aktualisiert `ScoliaConnectionState` und künftige Board-Diagnoseinfos.                                                                                                         |
| `API::GAME::GAME_ENDED_STATISTICS` / `API::X01::GAME_DELETED` | Spiel in der Scolia-Web-App wurde beendet.                                                                                                                                      | Setzt Status auf `CONNECTED` und löst im Live-Match die Warnung aus.                                                                                                           |
| `API::COMMON::PONG` / `ka`                                    | WebSocket-Heartbeat / Keep-Alive.                                                                                                                                               | Hält den 15s-`IN_GAME`-Watchdog aktiv.                                                                                                                                         |
| `API::COMMON::CAMERA_IMAGES`                                  | Base64-Kamerabilder vom Board.                                                                                                                                                  | Wird im `ScoliaLogger` (`ENABLE_VERBOSE_RAW_LOG = false`) herausgefiltert.                                                                                                     |

---

## 3. Sektor- & Koordinaten-Format von Scolia (Verifiziert)

* **Sektoren (`sector` – hat immer Vorrang vor Koordinaten):**
  * Single: `"S1"` bis `"S20"` (bzw. `"s1"`..`"s20"` → in Walk-On über `ScoliaDomainMapper` auf `"1"`..`"20"` normiert).
  * Double / Triple: `"D1"`..`"D20"`, `"T1"`..`"T20"`.
  * Bull: `"DB"` oder `"Bull"` (50 Punkte → `"Bull"`), `"SB"` oder `"25"` (25 Punkte → `"25"`).
  * Fehlwurf / außerhalb / Bounceout: `"None"`, `"0"` oder `bounceout: true` (0 Punkte → `"MISS"`).
  * **Sonderfall `throwMode: "AddedByTheGameService"`:** Wird von Scolia beim vorzeitigen Herausziehen nach 1 oder 2 Darts für die ungenutzten Slots mit `"sector": "None"` gesendet und im `ScoliaEventParser` ignoriert.
* **Koordinaten (`coordinates: [x, y]` – nur für Visualisierung):**
  * Angaben in **Millimetern** bezogen auf den Board-Mittelpunkt `(0, 0)` (äußerer Double-Draht = `170.0 mm`).
  * Achsenausrichtung in Scolia: `+X` = rechts, `-X` = links, `+Y` = oben (20er-Seite), `-Y` = unten (3er-Seite).
  * Für `DartHitPoint` / `DartThrowInput` werden die Werte über `hitX = x / 170.0f` und `hitY = -y / 170.0f` auf `[-1.0f .. +1.0f]` normiert.

---

## 4. Bekannte Rahmenbedingungen & Lösungsansätze

1. **Nur eine aktive WebSocket-Verbindung pro Board:** Während die Walk-On App verbunden ist, darf Scolia nicht parallel in einem anderen Browser/Tab geöffnet sein.
2. **Kein Wurf-Stream in der Lobby:** Ohne ein gestartetes Spiel (z. B. 9999-Punkte-Spiel) sendet Scolia keine Board-Treffer über den WebSocket.
3. **Einmaliger Login:** Der User loggt sich einmalig in der `WebView` ein; Cookies und `domStorage` halten die Session dauerhaft aktiv.
4. **Empfohlener Spielmodus in Scolia:** Ein **9999-Punkte-Spiel mit 1 bis 8 Spielern** bietet bis zu 79.992 Punkte (~4.000 Darts) am Stück, bevor ein Neustart erforderlich wird.
