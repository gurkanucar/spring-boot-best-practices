#!/usr/bin/env bash
# Configures the local Logto through its Management API. Safe to run again: it updates what exists.
#
#   - SMTP e-mail connector -> the Mailpit container, sign-in experience (e-mail + password)
#   - API resources: mqtt://emqx (MQTT scopes) and the REST API (telemetry and device scopes),
#     both with 24 h access tokens
#   - Roles user (default), admin, mqtt-service and device (both machine-to-machine)
#   - Custom token claims (roles + MQTT acl) from docker/logto/mqtt-claims.js
#   - Applications emqx-web (Traditional), mqtt-service (M2M), api-tester (SPA)
#   Devices are created one by one afterwards: docker/logto/create-device.sh <name>.
#
# Needs: Logto running (docker compose up -d), curl, and in .env a machine-to-machine app with
# the "Logto Management API access" role: LOGTO_M2M_CLIENT_ID / LOGTO_M2M_CLIENT_SECRET.
#
# Optional environment:
#   ENV_FILE              file with the credentials (default .env in the module directory)
#   LOGTO_ENDPOINT        Logto tenant endpoint, Management API base (default http://localhost:3011)
#   LOGTO_TOKEN_ENDPOINT  where the Management API token is requested (default LOGTO_ENDPOINT).
#                         With the seeded "m-default" app of the admin tenant (no console click needed)
#                         this must be the admin endpoint, http://localhost:3012.
#   HTTP_CLIENT_ENV       where the IntelliJ HTTP Client file is written
#                         (default http/http-client.private.env.json)
#   LOGTO_ADMIN_EMAIL     give this existing user the admin role
#
# Usage (from the module directory): bash docker/logto/setup.sh
set -euo pipefail
# Without this, a failing API call inside $(...) would not stop the script: the helper would go on
# and hand back an empty id.
shopt -s inherit_errexit

cd "$(dirname "$0")/../.."
ENV_FILE=${ENV_FILE:-.env}
set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a

LOGTO=${LOGTO_ENDPOINT:-http://localhost:3011}
TOKEN_ENDPOINT=${LOGTO_TOKEN_ENDPOINT:-$LOGTO}
: "${LOGTO_M2M_CLIENT_ID:?set LOGTO_M2M_CLIENT_ID in $ENV_FILE}"
: "${LOGTO_M2M_CLIENT_SECRET:?set LOGTO_M2M_CLIENT_SECRET in $ENV_FILE}"

# Management API token (client credentials). The resource indicator of the default tenant's
# Management API in a self-hosted Logto is https://default.logto.app/api.
token=$(curl -sf -u "$LOGTO_M2M_CLIENT_ID:$LOGTO_M2M_CLIENT_SECRET" \
  -d grant_type=client_credentials -d resource=https://default.logto.app/api -d scope=all \
  "$TOKEN_ENDPOINT/oidc/token" | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p') || true
[ -n "$token" ] || { echo "Could not get a Management API token: check the M2M app and its role" >&2; exit 1; }

api() { # method path [json] -> response body; non-zero with the error body on stderr for HTTP >= 300
  local response status
  response=$(curl -sS -X "$1" "$LOGTO$2" -H "Authorization: Bearer $token" \
    -H "Content-Type: application/json" ${3:+--data-binary "$3"} -w '\n%{http_code}')
  status=${response##*$'\n'}
  response=${response%$'\n'*}
  if [ "$status" -ge 300 ]; then
    echo "Management API $1 $2 failed: HTTP $status $response" >&2
    return 1
  fi
  printf '%s' "$response"
}

# Matching items in JSON lists needs jq; without a local one, the official image is used.
# "command jq" bypasses the wrapper function below (a bare "jq" would call itself forever).
if command -v jq > /dev/null 2>&1; then JQ=(command jq); else JQ=(docker run --rm -i ghcr.io/jqlang/jq:1.7.1); fi
jq() { "${JQ[@]}" "$@"; }

# First secret of an application; an empty value must never end up in .env as "null".
app_secret() { # appId -> secret
  local secret
  secret=$(api GET "/api/applications/$1/secrets" | jq -r '.[0].value // empty')
  [ -n "$secret" ] || { echo "Application $1 has no secret" >&2; return 1; }
  echo "$secret"
}

# --- SMTP connector -------------------------------------------------------------------------------
# Mailpit accepts any credentials (MP_SMTP_AUTH_ACCEPT_ANY); the connector requires some.
smtp_config='{
  "host": "mailpit",
  "port": 1025,
  "auth": {"type": "login", "user": "logto", "pass": "logto"},
  "fromEmail": "Logto <no-reply@example.com>",
  "templates": [
    {"usageType": "Register",       "contentType": "text/plain", "subject": "Your sign-up code",
     "content": "Your verification code is {{code}}. It expires in 10 minutes."},
    {"usageType": "SignIn",         "contentType": "text/plain", "subject": "Your sign-in code",
     "content": "Your sign-in code is {{code}}. It expires in 10 minutes."},
    {"usageType": "ForgotPassword", "contentType": "text/plain", "subject": "Reset your password",
     "content": "Your password reset code is {{code}}. If you did not ask for it, ignore this mail."},
    {"usageType": "Generic",        "contentType": "text/plain", "subject": "Your verification code",
     "content": "Your verification code is {{code}}."}
  ]
}'

# Find the SMTP connector if it is already there (target=smtp); "id" is the first key of each item.
connector_id=$(api GET "/api/connectors?target=smtp" | sed -n 's/^\[{"id":"\([^"]*\)".*/\1/p')

if [ -n "$connector_id" ]; then
  api PATCH "/api/connectors/$connector_id" "{\"config\": $smtp_config}" > /dev/null
  echo "SMTP connector updated ($connector_id)"
else
  api POST /api/connectors "{\"connectorId\": \"simple-mail-transfer-protocol\", \"config\": $smtp_config}" > /dev/null
  echo "SMTP connector created"
fi

# --- Sign-in experience ---------------------------------------------------------------------------
api PATCH /api/sign-in-exp '{
  "signUp": {"identifiers": ["email"], "password": true, "verify": true},
  "signIn": {"methods": [
    {"identifier": "email",    "password": true, "verificationCode": false, "isPasswordPrimary": true},
    {"identifier": "username", "password": true, "verificationCode": false, "isPasswordPrimary": true}
  ]},
  "forgotPasswordMethods": ["EmailVerificationCode"]
}' > /dev/null
echo "Sign-in experience updated: sign up with e-mail, sign in with e-mail or username, reset by e-mail"

# --- API resources -------------------------------------------------------------------------------
# Access tokens of both APIs live 24 h: a device fetches one token a day instead of one an hour,
# which keeps the load on the token endpoint and the growth of Logto's audit log ("logs") low.
# Revocation is the price: a deleted device's token stays valid until it expires.
TOKEN_TTL=86400

# The "created"/"updated" lines go to stderr so $(resource ...) captures only the id.
resource() { # indicator name ttlSeconds -> resource id (creates it when missing, aligns the TTL)
  local found id ttl
  found=$(api GET /api/resources | jq -c --arg i "$1" '[.[] | select(.indicator == $i)][0] // empty')
  if [ -z "$found" ]; then
    id=$(api POST /api/resources "$(jq -n --arg i "$1" --arg n "$2" --argjson t "$3" \
      '{name: $n, indicator: $i, accessTokenTtl: $t}')" | jq -r .id)
    echo "API resource created: $1" >&2
  else
    id=$(jq -r .id <<< "$found")
    ttl=$(jq -r .accessTokenTtl <<< "$found")
    if [ "$ttl" != "$3" ]; then
      api PATCH "/api/resources/$id" "{\"accessTokenTtl\": $3}" > /dev/null
      echo "API resource $1: access token TTL $ttl -> $3 s" >&2
    fi
  fi
  [ -n "$id" ] || { echo "No id for API resource $1" >&2; return 1; }
  echo "$id"
}
scope_id() { # resourceId name description -> scope id (creates the permission when missing)
  local id
  id=$(api GET "/api/resources/$1/scopes" | jq -r --arg n "$2" '.[] | select(.name == $n) | .id')
  if [ -z "$id" ]; then
    id=$(api POST "/api/resources/$1/scopes" "$(jq -n --arg n "$2" --arg d "$3" '{name: $n, description: $d}')" | jq -r .id)
  fi
  [ -n "$id" ] || { echo "No id for scope $2" >&2; return 1; }
  echo "$id"
}
mqtt_res=$(resource mqtt://emqx "MQTT (EMQX)" "$TOKEN_TTL")
rest_res=$(resource http://localhost:8103/api "REST API" "$TOKEN_TTL")
mqtt_own=$(scope_id "$mqtt_res" mqtt:own "Publish and subscribe under users/<own id>/")
mqtt_read=$(scope_id "$mqtt_res" mqtt:telemetry:read "Subscribe to devices/+/telemetry and devices/+/status")
mqtt_cmd=$(scope_id "$mqtt_res" mqtt:commands:write "Publish to devices/+/commands")
mqtt_device=$(scope_id "$mqtt_res" mqtt:device "Publish and subscribe under devices/<own client id>/")
rest_read=$(scope_id "$rest_res" telemetry:read "Read telemetry through the REST API")
rest_pub=$(scope_id "$rest_res" telemetry:publish "Publish telemetry through the REST API")
rest_device=$(scope_id "$rest_res" device "Act as a device through the REST API (own client id only)")
rest_cmd=$(scope_id "$rest_res" commands:write "Send commands to devices through the REST API")

# --- Roles ----------------------------------------------------------------------------------------
ensure_role() { # name type description scopeId... -> id; grants the scopes it does not have yet
  local name=$1 type=$2 description=$3 id missing
  shift 3
  id=$(api GET /api/roles | jq -r --arg n "$name" '.[] | select(.name == $n) | .id')
  if [ -z "$id" ]; then
    id=$(api POST /api/roles "$(jq -n --arg n "$name" --arg t "$type" --arg d "$description" \
      '{name: $n, type: $t, description: $d}')" | jq -r .id)
    echo "Role created: $name" >&2
  fi
  [ -n "$id" ] || { echo "No id for role $name" >&2; return 1; }
  missing=$(api GET "/api/roles/$id/scopes" | jq -c --args '[$ARGS.positional[]] - [.[].id]' "$@")
  if [ "$missing" != "[]" ]; then
    api POST "/api/roles/$id/scopes" "{\"scopeIds\": $missing}" > /dev/null
  fi
  echo "$id"
}
user_role=$(ensure_role user User "Own MQTT topics" "$mqtt_own")
admin_role=$(ensure_role admin User "Own topics, all telemetry, commands" \
  "$mqtt_own" "$mqtt_read" "$mqtt_cmd" "$rest_read" "$rest_pub" "$rest_cmd")
service_role=$(ensure_role mqtt-service MachineToMachine "Backend service: telemetry in, commands out" \
  "$mqtt_read" "$mqtt_cmd" "$rest_read" "$rest_pub" "$rest_cmd")
# create-device.sh looks this role up by name and gives it to every device application.
ensure_role device MachineToMachine "IoT device: own topic subtree, publish its own telemetry" \
  "$mqtt_device" "$rest_device" "$rest_pub" > /dev/null
# Every new sign-up gets "user" (Logto default role); users created earlier keep what they have.
api PATCH "/api/roles/$user_role" '{"isDefault": true}' > /dev/null
echo "Roles: user (default), admin, mqtt-service and device (machine-to-machine)"

# --- Custom token claims: roles + MQTT acl (docker/logto/mqtt-claims.js) --------------------------
script=$(cat docker/logto/mqtt-claims.js)
for type in access-token client-credentials; do
  api PUT "/api/configs/jwt-customizer/$type" "$(jq -n --arg s "$script" '{script: $s}')" > /dev/null
  echo "Custom token claims script set for $type"
done

# --- Applications ---------------------------------------------------------------------------------
app_id() { api GET /api/applications | jq -r --arg n "$1" '.[] | select(.name == $n) | .id'; }

web_id=$(app_id emqx-web)
web_meta='{"redirectUris": ["http://localhost:8103/login/oauth2/code/logto"], "postLogoutRedirectUris": ["http://localhost:8103/"]}'
if [ -z "$web_id" ]; then
  web_id=$(api POST /api/applications "$(jq -n --argjson m "$web_meta" \
    '{name: "emqx-web", type: "Traditional", description: "Sign-in of the Spring Boot app", oidcClientMetadata: $m}')" | jq -r .id)
  echo "Application created: emqx-web ($web_id)"
else
  api PATCH "/api/applications/$web_id" "$(jq -n --argjson m "$web_meta" '{oidcClientMetadata: $m}')" > /dev/null
fi
web_secret=$(app_secret "$web_id")

svc_id=$(app_id mqtt-service)
if [ -z "$svc_id" ]; then
  svc_id=$(api POST /api/applications '{"name": "mqtt-service", "type": "MachineToMachine"}' | jq -r .id)
  echo "Application created: mqtt-service ($svc_id)"
fi
svc_roles=$(api GET "/api/applications/$svc_id/roles")
if ! jq -e --arg r "$service_role" 'any(.[]; .id == $r)' <<< "$svc_roles" > /dev/null; then
  api POST "/api/applications/$svc_id/roles" "{\"roleIds\": [\"$service_role\"]}" > /dev/null
fi
svc_secret=$(app_secret "$svc_id")

# Public client for USER tokens from Postman / the IntelliJ HTTP Client (authorization code + PKCE).
tester_meta='{"redirectUris": ["https://oauth.pstmn.io/v1/callback", "http://localhost:12345/callback"], "postLogoutRedirectUris": []}'
tester_id=$(app_id api-tester)
if [ -z "$tester_id" ]; then
  tester_id=$(api POST /api/applications "$(jq -n --argjson m "$tester_meta" \
    '{name: "api-tester", type: "SPA", description: "Postman / IntelliJ: user tokens", oidcClientMetadata: $m}')" | jq -r .id)
  echo "Application created: api-tester ($tester_id)"
else
  api PATCH "/api/applications/$tester_id" "$(jq -n --argjson m "$tester_meta" '{oidcClientMetadata: $m}')" > /dev/null
fi

# Optional: LOGTO_ADMIN_EMAIL=you@example.com bash docker/logto/setup.sh gives that user the admin role.
if [ -n "${LOGTO_ADMIN_EMAIL:-}" ]; then
  email_query=$(jq -rn --arg e "$LOGTO_ADMIN_EMAIL" '$e | @uri')
  admin_user=$(api GET "/api/users?search=$email_query" \
    | jq -r --arg e "$LOGTO_ADMIN_EMAIL" '.[] | select(.primaryEmail == $e) | .id')
  if [ -z "$admin_user" ]; then
    echo "LOGTO_ADMIN_EMAIL: no user with e-mail $LOGTO_ADMIN_EMAIL (sign up first)" >&2
  else
    admin_roles=$(api GET "/api/users/$admin_user/roles")
    if ! jq -e --arg r "$admin_role" 'any(.[]; .id == $r)' <<< "$admin_roles" > /dev/null; then
      api POST "/api/users/$admin_user/roles" "{\"roleIds\": [\"$admin_role\"]}" > /dev/null
      echo "Assigned admin to $LOGTO_ADMIN_EMAIL (effective in the next token)"
    fi
  fi
fi

# --- Output ---------------------------------------------------------------------------------------
echo
echo "Put this into .env:"
echo "LOGTO_CLIENT_ID=$web_id"
echo "LOGTO_CLIENT_SECRET=$web_secret"
echo "LOGTO_MQTT_SERVICE_CLIENT_ID=$svc_id"
echo "LOGTO_MQTT_SERVICE_CLIENT_SECRET=$svc_secret"

# Git-ignored (client secrets). Everything the IntelliJ HTTP Client needs: the service client, the
# api-tester id, and the OAuth2 block behind {{$auth.token("logto-user")}} (authorization code +
# PKCE, the REST resource sent as "resource" with every request, same mechanism as logto-basic-security).
# An existing file is MERGED, not replaced: the keys written here are updated, every other key (for
# example deviceClientId / deviceClientSecret added by hand, other Security.Auth entries) is kept.
# BEGIN write_http_client_env
write_http_client_env() { # file logto svcId svcSecret testerId resource
  local file=$1 generated merged
  generated=$(jq -n --arg logto "$2" --arg id "$3" --arg secret "$4" --arg tester "$5" --arg resource "$6" '{
    local: {
      serviceClientId: $id,
      serviceClientSecret: $secret,
      testerClientId: $tester,
      Security: {Auth: {"logto-user": {
        "Type": "OAuth2",
        "Grant Type": "Authorization Code",
        "Auth URL": ($logto + "/oidc/auth"),
        "Token URL": ($logto + "/oidc/token"),
        "Client ID": $tester,
        "Redirect URL": "http://localhost:12345/callback",
        "PKCE": true,
        "Scope": "openid profile telemetry:read telemetry:publish commands:write",
        "Custom Request Parameters": {"resource": {"Value": $resource, "Use": "Everywhere"}}
      }}}
    }}')
  mkdir -p "$(dirname "$file")"
  if [ -s "$file" ]; then
    # Objects merge key by key (the right side wins), so unknown keys survive; a file that is not
    # valid JSON stops the script instead of being overwritten.
    merged=$(jq -n --argjson old "$(jq . < "$file")" --argjson new "$generated" '$old * $new') \
      || { echo "$file is not valid JSON: not changed" >&2; return 1; }
  else
    merged=$generated
  fi
  printf '%s\n' "$merged" > "$file"
}
# END write_http_client_env

HTTP_CLIENT_ENV=${HTTP_CLIENT_ENV:-http/http-client.private.env.json}
write_http_client_env "$HTTP_CLIENT_ENV" "$LOGTO" "$svc_id" "$svc_secret" "$tester_id" "http://localhost:8103/api"
echo "Wrote $HTTP_CLIENT_ENV (service client, api-tester OAuth2 config; other keys kept)"
