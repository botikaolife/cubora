'use strict';

// Checks on this kind of computer that playit's program downloads and runs, and that playit.gg still understands the
// launcher. Needs no account and leaves nothing behind there: node tools/try-playit.js
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { Daemon, VERSION, api, ensureProgram } = require('../src/main/core/playit');

async function main() {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'playit try-')); // a space, as many users have
  const program = await ensureProgram(folder);
  const daemon = new Daemon(program, folder, path.join(folder, 'playit.toml'));
  await new Promise((resolve, reject) => {
    daemon.on('lifecycle', ({ state }) => state === 'waiting_for_secret' && resolve());
    daemon.on('exit', () => reject(new Error('The program closed by itself')));
    setTimeout(() => reject(new Error(`The program says: ${JSON.stringify(daemon.lifecycle)}`)), 30_000).unref();
  });
  daemon.removeAllListeners('exit');
  await daemon.stop();
  console.log(`playit ${VERSION} runs on ${process.platform} ${process.arch} and stops when told`);

  const code = require('node:crypto').randomBytes(5).toString('hex');
  const answer = await api('/claim/setup', { code, agent_type: 'self-managed', version: `playit ${VERSION}` });
  if (!['WaitingForUserVisit', 'WaitingForUser'].includes(answer)) throw new Error(`playit.gg answered ${JSON.stringify(answer)}`);
  console.log(`playit.gg is ready for a new computer: ${answer}`);
}

main().then(() => process.exit(0), (error) => { console.error(error); process.exit(1); });
