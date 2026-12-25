# Muninn API

A Cloudflare Worker that registers devices, stores signed sessions in R2 without reading
them, and serves the hourly check and the nightly export. The schemas are in
`shared/src/api/schema.ts` and `shared/src/runs/schema.ts`.

Production runs at the `muninn-api` Worker and debug builds use `muninn-api-staging`.
Each has its own D1 database and R2 bucket (`muninn-sessions` and
`muninn-sessions-staging`).

## Signing

The app makes an EC P-256 key in the Android keystore once and keeps it. Each request
body is signed with SHA256withECDSA over its exact bytes. The DER signature goes in the
`Muninn-Signature` header, base64-encoded.

A registration carries `signedAt`, and the server refuses one more than 10 minutes from
its own clock. A session carries `signedAt` too, checked when the hourly job reads it, so
sign again on every attempt, retries included.

## Endpoints

`POST /v1/devices` registers the device. The body is `{ androidId, publicKey, signedAt }`,
with `publicKey` as base64 SubjectPublicKeyInfo (`getEncoded()`) and the body signed by
that key. The answer is 201 `{ deviceKey }` for a new device, or 200 for a known Android
ID, whose old key stops working. Register again after a reinstall. The server keeps
only `deviceKey`, a keyed hash of the Android ID.

`PUT /v1/sessions/<id>` uploads a session. The body is the session JSON
(`submissionSchema`), gzipped, sent with no `Content-Encoding` header. The signature
covers the gzipped bytes, and `Muninn-Device` holds the device key. The id is the
session's lowercase UUID. The Worker checks the device, the signature and the daily
limit, stores the bytes in R2 unread, and answers 202 `{ id, status: "pending" }`.
Sending a stored id again from the same device answers 200 with its current status.

`GET /v1/sessions/<id>` answers `{ id, status, issues? }`. The status is one of:

- `pending`: stored, waiting for the hourly check
- `accepted`: checked and counted in the scores
- `held`: checked and set aside, because it's far from other devices' results or its app
  isn't in the catalog
- `refused`: broke a rule below; `issues` says which, and the file is deleted
- `hidden`: left out by the maintainer

The hourly check runs `score intake` (see `scoring/`) on sessions at least 5 minutes
old. A session far from other devices' results waits until the maintainer approves or
hides it. One in an app the catalog lacks waits until a catalog player has the app's
package. The next check then gives it that player, and accepts or holds it like any other
session.

The other endpoints take a bearer token and are called by the `score` CLI, not the app:

| Endpoint                                  | Token          |
| ----------------------------------------- | -------------- |
| `GET /v1/intake/pending?after=<id>`       | `INTAKE_TOKEN` |
| `GET /v1/intake/failures`                 | `INTAKE_TOKEN` |
| `GET /v1/intake/sessions/<id>/raw`        | `INTAKE_TOKEN` |
| `POST /v1/intake/sessions/<id>`           | `INTAKE_TOKEN` |
| `GET /v1/export/sessions?after=<id>`      | `EXPORT_TOKEN` |
| `GET /v1/export/hidden-devices`           | `EXPORT_TOKEN` |
| `GET /v1/admin/held`                      | `ADMIN_TOKEN`  |
| `POST /v1/admin/sessions/<id>/approve`    | `ADMIN_TOKEN`  |
| `POST /v1/admin/sessions/<id>/hide`       | `ADMIN_TOKEN`  |
| `POST /v1/admin/devices/<pseudonym>/hide` | `ADMIN_TOKEN`  |
| `POST /v1/admin/devices/<pseudonym>/show` | `ADMIN_TOKEN`  |

The intake list holds pending sessions at least 5 minutes old, 50 a page by id, with
`next` as the cursor. The failures list counts, for each of the last 7 UTC days, the
Worker's own errors and the uploads it refused for the R2 budget. D1 keeps only those
counts, nothing about the requests. The export holds checked sessions only (accepted, held and hidden),
200 a page, as per-run metrics without frame times. Approving a held session, or a hidden
one that was checked, makes it accepted; one hidden before its check goes back to
pending. A session in an app the catalog lacks can't be approved, and a hidden one goes
back to held.

A result is taken for a pending session. It's also taken for a held session in an app the
catalog lacked, when its record names a catalog player and it isn't a refusal.

## Rules

The hourly check refuses a session, with a list of issues, when:

- it isn't gzipped JSON matching the schema, its id or device key isn't the upload's,
  or its `signedAt` is more than 10 minutes from the upload
- its Thor model, console, player, game or driver source isn't in the catalog, the
  player doesn't run the console or render with Vulkan, or a custom driver is used in
  a player that can't load one
- its player is `other` and it has no `app`, or it has an `app` beside a catalog player
- its `app` lists neither `libhook_impl.so` nor `libmain_hook.so`, the libraries that load
  a custom driver
- it has fewer than two different drivers, or run orders other than 0 to n - 1
- a typed run averages over 120 FPS, its 1% low is above its average, or it averages 0
  FPS without being marked crashed
- a recorded run that didn't crash has frame times that don't strictly increase, a
  first frame after 1 second, a last frame outside 59 to 61 seconds, or an average over
  121.2 FPS (120 plus 1% for timestamp jitter)

A device may send 20 sessions in 24 hours, refused ones included, and one network (an IPv4
address, or an IPv6 /64) may register 3 new devices in 24 hours. Each network may also make 30 requests a
minute to the endpoints that take no token (registration, upload and status); past that
the Worker answers 429 `rate_limited` with `Retry-After: 60`. An upload is capped at 1,000,000 bytes
gzipped and 1,500,000 unpacked, and a session at 12 runs.

A session is held for the maintainer, not refused, when one of its driver pairs is more
than 3 times, or under a third of, the median for that pair. The median comes from the
other devices' accepted sessions for the same GPU group, console, player and game, one
vote per device, and applies once 3 devices have one.

A session whose player is `other` is held too. Its `app` has the package name, the app's
label on the phone and the driver libraries Muninn found in it. If a catalog player already
has the package, the session is checked as that player's, unless the player doesn't run the
console or can't load the drivers.

## R2 budget

The Worker keeps R2 inside its free tier: 10 GB stored, 1 million uploads and 10 million
reads a month. `R2_BUDGET_PERCENT` sets this environment's share (80 in production, 10 in
staging). D1 counts each operation before it's made, over the last 31 days, and the bytes
stored. When a call would go past the share, the Worker answers 503 `over_budget` and
never calls R2. A refused session's file is deleted and its bytes freed. Accepted
sessions keep their files, so the stored bytes only grow. Each upload refused for the
budget is counted, and the hourly check fails once one has been refused in the last day.

## Errors

Every error is `{ error, message, issues? }`:

| Code                 | Status | Meaning                                                 |
| -------------------- | ------ | ------------------------------------------------------- |
| `invalid_json`       | 400    | The body isn't JSON                                     |
| `invalid_body`       | 400    | The body doesn't match the schema                       |
| `too_large`          | 413    | The body is over the size cap                           |
| `unknown_device`     | 401    | No device has the `Muninn-Device` key                   |
| `bad_signature`      | 401    | The signature doesn't match the device's key            |
| `stale_signature`    | 401    | A registration's `signedAt` is over 10 minutes off      |
| `daily_limit`        | 429    | The device has sent 20 sessions in 24 hours             |
| `registration_limit` | 429    | The network has registered 3 new devices today          |
| `rate_limited`       | 429    | The network sent over 30 requests in a minute           |
| `conflict`           | 409    | Another device used this id, or its status forbids it   |
| `over_budget`        | 503    | R2's share is used up; keep the session and retry later |
| `unauthorized`       | 401    | A token endpoint without its token                      |
| `not_found`          | 404    | No such path, session or device                         |
| `method_not_allowed` | 405    | The path takes another method                           |
| `internal`           | 500    | Something failed in the Worker; retry later             |

## Running it

`pnpm --filter @muninn/api dev` runs the Worker locally. It needs five secrets in
`api/.dev.vars`: `DEVICE_KEY_SECRET`, `IP_HASH_SECRET`, `EXPORT_TOKEN`, `INTAKE_TOKEN`
and `ADMIN_TOKEN`. `scripts/check-api.sh all` runs the checks.

## Deployed secrets

Each deployed Worker holds the same five secrets as `.dev.vars`. Set them from `api/` with
`pnpm exec wrangler secret put <NAME> --env staging` for `muninn-api-staging`, or without
`--env` for production's `muninn-api`. Staging and production should never share a value.

| Secret              | What it does                                             | Must match                                                                                                               |
| ------------------- | -------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------ |
| `DEVICE_KEY_SECRET` | Keys the hash that turns an Android ID into a device key | Nothing. After a change, a device that registers again gets a new key, and its old and new sessions count as two devices |
| `IP_HASH_SECRET`    | Keys the hash a network is counted under                 | Nothing. A change starts every network's registration count again                                                        |
| `EXPORT_TOKEN`      | The bearer token for `/v1/export/*`                      | `MUNINN_EXPORT_TOKEN` in the GitHub environment of the same name                                                         |
| `INTAKE_TOKEN`      | The bearer token for `/v1/intake/*`                      | `MUNINN_INTAKE_TOKEN` in the GitHub environment of the same name                                                         |
| `ADMIN_TOKEN`       | The bearer token for `/v1/admin/*`                       | No GitHub secret. The maintainer passes it to the moderation commands as `MUNINN_ADMIN_TOKEN`                            |

The `staging` and `production` GitHub environments also hold the variable `MUNINN_API_URL`
and the secret `CLOUDFLARE_API_TOKEN`, which only the jobs deploying to them can read.
`CLOUDFLARE_ACCOUNT_ID` is a repository variable. Release signing reads the four
`MUNINN_KEY*` secrets from a `release` environment that only `v*` tags can deploy to.
