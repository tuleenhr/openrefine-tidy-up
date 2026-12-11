# Tidy Up: design

**Team:** Anvay (anvaypatil110), Surya (Surya80840), Tuleen (tuleenhr), Kelvin (ktetteh)

The project brief was written by the whole group together, so every decision from it is a group decision.

## 1. Overview

**The feature:**
1. In OpenRefine, the user opens a column's menu: **Edit column → Tidy Up…**
2. Tidy Up sends a sample of the column to **Duckling** (a parser running locally in Docker) to find out what's in it.
3. If it's dates, prices or temperatures, the user picks a format, checks the preview and clicks Apply.
4. The column is rewritten. Undo works as usual.
5. For any other kind of data, the dialog says "Tidy Up does not work for this column."

| Type | Example in | Example out |
|---|---|---|
| Dates | `3/14/2026`, `March 14, 2026` | `2026-03-14`, `14.03.2026`, … |
| Prices | `$12`, `12.50 EUR` | `$12.00`, `USD 12.00`, or converted to another currency |
| Temperatures | `72°F`, `22 C` | `22.2 °C`, or converted °F ↔ °C |

**Why:** OpenRefine can't read prices or temperatures, and it only reads dates if you write the pattern yourself.

**Not included:**
- a custom format box
- Kelvin (the temperature unit)
- phone numbers
- historical exchange rates
- AI

**How it fits into OpenRefine:**
- The browser calls `/command/core/<name>`.
- A **command** reads the request.
- Apply creates an **operation**, which runs as a long-running process with a progress bar and saves a `HistoryEntry` (that's what makes undo work).

All Java is in `main/src/com/google/refine/tidyup/`, and the tests are in `main/tests/server/src/com/google/refine/tidyup/`.

**Main files:**

| File | What it does | Owner |
|---|---|---|
| `menu-edit-column.js`, `tidy-up-dialog.html` | The dialog: detect, formats, toggle, preview, Apply | Tuleen; preview table Anvay |
| `TidyUpDetectCommand`, `TidyUpDetector` | Detect the column's type from 20 random cells | Surya |
| `TidyUpPreviewCommand` | Preview up to 10 rows, without changing anything | Anvay |
| `TidyUpCommand`, `TidyUpOperation` | Apply the change and save it in history | Anvay |
| `TidyUpOptions` | The user's options (`dayFirst`, `targetCurrency`, `targetUnit`), passed to every step | Tuleen |
| `TidyUpFormatting` | Shared rules: skip blanks, `null` means "couldn't change" | Kelvin |
| `TidyUpFormatter` | Date formatting | Anvay |
| `PriceFormatter`, `ParsedPrice` | Reading and formatting prices | Surya |
| `TemperatureFormatter` | Temperature formatting | Kelvin |
| `DucklingClient`, `HttpDucklingClient`, `FakeDucklingClient` | Talking to Duckling, and a fake for tests | Surya |
| `RatesClient`, `HttpRatesClient`, `FakeRatesClient`, `ExchangeRate` | Exchange rates from Frankfurter, and a fake for tests | Tuleen |
| `PriceConverter` | Converts a price with the rate, then formats it with Surya's `formatPrice` | Tuleen |
| Flagging and the count after Apply | Marking cells that couldn't be changed | Kelvin |

## 2. Diagram

```mermaid
flowchart LR
    subgraph Browser
        D["Tidy Up dialog<br/>menu-edit-column.js<br/>tidy-up-dialog.html"]
    end

    subgraph Commands
        DC[TidyUpDetectCommand]
        PC[TidyUpPreviewCommand]
        AC[TidyUpCommand]
    end

    O["TidyUpOptions<br/>dayFirst · targetCurrency · targetUnit"]

    subgraph Work
        DET[TidyUpDetector]
        OP["TidyUpOperation<br/>(progress bar, history)"]
        FMT["TidyUpFormatting<br/>(blanks, null = couldn't change)"]
        TF[TidyUpFormatter<br/>dates]
        PF[PriceFormatter<br/>prices]
        CONV[PriceConverter<br/>currency conversion]
        TEMP[TemperatureFormatter<br/>temperatures]
    end

    DUCK[("Duckling<br/>localhost:8000")]
    FR[("Frankfurter<br/>exchange rates")]

    D -->|tidy-up-detect| DC
    D -->|tidy-up-preview| PC
    D -->|"tidy-up (Apply)"| AC
    DC & PC & AC -.->|read| O
    DC --> DET
    AC --> OP
    PC --> FMT
    OP --> FMT
    FMT --> TF & PF & TEMP
    FMT -->|when converting| CONV
    CONV --> PF
    DET --> DUCK
    TF --> DUCK
    PF --> DUCK
    CONV -->|one rate per currency| FR
```

## 3. Main rules (group decisions)

- **If unsure, leave it alone.** A cell Tidy Up can't read confidently stays exactly as it was.
- **Detection:** 20 random non-blank cells. At least 80% must be the same type.
- **Scope:** only the rows in the user's current filter are changed.
- **Preview and Apply** use the same formatting code, so the preview always matches the result.
- **Progress and undo:** OpenRefine's progress bar and undo.
- **Flagging:** cells that couldn't be changed are flagged, with a count after Apply. Blank cells never are.

## 4. Key design decisions

Each decision gives the problem, the options with their tradeoffs, what was chosen and why, and who decided.

### Group decisions

**G1. Which external tool**
- **Problem:** something has to recognise dates, prices and temperatures in messy text.
- **Options:**
  - **An AI agent that runs actions inside OpenRefine.** Flexible, but it adds much more complexity than this task needs.
  - **Duckling.** A parser built for exactly this: it reads dates, money and temperatures from text.
- **Chosen:** Duckling, running locally in Docker. It's used for both detection and formatting.
- **Who:** the group, 11/23.

**G2. Dates inside other text, relative dates, dates without a year**
- **Problem:** Duckling reads `Paid on Mar 5, 2026`, `yesterday` and `Mar 5` as full dates, so Tidy Up was rewriting them.
- **Options** (checked against real Duckling on 11/24):
  - **A. Add `body`, and only reformat the whole cell.** Fixes dates inside text, but not `yesterday` or `Mar 5`.
  - **B. Check that the cell has a year.** No contract change, but dates inside text still get through.
  - **C. Both.** Fixes all three, but changes the shared contract.
  - **D. Leave them as known limits for now.** Nothing to build, but they get rewritten.
- **Chosen (option c):** keep Duckling's matched text (`body`), and only reformat when it covers the whole cell and the cell has a year. Known limits at the checkpoint, fixed for the final PR.
- **Who:** the group; Surya made the call.

**G3. How Tidy Up reports what it couldn't change (H1)**
- **Problem:** a cell can stay unchanged because it is already correct or because it is unsupported. Flagging both would mark valid data as a failure.
- **Options:**
  - **Return `null` for any unchanged value.** Simpler for the formatter, but callers cannot distinguish an already-formatted cell from an unsupported one.
  - **Return text for every success, even identical text; reserve `null` for unsupported nonblank cells.** Callers make an equality check, but flagging has an unambiguous meaning.
- **Chosen:** a formatter returns text when it succeeds and `null` when it couldn't read the cell. Blanks are skipped before any formatter runs.
- **Who:** Kelvin and the group, 12/4.

**G4. No custom format box**
- **Chosen:** cut. Only preset formats.
- **Who:** the group.

### Tuleen's decisions

**T1. What the dialog shows when it opens** (11/24)
- **Options:**
  - **Preselect the first format.** One fewer click, but it's easy to apply by accident.
  - **Nothing selected, with Apply off until the user picks.**
- **And how formats are shown:**
  - **Raw patterns** like `MM/dd/yyyy`.
  - **Example dates** like `03/14/2026`.
- **Chosen:** nothing selected, and raw patterns.
- **Who:** Tuleen.

**T2. Matching OpenRefine's preview** (11/25)
- **Problem:** the checkpoint feedback asked us to use OpenRefine's own preview.
- **Options:**
  1. **Same look, keep our headings.** Close, but not an exact match.
  2. **Match exactly (row | value | format).** Familiar to OpenRefine users, but needed row numbers from Anvay's preview command.
  3. **Option 2 in two steps.**
- **Chosen:** option 2. Anvay built it in #38 with row | before | after.
- **Who:** Tuleen. The agent had first picked a version on its own; Tuleen stopped it and asked for options.

**T3. How the toggle's value reaches the formatter** (12/7)
- **Options:**
  - **A `dayFirst` true/false flag.** Simplest, but each step has to turn it into a locale.
  - **The Duckling locale string (`en_US` / `en_GB`).** Leaks a Duckling detail into the commands and history.
  - **One options object.** More code, but currency conversion and temperatures can reuse it.
- **Chosen:** one options object, `TidyUpOptions`.
- **Who:** Tuleen.

**T4. Adding the options: a separate PR first** (12/7)
- **Options:**
  - **Add them on my own toggle branch.** No waiting, but it touches teammates' files.
  - **A small "contracts" PR first.** One more review, but everyone can build on it.
  - **Wait for someone else.** Stays within ownership, but blocks me.
- **Chosen:** a separate contracts PR (#35), which Anvay reviewed.
- **Who:** Tuleen.

**T5. How options are saved and sent** (12/8)
- **Saved in history:**
  - **One `"options"` block.** It can grow later.
  - **Separate fields.** Simpler JSON.
- **Sent from the dialog:**
  - **Separate values like `dayFirst=true`.** Matches how `format` is sent.
  - **One JSON value.** Needs error handling.
- **Old saved changes with no options:**
  - **Default them to month-first.** Nothing breaks.
  - **Change every caller.** Breaks teammates' open work.
- **Currency and unit:**
  - **Add them now.** Kelvin isn't blocked.
  - **Add `dayFirst` only.** A smaller PR.
- **Chosen:** one block; separate values; default to month-first; add them now.
- **Who:** Tuleen.

**T6. Who changes the date formatter** (12/8)
- **Problem:** the agent had changed the inside of Anvay's formatter. The brief says Anvay owns it and Tuleen only passes the value.
- **Options:**
  - **Keep the change.** Day-first works today, but edits Anvay's file.
  - **Pass the options only, and leave the inside to Anvay.**
  - **Don't touch his file at all.** Then H5 isn't really delivered.
- **Chosen:** pass the options only. Anvay made the change in #37.
- **Who:** Tuleen.

**T7. When the toggle is shown** (12/9)
- **Options:**
  - **Always, at the top.** A day-first column can be switched and re-detected, but a column of names also shows a date toggle.
  - **Only after the column is detected as dates.** Cleaner, but a day-first column with days over 12 (like `14/03/2026`) is never detected as dates in US mode, so its toggle never appears.
  - **Like the first, but hidden for prices and temperatures.** More logic.
- **Chosen:** only after the column is detected as dates.
- **Who:** Tuleen. **This changes the group's "always shown" decision, so the group should confirm it.**

**T8. What switching the toggle does** (12/9)
- **Options:**
  - **Keep the chosen format and update the preview.** No re-picking.
  - **Clear the format.** Simpler, but an extra click.
- **Chosen:** keep the format. If the new order isn't dates, the toggle stays so the user can switch back, and Apply turns off (the agent's proposal).
- **Who:** Tuleen. The "Apply turns off" part was the agent's.

**T9. Labels and where "Convert to" goes** (12/9)
- **Labels:**
  - **With examples** ("03/05 = Mar 5"). Clearer, but long.
  - **Plain.**
- **"Convert to" placement:**
  - **Under the formats, above the preview.** Next to what it changes.
  - **Beside the toggle.**
  - **By Apply.**
- **Chosen:** plain labels "Month first (US)" / "Day first", and "Convert to" under the formats.
- **Who:** Tuleen.

**T10. How to test the dialog** (12/9)
- **Options:**
  - **Cypress with stubbed replies.** Runs in CI without Duckling.
  - **By hand.** Fast, but not automated.
  - **Both.**
- **Chosen:** both. The stubbed replies are copies of real Duckling answers.
- **Who:** Tuleen.

**T11. Where conversion is built, and when its PR opens** (12/9)
- **Problem:** the "Convert to" slot is in #40, which wasn't merged yet.
- **Options:**
  - **Branch from the toggle branch.** Start now, but the PR shows #40's commits until #40 merges.
  - **Wait for #40, then branch from `project`.** A clean PR, but blocked.
- **Chosen:** branch from the toggle branch now. Later, Tuleen chose to wait for #40 to merge before opening the PR, so it shows only the conversion commits.
- **Who:** Tuleen.

**T12. When rates are fetched, and where they're saved** (12/9)
- **Problem:** the brief says the rate is stored in history, so undo and redo give the same result.
- **Options:**
  - **Fetch during Apply; write the rate only in the history text.** Simplest, but a re-run of a saved change fetches new rates.
  - **Fetch in the Apply command; save the rates in the operation.** Re-runs match, but the command would first have to read the whole column through Duckling, with no progress bar.
  - **Apply sends the rates the user saw in the preview.** What you see is what you get, but the server trusts numbers from the browser.
- **Chosen:** a mix of the first two, recommended by the agent when Tuleen asked. Rates are fetched during Apply (with the progress bar), only for the currencies found. They are saved in the operation stored in history and named in its description. A saved change that already has rates reuses them.
- **Who:** Tuleen, on the agent's recommendation.

**T13. How many calls to Frankfurter** (12/9)
- **Options:**
  - **One call per source currency.** Uses the published rate exactly, but a column with 5 currencies makes 5 calls.
  - **One call with the target as the base, then divide.** Always one call, but the numbers differ slightly (`0.92030` vs `0.92031`).
- **Chosen:** one call per source currency. Each is fetched once per Apply or preview.
- **Who:** Tuleen.

**T14. Which currencies the dropdown lists** (12/9)
- **Options:**
  - **All 200 from Frankfurter.** Includes crypto and metals.
  - **The 161 real currencies, loaded from Frankfurter.** Complete, but the dialog needs the API.
  - **A short fixed list.** Works when the API is down, but other targets can't be chosen.
- **Chosen:** a fixed list: the 9 from the group's table (USD, EUR, GBP, JPY, KRW, SAR, AED, DZD, IRR) plus CAD, AUD, CHF, CNY, INR and MXN.
- **Who:** Tuleen.

**T15. The rate line when a column mixes currencies** (12/9)
- **Options:**
  - **One line per currency.** Complete, but long.
  - **One line for the most common currency.** Shorter, but hides the others.
- **Chosen:** the most common currency among the preview rows. The history description names every rate used.
- **Who:** Tuleen. Dates are shown as `2026-12-10` (the agent's choice, to keep the code simple).

### Anvay's decisions

**A1. Where the Duckling client lives** (11/24)
- **Options:**
  - **A small shared holder (`DucklingClients`), empty until the real client is set.** Detect, preview and Apply share it, and tests swap in the fake.
  - **A field on the operation only.** Simpler, but detect would need its own.
- **Chosen:** the shared holder.
- **Who:** Anvay.

**A2. Duckling fails partway through Apply** (11/24)
- **Options:**
  - **Stop the whole run and change nothing.** The column is never half done.
  - **Skip that cell and carry on.** More cells change, but the result depends on when Duckling failed.
- **Chosen:** stop the whole run and change nothing.
- **Who:** Anvay.

**A3. Which rows the preview shows** (11/24)
- **Options:**
  - **The first 10 filtered rows, including ones that won't change.** Follows the contract's example.
  - **Only rows that would change.** Hides the cells Tidy Up leaves alone.
- **Chosen:** the first 10 filtered rows.
- **Who:** Anvay.

**A4. Cells already in the chosen format** (11/24)
- **Options:**
  - **Send them to Duckling, and make no change if the result is the same text.** Same as OpenRefine's Transform.
  - **Check the format locally first.** Saves calls, but needs extra parsing code.
- **Chosen:** send them to Duckling. (See A10 for what this means with the toggle.)
- **Who:** Anvay.

**A5. An unexpected error during Apply** (11/24, #27)
- **Problem:** an error other than "can't reach Duckling" left the progress bar stuck.
- **Options:**
  - **Catch any error in the process and report it.** The process always ends.
  - **Only handle bad values per cell (G3).** Any other error still gets stuck.
- **And the message:**
  - **Add "Tidy Up failed:" in front, keeping the original error.**
  - **Show the error unchanged.** Can be empty or hard to read.
- **Chosen:** both layers, with the "Tidy Up failed:" prefix.
- **Who:** Anvay.

**A6. How to tell the cell has a year** (12/7, for G2)
- **Options:**
  - **A 4-digit number, or at least 3 numbers.** Simple, but `March 14, 26` is left unchanged.
  - **Look for Duckling's year in the text.** Wrong: the day in `Dec 26` looks like the year.
  - **Match the numbers left after the day and month.** Handles everything, but more code.
- **Chosen:** a 4-digit number, or at least 3 numbers.
- **Who:** Anvay.

**A7. Duckling's reply has no `body`** (12/7, for G2)
- **Options:**
  - **Leave the cell unchanged.** Follows "if unsure, leave it alone", but waited on Surya's fake.
  - **Skip the whole-cell check.** Nothing waits, but dates inside text can slip through.
- **Chosen:** leave the cell unchanged.
- **Who:** Anvay.

**A8. How `body` was added to `DucklingEntity`** (12/7, #34)
- **Options:**
  - **Keep the 3-argument constructor and add a 4-argument one.** Teammates' code keeps compiling.
  - **Change the constructor everywhere.** Touches Surya's files.
- **Chosen:** add a 4-argument constructor.
- **Who:** Anvay.

**A9. Details of the matching preview** (12/9, #38, on top of T2)
- **Options for unchanged cells:**
  - **Show them like any other row.** Same as OpenRefine's preview.
  - **Dim them, or style them as errors.** Clearer, but OpenRefine has nothing like it.
- **Headings:**
  - **Before / After.** Tidy Up's existing words.
  - **value / result.** OpenRefine's words.
- **Chosen:** unchanged cells shown plainly, and Before / After. Rows are numbered from 1, as in the data table, and the preview asks Duckling once per distinct value, like Apply.
- **Who:** Anvay.

**A10. The toggle and cells already in the chosen preset** (12/9)
- **Problem:** Surya's review of #37 found that in US mode, `05.03.2026` with `dd.MM.yyyy` becomes `03.05.2026`.
- **Options:**
  - **The toggle always decides.** Day-first to US conversion works, but a wrong toggle swaps days 12 or under.
  - **Skip text that already matches the preset.** Never changes it, but blocks `05/03/2026` → `03/05/2026` in day-first mode.
  - **Leave cells unchanged when the toggle disagrees.** Never wrong, but blocks the same conversion.
- **Chosen:** the toggle always decides. The preview shows any swap before Apply.
- **Who:** Anvay, agreed by the group.

### Surya's decisions

**S1. How the Duckling client sends text** (11/25, #28)
- **Problem:** the brief only said `POST /parse`.
- **Options:** form fields (`text`, `locale`), or a JSON body.
- **Checked with the real server:** form fields got a 200; a JSON body got a 422 (`Need a 'text' parameter to parse`).
- **Chosen:** form fields, with no `dims` filter, so Duckling returns every type it finds (needed later for prices).
- **Who:** Surya, from the real server's replies.

**S2. What `parse` does when Duckling is down** (11/24, #25)
- **Problem:** the written contract didn't say.
- **Chosen:** it throws `IOException`, and the commands and operation turn that into "Couldn't reach API". Anvay's operation catches it.
- **Who:** Surya.

**S3. Where the fake's dates get Duckling's `body` (H2)** (12/9, #36)
- **Problem:** once dates are only rewritten when `body` covers the whole cell, every existing test date needed a `body`. The shared date data lives in Kelvin's `TidyUpTestSupport`.
- **Options:**
  1. **Only change the fake:** `setDateResult` sets `body` to the trimmed text, which is what real Duckling returns for a date on its own. One line, no one else's file.
  2. **Option 1, plus helpers in the fake** for each known-limit input. Shared data, but more code that may go unused.
  3. **Option 1, plus the replies in Kelvin's `createDateClient`.** One place, but edits his file.
- **Chosen:** option 1. The real replies for `Paid on Mar 5, 2026`, `yesterday`, `next Friday` and `Mar 5` went to Anvay in a message instead.
- **Who:** Surya.

**S4. Keeping Duckling's currency** (12/9, #39)
- **Problem:** `DucklingEntity` dropped Duckling's `unit`, so prices had no currency.
- **Options:** **(a)** a `unit` field, the same way #34 added `body`; **(b)** a general map of extra fields, more flexible but every caller looks things up by name.
- **Chosen:** (a). The 3- and 4-argument constructors leave `unit` null, so no one's code changed.
- **Who:** Surya.

**S5. What a parsed price looks like (H3)** (12/9, #39)
- **Options:** **(a)** `ParsedPrice(BigDecimal amount, String currency)` with an ISO code; **(b)** the same with a `double`, simpler, but `12.345` can round the wrong way.
- **Chosen:** (a), so half-up rounding is exact. The group's currency table is applied when reading (`$` → USD, `50 cents` → 0.50 USD).
- **Who:** Surya.

**S6. What the price presets are called** (12/9, #42)
- **Problem:** the dialog shows each preset's text as its label and sends the same text as the format.
- **Options:** example values (`$1,234.00`); the brief's names ("Symbol, 2 decimals"); or both ("Symbol, 2 decimals ($12.00)").
- **Chosen:** example values, the same way the date presets are their own patterns.
- **Who:** Surya.

**S7. Dropping the "Expanded amounts" preset** (12/9, #42)
- **Problem:** the brief's example (`$1.5M` → `$1,500,000.00`) gives the same output as the thousands-separator preset, because Duckling already expands `$1.5M` to 1500000 for every preset.
- **Options:** drop it; keep it as a duplicate; ask the group first.
- **Chosen:** drop it, leaving 5 presets.
- **Who:** Surya.

**S8. Which currencies get a symbol** (12/9, #42)
- **Options:** Java's built-in US symbols (`₹`, `₩`, `A$`, `CA$`…); or only `$ € £ ¥`, with codes for everything else.
- **First chosen:** Java's symbols.
- **Then:** the agent checked whether real Duckling reads each output back. It reads `A$12.00` as `$` = **USD**, so a second run would silently turn Australian dollars into US dollars. `CA$`, `CN¥` and `MX$` only partly match, and `₹` and `₩` aren't read at all.
- **Chosen in the end:** only `$ € £ ¥`; other currencies show their code (`AUD 12.00`, `SAR 12.00`).
- **Who:** Surya, after the agent's check.

**S9. Which cells count as prices when detecting** (12/9, #42)
- **Problem:** Duckling calls `-$5`, `($5.00)`, `10 bucks` and `under $20` money, but Tidy Up leaves them all unchanged.
- **Chosen:** a cell counts only if `PriceFormatter.parsePrice` accepts it, the same rule Apply uses. Detection reuses the reply it already gets in the user's date locale: real Duckling read all 29 test prices the same in `en_GB` as in `en_US`, so there's still one call per cell.
- **Who:** the agent's design, built as part of the detection step Surya asked for.

**S10. One place that picks the formatter** (12/9, #42)
- **Problem:** the preview and the operation both called the date formatter directly.
- **Chosen:** `TidyUpOperation.formatterFor(type, …)` picks the date or price formatter, and both use it, so the preview always matches Apply. Temperatures and conversion plug in there.
- **Who:** the agent's design. It edits Anvay's files, so Surya sent Anvay and Kelvin a note.

**S11. The dialog line that only allowed dates** (12/9, #42)
- **Problem:** the dialog (Tuleen's file) said "does not work for this column" for any type except `"date"`.
- **Options:** make the change on Surya's branch and tell Tuleen; or ask her first.
- **Chosen:** change it on Surya's branch. It now shows presets for any type detect sends presets for, which also covers temperatures.
- **Who:** Surya.

**S12. Detection uses the formatter's date rule** (12/9, #42)
- **Problem:** found while reviewing #37: detection still counted any day-grain date, so a column of `Paid on Mar 5, 2026` was detected as dates and then nothing changed.
- **Chosen:** a cell counts as a date only if `TidyUpFormatter.formatDate` would rewrite it.
- **Who:** Surya (follow-up from his review).

**Still open for the group:**
- **"bucks":** Duckling's unit is `unknown`, which ranges also use. Left unchanged for now.
- **Which locale prices use:** `en_US` and `en_GB` split `12,50 €` into `12` and `50 €`. `de_DE`, `fr_FR` and `es_ES` read it as 12.5, but also read `12,500 USD` as 12.5. Prices are read in `en_US` for now.

### Kelvin's decisions

**K1. How Tidy Up enters undo history** (11/24)

- **Problem:** Anvay's process prepared `CellChange`s but still had a TODO where the history entry should be added.
- **Chosen:** wrap the cell edits in OpenRefine's existing `MassCellChange`, put it in one `HistoryEntry`, and apply it through `history.addEntry` after preparation succeeds. This follows OpenRefine's Transform pattern and makes one Apply one undoable operation. Undo and redo use saved cells rather than rerunning Duckling.
- **Who:** Kelvin implemented the group's requirement to use OpenRefine's undo pattern, building on Anvay's existing process. K21 extends it to include flags.

**K2. Runs that change nothing** (11/24)

- **Problem:** an already-formatted column should not fill history with entries that do nothing.
- **Chosen:** no history entry when no state changes. At the checkpoint this meant no cell edits; once flagging was added, it meant neither cell edits nor new flags. The process still reports completion. Unsupported cells originally produced no entry, but now produce a flag-only entry when their flags change (K23).
- **Who:** Kelvin, applying the group's already-formatted rule while retaining OpenRefine's history machinery. Skipping empty history entries is Tidy Up's choice, not a claim about every OpenRefine operation.

**K3. Brief and detailed history descriptions** (11/24)

- **Problem:** the operation used a temporary plain string, and the completed entry needed to explain what actually changed.
- **Chosen:** use generated `OperationDescription` keys in the English properties file. Keep Anvay's brief wording, "Tidy Up column … to format …"; the completed description adds the number of changed cells, column and format. This follows OpenRefine's existing description mechanism instead of adding string-building code to the operation. K24 adds the unsuccessful count later.
- **Who:** Kelvin approved retaining Anvay's brief wording and adding the changed-cell count to the completed entry.

**K4. Tests must check the description independently** (11/24)

- **Options:**
  - **Write the expected description literally in the test.** Duplicates a small amount of text, but catches incorrect production wording.
  - **Build the expected JSON using the operation's own description method.** Less duplication, but an incorrect description could appear on both sides and still pass.
- **Chosen:** literal expected wording, including in serialization checks.
- **Who:** Kelvin, because a passing test with an incorrect description would hide the problem.

**K5. The history icon** (11/24)

- **Chosen:** map `core/tidy-up` to the existing `transform.svg` in `operation-icons.js`, in a small Kelvin-marked block. It matches OpenRefine's text-transform history icon, avoids a new asset and reduces shared-file conflicts. This is the operation's history icon, not a new icon throughout the Tidy Up dialog.
- **Verification choice:** Kelvin chose a JavaScript registration check for this step and deferred a browser appearance check for discussion with the group. The later temperature and notification work also received real-browser checks.
- **Who:** Kelvin chose the existing icon, placement and initial verification approach.

**K6. How undo/redo is tested** (11/24)

- **Problem:** checking prepared cell edits alone does not prove that Apply creates usable history.
- **Chosen:** run the operation, check one completed history entry, undo to the original and redo to the formatted result. Also test filtered rows, preserved original cells, failure after work has started, and cancellation even when the client returns normally. Make the fake client fail during undo/redo and check its request count does not increase. The longer tests check the full OpenRefine history path.
- **Who:** Kelvin approved the integration-focused checks and keeping them with the existing operation tests.

**K7. Reusing OpenRefine's test bases and shared fixtures**

- **Chosen:** reuse `RefineTest` for operations and `CommandTestBase` for commands, following the A3 pattern. Put shared all-row/filtered-row engine JSON and a factory for a fresh fake date client in `TidyUpTestSupport`. Each test gets separate fake state, and command/operation tests reuse the same input setup instead of copying it.
- **Reply shape:** date fixtures contain complete Duckling timestamps, such as `2026-03-14T00:00:00.000-07:00`, not just `2026-03-14`. This was an explicit handoff requirement because the formatter reads the real timestamp shape.
- **Who:** Kelvin approved reusing OpenRefine's test bases, the A3 approach and the common helper. Surya owns the fake client itself.

**K8. The messy sample file**

- **Options discussed:** a simple date/name file, or extra status/department/keep columns for demonstrating filtering.
- **Chosen:** `GroupProject/sample_dates.csv`, with the 20 rows agreed by the group and only `date` and `name`. It includes mixed date formats, repeated dates, blanks and unsupported text. The name column is an untouched comparison column; it does not imply that Tidy Up cleans names or other text. The sample is for importing into the running app, separate from automated fake-client fixtures.
- **Who:** Kelvin kept the filename and size agreed in the group meeting and rejected unrelated columns as unnecessary for the date-only sample.

**K9. Already-formatted values are successful, not unsupported (H1)** (12/4)

- **Problem:** the earlier wording "flag every unchanged cell" included cells already in the requested format.
- **Chosen:** G3's contract: successful text can equal the original; `null` means unsupported or uncertain. Apply compares successful output with the input before creating a cell edit. Already-formatted cells receive no new flag and do not increase the unsuccessful count.
- **Who:** Kelvin chose this interpretation after discussing it with his peers, and the group confirmed it.

**K10. One common input policy for every formatter (H1)** (12/4)

- **Options:**
  - **Repeat blank/input handling inside each type's formatter.** Each formatter is self-contained, but their flagging rules can drift apart.
  - **A shared wrapper and formatter callback.** One more helper, but every type uses the same definition of blank and unsupported input.
- **Chosen:** `TidyUpFormatting.isBlank` and `formatNonBlank`, with a nonblank `String` callback returning text or `null`. Null, empty and whitespace-only inputs are skipped first; non-text values return `null` without coercion or a Duckling call. The helper does not choose the type's locale, currency or unit; those settings stay in the formatter callback.
- **Who:** Kelvin chose common handling to unify all types; the agent supplied the helper implementation, which Kelvin reviewed.

**K11. Unsupported input versus service failure (H1)** (12/4)

- **Problem:** Duckling being unavailable must not look like a column full of unsupported cells.
- **Chosen:** formatters return `null` for a per-cell interpretation problem, but throw `IOException` for a required service failure. Formatters do not edit cells or flags. A failed or canceled run discards preparation instead of partially applying or flagging the remaining rows.
- **Who:** Kelvin and the group confirmed this contract, retaining Anvay's existing abort-on-failure behavior.

**K12. Temperature scope and precision** (12/9)

- **Chosen:** Celsius and Fahrenheit only, with exactly one decimal place, including `22.0`. No Kelvin unit or free-form format box. The four agreed styles have equivalents in both units. A unit-qualified `-40` is processed normally; a bare `-40` is unsupported because no unit is written.
- **Who:** the group chose the scope, precision and styles in its meeting; Kelvin explicitly confirmed that implementation must keep those choices.

**K13. No conversion unless the user chooses it** (12/9)

- **Chosen:** the default is "Don't convert", preserving each cell's source unit even in a mixed C/F column. `targetUnit` is `C`, `F`, or absent; an unsupported target is rejected before preview or Apply processes cells. A cell already in the target unit is only reformatted.
- **Who:** Kelvin approved the default and the same optional-conversion approach used elsewhere in Tidy Up.

**K14. Four styles with a separate unit control** (12/9)

- **Chosen:** the backend returns four preset IDs illustrated in Celsius: `22.2 °C`, `22.2°C`, `22.2 C`, `22.2 degrees Celsius`. They select layout, not a forced Celsius unit. The separate Convert to dropdown determines whether to keep the source unit or convert. This keeps one preset list in the backend and follows H6 and the existing dialog contract.
- **Who:** the group chose the examples; Kelvin confirmed the four-style interpretation and required use of Tuleen's H6 hook.

**K15. Temperature arithmetic and rounding** (12/9)

- **Chosen:** hold the parsed value in `ParsedTemperature` as a `BigDecimal` with a `C`/`F` unit. Convert using decimal arithmetic and round half-up once, at the final one-decimal result. Do not round the source first. This follows the agreed price-rounding rule and avoids introducing a different numeric approach for temperatures.
- **Who:** Kelvin explicitly confirmed half-up rounding from the group's earlier discussion. The agent used the existing price formatter's decimal approach, reviewed by Kelvin.

**K16. Rounding at absolute zero** (12/9)

- **Problem:** a valid source such as `-273.15°C` rounds to `-273.2°C` at one decimal, which is below absolute zero.
- **Chosen:** check the source and final rounded output; leave the original unchanged if either is below absolute zero. Shared flagging then handles the unsupported result.
- **Tradeoff:** a valid boundary input may stay unchanged. Formatting it would require changing the agreed precision/rounding rule or adjusting the output to the boundary. The retained discussion confirms the unchanged/unsupported choice, but not the exact wording of every alternative.
- **Who:** Kelvin chose unchanged/unsupported after the agent raised the boundary case.

**K17. Which temperature inputs are accepted** (12/9)

- **Chosen:** require exactly one temperature entity covering the whole trimmed cell, with a numeric value and an explicit supported unit. Leave unitless `72 degrees`, ranges, temperatures inside other text, non-numbers and below-absolute-zero values unchanged. This follows the same whole-cell confidence rule as dates and prices.
- **Who:** the group set the unchanged cases; Kelvin approved applying the shared whole-cell approach. The agent checked real Duckling replies before implementing it.

**K18. Temperature detection and the `22 C` ambiguity** (12/9)

- **Problem:** real Duckling reads `22 C` as both Celsius and cents, so price-first detection would select the wrong type for an agreed temperature input.
- **Options:**
  - **Prefer a supported whole-cell temperature when both reach the threshold.** Accepts `22 C` as agreed, but changes precedence in shared detection.
  - **Keep price ahead of temperature.** Avoids that precedence change, but may detect the temperature column as prices.
- **Chosen:** dates retain priority, then temperatures, then prices. Reuse the existing sample, threshold and one Duckling reply per sampled cell. Real temperature replies were checked in both `en_US` and `en_GB` so the shared detection call remains usable.
- **Who:** Kelvin chose temperature priority and informed Surya before shared detection work continued.

**K19. The date toggle must not change temperatures** (12/9)

- **Chosen:** temperature formatting uses `en_US` independently of `dayFirst`; toggling date order must not change conversion results. The date toggle is hidden for temperature columns. Detection keeps the existing shared request described in K18.
- **Who:** a group requirement, confirmed by Kelvin. The agent supplied the locale implementation and tests.

**K20. Temperature controls and preview behavior (H6)** (12/9)

- **Chosen:** put the temperature dropdown in Tuleen's existing `convertToContainer`, below formats and above preview, and show it only for temperatures. Changing units keeps the selected style, refreshes preview and disables Apply until the current preview succeeds. Reuse Tuleen's late-reply protection rather than inventing another preview flow.
- **Who:** Tuleen supplied the location through H6; Kelvin approved its use and the temperature choices. The preview safeguards reuse Tuleen's implementation, including her fix following Kelvin's review.

**K21. One undo entry for values and flags** (12/9)

- **Options:**
  - **Group existing `MassCellChange` and `RowFlagChange` objects in `MassChange`.** Follows OpenRefine's current change/persistence machinery and restores both together; adds a wrapper.
  - **Write a custom Tidy Up change class.** Keeps everything in one class, but requires custom apply, revert and persistence logic.
- **Chosen:** the existing change classes in one history entry. Preserve existing flags, and undo/redo through saved changes without calling Duckling.
- **Who:** Kelvin chose the existing classes to avoid overcomplicating the implementation.

**K22. Keep preparation separate from application** (12/9)

- **Options:**
  - **Return one result with cell changes, flag changes and the count.** Makes preparation independently testable; adds a small result type.
  - **Store those as mutable process fields.** Fewer signature changes, but intermediate state and cleanup are harder to follow.
- **Chosen:** `PreparedChanges`, returned by `prepareChanges` without editing the project. Only a successful run applies history.
- **Who:** Kelvin chose a separate result because it makes testing easier.

**K23. What the unsuccessful count measures, and when flags need history** (12/4 contract; implemented 12/9)

- **Problem:** formatting is cached by distinct value, and some unsupported rows may already be flagged. Neither the number of requests nor the number of new flags equals the number of unsuccessful cells.
- **Chosen:** count every unsupported nonblank cell in the filtered rows, including duplicates and cells in already-flagged rows. Add a flag change only when the row was not already flagged. Preserve existing flags on successful, already-formatted and blank cells. A flag-only run gets history; a run changing neither cells nor flags gets none.
- **Who:** Kelvin and the group confirmed the counting/flagging contract. Kelvin approved its shared implementation across all three types.

**K24. How the unsuccessful count appears in history** (12/9)

- **Options:**
  - **Add it only when greater than zero.** Keeps successful-run wording familiar and explains flag-only runs; needs another localized description key.
  - **Always include both counts.** Consistent shape, but longer entries repeatedly show zero unsuccessful cells.
- **Chosen:** add the unsuccessful count only when positive, using `OperationDescription.properties` as with the original history description.
- **Who:** Kelvin chose this to follow OpenRefine's existing description convention.

**K25. Retrieving a completed background run's count** (12/9)

- **Problem:** completed processes leave OpenRefine's queue. A successful run may have a count without any new history entry, so neither a progress snapshot nor history alone reliably supplies it.
- **Options:**
  - **A temporary Tidy Up result per run, read through a command.** Reuses the existing completion callback and command pattern, including no-history runs; adds temporary storage and an endpoint.
  - **Extend the shared process system to retain completed results.** Reusable for other operations, but changes infrastructure used throughout OpenRefine.
- **Chosen:** `TidyUpResults` and the read-only `tidy-up-result` command. Apply adds a `resultId` to its existing pending response. Publish the result before leaving the queue, then fetch it in `onFinallyDone` after the project refresh. The shared process manager stays unchanged.
- **Who:** Kelvin chose the Tidy Up-specific result on the agent's recommendation.

**K26. Keeping completion results small and separate** (12/9)

- **Chosen:** identify results by project and run, rather than exposing one project's result through another. Keep the count and optional history ID/description, not project or cell objects. Use the existing Guava dependency and URL-fetch cache policy: at most 2048 summaries, expiring ten minutes after publication. Reading does not extend expiry.
- **Who:** the agent's implementation details for Kelvin's temporary per-run-result choice, explained before editing and reviewed by Kelvin.

**K27. Where the completion message appears** (12/9)

- **Options:**
  - **OpenRefine's existing notification area, with Undo when applicable.** Follows its notification/undo appearance and needs no dismissal; the message disappears after the existing timeout.
  - **A summary dialog.** Stays visible until acknowledged, but adds another dialog after applying.
- **Chosen:** reuse the existing notification renderer in `process-panel.js` instead of creating another dialog or notification layout.
- **Who:** Kelvin chose the existing notification area.

**K28. Which completed runs show a count message** (12/9)

- **Options:**
  - **Only positive unsuccessful counts.** Matches K24 and avoids repetitive messages, but adds no count message for fully successful runs.
  - **Every successful run, including zero.** Always confirms the count, but repeatedly says zero cells could not be changed.
- **Chosen:** positive counts only. English singular/plural wording uses the i18n parser already loaded by OpenRefine.
- **Who:** Kelvin chose positive counts; the agent supplied the pluralized implementation.

**K29. Notifications when there is no new history** (12/9)

- **Problem:** two unsupported cells can already be flagged, leaving a positive count but no new undoable change. Reusing an earlier Undo target would undo an unrelated operation.
- **Chosen:** still show that run's count, but show Undo only if that run created history. Clear any stale Undo target for a no-history notification. Preserve ordinary Undo notifications, including restoring the link when a later operation has history.
- **Who:** Kelvin approved optional Undo as part of K27; the agent implemented and tested stale-target clearing.

**K30. Completion-result failure and cancellation handling** (12/9)

- **Chosen:** failed or canceled operations publish no successful result. Unknown, expired or otherwise unavailable results, zero counts, and failed result requests do not show a success-count message. Keep the existing operation error/cancellation handling rather than treating an absent result as a count of zero or as successful work.
- **Who:** confirmed with Kelvin's completion-message choices; the agent implemented the unavailable-result and request-failure handling, reviewed by Kelvin.

**K31. Verifying the final temperature and flagging work** (12/9)

- **Chosen:** automated Java tests use fake clients containing real Duckling replies, and Cypress uses captured backend replies so routine tests do not need Docker or Frankfurter. Add real Duckling browser checks for conversion, counts, working Undo and repeat runs without new history. Check shared rules across dates, prices and temperatures, and deliberately break important checks to prove their tests can fail.
- **Evidence:** removing the rounded absolute-zero guard, counting distinct values instead of cells, removing project isolation and allowing zero-count notifications each failed their matching tests. The ordinary date-dialog and add-rows notification tests remained regression controls.
- **Who:** Kelvin approved the staged backend/browser checks and reviewed the results; fail-before-fix and deliberate fault checks are requirements of the group's project brief.

## 5. Day-first toggle in detail *(Tuleen)*

**How it works:**
1. The dialog sends `dayFirst=true` or `false` with every request.
2. The server reads it into `TidyUpOptions`.
3. Duckling is asked in `en_US` (month first) or `en_GB` (day first).
4. The choice is saved with the change in history, so undo and redo match.

**Checked with real Duckling:**

| Cell | Month first | Day first |
|---|---|---|
| `03/05/2026` | `2026-03-05` | `2026-05-03` |
| `03/05/26` | `2026-03-05` | `2026-05-03` |
| `2026-03-14` | unchanged | unchanged |
| `14/03/2026` | column not detected as dates | `2026-03-14` |

**Tests:**
- Java tests check that the options are read, sent to Duckling in the right locale, saved, and restored.
- Cypress tests check the dialog: hidden when not dates or for prices, month first by default, switching updates the preview, and Apply sends the choice.
- The 6 Cypress tests failed without the toggle.

## 6. Dates *(Anvay)*

**How it works:**
1. `TidyUpFormatter` uses Duckling's reply only if it has exactly one date, precise to the day: no time part, and not just a month.
2. The whole-cell and year checks follow (G2, A6). If either fails, the cell is left unchanged.
3. The date is written in the chosen preset. Duckling's time zone is ignored, so the calendar date never shifts.

**Presets:** `yyyy-MM-dd` · `MM/dd/yyyy` · `dd/MM/yyyy` · `MMMM d, yyyy` · `dd-MM-yyyy` · `dd.MM.yyyy`. Each preset's formatter is built once and reused.

**Checked with real Duckling:**

| Cell | What Duckling reads (month first) | Result (`yyyy-MM-dd`) |
|---|---|---|
| `3/14/2026` | a date, the whole cell | `2026-03-14` |
| `Paid on Mar 5, 2026` | a date, but only `on Mar 5, 2026` | unchanged |
| `yesterday` | a date, but no year written | unchanged |
| `Mar 5` | a date, with a year Duckling fills in (2027) | unchanged |
| `March 14, 26` | a date, but only two numbers | unchanged (known limit, A6) |
| `31/02/2026` | a number and the month `02/2026` | unchanged |
| `3/14/2026 10:30am` | a date and time | unchanged |
| `March 2024` | a month | unchanged |

**Tests:**
- Real Duckling replies (`rasa/duckling:0.2.0.2-r4`, 12/7 and 12/9) are copied into the tests.
- The formatter tests cover each preset and every row above.
- The operation test runs a mixed column and checks that only real dates change.
- The new tests were shown failing first, and each check was broken on purpose to show its test fails.

## 7. Prices *(Surya)*

**How it works:**
1. **Detect:** if at least 80% of the sample is prices Tidy Up can change, detect replies `{"type": "price", "presets": [...]}`.
2. **Read:** `PriceFormatter.parsePrice` turns Duckling's reply for a cell into a `ParsedPrice` (amount + ISO currency), or `null` to leave the cell unchanged. A cell must be exactly one price, with Duckling's `body` covering the whole trimmed cell.
3. **Currency:** the group's table: `$` → USD, `£` → GBP, `cent` → USD ÷ 100, riyal → SAR, dinar → DZD, rial → IRR. Codes Duckling already gives (EUR, JPY, AED…) are checked against Java's ISO list. Anything else is left unchanged.
4. **Format:** `PriceFormatter.formatPrice(amount, currency, preset)` (H4) rounds half-up to 2 decimals (0 for JPY and KRW) and writes the preset. Each cell keeps its own currency unless the user converts.
5. **Preview and Apply** call `tidyUpPrice` through `TidyUpOperation.formatterFor`.

**Presets** (named by how they write 1234 US dollars):

| Preset | `12.5 EUR` | `12 SAR` | `1000 JPY` |
|---|---|---|---|
| `$1234.00` | `€12.50` | `SAR 12.00` | `¥1000` |
| `1234.00 USD` | `12.50 EUR` | `12.00 SAR` | `1000 JPY` |
| `USD 1234.00` | `EUR 12.50` | `SAR 12.00` | `JPY 1000` |
| `$1,234.00` | `€12.50` | `SAR 12.00` | `¥1,000` |
| `1.234,00 €` | `12,50 €` | `12,00 SAR` | `1.000 ¥` |

**Checked with real Duckling** (en_US):

| Cell | Duckling | Result (`$1,234.00`) |
|---|---|---|
| `$12`, `twelve dollars` | 12, `$` | `$12.00` |
| `12.50 EUR` | 12.5, `EUR` | `€12.50` |
| `50 cents` | 50, `cent` | `$0.50` |
| `12 riyal` | 12, `riyal` | `SAR 12.00` |
| `$1.5M` | 1500000, `$` | `$1,500,000.00` |
| `-$5`, `($5.00)` | matches only `$5` / `$5.00` (the sign is dropped) | unchanged |
| `$12-15`, `$1.5B` | matches only `$12` / `$1.5` | unchanged |
| `under $20` | no amount, only an upper limit | unchanged |
| `10 bucks` | unit `unknown` | unchanged (still open) |
| `12`, `free`, `N/A` | no money | unchanged |
| `12,50 €` | `12` and `50 €` separately | unchanged (locale still open) |

**Can a second run read the output back?** `$`, `€`, `£`, `¥`, `SAR`, `AED`, `AUD`, `CAD`, `INR`, `KRW`, `CNY` and `CHF` are all read back as the same currency, so a second run leaves them alone. The European preset and the `DZD`, `IRR` and `MXN` codes can't be read back in `en_US`, so a second run leaves them unchanged instead.

**Checked in the running app** (fresh build, real Duckling): a 14-cell price column was detected as `price`. Apply with `$1,234.00` changed 10 cells in one history entry and left `-$5` and `free` alone. A second run added no history entry, undo restored every cell, all 5 presets previewed correctly, and with Duckling stopped, detect and preview showed "Couldn't reach API".

**Tests:**
- 63 in `PriceFormatterTests` (reading, presets, rounding, symbols, per cell), plus price tests for detection, the detect command, Apply with undo, and the preview.
- Every new check was shown failing, either before its change or by breaking the code on purpose: half-even rounding, JPY with decimals, `A$` as a symbol, counting all money as prices, and always picking the date formatter.

## 8. Currency conversion *(Tuleen)*

**How it works:**
1. For a price column, the dialog shows **Convert to**: "Don't convert" (the default) or one of 15 currencies. The choice is sent as `targetCurrency`.
2. `PriceConverter` reads each cell with Surya's `parsePrice`, multiplies by the rate and writes the result with his `formatPrice` (H4). A price already in the target currency is only reformatted.
3. Rates come from the free **Frankfurter** API (`api.frankfurter.dev/v2/rates?base=EUR&quotes=USD`, no key needed). Each currency is asked for once per Apply or preview.
4. The preview shows the rate of the most common currency, e.g. "Rate: 1 EUR = 1.0866 USD (2026-12-10)".
5. Apply saves the rates in the history entry and names them in its description. Undo and redo use the saved cells, and a re-run of the saved change uses the saved rates.
6. If Frankfurter is down: "Couldn't reach rates API", and nothing changes.
7. A currency Frankfurter doesn't know is left unchanged.

**Checked with real Duckling and Frankfurter** (converting to USD):

| Cell | Converted |
|---|---|
| `12 riyal` | `$3.20` (12 × 0.26667) |
| `12.50 EUR` | `$13.58` (12.50 × 1.0866) |
| `€3` | `$3.26` |
| `$12` | `$12.00` (only reformatted) |
| `free` | unchanged |

**Tests:**
- Java: 8 tests for the rates client against a mock server, using real Frankfurter replies; 9 for the converter; 6 for Apply; 3 for the preview.
- Cypress: 4 tests for the dropdown, with stubs copied from real replies.
- Breaking the code on purpose (no rate applied, saved rates ignored, rates not saved, the wrong error, no rate line, the currency not sent) failed the matching tests each time.

**Small changes in teammates' files:**
- `PriceFormatter.PRICE_LOCALE` is now package-private (Surya's file), so conversion reads prices the same way.
- The operation and preview (Anvay's files) call the converter. The additions are marked `Tidy Up – Tuleen`.

## 9. Temperatures and flagging *(Kelvin)*

**How temperatures work:**

1. **Detect:** `TidyUpDetector` counts whole-cell temperatures accepted by `TemperatureFormatter.parseTemperature`. The existing sample size and 80% threshold stay the same. Dates keep priority; temperatures come before prices because real Duckling reads `22 C` as both Celsius and cents.
2. **Read:** the cell must contain exactly one temperature, with Duckling's `body` covering the whole trimmed cell and an explicit Celsius or Fahrenheit unit. `ParsedTemperature` holds the amount as a `BigDecimal` and the unit as `C` or `F`.
3. **Choose:** the dialog shows **Convert to** under the formats, above the preview, using Tuleen's H6 container. The choices are "Don't convert" (the default), Celsius and Fahrenheit. The choice is sent as `targetUnit`; no conversion means each cell keeps its own unit.
4. **Convert and format:** Celsius to Fahrenheit uses `C × 9 / 5 + 32`; Fahrenheit to Celsius uses `(F − 32) × 5 / 9`. Decimal arithmetic keeps intermediate values exact, and the final result is rounded half-up to exactly one decimal place, following the price-rounding rule. The US/day-first toggle does not affect temperatures.
5. **Check safety:** values below absolute zero are left unchanged. The rounded output is checked too: if one-decimal rounding would put it below absolute zero, the original stays unchanged rather than clamping it or changing the rounding rule. This was Kelvin's choice after checking the boundary cases.
6. **Preview and Apply:** both use the temperature formatter through `TidyUpOperation.formatterFor`. Changing the target unit keeps the selected format and refreshes the preview. Apply stays off until that preview succeeds, and late replies from earlier choices are ignored.

**Presets** (four display styles; the source or chosen target decides the unit):

| Style | Celsius | Fahrenheit |
|---|---|---|
| Space before the degree symbol | `22.2 °C` | `22.2 °F` |
| No space before the degree symbol | `22.2°C` | `22.2°F` |
| Unit letter without the degree symbol | `22.2 C` | `22.2 F` |
| Written unit | `22.2 degrees Celsius` | `22.2 degrees Fahrenheit` |

The backend sends the four Celsius examples as the preset IDs. They select a style, not a forced Celsius conversion. The units, styles and one-decimal rule were agreed by the group; Kelvin confirmed half-up rounding and the separate target-unit control.

**Checked with real Duckling** (`en_US`, replies captured on 12/9; spaced-degree output):

| Cell | Duckling | Selection and result |
|---|---|---|
| `72°F` | 72, Fahrenheit | Don't convert → `72.0 °F`; Celsius → `22.2 °C` |
| `22 C` | 22, Celsius, and also 22 cents | Fahrenheit → `71.6 °F`; detection prefers temperature |
| `22.25°C` | 22.25, Celsius | Don't convert → `22.3 °C` |
| `-40°F` | -40, Fahrenheit | Celsius → `-40.0 °C` |
| `72 degrees` | 72, but unit is only `degree` | unchanged |
| `20-25°C` | an interval, not one numeric temperature | unchanged |
| `-273.16°C`, `-459.68°F` | numeric temperatures below absolute zero | unchanged |
| `Room: 22°C` | matches only `22°C` | unchanged |
| `hot`, `-40` | no temperature with an explicit unit | unchanged |

**How flagging and undo work** (shared by dates, prices and temperatures):

1. `TidyUpFormatting` skips null, empty and whitespace-only cells before formatting. A successful formatter returns text, including text identical to the input. `null` means an unsupported nonblank cell; service failures remain exceptions. Non-text cells are unsupported without being converted to strings or sent to Duckling.
2. `TidyUpOperation.prepareChanges` returns one `PreparedChanges` result containing cell edits, new row flags and the unsuccessful-cell count. It does not modify the project. Repeated values are formatted once, but every unsupported cell is counted, including cells in rows already flagged by the user.
3. Already-formatted cells receive no cell edit or new flag and do not increase the count. Existing flags are preserved for successful, already-formatted and blank cells. Only filtered rows are processed.
4. After the whole run succeeds, existing `MassCellChange` and `RowFlagChange` objects are grouped in one `MassChange` history entry. Kelvin chose these existing OpenRefine classes over a custom change class, so undo/redo and history saving use OpenRefine's own machinery.
5. Undo restores the original cells and flags; redo uses the saved changes without calling Duckling again. Failure or cancellation discards the prepared changes.
6. A flag-only run still creates history. A run changing neither cells nor flags creates none. The history description adds the unsuccessful count only when it is greater than zero; otherwise it keeps the existing wording. Kelvin chose a separate prepared result to keep preparation and application easy to test independently.

**The count after Apply:**

1. Apply returns its usual `code: "pending"`, with a separate `resultId` for that run. After a successful apply, the process publishes the count and optional history-entry summary before leaving the queue.
2. The dialog uses OpenRefine's existing `onFinallyDone` callback, after the process and project refresh, to read `/command/core/tidy-up-result?project=…&resultId=…`. A result is kept even when already-flagged unsupported cells produce a count but no new history.
3. Positive counts appear in the existing notification area: "1 cell couldn't be changed" or "2 cells couldn't be changed". Undo appears only when that run created a history entry. A message without history clears any previous Undo target, so it cannot undo an unrelated operation.
4. Zero counts, failed/canceled runs, unavailable results and failed result requests show no success-count message. Kelvin chose the existing notification area over another dialog, and positive counts only, matching the history-description decision.

`TidyUpResults` keeps results separate for each project and run. It uses the existing Guava dependency and the URL-fetch operation's cache policy: at most 2048 summaries, expiring after ten minutes. Summaries contain the count and optional history ID/description, not project or cell objects. The shared process manager is unchanged.

**Checked in the running app** (fresh build, real Duckling, automated browser checks): eight `72°F` cells were converted to `22.2°C` and two `hot` cells stayed unchanged. The two `hot` rows were flagged and the notification showed "2 cells couldn't be changed" with working Undo. Undo restored the original values. A repeat run on the formatted, already-flagged data created no new history but still showed the count, this time without Undo. Both notification appearances were inspected in screenshots.

**Tests:**

- Java: 47 cases in `TemperatureFormatterTests` cover real Duckling replies, all four styles in both units, conversion, rounding, absolute-zero checks and service failures. Detection, command, preview and operation tests cover temperature routing, options, filtered rows and undo/redo.
- `TidyUpFlaggingTests` has 24 cases covering all three types, repeated unsupported values, non-text cells, blanks, existing flags, preparation without mutation, flag-only history, failure/cancellation and saved-history restoration.
- `TidyUpResultCommandTests` has 12 tests for counts with and without history, separate runs/projects, publication before leaving the queue and unavailable results. Two `TidyUpResultsTests` check expiry without waiting and bounded storage; the Apply command test checks fast completion and the returned run ID.
- Cypress: 9 temperature-control tests and 9 completion-notification tests, using replies captured from the real backend and Duckling. Existing date-dialog and add-rows notification tests also passed.
- New behavior was shown failing before implementation. Deliberately removing the final absolute-zero check, counting distinct inputs instead of cells, removing project isolation, and allowing zero-count notifications each failed the matching tests. The correct code was restored and the checks passed.

**Small changes in shared files:**

- Detection and the detect command recognise temperatures and return their presets. Preview and Apply share temperature routing and target-unit validation.
- `menu-edit-column.js` and `tidy-up-dialog.html` contain the temperature control; the menu script also reads completion results. English labels and the pluralized count message are in `translation-en.json`.
- `TidyUpCommand` returns the result ID, `TidyUpOperation` prepares flags/counts and groups history changes, and `OperationDescription.properties` supplies the history wording.
- `controller.js` registers `tidy-up-result` inside Kelvin's block. `process-panel.js` reuses the existing notification renderer with optional Undo, preserving ordinary Undo notifications.
- Teammates were given the formatter, detection-priority and completion-callback handoffs so their agents could preserve them when merging. The fake Duckling client itself was not changed.
