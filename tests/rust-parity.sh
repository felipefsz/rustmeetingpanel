#!/usr/bin/env bash
# Terminal parity checks for the Rust backend (contract smoke test).
set -u
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TMP="$(mktemp -d)"; mkdir -p "$TMP/storage"
cp "$ROOT/storage/state.json" "$TMP/storage/" 2>/dev/null || echo '{}' > "$TMP/storage/state.json"
ln -s "$ROOT/src" "$TMP/src"
PORT=19401
MEETINGPANEL_ROOT="$TMP" MEETINGPANEL_PORT=$PORT timeout 30 "$ROOT/rust/target/debug/meetingpanel" >/dev/null 2>&1 &
sleep 1
fail=0
check() { # name expected_substring curl_args...
  local name="$1" want="$2"; shift 2
  local got; got="$(curl -s "$@")"
  if [[ "$got" == *"$want"* ]]; then echo "ok   $name"; else echo "FAIL $name: $got"; fail=1; fi
}
check health '"appId":"meetingpanel"' localhost:$PORT/api/health
check state '"revision"' localhost:$PORT/api/state
check timer-set '"durationSeconds":60' -X POST localhost:$PORT/api/timer -d '{"action":"setDuration","value":60}'
check timer-bad 'Ação de temporizador inválida' -X POST localhost:$PORT/api/timer -d '{"action":"x"}'
check notification '"ok":true' -X POST localhost:$PORT/api/notification -d '{"message":"teste"}'
check speaker '"activeSpeakerIndices":[1]' -X POST localhost:$PORT/api/speaker -d '{"index":1}'
check video-state '"serverNow"' localhost:$PORT/api/video/state
check video-err 'noVideoSelected' -X POST localhost:$PORT/api/video -d '{"action":"pause"}'
check notfound '"code":"notFound"' localhost:$PORT/api/xyz
check method405 'methodNotAllowed' -X DELETE localhost:$PORT/api/timer
check panel '<title' localhost:$PORT/panel.html
check action-cover '"mode":"cover"' -X POST localhost:$PORT/api/action -d '{"action":"cover"}'
check meeting-type '"meetingMode":"weekend"' -X POST localhost:$PORT/api/meeting-type -d '{"mode":"weekend"}'
check timer-start '"status":"running"' -X POST localhost:$PORT/api/timer -d '{"action":"start"}'
sleep 2
tick="$(curl -s localhost:$PORT/api/state)"
if echo "$tick" | grep -qE '"remainingSeconds":5[789]'; then echo "ok   timer-tick"; else echo "FAIL timer-tick"; fail=1; fi
printf '\x89PNG\r\n\x1a\n' > "$TMP/test.png"
check upload-png '"type":"image"' -X POST localhost:$PORT/api/media/upload -H 'X-Filename: test.png' --data-binary @"$TMP/test.png"
check upload-bad 'não corresponde' -X POST localhost:$PORT/api/media/upload -H 'X-Filename: test.png' -d 'notapng'
check media-reconcile '"ok":true' -X POST localhost:$PORT/api/media -d '{"action":"reconcile"}'
check calendar '"memorialDate"' localhost:$PORT/api/calendar
check languages '"ok":true' localhost:$PORT/api/languages
check sources-status '"ok":true' localhost:$PORT/api/sources/status
check catalog-status '"ok":true' localhost:$PORT/api/catalog/status
check app-status '"version"' localhost:$PORT/api/app/status
check remote '<title' localhost:$PORT/remote.html
check pair '<title' localhost:$PORT/pair
check robots 'Disallow' localhost:$PORT/robots.txt
check icon-png 'PNG' localhost:$PORT/icons/icon-192.png
check update-csrf 'csrfRejected' -X POST localhost:$PORT/api/update/apply -H 'Origin: https://evil.example' -d '{}'
check obs-password-csrf 'csrfRejected' -X POST localhost:$PORT/api/obs/password -H 'Origin: https://evil.example' -H 'Content-Type: application/json' -d '{"password":"x"}'
check pair-token-lan-off 'lanDisabled' -X POST localhost:$PORT/api/pair/token -d '{"role":"view"}'
exit $fail
