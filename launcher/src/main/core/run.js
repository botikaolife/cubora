'use strict';

const { execFile } = require('node:child_process');
const path = require('node:path');

/** Runs a program to its end. Never goes through a shell. */
function run(file, args, options = {}) {
  return new Promise((resolve, reject) => {
    execFile(file, args, { windowsHide: true, maxBuffer: 16 * 1024 * 1024, ...options }, (error, stdout, stderr) => {
      if (error) reject(Object.assign(error, { stdout, stderr }));
      else resolve({ stdout, stderr });
    });
  });
}

/** Windows 10 and newer, macOS and Linux all have tar. On Windows, name it fully: Git brings another one that misreads C:\. */
const TAR = process.platform === 'win32' ? path.join(process.env.SystemRoot || 'C:\\Windows', 'System32', 'tar.exe') : 'tar';

module.exports = { run, TAR };
