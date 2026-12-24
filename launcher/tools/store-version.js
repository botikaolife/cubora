'use strict';

const fs = require('node:fs');

/**
 * The Store only knows numbers like 1.0.2.0, and every upload needs a higher one than the last.
 * So 1.0.0-beta.2 becomes 1.0.2.0, 1.0.0 becomes 1.0.99.0 and 1.0.1-beta.1 becomes 1.0.101.0.
 */
function storeVersion(version) {
  const match = /^(\d+)\.(\d+)\.(\d+)(?:-[a-z]+\.(\d+))?$/.exec(version);
  if (!match || Number(match[4] ?? 1) < 1 || Number(match[4] ?? 1) > 98) throw new Error(`No Store number for version ${version}`);
  return `${match[1]}.${match[2]}.${Number(match[3]) * 100 + Number(match[4] ?? 99)}.0`;
}

/** electron-builder calls this with the package's manifest before packing it. */
async function appxManifestCreated(file) {
  const { version } = JSON.parse(fs.readFileSync(require.resolve('../package.json'), 'utf8'));
  const before = fs.readFileSync(file, 'utf8');
  const after = before.replace(/(<Identity[^>]*\sVersion=")[^"]*"/, `$1${storeVersion(version)}"`);
  if (after === before) throw new Error('The Store number could not be set');
  fs.writeFileSync(file, after);
}

module.exports = { default: appxManifestCreated, storeVersion };
