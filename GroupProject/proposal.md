## 1. The feature

Data / .csv files can sometimes be not uniformed. We want to build a feature that solves this issue, whilst also providing ease of effort to the user. Specifically, we want to focus on tidying up columns that have different ways to write the data.

We propose a "Tidy Up" feature in OpenRefine. This will be a per-column feature. Tidy Up sends a sample of the column's values to Duckling, an open-source parser, to work out what data type the column holds. If it's an actionable data type, a preset prompt shows the user format options for that type. If not, the user gets a message that "Tidy Up" does not work for the column. The user picks a format, sees a preview, and Tidy Up reformats the column using OpenRefine's existing transform feature, so the change can be undone.

**Note :** an actionable data type is one whose values and variations are finite for the most part. We will support three. Dates written like "3/14/2026", "03-14-2026" or "March 14, 2026" can be changed to 2026-03-14, 03/14/2026, 14/03/2026 or March 14, 2026. Prices written like "$12", "12.00 USD" or "twelve dollars" can be changed to 12.00, $12.00 or 12.00 USD. Phone numbers written like "(858) 555-0101", "858.555.0101" or "+1 8585550101" can be changed to (858) 555-0101, 858-555-0101 or +1 858 555 0101.

**Note :** the current name of the feature is "Tidy Up". This may be subject to change.

**Example :** the user's "date" column has dates written as "month/day/year", "month-day-year" and "month (name written out) day, year". When the user uses "Tidy Up", Duckling recognises the values as dates, which triggers the date preset prompt. The user picks a format, answers whether a date like 03/05/2026 means March 5 or May 3, checks the preview, and applies it. Cells Duckling couldn't read are left unchanged and flagged so the user can fix them.

<img width="1568" height="704" alt="image" src="https://github.com/user-attachments/assets/9fe89b9d-b92f-4ff2-913b-e02b94eec59a" />

**Who it is for :** This is a general-purpose tool meant to be used by anyone who would like to format their data columns in a neater manner.

**What we will build :** We think this will be at least twice the size of A3. OpenRefine can already convert cells to dates, but only if the user writes the formats as patterns, and it can't parse prices or phone numbers. We will build the Tidy Up dialog with presets and a preview, a backend operation that uses Duckling and applies changes through OpenRefine's history, handling for unreadable cells and Duckling not running, and tests for each data type.

## 2. The external service
Service: Duckling, an open-source parser from Facebook that turns messy text into structured values such as dates, amounts of money and phone numbers. 
What we use it for: detecting a column's data type from a sample of its values, and reading each cell into a clean value that our code formats the way the user picked. 
How: the OpenRefine backend sends values to Duckling's local HTTP API (POST /parse), running in Docker on our own machines, and reads the JSON reply. 
Cost: Duckling is free and open source, and needs no account and no credit card.

## 3. The plan

**By the checkpoint (Mon 11/23 to Wed 11/25)** :
Every member can build and run OpenRefine from source, and Duckling runs in Docker for everyone. A "Tidy Up" option appears for a column, and the backend can send its values to Duckling. The column's type is detected, and the user gets the "does not work for this column" message when the type is not actionable. The date preset prompt appears for date columns, and choosing a preset option formats the column. Undo of a "Tidy Up" change works. We can demo this live on a small sample CSV with a messy date column.

**By the final PR (Wed 12/9)** :
Prices and phone numbers work end to end, each with its own preset prompt. The preview, the day/month question, and flagging cells that couldn't be read. Failure handling for Duckling not running. Tests, documentation, a design document, sample data, and a demo video.
