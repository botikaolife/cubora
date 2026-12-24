'use strict';

const { contextBridge, ipcRenderer } = require('electron');

const EVENTS = ['state', 'lines', 'reset', 'progress', 'notice'];

contextBridge.exposeInMainWorld('minecord', {
  /** Runs one of the actions main.js offers. Rejects with a message that can be shown. */
  async call(action, ...args) {
    const answer = await ipcRenderer.invoke('minecord', action, ...args);
    if (!answer.ok) throw new Error(answer.error);
    return answer.value;
  },
  on(event, listener) {
    if (EVENTS.includes(event)) ipcRenderer.on(event, (_, value) => listener(value));
  },
});
