# Spring Boot + EMQX + Logto: one token for people, services and IoT devices

[EMQX](https://www.emqx.com) is an MQTT broker, [Logto](https://logto.io) an open-source identity
provider. This example secures **MQTT and a REST API with the same kind of credential**: a Logto
access token (JWT). Three kinds of callers, one token type:

| Caller | Identity in Logto | How it gets a token | Uses it for |
|---|---|---|---|
| A person (browser, mobile app, SPA) | user | authorization code (+ PKCE for apps) | the REST API, MQTT over WebSocket |
| A backend service (this application's own MQTT connection, other services) | machine-to-machine application | `client_credentials` | the REST API, MQTT |
| An IoT device (ESP32) | machine-to-machine application, one per device | `client_credentials` | MQTT, the REST API |

- **EMQX** checks the token itself (one JWT authenticator, Logto's public keys): no callback into the
  application, no device table, no application database. The topic permissions are in the token
  (an `acl` claim that a Logto script builds from the token's scopes).
- **The REST API** (`/api/**`) is an OAuth2 resource server; every caller is a Spring Security
  `Authentication` with authorities from the token's scopes (`SCOPE_...`) and roles (`ROLE_...`), so
  the same `@PreAuthorize` expressions work for all three.
- **Devices are Logto applications.** `docker/logto/create-device.sh` creates one; its client id
  is the device id everywhere (MQTT username and client id, `devices/<client id>/...` topics).

Spring Boot 4.1.1, Spring Security 7.1, Java 25, Logto 1.43, EMQX 5.8.7, PostgreSQL 17 (Logto's
database only), Eclipse Paho MQTT v5 client, Testcontainers.

## Run

```bash
docker compose up -d        # Logto, PostgreSQL, EMQX, Mailpit; the first start seeds Logto's database
# set up Logto once (below), then:
cp .env.example .env        # fill in LOGTO_M2M_CLIENT_ID / LOGTO_M2M_CLIENT_SECRET (see below)
bash docker/logto/setup.sh  # creates resources, roles, applications; prints the .env values
# copy the printed LOGTO_CLIENT_ID, LOGTO_CLIENT_SECRET, LOGTO_MQTT_SERVICE_CLIENT_ID,
# LOGTO_MQTT_SERVICE_CLIENT_SECRET into .env
./mvnw spring-boot:run      # port 8103
```

Logto's first start runs the database seed before it listens (the compose healthcheck allows for
it), and EMQX starts only once Logto is healthy (see "Notes and limits").

| | URL |
|---|---|
| This app (demo page) | http://localhost:8103 |
| Logto admin console | http://localhost:3012: **open this one** to set Logto up |
| Logto OIDC endpoint | `http://localhost:3011` (issuer `http://localhost:3011/oidc`): for applications, not a page to open |
| EMQX MQTT | `localhost:1884` (container port 1883) |
| EMQX MQTT over WebSocket | `ws://localhost:8084/mqtt` |
| EMQX dashboard | http://localhost:18083 (`admin` / `public`) |
| PostgreSQL | `localhost:5437`, for Logto only (user `postgres` / `postgres`) |
| Mailpit | SMTP `localhost:1027`, web UI http://localhost:8027: every mail Logto sends |

The ports are bound to `127.0.0.1` and differ from the sibling modules in this repository, so that
they can run side by side. `docker compose down -v` deletes the Logto configuration below.

## Set up Logto (once)

Console route (the console steps below were not exercised by the authors: the live verification
bootstrapped through the seeded `m-default` application, described after the list):

1. Open http://localhost:3012 and create the admin account.
2. **Applications -> Create application -> Machine-to-machine**, e.g. `setup-script`, and assign
   it the **Logto Management API access** role (the Management API has no anonymous access).
3. Put its credentials into `.env` as `LOGTO_M2M_CLIENT_ID` and `LOGTO_M2M_CLIENT_SECRET`. Only
   `setup.sh`, `create-device.sh` and `delete-device.sh` use them.
4. `bash docker/logto/setup.sh`. Safe to run again: it updates what exists.

Without a console click: a self-hosted Logto seeds a Management API application `m-default` in its
admin tenant. Its secret is in the database (`select secret from applications where id='m-default'`,
an operator step), and its token is requested at the **admin** endpoint:
`LOGTO_M2M_CLIENT_ID=m-default` and `LOGTO_TOKEN_ENDPOINT=http://localhost:3012`. This is what was
used to verify the scripts; the Management API itself is still called at `http://localhost:3011`.

What `setup.sh` creates:

- an **SMTP connector** pointing at Mailpit and the sign-in experience: sign up with e-mail +
  password (verified by a code you read at http://localhost:8027), sign in with e-mail or username;
- two **API resources**, both with **24 h access tokens**: `mqtt://emqx` (what EMQX checks) and
  `http://localhost:8103/api` (what the REST API checks), with their scopes (table below);
- the **roles** and the **custom token claims script** `docker/logto/mqtt-claims.js` (roles + MQTT
  `acl`) for user tokens and for client-credentials tokens;
- the **applications** `emqx-web` (Traditional web: the demo page's sign-in), `mqtt-service`
  (machine-to-machine: this application's own MQTT identity) and `api-tester` (SPA, public: user
  tokens from Postman or the IntelliJ HTTP Client);
- the git-ignored `http/http-client.private.env.json` for `http/api.http`: `serviceClientId`,
  `serviceClientSecret`, `testerClientId` and the OAuth2 block `Security.Auth."logto-user"` (authorization
  code + PKCE with `api-tester`, redirect `http://localhost:12345/callback`, the REST resource sent as
  `resource`) behind `{{$auth.token("logto-user")}}`. When the file exists, `setup.sh` **merges**: it
  updates those keys and keeps every other key, for example the `deviceClientId` /
  `deviceClientSecret` you added by hand, so running it again is safe.

It prints the four values for `.env` and `Wrote http/http-client.private.env.json`. Environment
overrides: `ENV_FILE` (credentials file, default `.env`), `LOGTO_ENDPOINT`, `LOGTO_TOKEN_ENDPOINT`,
`HTTP_CLIENT_ENV` (where the HTTP Client file is written), `LOGTO_ADMIN_EMAIL` (gives that existing
user the `admin` role: sign up first, then run the script). Matching items in the Management API's
JSON lists needs `jq`; without a local one the script runs the `ghcr.io/jqlang/jq` image through
Docker. On Windows run the scripts from Git Bash; `.gitattributes` pins `*.sh` to LF, because a
CRLF checkout breaks them.

### Roles and scopes

| Role | Type | Scopes (resource) |
|---|---|---|
| `user` (default for sign-ups) | user | `mqtt:own` (MQTT) |
| `admin` | user | `mqtt:own`, `mqtt:telemetry:read`, `mqtt:commands:write` (MQTT); `telemetry:read`, `telemetry:publish`, `commands:write` (REST) |
| `mqtt-service` | machine-to-machine | `mqtt:telemetry:read`, `mqtt:commands:write` (MQTT); `telemetry:read`, `telemetry:publish`, `commands:write` (REST) |
| `device` | machine-to-machine | `mqtt:device` (MQTT); `device`, `telemetry:publish` (REST) |

Logto puts into the token only the scopes the request names **and** the caller's roles grant, and
drops the rest silently: a device that asks for `mqtt:device mqtt:telemetry:read` gets a token with
`mqtt:device` only, status 200, no error.

## Topics and who may do what

| Who | May publish | May subscribe |
|---|---|---|
| a user (`mqtt:own`) | `users/<sub>/#` | `users/<sub>/#` |
| a device (`mqtt:device`) | `devices/<client id>/#` | `devices/<client id>/#` |
| a service / admin (`mqtt:telemetry:read`) | | `devices/+/telemetry`, `devices/+/status` |
| a service / admin (`mqtt:commands:write`) | `devices/+/commands` | |

Device topics: `devices/<id>/telemetry` (the device publishes), `devices/<id>/status` (`online` /
`offline`, retained), `devices/<id>/commands` (the service publishes, the device subscribes).
Anything else is denied: the `acl` claim ends with `deny all #`, and `authorization.no_match = deny`
in `docker/emqx/emqx.conf` is the second lock. EMQX also requires the MQTT username to equal the
token's `sub` and the token's `aud` to be `mqtt://emqx`.

## How the callers connect

```text
Browser page (users)                      Mobile app / SPA (users)
  GET /mqtt/token                           Logto SDK, authorization code + PKCE, two tokens:
   -> 302 /oauth2/authorization/logto         resource http://localhost:8103/api  -> REST calls
   -> Logto sign-in, code -> app (session)    resource mqtt://emqx                -> MQTT password
   <- {token, username, url}                MQTT: username = sub, password = MQTT token
  MQTT over WebSocket (ws://localhost:8084/mqtt): username = sub, password = token

ESP32 (device)                            This application (service)
  POST Logto /oidc/token                    POST Logto /oidc/token  (mqtt-service, client_credentials)
   Basic client_id:client_secret             scope mqtt:telemetry:read mqtt:commands:write
   grant_type=client_credentials             MQTT: username = its client id, password = token
   resource=mqtt://emqx scope=mqtt:device    subscribes devices/+/telemetry, devices/+/status
  MQTT: username = client id,                publishes devices/<id>/commands
        password = token                     reconnects with a NEW token when EMQX closes the
  publishes devices/<client id>/...          connection at token expiry (and retries with backoff)
```

- **Browser page** (`/`): "Sign in with Logto" is an OIDC authorization code login; the request
  also names the `mqtt://emqx` resource, so the access token Logto issues is a JWT for EMQX with the
  user's `acl`. `GET /mqtt/token` hands it to the page, which connects over WebSocket and may use
  `users/<sub>/#`. The token is not refreshed (a refresh request names no resource); when it
  expires the broker closes the connection and the page asks to sign in again (one click).
- The page itself fetches `/mqtt/token` with `redirect: 'manual'`; when the user is not signed in it
  gets the redirect (not followed) and shows a "Sign in with Logto" link to
  `/oauth2/authorization/logto`, which starts the chain drawn above.
- **Mobile / SPA**: a user token for the REST API and a second one for MQTT come from two token
  requests with different `resource` values; a token is only valid for the audience it was issued for.
- **Device**: see the ESP32 guide below.
- **Service**: `MqttServiceTokenProvider` + `MqttConnection`. The application starts even when EMQX
  or Logto are not up yet (it retries with a growing delay); `app.mqtt.enabled=false` switches the
  connection off.

## The REST API: one `@PreAuthorize` vocabulary

`/api/**` accepts only `Authorization: Bearer <Logto access token>` for the audience
`http://localhost:8103/api` (an RFC 9068 `at+jwt` token from the issuer; a token for another API,
e.g. the MQTT one, is refused). Not signed in is a plain 401, never a redirect; the API has no HTTP
Basic scheme. Authorities: every scope becomes `SCOPE_<scope>`, the `roles` claim (users only)
becomes `ROLE_<NAME>`.

| Endpoint (`/api/demo/...`) | Rule | Who gets in |
|---|---|---|
| `GET /admin-only` | `hasRole('ADMIN')` | admin users |
| `GET /device-only` | `hasAuthority('SCOPE_device')` | devices |
| `GET /user-or-device` | `hasRole('USER') or hasAuthority('SCOPE_device')` | users with role `user`, devices |
| `POST /publish` | `hasAuthority('SCOPE_telemetry:publish')` | a scope: devices, services and admins |
| `GET /devices/{deviceId}/own` | `hasAuthority('SCOPE_device') and #deviceId == authentication.name` | a device, for its own id only |
| `GET /records/{id}` | `hasRole('ADMIN') or @recordAccess.isOwner(#id, authentication)` | admin, or the record's owner (rule in a bean) |
| `GET /records/{id}/checked` | `@PostAuthorize("returnObject.ownerName == authentication.name")` on a service method | the owner, checked after loading |
| `GET /records` | `@PreAuthorize("hasAnyRole('ADMIN','USER')")` on the service method | users with role `user` or `admin` |

| Endpoint (`/api/mqtt/...`) | Rule |
|---|---|
| `GET /messages` | `hasRole('ADMIN') or hasAuthority('SCOPE_telemetry:read')`: the telemetry messages the application received (a bounded buffer, `app.mqtt.message-buffer-size`) |
| `GET /devices/status` | the same rule: `[{clientId, online, changedAt}]` |
| `POST /commands/{deviceId}` | `hasRole('ADMIN') or hasAuthority('SCOPE_commands:write')` (a device's token has no such scope); body `{"payload": "..."}`; 202, or 503 when the application's MQTT connection is down |

`http/api.http` (IntelliJ HTTP Client, environment `local`) runs the device and service cases (a
device token is refused on `commands`: 403) and has two requests for a signed-in user. That IntelliJ
user flow (`{{$auth.token("logto-user")}}`, the block `setup.sh` writes) was **not exercised by the
authors**; it mirrors the mechanism of `logto-basic-security`, where it is used. The claims script has its own test:
`docker run --rm -v "$PWD/docker/logto:/w" -w /w node:22-alpine node mqtt-claims.test.js`.

## Devices: create, use, delete

```bash
bash docker/logto/create-device.sh greenhouse-1 > greenhouse-1.device-secret.env   # stdout: client_id=... client_secret=...
bash docker/logto/delete-device.sh <client id>
```

`create-device.sh` creates a machine-to-machine application with the `device` role. Its stdout
carries only `client_id=...` and `client_secret=...` (safe to redirect into a file for flashing; `*.env` is git-ignored, still keep such a file out of version control and delete it after flashing);
the instructions and a warning (the secret is as sensitive as a password) go to stderr. It refuses a
name that already exists (Logto itself allows duplicate names). It needs the same `.env` and
overrides as `setup.sh`, and `setup.sh` must have run first (it creates the role).

`delete-device.sh` deletes that application, and refuses anything that is not a machine-to-machine
application with the `device` role (so a typo cannot delete `emqx-web` or `mqtt-service`). **A
deleted device's current token stays valid until it expires**, see "Notes and limits"; the script
prints the EMQX calls that cut the device off at once.

### ESP32 guide

1. **Token.** `POST <logto>/oidc/token` with HTTP Basic authentication (client id : client secret)
   and `grant_type=client_credentials&resource=mqtt://emqx&scope=mqtt:device`. Over **HTTPS** in a
   real deployment: the device needs TLS and the CA that signed Logto's certificate (this example
   runs over plain HTTP locally). The answer has `expires_in` 86400. Persist the token across reboots (for example in NVS flash,
   with its expiry time) and fetch a new one only when it is close to expiry: a device that boots
   often must not ask Logto for a token every time.
2. **Cache and refresh.** Keep the token for its 24 h and fetch the next one shortly before it
   expires, at a **random time** (jitter). A fleet that restarts together after a power cut must not
   stampede Logto: one Logto instance served about 250 token requests per second in the spike
   (below). 10,000 devices fetching once a day is about 0.1 requests per second; all 10,000 asking in
   the same second is a queue of about 40 seconds.
3. **Connect.** MQTT username = client id, password = the token, MQTT client id = client id;
   keepalive 15 to 30 seconds. When the broker closes the connection at expiry, reconnect with a
   fresh token (a new CONNECT with the old password is refused).
4. **Status.** Register a Last Will on `devices/<id>/status` (retained, QoS 1, payload `offline`)
   and publish a retained `online` there after connecting. With PubSubClient (Arduino):

   ```cpp
   // NOT TESTED on hardware: a sketch of the calls, adapt it to your board and library version.
   // CLIENT_ID and TOKEN as above. PubSubClient's default packet buffer is 256 bytes, but the
   // CONNECT packet carries the token (a Logto ES384 JWT with the acl claim is about 1 KB), so
   // without a bigger buffer connect() fails without a useful error.
   mqtt.setBufferSize(2048);
   // The connection below is plain MQTT (the example's EMQX only exposes 1884 and WebSocket 8084).
   // In production use TLS on this leg too (mqtts, a WiFiClientSecure with the broker's CA):
   // the token is a bearer credential and travels in the CONNECT packet.
   String statusTopic = String("devices/") + CLIENT_ID + "/status";
   if (mqtt.connect(CLIENT_ID, CLIENT_ID, TOKEN, statusTopic.c_str(), 1, true, "offline")) {
     mqtt.publish(statusTopic.c_str(), "online", true);                       // retained
     mqtt.subscribe((String("devices/") + CLIENT_ID + "/commands").c_str());
   }
   ```

   Other client libraries have the same limit under another name (esp-mqtt: `buffer.size` and
   `buffer.out_size` in its configuration): size the buffers for a token of about 1 KB.

   The application keeps the last announced status per device: `GET /api/mqtt/devices/status`.
5. **Per-device business logic** goes into Spring event listeners, not into the MQTT code:
   `DeviceStatusChangedEvent(clientId, online, at)` and `DeviceTelemetryEvent(clientId, payload, at)`
   are published for every status change and every telemetry message; look the device up by
   `clientId` (Logto's client id). `ExampleDeviceListener` shows it with `@EventListener` and
   `@Async`: events are published on the MQTT client's own thread, so a listener that blocks (a
   database call, an HTTP request) must run `@Async`.

### Try MQTT by hand

Get a device token (request 3 in `http/api.http`, or `curl -u <client id>:<secret> -d
grant_type=client_credentials -d resource=mqtt://emqx -d scope=mqtt:device
http://localhost:3011/oidc/token`), then with Mosquitto (from a container `host.docker.internal` is
the host; the broker's MQTT port is 1884):

```bash
mosquitto_pub -h host.docker.internal -p 1884 -V mqttv5 -i <client id> -u <client id> -P <token> \
  -t devices/<client id>/telemetry -m '{"t":21}' -q 1
```

This is plain MQTT on localhost; in production the token must not travel unencrypted, use TLS.

What was observed against a real EMQX and Logto with such a device: its own subtree is accepted;
another device's topic or `users/...` gets PUBACK reason code **135** (not authorized) and nothing
is delivered; a password that is not a JWT gets CONNACK **135**; a token whose `sub` differs from
the username, or a token for the wrong audience (the REST API's), gets CONNACK **134** (bad user
name or password). A refused subscription is logged by EMQX (`authorization_permission_denied`).

## Tests

```bash
./mvnw verify      # Docker must be running: the EMQX integration test starts a container
```

- Unit and slice tests (no Logto, no EMQX): `ApiSecurityTest` (the API accepts only a Logto JWT:
  401 without credentials, a Basic header is just a 401, device and admin scopes), `ApiJwtDecoderTest`
  (a stub Logto: a correct token is accepted; wrong audience, wrong issuer, `typ: JWT` and an
  expired token are refused; a failed first discovery is retried), `LogtoJwtAuthenticationConverterTest`,
  `DemoControllerTest` (the `@PreAuthorize` cases above), `MqttApiController*Test`,
  `MqttTokenControllerTest`, `DeviceMessageRouterTest`, `DeviceStatusTrackerTest`, `MessageBufferTest`,
  `MqttConnection*Test` (reconnect with a new token, backoff, one pending attempt),
  `MqttServiceTokenProvider*Test`, `MqttConfigWiringTest`.
- `ApplicationContextSmokeTest`: the whole application on a random port with
  `app.mqtt.enabled=false` (no Logto, EMQX or database): the start page is 200, `/api/demo/admin-only`
  is 401, `/mqtt/token` redirects to `/oauth2/authorization/logto`.
- `EmqxIntegrationTest` (Testcontainers): a real EMQX with the real `docker/emqx/emqx.conf` (only
  the JWKS address points at a fake Logto in the test) and tokens signed by a test key: own topics
  allowed and everything else refused, a token without `acl` connects but can do nothing, a wrong
  audience, an expired token, a username different from `sub` and a non-JWT password are refused at
  CONNECT, a service reads telemetry and status and sends commands, a device reaches only its own
  subtree and cannot pose as another, a dropped device ends up offline (Last Will), and the broker
  closes the connection after the token expires.
- The scripts and the claims were also verified live against a real Logto and EMQX (device
  creation and deletion, the token contents, the MQTT results above); that was a manual procedure,
  not an automated test.

## Notes and limits

- **Revocation takes up to 24 h.** The token lifetime is 24 h for **all** tokens of the two
  resources, users' too, and EMQX checks only the signature and the claims. A deleted device can
  keep using its token until it expires (verified live: after the application was deleted, its old
  token still connected and published, while Logto refused a new token request). To cut a device off
  at once, also kick and ban its client id in EMQX: `DELETE /api/v5/clients/<id>` and
  `POST /api/v5/banned` with `{"as": "clientid", "who": "<id>"}` (`delete-device.sh` prints both;
  they were not run in the verification).
- **The one operational cost: Logto's audit log.** Logto writes one row per issued token into its
  `logs` table (two with the claims script), and no cleanup job for it was found (a search of the
  source and the database, not a proof). Measured on one machine and extrapolated linearly: about
  0.2 GB per day at 240,000 tokens per day (10,000 devices fetching a token every hour), about
  0.5 GB per day with the claims script. That is why the lifetime is 24 h (one token per device per
  day): plan a retention job for the `logs` table (for example a scheduled delete of old rows, or
  partitioning).
- **Scale spike** (a throwaway Logto 1.43 + PostgreSQL on one Windows / Docker Desktop machine, no
  EMQX, no Redis): creating 10,000 machine-to-machine applications through the Management API took
  79 s with no errors (three requests per device: create, assign the role, read the secret, because
  Logto 1.43 does not return the secret on creation); listing and searching stayed at about 7 to
  15 ms; the token endpoint served about 250 to 265 requests per second (p50 about 10 ms when
  sequential, unchanged from 10 to 10,000 applications); the claims script cost 12 to 17 percent of
  that throughput. Not tested: Linux, several Logto replicas, Redis, real disks.
- **Logto Cloud prices machine-to-machine applications**; this design assumes a self-hosted Logto.
- **EMQX needs a ready Logto.** EMQX loads the JWKS at boot and then every 300 s
  (`refresh_interval`). When Logto is not up yet, every MQTT login fails for those five minutes (seen
  live: the first valid login came about 302 s after EMQX started). The compose file gives Logto a
  healthcheck on its JWKS and starts EMQX only when it is healthy.
- **The device id is Logto's random client id** (it is in every topic); the human name lives in the
  application's name in Logto.
- **Client takeover.** A client that connects with another client's MQTT client id takes that
  connection over (EMQX client takeover). The token already forces the username to equal its own
  `sub`, but not the MQTT client id: a production setup would also check the client id (for example
  with a `verify_claims` entry or an authorization rule).
- **The device status is a hint.** It is what the device last announced (or what the broker
  published from its Last Will), not a security decision; a retained `online` can outlive an EMQX
  crash. The status is kept in memory and refilled from the retained messages after a restart.
- **The page's token is not refreshed.** Signing in again is one click.
- **Not covered:** webhooks into an application user table (see `logto-basic-security`), X.509
  device certificates, token revocation lists, TLS (everything here is plain HTTP and MQTT on
  localhost), EMQX clustering.
