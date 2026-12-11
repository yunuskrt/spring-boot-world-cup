# API Contract

The controllers must match this file. When implementation changes an endpoint, update this file in the same turn (`ai-interaction.md` § Specs Track Reality).

## Conventions

- Base path: `/<prefix>`
- Content type: `application/json`
- Times: ISO-8601 UTC strings

## Error shape

<!-- One JSON shape for every error, e.g.:
{ "code": "INSUFFICIENT_BALANCE", "message": "...", "timestamp": "..." } -->

| Code                | HTTP | When                                         |
| ------------------- | ---- | -------------------------------------------- |
| `VALIDATION_FAILED` | 400  | A body, path or query value fails validation |
| `NOT_FOUND`         | 404  |                                              |

## Endpoints

| #   | Brief name | Method | Path | Request | Response | Errors |
| --- | ---------- | ------ | ---- | ------- | -------- | ------ |
| 1   |            |        |      |         |          |        |

## Shapes

<!-- One table per request/response record: field, type, constraints -->
