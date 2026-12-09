const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('toolbar', {
  openUrl: (u) => ipcRenderer.send('open-url', String(u)),
  setEnabled: (on) => ipcRenderer.send('set-enabled', !!on),
  onInit: (cb) => ipcRenderer.on('init', (_e, data) => cb(data)),
  onStat: (cb) => ipcRenderer.on('stat', (_e, m) => cb(m)),
  onStatus: (cb) => ipcRenderer.on('status', (_e, m) => cb(m)),
});
