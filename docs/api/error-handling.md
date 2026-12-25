# API error handling and HTTP responses

## Scope and compatibility

The backend uses one JSON envelope for business exceptions, Spring MVC request/validation
errors, explicit HTTP status exceptions, handled unexpected MVC failures, and Spring
Security Bearer authentication/authorization failures. Existing endpoints, success
responses, HTTP status codes and `UseCaseException.message` values remain unchanged.
The frontend can continue using HTTP status and `message`. This is an additive change
to the existing error format, not a new API version or RFC 9457 Problem Details contract.

The contract covers responses produced by these backend handlers. Errors generated
before the handlers (for example by a reverse proxy, servlet container, or unexpected
failure in a filter outside the handled Bearer failure path), or after a response
is committed, may have a different format. Clients must retain their generic fallback.

## Shared envelope

Example (illustrative, not a captured request):

```json
{
  "timestamp": "2026-12-23T12:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "path": "/api/products",
  "message": "Request validation failed: lengthMm: Must be greater than zero.",
  "code": "VALIDATION_ERROR",
  "fieldErrors": [
    {
      "field": "lengthMm",
      "message": "Must be greater than zero."
    }
  ],
  "requestId": "00000000-0000-4000-8000-000000000001"
}
```

| Field | Meaning |
|---|---|
| `timestamp` | ISO-8601 UTC timestamp at error construction |
| `status` | Actual HTTP response status |
| `error` | Standard status label |
| `path` | Request URI without the query string |
| `message` | Public reason; existing business messages remain unchanged |
| `code` | Machine-readable error category, not an individual business reason |
| `fieldErrors` | Field names and safe messages when available; otherwise an empty array |
| `requestId` | Server-generated UUID for this error occurrence; included in unexpected-error logs |

The `requestId` is not a distributed trace ID. The separate [tracing layer](../architecture/distributed-tracing.md) supplies trace and span identifiers.

## Status and code mapping

| Condition | HTTP | Example code |
|---|---:|---|
| Invalid business input | 400 | `INVALID_INPUT` |
| Bean Validation | 400 | `VALIDATION_ERROR` |
| Missing/malformed JSON or incompatible JSON value | 400 | `MALFORMED_REQUEST` |
| Wrong query or path parameter type | 400 | `INVALID_PARAMETER` |
| Missing required request parameter or multipart part | 400 | `MISSING_PARAMETER` / `MISSING_PART` |
| Missing/invalid Bearer token or rejected credentials | 401 | `UNAUTHENTICATED` |
| Insufficient permissions | 403 | `FORBIDDEN` |
| Business resource not found | 404 | `NOT_FOUND` |
| Unsupported HTTP method | 405 | `METHOD_NOT_ALLOWED` |
| Unsupported response media type | 406 | `NOT_ACCEPTABLE` |
| Business conflict or stale recommendation | 409 | `CONFLICT` |
| Upload exceeds configured size limit | 413 | `PAYLOAD_TOO_LARGE` |
| Unsupported request media type | 415 | `UNSUPPORTED_MEDIA_TYPE` |
| Unexpected handled server failure | 500 | `INTERNAL_ERROR` |

Other framework HTTP statuses are preserved when handled and mapped to an appropriate
status category. Explicit service-level client error reasons are retained; framework
parser, binding and unexpected server exception details are not returned.

## Implementation and security

- `ApiErrorResponse`: shared record and status/message mapping.
- `ApiExceptionHandler`: `@RestControllerAdvice` extending Spring MVC's
  `ResponseEntityExceptionHandler`. It retains framework headers (including `Allow`
  for 405) and uses the shared envelope. Local validation handlers in both
  user-administration and warehouse-structure controllers have been removed.
- `ApiSecurityErrorWriter`: applies the same envelope before MVC while delegating
  Bearer challenge/status handling to Spring Security; error descriptions from JWT
  processing are not exposed in the response or challenge.
- Field validation reports field names, not rejected values, raw parser diagnostics,
  or validator arguments. Unexpected failures return a generic message, with a
  structured log containing `request_id`, status and exception type, not exception
  messages or stack traces.

The authentication and RBAC policy is unchanged. For protected requests a 401
continues to use a Bearer challenge; a malformed Bearer request retains the status
chosen by the framework. Invalid credentials submitted to the login endpoint do
not reveal whether an account exists. Do not retry 403 with unchanged permissions.

## Business errors and client handling

The existing business messages remain the public reasons used by the UI. Examples:

| Operation | Status | Message |
|---|---:|---|
| Create product with existing SKU | 409 | SKU already exists in warehouse |
| Create a batch with a duplicate code | 409 | Batch code already exists in warehouse |
| Recommendation for an expired batch | 400 | Expired batch cannot be ranked |
| Unknown batch | 404 | Batch not found |
| Placement conflict | 409 | STALE_RECOMMENDATION / BATCH_EXPIRED / BATCH_NOT_AWAITING_PUTAWAY |

A hard-constraint check that successfully evaluates an infeasible location remains
a **200** response with `feasible: false` and rejection reasons. It is not an
HTTP error. CSV submissions continue returning **202** with the job ID; row-level
import errors and asynchronous job failures remain in the job status response.

Use the HTTP status first and the public message/error category as supplementary
information. For 409 on stale recommendations, refresh the recommendations and
select a location again. An expired or already placed batch must not be placed again.
Do not parse server exception messages or assume the frontend always receives JSON
from intermediaries.

## Verification

Run the focused checks from `backend/`:

```shell
mvn -B -ntp -Dtest=ApiExceptionHandlerTest,SecurityIntegrationTest,OpenApiContractTest,PlacementControllerWebIntegrationTest,RecommendationControllerWebIntegrationTest,StockMovementControllerWebIntegrationTest test
```

Then run the full build with Java 25 and an isolated PostgreSQL test database
or Docker:

```shell
mvn -B -ntp clean verify
```

Verify that no database tests are skipped and that the 80% JaCoCo line-coverage gate
passes. The tests exercise business 400/404/409 mapping, validation, malformed JSON,
missing/invalid parameters, 405 and its Allow header, 415, 413, sanitized 500 responses,
Bearer challenges and 401/403 envelopes. The OpenAPI contract test verifies that
all documented 4xx/5xx responses reference the same schema and that the schema
properties match the response records.

See the [API error handling verification evidence](../testing/evidence/api-error-handling/README.md),
[API contract](openapi.yaml), [Getting Started](README.md) and
[Integration Tutorial](integration-tutorial.md). The historical
[API Validation Results](validation-results.md) describe their original test run;
they are not evidence of this updated error contract.

See also [distributed tracing](../architecture/distributed-tracing.md): the request ID and trace ID are separate identifiers; request correlation does not itself constitute trace context. The [release verification](../testing/evidence/final-release/README.md) records the later full Maven regression.
