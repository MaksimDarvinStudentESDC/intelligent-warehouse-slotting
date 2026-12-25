# Demand forecast · US2.3

The planner can set an optional horizon of 1–90 daily periods on the ABC/XYZ classification screen. The forecast starts the day after the selected history window ends. Outbound quantity measures units of demand. ABC continues to use pick counts.

The forecast uses a trailing simple moving average over up to seven calendar days of the selected window, including zero on dates with no outgoing quantity. At least two of those days must have positive demand. The daily estimate is constant across the horizon and rounded to four decimal places. The total shown is the daily estimate multiplied by the number of days. For example, 70 outgoing units over seven days gives 10 units per day and 30 units for a three-day horizon.

Set the optional horizon on Receive batch to enable forecasting in live Weighted Score. The recommendation calculates demand from the product’s outbound history for its latest classification window. Confirmation uses the same horizon when rechecking the first-ranked location. For dates within the forecast horizon, compare the unrounded daily estimate with the average daily quantity over the full history window. When projected demand is higher, shift a share of the ABC/XYZ factor toward normalized proximity:

- Share = min(0.25, max(0, (recent average / full-window average − 1) / 4)).
- Adjusted ABC/XYZ factor = (1 − share) × original ABC/XYZ factor + share × normalized proximity.

The share is rounded to six decimal places and the classification contribution still uses its existing weight. The recommendation explanation indicates when the forecast influences the factor. The historical ABC/XYZ classes remain visible as calculated. An omitted horizon, sparse recent demand, or an evaluation date outside the forecast window uses the original ABC/XYZ score. The baseline strategies and experiment simulation retain their original ranking and comparison protocol.

Forecasts are computed on demand. The backend uses the existing outbound history and classification tables. The forecast itself adds no schema migration. The current application expects the checked-in Flyway V1–V9 migration chain. Never edit or replace an applied migration to force compatibility.
