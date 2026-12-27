# Architektur für große Dokumente und Textverarbeitung

Dieses Dokument beschreibt die Zielarchitektur für den Ausbau von RichTextArea zu einer Bibliothek für Textverarbeitung im Umfang von Microsoft Word oder LibreOffice Writer. Die heutige Einbettungs-API bleibt der Ausgangspunkt für die Migration. Den bestehenden Aufbau beschreibt [ARCHITECTURE.md](ARCHITECTURE.md).

## Dokumentmodell und Schnittstellen

- Ein Dokument besteht aus Abschnitten und geordneten Blöcken mit stabilen IDs. Absätze enthalten Textläufe und Inline-Objekte, Tabellen enthalten Zeilen und Zellen mit eigenen Blockfolgen. Listen, Fußnoten, Felder, Kommentare und Änderungsverfolgung referenzieren IDs oder Anker. Seiteneinrichtung sowie Kopf- und Fußzeilen gehören zum Abschnitt.
- Ein Anker enthält Block-ID, lokalen Offset und Links- oder Rechtsbindung. Eine Transaktion transformiert Anker beim Einfügen, Teilen, Zusammenführen oder Löschen. Bestehende `Document`-, `DecorationModel`-, `Selection`- und Bereichs-APIs laufen schrittweise über Adapter mit den bisherigen UTF-16-Exportkoordinaten. Der Index übersetzt atomare Emoji, Bilder und Felder zwischen Export- und internen Koordinaten. Tastaturnavigation berücksichtigt Grapheme, Bidirektionalität und IME-Komposition.
- Absatz- und Zeichenstile sind referenzierbare, unveränderliche Eigenschaften. Berechnete Stile hängen von Stil-ID, Stilrevision, Sprache und direkten Überschreibungen ab. Indizes für Überschriften, Referenzen, Suche und Anmerkungen verarbeiten dieselben Änderungsbereiche wie das Layout.
- Eine Transaktion erzeugt eine Revision, eine inverse Änderung und eine Beschreibung der betroffenen Blöcke und Ressourcen. Öffnen, Export und Druck konsumieren unveränderliche Revisionsansichten. Aktive Ansichten erhalten genau eine zusammenhängende Änderungsmeldung je bestätigter Transaktion.

## Speicherung, Verlauf und Ressourcen

Der Textspeicher wird schrittweise von der flachen Piece Table auf einen balancierten, persistenten Index mit begrenzten Blattgrößen umgestellt. Innere Knoten speichern interne Länge, Exportlänge und Zahl der Absatzgrenzen. Bereichszugriffe benötigen damit einen Abstieg und die tatsächlich betroffenen Segmente. Unveränderte Blätter werden zwischen Revisionen geteilt. Aufwendige Formatschritte und globale Suche laufen abschnittsweise und lassen sich abbrechen.

Der Undo-Verlauf gehört zur Dokumenttransaktion. Er gruppiert zusammenhängende Eingaben, erhält Cursor und Auswahl und hat eine konfigurierbare Bytegrenze zusätzlich zur Anzahl der Aktionen. Alte abgeschlossene Transaktionen können auslaufen, wenn der letzte gespeicherte Zustand weiter eindeutig identifizierbar bleibt. Ein Kompaktierungslauf kopiert nur die Blöcke, die von Dokument, Undo/Redo, Autosave oder aktiven Exportrevisionen noch referenziert werden. Der Austausch erfolgt an einer Transaktionsgrenze. Ein fehlgeschlagener Lauf lässt den letzten bestätigten Stand verfügbar.

Medien werden über stabile Ressourcenreferenzen adressiert. Bildschirmvorschauen erhalten zu Darstellungsgröße und DPI passende Dekodierungen. Bytes für aktive Vorschauen, den Cache und laufende Dekodierungen werden getrennt erfasst. Druck und verlustfreier Export lesen die Originalquelle. Font-, Layout- und Medien-Caches erhalten getrennte Budgets und invalidieren anhand der relevanten Revision und Ressourceneigenschaften.

## Layout, Ansichten und Ausgabe

Die Layoutschicht erhält Kernrevision, verfügbare Breite, Abschnittsformat, Schriftumgebung und Darstellungseinstellungen. Ihr Ergebnis sind kompakte Zeilen- und Seitenbeschreibungen mit Ankern, Höhen, Umbrüchen und Koordinaten. Zusammengehörige Layoutabschnitte verwenden Checkpoints, die Seitenkontext, Fortsetzungen von Tabellen und Listen sowie abhängige Felder enthalten. Bei Änderungen berechnet die Engine ab dem betroffenen Checkpoint neu und übernimmt den Rest, sobald Anker und Kontext wieder übereinstimmen.

Die scrollende und die paginierte Ansicht verwenden denselben Index für Navigation, Sichtbarkeit und Hit-Testing. JavaFX materialisiert sichtbare Blöcke bzw. Seiten samt begrenztem Vorlauf. JavaFX-Knoten und JavaFX-Textmessung bleiben auf dem FX-Thread. Revisionen, Suchindizes, reine Geometrieberechnungen sowie Ein- und Ausgabe können den UI-Thread entlasten. Jeder asynchrone Auftrag ist an eine Revision gebunden, hat begrenzte Warteschlangen und verwirft veraltete Ergebnisse vor dem Einbau.

Die Bildschirmansicht priorisiert den sichtbaren Bereich und darf ihren Seitenindex nachführen. Druck, PDF und Seitenzahlfelder verwenden eine eingefrorene Revision und eine vollständige, reproduzierbare Paginierung. Die Layoutverträge decken Schrift-Fallback, Silbentrennung, bidirektionalen Text, Tabulatoren, Absatzabstände, Schusterjungen, Hurenkinder, Fußnoten und Zeilenüberläufe ab.

## Reihenfolge der Weiterentwicklung

1. **Index und Transaktionen.** Bereichsoperationen und Koordinatenabbildung hinter der bestehenden API indexieren. Revisionsansichten, Undo-Budget und Kompaktierung mit zufälligen Editier- und Roundtrip-Tests absichern.
2. **Blöcke und Stile.** Die bestehende Absatz-, Listen-, Tabellen- und Bilddarstellung auf die neue Struktur migrieren. Stabile Cursor- und Anmerkungsanker bei Split, Merge und komplexem Undo nachweisen.
3. **Layout und Ausgabe.** Zeilenlayout von JavaFX-Knoten trennen, Paginierung über Checkpoints fortschreiben und vollständige Ausgabepaginierung gegen Referenzdokumente prüfen. Seitenabschnitte, Kopf-/Fußzeilen, Seitenverweise und Fußnoten darauf aufbauen.
4. **Funktionsumfang ausbauen.** Stile und Vorlagen, Tabellen über Seitengrenzen, Abschnitte und Spalten, Felder und Verzeichnisse, Bilder und Beschriftungen, mehrsprachige Hilfen und Barrierefreiheit, Kommentare und Änderungsverfolgung sowie ODT-/DOCX-Roundtrips nach priorisierten Anwendungsfällen implementieren. Layout, Modell und Import/Export je Funktion zusammen abnehmen.

## Abnahme und Ressourcenbudgets

Für die folgenden Ziele werden Referenzgeräte und Schriftbestände pro Plattform festgelegt. Hauptszenarien sind 1.000, 10.000 und 50.000 Absätze, einzelne sehr lange Absätze, formatreiche Vorlagen, größere Tabellen und bildreiche Dokumente. Messläufe umfassen Öffnen, Eingabe am Anfang/in der Mitte/am Ende, Scrollen, Zoom, Formatwechsel, Undo/Redo sowie Export. Dazu kommen lange Sitzungen zum Nachweis stabiler Speichergrenzen.

| Kennzahl | Ziel für die Zielarchitektur |
| --- | --- |
| Lokaler Edit ohne globale Layoutänderung | ≤ 16 ms P95 auf dem FX-Thread, ≤ 33 ms P95 bis zum sichtbaren Ergebnis |
| Allokation pro lokalem Edit in einem einfachen großen Dokument | ≤ 256 KiB P95 und weitgehend unabhängig von der Dokumentlänge |
| Kleine Bereichsabfragen | Aufwand proportional zum Ausschnitt und zur Indexsuche |
| Seitenszene | Sichtbare Seiten plus höchstens zwei vor und zwei hinter dem Viewport |
| Hintergrundlast | Keine laufende Cache-Arbeit im Leerlauf ohne aktive Aufgaben |
| Speicher | Separat erfasste Heap-Live-Daten, JVM-Allokationen und Prozess-RSS einschließlich nativer Bilder und Schriftressourcen |
| Korrektheit | Konsistente Text-, Stil-, Cursor- und Ankerkoordinaten über Edit, Undo, Export und erneutes Öffnen |

Dauern und Allokationen werden mit identischen Eingaben und JVM-Budgets gegen eine benannte Release-Basis verglichen. Windows und Linux benötigen eigene Messreihen. Plattformübergreifende Layouttests vergleichen auch Dokumentpositionen, Umbrüche und Ausgabereihenfolgen.

## Implementierter Stand

Die Piece Table liefert kleine Textbereiche direkt aus den betroffenen Segmenten. Stück-, Absatz- und Koordinatenabfragen verwenden Indizes. Lokale Änderungen aktualisieren nur die betroffenen sichtbaren Zellen und deren Koordinaten. Die Seitenansicht hält Seitenbeschreibungen vor und materialisiert sichtbare Seiten mit Vorlauf. Bildreferenzen sind begrenzt, und der periodische Cache-Thread entfällt.

Bei lokalen Änderungen erhält die öffentliche Absatzliste ihre Änderungsmeldung. Die ungefilterte Viewport-Ansicht aktualisiert die betroffenen Zellen direkt und vermeidet eine zweite Aktualisierung durch JavaFX. Gleich formatierte Textstücke werden für die Anzeige zusammengefasst. Einfügemarke, Auswahl und Hervorhebungen erhalten nur bei Bedarf eigene Knoten im sichtbaren Bereich.

### Seitenlayout beim Öffnen

Bei mehr als 256 Absätzen verteilt die automatische Paginierung die Messung über mehrere Durchläufe des JavaFX-Ereigniszyklus. Nach jedem Absatz prüft sie die Grenzen von 128 Absätzen oder 5 ms pro Durchlauf. Ein einzelner langer Absatz kann diese Zeit überschreiten. Fertige Seiten erscheinen schrittweise. Änderungen an Dokument oder Layout verwerfen die laufende Berechnung. Die nächste Berechnung kann einen gültigen Seitenanfang wiederverwenden.

Während der Berechnung zeigt `getPageCount()` den Zwischenstand. `isPaginating()` erfasst vorgemerkte und laufende Berechnungen. Wer die exakte Gesamtzahl unmittelbar benötigt, kann mit `relayout()` die vollständige synchrone Berechnung anfordern.

### Änderungspuffer

Der Puffer packt je 64 aufeinanderfolgende einzelne Textzeichen zu einem Textblock. Die Positionen der Stücke bleiben dabei gültig. Undo entfernt die zurückgenommenen Einfügungen unmittelbar vom Pufferende und kann einen gepackten Block aufteilen. Redo stellt die Einheiten aus der Historie wieder her. Ein neuer Bearbeitungszweig gibt die alte Redo-Historie frei. Emoji, Bilder und andere atomare Einheiten behalten ihre Grenzen.

Die flachen Positionsindizes verschieben nach frühen Änderungen noch nachfolgende Einträge. Die Undo-Historie kann weiterhin Speicher für gelöschte Inhalte halten. Ein konfigurierbares Bytebudget für die gesamte Historie und die Bilddekodierung in Vorschaugröße gehören zum weiteren Ausbau.

### Erste Messung auf Commit 4da0dc1 im Vergleich mit 3.7-RG

Lokale Messung unter Linux mit JDK 25 und JavaFX 25.0.4. Der Eingabetest sendet
Tastaturereignisse in der Mitte eines Dokuments aus gleichförmigen Absätzen und
führt CSS und Layout synchron aus. Je Größe wurden 30 Eingaben nach acht
Aufwärmeingaben erfasst. Angegebene Allokationen sind temporäre JVM-Allokationen
auf dem FX-Thread. Die Seitenansicht wurde je Größe einmal geöffnet.

| Szenario | 3.7-RG | 4da0dc1 |
| --- | ---: | ---: |
| Eingabe bei 10.000 Absätzen, Median / P95 | 103,26 / 156,80 ms | 10,74 / 16,88 ms |
| Eingabe bei 10.000 Absätzen, CPU / Allokation im Median | 97,19 ms / 30,36 MiB | 10,26 ms / 0,89 MiB |
| Eingabe bei 50.000 Absätzen, Median / P95 | Messreihe nicht abgeschlossen | 9,56 / 13,59 ms |
| Seitenansicht mit 2.000 Absätzen, JavaFX-Knoten | 21.179 | 620 |
| Seitenansicht mit 2.000 Absätzen, Öffnen / Allokation | 1.165,39 ms / 459,14 MiB | 259,64 ms / 34,34 MiB |
| Abfrage von 80 Zeichen in einem fragmentierten Dokument mit 50.000 Absätzen, Allokation | 2.000.200 B | 160 B |

### Erneute Abnahme der Eingabe

Die folgenden Messungen verwenden dieselbe Eingabefolge und ein Fenster von 960 × 700 Pixeln. Die JVM verwendet zwei sichtbare CPUs, 64 bis 768 MiB Heap und maximal 128 MiB direkten Pufferspeicher. Zeit und Allokation werden je Eingabe einschließlich synchronem CSS und Layout gemessen. Die Auswertung verwendet das 95. Perzentil der jeweiligen Messgröße nach acht Aufwärmeingaben. Die längere Reihe umfasst 120 gemessene Eingaben je Größe in einer eigenen JVM.

Pro kurzer Messreihe wurde eine JVM gestartet. Sie bearbeitete nacheinander 200, 1.000, 10.000, 50.000, nochmals 10.000 und nochmals 1.000 Absätze. Die Tabelle zeigt je Größe die erste Messung pro JVM und das Maximum der P95-Allokationen aus allen kurzen und langen Reihen.

| Absätze | Eingabe mit Layout P95, je 30 Eingaben in drei JVMs | Eingabe mit Layout P95, 120 Eingaben | Höchste P95-Allokation |
| ---: | ---: | ---: | ---: |
| 1.000 | 16,57 / 13,69 / 13,69 ms | 18,01 ms | 246,45 KiB |
| 10.000 | 17,38 / 6,72 / 8,24 ms | 7,75 ms | 250,27 KiB |
| 50.000 | 7,04 / 6,95 / 7,39 ms | 7,21 ms | 241,53 KiB |

Bei 10.000 Absätzen lagen die Wiederholungen in derselben JVM bei 26,45 / 5,96 / 7,24 ms P95, bei 1.000 Absätzen bei 11,06 / 8,10 / 6,69 ms. In der Aufwärmreihe mit 200 Absätzen wurden 17,42 / 17,19 / 13,72 ms gemessen. In den letzten beiden JVMs betrug die CPU-Zeit auf dem FX-Thread für die erste Reihe mit 10.000 Absätzen 5,95 bzw. 8,08 ms P95.

Die Allokationen lagen in allen Reihen unter 256 KiB P95. Die 16 ms P95 sind unter Linux erreichbar. Die Streuung der verstrichenen Zeit zeigt, dass einzelne Läufe die Grenze überschreiten. Die Messung endet nach dem synchronen Layout. Bildschirmdarstellung, Prozess-RSS, mehrstündige Sitzungen und andere Plattformen erfordern eigene Messungen.

### Positionsindex bei lokalen Änderungen

Der Index hält interne und exportierte Endpositionen parallel. Nach einem
Ersetzen werden nur die neuen Teile aufgelöst. Die Einträge des verbleibenden
Suffixes werden verschoben und um beide Längendifferenzen korrigiert.
Das Anpassen langer Suffixe bleibt linear. Dekorationsänderungen können
weiterhin einen vollständigen Neuaufbau auslösen.

`scripts/performance/BufferProbe.java` zusammen mit `perf.Probe` aus dem
Benchmark-Verzeichnis des Editors kompilieren. Mit
`benchmark-components.py` die Fälle `perf.BufferProbe:1000`,
`perf.BufferProbe:10000` und `perf.BufferProbe:50000` ausführen.
Die Messung umfasst Einfügen, Zeichenabfrage und Undo. Sie prüft
Textlänge, das Zeichen und nach der Messreihe den gesamten Originaltext.
`PieceTableTests` prüft zusätzlich reproduzierbare Bearbeitungsfolgen,
Undo/Redo und die Positionen von Emoji.

| Fragmente | CPU-Zeit am Anfang, vorher → nachher | Mitte | Ende |
| ---: | ---: | ---: | ---: |
| 1.000 | 168 → 77 µs | 131 → 46 µs | 124 → 37 µs |
| 10.000 | 1.041 → 196 µs | 996 → 47 µs | 979 → 35 µs |
| 50.000 | 5.505 → 264 µs | 5.341 → 76 µs | 5.282 → 31 µs |

Linux, JDK 25.0.5.1, zwei JVM-sichtbare Prozessoren, 64 bis 768 MiB Heap.
Ausgangsbasis war der Quellstand von `a18d5fd`. Angegeben sind die Mediane
der fünf JVM-Mediane aus je 100 Schritten nach 30 Aufwärmschritten. Bei
10.000 Fragmenten sank die mediane Allokation pro Vorgang von etwa 163.300
auf 3.220 Bytes. Die Messung betrifft den Textpuffer ohne JavaFX-Layout.

### Direkter Textexport aus fragmentierten Dokumenten

Der Export hängt die benötigten Bereiche unmittelbar an den Ergebnispuffer
an. Für Textteile entfallen temporäre Teilstrings. Emoji und andere atomare
Einheiten behalten ihre exportierte Darstellung. `ExportProbe` prüft Text
und die vollständige Liste der Formatierungsbereiche in jedem Messschritt.

| Fragmente / Formatierungen | Median CPU µs vorher → nachher | Median Allokation Byte vorher → nachher |
| --- | ---: | ---: |
| 1.000 / gleich | 117 → 108 | 107.112 → 28.104 |
| 1.000 / abwechselnd | 98 → 66 | 107.112 → 28.104 |
| 10.000 / gleich | 924 → 648 | 995.208 → 280.104 |
| 10.000 / abwechselnd | 961 → 767 | 995.208 → 280.104 |

Linux, JDK 25.0.5.1, fünf abwechselnde JVM-Paare pro Größe, je 30
Aufwärmschritte und 100 Messungen. Als Ausgangspunkt diente der bereits
optimierte Positionsindex vor der Änderung des Textexports. Der Rückgang der
Allokation um 72 bis 74 Prozent ist in allen vier Szenarien reproduzierbar.
Bei 1.000 abwechselnd und 10.000 gleich formatierten Fragmenten ist auch der
CPU-Gewinn statistisch abgesichert. Die übrigen Zeitmessungen streuen.

Eine erneute fünfmalige Paarmessung am 23. Dezember verglich den finalen
Quellstand mit dem lokal vorhandenen 3.8-RG-Artefakt. Bei 10.000 Fragmenten
betrug die CPU-Zeit für Einfügen, Zeichenabfrage und Undo am Anfang, in der
Mitte und am Ende 1.027 → 200, 990 → 44 und 972 → 32 µs. Bei 50.000
Fragmenten betrugen die drei Gewinne 5.667 → 245, 5.607 → 69 und
5.426 → 30 µs. Die Allokation pro Operation sank bei 50.000 Fragmenten
von etwa 803.248 auf 3.168 Byte. Alle aufgeführten Gewinne sind anhand
der Paarintervalle abgesichert.

### Formatieren und Rückgängigmachen in fragmentierten Dokumenten

Der Positionsindex wird bei Zeichen- und Absatzformatierungen inkrementell
aktualisiert. Zusammenhängende Formatierungsbereiche werden direkt ersetzt.
Die Schreibweise veränderlicher atomarer Einheiten kann sich extern ändern;
deren Exportpositionen werden wie zuvor neu ermittelt. `FormatProbe` prüft
die Formatierung und die vollständige Rückgängigmachung anhand der
ursprünglichen Dekorationsliste.

| Fragmente / Vorgang | Median CPU µs vorher → nachher | p95 Allokation Byte vorher → nachher |
| --- | ---: | ---: |
| 10.000, Zeichen am Anfang | 652 → 43 | 81.128 → 1.144 |
| 10.000, Zeichen in der Mitte | 641 → 24 | 81.128 → 1.144 |
| 10.000, Zeichen am Ende | 628 → 9 | 81.128 → 1.144 |
| 50.000, Zeichen am Anfang | 3.525 → 98 | 401.128 → 1.144 |
| 50.000, Zeichen in der Mitte | 3.528 → 47 | 401.128 → 1.144 |
| 50.000, Zeichen am Ende | 3.446 → 7 | 401.128 → 1.144 |
| 50.000, 1.000 Fragmente | 33.291 → 306 | 621.672 → 221.704 |

Fünf abwechselnde JVM-Paare pro Größe, pro Vorgang 30 Aufwärmschritte und
100 Messungen. Alle Zeichen- und Absatzformatierungen am Anfang, in der
Mitte und am Ende sowie die Bereichsformatierungen verbesserten sich
belastbar bei CPU-Zeit, verstrichener Zeit und Allokation. 149 Textpuffer-
und 173 Editor-Tests bestanden. Die CPU-Zeiten umfassen Formatierung und
Undo ohne JavaFX-Layout.

### Export mit Emoji

Ein Emoji-Fragment hält den zuletzt berechneten UTF-16-Text zusammen mit
seiner Unicode-Schreibweise. Änderungen an der Schreibweise führen zu einer
Neuberechnung. Eigene Emoji-Implementierungen werden bei jedem Zugriff
aufgerufen. Der Komponentenvergleich mit `MixedExportProbe` enthält alle
20 Fragmente ein Emoji und prüft die vollständige Dekorationsliste.

| Fragmente / Formatierung | Median CPU vorher → nachher | p95 Allokation in Byte vorher → nachher |
| --- | ---: | ---: |
| 500, einheitlich | 2,13 → 0,99 ms | 2.882.704 → 17.704 |
| 500, abwechselnd | 2,35 → 1,03 ms | 2.889.384 → 24.384 |
| 2.000, einheitlich | 34,15 → 12,96 ms | 44.530.504 → 70.504 |
| 2.000, abwechselnd | 32,59 → 20,50 ms | 44.563.992 → 103.992 |

Linux, fünf JVM-Paare pro Größe, 30 Aufwärmschritte und 100 Messungen.
Alle aufgeführten Ergebnisse sind anhand der Paarintervalle abgesichert.
Die Messung betrifft wiederholte Exporte nach dem ersten Aufbau des Puffers.
Beim p95 der verstrichenen Zeit für 2.000 abwechselnd formatierte Fragmente
bleibt das Ergebnis offen.
