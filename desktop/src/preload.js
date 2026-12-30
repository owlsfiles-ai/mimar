'use strict';
const { contextBridge, ipcRenderer, webUtils } = require('electron');
contextBridge.exposeInMainWorld('mimar', {
  openDialog: () => ipcRenderer.invoke('open-dialog'),
  readPath: (p) => ipcRenderer.invoke('read-path', p),
  // Electron 32 removed File.path; webUtils.getPathForFile is the supported replacement.
  pathForFile: (file) => { try { return webUtils.getPathForFile(file) || ''; } catch (e) { return ''; } },
  saveFile: (name, data, isBinary) => ipcRenderer.invoke('save-file', name, data, isBinary),
  saveFileDirect: (file, data, isBinary) => ipcRenderer.invoke('save-file-direct', file, data, isBinary),
  dwgTool: () => ipcRenderer.invoke('dwg-tool'),
  sample: () => ipcRenderer.invoke('sample'),
  onOpenDrawing: (cb) => ipcRenderer.on('open-drawing', (_e, r) => cb(r)),
  aiGetConfig: () => ipcRenderer.invoke('ai-get-config'),
  aiSetConfig: (c) => ipcRenderer.invoke('ai-set-config', c),
  aiChat: (m) => ipcRenderer.invoke('ai-chat', m),
  aiModels: () => ipcRenderer.invoke('ai-models'),
  onLocale: (cb) => ipcRenderer.on('locale', (_e, l) => cb(l))
});
