# Serialized 3.5-RG compatibility fixture

`3.5-RG-document.ser` was created with the published library JAR from
https://github.com/RainerGa/rich-text-area/releases/tag/3.5-RG .
It contains `legacy 😀`, a bold text decoration and a one-cell table.
It must remain unchanged when testing later model versions.

The fixture checks the original serialization identities and the defaults for
attributes and column widths that did not exist in 3.5-RG.

Published 3.5-RG binary SHA-256 (checked against its release `SHA256SUMS`):
`91775ecfe937fb7cefa1c93c793057fe922f677647c16a4009c4bc945ee768ba`.
