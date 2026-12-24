'use strict';

/**
 * The launcher updating itself from the newest GitHub release. electron-updater compares the block maps of the installed
 * and the new file and downloads only the parts that changed, then checks the whole result against the release.
 */

const fs = require('node:fs');
const path = require('node:path');
const { UserError } = require('./net');

/**
 * Whether this copy can update itself. Not when started from the source, from a Store package, or on macOS, which only
 * lets a signed app replace itself.
 */
function possible({ packaged, platform, env = {}, windowsStore = false, resources = '' }) {
  if (!packaged) return false;
  if (platform === 'win32') return !windowsStore;
  if (platform !== 'linux') return false;
  // Set by an AppImage itself; a .deb says what it is in a file next to the app.
  if (env.APPIMAGE) return true;
  try {
    return fs.readFileSync(path.join(resources, 'package-type'), 'utf8').trim() === 'deb';
  } catch {
    return false;
  }
}

/**
 * @param updater electron-updater's autoUpdater
 * @param progress told how much has arrived, of how much
 */
async function install(updater, progress) {
  updater.autoDownload = false;
  updater.autoInstallOnAppQuit = false;
  updater.allowPrerelease = false; // every release, betas too, is published as the latest one
  updater.logger = null;
  const told = (info) => progress(info.transferred, info.total);
  updater.on('download-progress', told);
  try {
    const found = await updater.checkForUpdates();
    if (!found?.isUpdateAvailable) throw new UserError('This is the newest launcher already.');
    await updater.downloadUpdate();
  } catch (error) {
    if (error instanceof UserError) throw error;
    throw new UserError('The update could not be downloaded. Check the internet connection, or download it from the releases page.', { cause: error });
  } finally {
    updater.removeListener('download-progress', told);
  }
}

module.exports = { install, possible };
