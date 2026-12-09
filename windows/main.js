const { app, BrowserWindow, WebContentsView, ipcMain, powerSaveBlocker } = require('electron');
const fs = require('fs');
const path = require('path');
const KEEPER_JS = require('./keeper.js');

const DEFAULT_URL = 'https://edu.5iai.com/';
const TOOLBAR_HEIGHT = 104;

// Videos must autoplay with sound, like the Android WebView setting
// mediaPlaybackRequiresUserGesture=false.
app.commandLine.appendSwitch('autoplay-policy', 'no-user-gesture-required');

let win = null;
let toolbarView = null;
let contentView = null;
let keeperEnabled = true;
let blockerId = null;
let advancedCount = 0;

function configPath() {
  return path.join(app.getPath('userData'), 'keeper-config.json');
}
function loadConfig() {
  try { return JSON.parse(fs.readFileSync(configPath(), 'utf8')); } catch (e) { return {}; }
}
function saveConfig(cfg) {
  try { fs.writeFileSync(configPath(), JSON.stringify(cfg)); } catch (e) {}
}

// Same as Android FLAG_KEEP_SCREEN_ON while the keeper is on.
function setBlocker(on) {
  if (on) {
    if (blockerId === null || !powerSaveBlocker.isStarted(blockerId)) {
      blockerId = powerSaveBlocker.start('prevent-display-sleep');
    }
  } else if (blockerId !== null && powerSaveBlocker.isStarted(blockerId)) {
    powerSaveBlocker.stop(blockerId);
    blockerId = null;
  }
}

function inject() {
  if (!contentView) return;
  contentView.webContents.executeJavaScript(KEEPER_JS).catch(() => {});
  contentView.webContents
    .executeJavaScript('window.__keeperEnabled = ' + keeperEnabled + ';')
    .catch(() => {});
}

function sendStatus(text) {
  if (toolbarView) toolbarView.webContents.send('status', text);
}

function layout() {
  if (!win) return;
  const b = win.getContentBounds();
  toolbarView.setBounds({ x: 0, y: 0, width: b.width, height: TOOLBAR_HEIGHT });
  contentView.setBounds({
    x: 0,
    y: TOOLBAR_HEIGHT,
    width: b.width,
    height: Math.max(0, b.height - TOOLBAR_HEIGHT),
  });
}

app.whenReady().then(() => {
  const cfg = loadConfig();
  const lastUrl = cfg.lastUrl || DEFAULT_URL;

  win = new BrowserWindow({
    width: 1280,
    height: 860,
    title: '守课助手（Windows 版）',
    autoHideMenuBar: true,
  });

  toolbarView = new WebContentsView({
    webPreferences: { preload: path.join(__dirname, 'toolbar-preload.js') },
  });
  contentView = new WebContentsView({
    webPreferences: { preload: path.join(__dirname, 'content-preload.js') },
  });
  win.contentView.addChildView(toolbarView);
  win.contentView.addChildView(contentView);
  layout();
  win.on('resize', layout);

  toolbarView.webContents.loadFile(path.join(__dirname, 'toolbar.html'));
  toolbarView.webContents.on('did-finish-load', () => {
    toolbarView.webContents.send('init', { url: lastUrl, enabled: keeperEnabled });
  });

  contentView.webContents.on('did-finish-load', inject);
  contentView.webContents.loadURL(lastUrl);

  setBlocker(true);
  // Single-page-app navigations do not fire did-finish-load; re-inject
  // periodically (the script itself is idempotent), same as Android.
  setInterval(inject, 5000);

  ipcMain.on('open-url', (_e, u) => {
    u = (u || '').trim();
    if (!u) return;
    if (!u.startsWith('http://') && !u.startsWith('https://')) u = 'https://' + u;
    cfg.lastUrl = u;
    saveConfig(cfg);
    contentView.webContents.loadURL(u);
  });

  ipcMain.on('set-enabled', (_e, on) => {
    keeperEnabled = !!on;
    setBlocker(keeperEnabled);
    inject();
  });

  ipcMain.on('keeper-stat', (_e, m) => {
    if (toolbarView) toolbarView.webContents.send('stat', m);
  });

  ipcMain.on('keeper-log', (_e, m) => {
    if (m === 'clicked_done') {
      sendStatus('已点「任务完成」，等「下一任务」弹窗…');
    } else if (m === 'clicked_next') {
      advancedCount++;
      sendStatus('已进入下一任务（第 ' + advancedCount + ' 次），继续守课中…');
    }
  });

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) app.quit();
  });
});

app.on('window-all-closed', () => {
  app.quit();
});
