# Tidy Up: process journal

**Team:** Anvay (anvaypatil110), Surya (Surya80840), Tuleen (tuleenhr), Kelvin (ktetteh)

This is one shared journal. Each section has a part for each member, and each member writes their own part with their own agent.

## 1. Feature Exploration

**Group:**
- The group chose Tidy Up together: reformat messy dates, prices and temperatures, using Duckling as the external tool.
- After the checkpoint, the feedback (Sathwika, #17) asked us to:
  - support international formats
  - use OpenRefine's own preview
  - add a custom format box (we cut this)
- Our project brief records every decision we made together.

**Tuleen:**
- **The dialog.** I decided what the user sees first: nothing is selected when the dialog opens, and the formats are shown as patterns (`MM/dd/yyyy`), not example dates.
- **The day-first toggle.** First I had Claude test real Duckling on day-first values. That showed `14.03.2026` is only a date when Duckling is asked in day-first mode (`en_GB`), and `14.03.26` isn't a date in either mode. That shaped what the toggle can and can't fix.
- **How AI affected this step:** Claude turned each open question into 2–3 options with pros and cons, and I picked. When it once picked on its own, I stopped it:
  > "who made the decision to change the preview, you or anvay?"
  >
  > "keep this in mind for next time, do not make your own decisions"

**Anvay:**
- Agent notes (11/23): Before development I made `agent_notes/`, with the `coding_practices.md` Surya and I used in A3, and `notes_from_a3.md`, written with an agent's help. The aim was to give our agents a smoother start than in A3.
- Checking the contract: While reviewing Surya's #25, I had Claude test real Duckling. `yesterday`, `Mar 5` and `Paid on Mar 5` all looked like full dates. We left them as known limits for the checkpoint, and the group later chose option c (G2 in the design doc). I also corrected the brief: cells with a time part are left unchanged, as we agreed in the meeting.
- The final PR (12/7): My part was the known limits, two new presets, two cleanups and impossible dates. On 12/9 I also took the matching preview.
- How AI affected this step: Claude tested the real service instead of trusting the docs, because I asked it to:
  > "in that case, can we set up Duckling first and then check the correctness of the PR again"

**Surya:**
- **Duckling first.** For the checkpoint I built the Duckling client and detection, so I started by calling the real server: form fields worked and a JSON body was rejected (#28). Real replies also showed that Duckling reads `03-14-2026` as both a phone number and a date.
- **Messy prices before any price code.** I had Claude send 26 messy prices to real Duckling. That shaped every price decision:
  - our client was throwing away the currency (`unit`), so prices couldn't work at all
  - `10 bucks` comes back with unit `unknown`, not dollars
  - `-$5` loses its minus sign, so it only matches `$5`
  - `12,50 €` is split into `12` and `50 €` in `en_US`, while `de_DE` reads it but also turns `12,500 USD` into 12.5
- **How AI affected this step:** Claude ran the real service and turned what it found into 2–3 options for each decision. I picked:
  > "1 a and 2 a are good."

**Kelvin:**
- **History and shared tests first.** My checkpoint work was making one Tidy Up run one undoable history entry, then sharing the date fixtures and sample CSV so teammates could test against the same setup.
- **What counts as unsuccessful (H1).** An unchanged value can already be correct, so it should not automatically be flagged. I agreed with the group that successful formatting returns text, even when identical to the input; `null` means unsupported or uncertain. Blanks are skipped separately.
- **Temperature scope.** The group chose Celsius and Fahrenheit, four display styles, and one decimal place. I confirmed half-up rounding, a separate conversion control, and leaving unitless values, ranges and unsafe temperatures unchanged.
- **How AI affected this step:** Codex laid out the unresolved choices before implementation. I asked it to separate the options so I could compare them, and kept planning separate from coding:
  > "Is there any other questions or potential design decisions we may need to consider, we are STILL not coding yet"

## 2. Comprehension Process

**Tuleen:**
- **Where to look.** I started from the team's agent notes (`agent_notes/`). They point to how OpenRefine is put together: the browser calls `/command/core/<name>`, a command builds an operation, and the operation saves a history entry. That told me where the dialog had to send each request.
- **Finding code.** I asked Claude to find things and open them, for example:
  > "wjere is duckling api call in file"
  >
  > "open in vs code"
- **Checking teammates' code.** Before wiring my dialog to Anvay's commands, Claude called them with exactly what the dialog would send. That confirmed the parameter names and reply shapes matched.
- **OpenRefine details that mattered:**
  - Dialogs are loaded with `DOM.loadHTML`, which renames any id that starts with `$`.
  - `Refine.postCoreProcess` sends its values in the URL, so the server can read `dayFirst` the same way for preview and Apply.
- **Commands I used:**
  - `./refine build` to build
  - `./refine lint` to format the code
  - `mvn -pl main -am test` to run the tests
  - `docker run -d --name duckling -p 8000:8000 rasa/duckling` to start Duckling
- **How AI affected this step:** Claude did most of the searching and explained each file before changing it. I checked its explanations against what the code actually did.

**Anvay:**
- Where to look: I started from the brief and our agent notes. Claude read existing operations as models (`TextTransformOperation`, `ColumnAdditionByFetchingURLsOperation`, `ReconOperation`). They show how a change runs: a command builds an operation, which runs as a long-running process and saves a history entry.
- Checking a teammate's claim: Before fixing what Tuleen's review of #26 found, I had Claude check it:
  > "first let's ground these to be true and valid concerns. then explain in simpler terms what's happening here"
- OpenRefine details that mattered:
  - A process only leaves the queue through `onDoneProcess` or `onFailedProcess`.
  - The preview needs the `engine` value to respect the user's filter.
- Duckling details that mattered:
  - It only takes form fields. A JSON body gets a 422 error.
  - One cell can come back as several things, for example a date and a phone number.
  - `en_US` and `en_GB` read dates differently.
- Commands I used:
  - `./refine build` to build
  - `./refine lint` to format the code
  - `mvn -pl main -am test` to run the tests
  - `docker run -d --name duckling -p 8000:8000 rasa/duckling:0.2.0.2-r4` to start Duckling
- How AI affected this step: Claude did most of the reading and explained each file before changing it. It followed the patterns in our A3 notes where they fit.

**Surya:**
- **Tracing a request.** I asked Claude to walk me through my own client, file and line:
  > "where are the http form requests sent too the duckling client. give me the file and line number"
  >
  > "so summarize for me where the form is sent to duckling and where the reply is received form duckling"
  
  The form is built in `HttpDucklingClient.java:36`, sent by OpenRefine's shared `HttpClient.postForm` in `modules/core`, and the reply comes back as a string and is read as JSON in `HttpDucklingClient`.
- **Finding my part.** The brief changed after the checkpoint, so I had Claude read it and check GitHub:
  > "can u read the updated project brief file and let me know what my part is. i think i need to do H2 which is pr 34?"
- **Reading teammates' code by reviewing it.** I reviewed #34, #38 and #37. For #38, Claude compared Anvay's table with OpenRefine's own Transform preview (`expression-preview-dialog.js`) to check it really matched. For #37, it checked real Duckling and found that a day-first cell like `05.03.2026` is read as May 3 in US mode. Anvay decided that's intended, since the toggle decides how such cells are read.
- **How AI affected this step:** Claude did the searching and explained each file before changing it. Building and running the real app showed how detect, preview and Apply connect.

**Kelvin:**
- **Following the existing history path.** Codex read Anvay's operation and OpenRefine's existing change classes. That showed how `MassCellChange`, `HistoryEntry` and `history.addEntry` could provide undo/redo without calling Duckling again.
- **Shared contracts before separate formatters.** I used the brief and the team's handoffs to work out what all three formatters needed to return. `TidyUpFormatting` handles blanks and non-text inputs; each type keeps its own parsing, locale and conversion rules.
- **Reading through reviews.** I reviewed the error-handling fix (#27), the dialog (#29) and the day-first toggle (#40). The toggle review traced when Apply becomes enabled, rather than only checking whether the toggle appeared.
- **Commands I used with Codex:**
  - `rg` and `git diff` to find code and inspect changes
  - `./refine build` and `./refine lint`
  - `mvn -pl main -am test` for backend tests
  - Cypress against a fresh local OpenRefine instance for the dialog and completion notifications
- **How AI affected this step:** Codex searched the code and explained the existing patterns before extending them. Checking the actual branch mattered: the error-handling branch had no dialog or real Duckling connection, while the later dialog branch did.

## 3. Implementation Process

### Who worked on what

| PR | What | Author | Reviewed or merged by |
|---|---|---|---|
| #25 | Duckling client interface and fake | Surya | Anvay |
| #26 | Operation, preview command, date formatter, history | Anvay | Tuleen |
| #27 | Error handling in the process | Anvay | Kelvin |
| #28 | Real Duckling client, detect command | Surya | Tuleen |
| #29 | Tidy Up dialog | Tuleen | Kelvin |
| #30 | Shared test fixtures | Kelvin | Tuleen |
| #33 | Formatter result rules (H1) | Kelvin | Tuleen |
| #34 | Duckling's matched text (`body`) | Anvay | Surya |
| #35 | Options passed through every step | Tuleen | Anvay |
| #36 | `body` in the real client and fake | Surya | Anvay |
| #37 | Date known limits, new presets, day-first reading | Anvay | Surya (review), Anvay (merged) |
| #38 | Matching preview | Anvay | Surya |
| #39 | Reading prices | Surya | Tuleen |
| #40 | Day-first toggle | Tuleen | Kelvin |
| #41 | Shared design doc and process journal | Tuleen | *(reviewer to fill)* |
| #42 | Price presets and `formatPrice` (H4) | Surya | Tuleen |
| #43 | Currency conversion | Tuleen | *(reviewer to fill)* |
| #44 | Temperatures, shared flagging and completion counts | Kelvin | Tuleen |
| #45 | Kelvin's design decisions and implementation notes | Kelvin | Kelvin (merged) |

*(Each member adds their remaining PRs.)*

### Handoffs

Some parts depended on each other, so we agreed handoffs:

| Handoff | From → to | What |
|---|---|---|
| H2 | Anvay → Surya | Duckling's matched text (`body`) in `DucklingEntity` |
| H3 | Surya → Tuleen | The shape of a parsed price |
| H4 | Surya → Tuleen | A method to format a converted amount |
| H5 | Tuleen → Anvay | How `dayFirst` reaches the date formatter |
| H6 | Tuleen → Kelvin | Where the temperature "Convert to" control goes |
| H7 | Anvay → everyone | The matching preview, so every type shows in it |

### Tuleen's steps

1. **Dialog (#29).** Built the dialog against stand-ins until Surya's detect command and Anvay's preview were merged, then switched to the real calls.
2. **Matching preview.** I picked "match OpenRefine exactly". Anvay built it, since row numbers had to come from his preview command.
3. **Options (#35).** One `TidyUpOptions` object carries `dayFirst`, `targetCurrency` and `targetUnit` from the dialog through detect, preview and Apply, and is saved in history.
   - I asked Anvay to review it. Then he used it for the day-first reading (H5):
     > "ill have anvay review and then he can have h5"
4. **Day-first toggle (#40).** Added the toggle and an empty slot for Kelvin's "Convert to" control (H6). I asked for it to follow OpenRefine's style:
   > "make sure to match open refine style as mentioned in the notes, and reuse code when possible"
5. **Currency conversion** (branch `tuleen/currency-conversion`, built in three small steps).
   - **Before any code,** Claude called the real Frankfurter API. That confirmed SAR, AED, DZD and IRR are all there (an open question in the brief), and showed that each rate has its own date.
   - **Five choices, as options.** For when rates are fetched and saved, I asked for a recommendation instead of picking:
     > "1a 2what do you recommend? 3a 4c 5b"
     >
     > "yes and yes plus the 6"
   - **Step 1: rates client.** `RatesClient`, the real client and a fake built from real Frankfurter replies.
   - **Step 2: conversion.** `PriceConverter` uses Surya's H4: read the price, multiply by the rate, then format it. Apply saves the rates in the history entry, and the preview shows the rate.
   - **Step 3: the dialog.** A "Convert to" dropdown for price columns, in the slot left for Kelvin.
   - **Opening the PR:** I chose to wait for #40, so the conversion PR (#43) shows only its own commits:
     > "should we wait for kelvin to merge 40 then open pr?"
6. **Kelvin's review of #40.** His agent found that Apply turned on before a new preview came back, so a failed preview left it on. I chose to fix it everywhere at once: Apply now turns on only after a preview succeeds. Two Cypress tests check it, and both fail without the fix.

**How AI affected this step:** Claude wrote most of the code. I made each decision from its options, and asked it to explain each file before changing it. When something belonged to a teammate, it wrote a short message for me to send to them instead of changing their code.

### Anvay's steps

1. Reviewing #25: I reviewed and merged Surya's Duckling interface and fake, after checking them against real Duckling.
2. Planning (11/24): Claude asked grill-me style questions, each with a recommendation, and I decided. Then it re-checked the whole plan until a pass needed no fixes. I set the rule:
   > "IMPORTANT : NEVER ASSUME ANYTHING."
3. Operation, preview command and date formatter (#26): Built in six pieces, each checked before the next. Kelvin added the history entry and undo tests on my branch.
   > "go through each pillar one by one, then after each pillar, verify it's correctness"
4. Error handling (#27): Fixed the stuck process from Tuleen's review. The smaller items were written down for later, and most were done in #37 and #38:
   > "since it wasn't in the plan let's leave it out however add it to the post checkpoint document"
5. `body` (#34, H2): Added Duckling's matched text to `DucklingEntity`. I kept the old constructor, so Surya's code didn't break.
6. Date known limits (#37): A date is rewritten only if it's the whole cell and it writes a year. The PR also added two new presets, built each formatter once, and read dates day-first when asked (H5).
   - I updated one line in Surya's detect test for the new presets, and Surya confirmed.
   - Before this, I reviewed Tuleen's #35 and Surya's #36 with the help of my agent.
   - Surya's review raised a possible issue with cells already in the chosen format. With Claude's help, I checked it against real Duckling, kept the toggle as the deciding rule, added a test that pins that behaviour, and replied on the PR. The group agreed.
7. Matching preview (#38, H7): The preview now matches the Transform dialog (row number, Before and After) and asks Duckling once per distinct value. Tuleen OK'd the dialog changes.

How AI affected this step: Claude wrote most of the code. Every choice came to me as numbered options with a recommendation, and Claude explained each file before changing it. When something was a teammate's code, it wrote a message for me to send, using names instead of "I" and "you".

### Surya's steps

1. **Duckling contract and fake (#25).** `DucklingClient`, `DucklingEntity` and `FakeDucklingClient`, so everyone could build against Duckling in parallel.
2. **Real client and detect (#28).** `HttpDucklingClient`, `TidyUpDetector` (20 random cells, 80%) and the `tidy-up-detect` command.
3. **H2: `body` (#36).** After Anvay's #34, the real client reads `body` and the fake's dates get it too.
4. **H3: reading prices (#39).** Added `unit` to `DucklingEntity`, `ParsedPrice` and `parsePrice`, with the group's currency table.
5. **Prices end to end (#42).** Presets and rounding, `formatPrice` for Tuleen (H4), price detection, prices in preview and Apply, the one-line dialog change, and detection using the formatter's date rule.
6. **Reviews.** Review comments on #34 and #38 (which I then merged), and on #37, raising the day/month swap (Anvay merged it).

**How AI affected this step:** Claude wrote the code in small steps, with tests written first and shown failing. It stopped to ask whenever a choice was visible to users or touched someone else's file. When my change affected a teammate, it wrote a message for me to send them.

### Kelvin's steps

1. **History and undo/redo (#26).** Added the history entry on Anvay's branch, with generated descriptions and the existing Transform icon. Tests run Apply, Undo and Redo, including filtered rows and failures. Already-formatted cells do not create an empty history entry.
2. **Shared test setup (#30).** Added `TidyUpTestSupport` for engine settings and fresh fake-client fixtures, plus the agreed messy date sample. I reused OpenRefine's test bases and kept Surya's ownership of the fake client.
3. **Formatter contract (#33, H1).** Added shared blank/input handling and migrated date preview and Apply. The first tests exposed both whitespace requests and the old `null` result for already-formatted dates. Apply now compares successful output with the original before recording an edit.
4. **Temperatures (#44).** Built parsing and formatting first, then detection/preview/Apply routing, then the dialog control. `ParsedTemperature` uses `BigDecimal`; conversion rounds only the final result. I chose temperature priority over prices because Duckling reads `22 C` as both Celsius and cents, and informed Surya about the shared detection change.
5. **Temperature control (H6).** Used Tuleen's `convertToContainer` and existing preview safeguards. The four styles are separate from "Don't convert", Celsius and Fahrenheit. Changing the target keeps the style and disables Apply until the current preview succeeds.
6. **Shared flagging (#44).** Prepared cell edits, new row flags and the unsuccessful count without changing the project. Existing `MassCellChange` and `RowFlagChange` objects go into one `MassChange`, so values and flags undo together. Blank cells are skipped, existing flags are preserved, and a failure or cancellation discards preparation.
7. **Completion feedback (#44).** Added temporary results scoped to each project/run, then displayed positive unsuccessful counts through OpenRefine's existing notification area. Undo appears only when that run created history; a repeat run can show a count without creating another entry.
8. **Documentation (#45).** Recorded my decisions, boundaries, handoffs and verification in the shared design document.

**How AI affected this step:** Codex wrote the implementation in small stages and reported the checks after each one. I chose the behavior and asked it to keep shared-file changes compatible with teammates' work. It also prepared handoff messages explaining what they needed to preserve.

## 4. Running and Testing

**Tuleen:**
- **Write → run → debug.** For the toggle, Claude first called the real detect and preview commands with Duckling running. It then copied those exact replies into the Cypress test's fakes, so the test checks real behaviour.
- **By hand**, on a fresh build with real Duckling:

  | Cell | Month first | Day first |
  |---|---|---|
  | `03/05/2026` | `2026-03-05` | `2026-05-03` |
  | `03/05/26` (two-digit year) | `2026-03-05` | `2026-05-03` |
  | `2026-03-14` (ISO) | unchanged | unchanged |

  Applying day-first wrote `2026-05-03, 2026-06-04, 2026-02-01`, as expected.
- **Edge cases:**
  - **Day-first column with days over 12** (`14/03/2026`): detected as "unsupported" in US mode, so the toggle never shows. This is a known limit of my choice T7 in the design doc.
  - **Switching to day first on a column that isn't dates in that order:** the toggle stays and Apply turns off.
  - **Old saved changes with no options:** read month-first, so old history still works.
- **Automated tests:**
  - Java tests for the options.
  - 6 Cypress tests for the toggle. They failed with the toggle removed and passed with it, which shows they can fail.
- **Currency conversion, with real Duckling and Frankfurter** (12/9), converting to USD:

  | Cell | Converted |
  |---|---|
  | `12 riyal` | `$3.20` |
  | `12.50 EUR` | `$13.58` |
  | `€3` | `$3.26` |
  | `$12` | `$12.00` |
  | `free` | unchanged |

  - The history entry named both rates: "1 SAR = 0.26667 USD (2026-12-10), 1 EUR = 1.0866 USD (2026-12-10)".
  - Undo restored the original cells. Redo brought back the converted ones, and the saved change kept both rates.
  - **Tests:** 8 for the rates client, 9 for the converter, 6 for Apply and 3 for the preview, plus 4 Cypress tests for the dropdown. All 1,054 Java tests in `main` pass.
  - **Can they fail?** Claude broke the code on purpose ten ways (for example, not applying the rate, or not saving it in history), and each time the matching tests failed.
- **How AI affected this step:** Claude ran the builds and tests and reported the results. I asked for the real service to be checked, not assumed.

**Anvay:**
- Setup (11/23): My tools were already installed. Cypress needed three fixes, including Yarn 4 through `corepack`.
- Real replies first: Claude sent each test input to real Duckling and copied the replies into the tests. 7 tests failed before the known-limits fix:

  | Cell | Before the fix | After |
  |---|---|---|
  | `Paid on Mar 5, 2026` | `2026-03-05` | unchanged |
  | `yesterday` | `2026-12-06` | unchanged |
  | `Mar 5` | `2027-03-05` | unchanged |
  | `3/14/2026` | `2026-03-14` | `2026-03-14` |

- Shown failing: Claude broke each check on purpose, and each time the matching tests failed.
- By hand: I checked the matching preview in the browser with real Duckling. Apply and Undo weren't re-checked after the dialog change.
- The toggle decision: 504 cases against real Duckling, covering every format, preset and toggle setting. With the toggle matching the data, every case was right.
- Full test run: core 208 and main 982 passing. GitHub's checks weren't running, so local runs were the evidence.
- How AI affected this step: Claude ran the builds and tests and reported the results. I asked it to double-check them, and to check the real service instead of assuming.

**Surya:**
- **Real replies in every fake.** Every Duckling reply in my tests was copied from the real server first (`rasa/duckling` in Docker).
- **Tests that can fail.**
  - Each fix's test was run before the fix: for example, the client test failed with `expected [EUR] but found [null]` until the client read `unit`.
  - For new code, Claude broke it on purpose: half-even rounding, JPY with decimals, `A$` as a symbol, counting all money as prices, and always picking the date formatter. Each break failed the matching tests, and the tests passed again once the code was restored.
- **Checking output reads back.** For every preset, we sent the output back to real Duckling to see if a second run would leave it alone. That caught `A$12.00` being read as US dollars.
- **By hand, in the running app** (fresh build on port 3334, real Duckling):
  - A messy price column was detected as `price`.
  - Apply with `$1,234.00` gave `$12.00, €12.50, $12.00, £5.00, $0.50, SAR 12.00, $1,500,000.00, $1,234.00, ¥1,000, $12.00, €8.99, $40.00, -$5, free`, in one history entry ("Tidy Up 10 cells…").
  - A second run added nothing. Undo restored every cell.
  - With Duckling stopped, detect and preview showed "Couldn't reach API".
- **Full suite:** `mvn -pl main -am test` passed (core 208, main 1028) before #42 opened.
- **How AI affected this step:** Claude ran the builds, the tests and the real app, and reported exact output. When something looked wrong, it checked whether the problem was the code or the test data before changing anything.

**Kelvin:**
- **Fail before fix.** For H1, the regression checks first failed because already-formatted dates returned `null` and whitespace reached Duckling. After the changes, 85 focused Tidy Up tests and 1,338 server tests passed. The live Duckling probe timed out at that stage, so those checks used existing captured replies.
- **Temperature boundaries.** The later temperature tests used real Duckling replies and covered all four styles, both units, conversion, half-up rounding and absolute zero. A deliberately removed final-output safety check failed its boundary test.
- **Shared behavior.** Flagging tests cover dates, prices and temperatures, repeated unsupported values, blanks, non-text cells, existing flags, filtered rows, failure/cancellation and saved history. A deliberate bug counting distinct inputs instead of cells failed all three type cases.
- **In the running app, through agent-run browser checks with real Duckling:**

  | Input | Result |
  |---|---|
  | Eight `72°F` cells, converted to C | Eight `22.2°C` cells |
  | Two `hot` cells | Unchanged and flagged |
  | Completion | "2 cells couldn't be changed", with working Undo |
  | Repeat on formatted, already-flagged data | Same count, no new history and no Undo link |

  Undo restored the original values. Both notification appearances were also inspected in screenshots.
- **Completion checks.** Tests cover separate projects/runs, fast completion, unavailable results and optional Undo. Removing project isolation and allowing zero-count notifications each failed the matching tests.
- **Final checks recorded for #44:** 1,549 backend tests, 48 relevant browser tests, build, Java lint and Cypress test lint passed. These are the recorded implementation checks, not a new test run while writing this journal.
- **How AI affected this step:** Codex ran the tests and browser checks and reported exact outcomes. I also requested CSVs for importing into OpenRefine, including 100 values per column for dates, temperatures and prices, without expected-value columns.

## 5. Obstacles Encountered

**Tuleen:**
1. **The agent made a design choice on its own (11/25).** It picked how the preview should look without asking.
   - **Fix:** I set the rule "do not make your own decisions". From then on every choice came as options.
2. **The agent changed a teammate's code (12/8).** It changed the inside of Anvay's date formatter.
   - **Caught:** by Claude itself before committing, because the brief says who owns what.
   - **Fix:** I chose to keep only the new method signature and leave the rest to Anvay.
3. **A commit copied about 250 lines twice (12/9).** Claude's cleanup script matched the wrong line. The tests still passed, because the second copy replaced the first.
   - **Caught:** Claude noticed the commit was far too big.
   - **Fix:** a second commit removed the copy.
   - **Lesson:** read the diff, not just the test results.
4. **Cypress couldn't find the toggle.** OpenRefine renames `$` ids in dialogs.
   - **Fix:** the test finds the buttons by name and value instead.
5. **Setting up Cypress.** The project uses Yarn 4, which needs `corepack`, and Cypress has to be downloaded separately (`yarn cypress install`). I followed the same steps as the CI file.
6. **The running OpenRefine was a week old.** It didn't have the new options code.
   - **Fix:** a fresh build on a different port, so my own server wasn't touched.
7. **Waiting on handoffs.** Currency conversion needed Surya's price formatting method (H4). It arrived with #42 on 12/9.
8. **A test that passed for the wrong reason, then failed.** A Cypress check for "the rate line is gone" failed, because hidden text still counts as "on the page".
   - **Fix:** the test checks that the line is hidden instead.
9. **Importing a test file split every cell.** OpenRefine guessed that `12 riyal` was two columns separated by a space.
   - **Fix:** import with a comma separator set explicitly.

**Anvay:**
1. Duckling wouldn't run on my Mac (11/24): The image only runs on Intel chips, and it crashed under emulation.
   - Fix: I installed Rosetta and pinned `rasa/duckling:0.2.0.2-r4`, since `latest` was from 2022.
2. The agent committed before I was ready (11/24): It took my answer to a question as a go-ahead.
   - Fix: the commit was undone, and from then on it only committed when I asked.
3. The agent got facts wrong: For example, it gave me Kelvin's history entry, and said the matching preview was Surya's.
   - Caught: by asking it to double-check.
4. 21 unrelated tests failed (11/24): The space in our folder name became `%20` in file paths.
   - Fix: renamed the folder to `group_project`.
5. #34 pointed at `master` (12/7): It showed 34 commits instead of one.
   - Caught: Claude.
   - Fix: retargeted it to `project`.
6. Waiting on a handoff (12/7-12/9): Cells with no `body` are left unchanged, so 6 tests failed until Surya's #36 merged. I accepted this, since Surya's part came first.
7. Lint kept changing a comment in Surya's file:
   - Fix: I included the fix once, in #37, and told Surya.
8. Two PRs passed alone but broke together (12/9): After #38 merged, a #37 test didn't expect the new `row` field.
   - Fix: a one-line test change.
9. One chat ran on Sonnet by mistake (12/9): Its first fix was wrong, and so was its "correction" to Surya.
   - Fix: a new Opus chat checked its work. The code was fine.
10. A test file split a date: Claude's CSV split `March 15, 2026` at the comma.
    - Fix: a new CSV with quoted values.

**Surya:**
1. **A symbol that changed the currency.** I first chose Java's currency symbols, but real Duckling reads `A$12.00` back as US dollars.
   - **Caught:** by checking each preset's output against real Duckling before building on it.
   - **Fix:** only `$ € £ ¥` are symbols; other currencies show their code.
2. **`./refine` picked the wrong Java.** It asked macOS for Java 21 and got Java 17, because Homebrew's Java 21 isn't registered with macOS.
   - **Fix:** run it with `JAVA_HOME` set to Homebrew's Java 21.
3. **GitHub CI never ran.** Jobs were refused because of the org's Actions billing limit, so every PR's red checks meant nothing.
   - **Fix:** we ran the build and tests locally and said so in each PR.
4. **My test data, not the code, was wrong.** In the running app, a price column was first "unsupported", and `$1,234.00` showed as `$1`.
   - **Cause:** I hadn't quoted `$1,234.00` in the CSV, so the import split it at the comma, and only 9 of 13 cells were prices (69%, below 80%).
   - **Fix:** a quoted, more realistic column, which was then detected correctly.
5. **Old tests broke for the right reason.** After detection started using the formatter's date rule, two detector tests failed. Their fake dates were texts like `cell 3` with no year, so the new rule rightly rejected them.
   - **Fix:** the test helper uses real-looking dates (`3/4/2026`).
6. **The brief's dates fell behind.** The contracts PRs were days late, so I told Claude to plan by what blocks whom rather than by the calendar:
   > "forget the schedule"
7. **Duckling wasn't running.** Docker and the Duckling container had stopped between sessions, so Claude restarted them before calling the real server.

**Kelvin:**
1. **The menu was missing on the review branch.** Codex initially gave me browser steps before checking that the error-handling branch had the dialog.
   - **Caught:** I imported the sample and could not find Tidy Up under Edit column.
   - **Fix:** checked the branch and source. The backend review could use fake-client tests; browser testing needed the dialog and real-client integration.
2. **An unchanged value had two meanings.** The original formatter used `null` both for unsupported input and for dates already in the selected format.
   - **Fix:** H1 separates successful text from unsupported input, skips blanks first, and compares output before creating edits. This prevents already-correct cells from being flagged.
3. **Duckling did not respond during H1.**
   - **Fix:** used existing captured replies for those tests and recorded the limitation. The later temperature work included real-service checks.
4. **Two valid rules conflicted at absolute zero.** `-273.15°C` rounded to one decimal becomes `-273.2°C`, below the allowed minimum.
   - **Fix:** I chose to leave the original unchanged if either the source or rounded output is unsafe, keeping the agreed rounding rule.
5. **A browser test assumed the wrong HTML.** Codex looked for a `<tbody>` that the preview did not have.
   - **Fix:** corrected the selector to match the existing table structure.
6. **A notification test failed because of the dialog overlay.** It tried to see an earlier notification through the open dialog.
   - **Fix:** checked the stored Undo target instead, which was the behavior the test needed to verify.
7. **A shared control could disappear during integration.** The currency and temperature dropdowns use the same container.
   - **Fix:** coordinated with Tuleen so each control has its own wrapper and shows only for its type, while preserving both controls and the preview safeguards.

## 6. Resources Consulted

**Tuleen:**
- **Agent:** Claude Code (Claude Opus 5.5).
- **Team docs:** the project brief, `agent_notes/coding_practices.md` and `agent_notes/notes_from_a3.md`.
- **OpenRefine's own code:** existing dialogs, for how radio buttons are written, and the existing Cypress tests, for test style.
- **The real Duckling service,** to check how it reads dates in each locale.
- **Frankfurter's documentation** (frankfurter.dev) and its live API, for the request format and the replies the fake copies.
- **The course website,** for the requirements for these documents.

**Anvay:**
- Agent: Claude Code (Claude Opus 5.5), with one chat on Sonnet 5.5 by mistake.
- Team docs: the project brief, plus the `agent_notes/coding_practices.md` and `agent_notes/notes_from_a3.md` I added. Claude used the A3 notes for error handling, test commands and the browser check.
- OpenRefine's own code: existing operations as models, and the Transform dialog's preview.
- The real Duckling service: run locally with Colima and Rosetta.
- GitHub: my teammates' PRs and their reviews.

**Surya:**
- **Agent:** Claude Code (Claude Opus 5.5).
- **Team docs:** the project brief, `agent_notes/coding_practices.md` and `agent_notes/notes_from_a3.md`.
- **The real Duckling server** (`rasa/duckling` in Docker), for every reply copied into the fake and every price decision.
- **OpenRefine's own code:** `HttpClient` in `modules/core` (for sending form fields), and `expression-preview-dialog.js` (to check #38 matched the Transform preview).
- **Java's `Currency` class,** for ISO codes and its built-in symbols.
- **Teammates' PRs and reviews** on GitHub.

**Kelvin:**
- **Agent:** Codex.
- **Team docs:** the project brief, `agent_notes/coding_practices.md`, `agent_notes/notes_from_a3.md`, the handoff tables and shared design document.
- **OpenRefine's own code:** existing operations and history classes, row flags, the dialog's preview flow and the existing notification renderer.
- **Shared tests and captured Duckling replies:** for repeatable backend tests without a running service.
- **The real Duckling server** (`rasa/duckling` in Docker), for temperature parsing and later browser verification.
- **Duckling's quickstart and Rasa's Docker instructions:** for starting the local service and checking `/parse`.
- **Teammates' changes and reviews:** especially Anvay's operation, Surya's detection/price routing and Tuleen's dialog/options controls.

## 7. Reflection

### Tuleen

I worked with Claude Code the whole time. It wrote most of the code, and I made the decisions. Early on it made a design choice without asking me, so I told it not to make its own decisions. After that, every choice came to me as options with pros and cons, and that worked much better.

My parts were:
- the Tidy Up dialog
- passing the user's options through every step
- the day-first toggle
- currency conversion

I also reviewed and merged several of my teammates' PRs.

What I learned:
- An agent needs clear limits, both on what it decides and on whose code it touches.
- Check things with the real service. Real Duckling replies changed how I designed the toggle.
- Passing tests aren't enough. One of my commits passed every test while copying 250 lines twice, and only reading the diff caught it.

### Anvay

The main point I wanted to emphasize to the agent was to never assume anything, because coming into this project, I had noticed that agents can sometimes have tendencies to assume things without really grounding their claims in evidence or the word of the user. That's why I made sure my agent had the clear instruction of looking deeper into the codebase for evidence or asking me for an answer if it was ever in doubt. Combining this with the initial grill-me skill, my experience with the agent was one where I was asked tons of questions regarding design decisions big and small. The agent ended up writing most of the code, and I reviewed its code diffs, but when something didn't seem right I investigated myself and found some issues in the agent's understanding that I was able to tell it to fix. In addition, I also emphasized to the agent to always verify its answers as typically I've noticed that it can leave things out on its first try or overstate things. This is concerning on the design side, but from a pure implementation perspective it seems to do okay.

My parts were:
- the Tidy Up operation, preview command and date formatter (#26), and its error handling (#27)
- Duckling's matched text, `body`, in `DucklingEntity` (#34)
- the date known limits, two new presets, shared formatters and day-first reading (#37)
- the matching preview (#38)

Before development I also set up the team's `agent_notes/` folder. I reviewed and merged Surya's #25, and reviewed and merged Tuleen's #35 and Surya's #36.

Coming into this class I wanted to learn how to use an agent properly in a project like this, and while I did learn that, my confidence in agentic development has actually decreased, or I suppose I've become more aware of how much I actually trust agents. The main reason is the verification step, because it can sometimes be hidden whether the agent is actually on the same page as you or not (in terms of the design of the software), which can sometimes lead to some unexpected issues that leave you wondering how the agent even caused the issue. So my main takeaway would be to have even stronger ownership of the codebase rather than just creating one robust design doc and sending the agent on its way to implement the whole thing.

### Surya

I worked with Claude Code throughout. It wrote most of the code and ran the real services, and I made the decisions it brought to me as options.

My parts were:
- the Duckling client, its fake and detection (checkpoint)
- `body` in the client and fake (H2)
- reading prices (H3)
- price presets, rounding and `formatPrice` (H4)
- prices through detect, preview and Apply

I also reviewed #34, #37 and #38, with Claude checking each against the real code and real Duckling before I commented.

What I learned:
- Check the real service before deciding. My symbol choice looked fine until real Duckling read `A$12.00` back as US dollars.
- A test should be shown failing. Several of mine passed before the code existed, and only breaking the code on purpose showed they checked anything.
- Ownership needs messages. Prices touched Anvay's and Tuleen's files, so each change came with a note telling the owner what changed and what to do.

### Kelvin

I worked with Codex to understand the existing code, compare design choices and implement the changes in small steps. Codex was writing the code, and I was reviewing to made sure I agreed with the changes. For this assignment, I wanted to go deeper in learning about why the Agent would come to a conclusion on a decision or why it was bringing another decision up as another option. I feel like I got more experience doing that now, that I can apply on my own solo projects or hopefully more group activities.

My parts were:
- History entries and undo/redo tests in #26
- Shared test fixtures and the messy date sample (#30)
- The shared formatter result contract (H1, #33)
- Temperatures, shared flagging and completion counts (#44)
- My design decisions and implementation notes (#45)

I also reviewed and merged #27, #29 and #40. The #40 review found that Apply could become enabled before the new preview succeeded; Tuleen fixed that and added regression tests.

My main takeaway was that small implementation steps and shared contracts made teamwork easier. This was one of the first (or second, cause of CSE 110) times I've worked in such a unifed and organized manner when working on a big coding project. This group project really taught me the importance of staying on top of things and communicating effectively with my peers. It was also the first time working on such a big project using Agents in this sort of manner. I feel like I got a way bigger grasp on how to control and use Agents and to verify the design decisions I and my team made along the way. Overall, it was a lot of work but really enjoyable!

