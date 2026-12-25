'use strict';

const { contextBridge, ipcRenderer, webUtils } = require('electron');

const EVENTS = ['state', 'lines', 'reset', 'progress', 'notice', 'widget', 'phone', 'record', 'live-key'];

contextBridge.exposeInMainWorld('cubora', {
  /** Runs one of the actions main.js offers. Rejects with a message that can be shown. */
  async call(action, ...args) {
    const answer = await ipcRenderer.invoke('cubora', action, ...args);
    if (!answer.ok) throw new Error(answer.error);
    return answer.value;
  },
  /** Where a file that was dropped on the window is. */
  pathOf: (file) => webUtils.getPathForFile(file),
  on(event, listener) {
    if (EVENTS.includes(event)) ipcRenderer.on(event, (_, value) => listener(value));
  },
});
