'use strict';
const { contextBridge, ipcRenderer } = require('electron');
contextBridge.exposeInMainWorld('mimar', {
  openDialog: () => ipcRenderer.invoke('open-dialog'),
  readPath: (p) => ipcRenderer.invoke('read-path', p),
  saveFile: (name, data, isBinary) => ipcRenderer.invoke('save-file', name, data, isBinary),
  saveFileDirect: (file, data, isBinary) => ipcRenderer.invoke('save-file-direct', file, data, isBinary),
  dwgTool: () => ipcRenderer.invoke('dwg-tool'),
  sample: () => ipcRenderer.invoke('sample'),
  onOpenDrawing: (cb) => ipcRenderer.on('open-drawing', (_e, r) => cb(r)),
  onLocale: (cb) => ipcRenderer.on('locale', (_e, l) => cb(l))
});
