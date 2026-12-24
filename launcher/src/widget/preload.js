'use strict';

const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('cuboraWidget', {
  status: () => ipcRenderer.invoke('widget:status'),
  words: () => ipcRenderer.invoke('widget:words'),
  copy: () => ipcRenderer.invoke('widget:copy'),
  show: () => ipcRenderer.invoke('widget:show'),
  hide: () => ipcRenderer.invoke('widget:hide'),
});
