'use strict';

const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('cuboraWidget', {
  status: () => ipcRenderer.invoke('widget:status'),
  copy: () => ipcRenderer.invoke('widget:copy'),
  show: () => ipcRenderer.invoke('widget:show'),
  hide: () => ipcRenderer.invoke('widget:hide'),
});
