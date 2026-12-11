# Tidy Up: setup notes

## What you need

- **JDK 21** (OpenRefine works with JDK 21 to 26), **Maven**, and **Node.js 24+** (for the Cypress tests).
- **Docker**, to run Duckling.
- An internet connection, only for currency conversion (Frankfurter).

## 1. Start Duckling

Tidy Up sends cell values to Duckling to read dates, prices and temperatures. It needs no account or key.

```bash
docker run -d --name duckling -p 8000:8000 --platform linux/amd64 rasa/duckling:0.2.0.2-r4
```

Use this tag: `rasa/duckling` with no tag (`latest`) is an older build from 2022. The image is built only for amd64, so on an Apple Silicon Mac Docker must run it with x86 emulation (for example Colima started with `colima start --vm-type vz --vz-rosetta`).

Tidy Up calls `http://localhost:8000/parse`. The address is fixed in `HttpDucklingClient.DEFAULT_PARSE_URL`. If Duckling isn't running, Tidy Up says "Couldn't reach API".

## 2. Frankfurter (exchange rates)

Nothing to install, and no key. When the user picks a currency under "Convert to", Tidy Up asks `https://api.frankfurter.dev/v2/rates` for each currency it finds. The address is fixed in `HttpRatesClient.DEFAULT_RATES_URL`. Rates are fetched once per currency, and the operation saves them in the project history, so undo and redo don't fetch them again. If the API can't be reached, Tidy Up says "Couldn't reach rates API". Without a conversion, prices don't need the internet.

## 3. Build and run OpenRefine

From the repository root, on the `project` branch:

```bash
./refine build
./refine
```

Then open http://127.0.0.1:3333.

## 4. Try it with the sample data

1. **Create Project** → upload `GroupProject/sample_dates.csv`. It has four columns: `date`, `name`, `price` and `temperature`.
2. On the `date`, `price` or `temperature` column: column menu → **Edit column** → **Tidy Up…**.
3. Pick a format. The preview shows before and after.
   - **Dates:** the Month first (US) / Day first toggle sets how a date like `03/04/2026` is read. The sample's dates are written month-first, so with Day first a date like `3/14/2026` can't be read (there's no month 14) and stays as it is.
   - **Prices:** "Convert to" lists currencies (`USD`, `EUR`, …). The line under the preview shows the rate used.
   - **Temperatures:** "Convert to" is Celsius (°C) or Fahrenheit (°F).
4. **Apply**. The history entry says how many cells changed. If some couldn't be changed, a message at the top says how many (e.g. "3 cells couldn't be changed", with Undo). Those cells stay as they were, and their rows are flagged.
5. **Undo** in the history panel restores the column and the flags.

What the sample does (checked on 12/9 with real Duckling and Frankfurter):

- `date`, format `yyyy-MM-dd`, Month first: 14 cells change, e.g. `March 16, 2026` → `2026-03-16`. `n/a` and `not a date` stay, and their rows are flagged.
- `price`, format `$1,234.00`, converted to USD: 13 cells change, e.g. `12 riyal` → `$3.20`, `£8` → `$10.43`. `free`, `-$5` and `n/a` stay as they are, and their rows are flagged.
- `temperature`, format `22.2 °C`, converted to Celsius (°C): 16 cells change, e.g. `72°F` → `22.2 °C`, `98.6 degrees Fahrenheit` → `37.0 °C`. `hot`, `-500 F` (below absolute zero) and `20-25°C` (a range) stay, and their rows are flagged.
- The `name` column shows the message that Tidy Up doesn't work for that column.

Exchange rates change daily, so converted amounts may differ a little.

## 5. Tests

```bash
./refine test
```

The Tidy Up tests are in `main/tests/server/src/com/google/refine/tidyup/` and use fake Duckling and Frankfurter clients, so they need neither running.

Cypress (with OpenRefine running):

```bash
cd main/tests/cypress
yarn install
yarn cypress run --spec "cypress/e2e/project/grid/column/edit-column/tidy_up*.cy.js"
```

These stub Tidy Up's replies, so they don't need Duckling or the internet either.
