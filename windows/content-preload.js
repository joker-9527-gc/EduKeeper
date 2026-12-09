const { contextBridge, ipcRenderer } = require('electron');

// Expose the same KeeperBridge the Android WebView provides,
// so keeper.js runs unchanged.
contextBridge.exposeInMainWorld('KeeperBridge', {
  log: (m) => ipcRenderer.send('keeper-log', String(m)),
  stat: (m) => ipcRenderer.send('keeper-stat', String(m)),
});
