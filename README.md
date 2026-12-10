# Study Vault (phase 1 + phase 2a)

Personal, fully local Android study app. Kotlin, Jetpack Compose, Material 3, Room. No accounts, backend, AI API or analytics. The internet is used only to load images you choose to load.

## Open it
Android Studio (Ladybug or newer, JDK 17+): open this folder, let Gradle sync, run `app`. Android Studio creates the Gradle wrapper jar; `gradle-wrapper.properties` pins Gradle 8.9.

## Layout
- `core/`: plain Kotlin, no dependencies. Lenient JSON parser, importer and validator, Markdown parser, math to readable text, syntax highlighter, folder tree, links and backlinks, search, export. Tested without a phone.
- `app/`: Compose UI, Room storage, theme, share and import screens.
- `CONTENT_SPEC.md`, `INTERACTIVE_SPEC.md` (proposal only), `AI_GENERATION_PROMPT.md`.

## Run the core tests (needs only kotlinc)
```
kotlinc core/src/main/kotlin/com/studyapp/core/*.kt core/src/test/kotlin/SelfTest.kt -include-runtime -d t.jar && java -jar t.jar
```
Expected: `passed=111 failed=0`.

## Build status
- `core`: compiled with kotlinc 2.0.21 and all 111 checks pass. This covers the parser, importer, validation, folders, links across notes and interview items, search, filters, counts, stepper/quiz/tabs models, and the sample vault (9 files, no missing links, no fixes needed).
- `app`: written, **not compiled and not run**. The sandbox that produced it has no Android SDK or Maven access. Expect a few compile errors on the first Gradle sync (typically imports or an API signature). Send the error log and they are quick to fix.

## Scope so far
Phase 2a adds: Interview tab (folder browser with Java, SQL, Spring Boot, Coding scaffolding, filters, P0-not-confident quick filter, per-folder counts), question screen with Say / Know / Trap hidden until tapped, coding problem screen with hidden hint and solution, status and stars that survive re-import, links and backlinks between notes, questions and problems, search across all three, native stepper, quiz and tabs blocks, interview and coding AI prompts, database migration 1 to 2.

### Phase 1 scope
Notes tab with file-manager folders and breadcrumbs, colour-tinted folders (long-press: rename, move, export, delete, colour), search, import preview with auto-fix report, export of a file, folder or everything, note viewer with all rendered block kinds, backlinks, stars and recents, settings (top bar), image loading toggle with persistent image cache, copyable AI prompts. The vault starts empty. The sample vault (5 notes, 11 questions, 2 problems) is opt-in.

## Decisions that differ from the plan
- No `kotlinx.serialization`: AI-written JSON is often broken, and a strict library can't repair it. The app uses its own lenient parser and a small JSON tree. Stored content is the normalised JSON text.
- Folder backups use `{id, path, color}` objects (strings still accepted on import).
- Unknown and not-yet-interactive blocks are preserved in storage instead of being converted to Markdown.
- Backup envelope key is `schemaVersion` (not `version`).

## Known limitations
- Math is readable text, not typeset.
- `asset:` images are recognised but local image import and ZIP bundles are not built.
- Interview questions and problems can be imported but not yet created or edited in the app. In-app editing is phase 3.
- No dynamic interactive engine yet (see INTERACTIVE_SPEC.md). Stepper, quiz and tabs are fixed native blocks.
- Coding problems share the question status filter names (Not started = Todo, Learning = Attempted, Confident = Solved).
- Folder moves onto an existing folder path merge the files but drop the moved folder's own row.
- Roadmap files are stored and exported but have no screen yet (phase 3).
- Not tested on a device: rotation, TalkBack, font scaling, airplane mode.
