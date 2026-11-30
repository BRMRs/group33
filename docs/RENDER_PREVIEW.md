# Render P0 acceptance service

The current cross-network acceptance endpoint is:

```text
https://group33-p0-acceptance.onrender.com
```

It is the only Render origin used by P0 device/cloud acceptance. The older
`group33-pr110-preview` service is suspended by the workspace owner and must not
be used for acceptance. Requests to it return HTTP 503 with
`x-render-routing: suspend-by-user` before reaching the application or
Supabase, so they prove nothing about application or database behavior.

## Build the acceptance APK

Build both the application and its instrumentation APK against the deployed
origin:

```bash
./gradlew :android-app:assembleReleaseAcceptance \
  :android-app:assembleReleaseAcceptanceAndroidTest \
  -PtestBuildType=releaseAcceptance \
  -PserverUrl=https://group33-p0-acceptance.onrender.com
```

For a Debug build, use `-PdebugServerUrl=https://group33-p0-acceptance.onrender.com`.
The origin is compiled into `BuildConfig.SERVER_URL`; changing only the device
network or an already-installed APK cannot fix a stale build-time value.
Reinstall the freshly built APK and instrumentation APK before rerunning the
chain.

## Health preflight

Check the exact origin before starting a device run:

```bash
curl -i https://group33-p0-acceptance.onrender.com/health
```

Expect `HTTP/2 200` and `{"status":"ok","service":"group33-server"}`. An
unauthenticated request to `/api/v1/...` should reach the application and return
`401 UNAUTHENTICATED`, not a Render HTML error page.

A `503` carrying `x-render-routing: suspend-by-user` is a Render workspace
suspension, not an application or Supabase failure. Resume the service in the
Render dashboard (or use a different reviewed deployment) before retrying. A
free instance can also cold-start in about 50-90 seconds; retry once before
declaring it unavailable.

## Runtime

- Render Free Web Service in Singapore, built from the repository `Dockerfile`.
- Deployed from the `feature/16-cloud-acceptance` branch; automatic deploys are
  disabled, so a maintainer deliberately deploys a reviewed revision.
- The P0 chain flags (`PLAN_ENABLED`, `PHOTO_ENABLED`, `OCCURRENCE_ENABLED`,
  `DOSE_GROUP_ENABLED`, `HELP_ENABLED`) and its private Supabase/PostgreSQL
  settings are configured on the service itself. Do not assume the service is
  in-memory or replace its environment with the legacy preview settings.
- No credential is committed to Git. Keep private values in the Render
  environment, never in build arguments, logs, screenshots or this repository.

## Wake and keep-alive

Render spins a free web service down after 15 minutes without inbound traffic.
The container starts a small keep-alive loop when `KEEP_ALIVE_ENABLED=true`.
Every 600 seconds it requests its own public Render URL:

```text
https://group33-p0-acceptance.onrender.com/health
```

The interval is deliberately shorter than 15 minutes. Because the request goes
through the public Render URL, it arrives as inbound traffic and resets the idle
timer. The loop runs in the same container, so it prevents idle spin-down but
cannot wake an instance that Render has already stopped, and it cannot undo an
owner suspension.

For an on-demand wake-up from a developer machine:

```bash
scripts/wake_render_preview.sh https://group33-p0-acceptance.onrender.com
```

## Limitations

- Keeping `/health` active prevents idle spin-down only. Render can still
  restart or replace a free instance.
- A workspace suspension must be resolved in the Render dashboard; application
  changes or APK rebuilds cannot bypass it.
- The 750 free instance hours are shared by all free services in the Render
  workspace. A continuously active service can use almost the full allowance.
- The suspended `group33-pr110-preview` service is legacy and should not be
  resumed for acceptance; it used in-memory business state and instance-local
  photos.
