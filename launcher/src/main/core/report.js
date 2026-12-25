'use strict';

/**
 * The problem report of the Developer page: what someone who helps needs, without what is private. It gets posted in
 * public places, so it errs on the side of taking out too much.
 */

const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const KEPT_LINES = 200;
const GONE = '<removed>';

/** Lines where players say something to each other. */
const CHAT = /\]: (?:\[Not Secure\] )?(?:<[^>]+>|\[[^\]]*(?:->|➜)[^\]]*\])|issued server command: \/(?:msg|tell|w|r|whisper|me|say)\b/i;

const RULES = [
  [/(\/(?:login|l|register|reg|changepassword|changepw|password)\b).*/gi, `$1 ${GONE}`],
  [/https?:\/\/\S*(?:webhooks|claim|invite|token|key=)\S*/gi, GONE],
  [/discord\.gg\/\S+/gi, GONE],
  [/[\w-]{23,30}\.[\w-]{6,7}\.[\w-]{27,}/g, GONE], // a Discord bot token
  [/((?:password|passwd|token|secret|api[-_]?key)["']?\s*[=:]\s*)\S+/gi, `$1${GONE}`],
  [/[\w.+-]+@[\w-]+(?:\.[\w-]+)+/g, '<email>'],
  [/\b(?:[\w-]+\.)+(?:ply\.gg|playit\.gg|playit\.plus|joinmc\.link|trycloudflare\.com)(?::\d+)?/gi, '<address>'],
  [/\b(?:\d{1,3}\.){3}\d{1,3}(?::\d+)?\b/g, '<ip>'],
  [/(?<![\w:])(?:[0-9a-f]{1,4}:){7}[0-9a-f]{1,4}(?![\w:])/gi, '<ip>'],
  [/(?<![\w:])(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4})*::(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4})*)?|::(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4})*))(?:%\w+)?(?![\w:])/gi, '<ip>'],
  [/(?<![\w/.-])[A-Za-z0-9_-]{40,}(?![\w/.-])/g, GONE], // long keys
];

const escaped = (text) => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

/** Takes out addresses, keys, the given secrets and the name of the computer's user. */
function scrub(text, secrets = [], home = os.homedir()) {
  let out = String(text);
  for (const secret of secrets) if (secret && secret.length > 3) out = out.split(secret).join(GONE);
  // The home folder has the person's own name in it.
  if (home && home.length > 3) {
    for (const one of [home, home.replace(/\\/g, '/')]) out = out.replace(new RegExp(escaped(one), 'gi'), '~');
  }
  out = out.replace(/([\\/](?:Users|home)[\\/])[^\\/\s"']+/g, '$1<user>');
  for (const [from, to] of RULES) out = out.replace(from, to);
  return out;
}

/** The version a downloaded Java says about itself, or null. */
function javaVersion(javaPath) {
  try {
    const release = fs.readFileSync(path.join(path.dirname(path.dirname(javaPath)), 'release'), 'utf8');
    return /^JAVA_VERSION="([^"]+)"/m.exec(release)?.[1] || null;
  } catch {
    return null;
  }
}

/** The end of the log of the last run, for when the launcher has not seen one. */
function lastLog(serverDir) {
  try {
    return fs.readFileSync(path.join(serverDir, 'logs', 'latest.log'), 'utf8').split(/\r?\n/).filter(Boolean);
  } catch {
    return [];
  }
}

function build({ info, plugins = [], features = [], lines = [], secrets = [], home }) {
  const text = [
    'Cubora problem report',
    '',
    ...Object.entries(info).map(([name, value]) => `${name}: ${value}`),
    '',
    `Plugins: ${plugins.join(', ') || 'none'}`,
    `Features on: ${features.join(', ') || 'not known yet'}`,
    '',
    `The last ${KEPT_LINES} lines of the console, without chat:`,
    ...lines.filter((line) => !CHAT.test(line)).slice(-KEPT_LINES),
  ].join('\n');
  return scrub(text, secrets, home);
}

module.exports = { build, javaVersion, lastLog, scrub };
