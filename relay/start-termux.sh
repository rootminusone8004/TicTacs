#!/data/data/com.termux/files/usr/bin/bash
# Starts the TicTacs relay and an ngrok tunnel to it, in Termux.
#
#   ./start-termux.sh
#
# You don't need to know your ngrok domain: the first time, the script lets
# ngrok pick your account's address, reads it from ngrok, shows it and
# remembers it in .ngrok-domain for next time.
#
# To use a particular domain instead (also saved for next time):
#   ./start-termux.sh your-name.ngrok-free.app
# To forget the saved one and detect it again:
#   ./start-termux.sh --detect
#
# Stop both with Ctrl+C.
set -e
cd "$(dirname "$0")"

SAVED=.ngrok-domain
PORT="${TICTACS_RELAY_PORT:-8765}"
NGROK="${NGROK:-$(command -v ngrok || echo ./ngrok)}"
PYTHON="$(command -v python || command -v python3)"

DOMAIN="${TICTACS_NGROK_DOMAIN:-}"
if [ "${1:-}" = "--detect" ]; then
    rm -f "$SAVED"
    DOMAIN=""
elif [ -n "${1:-}" ]; then
    DOMAIN="$1"
elif [ -z "$DOMAIN" ] && [ -s "$SAVED" ]; then
    DOMAIN="$(cat "$SAVED")"
fi
# Accept a pasted URL too: keep only the host name.
DOMAIN="${DOMAIN#*://}"
DOMAIN="${DOMAIN%%/*}"

if [ ! -x "$NGROK" ] && ! command -v "$NGROK" >/dev/null; then
    echo "ngrok not found. Put it in this folder or on PATH, or run: NGROK=/path/to/ngrok $0" >&2
    exit 1
fi

# An ngrok left over from an earlier run can hold your domain, so this one fails.
if command -v pgrep >/dev/null && pgrep -x ngrok >/dev/null; then
    echo "Note: another ngrok is already running (pid $(pgrep -x ngrok | tr '\n' ' '))." >&2
    echo "      If this fails, stop it with: pkill -x ngrok" >&2
fi

# Keep running with the screen off.
command -v termux-wake-lock >/dev/null && termux-wake-lock || true

"$PYTHON" tictacs_relay.py --port "$PORT" &
RELAY=$!
NGROK_PID=""
cleanup() {
    set +e
    [ -n "$NGROK_PID" ] && kill "$NGROK_PID" 2>/dev/null
    kill "$RELAY" 2>/dev/null
    command -v termux-wake-unlock >/dev/null && termux-wake-unlock
    return 0
}
trap cleanup EXIT
trap 'exit 130' INT TERM

ARGS=(http "$PORT" --log=stdout)
[ -n "$DOMAIN" ] && ARGS+=(--url="https://$DOMAIN")

# ngrok needs /etc/resolv.conf, which Termux lacks; proot supplies Termux's own.
if [ ! -e /etc/resolv.conf ] && command -v proot >/dev/null; then
    proot -b "$PREFIX/etc/resolv.conf:/etc/resolv.conf" "$NGROK" "${ARGS[@]}" > ngrok.log 2>&1 &
else
    "$NGROK" "${ARGS[@]}" > ngrok.log 2>&1 &
fi
NGROK_PID=$!

# Read the public address from this ngrok's own log ("started tunnel ... url=https://...").
# Not from its status page on port 4040: that could belong to another ngrok still running.
FOUND="$("$PYTHON" - "$NGROK_PID" <<'EOF'
import os, re, sys, time
pid = int(sys.argv[1])
deadline = time.time() + 30
while time.time() < deadline:
    try:
        log = open("ngrok.log", encoding="utf-8", errors="replace").read()
    except OSError:
        log = ""
    m = re.search(r'msg="started tunnel".*?url=https://([^\s"]+)', log)
    if m:
        print(m.group(1).rstrip("/"))
        sys.exit(0)
    if re.search(r"ERR_NGROK_\d+", log):
        sys.exit(1)  # ngrok refused; its log says why
    try:
        os.kill(pid, 0)
    except OSError:
        sys.exit(1)  # ngrok stopped
    time.sleep(0.5)
sys.exit(1)
EOF
)" || true

if [ -z "$FOUND" ]; then
    echo "ngrok did not come up. Its log:" >&2
    tail -n 20 ngrok.log >&2
    echo >&2
    if grep -q "ERR_NGROK_334\|already online" ngrok.log; then
        echo "Your domain is still in use by an earlier ngrok. Stop it with: pkill -x ngrok" >&2
        echo "(or close the Termux session it runs in), then run $0 again." >&2
    else
        echo "Common fixes: run '$NGROK config add-authtoken YOUR_AUTHTOKEN' once," >&2
        echo "or check the domain (see https://dashboard.ngrok.com/domains), or run '$0 --detect'." >&2
    fi
    exit 1
fi

echo "$FOUND" > "$SAVED"
echo
echo "================================================================"
echo " Relay is online."
echo " In TicTacs, use this relay address:  $FOUND"
echo " (saved in $SAVED; next time just run ./start-termux.sh)"
echo "================================================================"
case "$FOUND" in
    *.ngrok-free.app|*.ngrok-free.dev|*.ngrok.app|*.ngrok.dev|*.ngrok.io) ;;
    *) echo " Note: this looks like a custom domain." ;;
esac
echo " Press Ctrl+C to stop."
echo

# Show ngrok's log and stay up while ngrok runs.
tail -n +1 -f ngrok.log --pid="$NGROK_PID" 2>/dev/null || wait "$NGROK_PID"
