# Muninn API

A Cloudflare Worker that registers devices, takes signed sessions into D1, and serves the
nightly export. The schemas are in `shared/src/api/schema.ts` and
`shared/src/runs/schema.ts`.

Production runs at the `muninn-api` Worker and debug builds use `muninn-api-staging`,
each with its own database.

## Signing

The app makes an EC P-256 key in the Android keystore once and keeps it. Each request
body is signed with SHA256withECDSA over its exact bytes. The DER signature goes in the
`Muninn-Signature` header, base64-encoded.

Every body carries `signedAt`. The server refuses a signature more than 10 minutes from
its own clock, so sign again on every attempt, retries included.

## Endpoints

`POST /v1/devices` registers the device. The body is `{ androidId, publicKey, signedAt }`,
with `publicKey` as base64 SubjectPublicKeyInfo (`getEncoded()`) and the body signed by
that key. The answer is 201 `{ deviceKey }` for a new device, or 200 for a known Android
ID, whose old key stops working. Register again after a reinstall. The server keeps
only `deviceKey`, a keyed hash of the Android ID.

`POST /v1/sessions` takes a session: `submissionSchema`, with the `Muninn-Device` header
set to the device key, which must match the body's `deviceKey`. The session `id` is a
lowercase UUID. Free-text fields such as `gpu` and `playerVersion` take 1 to 100
characters, with no control or invisible characters and no spaces at either end. The
answer is 201 `{ id, status }`, where status is `accepted` or `held`. Resending a stored id from the same device answers 200 with its current status,
which can also be `hidden`.

The export and moderation endpoints need a bearer token and are called by the `score`
CLI, not the app:

| Endpoint                                  | Token          |
| ----------------------------------------- | -------------- |
| `GET /v1/export/sessions?after=<id>`      | `EXPORT_TOKEN` |
| `GET /v1/export/hidden-devices`           | `EXPORT_TOKEN` |
| `GET /v1/admin/held`                      | `ADMIN_TOKEN`  |
| `POST /v1/admin/sessions/<id>/approve`    | `ADMIN_TOKEN`  |
| `POST /v1/admin/sessions/<id>/hide`       | `ADMIN_TOKEN`  |
| `POST /v1/admin/devices/<pseudonym>/hide` | `ADMIN_TOKEN`  |
| `POST /v1/admin/devices/<pseudonym>/show` | `ADMIN_TOKEN`  |

## Rules

A session is refused with 422 `invalid_session` and a list of issues when:

- its Thor model, console, player, game or driver source isn't in the catalog, the
  player doesn't run the console or render with Vulkan, or a custom driver is used in
  a player that can't load one
- a native port's game isn't the port itself, or an emulator's game is a native port
- it has fewer than two different drivers, or run orders other than 0 to n - 1
- a typed run averages over 120 FPS, its 1% low is above its average, or it averages 0
  FPS without being marked crashed
- a recorded run that didn't crash has frame times that don't strictly increase, a
  first frame after 1 second, a last frame outside 59 to 61 seconds, or an average over
  121.2 FPS (120 plus 1% for timestamp jitter)

A device may send 20 sessions in 24 hours, and one IP address (an IPv6 /64) may register
3 new devices in 24 hours. Bodies are capped at 1,500,000 bytes and runs at 12.

A session is held for the maintainer, not refused, when one of its driver pairs is more
than 3 times, or under a third of, the median for that pair. The median comes from the
other devices' accepted sessions for the same GPU group, console, player and game, one
vote per device, and applies once 3 devices have one.

## Errors

Every error is `{ error, message, issues? }`:

| Code                 | Status | Meaning                                            |
| -------------------- | ------ | -------------------------------------------------- |
| `invalid_json`       | 400    | The body isn't JSON                                |
| `invalid_body`       | 400    | The body doesn't match the schema                  |
| `too_large`          | 413    | The body is over the size cap                      |
| `unknown_device`     | 401    | No device has the `Muninn-Device` key              |
| `bad_signature`      | 401    | The signature doesn't match the device's key       |
| `stale_signature`    | 401    | `signedAt` is over 10 minutes off; check the clock |
| `invalid_session`    | 422    | The session breaks a rule above                    |
| `daily_limit`        | 429    | The device has sent 20 sessions today              |
| `registration_limit` | 429    | The network has registered 3 new devices today     |
| `conflict`           | 409    | Another device already used this session id        |
| `unauthorized`       | 401    | A token endpoint without its token                 |
| `not_found`          | 404    | No such path, session or device                    |
| `method_not_allowed` | 405    | The path takes another method                      |

## Running it

`pnpm --filter @muninn/api dev` runs the Worker locally. It needs the four secrets in
`api/.dev.vars`: `DEVICE_KEY_SECRET`, `IP_HASH_SECRET`, `EXPORT_TOKEN` and `ADMIN_TOKEN`.
`scripts/check-api.sh all` runs the checks.
