# CONTENT_SPEC (schemaVersion 1, as implemented through phase 2a)

Everything here is implemented and covered by `core/src/test/kotlin/SelfTest.kt`.

## Files and envelope
A file is one JSON object. Unversioned documents are version 1.

```json
{ "schemaVersion": 1, "type": "note", "id": "java-inheritance", "title": "Inheritance in Java",
  "folder": "Java/OOP", "tags": ["java"], "links": ["java-polymorphism"], "blocks": [ ... ] }
```
- `type`: `note`, `interview`, `coding` (all rendered), `roadmap` (parsed, normalised and stored; its screen arrives in phase 3).
- A batch or backup is `{"schemaVersion":1,"folders":[...],"files":[...]}`. `batch` and `documents` are accepted as aliases for `files`. A file's own `schemaVersion` wins over the envelope's. `folders` entries are strings or `{"id","path","color"}`.
- Top-level arrays of files, several JSON objects in one paste, and ```json fences are accepted.
- `schemaVersion` greater than 1 imports with a warning. Unknown parts are kept.

## Note blocks (rendered)
| kind | fields |
|---|---|
| markdown | `text` |
| explanation | `n` (auto-numbered 1, 2, 3 when missing or out of order), `title`, `text` |
| code | `lang`, `caption`, `code` (highlighted for java, kotlin, python, sql, js/ts, bash, yaml) |
| image | `url` (https only, or `asset:name` placeholder), `caption` |
| callout | `tone` = tip, warn or info, `text` |
| table | `headers`, `rows` (ragged rows are padded) |
| link | `target` (id or title), `label` |
| math | `latex`, `caption` |

Markdown: headings, lists (nested), quotes, tables, fenced code, rules, bold, italic, strike, inline code, links, `[[Title]]`, `[[Title|label]]`, `$inline$`, `$$display$$`.
Math is shown as readable text (Greek letters, super/subscripts, fractions as a/b, roots). It is not typeset math. Unsupported LaTeX stays readable as source.

## Interactive blocks (fixed native kinds, not the dynamic engine)
- `stepper`: `title`, `lang`, `code`, `steps[{lines:[start,end], title, text}]`. `lines` is one-based and inclusive; out-of-range values are clamped at render time and reported as warnings at import. Active lines get a bar and tint, the rest dim.
- `quiz`: `title`, `questions[{q, options[], answer, why}]`. `answer` is a zero-based index. An invalid index leaves that question unscored. Questions with fewer than 2 options are dropped. Results are not stored.
- `tabs`: `tabs[{label, blocks[]}]`. Inner blocks are normalised like top-level ones (nesting limit 3).
- A block of these kinds with too little data, and any unknown `kind`, is kept exactly as written in storage and export, and shown with a Markdown fallback (its `fallback` field if present, otherwise a readable outline).

## Interview and coding files
```json
{"type":"interview","folder":"Interview/Java","questions":[{"id":"q-...","q":"","say":"","know":"","trap":"","priority":"P0","depth":"L1","links":[]}]}
{"type":"coding","folder":"Interview/Coding/Arrays","problems":[{"id":"c-...","title":"","difficulty":"Easy","statement":"","hint":"","solution":{"lang":"java","code":"","explanation":""},"links":[]}]}
```
Defaults: priority P1, depth L1, difficulty Medium; missing ids are generated from the text. Status (Not started / Learning / Confident, or Todo / Attempted / Solved) and stars are stored outside the content, keyed `fileId#itemId`, so re-import never resets them. Items are identified by the file id plus the item id, so keep ids stable between re-imports.
Filters: P0 not confident, starred, priority, depth, status. Priority and depth filters hide coding problems.

## Stable ids
Stateful kinds (quiz, stepper, tabs, flashcards, checklist, interactive, simulation, collapsible, fillblank, matching, ordering) get `id` = given id, or `kind-<8 hex hash of content>`. Generated ids are written into the stored and exported JSON, so they survive export and re-import, and identical content gets the same id even after reordering. Duplicate ids in one file get a numeric suffix with a warning.

## Normalisation (reported in the "auto-fixed" list)
Code fences and surrounding prose removed, comments removed, trailing/missing/extra commas, single or curly quotes, unquoted keys, Python literals, raw line breaks and stray quotes inside strings, invalid escapes, unterminated strings and brackets, missing ids/titles/folders, plain-string blocks, loose `content` text, block kind aliases, unknown file fields ignored.
Problems that need a human look are warnings with a JSON path, for example `files[0].blocks[3].questions[0].answer: 5 is not a zero-based option index (0..2)`.

## Links
`links` array entries and `[[wiki]]` targets (outside code) work between notes, interview questions and coding problems. They resolve by id (notes, questions, problems), then note title or slug, then question text or problem title. Unresolved links stay valid and show as missing with a create action. Backlinks ("Related") come from resolved links in either direction.

## Folders
Paths use `/`. `..` and `.` segments are removed. Every folder has a stable id and a colour (`amber, moss, slate, lavender, teal, coral, rose`). New folders inherit the parent's colour, top-level ones get a stable palette pick. Backups include `{id, path, color}`. Importing never overwrites an existing folder's colour. Bookmarks, recents and folder colours live outside content, so re-import cannot erase them.

## Safety limits
Input 5 MB, nesting 64, 1000 files per import, 2000 blocks per note, tab nesting 3. Links: http, https, mailto only. Images: https only. Imported JSON is data; nothing is executed.
