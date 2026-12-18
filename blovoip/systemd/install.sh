#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
if [ "$(id -u)" -ne 0 ]; then
    echo "Run with sudo." >&2
    exit 1
fi
case "${1:-}" in
    --public) mode=true ;;
    --private) mode=false ;;
    "") mode="" ;;
    *) echo "Usage: sudo sh systemd/install.sh [--public|--private]" >&2; exit 2 ;;
esac
config=/etc/blovoip
envfile=$config/blovoip.env
if [ -z "$mode" ] && [ ! -f "$envfile" ]; then mode=false; fi
if [ "$mode" = false ] && [ ! -f "$config/users.json" ] && [ ! -f users.json ]; then
    echo "Create blovoip/users.json for private mode or specify --public." >&2
    exit 1
fi
getent group blovoip >/dev/null || groupadd --system blovoip
id blovoip >/dev/null 2>&1 || useradd --system --gid blovoip --home-dir /opt/blovoip \
    --no-create-home --shell /usr/sbin/nologin blovoip
install -d -m 0755 /opt/blovoip
install -d -g blovoip -m 0750 "$config"
python3 -m venv /opt/blovoip/venv
/opt/blovoip/venv/bin/python -m pip install -r requirements.txt
install -m 0644 server.py /opt/blovoip/server.py
install -d -m 0755 /opt/blovoip/site
install -m 0644 site/* /opt/blovoip/site/
if [ "$mode" = false ] && [ ! -f "$config/users.json" ]; then
    install -g blovoip -m 0640 users.json "$config/users.json"
fi
if [ ! -f "$envfile" ]; then
    install -m 0600 /dev/null "$envfile"
    printf 'HOST=127.0.0.1\nPORT=8080\n' >"$envfile"
fi
if [ -n "$mode" ]; then
    sed -i '/^[[:space:]]*PUBLIC_MODE=/d' "$envfile"
    printf 'PUBLIC_MODE=%s\n' "$mode" >>"$envfile"
fi
install -m 0644 systemd/blovoip.service /etc/systemd/system/blovoip.service
systemctl daemon-reload
systemctl enable blovoip.service
systemctl restart blovoip.service
systemctl --no-pager status blovoip.service
