#!/usr/bin/env bash
# Executed as an isolated unprivileged user in a network namespace with loopback only.
set -euo pipefail
cd /tmp/vl-official-reference
mkdir -p "$XDG_DATA_HOME" "$XDG_RUNTIME_DIR" output/reference
chmod 700 "$XDG_RUNTIME_DIR"
printf 'APP_STARTING\n' > output/status.txt
chmod +x VoiceChange.AppImage
./VoiceChange.AppImage --appimage-extract >/tmp/vl-official-reference/extract.log 2>&1
pulseaudio --start --exit-idle-time=-1 >/dev/null 2>&1 || true
# No real microphone, no credentials. No network except loopback.
./squashfs-root/AppRun > app-private.log 2>&1 &
APP_PID=$!
trap 'kill "$APP_PID" 2>/dev/null || true' EXIT
if ! /usr/bin/python3 enable-api.py; then
  printf 'BLOCKED_VISIBLE_API_SETTINGS\n' > output/status.txt
  exit 1
fi
printf 'CAPTURING_REFERENCE\n' > output/status.txt
set +e
timeout 720 "$NODE_BIN" capture.mjs dry.f32 local output/reference
CAPTURE=$?
/usr/bin/python3 compare.py output/reference local output/comparison.json
COMPARE=$?
set -e
if [ "$CAPTURE" != 0 ] || [ "$COMPARE" != 0 ]; then
  printf 'INCOMPLETE_REFERENCE_CAPTURE\n' > output/status.txt
  exit 1
fi
printf 'ORIGINAL_DESKTOP_REFERENCE_CAPTURED_NOT_FULL_CATALOGUE_PARITY\n' > output/status.txt
