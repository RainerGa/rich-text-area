# Fork extension API / Erweiterungs-API (3.10-RG)

## English

Use the control and view model on the JavaFX application thread. The library
provides rendering and editing primitives; the embedding application owns
extension permissions, persistence policy and process isolation.

`RichTextArea.getPresentation()` manages temporary named overlay layers and
paragraph graphic factories. Overlay ranges use native buffer positions: an
emoji or embedded object can occupy one internal unit while exporting multiple
UTF-16 units. Priorities order overlapping ranges. Each layer accepts at most
1,024 ranges, with at most 64 layers and 64 graphic owners. Graphics are discarded
after an edit so callbacks from an old revision cannot be reused. Non-shifting
layers are cleared on edits; shifting layers follow native positions. Clear each
owned layer/factory when its host component is disposed. These visual APIs do
not serialize or create undo entries. Host factories must return suitable nodes.

`RichTextAreaSkin.setParagraphVisibility(owner, predicate)` composes independent
filters by intersection. Remove only your filter by passing `null`. Revealing a
caret target removes filters that hide that target. Other filters remain active.

`RichTextAreaSkin.revealRangeIfNeeded(start, end)` takes a half-open range
in internal editor positions on the FX thread. It preserves focus, selection
and caret. A fully visible match keeps its position. If the geometry is not
available, the skin uses paragraph navigation. A range spanning multiple
paragraphs targets the paragraph containing the last selected unit. Invalid
or empty ranges are ignored.

`pasteTransformProperty()` optionally transforms pasted/dropped text through a
`CompletionStage<String>`. Completion is applied on the FX thread only if the
original buffer, revision, caret and selection still match and editing is allowed.
Failure or a null result vetoes the operation. Unchanged text preserves native
rich/image paste data; changed text is inserted as one plain-text transaction.

`DocumentAttributes` contains immutable properties and exported UTF-16 annotation
anchors. At most 128 properties and 1,024 annotations are accepted; property keys
are limited to 128 characters and values/annotation text to 16,384. Annotation tag
maps accept at most 32 entries. Use `TextBuffer.getExportedPosition` or its edit
event coordinates when crossing from native positions into exported text.
Full-document replacement restores page format, headers/footers and attributes
through undo/redo. Range replacement retains the surrounding document metadata.
Persisting new attributes requires a host format that explicitly retains them.

`TableDecoration` accepts positive finite relative column widths, one per column,
or an empty array for equal widths. Width arrays are copied on input/output.
Each cell owns the insertion position before its separator. Clicking or dragging
past the text stays in that cell. A table at the end of the document also
supports an empty last cell without an extra newline.

**Editing tables**

- Tab selects the contents of the next cell. Shift+Tab selects the previous
  cell. In an empty cell the caret is ready for typing. In the last cell of
  an editable table, Tab adds one row and moves to its first cell.
- Up and Down move through wrapped lines before crossing into the same
  column of the adjacent row. Double-click selects a word in the current
  cell. Triple-click selects the cell contents.
- Delete, Backspace and Cut preserve cell boundaries when editing text in
  a table. Inserting or removing a row or column preserves the formatting
  of the remaining cells. Undo restores the previous selection in one step.
- Each table occupies a single paragraph. Enter moves between rows or out
  of the table. Line breaks pasted into a cell become spaces.

`Fields.PluginField` stores literal identifiers, configuration and cached text;
it does not execute extensions. `Fields.snapshotStored` copies built-in field
configuration and rejects unknown subclasses before calling their methods.
Field evaluation and style inheritance retain the experimental limitations
listed in the release notes.

## Deutsch

Control und ViewModel werden auf dem JavaFX-Anwendungsthread verwendet. Die
Bibliothek liefert Darstellungs- und Bearbeitungsbausteine; Berechtigungen,
Persistenzrichtlinien und Prozessisolation verwaltet die Hostanwendung.

`RichTextArea.getPresentation()` verwaltet temporäre benannte Overlay-Ebenen und
Absatzgrafik-Factories. Overlay-Bereiche verwenden native Pufferpositionen: Emoji
oder eingebettete Objekte können intern eine Einheit, exportiert jedoch mehrere
UTF-16-Einheiten belegen. Prioritäten ordnen überlappende Bereiche. Je Ebene sind
höchstens 1.024 Bereiche zulässig, insgesamt 64 Ebenen und 64 Grafikbesitzer.
Nach einer Bearbeitung werden Grafiken verworfen, damit keine Callbacks alter
Revisionen wiederverwendet werden. Nicht verschiebbare Ebenen werden gelöscht;
verschiebbare folgen nativen Positionen. Beim Abbau einer Hostkomponente deren
Ebenen/Factories entfernen. Diese APIs erzeugen weder persistierte Daten noch
Undo-Einträge. Host-Factories müssen geeignete Nodes liefern.

`RichTextAreaSkin.setParagraphVisibility(owner, predicate)` verknüpft unabhängige
Filter per Schnittmenge. Mit `null` nur den eigenen Filter entfernen. Beim
Freilegen eines Cursorziels werden die Filter entfernt, die dieses Ziel verbergen;
andere Filter bleiben aktiv.

`RichTextAreaSkin.revealRangeIfNeeded(start, end)` erwartet auf dem FX-Thread
einen halboffenen Bereich in internen Editorpositionen. Fokus, Auswahl und
Cursor bleiben erhalten. Ein vollständig sichtbarer Treffer bleibt an seiner
Position. Bei fehlender Geometrie verwendet der Skin die Absatznavigation.
Bei mehreren Absätzen ist der Absatz mit der letzten ausgewählten Einheit
das Ziel. Ungültige und leere Bereiche werden ignoriert.

`pasteTransformProperty()` transformiert optional eingefügten/abgelegten Text über
`CompletionStage<String>`. Ergebnisse werden auf dem FX-Thread nur übernommen,
wenn Puffer, Revision, Cursor und Auswahl noch übereinstimmen und Bearbeitung
zulässig ist. Fehler oder ein Null-Ergebnis verhindern die Operation. Unveränderter
Text erhält native Rich-/Bilddaten; geänderter Text wird als eine Klartext-
Transaktion eingefügt.

`DocumentAttributes` enthält unveränderliche Eigenschaften und exportierte UTF-16-
Annotationsanker. Zulässig sind höchstens 128 Eigenschaften und 1.024 Annotationen;
Eigenschaftsschlüssel sind auf 128 Zeichen, Werte/Annotationstexte auf 16.384
begrenzt. Annotations-Tags erlauben höchstens 32 Einträge. Zur Umrechnung nativer
Positionen `TextBuffer.getExportedPosition` oder die exportierten Koordinaten der
Änderungsereignisse verwenden. Vollständiger Dokumentersatz stellt Seitenformat,
Kopf-/Fußzeilen und Attribute bei Undo/Redo wieder her. Bereichsersatz erhält die
Metadaten des umgebenden Dokuments. Neue Attribute müssen vom Speicherformat der
Hostanwendung ausdrücklich unterstützt werden.

`TableDecoration` akzeptiert positive endliche relative Spaltenbreiten, eine je
Spalte, oder ein leeres Array für gleiche Breiten. Eingabe-/Ausgabearrays werden
kopiert. Die Einfügeposition vor dem Zelltrenner gehört zur jeweiligen Zelle.
Klicken und Ziehen hinter das letzte Zeichen bleiben in dieser Zelle. Am
Dokumentende kann die letzte Zelle auch ohne abschließenden Zeilenumbruch
leer sein.

**Tabellen bearbeiten**

- Tab markiert den Inhalt der nächsten Zelle, Umschalt+Tab den der vorherigen.
  In einer leeren Zelle kann man direkt schreiben. In der letzten Zelle einer
  bearbeitbaren Tabelle fügt Tab eine Zeile an und springt in deren erste Zelle.
- Die Pfeiltasten nach oben und unten durchlaufen zunächst die Textzeilen
  einer Zelle und wechseln dann in derselben Spalte zur benachbarten Zeile.
  Ein Doppelklick markiert ein Wort, ein Dreifachklick den Zellinhalt.
- Entf, Rücktaste und Ausschneiden erhalten beim Bearbeiten von Zelltext die
  Zellgrenzen. Beim Einfügen oder Löschen von Zeilen und Spalten behalten
  die übrigen Zellen ihre Formatierung. Rückgängig stellt die vorherige
  Auswahl in einem Schritt wieder her.
- Jede Tabelle belegt einen Absatz. Die Eingabetaste wechselt die Zeile
  oder verlässt die Tabelle. Beim Einfügen in eine Zelle werden
  Zeilenumbrüche zu Leerzeichen.

`Fields.PluginField` speichert literale Kennungen, Konfiguration und
gecachten Text, führt aber keine Erweiterungen aus. `Fields.snapshotStored`
kopiert die gespeicherte Konfiguration eingebauter Felder und lehnt unbekannte
Unterklassen vor Methodenaufrufen ab. Für Feldauswertung und Stilvererbung gelten
weiterhin die experimentellen Grenzen der Release-Hinweise.


## Scrollable viewport / Scrollbare Ansicht

Call `RichTextArea.enableViewportLayout()` on the FX thread for a control in a
fixed viewport. Plain rows reuse their text nodes. The first call to
`getFullHeight()` or `fullHeightProperty()` enables continuous document
measurement again. Page layout and explicit paragraph measurements remain available.

Für eine Ansicht mit fester Höhe kann die Anwendung auf dem FX-Thread
`RichTextArea.enableViewportLayout()` aufrufen. Einfache Zeilen verwenden ihre
Textknoten erneut. Der erste Aufruf von `getFullHeight()` oder
`fullHeightProperty()` aktiviert wieder die laufende Messung des Gesamtdokuments.
Seitenlayout und explizite Absatzmessungen bleiben verfügbar.
