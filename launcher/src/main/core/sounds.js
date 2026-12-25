'use strict';

/**
 * Sounds the user recorded for the game. Each recording is one small file in the server's folder, and all of them
 * together make a resource pack, which Cubora hands to the players (docs/SOUNDS.md). The folder belongs to the server,
 * so the sounds are in its backups and travel along when it is moved.
 */

const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const yazl = require('yazl');
const { createOggEncoder } = require('wasm-media-encoders');
const list = require('./sound-list.json');
const oldName = require('./old-name');
const { UserError } = require('./net');

const folderOf = (serverDir) => path.join(oldName.dataFolder(serverDir), 'sounds');
/* A sound said live to the players. It is in the pack until the next start, and is not one of the recordings. */
const liveFile = (serverDir) => path.join(folderOf(serverDir), 'live.ogg');
const RATE = 44100;
const MAX_SECONDS = 10;
const MAX_TAKES = 10;
const WINDOW = RATE / 100;
const TAKE = /^([a-z]+(?:-[a-z]+)*)-([0-9a-f]{8})\.ogg$/;
// A friend's own recording of a player sound lies in takes/voice/<name>/, and the twist "our sounds" plays it.
const NAME = /^[a-z0-9_]{1,16}$/;
const VOICED = ['hurt', 'death', 'eat', 'level'];
const ANSWER = /^Cubora sounds (done|failed): (.*)$/;
// Every Minecraft from 1.20.1 on. Newer ones read the last two, older ones the first two.
const META = { pack: { description: 'Sounds recorded for this server', pack_format: 15, supported_formats: [15, 9999], min_format: 15, max_format: 9999 } };

const known = new Map(list.flatMap((group) => group.sounds).map((sound) => [sound.id, sound]));

function find(id) {
  const sound = known.get(id);
  if (!sound) throw new UserError('Unknown sound.');
  return sound;
}

/** Cuts the silence at both ends and makes it as loud as Minecraft's own sounds. Takes and gives one channel at RATE. */
function prepare(samples) {
  if (!(samples instanceof Float32Array)) throw new UserError('This recording can not be used.');
  let peak = 0;
  for (const value of samples) if (Math.abs(value) > peak) peak = Math.abs(value);
  if (!(peak > 0.01) || peak === Infinity) throw new UserError('There was nothing to hear. Is the right microphone switched on in your system settings?');
  const windows = Math.ceil(samples.length / WINDOW);
  const loud = (at) => samples.subarray(at * WINDOW, (at + 1) * WINDOW).some((value) => Math.abs(value) > peak * 0.05);
  let first = 0;
  while (!loud(first)) first++;
  let last = windows - 1;
  while (!loud(last)) last--;
  const start = Math.max(0, first - 2) * WINDOW;
  const end = Math.min(samples.length, (last + 6) * WINDOW, start + MAX_SECONDS * RATE);
  const out = samples.slice(start, end).map((value) => (value / peak) * 0.9);
  // Without this a cut in the middle of a wave clicks.
  const fade = Math.min(WINDOW, Math.floor(out.length / 2));
  for (let i = 0; i < fade; i++) {
    out[i] *= i / fade;
    out[out.length - 1 - i] *= i / fade;
  }
  return out;
}

/** Ogg Vorbis, the only kind of sound Minecraft plays. One channel, because only those get quieter with distance. */
async function encode(samples) {
  const encoder = await createOggEncoder();
  encoder.configure({ sampleRate: RATE, channels: 1, vbrQuality: 4 });
  // The encoder uses its memory again, so what it gives has to be copied.
  const parts = [Buffer.from(encoder.encode([samples]))];
  parts.push(Buffer.from(encoder.finalize()));
  return Buffer.concat(parts);
}

/** A player name as it is kept, or '' for the game's own sounds. */
function voiceName(voice, id) {
  const name = String(voice || '').trim().toLowerCase();
  if (!name) return '';
  if (!NAME.test(name)) throw new UserError('That is not a Minecraft name.');
  if (!VOICED.includes(id)) throw new UserError('A friend can have their own voice for being hit, dying, eating and new levels.');
  return name;
}

const filesIn = (folder) => {
  try {
    return fs.readdirSync(folder).sort();
  } catch {
    return [];
  }
};

/** The recordings of a server: [{ file, sound, voice }]. "file" is the path below takes/. */
function takes(serverDir) {
  const root = path.join(folderOf(serverDir), 'takes');
  const own = filesIn(root).map((file) => ({ file, sound: TAKE.exec(file)?.[1], voice: '' }));
  const voices = filesIn(path.join(root, 'voice')).filter((name) => NAME.test(name)).flatMap((name) => filesIn(path.join(root, 'voice', name))
    .map((file) => ({ file: `voice/${name}/${file}`, sound: TAKE.exec(file)?.[1], voice: name })));
  return [...own, ...voices].filter((take) => (take.voice ? VOICED.includes(take.sound) : known.has(take.sound)));
}

function takeFile(serverDir, file) {
  if (!takes(serverDir).some((take) => take.file === file)) throw new UserError('This recording is gone.');
  return path.join(folderOf(serverDir), 'takes', file);
}

async function add(serverDir, id, samples, voice = '') {
  find(id);
  const name = voiceName(voice, id);
  if (takes(serverDir).filter((take) => take.sound === id && take.voice === name).length >= MAX_TAKES) throw new UserError(`One sound can have ${MAX_TAKES} recordings. Remove one first.`);
  const data = await encode(prepare(samples));
  const folder = path.join(folderOf(serverDir), 'takes', ...(name ? ['voice', name] : []));
  await fs.promises.mkdir(folder, { recursive: true });
  await fs.promises.writeFile(path.join(folder, `${id}-${crypto.randomBytes(4).toString('hex')}.ogg`), data);
  await build(serverDir);
}

async function remove(serverDir, file) {
  await fs.promises.rm(takeFile(serverDir, file), { force: true });
  await build(serverDir);
}

/** What the game plays instead of its own sounds. Of several recordings it picks one by chance each time. */
function events(all) {
  const out = {};
  for (const sound of known.values()) {
    const names = all.filter((take) => take.sound === sound.id && !take.voice).map((take) => `cubora:${take.file.slice(0, -4)}`);
    if (!names.length) continue;
    for (const event of sound.events) {
      const baby = event.startsWith('entity.baby_');
      out[event] = {
        replace: true,
        subtitle: `subtitles.${sound.subtitle || sound.events[0]}`,
        sounds: names.map((name) => (baby ? { name, pitch: 1.4 } : name)),
      };
    }
  }
  return out;
}

/** The friends' own sounds, which only the plugin plays: cubora:voice.<name>.<sound>. */
function voiceEvents(all) {
  const out = {};
  for (const take of all.filter((one) => one.voice)) {
    const event = (out[`voice.${take.voice}.${take.sound}`] ||= { sounds: [] });
    event.sounds.push(`cubora:${take.file.slice(0, -4)}`);
  }
  return out;
}

async function setLive(serverDir, samples) {
  const data = await encode(prepare(samples));
  await fs.promises.mkdir(folderOf(serverDir), { recursive: true });
  await fs.promises.writeFile(liveFile(serverDir), data);
  await build(serverDir);
}

async function dropLive(serverDir) {
  if (!fs.existsSync(liveFile(serverDir))) return;
  await fs.promises.rm(liveFile(serverDir), { force: true });
  await build(serverDir);
}

/** Writes the pack anew. The same recordings always give the same file, so nobody downloads it twice. */
async function build(serverDir) {
  const target = path.join(folderOf(serverDir), 'pack.zip');
  const all = takes(serverDir);
  const live = fs.existsSync(liveFile(serverDir));
  if (!all.length && !live) {
    await fs.promises.rm(target, { force: true });
    return;
  }
  const zip = new yazl.ZipFile();
  const options = { mtime: new Date(2020, 0, 1) };
  zip.addBuffer(Buffer.from(JSON.stringify(META)), 'pack.mcmeta', options);
  zip.addBuffer(Buffer.from(JSON.stringify(events(all))), 'assets/minecraft/sounds.json', options);
  const own = { ...voiceEvents(all), ...(live && { live: { sounds: ['cubora:live'] } }) };
  if (Object.keys(own).length) zip.addBuffer(Buffer.from(JSON.stringify(own)), 'assets/cubora/sounds.json', options);
  if (live) zip.addBuffer(await fs.promises.readFile(liveFile(serverDir)), 'assets/cubora/sounds/live.ogg', { ...options, compress: false });
  for (const { file } of all) {
    zip.addBuffer(await fs.promises.readFile(path.join(folderOf(serverDir), 'takes', file)), `assets/cubora/sounds/${file}`, { ...options, compress: false });
  }
  zip.end();
  const parts = [];
  for await (const part of zip.outputStream) parts.push(part);
  await fs.promises.writeFile(`${target}.part`, Buffer.concat(parts));
  await fs.promises.rename(`${target}.part`, target);
}

/** Tells two states of the recordings apart. */
const stamp = (serverDir) => takes(serverDir).map((take) => take.file).join(' ');

const isAnswer = (text) => ANSWER.test(text);

function answer(line) {
  const [, result, text] = ANSWER.exec(line);
  return { ok: result === 'done', text };
}

module.exports = { RATE, VOICED, add, answer, build, dropLive, encode, events, find, isAnswer, list, prepare, remove, setLive, stamp, takeFile, takes, voiceEvents };
