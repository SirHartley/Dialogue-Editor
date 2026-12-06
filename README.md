# Dialogue.Editor

A tool for mod authors. Edit dialogue text and options in game, see the change at once, and write it back into your mod's `rules.csv`. The Advanced view edits whole rules rows, adds new ones and loads them into the running game.

Press **Ctrl+E** in any interaction dialog. An editor opens over the side panel with the paragraphs and options of the current step, the text since the last option click. Pick one, change the text, press **Apply**. **Save** writes all applied edits into the rules files; its tooltip lists each file with the rows it will change.

Each entry names the mod it comes from, and the strip under the text field shows its row id, rules file and line. Mods can ship several rules files and override each other's rows: the editor follows the game's load order, so it shows the copy the game loaded and says when another mod or the game holds a copy that did not load. Vanilla rows are listed with file and line.

**Vanilla rows can be edited too.** Save then changes the game's own `rules.csv` of this installation, nothing you can ship. The editor says so once, the first time it lists a vanilla row. Under **Tools**, the **Mods** tab lists the game and every enabled mod with a rules file: untick one to lock it against edits. A locked row gets **Copy to my mod** instead of Apply. It copies the whole row into the mod you marked with **Go here**, where it overrides the original after Save, and refuses when that mod loads too late for the copy to win.

Under **Tools**, the **Trace** tab lists every rule the current step fired, in order, with its trigger, mod and score, also rules that showed no text. Hover a row to see the rows on the same trigger that did not fire: a lower score, or the first condition that fails. Conditions are checked against the memory as it is now, and conditions that run a command are not checked. **Open** shows the selected row in the Edit view.

The **Memory** tab lists the keys of one memory of the dialog (local, entity, market, faction, global, player) with value and expiry. Type to filter. Select a key to change its value with **Set** or remove it with **Unset**; a full `$name` that is not set yet gets a row of its own. Back keeps what you set here, so a step can be run again with it. Outside local memory a set value is saved with the game like any other key.

The **Find** tab searches every loaded row for the typed text: text, options, script, conditions, trigger and id. **Open** shows the selected row's text in the Edit view, also when it is not on screen; such an edit shows in the game after Save.

The **Trigger** tab fires a trigger by hand. Type its name or pick one from the list: the triggers this step fired, the ones its options fire, and triggers with the same first words. The strip says how many rows the trigger has and which one would win now, or how many would fire with **All**. **Fire** runs it like a `FireBest` or `FireAll` script line; Back undoes what it changed in memory.

**Advanced** widens the editor over the dialog text. The left side lists every row the current step fired, the right side shows the selected row as a form: id, trigger, conditions, script, text with its `OR` variants, and one line per option (order, id, label). Trigger, Conditions and Script list what fits where you type: commands at the start of a line, triggers behind `FireBest` and `FireAll`, option ids behind `$option ==` and the commands that take an option. Tab or a click takes the pick, Enter only after Up or Down. Type in the empty last option line to add an option, empty an option's id to remove it. **Apply** checks the row first and names in red what would stop the game loading it: `=` in conditions, `==` in a script, a command the game does not have (with the closest one the rules files use), an option id that starts with `$`, a colon in a label, an id the file already has. **New row** adds an empty row after the selected one, **Duplicate** a copy with a free id, and an option no row answers gets a marker with **Add row**, which makes the `DialogOptionSelected` row for it. A row that is not saved yet reads "new" in the list and can be dropped with **Remove**. Rows of a locked mod are read only and offer Copy to my mod, and new rows then go to the mod marked Go here. The view covers the dialog's text: close the editor to read it, Ctrl+E opens it in the Advanced view again.

**Save** writes the files and has the game read the changed rules files again, so new conditions, scripts and rows work at once: click an option, or use Back to run the step again. Reading the game's `rules.csv` takes about two seconds.

**Back** returns the dialog to the step before the last option click and runs it again, with its text, options and rules memory, so you can edit text from earlier in the conversation. The history lasts until the dialog closes.

## Requirements

- Starsector 0.98.5a
- [PatchLib](https://github.com/Lukas22041/PatchLib)
- LazyLib

## Installation

1. Download the ZIP from the [latest release](https://github.com/SirHartley/Dialogue-Editor/releases/latest).
2. Extract it into `Starsector/mods/`.
3. Enable Dialogue.Editor and its dependencies in the launcher.

Safe to add or remove during a campaign. Supports Version Checker.

## What you can edit

| Entry | What changes in the file |
|---|---|
| Text | The rule's Text cell. With `OR` variants, the variant that was shown; the arrow in front of the entry lists the others and a row that adds one. An empty variant is removed. |
| AddText, AddTextSmall | The text argument of that line in the Script cell, with all its variants. |
| Code | Read only. A paragraph Java code added; names the class, method and line that added it. |
| Option | The label in the Options cell, or in the `SetOptionText` line that set it. |
| Highlights | The `SetTextHighlights` (or `Highlight`) and `SetTextHighlightColors` lines that follow the text or its AddText line. Written as the game reads them: colours first, then the words. |
| Option colour | The `SetOptionColor` line for that option. Default removes it, a new colour adds one to the row that sets the label. Presets plus any value `SetOptionColor` takes (`r,g,b,a`, a faction id, a settings colour, a `$variable`). |

`$tokens` stay as you type them and are replaced when the paragraph shows. Typing `$` opens a list under the caret with every token and memory key the dialog can print right now, its current value and where it comes from, followed by the names your mods' and the game's rules files use. Up and Down pick, Enter or Tab inserts, Esc closes, **Ctrl+Space** opens it anywhere. Known names are drawn in the interface colour. A name nothing knows is orange and named in the status line with the closest match; it does not block Apply. The status line also names two spaces between words, a quote that is not closed and a paragraph much longer than the game's own; none of them block Apply.

**Ctrl+Enter** applies the text.

**Ctrl+H** highlights the word at the caret, or the selection, as `SetTextHighlights` does; on a highlight it takes it off. Highlighted words are drawn in their colour, and a colour row under the field sets the colour of the highlight at the caret, or of all of them when the caret stands in none: Default, Good, Bad, Gray, Story or any value `SetTextHighlightColors` takes. Apply keeps text and highlights together, so a highlight follows a word you change. The game highlights the first whole word that matches, after the highlight before it; the status line says when that is not the word you marked. Text whose highlights the editor can't map (two highlight lines, a colour line after the words, a word not in the text as written) names the reason on Ctrl+H; edit those in the Advanced view.

Every row Save changes gets a line in its notes cell: `edited ingame - for review - changes: <list>` (`new row` for an added one), so you can find and review the edits later. Changed highlights add `highlights`. A text edit on a row with highlights you did not change adds `check highlights`: highlights match words, so they stop working when those words change.

## Limits

- Text added by code (hub missions, bar events, fleet encounters, descriptions) is listed as **Code**, read only; the entry names the class and line that added it, hover shows the two calls before ("game code" for calls inside the game). The game's own paragraphs, such as the echo of a clicked option, are not listed.
- Copy to my mod creates a missing rules file in the target mod, but not a missing folder.
- A rules file you change outside the game while it runs no longer matches what the game loaded. The entry says so, and its text can only be edited again after the game read the file again. **Reload file** in its strip does that: it drops the staged changes that no longer match the file, keeps the rest for Save, and has the game load the file. A Save that loads the file, or a restart, does it too.
- Save does not load a file again when a row the editor did not change would stop the game loading it. The status line names the row; the game keeps the rules it has.
- The Advanced view lists the rows the current step fired and the rows added there. Other rows are reached with Find, which opens their text.
- Option labels in the Options cell can't hold a colon; use `SetOptionText` for those.
- Save checks that the file still holds the text you started from, and that the new file reads back with every other row unchanged. If not, nothing is written for that file; **Reload file** on one of its entries drops the changes that no longer match.
- Back restores rules memory and the active person only. What a script did besides that (cargo, credits, fleets, reputation, the side panel picture) stays. It goes back at most 50 steps, and only while the options are the ones the last click on a rules option showed, so not inside paged option lists or bar events. In a fleet's comm link the first reply is the earliest step; Back does not return to the greeting.
- Applied edits wait for Save, also when you close the editor or the dialog. They are kept in `saves/common` as well: after a crash or a quit without Save, the first editor of the next run offers to restore them. Restored edits replace whole cells, only where the file still holds the text they started from, and show in the game after Save.
- Opening the editor, and every option click while it is open, reads the rules files of the enabled mods again. The game's own files are read once.

## License

MIT, see [LICENSE](LICENSE).

## Development

See [build and release instructions](docs/RELEASE.md) and the [code reference](docs/ARCHITECTURE.md).
