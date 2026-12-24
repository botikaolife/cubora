// Temporary: does a saved bot token survive the move of the settings folder? electron tools/try-token.js write|read
const { app, safeStorage } = require('electron');
const fs = require('node:fs'); const path = require('node:path');
const phase = process.argv.at(-1);
const file = (d) => path.join(d, 'launcher.json');
if (phase === 'write') app.setName('MineCord Launcher'), app.setPath('userData', path.join(app.getPath('appData'), 'MineCord Launcher'));
else { app.setName('Cubora Launcher'); app.setPath('userData', require('../src/main/core/old-name').settingsFolder(app.getPath('appData'), path.join(app.getPath('appData'), 'Cubora Launcher'))); }
app.whenReady().then(() => {
  const d = app.getPath('userData');
  if (phase === 'write') { fs.mkdirSync(d, { recursive: true }); fs.writeFileSync(file(d), JSON.stringify({ t: safeStorage.encryptString('secret').toString('base64') })); console.log('written', d); app.quit(); return; }
  let got; try { got = safeStorage.decryptString(Buffer.from(JSON.parse(fs.readFileSync(file(d))).t, 'base64')); } catch (e) { got = e.message; }
  console.log(got === 'secret' ? 'ok   token readable in' : `FAIL ${got}`, d); app.exit(got === 'secret' ? 0 : 1);
});
