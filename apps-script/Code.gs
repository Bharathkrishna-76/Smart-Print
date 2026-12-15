/**
 * PrintDesk Auto-Configured Free Cloud Backend — Google Drive + 24h Auto-Deletion
 * Hosted 100% free on script.google.com
 *
 * SETUP:
 * 1. Open https://script.google.com -> New Project -> Paste this file (or copy from PrintDesk app for pre-filled secret).
 * 2. Run setupAutoDeleteTrigger() ONCE to activate hourly 24-hour automatic cleanup.
 * 3. Deploy -> New deployment -> Web App -> Execute as: Me, Access: Anyone -> Copy URL into PrintDesk app.
 */

const FOLDER_NAME = 'PrintDesk_Queue';
const RETENTION_HOURS = 24;
const OWNER_SECRET = 'CHANGE_ME_OWNER_SECRET';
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
