# User flows — placement, history and warehouse management

## Operator: receive and place

```mermaid
flowchart TD
  A[Sign in as operator] --> B[Select a product and enter batch code, quantity, optional expiry and strategy]
  B --> C[Register batch]
  C --> D[Request recommendations]
  D --> E{Feasible candidate?}
  E -->|No| F[Show empty result]
  E -->|Yes| G[Select location]
  G --> L{"First recommendation?"}
  L -->|Yes| H["Confirm with location version"]
  L -->|No| M["Enter override reason"]
  M --> H
  H --> I{Response}
  I -->|201| J[Show receipt and update location data]
  I -->|Recoverable 409| K[Show reason and refresh same batch]
  K --> D
  I -->|Already placed or expired| N[Block repeat confirmation]
  J --> O[Receive another batch]
  O --> B
  F --> P[Back to receiving / Awaiting putaway]
  P --> Q[Resume or edit saved batch]
  Q --> D
```

If recommendation retrieval fails after registration, retry for the existing batch. A refreshed list requires explicit selection. The success receipt shows movement ID, batch ID, destination, status, total occupancy and time. Receive another batch resets the form and selection. No automatic placement retry is performed.

## Operator, planner, manager: movement history

Open Movement history from navigation; warehouse 1 is the initial filter. Enter optional product/location IDs and dates, select page size and apply. Review results, move between pages or reset filters. Empty results and load failures are shown separately. Business manager and admin are denied; unauthenticated users must sign in.

Operators can resume an awaiting batch and give a reason for an alternative choice. General relocation is outside this UI flow.

Weighted Score is the UI default. Ranked cards show free and projected remaining capacity; weighted cards additionally show factor contributions. Refresh preserves the batch and strategy. Expired or already placed batches cannot be confirmed again.

## Planner: create or edit a product

1. Sign in as Planner and open **Products**. Click **Add product**, or **Edit** beside an existing active product.
2. Enter the warehouse ID when creating, SKU, product name, dimensions, unit weight, optional shelf life and outbound flow. The form calculates unit volume.
3. In **Compatibility group**, type part of a group code or name. Existing groups for the selected warehouse appear as `CODE — Name`. Matching is case-insensitive. Choose a result with the mouse/touch or use Arrow Up/Down and Enter; Escape closes the list.
4. The group is optional. Use **Clear compatibility group** or erase the search field to leave it empty. Unselected search text cannot be saved as a group. If lookup fails, retry loading the groups. Changing the warehouse clears the previous group.
5. Click **Create product** or **Save changes**. When editing, the group currently assigned is displayed by code/name; an unavailable saved group must be replaced or explicitly cleared. Duplicate SKU and validation failures preserve the form. Archive an active product only through the separate archive confirmation.

The UI submits a single compatibility-group ID or null. It does not define incompatibilities between individual goods; group conflicts are configured separately in the established data model. See [API guide](../api/README.md).

## Planner: ABC/XYZ classification

Open **ABC/XYZ**, choose the warehouse and history interval, and set the shares. Use the information icons beside **ABC share A (%)** and **ABC share B (%)** if clarification is needed. A is the cumulative share of picks used for class A; B is the next share of picks after A. For A = 80 and B = 15, the cumulative B cutoff is 95% and the remaining band is C (5%). These are shares of pick activity, not shares of product count; a product may cross a cumulative boundary. A + B must be less than 100%. The help can be opened by hover, focus or tap, and does not change the calculation.

Run classification, filter ABC and XYZ classes, and sort the returned results. The optional forecast columns are sortable only when present.

## Manager: create multiple zones and storage locations

1. Open **Locations** with Manager permissions and choose the warehouse. In **Manage storage zones**, select **New zone**, enter zone details and choose **Create zone**. The form returns to new-zone mode after success.
2. Under **Manage locations**, select **New location**, choose the storage zone and enter a new code, capacities, dimensions, distances and active status.
3. Choose **Create location**. On success the selection remains **New location**, with the chosen zone retained and the other fields reset. Enter the next location's own details and create it.
4. To change an existing zone or location, explicitly select its code and check the editing notice; choose **Save zone changes** or **Save location changes**. **Cancel editing** returns to creation. On failure verify the message and retry or cancel; the UI does not silently convert a new location into an edit.

The distinct create/edit actions prevent accidental overwrite when creating multiple locations in one zone.

## Sortable tables

Click a different supported column header to choose ascending order; click the active header to toggle its direction. The arrow shows the current direction. Sorting is applied after filters to the loaded result; it does not rerun classification, experiments or change the backend order of recommendations. Missing values stay last in either direction.

| Screen | Sortable data |
| --- | --- |
| Locations | Location, zone, occupied volume, capacity, free space |
| Warehouse utilization | Zone scope, occupied volume, capacity, utilization; warehouse total remains fixed and independent of location filters |
| Products | SKU and product name |
| Users | Login, displayed name, role and status |
| Receive Batch | Awaiting-putaway batch code, quantity, receiving date, expiry date |
| ABC/XYZ | SKU, ABC, XYZ, picks, CV and optional forecast units/day and total |
| Data import | Row-error line and reason |
| Compare strategies | Checkpoint utilization table: checkpoint and strategy value |

Movement history and Constraint violations retain server pagination; no client-only per-page sorting was added. The fixed strategy metric table and ranked recommendation cards retain their semantic ordering. See [verification](../testing/evidence/ui-polish/README.md).
