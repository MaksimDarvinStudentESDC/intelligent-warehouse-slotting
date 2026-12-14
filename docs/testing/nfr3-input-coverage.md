# NFR3 · Coverage of text input on write routes

Scope follows the current OpenAPI and Spring controllers. Tests use literal punctuation and inert markup to verify validation and persistence.

| Write routes | Coverage in this iteration |
|---|---|
| Structure zones POST and PUT | POST exercises overlength rejection and literal name round-trip. PUT still needs a dedicated test. |
| Structure locations POST and PUT | POST tests overlength rejection without a record. POST and PUT test literal code round-trip. |
| Placement confirm POST | Existing tests cover the reason for an alternative location and rejection of missing or blank reasons. |
| Product catalog POST and PUT | Product code and name boundary and round-trip tests remain. |
| Batch POST and PUT | Batch code boundary and round-trip tests remain. |
| Admin user POST | Login and display-name boundary and round-trip tests remain. |
| Experiments POST | Experiment name and description coverage remains. |
| CSV imports POST | Existing import parser tests cover CSV structure and business validation. HTTP tests for file metadata and representative imported text remain. |
| Login POST | Authentication input is handled separately from user-authored text persistence. |
| Archive/deactivate/role change/classification POST or PUT | ID, authorization or enum validation applies. These routes have no free-form text to render. |

The frontend lint rule rejects JSX use of dangerouslySetInnerHTML. The existing React regression test covers literal rendering in a recommendation card. This is coverage evidence for those paths, while the remaining routes above still need dedicated cases.
