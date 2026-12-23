'use strict';

const fs = require('node:fs');
const path = require('node:path');

const DEFAULTS = {
  root: null, // the folder the user chose; holds server/ and backups/
  installed: false,
  paper: null, // { version, build, jar, javaMinimum, flags }
  plugin: null, // { version, sha256 }
  javaPath: null,
  memoryMb: 0,
  restartAfterCrash: true,
  dailyBackup: true,
  token: null, // encrypted by the operating system where it can
  bot: null, // { id, name }
  pendingCommands: [], // console lines for the next start
  pendingSettings: {}, // MineCord settings changed while the server was off
  pendingProfile: null,
  features: null, // what MineCord last said about its modules
};

/** The launcher's own memory: one small JSON file, written in one step so a crash can't leave half of it. */
class Store {
  constructor(file) {
    this.file = file;
    this.data = structuredClone(DEFAULTS);
    try {
      Object.assign(this.data, JSON.parse(fs.readFileSync(file, 'utf8')));
    } catch (error) {
      if (error.code !== 'ENOENT') {
        // Unreadable: keep it for a look, start fresh. The server folder is not touched.
        try { fs.renameSync(file, `${file}.broken`); } catch { /* nothing more to do */ }
      }
    }
  }

  set(values) {
    Object.assign(this.data, values);
    fs.mkdirSync(path.dirname(this.file), { recursive: true });
    const temporary = `${this.file}.tmp`;
    fs.writeFileSync(temporary, JSON.stringify(this.data, null, 2), { mode: 0o600 });
    fs.renameSync(temporary, this.file);
  }

  get serverDir() {
    return path.join(this.data.root, 'server');
  }

  get backupDir() {
    return path.join(this.data.root, 'backups');
  }
}

module.exports = { Store, DEFAULTS };
