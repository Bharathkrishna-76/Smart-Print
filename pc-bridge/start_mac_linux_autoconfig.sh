#!/usr/bin/env bash
set -e
echo "===================================================="
echo "  PrintDesk macOS / Linux 1-Click Auto-Config"
echo "===================================================="

if ! command -v python3 >/dev/null 2>&1; then
  echo "Please install Python 3 first (https://www.python.org/downloads/)."
  exit 1
fi

DIR="$HOME/PrintDeskBridge"
mkdir -p "$DIR"
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cp "$SCRIPT_DIR/printdesk_pc_bridge.py" "$DIR/printdesk_pc_bridge.py"

echo "[1/3] Installing requests library..."
python3 -m pip install --quiet --upgrade requests

if [ ! -f "$DIR/printdesk_config.json" ]; then
  read -r -p "Paste your Google Apps Script Web App URL: " SCRIPT_URL
  read -r -p "Paste your Owner Security Secret Key from PrintDesk App: " OWNER_SECRET
  cat > "$DIR/printdesk_config.json" <<EOF
{
  "apps_script_url": "$SCRIPT_URL",
  "owner_secret": "$OWNER_SECRET"
}
EOF
fi

echo "[2/3] Starting PrintDesk Auto-Config PC Bridge (auto-discovering CUPS printers)..."
exec python3 "$DIR/printdesk_pc_bridge.py"
