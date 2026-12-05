# Architecture

Technical routing for the current implementation, checked against game `0.98.5a-RC9` sources (the `starsector-knowledge` skill), compiled against `0.98.5a-RC6`, and PatchLib `1.1.1`. Code paths below are relative to `jars/src/dialogueeditor/`; data paths are repository-relative. Search the named owner before adding another implementation.

| Reference | Scope |
|---|---|
| [CLAUDE.md](../CLAUDE.md) | Workflow, build gate and document upkeep |
| [README.md](../README.md) | What the mod does, requirements, use, limits |
| [RELEASE.md](RELEASE.md) | Version numbers, release builder, package contents and publishing |
| [CHANGELOG.md](CHANGELOG.md) | Change-note format and upkeep for every implementation task |

## Start here

| Change / symptom | Route |
|---|---|
| Ctrl+E does nothing | `DialogueEditorModPlugin.onGameLoad` -> `editor/EditorHotkey.processCampaignInputPreCore` -> `CampaignUIAPI.getCurrentInteractionDialog` -> `editor/EditorPanel.toggle` |
| Editor list is empty or misses a paragraph | PatchLib debug menu (Ctrl+P) for the five text patches in `tracking` -> `tracking/DialogueTracker.ruleText` / `commandText` -> [shown text contract](#shown-text) |
| Editor lists text from before the last option click, or does not follow a click | `tracking/ConversationPatch` -> `tracking/DialogueTracker.newStep` -> `editor/EditorPanel.stepShown` -> `Root.advance` |
| Back is greyed out or restores the wrong state | `tracking/ConversationHistory.previous` / `back`; [conversation history contract](#conversation-history) |
| An entry shows as read only or locked | `editor/Entry.readOnly` (the row's mod or the game is locked in `editor/ModLocks`, or no file holds the id) or `editor/TextEntry.readOnly` / `CommandTextEntry.readOnly`; the reason is the entry strip's second line from `Entry.state` |
| Copy to my mod is missing, greyed out or copies to the wrong mod | `editor/EditorPanel.buildEntry` (`Entry.copyable`, `ModLocks.target`, `rules/RuleFiles.fileOf`, `copyBlock`) -> `EditorPanel.copy` -> `editor/PendingEdits.add(Copy)`; [row copies contract](#row-copies) |
| A lock, the copy target or the vanilla warning is not remembered | `editor/ModLocks` (`saves/common/dialogueeditor_locks.json`); `editor/EditorPanel.warnVanilla` -> `editor/Popup.warnVanilla` |
| Unsaved edits are not offered after a restart, or come back wrong | `editor/EditJournal.store` (called by every `PendingEdits` change) / `offer` / `restore` (`saves/common/dialogueeditor_pending.json`); [shared constraints](#shared-constraints) |
| Trace tab misses a rule, shows a wrong score or a wrong reason in the popup | `tracking/DialogueTracker.fired` (filled by `RulePickPatch`, emptied by `newStep`) -> `editor/Trace.fired` / `rivals` -> `rules/RuleFiles.onTrigger` -> `rules/RulesCsv.rowsWith`; conditions run through `editor/LiveRules.condition` / `passes`; [trace contract](#trace) |
| Variant rows are missing, in the wrong place or stale after an edit | `editor/EditorPanel.fold` / `variants` -> `editor/VariantEntry.of`; `rules/RowEdits.addVariant` / `replaceVariant`; the arrow is `editor/Ui.fold` |
| Open in the Tools view picks the wrong entry or adds none | `editor/EditorPanel.open` -> `editor/RuleTextEntry.of` |
| Memory tab shows a wrong value or expiry, or Back drops a value set there | `editor/MemoryTab` (the dialog plugin's memory map through `editor/LiveRules.memory`) -> `tracking/ConversationHistory.outside`; [memory tab contract](#memory-tab) |
| Find misses a row, lists one twice or marks the wrong letters | `editor/FindTab.search` -> `rules/RuleFiles.candidates` (`rules/RulesCsv.rowsWith` per file) -> `RuleFiles.find` -> `EditorPanel.pending` -> `RuleFiles.held`; [find contract](#find) |
| Trigger tab lists the wrong triggers, a wrong row count or a wrong "would pick"; Fire does nothing or Back refuses after it | `editor/TriggerTab.read` (`rules/RuleFiles.triggers`, `firedBy`, `tracking/DialogueTracker.fired`) -> `TriggerTab.strip` (`RuleFiles.firedWith`, `editor/Trace.rows` / `pick`) -> `TriggerTab.fire` (`FireBest.fire` / `FireAll.fire`, `tracking/ConversationHistory.firedByHand`, `EditorPanel.stepFired`); [trigger tab contract](#trigger-tab) |
| A Tools tab loses its scroll place or its field loses the typed text on a rebuild | `editor/ToolTab` (`keepScroll` / `restoreScroll` from `EditorPanel.rebuild`); a tab keeps its fields as members and adds them again on each build |
| Mods tab lists the wrong mods | `editor/EditorPanel.buildMods` -> `rules/RuleFiles.mods` |
| An entry names the wrong mod, file or line, or misses a copy that did not load | `editor/EditorPanel.load` -> `rules/RuleFiles.find` -> `rules/RuleFiles.files` (merge order) -> `rules/RulesCsv.rows` -> `rules/RulesIndex.pick`; [rules merge contract](#rules-merge) |
| An entry says the file changed since the game loaded it | `editor/Entry.state` / `changedOnDisk` -> `rules/RuleFiles.Source.matches` -> `rules/RulesIndex.matches` (trigger and text of the file row against the loaded rule) |
| Reload file is missing, keeps a change it should drop or does not load the file | `editor/EditorPanel.reloadable` (`Entry.changedOnDisk`, `PendingEdits.stuck`) -> `reloadFile` -> `rules/RuleFiles.forget`, `editor/PendingEdits.reload` / `loadProblem(RuleFile)` -> `tracking/RulesReloadPatch.reload`; [rules reload contract](#rules-reload) |
| A `$name` has the wrong colour, the token list misses a name or shows a wrong value | `editor/Tokens.of` (`RulesAPI.getTokenReplacements`, the dialog's memory map) and `Tokens.written` -> `rules/RuleFiles.names` -> `rules/RuleNames.scan`; `Tokens.spans` / `match`; [tokens contract](#tokens) |
| A list of commands, triggers or option ids is missing, wrong or opens at the wrong place | `rules/RowWords.at` (what the caret's place takes) -> `editor/RuleWords.in` (`rules/RuleFiles.words` -> `rules/RulesCsv.cells`; `RuleFiles.triggers`; the form's option lines) -> `editor/MultilineTextField.showWords` -> `editor/Tokens.match`; [advanced view contract](#advanced-view) |
| A text warning is missing or wrong (two spaces, quotes, long paragraph) | `editor/EditorPanel.warnField` / `checkField` and `editor/AdvancedView.check` -> `rules/TextChecks.text`; [tokens contract](#tokens) |
| The token list opens in the wrong place, takes no click or draws under a strip | `editor/MultilineTextField.listBox` / `drawList` / `processInput`; `editor/EditorPanel.build` adds the field last |
| An option is missing from the list | `editor/EditorPanel.options`; only options a recent rule added or relabelled are listed, see [options contract](#options) |
| Apply shows "no longer matches the file" | The file changed since the editor opened, or the loaded rule differs from the file: `rules/RowEdits.replaceVariant` / `replaceOptionText` / `replaceArg` and `same` |
| Save fails or writes the wrong cell | `editor/PendingEdits.save` -> `rules/RulesCsv.parse` / `write` / `verify` -> `rules/RuleFiles.write`; a locked file is refused in `PendingEdits.save`; [rules.csv contracts](#rulescsv-contracts) |
| Advanced view misses a row, shows a grey form or keeps Apply grey | `editor/AdvancedView.read` (`editor/Trace.fired`, rows kept after a save, `editor/PendingEdits.added`) -> `select` -> `check` (`rules/RowChecks.row`, `optionProblem`, `editor/LiveRules.unknownCommand`, `idProblem`); [advanced view contract](#advanced-view) |
| A new row lands in the wrong file or place, or Add row is missing on an option | `editor/AdvancedView.add` / `answered` (`rules/RuleFiles.answered`) -> `editor/PendingEdits.Added` -> `PendingEdits.save` -> `rules/RulesCsv.insert` |
| Save does not load the saved rows into the game, loads when it need not, or reports "Saved but not loaded" | `editor/EditorPanel.save` -> `PendingEdits.save` (`Edit.live` from `editor/Entry.live`, `loadProblem`) -> `PendingEdits.written` -> `EditorPanel.loadWritten` -> `tracking/RulesReloadPatch.reload` -> `tracking/DialogueTracker.reloaded`; [rules reload contract](#rules-reload) |
| The editor is in the wrong place or has the wrong width after a view switch | `editor/EditorPanel.place` (`leanW`, `advanced`), also called from `keepOnTop` |
| Review note missing or wrong | `editor/PendingEdits.save` -> `rules/RowEdits.addReview` |
| Shown paragraph not updated after Apply, or paragraphs overlap | `editor/LiveRules.relabel` (`LabelAPI.setText`, `autoSizeToWidth`, `TextPanelAPI.updateSize`) |
| Option colour not shown | `editor/OptionEntry.applyColour` -> `InteractionDialogAPI.setOptionColor`; colour names in [options contract](#options) |
| Step strip shows the wrong step, or the layout overlaps on a low panel | `editor/EditorPanel.buildStep` (`tracking/ConversationHistory.count` / `stepOption`); `editor/EditorPanel.build` gives the list what a 40 px field or an option's label field and colour rows (`colourRows`) leave, at most 27% of the height |
| Overlay in the wrong place, clicks reach the dialog below | `editor/EditorPanel` constructor (`rightOfTop` of the text panel) and `Root.processInput` -> `editor/Ui.Canvas.keepMouse` |
| A tooltip stays on screen after its control is gone | `editor/Ui.dropTooltips`, see [shared constraints](#shared-constraints) |
| Fleet display or a picture draws over the editor | `editor/EditorPanel.keepOnTop`, see [shared constraints](#shared-constraints) |

## Registration and lifecycle

| Registry / hook | Owners |
|---|---|
| `mod_info.json` | `modPlugin` `dialogueeditor.DialogueEditorModPlugin`; jar `jars/DialogueEditor.jar`; dependencies PatchLib, LazyLib; `utility` because nothing is saved |
| `DialogueEditorModPlugin.onGameLoad` | Clears `DialogueTracker` and `ConversationHistory` and adds `EditorHotkey` as a transient listener once per load |
| PatchLib discovery | PatchLib scans the jar for `@Patch` classes: `tracking/RulePickPatch` (every `RuleAPI` class), `tracking/FireBestTextPatch`, `FireAllTextPatch`, `AddTextPatch`, `AddTextSmallPatch` (their vanilla rule commands), `tracking/ConversationPatch` (`RuleBasedInteractionDialogPluginImpl`), `tracking/DialogDismissPatch` (every `InteractionDialogAPI` class), `tracking/MemoryJournalPatch` (every `MemoryAPI` class), `tracking/RulesReloadPatch` (the engine's `Rules` class, by name); nothing is registered by hand |
| `data/config/version/version_files.csv` | Version Checker entry for `DialogueEditor.version` |

The tracker records while dialogs run, whether or not the editor is open: the last 200 picked rules and the shown paragraphs of the current step (at most 80), each with its text panel. A dialog opening or an option click starts a step and drops the paragraphs before it. `ConversationHistory` keeps the last 50 steps of the open conversation with the memory keys each step changed, and drops them when the dialog is dismissed, another dialog starts a step, or a game loads. Ctrl+E reads the rules files of the enabled mods and the game, builds the list and adds the overlay to the dialog; Ctrl+E again or Close removes it. Staged edits, row copies and new rows live in `PendingEdits` until Save, also across dialogs. `EditJournal` writes them as data to `saves/common/dialogueeditor_pending.json` on every change and offers them once in the next run. Save writes the files and has the game load again every rules path with a saved change it does not run yet. Locks, the copy target and the "vanilla warning shown" flag are in `saves/common/dialogueeditor_locks.json` (`ModLocks`). Nothing is saved in the save game.

### Build and checks

`tools/ReleaseBuild.java` (`build`, `package`) and `tools/ReleaseBuildChecks.java` compile against `lib/` and never ship in the release jar; they, `lib/` and `.github/workflows/release.yml` are owned by [RELEASE.md](RELEASE.md). `tools/RulesCsvChecks.java` runs headless from the repository root against the classes `build` leaves in `out/release-build-*/classes`, with an optional path to a real rules file:

```text
java -cp "out/release-build-<n>/classes:lib/*" dialogueeditor.tools.RulesCsvChecks [path/to/rules.csv]
```

It checks the reader (BOM, comment rows, skipped empty lines, doubled quotes, multi line cells, curly quotes, CRLF, first row per id), the writer (only the edited cell changes, missing trailing columns, curly doubles straightened, CRLF kept, empty values, no change means same bytes), text variants (replace, remove first and last, add, stale text rejected), option labels (`id:text` and `order:id:text`, colon and newline rejected), script lines (tokens with escapes, `AddText` argument replaced, `SetOptionColor` added, changed and removed, highlight commands found) the review note (new, merged, `#` script line skipped by the loader), the partial read (`RulesCsv.rows`: only the named rows, line numbers over multi line cells, ids with quotes, last row without a line break, CRLF, no write, mismatched quotes) the merge (`RulesIndex.pick`: first mod wins, dropped copies, trigger and text pick the path, a replacing mod is read alone, `#` ids; `matches`), row append (`RulesCsv.blank`, `append`: missing last line break, quoting, CRLF, new file, value for a missing column refused) and `RuleFiles.copyBlock` (game row, earlier mod, later mod, replacing mod) `RuleNames` (names of a file, where a name ends), `RowChecks` (each loader error, the commands of a cell, and with a path that no row of the file has an error), option rows (`RowEdits.optionRows`, `optionsCell`, `replaceCell`), row insert (`RulesCsv.insert`: behind a row with a multi line cell, behind the last row, CRLF, a row of another file refused) `RulesCsv.rowsWith` (every needle, any case; with a path, the rows of six triggers against the full read), `RulesCsv.cells` and `RuleFiles.words` (quotes, comment rows, a missing column; with a path, every row against the full read) and `RowWords.at` (each place a list opens, and where none does). With a path it round trips the file, verifies edits to rows spread over it and compares the partial read of every seventh id with the full read; the vanilla `rules.csv` takes about a second per full parse and about 0.1 s for a partial read of 1400 rows.

## Source owners

Use `rg --files jars/src/dialogueeditor` for the complete inventory.

### `tracking`

| File | Owner / connection |
|---|---|
| `tracking/DialogueTracker.java` | Static store: recent picked rules (oldest first), the last pick, and the current step's `Shown` paragraphs (text panel, rule id, rule, command or null, raw text, label). `raw` is updated after an edit so a reopened editor matches. `reloaded` marks every rule it holds as `stale`: the game read its rules again and fires other objects now |
| `tracking/RulePickPatch.java` | `@After` on `pickText` of every `RuleAPI`: records the rule and the variant it returned |
| `tracking/FireBestTextPatch.java`, `FireAllTextPatch.java` | Redirect around `addParagraph` in the private `addText(ruleId, text)`: pairs the returned label with the last pick of that rule id |
| `tracking/AddTextPatch.java`, `AddTextSmallPatch.java` | Redirect around `addParagraph` in `execute`: records the label with the command's first token, the raw argument |
| `tracking/ConversationPatch.java` | On `RuleBasedInteractionDialogPluginImpl`: redirect around `fireBest` in `init` (the opening step), `@Before` `optionSelected` (a click step), `@After` `optionSelected` (records the options shown and tells the editor) |
| `tracking/MemoryJournalPatch.java` | `@Before` on `set`, `unset`, `expire`, `addRequired`, `removeRequired` and `clear` of every `MemoryAPI` class: passes the key to `ConversationHistory.changing` while a conversation has steps; one static check otherwise |
| `tracking/RulesReloadPatch.java` | `reload(path, dialog, memory)`: loads one rules path again in the running game. `@Before` on the static method behind `RulesAPI.getAllMatching` of the engine's `Rules` class; it does nothing unless `reload` is calling with its own trigger name. Called from `EditorPanel.loadWritten` after a save |
| `tracking/DialogDismissPatch.java` | `@After` `dismiss` of every `InteractionDialogAPI` class: drops the history and the editor reference |
| `tracking/ConversationHistory.java` | Steps of the open conversation: rules plugin, the dialog's plugin then, option text and id, the options shown before the click, active person, the keys the step changed as they were before; the options shown after the last step; `count`, `stepOption`, `previous` and `back` |

### `rules`

| File | Owner / connection |
|---|---|
| `rules/RulesCsv.java` | Byte exact reader that mirrors the game's loader, `write` (replaces only the edited cells' bytes) and `verify` (re-reads the result and compares every row); `rows` (partial read: walks the bytes with the loader's quote rules and builds cells only for rows whose first cell is a wanted id) and `line` (line of a row in its file); `blank` (a new file with only the header), `insert` (adds a row behind a given row and re-reads the result) and `append` (the same at the end). A partial read can't be written. No game types |
| `rules/RulesIndex.java` | The game's merge for one row: `pick` returns the copy the game loaded and the copies it dropped, `matches` compares a file row with the loaded rule. No game types |
| `rules/ScriptTokens.java` | Port of `Misc.tokenize` with token spans and the operator kind, `quote`, `plainOrQuoted`. No game types |
| `rules/RowChecks.java` | What the loader throws on in a row's conditions, script and options cells, as a sentence with the line; `commands` names the command each line runs. No game types |
| `rules/TextChecks.java` | Text that loads but shows oddly: two spaces, an odd number of quotes in a variant, a paragraph longer than `LONG`. No game types |
| `rules/RowWords.java` | `at`: whether the caret in a trigger, conditions or script cell stands where a command, a trigger or an option id goes, and where that word starts. No game types |
| `rules/RowEdits.java` | Cell level edits: text variants, option labels, script line arguments, `SetOptionColor` lines, highlight detection, the review note; `optionRows` / `optionsCell` (an options cell as order, id and label per line and back; `#` lines keep their place), `replaceCell` (a whole cell, refused when the file's cell changed). No game types |
| `rules/RulesCsv.java` (partial reads) | `rows` (rows by id), `rowsWith` (rows whose bytes hold every needle, any letter case, optionally one of a second list, up to a limit) and `heads` (id and trigger of every row with plain first cells); all walk the bytes with the loader's quote rules and build cells only for the picked rows. `cells` reads named columns of every row that is no comment and builds no other cell |
| `rules/RuleNames.java` | `scan`: the `$names` written in a rules file; `end`: where a name ends in text. No game types |
| `rules/RuleFiles.java` | `onTrigger` (the merged rows of one trigger), `candidates` and `held` (rows that hold a text), `triggers` (rows per trigger, from `RulesCsv.heads`, cached like `names`), `firedBy` (triggers the rows of given option clicks fire), `firedWith` (FireAll or FireBest, from the scripts that fire a trigger), `names` (the `$names` per rules file, scanned once until `forgetNames` or a `write`), `words` (the commands a file's conditions and scripts run and the options its rows add, from `RulesCsv.cells`, cached like `names`), `files` (per path of the merged `rules` setting: enabled mods in load order, then the game's own copy), `find` (a `Source` per wanted rule: file, line, cells, files with dropped copies), `mods` (mods with a rules file in load order, then the game), `fileOf`, `copyBlock` (why a copy in a target file would not load), `answered` (option ids a row on `DialogOptionSelected` compares `$option` with), `line` and `taken` (where a file holds an id, whether any does), `header`, `read` and `write` with `FileChannel`; `write` creates a missing file but not a missing folder. The game's files are read once per session and the cache follows `write` |

### `editor`

| File | Owner / connection |
|---|---|
| `editor/EditorHotkey.java` | Ctrl+E while an interaction dialog is open |
| `editor/EditorPanel.java` | The overlay: builds the entry list from the tracker and the rules files; title with the `?` help icon, step strip with Back, list (kind, preview, source mod), text field, colour row, entry strip with Apply or Copy to my mod, status line, bottom row with the Edit / Tools / Advanced toggles, Close and Save; the Tools view holds the tab bar, the Trace and Mods tabs, and one `ToolTab` per other tab; `place` sizes and anchors the overlay per view; `save` and `loadWritten` write the files and have the game load them, the Save button's tooltip is `PendingEdits.summary`; shows the vanilla warning once; reloads on the frame after an option click |
| `editor/AdvancedView.java` | The Advanced view: step strip, list of the step's rows and the rows that wait for Save, New row / Duplicate / Remove, and the selected row as a form (id, trigger, conditions, script, text, option lines); `check` before Apply, `apply` stages one edit per changed cell or writes into the new row |
| `editor/Entry.java` | Base of one editable thing: kind, preview, raw text, source mod, read only reason, `state` (mod, file and line, read only, dropped copies, file changed, or the reason in red), `apply`, `stage`, which runs the change on the cell as loaded before it is queued, and `live` (the edit reaches the rule the game runs) |
| `editor/TextEntry.java` | The shown variant of a rule's text cell; live edit sets the rule's text list and the label |
| `editor/VariantEntry.java` | The other variants of that cell, listed under the text entry while it is unfolded, and the row that adds a variant; live edit changes the rule's text list |
| `editor/CommandTextEntry.java` | The argument of an `AddText` or `AddTextSmall` line, all variants; live edit sets the command token and the label |
| `editor/OptionEntry.java` | An option's label from the options cell or a `SetOptionText` line, and its `SetOptionColor` line |
| `editor/LiveRules.java` | Changes to the loaded rules: token replacement, label resize, finding a command token through `getCommandClass` / `getCommandParams`; `knownCommand` / `unknownCommand` (whether the game has a class for a command name; the message names the closest command of `RuleWords.commandNames`) |
| `editor/PendingEdits.java` | Staged cell changes (`Edit`), row copies (`Copy`) and new rows (`Added`); `save` groups them by file, re-reads each file (or starts a new one for a copy or a new row), appends the copies, inserts the new rows, applies the edits in order, adds the review note, checks the result with the loader's rules when the game has to load it (`loadProblem`), writes, and keeps a failed or locked file's edits. `written` lists the files of the last save the game has to load again; `summary` lists per file what the next save changes. Remembers which rows were copied and from where until their path is loaded |
| `editor/ModLocks.java` | Locked mod ids (and the game), the copy target and the warning flag, read from and written to `saves/common` |
| `editor/Popup.java` | The game's popup over the dialog (`InteractionDialogAPI.showCustomDialog`): the vanilla warning with one button, the restore offer with two |
| `editor/EditJournal.java` | Unsaved edits as data in `saves/common`: `store` on every `PendingEdits` change, `offer` once per run when an editor opens, `restore` stages them again |
| `editor/Trace.java` | `fired` (the step's rules with source and score), `rivals` (the rows on a fired rule's trigger that did not fire, each with its score, its first failed condition or "command, not checked"), `rows` and `pick` (the loaded rows of a trigger and which of them firing it would run now) |
| `editor/ToolTab.java` | Base of a Tools tab built outside `EditorPanel`: `build`, `stepChanged`, `advance`, the scroll list with its kept offset, selectable rows |
| `editor/MemoryTab.java` | Memory tab: scope toggles, filter, key table (value, expiry), strip with value field, Set and Unset |
| `editor/FindTab.java` | Find tab: search field, hit cards (matching line, row id, cell, mod, file, line), strip with Open |
| `editor/TriggerTab.java` | Trigger tab: name field, related triggers (fired this step, fired by an option's row, same prefix) or the triggers that hold the typed text, strip with Best / All, the outcome line and Fire |
| `editor/RuleTextEntry.java` | A text variant of a row that is not on screen, opened from the Tools view; live edit sets the rule's text list when the rule is in memory |
| `editor/Tokens.java` | The `$names` of the selected entry's dialog: `of` (generator tokens, printing memory keys), `match` (the list for what is typed; the static form takes any list of names), `spans` (known and unknown names in a text), `unknown` (status line with the closest name), `closest` (the name one or two edits away) |
| `editor/RuleWords.java` | The lists a row's fields show besides `$names`: commands and option ids from `RuleFiles.words`, triggers from `RuleFiles.triggers`, the form's own options first; `in` gives a field its `Finder` |
| `editor/MultilineTextField.java` | Copy of Illustrated.Entities' text field with `$` and `%` allowed. With `tokens(...)` it draws `$names` in their colour and shows the token list under the caret; with `words(...)` it lists commands, triggers or option ids where the finder names a place; `onEdit` and `onApply` (Ctrl+Enter) call back into the panel; `oneLine` makes Enter run an action, `hint` shows gray text while empty, `compact` makes a 22 px box hold a line and centres it like a label of the same height, `lock` makes it read only and gray, `tabStop` joins the Tab order of its focus group, `onFocus` tells the panel |
| `editor/Ui.java` | Colours, painted panels that run `Runnable` buttons, fitted labels (`line` adds the full text as tooltip when cut), heading, help icon, bordered strip, rule, table head, buttons, area toggle, checkbox |

## Contracts

### Shown text

- `FireBest.applyRule` and `FireAll.applyRule` call `addText(rule.getId(), rule.pickText())` and then `rule.runScript`. `addText` replaces tokens and calls `dialog.getTextPanel().addParagraph(text)` once. FireBest adds the rule's options before `addText`; FireAll adds the options of all matches first.
- The vanilla rule's `pickText` returns an element of the live `getText()` list, so identity finds the variant. `getText()` and `getOptions()` are the live `ArrayList`s; `getScriptCopy()` copies the list but not the expressions.
- A text entry with a known row has a fold arrow. Unfolded, `EditorPanel.variants` lists the cell's other variants and an add row after it as `VariantEntry`s. Each holds its index and the variant count, so they are made again after every apply. A variant row changes the live `getText()` list only while it has as many elements as the file's cell. The arrow panel is added after the row's button and takes the click first: a panel passes input to its last child first.
- `AddText` and `AddTextSmall` split their replaced argument on `\nOR\n` and add one paragraph; the first token's `string` is the raw argument without quotes.
- Text added by Java (hub missions, bar events, fleet encounters, descriptions) and by other commands is not tracked and cannot be edited.

### Options

- Option ids in the option panel are the rule's option id strings; `hasOption(id)` finds them. The panel has no getter for a label.
- Rules are walked oldest first: a rule adds its options, then its script's `SetOptionText` and `SetOptionColor` lines change them, so the newest wins.
- `SetOptionText` sets the label without token replacement; option cells get token replacement. A label in the options cell can't hold a colon.
- `SetOptionColor` reads its colour with `Token.getColor`: `r,g,b,a`, `good`, `bad`, `highlight`, `h`, `story`, `gray`, `grey`, a faction id, a settings colour or a `$variable`. Default is `Misc.getButtonTextColor()`.
- A colour without a `SetOptionColor` line is added to the row that sets the label. Adding or removing a line shows in the running game through `setOptionColor`; the loaded rule gets the changed script when Save loads its file again.
- Script expressions are an obfuscated class (`com.fs.starfarer.campaign.rules.A` on 0.98.5a-RC9) with public `getCommandClass()` (full class name) and `getCommandParams()` (live token list without the command name). They are called through `MethodHandles` by those names only.

### Conversation history

- `optionSelected(text, optionData)` prints the clicked label with `dialog.addOptionSelectedText(optionData)`, which needs that option in the panel, then sets `$option` in local memory and fires `DialogOptionSelected`. Back restores the options from before the click (`getSavedOptionList`, `restoreSavedOptions`) and calls `optionSelected` again with the stored text and id.
- `init` runs `updateMemory` and fires the opening trigger only outside embedded mode, so an embedded plugin has no opening step: in a fleet's comm link the fleet plugin fires `OpenCommLink` on its delegate itself, and the first reply is the earliest step. Back to the opening clears the options and calls `init`. `ReinitDialog` runs `init` inside a click; that opening is part of the click's step, since Back to the click would run `ReinitDialog` again and land on the same step.
- `FAILSAFE_LEAVE`, `DumpMemory.OPTION_ID`, dev menu options and option data that is not a `String` are not steps.
- A step journals memory changes instead of copying memory: the first change to a key in any memory while the step is current records the key as it was (present, value, expire, required links). Copying all keys per click took over a second with 20000 global keys, mostly in `getExpire`, which walks the expire list. Back undoes the current step's journal, then the earlier step's: removes the recorded keys' links, unsets the keys that were absent, sets the others with their expire, adds the links. Values are references, so an object changed in place keeps its change.
- `firedByHand` records the option entries after a trigger was fired from the Trigger tab, as the end of a click does.
- `outside` runs a change made by hand (the Memory tab) without journaling it and writes the key's new state over every step's journal entry for it, so Back keeps the change.
- `Memory.unset` (vanilla's only `MemoryAPI` class, `DoNotObfuscate`) removes a dependent's required links before it unsets the dependent through itself, so a key removed that way comes back from Back without its links.
- Back also sets the target's active person and calls `notifyActivePersonChanged`. Anything else a script did (cargo, credits, fleets, reputation, the visual panel) stays.
- The rules plugin is not always the dialog's plugin: `FleetInteractionDialogPluginImpl` runs a fleet's comm link through an embedded `conversationDelegate` (a new one per comm link), and `PaginatedOptions` and `BarCMD` set themselves as the dialog's plugin during a step. Back refuses when the current and the earlier step ran in different rules plugins, or when the option entries differ from the ones the last step ended with (`getSavedOptionList` keeps the entries; `setOptionText` and `setOptionColor` change them in place). It sets the dialog's plugin back to the one the step started with, and for a comm link step sets the static `FleetInteractionDialogPluginImpl.inConversation` again, since cutting the link clears it and the fleet plugin forwards clicks only while it is set.
- The dialog impl's `dismiss()` (`com.fs.starfarer.ui.newui.Oo0O` on 0.98.5a-RC9) only sets a flag; `dismissAsCancel` calls it.

### Rules reload

- The engine keeps its rules in static maps of `com.fs.starfarer.campaign.rules.Rules` (the class name is readable, its members are obfuscated). One static method loads one rules path: it drops the path's rules from the trigger sets, reads the path merged over all enabled mods and the game, and adds the rules again. The API has no call for it.
- Dev mode calls a check from `CampaignState.advance` every frame that loads a path again when the timestamp of the game's own copy changed. Mods' copies are not watched, and outside dev mode nothing reloads.
- `RulesReloadPatch.reload` gets to the loader without an obfuscated name: it calls `RulesAPI.getAllMatching` for a trigger no rule has, its `@Before` handler on the static method behind that call (static, returns `List`, four parameters) skips the body and calls the loader, found by shape (static, void, two parameters, one a `String`) with the context's method query.
- The loader throws on a row the game would refuse at start (assignment in conditions, comparison in a script, `$` option id, a repeated id on a trigger, a csv it can't read). The path then holds the rules read up to that row until a later load succeeds. The exception reaches `reload` wrapped by PatchLib's method handle call (`RuntimeException` "Failed to invoke method handle"); `reload` throws an `IllegalStateException` with the message of the first cause, which is the loader's own. Its "not found in [...]" lists every enabled mod's full path; the status line says "the game or an enabled mod" and cuts other long bracket lists (`EditorPanel.loadReason`), the log keeps the message whole. One reload of `data/campaign/rules.csv` with the game's rows takes about 2 s and writes one log line per row. In dev mode the game's own check logs a warning every frame for a rules path only a mod has.
- Rules the tracker and the editor hold from before a reload are no longer the engine's: an edit to their text does not reach the rules that fire next. `DialogueTracker.reloaded` marks them stale, `Entry.live` is false for them, and their edits make the next Save load the path again. A stale rule whose row got another id or was removed has no `Source`; its entries are read only and say so (`Entry.readOnly`), and `EditorPanel.apply` refuses a read only entry.
- Save loads a rules path again when a file of that path was written with a change the game does not run: an edit staged as not live (every Advanced view edit, a text or line whose rule or command token was not at hand, an added or removed `SetOptionColor` line), a row copy or a new row. Text and label edits that reached the loaded rule need no load.
- Before such a file is written, every row of the result is checked with `RowChecks.row`, `LiveRules.unknownCommand` and for an id that is in the file twice (`PendingEdits.loadProblem`). A problem in a row the save changed or added stops the save of that file. A problem in any other row lets the save through, but the path is not loaded and the status line names the row: a failed load would leave the game with part of the path. The status is one line, so `EditorPanel.save` puts what went wrong first and the saved files behind it; the cut rest is in the line's tooltip.
- Reload file reads one file again (`RuleFiles.forget` drops the cached copy of a game file) and plays the staged changes of that file onto it in order, on whole cells as Save would: a copy or new row whose id the file holds now, and an edit whose change throws or whose row is gone, are dropped; later edits on the same cell fail with it. Then it loads the path unless a row of the file would stop the loader. A file is stuck (`PendingEdits.stuck`) after a replay or a save of it failed, until Reload file or a save of it succeeds.
- After any load of a path, the staged edits of that path that were live are not anymore (`PendingEdits.loaded`): the game made new rules from the file, so the next Save loads the path again.
- A command name is known when the parent of `SettingsAPI.getScriptClassLoader()` loads `<package>.<name>` for a package of the merged `ruleCommandPackages` setting, which is the lookup of the engine's expression constructor.

### Advanced view

- The list holds each rule the step fired once, in firing order (`Trace.fired`), then rows saved from this view in the current step under a new id (`AdvancedView.kept`), and every `PendingEdits.Added` behind the row it goes after. A fired rule without a `Source` is listed gray; one that is stale and has none was renamed here and is left out.
- The form is one `MultilineTextField` per cell and three per option line, kept in the view and added again on every build. The field with the focus is added last, so its token list draws over the other fields and gets their clicks. Option lines beyond three are reached with the wheel (`optionTop`); the panel that takes the wheel is added after the option fields.
- A `#` line of an options cell has no fields. The view keeps it with the option line it stands behind (`AdvancedView.Kept`) and writes it back there.
- The top row is Id, Trigger, file and line, Apply. Below 1000 px the form has no file and line: the Trigger box is 176 px, which holds `OpenInteractionDialog` and `DialogOptionSelected` whole, and the Id box takes the rest. The list's tooltip names file and line.
- A compact field centres its line like a label of the same height (`MultilineTextField.textTop`); the label beside a one line box is given the box's height. Measured in game: both then sit on the same pixel rows.
- A cell counts as changed when its field no longer holds the text it was given. Apply stages one `PendingEdits.Edit` per changed cell with `RowEdits.replaceCell`, which is refused on Save when the file's cell is no longer the one the form showed. A new row has no edits: Apply writes the cells into its `Added`.
- An id edit is an edit to the `id` cell. `Source.rowId` stays the id the file has, so later edits and Save still find the row; `Source.cell("id")` is the new one.
- `check` runs on every edit and blocks Apply: empty id or trigger, an id starting with `#`, `RowChecks.row`, the option lines (`optionProblem`), a command the game has no class for (named with the closest command the rules files run, `Tokens.closest`), and an id the row's file or another new row for it already has (`RuleFiles.line`, asked once per typed id).
- Trigger, Conditions and Script list words besides `$names` (`RuleWords`). `RowWords.at` decides from the line up to the caret: the first word of a conditions or script line, also behind a `!`, is a command; the word behind `FireBest` or `FireAll`, and the trigger field, is a trigger; the word behind `$option ==`, `$option !=`, `$option =` and the first argument of the commands that take an option is an option id. Inside a quote, in a `#` line and in a `$name` there is no list. The lists hold what the rules files of the game and the enabled mods use, so a command no file runs is not listed; the game's `rules.csv` is read for them once, in about 50 ms (`RulesCsv.cells`).
- Tab or a click takes a word. Enter takes one only after Up or Down moved the pick: a new trigger or option id is typed out and ended with Enter, and the list must not swap it. The `$name` list still takes Enter.
- An option whose id no row on `DialogOptionSelected` compares `$option` with gets Add row (`RuleFiles.answered`, one byte scan per selected row, plus the new rows that wait for Save). Options that Java code handles have no such row either and get the marker too.
- New row, Duplicate and Add row put the row behind the selected row, in its file. When that mod is locked, or no row is selected, the row goes to the end of the same rules path in the mod marked "Go here" (`data/campaign/rules.csv` without a selected row); without such a mod the Mods tab opens. Rows added behind the same row keep the order they were made in.
- The lean views do not read the step for this view: `EditorPanel.load` hands `read` the fired rules and the view reads them when it is shown (`shown`) or before a save (`saving`). The read looks rows up in the files and scans them for answered options, which cost about 70 ms per option click.
- A newly selected row is scrolled into sight once (`restoreScroll`), so a step change or a new row never leaves the selection outside the list's window.
- The view covers the dialog's text, so the editor is closed to read it: an editor closed in the Advanced view opens in it again (`EditorPanel.reopenAdvanced`, for the session).
- Nothing in this view changes the rules the game holds. Edits reach the game when Save loads the file again.
- The wide panel starts at the left edge of the dialog's text panel and is as wide as text panel, gap and lean editor together (870 to 1110 px for the 500 px text panel); the lean views sit right of the text panel (`EditorPanel.place`).

### rules.csv contracts

- The loader reads UTF-8, drops every `\r`, strips a BOM, turns runs of curly double quotes into a structural `"` and runs of curly single quotes and bad bytes into `'`. `""` is a literal quote; a single `"` toggles quoting. Comma or newline outside quotes ends a cell or row; `#` first means a comment row; empty lines are skipped; the header is the first line.
- Text cells: trailing whitespace stripped, then split on a line holding only `OR`. Option cells: trimmed, one option per line as `id:text` or `order:id:text`, `#` lines skipped. Script cells: trimmed, one expression per line, empty and `#` lines skipped.
- The loader throws on a conditions or script line that is only spaces, has an open quote or a `\` at its end, two of the operators it knows (`=`, `!`, `!=`, `==`, `>=`, `<`, `<=`, `>`, `++`, `--`), an operator without a `$variable` in front (other than `!`), nothing after a comparing operator, or a `score:` without a whole number; on `=` in conditions and `==` in script; and on an option line without a colon, with a second colon, or with an id that starts with `$`. `RowChecks` finds these. A command name the game does not know also throws; `LiveRules.unknownCommand` checks that with the game's class loader.
- A write replaces only the edited cells' bytes, always quoted, with `\r\n` when the file uses it, and straightens curly quotes in new text. It is refused unless the result reads back with the same header, rows, comment flags and cell counts, and only the edited values changed.
- Every saved row gets `edited ingame - for review - changes: <list>` in its notes cell, merged into an existing note line. Without a notes column the line goes into the script cell behind `# `. A text edit on a row with `SetTextHighlights`, `Highlight`, `HighlightComms` or `SetTextHighlightColors` adds `check highlights`.
- Files are read and written with `FileChannel`. The script class loader blocks `java.io` (except a short list of streams and readers), `java.nio.file.File*` and `java.lang.reflect` for mod code, so the writer builds bytes in plain arrays; `ReleaseBuild build` refuses a jar that names a blocked class ([RELEASE.md](RELEASE.md)).

### Rules merge

Read in `com.fs.starfarer.campaign.rules.Rules`, the merged spreadsheet loader in `LoadingUtils` and the mod sort in `StarfarerLauncher` (0.98.5a-RC9).

- The `rules` array of the merged `settings.json` lists the rules paths; vanilla has `data/campaign/rules.csv` and `data/campaign/rules/askoniaCrisis2.csv`, mods can add more.
- Each path is merged on its own by id: every enabled mod that has the file, in load order, then the game's copy. The first row with an id wins as a whole row, later copies are dropped without a message. Rows with an empty id are skipped; rows whose id starts with `#` are not loaded.
- A mod that lists the path under `replace` in `mod_info.json` (`ModSpecAPI.getFullOverrides`) is read alone for that path; the first such mod in load order counts.
- The same id twice in one file stops loading. The same id in two paths loads twice when the triggers differ and stops loading when they are equal, so path, id and trigger name a loaded rule. `RuleAPI` has no getter for its file; `RulesIndex.pick` takes the path whose row has the rule's trigger, then the one whose text matches, then the first.
- Load order: the launcher sorts enabled mods by `sortString` when set, else by name, with `String.compareTo`. `ModManagerAPI.getEnabledModsCopy` is in name order, so `RuleFiles.files` sorts again.
- The game resolves its own files against its working directory, the core folder, so `RuleFiles` reads the game's copy at the relative path. When that fails, vanilla rows show as not found.
- Dev mode reloads the rules only when the game's own copy changes on disk. A mod file edited while the game runs differs from the loaded rules until the path is loaded again (a Save that loads it, or a restart); the entry strip says so.

### Row copies

- Every mod and the game can be edited until it is locked in the Mods tab. A row of a locked mod or of the locked game gets Copy to my mod instead of Apply. The copy goes to the mod marked "Go here" (`ModLocks.target`); without one the button opens the Mods tab.
- The merge replaces whole rows, so the copy is the whole row, at the same rules path in the target mod. It loads only when the target mod loads before the row's mod and that mod does not `replace` the path (`RuleFiles.copyBlock`); a copy of a game row always loads. A blocked copy greys the button and gives the reason.
- A copy is staged like an edit (`PendingEdits.Copy`): until Save the entry shows the row in its new file as "new row" (`Source.copyTo` through `Lookup.replace`), and edits are staged against that file. Save appends the row (`RulesCsv.append`), with `override of <mod> row, copied <game version>` in its notes cell, and refuses when the file already holds the id. A missing file is created with the origin's header; a missing folder is not (the class gate blocks `Files` and `File`), Save says so.
- Save loads the copy's rules path again, so the game runs the copy from then on. When that load is refused or fails, the entry says "copy of the <mod> row, loads after a restart" until a later load of the path.
- Saving a game file changes its timestamp, so in dev mode the game reloads that rules path; rules the tracker holds from before are then stale until the next step.

### Trace

- `FireBest` and `FireAll` call `pickText` on every rule they apply, with or without text, so `RulePickPatch` sees each fired rule. `DialogueTracker.fired` keeps them for the current step in firing order, a rule once per time it fired, at most 200.
- The tracker does not know which command fired a rule. Two or more fired rules on one trigger read as `FireAll` ("Fired on"), one as `FireBest` ("Won").
- The engine's rule and condition classes are obfuscated and the API has no list of rules per trigger, so the rows on a trigger come from the rules files (`RuleFiles.onTrigger`, merged like the game does). A condition line is parsed by the engine itself: conditions and script lines share one class with a public constructor from the line, and `LiveRules.condition` takes that class from a script line of a rule that fired. Its `execute` is the API's `ExpressionAPI.execute`; `getScore` and `getCommandClass` are public and keep their names.
- Conditions are checked when the popup opens, against the memory as it is then, after the step's scripts ran. A row can therefore show as passing although it lost when the trigger fired. Lines that run a command class, and lines with `++` or `--`, are not run.
- A score is the sum of the line scores (1, or the `score:N` at the line's end), as `Rules.getBestMatching` adds them.
- `DialogOptionSelected` holds most rows of the game (about 0.6 s to read them all), so only rows with `$option == <the clicked id>` are read: the option id is a second needle.

### Memory tab

- The scopes are the entries of the rules plugin's memory map (`RuleBasedInteractionDialogPluginImpl.updateMemory`): `local` is the active person's memory when there is one, else the target's; `entity`, `personFaction`, `sourceMarket` and `mission` are only in the map when they apply.
- `Memory.getExpire` returns -1 for a key without expiry and the days left otherwise. Expiry only counts down while the campaign runs, so 0 days ends when the dialog closes.
- A rules script stores every assigned value as the text it was written as (`$x = true` holds the String `true`); values set from Java keep their type. Set keeps the type the key has (Boolean, Float, Double, Integer, Long, else text) and its expiry; a key that is not set gets text. Other values can only be unset.
- Set and Unset run through `ConversationHistory.outside`: the change is not journaled, and every step that journaled the key gets the new state as its "before", so Back does not undo it.
- At most 100 keys are listed; global memory holds thousands in a long game.

### Find

- A search reads the bytes of every rules file for the typed text (`RulesCsv.rowsWith`, ASCII letters in either case) and parses only the rows that hold it, at most 200 ids for the 100 rows shown: a row can hold the text in a cell that is not searched. A `"` is doubled in the file, so the text is split at quotes and every piece must be in the row.
- A hit in bytes can sit in a copy the game did not load, so each id is looked up again as the loaded row (`RuleFiles.find`, with staged edits and copies on top through `EditorPanel.pending`) and its cells are checked: text, options, script, conditions, trigger, id, the first that holds the text. Comment rows and rows without id are skipped.
- The match is marked with `LabelAPI.setHighlight(int, int)`, last index included. `setHighlight(String...)` only marks a text that stands as a whole word.
- The search runs 0.3 s after the last key, at once on Enter, and again when the step changes.
- Open takes the row's own entry when the step shows its text, else adds one `RuleTextEntry` per text variant with the rule from `DialogueTracker.rule` when the tracker still holds it. `EditorPanel.open` gives the added entries the `Source` an existing entry of the row has, so edits to one row are staged against one copy of its cells.

### Trigger tab

- The trigger list comes from the first two cells of every row of every rules file (`RulesCsv.heads`, about 50 ms for the game's `rules.csv`, kept per file until the editor opens again or the file is written). An id counts once per trigger, so a row a mod overrides is not counted twice.
- "fired by" reads the rows on `DialogOptionSelected` that compare `$option` with an option on screen and takes the triggers their scripts fire with `FireBest` or `FireAll` by name; a trigger passed as a `$variable` is skipped. Triggers fired from Java are not known.
- The tab starts on FireAll when a script in a rules file fires the trigger with `FireAll`, or when two of its rules fired in this step; else on FireBest. Java can fire either, so Best / All can be switched by hand.
- The outcome line uses `Trace.pick`: the same condition check as the trace popup, against the memory as it is now. Lines that run a command are not run, so such rows count as "not checked" and can still win. `Rules.getBestMatching` starts its best score at 0, takes every row with the top score and picks one at random; `pick` names the row only when one has the top score.
- Fire calls the vanilla `FireBest.fire` / `FireAll.fire` with a null rule id and the dialog plugin's memory map. The run is part of the current step: its memory changes go into the step's journal, its text into the step's paragraphs, and `ConversationHistory.firedByHand` takes the options it left as the step's, or Back would refuse over changed options. The editor reads the step again on the next frame.
- For `DialogOptionSelected` only the rows for `$option` in local memory are read, the option clicked last.

### Tokens

- The engine replaces `$names` in two passes (`RulesAPI.performTokenReplacement`): the generator tokens of `RulesAPI.getTokenReplacements`, longest first, then `Misc.replaceTokensFromMemory`, which prints `String`, `Boolean`, `Float` and `Integer` values of every memory in the map, as `$key` and as `$memory.key`. Both replace by prefix, so `$playerNames` prints the name and an `s`.
- `Tokens.of` reads the same two sources for the selected entry: rule id, interaction target and the dialog plugin's memory map. It is built again on every selection and every step.
- A name is known when the generators or a memory of the dialog hold it (also keys that do not print), or when a rules file of the game or an enabled mod writes it. `Tokens.spans` marks the longest known prefix, as the engine would replace it; a name with no known prefix is unknown. Unknown names are orange in the field and named in the status line with the closest known name; they block nothing. The unknown name the caret is writing is neither marked nor named until the caret leaves it (`MultilineTextField.typing`).
- Without an unknown name the status line names odd text (`TextChecks.text`): two spaces between words, an odd number of `"` in one variant (each OR variant shows alone), a paragraph over 500 characters (longer than 99.9% of the game's). Quotes of the line the caret is in are not counted until it leaves the line; Apply checks the whole text and names the first warning behind "Applied". The Advanced view checks its Text cell the same way, behind any problem that blocks Apply. Warnings block nothing.
- The list holds generator tokens, printing memory keys (`$key` for local memory, `$memory.key` for the others) and, with "not set here", names from rules files. Order: names that start with what is typed, names that hold it, names with its letters in order; inside each, tokens, local memory, other memories, mods' rules files, the game's.
- Rules files are scanned for names on the first list or the first name no memory knows, not when the editor opens: the game's `rules.csv` takes about 50 ms. Mods' files are scanned again after the editor is opened again.
- The field draws each colour stretch of a line as its own `LazyFont.DrawableString`. `DrawableString.append(text, colour)` is not used: the LazyLib in `lib/` applies substring colours one glyph early in the first line.
- The list is drawn by the field in `render`, outside its own box, and clamped to the editor panel. The field is the last child of the body, so it draws over the strips below and gets their clicks first.

### Shared constraints

- The editor writes rules files under enabled mods' folders and the game's own rules files, each unless locked, and nothing else. The vanilla warning shows once per install, the first time an open editor lists a vanilla row that is not locked, and never while another popup shows. A row id that no file holds is read only.
- `EditJournal` writes nothing until the last run's file was offered, so a new edit can not overwrite it first. An `Edit` keeps the cell before and after it (`before`, `after`); a restored edit replaces the whole cell where the file still holds `before`, is never live, and makes the entry read "edit from the last session, shows after Save" (`PendingEdits.restored`). A restored copy needs its origin row as the merge finds it now (`RuleFiles.find`); an edit, copy or new row of a mod that is not enabled is dropped and counted. Escape on the offer counts as Discard.
- The live label is resized with `autoSizeToWidth` and the text panel told to lay out again; whether later paragraphs move with it is not checked in game yet.
- The patches call down and pass the label through, so other mods' redirects on the same calls still run.
- The dialog impl is also its visual panel: `showFleetInfo`, `showPlanetInfo`, `showImagePortion` and the like add their panel as a child of the dialog, after the editor, and no callback tells the editor. `EditorPanel.keepOnTop` runs each frame in `Root.advance`, checks `getChildrenCopy2` and re-adds the editor when it is not the last child. `bringComponentToTop` is not used because it also raises the dialog within its own parent. The warning popup of `showCustomDialog` is such a child too, so `keepOnTop` does nothing while `Popup.showing`.
- `addUIElement` resizes a scrolling element to its content and wraps it in a scroll panel of the height the element was created with. A rebuild makes new elements, so `EditorPanel.rebuild` reads each list's offset first and `restoreScroll` sets it again, limited to the element's height less the scroll panel's.
- A shown tooltip is a child of the screen's top panel, and only the `advance` of the component it belongs to takes it off again. A panel removes the tooltip of a direct child only, and only when it has faded out. `Ui.tooltip` therefore notes every tooltip it opens and `Ui.dropTooltips` removes the shown ones before the editor removes components: in `EditorPanel.rebuild`, `close` and `dialogClosed`.
- After a click the editor is marked stale and reloads in `Root.advance`, which runs after the panel's children advanced, so the body is swapped outside the click.
