package com.example.data

import com.example.data.model.ShopConfig
import com.example.data.model.ShopPrinter

/**
 * Generates a 100% free, auto-configured deployment kit using:
 * 1. GitHub Pages with Segmented Theme Switcher & Zero-Edit URL Auto-Config
 * 2. Google Drive + Apps Script with Owner Secret auth, PC Printer Auto-Discovery & 24h Auto-Delete
 * 3. Windows/macOS Auto-Config PC Printer Bridge (auto-registers installed printers + prints approved jobs)
 * 4. One-Click Windows Auto-Installer (.bat) that installs Python deps, enables Windows Startup & runs bridge
 * 5. GitHub Actions CI/CD workflow (Pages deploy + Security scan + Release APK builder)
 */
object FreeKitGenerator {

    fun generateAppsScriptCode(config: ShopConfig): String {
        val hours = config.autoDeleteHours.coerceIn(1L, 168L)
        val secret = config.bridgeSecret.ifBlank { "CHANGE_ME_OWNER_SECRET" }
        return """
/**
 * PrintDesk Auto-Configured Free Cloud Backend — Google Drive + ${hours}h Auto-Deletion
 * Hosted 100% free on script.google.com
 *
 * ONE-TIME SETUP (2 minutes):
 * 1. Open https://script.google.com -> New Project -> Paste this file as Code.gs
 * 2. Run setupAutoDeleteTrigger() ONCE to activate hourly ${hours}-hour automatic cleanup.
 * 3. Click Deploy -> New deployment -> Web App -> Execute as: Me, Access: Anyone -> Copy URL.
 * 4. Paste that Web App URL into PrintDesk Android App (Free Kit tab) -> Save.
 */

const FOLDER_NAME = 'PrintDesk_Queue';
const RETENTION_HOURS = $hours;
const OWNER_SECRET = '$secret';
const MAX_UPLOAD_BYTES = 25 * 1024 * 1024;
const JOBS_KEY = 'PRINTDESK_JOBS_JSON';
const PRINTERS_KEY = 'PRINTDESK_PRINTERS_JSON';

function getOrCreateFolder_() {
  const it = DriveApp.getFoldersByName(FOLDER_NAME);
  return it.hasNext() ? it.next() : DriveApp.createFolder(FOLDER_NAME);
}

function loadJson_(key) {
  const raw = PropertiesService.getScriptProperties().getProperty(key);
  if (!raw) return [];
  try { return JSON.parse(raw); } catch (e) { return []; }
}

function saveJson_(key, value) {
  PropertiesService.getScriptProperties().setProperty(key, JSON.stringify(value));
}

function isOwnerAuthorized_(providedSecret) {
  if (!OWNER_SECRET || OWNER_SECRET === 'CHANGE_ME_OWNER_SECRET') return true;
  return String(providedSecret || '') === String(OWNER_SECRET);
}

function jsonOut_(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}

function doGet(e) {
  const params = (e && e.parameter) || {};
  const action = params.action || 'listJobs';
  if (!isOwnerAuthorized_(params.secret)) {
    return jsonOut_({ ok: false, error: 'Unauthorized: invalid owner bridge secret' });
  }
  const purgedCount = deleteExpiredDocuments();

  if (action === 'download' && params.fileId) {
    const file = DriveApp.getFileById(params.fileId);
    const bytes = file.getBlob().getBytes();
    return jsonOut_({
      ok: true,
      fileName: file.getName(),
      mimeType: file.getMimeType(),
      base64: Utilities.base64Encode(bytes)
    });
  }

  return jsonOut_({
    ok: true,
    purgedCount: purgedCount,
    jobs: loadJson_(JOBS_KEY),
    printers: loadJson_(PRINTERS_KEY)
  });
}

function doPost(e) {
  const data = JSON.parse(e.postData.contents || '{}');
  const action = data.action || 'uploadJob';
  let jobs = loadJson_(JOBS_KEY);

  if (action === 'uploadJob') {
    const decoded = Utilities.base64Decode(data.base64Data || '');
    if (decoded.length === 0 || decoded.length > MAX_UPLOAD_BYTES) {
      return jsonOut_({ ok: false, error: 'File must be between 1 byte and 25 MB' });
    }
    const folder = getOrCreateFolder_();
    const mime = data.fileMimeType || 'application/pdf';
    const cleanName = String(data.fileName || 'Document.pdf').replace(/[<>:"/\\|?*]/g, '_').substring(0, 120);
    const blob = Utilities.newBlob(decoded, mime, cleanName);
    const file = folder.createFile(blob);
    file.setSharing(DriveApp.Access.PRIVATE, DriveApp.Permission.NONE);

    const now = Date.now();
    const expiresAtMillis = now + RETENTION_HOURS * 3600 * 1000;
    const ticket = data.ticketCode || ('PD-' + Math.floor(1000 + Math.random() * 9000));
    const job = {
      jobId: 'qr_' + file.getId().substring(0, 16),
      ticketCode: ticket,
      customerName: String(data.customerName || 'Walk-in Customer').substring(0, 80),
      customerPhone: String(data.customerPhone || '').substring(0, 30),
      fileName: file.getName(),
      fileMimeType: mime,
      fileSizeBytes: decoded.length,
      fileSource: 'QR_DRIVE',
      fileUrl: file.getUrl(),
      driveFileId: file.getId(),
      pageCount: Math.max(1, Math.min(5000, Number(data.pageCount || 1))),
      copies: Math.max(1, Math.min(500, Number(data.copies || 1))),
      colorMode: data.colorMode === 'COLOR' ? 'COLOR' : 'BW',
      paperSize: ['A4', 'A3', 'LETTER', 'LEGAL'].indexOf(data.paperSize) >= 0 ? data.paperSize : 'A4',
      sideMode: data.sideMode === 'DOUBLE' ? 'DOUBLE' : 'SINGLE',
      orientation: data.orientation === 'LANDSCAPE' ? 'LANDSCAPE' : 'PORTRAIT',
      pageRange: String(data.pageRange || 'All').substring(0, 60),
      bindingNeeded: Boolean(data.bindingNeeded),
      laminationNeeded: Boolean(data.laminationNeeded),
      notes: String(data.notes || '').substring(0, 500),
      estimatedPrice: Math.max(0, Number(data.estimatedPrice || 0)),
      status: 'PENDING',
      assignedPrinterId: '',
      assignedPrinterName: '',
      expiresAtMillis: expiresAtMillis,
      createdAtMillis: now
    };
    jobs.unshift(job);
    saveJson_(JOBS_KEY, jobs);
    return jsonOut_({ ok: true, ticketCode: job.ticketCode, expiresAtMillis: job.expiresAtMillis });
  }

  if (!isOwnerAuthorized_(data.secret)) {
    return jsonOut_({ ok: false, error: 'Unauthorized: owner bridge secret required' });
  }

  if (action === 'syncPrinters' && Array.isArray(data.printers)) {
    saveJson_(PRINTERS_KEY, data.printers.slice(0, 25));
    return jsonOut_({ ok: true, count: data.printers.length });
  }

  if (action === 'approveJob' || action === 'updateStatus') {
    jobs = jobs.map(function(j) {
      if (j.jobId === data.jobId || (data.driveFileId && j.driveFileId === data.driveFileId)) {
        j.status = data.status || 'APPROVED';
        if (data.assignedPrinterName) j.assignedPrinterName = data.assignedPrinterName;
      }
      return j;
    });
    saveJson_(JOBS_KEY, jobs);
    return jsonOut_({ ok: true });
  }

  if (action === 'purgeExpired') {
    return jsonOut_({ ok: true, purgedCount: deleteExpiredDocuments() });
  }

  return jsonOut_({ ok: false, error: 'Unknown action' });
}

function deleteExpiredDocuments() {
  const cutoff = Date.now() - RETENTION_HOURS * 3600 * 1000;
  const folder = getOrCreateFolder_();
  const files = folder.getFiles();
  let purged = 0;

  while (files.hasNext()) {
    const file = files.next();
    if (file.getDateCreated().getTime() < cutoff) {
      file.setTrashed(true);
      purged++;
    }
  }

  const jobs = loadJson_(JOBS_KEY);
  const active = jobs.filter(function(j) { return (j.expiresAtMillis || 0) > Date.now(); });
  if (active.length !== jobs.length) saveJson_(JOBS_KEY, active);
  return purged;
}

function setupAutoDeleteTrigger() {
  ScriptApp.getProjectTriggers().forEach(function(t) {
    if (t.getHandlerFunction() === 'deleteExpiredDocuments') ScriptApp.deleteTrigger(t);
  });
  ScriptApp.newTrigger('deleteExpiredDocuments').timeBased().everyHours(1).create();
}
""".trimIndent()
    }

    fun generateGitHubPortalHtml(config: ShopConfig, printers: List<ShopPrinter>): String {
        val scriptUrl = config.appsScriptUrl.ifBlank { "" }
        val escapedShopName = config.shopName.replace("\"", "&quot;")
        val escapedAddress = config.shopAddress.replace("\"", "&quot;")
        val printerListJs = printers.joinToString(",") { p ->
            "\"${p.systemQueueName.replace("\"", "")}\""
        }

        return """
<!DOCTYPE html>
<html lang="en" data-theme="paper">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <meta http-equiv="Content-Security-Policy" content="default-src 'self' 'unsafe-inline' https://script.google.com https://script.googleusercontent.com; img-src 'self' data:;" />
  <title>$escapedShopName — Smart QR Print Portal</title>
  <style>
    :root, [data-theme="paper"] {
      --bg:#F8F6F1; --card:#FFFFFF; --surface2:#EEEAE0; --ink:#14171F; --muted:#5A6270;
      --hero:#0C1D37; --hero-ink:#FFFFFF; --accent:#1D63DC; --accent-soft:#DCE8FF;
      --coral:#E04F2F; --green:#0D8A5E; --border:#DDD6C9; --shadow:0 6px 20px rgba(12,29,55,.06);
    }
    [data-theme="dark"] {
      --bg:#0E1117; --card:#171C26; --surface2:#212836; --ink:#F1F3F7; --muted:#9BA5B8;
      --hero:#131B2E; --hero-ink:#FFFFFF; --accent:#74A8FF; --accent-soft:#153166;
      --coral:#FF866B; --green:#4ADEA7; --border:#2D3748; --shadow:0 8px 24px rgba(0,0,0,.35);
    }
    [data-theme="contrast"] {
      --bg:#FFFFFF; --card:#FFFFFF; --surface2:#F2F2F2; --ink:#000000; --muted:#222222;
      --hero:#000000; --hero-ink:#FFFFFF; --accent:#0037B3; --accent-soft:#E0EBFF;
      --coral:#C42500; --green:#006644; --border:#000000; --shadow:none;
    }
    * { box-sizing:border-box; font-family:system-ui,-apple-system,Segoe UI,sans-serif; }
    body { margin:0; background:var(--bg); color:var(--ink); padding:16px; transition:background .2s,color .2s; }
    .wrap { max-width:720px; margin:0 auto; }
    .topbar { display:flex; justify-content:space-between; align-items:center; gap:10px; flex-wrap:wrap; margin-bottom:12px; }
    .seg-control { display:inline-flex; background:var(--surface2); border:1px solid var(--border); border-radius:999px; padding:3px; gap:2px; }
    .seg-btn { border:none; background:transparent; color:var(--muted); padding:7px 13px; border-radius:999px; font-size:12px; font-weight:700; cursor:pointer; transition:.18s; }
    .seg-btn.active { background:var(--card); color:var(--ink); box-shadow:0 1px 4px rgba(0,0,0,.14); }
    .hero { background:var(--hero); color:var(--hero-ink); padding:22px; border-radius:20px; margin-bottom:14px; }
    .hero h1 { margin:0 0 6px; font-size:23px; letter-spacing:-.3px; }
    .hero p { margin:0; opacity:.85; font-size:13px; }
    .seg-tabs { display:grid; grid-template-columns:repeat(3,1fr); background:var(--surface2); border:1px solid var(--border); border-radius:14px; padding:4px; gap:4px; margin-bottom:14px; }
    .seg-tab { border:none; background:transparent; color:var(--muted); padding:10px 8px; border-radius:10px; font-weight:700; font-size:13px; cursor:pointer; }
    .seg-tab.active { background:var(--accent); color:#fff; }
    .card { background:var(--card); border:1px solid var(--border); border-radius:18px; padding:18px; margin-bottom:14px; box-shadow:var(--shadow); }
    label { display:block; font-size:11px; font-weight:800; color:var(--muted); margin:11px 0 5px; text-transform:uppercase; letter-spacing:.4px; }
    input, select { width:100%; padding:11px 12px; border:1px solid var(--border); border-radius:11px; font-size:15px; background:var(--bg); color:var(--ink); }
    .grid { display:grid; grid-template-columns:1fr 1fr; gap:10px; }
    .price-box { background:var(--accent-soft); border:1px solid var(--border); border-radius:14px; padding:14px; margin-top:14px; display:flex; justify-content:space-between; align-items:center; }
    .price-val { font-size:28px; font-weight:800; color:var(--accent); }
    .btn { width:100%; padding:14px; border:none; border-radius:12px; background:var(--accent); color:#fff; font-size:15px; font-weight:700; cursor:pointer; margin-top:14px; }
    .btn-green { background:var(--green); }
    .badge { display:inline-block; padding:4px 9px; border-radius:99px; font-size:11px; font-weight:700; background:var(--surface2); color:var(--ink); }
    .job-row { border:1px solid var(--border); border-radius:13px; padding:12px; margin-bottom:10px; background:var(--bg); }
    .hidden { display:none; }
  </style>
</head>
<body>
<div class="wrap">
  <div class="topbar">
    <span class="badge">PrintDesk · Auto-Configured Portal</span>
    <div class="seg-control" role="radiogroup" aria-label="Theme Switcher">
      <button class="seg-btn active" onclick="setTheme('paper', this)">Paper</button>
      <button class="seg-btn" onclick="setTheme('dark', this)">Studio Dark</button>
      <button class="seg-btn" onclick="setTheme('contrast', this)">Xerox Hi-Con</button>
    </div>
  </div>

  <div class="hero">
    <h1 id="shopTitle">$escapedShopName</h1>
    <p>$escapedAddress · Private Google Drive Vault · Auto-deletes in ${config.autoDeleteHours}h</p>
  </div>

  <div class="seg-tabs">
    <button class="seg-tab active" onclick="switchTab('customer', this)">Upload &amp; Quote</button>
    <button class="seg-tab" onclick="switchTab('owner', this)">Owner PC Desk</button>
    <button class="seg-tab" onclick="switchTab('rates', this)">Rates &amp; Privacy</button>
  </div>

  <div id="customerTab" class="card">
    <label>Document (PDF, DOCX, JPG, PNG · Max 25 MB)</label>
    <input type="file" id="fileInput" accept=".pdf,.doc,.docx,.png,.jpg,.jpeg" />
    <div class="grid">
      <div><label>Your Name</label><input id="custName" placeholder="e.g. Rahul" maxlength="80" /></div>
      <div><label>Phone (Optional)</label><input id="custPhone" placeholder="Mobile" maxlength="30" /></div>
    </div>
    <div class="grid">
      <div><label>Color Mode</label><select id="colorMode" onchange="updatePrice()"><option value="BW">Black &amp; White</option><option value="COLOR">Full Color</option></select></div>
      <div><label>Paper Size</label><select id="paperSize" onchange="updatePrice()"><option value="A4">A4</option><option value="A3">A3</option><option value="LEGAL">Legal</option><option value="LETTER">Letter</option></select></div>
    </div>
    <div class="grid">
      <div><label>Sides</label><select id="sideMode" onchange="updatePrice()"><option value="SINGLE">Single-Sided</option><option value="DOUBLE">Both Sides (Duplex)</option></select></div>
      <div><label>Orientation</label><select id="orientation"><option value="PORTRAIT">Portrait</option><option value="LANDSCAPE">Landscape</option></select></div>
    </div>
    <div class="grid">
      <div><label>Pages</label><input id="pages" type="number" min="1" max="5000" value="1" oninput="updatePrice()" /></div>
      <div><label>Copies</label><input id="copies" type="number" min="1" max="500" value="1" oninput="updatePrice()" /></div>
    </div>
    <div class="grid" style="margin-top:8px;">
      <label><input type="checkbox" id="binding" onchange="updatePrice()" style="width:auto;" /> Spiral Binding (+${config.currencySymbol}${config.bindingFee})</label>
      <label><input type="checkbox" id="lamination" onchange="updatePrice()" style="width:auto;" /> Lamination (+${config.currencySymbol}${config.laminationFee})</label>
    </div>
    <label>Notes / Page Range</label>
    <input id="notes" placeholder="e.g. Pages 1-10, staple top-left" maxlength="500" />
    <div class="price-box">
      <div><strong>Estimated Total</strong><div style="font-size:12px;color:var(--muted);">Pay at counter · Auto-deletes in ${config.autoDeleteHours}h</div></div>
      <div class="price-val" id="priceDisplay">${config.currencySymbol}0</div>
    </div>
    <button class="btn" id="submitBtn" onclick="submitJob()">Upload Securely to Counter</button>
    <div id="statusMsg" style="margin-top:12px;font-weight:700;"></div>
  </div>

  <div id="ownerTab" class="card hidden">
    <label>Owner Bridge Secret Key (Stored in session only)</label>
    <div style="display:flex;gap:8px;margin-bottom:12px;">
      <input id="ownerSecret" type="password" placeholder="Enter your PrintDesk Bridge Secret" />
      <button onclick="loadOwnerJobs()" class="btn" style="width:auto;margin:0;padding:10px 16px;">Unlock &amp; Load</button>
    </div>
    <div id="ownerJobsList" style="color:var(--muted);">Enter your owner bridge secret and click Unlock &amp; Load. PC printers auto-populate from your PC bridge.</div>
  </div>

  <div id="ratesTab" class="card hidden">
    <h3 style="margin-top:0;">Transparent Shop Rate Card</h3>
    <p>B&amp;W Single: <strong>${config.currencySymbol}${config.bwSingleRate}/pg</strong> · B&amp;W Duplex: <strong>${config.currencySymbol}${config.bwDuplexRate}/sheet</strong></p>
    <p>Color Single: <strong>${config.currencySymbol}${config.colorSingleRate}/pg</strong> · Color Duplex: <strong>${config.currencySymbol}${config.colorDuplexRate}/sheet</strong></p>
    <p>A3 Size Multiplier: <strong>${config.a3Multiplier}x</strong> · Binding: <strong>${config.currencySymbol}${config.bindingFee}</strong> · Lamination: <strong>${config.currencySymbol}${config.laminationFee}</strong></p>
    <hr style="border:none;border-top:1px solid var(--border);margin:14px 0;" />
    <h3 style="margin-top:0;">Privacy &amp; ${config.autoDeleteHours}-Hour Auto-Delete Guarantee</h3>
    <p style="color:var(--muted);font-size:14px;">Files are uploaded over HTTPS into the shop owner's private Google Drive vault and automatically deleted after ${config.autoDeleteHours} hours.</p>
  </div>
</div>

<script>
const URL_PARAMS = new URLSearchParams(window.location.search);
const SCRIPT_URL = URL_PARAMS.get('api') || "$scriptUrl";
const CURRENCY = URL_PARAMS.get('curr') || "${config.currencySymbol}";
if (URL_PARAMS.get('shop')) document.getElementById('shopTitle').textContent = URL_PARAMS.get('shop');
const RATES = {
  bwSingle: ${config.bwSingleRate}, bwDuplex: ${config.bwDuplexRate},
  colorSingle: ${config.colorSingleRate}, colorDuplex: ${config.colorDuplexRate},
  a3Mult: ${config.a3Multiplier}, binding: ${config.bindingFee}, lamination: ${config.laminationFee}
};
let PRINTERS = [$printerListJs];

function setTheme(mode, btn) {
  document.documentElement.setAttribute('data-theme', mode);
  localStorage.setItem('printdesk_theme', mode);
  document.querySelectorAll('.seg-btn').forEach(b => b.classList.remove('active'));
  btn.classList.add('active');
}
(function initTheme() {
  const saved = localStorage.getItem('printdesk_theme');
  if (saved) {
    document.documentElement.setAttribute('data-theme', saved);
    document.querySelectorAll('.seg-btn').forEach(b => {
      b.classList.toggle('active', b.getAttribute('onclick').includes("'" + saved + "'"));
    });
  }
})();

function switchTab(name, btn) {
  document.querySelectorAll('.seg-tab').forEach(t => t.classList.remove('active'));
  btn.classList.add('active');
  ['customer','owner','rates'].forEach(id => {
    document.getElementById(id + 'Tab').classList.toggle('hidden', id !== name);
  });
}

function calcTotal() {
  const pages = Math.max(1, parseInt(document.getElementById('pages').value || '1', 10));
  const copies = Math.max(1, parseInt(document.getElementById('copies').value || '1', 10));
  const color = document.getElementById('colorMode').value === 'COLOR';
  const duplex = document.getElementById('sideMode').value === 'DOUBLE';
  const sizeMult = document.getElementById('paperSize').value === 'A3' ? RATES.a3Mult : 1;
  let perCopy = 0;
  if (duplex && pages > 1) {
    perCopy = (Math.floor(pages / 2) * (color ? RATES.colorDuplex : RATES.bwDuplex) + (pages % 2) * (color ? RATES.colorSingle : RATES.bwSingle)) * sizeMult;
  } else {
    perCopy = pages * (color ? RATES.colorSingle : RATES.bwSingle) * sizeMult;
  }
  const extra = (document.getElementById('binding').checked ? RATES.binding : 0) + (document.getElementById('lamination').checked ? RATES.lamination : 0);
  return Math.round((perCopy + extra) * copies * 100) / 100;
}
function updatePrice() { document.getElementById('priceDisplay').textContent = CURRENCY + calcTotal(); }
updatePrice();

async function submitJob() {
  if (!SCRIPT_URL || !SCRIPT_URL.startsWith('https://')) {
    alert('Portal not linked yet: scan the QR generated from PrintDesk after adding your Google Apps Script URL.');
    return;
  }
  const fileEl = document.getElementById('fileInput');
  if (!fileEl.files.length) { alert('Please select a document first.'); return; }
  const file = fileEl.files[0];
  if (file.size > 25 * 1024 * 1024) { alert('File exceeds 25 MB limit.'); return; }
  const btn = document.getElementById('submitBtn');
  btn.disabled = true; btn.textContent = 'Uploading to Shop Counter...';
  const reader = new FileReader();
  reader.onload = async () => {
    try {
      const res = await fetch(SCRIPT_URL, {
        method: 'POST',
        body: JSON.stringify({
          action: 'uploadJob',
          customerName: document.getElementById('custName').value || 'Walk-in Customer',
          customerPhone: document.getElementById('custPhone').value || '',
          fileName: file.name, fileMimeType: file.type || 'application/pdf',
          base64Data: reader.result.split(',')[1],
          pageCount: parseInt(document.getElementById('pages').value || '1', 10),
          copies: parseInt(document.getElementById('copies').value || '1', 10),
          colorMode: document.getElementById('colorMode').value,
          paperSize: document.getElementById('paperSize').value,
          sideMode: document.getElementById('sideMode').value,
          orientation: document.getElementById('orientation').value,
          bindingNeeded: document.getElementById('binding').checked,
          laminationNeeded: document.getElementById('lamination').checked,
          notes: document.getElementById('notes').value || '',
          estimatedPrice: calcTotal()
        })
      });
      const out = await res.json();
      if (!out.ok) throw new Error(out.error || 'Upload rejected');
      document.getElementById('statusMsg').innerHTML = 'Sent! Pickup Token: <span style="color:var(--green);">' + out.ticketCode + '</span> · Auto-deletes in ${config.autoDeleteHours}h.';
    } catch (err) {
      document.getElementById('statusMsg').textContent = 'Upload failed: ' + err.message;
    } finally {
      btn.disabled = false; btn.textContent = 'Upload Securely to Counter';
    }
  };
  reader.readAsDataURL(file);
}

async function loadOwnerJobs() {
  const secret = document.getElementById('ownerSecret').value.trim();
  const list = document.getElementById('ownerJobsList');
  list.textContent = 'Loading secured queue & auto-discovered PC printers...';
  try {
    const res = await fetch(SCRIPT_URL + '?action=listJobs&secret=' + encodeURIComponent(secret));
    const data = await res.json();
    if (!data.ok) throw new Error(data.error || 'Unauthorized');
    if (Array.isArray(data.printers) && data.printers.length) {
      PRINTERS = data.printers.map(p => p.systemQueueName);
    }
    if (!data.jobs || !data.jobs.length) { list.textContent = 'Queue is clear. (' + PRINTERS.length + ' PC printers online)'; return; }
    const availPrinters = PRINTERS.length ? PRINTERS : ['Default_PC_Printer'];
    list.innerHTML = data.jobs.map(j => {
      const opts = availPrinters.map(p => '<option value="' + p + '">' + p + '</option>').join('');
      return '<div class="job-row">' +
        '<div><strong>' + j.ticketCode + ' · ' + j.fileName + '</strong> <span class="badge">' + j.status + '</span></div>' +
        '<div style="font-size:13px;color:var(--muted);margin:4px 0;">' + j.customerName + ' · ' + j.colorMode + ' · ' + j.paperSize + ' · ' + j.sideMode + ' · ' + j.copies + 'x · ' + CURRENCY + j.estimatedPrice + '</div>' +
        '<div style="display:flex;gap:8px;margin-top:8px;">' +
          '<select id="pr_' + j.jobId + '" style="flex:1;">' + opts + '</select>' +
          '<button class="btn btn-green" style="width:auto;margin:0;padding:8px 14px;" onclick="approveJob(\'' + j.jobId + '\',\'' + j.driveFileId + '\')">Approve &amp; Print</button>' +
        '</div></div>';
    }).join('');
  } catch (err) {
    list.textContent = 'Access denied or error: ' + err.message;
  }
}

async function approveJob(jobId, driveFileId) {
  const secret = document.getElementById('ownerSecret').value.trim();
  const printer = document.getElementById('pr_' + jobId).value;
  await fetch(SCRIPT_URL, {
    method: 'POST',
    body: JSON.stringify({ action: 'approveJob', secret, jobId, driveFileId, status: 'APPROVED', assignedPrinterName: printer })
  });
  alert('Approved for ' + printer + '! PC Bridge will print automatically.');
  loadOwnerJobs();
}
</script>
</body>
</html>
""".trimIndent()
    }

    fun generatePcBridgeScript(config: ShopConfig, printers: List<ShopPrinter>): String {
        val scriptUrl = config.appsScriptUrl.ifBlank { "PASTE_YOUR_GOOGLE_APPS_SCRIPT_WEB_APP_URL_HERE" }
        val secret = config.bridgeSecret.ifBlank { "CHANGE_ME_OWNER_SECRET" }
        return """
#!/usr/bin/env python3
\"\"\"
PrintDesk Auto-Config PC Printer Bridge (Windows & macOS/Linux)
1. Automatically discovers EVERY installed printer & xerox machine on this PC
2. Auto-registers them to your PrintDesk Android app & Owner Web Dashboard
3. Polls for APPROVED print jobs, downloads from private Google Drive, prints
   directly to the selected printer, marks COMPLETED, and deletes temp files.
\"\"\"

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
DEFAULT_URL = "$scriptUrl"
DEFAULT_SECRET = "$secret"
POLL_SECONDS = 5


def load_config():
    if os.path.exists(CONFIG_FILE):
        try:
            with open(CONFIG_FILE, "r", encoding="utf-8") as f:
                cfg = json.load(f)
                if cfg.get("apps_script_url"):
                    return cfg["apps_script_url"], cfg.get("owner_secret", DEFAULT_SECRET)
        except Exception:
            pass
    return DEFAULT_URL, DEFAULT_SECRET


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
            print(f"[AUTO-CONFIG] Synced {len(printers)} installed PC printer(s) to PrintDesk cloud!")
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
    url, secret = load_config()
    print("=== PrintDesk Auto-Config PC Bridge ===")
    printers = discover_installed_printers()
    print("Auto-detected OS Printers:", [p["systemQueueName"] for p in printers])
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
""".trimIndent()
    }

    fun generateWindowsAutoconfigBat(config: ShopConfig): String {
        val scriptUrl = config.appsScriptUrl.ifBlank { "PASTE_YOUR_GOOGLE_APPS_SCRIPT_WEB_APP_URL_HERE" }
        val secret = config.bridgeSecret.ifBlank { "CHANGE_ME_OWNER_SECRET" }
        val qq = "\"\""
        return """
@echo off
title PrintDesk Windows Auto-Config Installer
echo ====================================================
echo   PrintDesk 1-Click Windows Auto-Config ^& Startup
echo ====================================================
echo.

where python >nul 2>nul
if %errorlevel% neq 0 (
  echo [!] Python 3 not found. Opening python.org download page...
  start https://www.python.org/downloads/windows/
  echo Install Python 3 (check "Add Python to PATH"), then double-click this file again.
  pause
  exit /b 1
)

set "DIR=%USERPROFILE%\PrintDeskBridge"
if not exist "%DIR%" mkdir "%DIR%"

echo [1/4] Installing required print bridge libraries (requests, pywin32)...
python -m pip install --quiet --upgrade requests pywin32

echo [2/4] Writing pre-configured PrintDesk settings...
(
echo {
echo   "apps_script_url": "$scriptUrl",
echo   "owner_secret": "$secret"
echo }
) > "%DIR%\printdesk_config.json"

if exist "%~dp0printdesk_pc_bridge.py" (
  copy /Y "%~dp0printdesk_pc_bridge.py" "%DIR%\printdesk_pc_bridge.py" >nul
)

echo [3/4] Registering automatic startup on Windows boot...
set "STARTUP=%APPDATA%\Microsoft\Windows\Start Menu\Programs\Startup\PrintDesk_AutoStart.vbs"
(
echo Set WshShell = CreateObject("WScript.Shell"^)
echo WshShell.Run "pythonw $qq%DIR%\printdesk_pc_bridge.py$qq", 0, False
) > "%STARTUP%"

echo [4/4] Starting PrintDesk PC Bridge (Auto-discovering all installed printers)...
python "%DIR%\printdesk_pc_bridge.py"
pause
""".trimIndent()
    }

    fun generateGitHubWorkflowYaml(config: ShopConfig): String {
        val repoHint = config.githubRepo.ifBlank { "YOUR_USERNAME/printdesk" }
        return """
# Already bundled at .github/workflows/printdesk-ci-release.yml (Repo: $repoHint)
name: PrintDesk CI, Security, Pages & APK Release

on:
  push:
    branches: [ main ]
    tags: [ 'v*' ]
  pull_request:
    branches: [ main ]
  workflow_dispatch:

permissions:
  contents: write
  pages: write
  id-token: write

concurrency:
  group: printdesk-pages
  cancel-in-progress: false

jobs:
  security-audit:
    name: Security & Secret Hygiene
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
        with:
          fetch-depth: 0
      - name: Scan for accidental hardcoded secrets
        uses: gitleaks/gitleaks-action@v2
        env:
          GITHUB_TOKEN: ${'$'}{{ secrets.GITHUB_TOKEN }}
      - name: Verify Firestore rules exist
        run: test -f firestore.rules

  deploy-pages:
    name: Deploy Segmented-Theme QR Portal to GitHub Pages
    if: github.ref == 'refs/heads/main' || github.event_name == 'workflow_dispatch'
    needs: security-audit
    runs-on: ubuntu-latest
    environment:
      name: github-pages
      url: ${'$'}{{ steps.deployment.outputs.page_url }}
    steps:
      - uses: actions/checkout@v4
      - uses: actions/configure-pages@v5
      - uses: actions/upload-pages-artifact@v3
        with:
          path: docs
      - id: deployment
        uses: actions/deploy-pages@v4

  release-apk:
    name: Build & Publish Signed Android APK to GitHub Releases
    if: startsWith(github.ref, 'refs/tags/v')
    needs: security-audit
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'
      - name: Setup Gradle
        uses: gradle/actions/setup-gradle@v4
      - name: Decode Release Keystore & Google Services JSON from GitHub Secrets
        env:
          KEYSTORE_BASE64: ${'$'}{{ secrets.KEYSTORE_BASE64 }}
          GOOGLE_SERVICES_JSON_BASE64: ${'$'}{{ secrets.GOOGLE_SERVICES_JSON_BASE64 }}
        run: |
          printf '%s' "${'$'}KEYSTORE_BASE64" | base64 --decode > "${'$'}{{ github.workspace }}/my-upload-key.jks"
          if [ -n "${'$'}GOOGLE_SERVICES_JSON_BASE64" ]; then
            printf '%s' "${'$'}GOOGLE_SERVICES_JSON_BASE64" | base64 --decode > "${'$'}{{ github.workspace }}/app/google-services.json"
          fi
      - name: Build Signed Android Release APK
        env:
          KEYSTORE_PATH: ${'$'}{{ github.workspace }}/my-upload-key.jks
          STORE_PASSWORD: ${'$'}{{ secrets.STORE_PASSWORD }}
          KEY_PASSWORD: ${'$'}{{ secrets.KEY_PASSWORD }}
        run: ./gradlew assembleRelease
      - name: Clean up temporary keystore
        if: always()
        run: rm -f "${'$'}{{ github.workspace }}/my-upload-key.jks"
      - name: Publish GitHub Release for In-App Updater
        uses: softprops/action-gh-release@v2
        with:
          generate_release_notes: true
          files: app/build/outputs/apk/release/*.apk
""".trimIndent()
    }
}
