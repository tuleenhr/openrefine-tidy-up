# Tidy Up for OpenRefine

> **About this copy.** A course project by four students at UC San Diego (CSE 190, working in large
> codebases, fall 2026), built inside [OpenRefine](https://github.com/OpenRefine/OpenRefine)'s Java
> codebase. This is a clean copy of the group's private course repository: the final `project` branch in
> one commit, without the commit history, the AI chat exports or OpenRefine's own CI. It's published as a
> portfolio copy by Tuleen Rowaihy, one of the authors. Tidy Up is not part of OpenRefine and was not
> merged upstream.

Tidy Up reformats a messy column of **dates, prices or temperatures** in one step.

1. On a column: column menu → **Edit column** → **Tidy Up…**
2. Tidy Up reads a sample of the column's cells with [Duckling](https://github.com/facebook/duckling), an
   open-source parser running locally in Docker, and works out whether they're dates, prices or
   temperatures.
3. You pick a format (for dates, with a day-first / month-first toggle; for prices, optionally a currency
   to convert to, using [Frankfurter](https://frankfurter.dev) exchange rates).
4. A preview shows each row before and after. **Apply** is enabled only once a preview has worked.
5. Apply saves the change in OpenRefine's history, so it can be undone and redone. Cells that couldn't be
   changed are flagged.

## Who built what

Anvay, Kelvin, Surya and Tuleen, working through pull requests with code review. The owner of each file
and every design decision are in [`GroupProject/design.md`](GroupProject/design.md); the process journal
is [`GroupProject/journal.md`](GroupProject/journal.md).

## Where things are

| Path | What it is |
|---|---|
| `main/src/com/google/refine/tidyup/` | The Java: detection, formatters, currency conversion, commands and the operation |
| `main/tests/server/src/com/google/refine/tidyup/` | The Java tests |
| `main/webapp/modules/core/scripts/views/data-table/` | The dialog (`menu-edit-column.js`, `tidy-up-dialog.html`) |
| `GroupProject/` | Proposal, design doc, process journal, setup notes and sample data |

Everything else is OpenRefine, under its BSD licence ([`LICENSE.txt`](LICENSE.txt)). OpenRefine's own
README is kept as [`README-OpenRefine.md`](README-OpenRefine.md).

## Run it

Full notes, including Apple Silicon: [`GroupProject/setup.md`](GroupProject/setup.md). In short, with
JDK 21, Maven and Docker:

```bash
docker run -d --name duckling -p 8000:8000 --platform linux/amd64 rasa/duckling:0.2.0.2-r4
./refine build
./refine
```

Then open http://127.0.0.1:3333, create a project from `GroupProject/sample_dates.csv`, and use
**Tidy Up…** on the `date`, `price` or `temperature` column.
