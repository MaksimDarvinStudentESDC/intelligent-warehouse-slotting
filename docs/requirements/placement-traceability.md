# Placement requirements traceability

Source: BA_Maksim_Darvin.pdf, Appendix A (US1.5, US5.3) and non-functional requirements (NFR7). Review date: 16 December 2026.

| Requirement / acceptance criterion | Implementation | Evidence / status |
|---|---|---|
| US1.5: record operation and update occupancy atomically | PlacementService transaction, StockMovement, Batch, Location | Implemented; sequential success manually observed; rollback integration test pending |
| US1.5: occupancy never exceeds capacity | HardConstraintsService, Location.occupy, database constraints, locks | Sequential examples observed; universal invariant not established by those examples |
| US1.5: history by product, location, period | StockMovementService, repository specification, MovementHistoryPage | Manual product/location results shown; date filtering reported passed |
| US5.3: save confirmation and occupancy atomically | POST /api/placements/confirm | Receipts #5 and #6 and location occupancy verified manually; rollback pending |
| US5.3: unsuitable location rejected, list refreshed, reason shown | Version comparison, constraint recheck, conflict UI and refresh button | Batch #9 stale conflict and refreshed list observed; refresh is operator-triggered |
| US5.3: concurrent confirmations do not overrun capacity | Batch/location pessimistic locks and version check | PostgreSQL concurrency test passed |
| NFR7: zero capacity overruns under competing requests exceeding free capacity | Same transaction and lock design | Passed the competing requests scenario |

## NFR7 verification

[PlacementConcurrencyPostgresTest](../testing/evidence/p0-backend/README.md) verified the final occupancy, one successful placement and one movement. A second attempt with the updated version failed both capacity checks. A forced mid-transaction failure would separately test rollback of partial writes.

## Release follow-up — 24 December 2026

The [release regression](../testing/evidence/final-release/README.md) records 382 backend tests and the author-confirmed deployment. The real PostgreSQL concurrency finding above stands. No separate forced mid-transaction failure result is asserted by this update.
