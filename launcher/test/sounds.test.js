'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const sounds = require('../src/main/core/sounds');
const { withZip } = require('../src/main/core/zip');

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-'));
const FOLDER = path.join('plugins', 'Cubora', 'sounds');

/** Silence, then half a second of a tone, then silence. */
function recording(loudness = 0.2) {
  const samples = new Float32Array(2 * sounds.RATE);
  for (let i = 0; i < sounds.RATE / 2; i++) samples[sounds.RATE / 2 + i] = loudness * Math.sin(i / 20);
  return samples;
}

test('silence is cut off and a quiet recording gets louder', () => {
  const out = sounds.prepare(recording());
  const seconds = out.length / sounds.RATE;
  assert.ok(seconds > 0.5 && seconds < 0.6, `${seconds} s`);
  const peak = out.reduce((most, value) => Math.max(most, Math.abs(value)), 0);
  assert.ok(peak > 0.88 && peak <= 0.901);
  assert.equal(out[0], 0);
  assert.throws(() => sounds.prepare(new Float32Array(sounds.RATE)), /nothing to hear/);
  assert.throws(() => sounds.prepare(new Float32Array(0)), /nothing to hear/);
  assert.throws(() => sounds.prepare([0.5]), /can not be used/);
  assert.ok(sounds.prepare(new Float32Array(20 * sounds.RATE).fill(0.5)).length <= 10 * sounds.RATE);
});

test('recordings become a pack that Minecraft can read', async () => {
  const server = temporary();
  await sounds.add(server, 'pig', recording());
  await sounds.add(server, 'pig', recording(0.5));
  await sounds.add(server, 'door', recording());
  const pack = path.join(server, FOLDER, 'pack.zip');
  const [meta, events, names] = withZip(pack, (read, entries) => [JSON.parse(read('pack.mcmeta')), JSON.parse(read('assets/minecraft/sounds.json')), [...entries.keys()]]);
  assert.deepEqual([meta.pack.pack_format, meta.pack.min_format], [15, 15]);
  assert.equal(events['entity.pig.ambient'].sounds.length, 2);
  assert.equal(events['entity.pig.ambient'].replace, true);
  assert.equal(events['entity.baby_pig.ambient'].sounds[0].pitch, 1.4);
  assert.equal(events['block.wooden_door.open'].subtitle, 'subtitles.block.door.toggle');
  assert.equal(events['entity.cow.ambient'], undefined);
  for (const name of events['entity.pig.ambient'].sounds) assert.ok(names.includes(`assets/cubora/sounds/${name.slice('cubora:'.length)}.ogg`), name);
  const [take] = sounds.takes(server);
  const ogg = fs.readFileSync(sounds.takeFile(server, take.file));
  assert.equal(ogg.toString('latin1', 0, 4), 'OggS');
  assert.equal(ogg.toString('latin1', 29, 35), 'vorbis');
  assert.equal(ogg[39], 1, 'one channel');

  const before = fs.readFileSync(pack);
  await sounds.build(server);
  assert.deepEqual(fs.readFileSync(pack), before, 'the same recordings give the same file');

  for (const { file } of sounds.takes(server)) await sounds.remove(server, file);
  assert.equal(fs.existsSync(pack), false);
});

test('a friend has a voice of their own, apart from the sounds of the game', async () => {
  const server = fs.mkdtempSync(path.join(require('node:os').tmpdir(), 'cubora-voice-'));
  await sounds.add(server, 'hurt', recording(), 'Alex_1');
  const [take] = sounds.takes(server);
  assert.equal(take.voice, 'alex_1');
  assert.match(take.file, /^voice\/alex_1\/hurt-[0-9a-f]{8}\.ogg$/);
  assert.deepEqual(Object.keys(sounds.events(sounds.takes(server))), []);
  assert.deepEqual(Object.keys(sounds.voiceEvents(sounds.takes(server))), ['voice.alex_1.hurt']);
  await assert.rejects(sounds.add(server, 'pig', recording(), 'Alex'), /own voice/);
  await assert.rejects(sounds.add(server, 'hurt', recording(), '../x'), /not a Minecraft name/);
  await sounds.remove(server, take.file);
  assert.equal(sounds.takes(server).length, 0);
});

test('only known sounds and files are touched', async () => {
  const server = temporary();
  await assert.rejects(sounds.add(server, '../pig', recording()), /Unknown sound/);
  await sounds.add(server, 'cow', recording());
  fs.writeFileSync(path.join(server, FOLDER, 'takes', 'notes.txt'), 'x');
  assert.equal(sounds.takes(server).length, 1);
  await assert.rejects(sounds.remove(server, '../../config.yml'), /gone/);
  await assert.rejects(sounds.remove(server, 'notes.txt'), /gone/);
});

test('the list of sounds is complete and has nothing twice', () => {
  const all = sounds.list.flatMap((group) => group.sounds);
  assert.equal(new Set(all.map((sound) => sound.id)).size, all.length);
  const events = all.flatMap((sound) => sound.events);
  assert.equal(new Set(events).size, events.length);
  for (const sound of all) {
    assert.match(sound.id, /^[a-z]+(-[a-z]+)*$/);
    assert.ok(sound.name && sound.hint && sound.events.length, sound.id);
    for (const event of sound.events) assert.match(event, /^[a-z0-9_.]+$/);
  }
});

test('typing /sounds record in the game asks for the recording page, and chat can not', () => {
  const { Server } = require('../src/main/core/server');
  const server = new Server();
  const asked = [];
  server.on('record', (id) => asked.push(id));
  server.handle('[12:00:00 INFO]: [Cubora] Cubora sounds record: Alex entity.pig');
  server.handle('[12:00:01 INFO]: <Alex> [Cubora] Cubora sounds record: Alex entity.cow');
  assert.deepEqual(asked, ['entity.pig']);
});

test('what is said live is in the pack until the next start, apart from the recordings', async () => {
  const server = fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-live-'));
  const pack = path.join(server, 'plugins', 'Cubora', 'sounds', 'pack.zip');
  await sounds.setLive(server, recording());
  assert.ok(fs.existsSync(pack));
  assert.equal(sounds.stamp(server), '', 'it is not a recording');
  assert.ok(fs.readFileSync(pack).includes('assets/cubora/sounds/live.ogg'));
  await sounds.dropLive(server);
  assert.ok(!fs.existsSync(pack));
});
