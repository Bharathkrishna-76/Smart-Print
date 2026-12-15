#!/usr/bin/env python3
"""
PrintDesk Auto-Config PC Printer Bridge (Windows & macOS/Linux)
- Auto-discovers every printer & xerox machine installed on this computer
- Syncs installed printers straight to your PrintDesk Android app & Web Dashboard
- Automatically downloads APPROVED jobs from Google Drive, prints to the exact
  selected OS printer, updates status to COMPLETED, and deletes temp files.
"""

import base64
import json
import os
import platform
import socket
import subprocess
import tempfile
import time
import requests

CONFIG_FILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "printdesk_config.json")
POLL_SECONDS = 5


def load_or_prompt_config():
    if os.path.exists(CONFIG_FILE):
        with open(CONFIG_FILE, "r", encoding="utf-8") as f:
            cfg = json.load(f)
            if cfg.get("apps_script_url"):
                return cfg["apps_script_url"].strip(), cfg.get("owner_secret", "").strip()

    print("=== First-Time PrintDesk PC Auto-Config ===")
    url = input("Paste your Google Apps Script Web App URL: ").strip()
    secret = input("Paste your Owner Security Secret Key from PrintDesk app: ").strip()
    with open(CONFIG_FILE, "w", encoding="utf-8") as f:
        json.dump({"apps_script_url": url, "owner_secret": secret}, f, indent=2)
    print(f"Saved config to {CONFIG_FILE}")
    return url, secret


def discover_installed_printers():
    host = socket.gethostname()
    printers = []
    if platform.system() == "Windows":
        try:
            import win32print
            default_name = ""
            try:
                default_name = win32print.GetDefaultPrinter()
            except Exception:
                pass
            flags = win32print.PRINTER_ENUM_LOCAL | win32print.PRINTER_ENUM_CONNECTIONS
            for item in win32print.EnumPrinters(flags):
                q = item[2]
                if any(skip in q.lower() for skip in ["onenote", "fax", "xps", "print to pdf"]):
                    continue
                is_color = any(k in q.lower() for k in ["color", "colour", "ecotank", "inkjet", "l805", "l32", "pixma", "deskjet"])
                printers.append({
                    "name": q,
                    "systemQueueName": q,
                    "printerType": "COLOR_LASER" if is_color else "XEROX_COPIER",
                    "supportsColor": is_color,
                    "supportsDuplex": True,
                    "supportedSizes": ["A4", "A3"] if "a3" in q.lower() or "ir" in q.lower() else ["A4"],
                    "online": True,
                    "defaultPrinter": q == default_name,
                    "hostComputer": host,
                })
        except Exception as e:
            print("Windows printer scan note (install pywin32):", e)
    else:
        try:
            out = subprocess.check_output(["lpstat", "-a"], text=True, stderr=subprocess.DEVNULL)
            for idx, line in enumerate(out.splitlines()):
                if not line.strip():
                    continue
                q = line.split()[0]
                is_color = any(k in q.lower() for k in ["color", "colour", "ecotank", "inkjet", "pixma"])
                printers.append({
                    "name": q.replace("_", " "),
                    "systemQueueName": q,
                    "printerType": "COLOR_LASER" if is_color else "XEROX_COPIER",
                    "supportsColor": is_color,
                    "supportsDuplex": True,
                    "supportedSizes": ["A4"],
                    "online": True,
                    "defaultPrinter": idx == 0,
                    "hostComputer": host,
                })
        except Exception as e:
            print("CUPS printer scan note:", e)
    return printers


def push_printers(url, secret, printers):
    if not printers:
        return
    try:
        r = requests.post(
            url,
            json={"action": "syncPrinters", "secret": secret, "printers": printers},
            timeout=20,
        ).json()
        if r.get("ok"):
            print(f"[AUTO-CONFIG] Synced {len(printers)} PC printer(s) to PrintDesk!")
    except Exception as exc:
        print("Printer auto-sync warning:", exc)


def send_to_printer(file_path, printer_name, copies=1, side_mode="SINGLE"):
    print(f" -> Spooling {os.path.basename(file_path)} to '{printer_name}' ({copies}x, {side_mode})")
    if platform.system() == "Windows":
        import win32api
        for _ in range(max(1, int(copies))):
            win32api.ShellExecute(0, "printto", file_path, f'"{printer_name}"', ".", 0)
            time.sleep(2)
    else:
        cmd = ["lp", "-d", printer_name, "-n", str(max(1, int(copies)))]
        if side_mode == "DOUBLE":
            cmd += ["-o", "sides=two-sided-long-edge"]
        cmd.append(file_path)
        subprocess.run(cmd, check=True)


def update_job_status(url, secret, job_id, drive_file_id, status):
    requests.post(
        url,
        json={"action": "updateStatus", "secret": secret, "jobId": job_id, "driveFileId": drive_file_id, "status": status},
        timeout=20,
    )


def poll_loop():
    url, secret = load_or_prompt_config()
    print("=== PrintDesk Auto-Config PC Bridge Active ===")
    printers = discover_installed_printers()
    print("Detected OS Printers:", [p["systemQueueName"] for p in printers])
    push_printers(url, secret, printers)

    tick = 0
    while True:
        try:
            if tick > 0 and tick % 60 == 0:
                push_printers(url, secret, discover_installed_printers())
            tick += 1

            res = requests.get(url, params={"action": "listJobs", "secret": secret}, timeout=20).json()
            if not res.get("ok"):
                print("Auth error:", res.get("error"))
                time.sleep(POLL_SECONDS)
                continue
            for job in res.get("jobs", []):
                if job.get("status") == "APPROVED" and job.get("driveFileId") and job.get("assignedPrinterName"):
                    job_id, drive_id, printer = job["jobId"], job["driveFileId"], job["assignedPrinterName"]
                    print(f"[APPROVED] {job.get('ticketCode')} -> {printer}")
                    update_job_status(url, secret, job_id, drive_id, "PRINTING")
                    dl = requests.get(url, params={"action": "download", "fileId": drive_id, "secret": secret}, timeout=40).json()
                    ext = os.path.splitext(dl.get("fileName", "doc.pdf"))[1] or ".pdf"
                    with tempfile.NamedTemporaryFile(delete=False, suffix=ext) as tmp:
                        tmp.write(base64.b64decode(dl["base64"]))
                        tmp_path = tmp.name
                    try:
                        send_to_printer(tmp_path, printer, job.get("copies", 1), job.get("sideMode", "SINGLE"))
                        update_job_status(url, secret, job_id, drive_id, "COMPLETED")
                        print(f"[COMPLETED] {job.get('ticketCode')}")
                    finally:
                        if os.path.exists(tmp_path):
                            os.remove(tmp_path)
        except Exception as exc:
            print("Bridge poll warning:", exc)
        time.sleep(POLL_SECONDS)


if __name__ == "__main__":
    poll_loop()
