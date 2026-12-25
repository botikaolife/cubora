'use strict';

/* Recording your own sounds for the game: be a pig, and every pig on the server sounds like you. */

const SOUND_RATE = 44100;
const RECORD_SECONDS = 10;
const MAX_SOUND_FILE = 30 * 1024 * 1024;
/* The shortcuts main.js takes. */
const SHORTCUTS = [['', 'Off'], ['F8', 'F8'], ['F9', 'F9'], ['CommandOrControl+Alt+L', 'Ctrl + Alt + L']];

/* phase: idle, asking (for the microphone), recording, working, ready (samples can be heard and kept) */
const studio = { phase: 'idle', id: null, samples: null, stop: null, playing: null, live: false, anywhere: false };

const allSounds = () => app.state.sounds.list.flatMap((group) => group.sounds);
/* Whose recordings the page shows: '' for what the game itself plays, or a friend's name in small letters. */
const voice = () => app.values.voice || '';
const takesOf = (id) => app.state.sounds.takes.filter((take) => take.sound === id && take.voice === voice());
const offeredSounds = () => allSounds().filter((sound) => !voice() || app.state.sounds.voiced.includes(sound.id));

/** One that nobody has recorded yet, by chance. */
function nextSound() {
  const all = offeredSounds();
  const free = all.filter((sound) => !takesOf(sound.id).length && sound.id !== studio.id);
  return free.length ? free[Math.floor(Math.random() * free.length)].id : all[0].id;
}

function setStudio(changes) {
  Object.assign(studio, changes);
  if (app.page === 'sounds') render();
}

function hush() {
  studio.playing?.close();
  studio.playing = null;
}

function playSamples(samples) {
  hush();
  const context = new AudioContext();
  const buffer = context.createBuffer(1, samples.length, SOUND_RATE);
  buffer.copyToChannel(samples, 0);
  const source = context.createBufferSource();
  source.buffer = buffer;
  source.connect(context.destination);
  source.onended = () => { if (studio.playing === context) hush(); };
  studio.playing = context;
  source.start();
}

/** Any sound the app can read, as one channel. */
async function toSamples(bytes) {
  let audio;
  try {
    audio = await new OfflineAudioContext(1, 1, SOUND_RATE).decodeAudioData(bytes);
  } catch {
    throw new Error('This file is not a sound the launcher can read. Try an mp3, wav or ogg file.');
  }
  const out = new Float32Array(Math.min(audio.length, 60 * SOUND_RATE));
  for (let channel = 0; channel < audio.numberOfChannels; channel++) {
    const data = audio.getChannelData(channel);
    for (let i = 0; i < out.length; i++) out[i] += data[i] / audio.numberOfChannels;
  }
  return out;
}

async function takeSound(bytes) {
  setStudio({ phase: 'working' });
  const samples = await act(null, async () => call('trySound', await toSamples(bytes)));
  setStudio(samples ? { phase: 'ready', samples } : { phase: 'idle', samples: null });
  if (samples && app.page === 'sounds') playSamples(samples);
}

const MICROPHONE_PROBLEMS = {
  NotAllowedError: 'The launcher may not use the microphone. Allow it for desktop apps in the privacy settings of your computer, then try again.',
  NotFoundError: 'No microphone was found. Plug one in, or use a file instead.',
  NotReadableError: 'The microphone can not be opened. Another program may be using it.',
};

/** A beep, for whoever looks at the game and not at this window. */
function beep(frequency) {
  const context = new AudioContext();
  const tone = context.createOscillator();
  const volume = context.createGain();
  volume.gain.value = 0.15;
  tone.frequency.value = frequency;
  tone.connect(volume).connect(context.destination);
  tone.onended = () => context.close();
  tone.start();
  tone.stop(context.currentTime + 0.15);
}

/**
 * Records and sends it to the players at once. `anywhere` is the shortcut pressed while playing: then the recording
 * goes on although this page does not show.
 */
function shout(anywhere = false) {
  studio.anywhere = anywhere;
  return record(true);
}

/** The shortcut: once to start, once more to send. */
function liveKeyPressed() {
  if (studio.phase === 'recording') {
    if (studio.live) studio.stop();
    return;
  }
  if (studio.phase !== 'idle' && studio.phase !== 'ready') return;
  const { server } = app.state;
  if (server.state === 'running' && server.players.length) shout(true);
  else {
    beep(220);
    notice('warn', server.state === 'running' ? 'Nobody is on the server to hear it.' : 'Start the server first.');
  }
}

async function sendLive(bytes) {
  setStudio({ phase: 'working' });
  const text = await act(null, async () => call('sayLive', await toSamples(bytes)));
  setStudio({ phase: 'idle', samples: null, live: false });
  if (text) notice('ok', text);
  else beep(220);
}

async function record(live) {
  const forPlayers = live === true; // the Record button passes its click
  studio.live = forPlayers;
  hush();
  setStudio({ phase: 'asking', samples: null });
  let stream;
  try {
    const audio = { echoCancellation: false, noiseSuppression: true, autoGainControl: true };
    if (app.values.mic) audio.deviceId = { ideal: app.values.mic }; // gone since then: the usual one
    stream = await navigator.mediaDevices.getUserMedia({ audio });
    await findMicrophones(); // their names are only told once the microphone may be used
  } catch (error) {
    notice('error', MICROPHONE_PROBLEMS[error.name] || `The microphone does not work: ${error.message}`);
    setStudio({ phase: 'idle', live: false });
    return;
  }
  const recorder = new MediaRecorder(stream);
  const parts = [];
  const meter = new AudioContext();
  const analyser = meter.createAnalyser();
  meter.createMediaStreamSource(stream).connect(analyser);
  const wave = new Float32Array(analyser.fftSize);
  const started = Date.now();
  let wanted = true;
  // Leaving the page ends the recording: the microphone must never stay on unnoticed.
  const watch = setInterval(() => {
    if (app.page !== 'sounds' && !(forPlayers && studio.anywhere)) wanted = false;
    if (!wanted || Date.now() - started > RECORD_SECONDS * 1000) { recorder.stop(); return; }
    analyser.getFloatTimeDomainData(wave);
    if ($('sound-level')) $('sound-level').value = Math.max(...wave.map(Math.abs));
    if ($('sound-time')) $('sound-time').textContent = t(`${Math.floor((Date.now() - started) / 1000)} of ${RECORD_SECONDS} seconds`);
  }, 80);
  recorder.ondataavailable = (event) => parts.push(event.data);
  recorder.onstop = async () => {
    clearInterval(watch);
    meter.close();
    for (const track of stream.getTracks()) track.stop();
    if (forPlayers) beep(440);
    if (!wanted) setStudio({ phase: 'idle', live: false });
    else if (forPlayers) sendLive(await new Blob(parts).arrayBuffer());
    else takeSound(await new Blob(parts).arrayBuffer());
  };
  recorder.start();
  if (forPlayers) beep(880);
  setStudio({ phase: 'recording', stop: () => { if (recorder.state === 'recording') recorder.stop(); } });
}

async function findMicrophones() {
  const found = await navigator.mediaDevices?.enumerateDevices().catch(() => []) || [];
  studio.mics = found.filter((one) => one.kind === 'audioinput' && one.label && one.deviceId !== 'default').map((one) => [one.deviceId, one.label]);
}

/** Somebody typed /sounds record in the game on this computer's server. */
function recordAsked(id) {
  hush();
  app.values.voice = '';
  const known = allSounds().some((sound) => sound.id === id);
  if (studio.live) return; // something is being said to the players
  if (studio.phase !== 'recording') Object.assign(studio, { id: known ? id : null, phase: 'idle', samples: null });
  go('sounds');
  // The game's own sound first, so that whoever records knows what to copy.
  const { server } = app.state;
  if (studio.phase === 'idle' && server.state === 'running' && server.players.length > 0) {
    if (!studio.id) studio.id = nextSound();
    call('playForAll', studio.id).catch(() => {}); // the button under Record plays it again
  }
  findMicrophones().then(() => render());
}

async function useSoundFile(event) {
  const [file] = event.target.files;
  event.target.value = '';
  if (!file) return;
  if (file.size > MAX_SOUND_FILE) notice('error', 'This file is too large. Cut out the part you want first.');
  else takeSound(await file.arrayBuffer());
}

function chooseSound(id) {
  hush();
  setStudio({ id, phase: 'idle', samples: null });
}

function studioPanel(sound) {
  const { phase, samples } = studio;
  const number = takesOf(sound.id).length;
  const busy = studio.live || phase === 'asking' || phase === 'working';
  const recording = phase === 'recording' && !studio.live;
  let controls;
  if (recording) {
    controls = [
      h('div.row', h('meter', { id: 'sound-level', min: 0, max: 1, value: 0, 'aria-label': 'Loudness' }), h('span.help', { id: 'sound-time' }, `0 of ${RECORD_SECONDS} seconds`)),
      h('div.row', h('button.danger.big', { id: 'sound-stop', onclick: () => studio.stop() }, 'Stop recording')),
    ];
  } else if (phase === 'ready') {
    controls = h('div.row',
      h('button.primary.big', { id: 'sound-keep', onclick: async (event) => {
        const text = await act(event, () => call('keepSound', sound.id, samples, voice()));
        if (!text) return;
        notice('ok', text);
        chooseSound(nextSound());
      } }, 'Keep it'),
      h('button.big', { id: 'sound-play', onclick: () => playSamples(samples) }, 'Listen'),
      h('button.big', { id: 'sound-again', onclick: record }, 'Record again'),
      h('button.big', { id: 'sound-drop', onclick: () => chooseSound(sound.id) }, 'Throw away'));
  } else {
    controls = h('div.row',
      h('button.primary.big', { id: 'sound-record', disabled: busy, onclick: record }, !studio.live && phase === 'asking' ? 'Waiting for the microphone' : !studio.live && phase === 'working' ? 'One moment' : 'Record'),
      h('button.big', { id: 'sound-file', disabled: busy, onclick: () => $('sound-pick').click() }, 'Use a file'),
      h('button.big', { id: 'sound-next', disabled: busy, onclick: () => chooseSound(nextSound()) }, 'Another one'),
      h('input', { id: 'sound-pick', type: 'file', accept: 'audio/*,.ogg,.mp3,.wav,.m4a', hidden: true, onchange: useSoundFile }));
  }
  return h('div.panel', { id: 'sound-studio' },
    h('h2', sound.name),
    h('p.lead', sound.hint),
    controls,
    !recording && h('div.row',
      h('label.help', { for: 'sound-mic' }, 'Microphone'),
      select({ id: 'sound-mic', value: app.values.mic || '', options: [['', 'The usual one'], ...(studio.mics || [])], onchange: (e) => { app.values.mic = e.target.value; } }),
      app.state.server.state === 'running' && app.state.server.players.length > 0
        && h('button.small', { id: 'sound-original', title: 'Everyone in the game hears it once', onclick: (event) => act(event, () => call('playForAll', sound.id)) }, 'Hear it in the game first')),
    h('p.help', phase === 'ready' ? 'The silence at both ends is cut off, and it is as loud as the other sounds of the game.'
      : number ? `There ${number === 1 ? 'is one recording' : `are ${number} recordings`} already. The game picks one by chance each time.` : 'Up to 10 seconds. Short sounds work best.'));
}

/** Say something to the players right now. */
function livePanel() {
  const { server } = app.state;
  const heard = server.state === 'running' && server.players.length > 0;
  const { phase, live } = studio;
  let button;
  if (live && phase === 'recording') button = h('button.danger.big', { id: 'shout-stop', onclick: () => studio.stop() }, 'Stop and play it');
  else {
    button = h('button.primary.big', { id: 'shout', disabled: !heard || live || !(phase === 'idle' || phase === 'ready'), onclick: () => shout() },
      !live ? 'Record and play' : phase === 'asking' ? 'Waiting for the microphone' : 'Sending');
  }
  return h('div.panel', { id: 'live' }, h('h2', 'Say something to everyone, now'),
    h('p.help', 'Record up to 10 seconds and every player hears it. Their game loads it first, which shows a loading screen for a few seconds. For a sound without waiting, record it below once, send it, and use Play in game.'),
    h('div.row', button, live && phase === 'recording' && h('meter', { id: 'sound-level', min: 0, max: 1, value: 0, 'aria-label': 'Loudness' }),
      live && phase === 'recording' && h('span.help', { id: 'sound-time' }, `0 of ${RECORD_SECONDS} seconds`)),
    !heard && h('p.help', 'This needs the server on, with someone playing.'),
    h('div.row', h('label.help', { for: 'live-key' }, 'Shortcut while you play'),
      select({ id: 'live-key', value: app.state.app.liveKey, options: SHORTCUTS, onchange: (e) => act(null, () => call('setPreferences', { liveKey: e.target.value })).then(() => render()) })),
    h('p.help', 'Press it once to record and again to send; a beep tells you. It works while Minecraft is in front, as long as this app is open.'));
}

function soundsPage() {
  const { sounds, server, features } = app.state;
  const all = offeredSounds();
  if (!studio.mics) findMicrophones().then(() => studio.mics.length && render());
  if (!all.some((sound) => sound.id === studio.id)) studio.id = nextSound();
  const chosen = all.find((sound) => sound.id === studio.id);
  const done = all.filter((sound) => takesOf(sound.id).length).length;
  const running = server.state === 'running';
  const off = features?.find((module) => module.id === 'sounds')?.status === 'off' && app.state.waitingSettings['sounds.enabled'] !== 'on';
  const still = studio.phase === 'idle' || studio.phase === 'ready';
  const row = (sound) => {
    const own = takesOf(sound.id);
    return h('div.line',
      h('div', h('strong', sound.name), h('span.help', ` ${sound.hint}`),
        own.map((take, i) => h('div.row.take',
          h('span.help', own.length > 1 ? `Recording ${i + 1}` : 'Your recording'),
          h('button.small', { id: `take-play-${take.file}`, onclick: (event) => act(event, async () => playSamples(await toSamples((await call('readTake', take.file)).slice().buffer))) }, 'Listen'),
          h('button.small', { id: `take-remove-${take.file}`, onclick: async (event) => {
            const button = { currentTarget: event.currentTarget };
            if (await confirmFirst({ title: 'Delete this recording?', text: own.length > 1 ? 'The other recordings of this sound stay.' : 'The game then plays its own sound again.', yes: 'Delete', danger: true })) act(button, () => call('removeTake', take.file));
          } }, 'Delete')))),
      h('div.row',
        running && !voice() && server.players.length > 0 && own.length > 0 && h('button.small', { id: `sound-all-${sound.id}`, title: 'Everyone on the server hears it once', onclick: (event) => act(event, () => call('playForAll', sound.id)) }, 'Play in game'),
        h('button.small', { id: `sound-choose-${sound.id}`, disabled: !still, onclick: () => { chooseSound(sound.id); $('page').scrollTop = 0; } }, own.length ? 'Add another' : 'Record')));
  };
  // Friends who are on now, and those who have recordings already.
  const friends = [...new Set([...app.state.sounds.takes.map((take) => take.voice), ...server.players.map((player) => player.name.toLowerCase())])].filter(Boolean).sort();
  if (voice() && !friends.includes(voice())) friends.push(voice());
  const whose = (name) => { app.values.voice = name; chooseSound(null); render(); };
  return h('section', head('Own sounds', h('button', { id: 'sounds-back', onclick: () => go('worlds') }, 'Back to Worlds')),
    h('p.lead', 'Be the pig. What you record here is heard in the game: in the worlds with the twist “Our own sounds”, or everywhere when no world has it.'),
    livePanel(),
    h('div.panel.lines', h('h2', 'Whose sounds?'),
      h('div.row',
        select({ id: 'sound-voice', value: voice(), options: [['', 'The game’s: pigs, doors, creepers…'], ...friends.map((name) => [name, `${name}’s own voice`])], onchange: (e) => whose(e.target.value) }),
        h('input', { id: 'sound-friend', maxLength: 16, placeholder: 'A friend’s Minecraft name', 'aria-label': 'Minecraft name of a friend', onkeydown: (e) => { if (e.key === 'Enter') $('sound-friend-add').click(); } }),
        h('button', { id: 'sound-friend-add', onclick: () => { const name = $('sound-friend').value.trim().toLowerCase(); if (/^[a-z0-9_]{1,16}$/.test(name)) whose(name); else notice('error', 'That is not a Minecraft name.'); } }, 'Add')),
      h('p.help', 'Each friend can have their own ouch, death cry, munching and new-level cheer. These play in worlds with the twist.')),
    off && done > 0 && h('div.panel.warn', h('p', 'Own sounds are switched off, so players hear the usual ones.'),
      h('div.row', h('button.primary', { id: 'sounds-on', onclick: (event) => act(event, () => call('setFeature', 'sounds.enabled', true)) }, 'Switch them on'))),
    !off && sounds.waiting && h('div.panel.line', h('div', h('strong', 'Players do not have your last changes yet'), h('p.help', 'Their game stands still for a few seconds while it loads them, so send them once you are done.')),
      h('div.row', h('button.primary', { id: 'sounds-give', onclick: async (event) => { const text = await act(event, () => call('giveSounds')); if (text) notice('ok', text); } }, 'Send now'))),
    studioPanel(chosen),
    h('div.panel', h('h2', voice() ? `${done} of ${all.length} sounds in ${voice()}’s voice` : `${done} of ${all.length} sounds are yours`),
      h('progress', { value: done, max: all.length, 'aria-label': 'Sounds recorded' }),
      h('p.help', 'When a player joins, Minecraft asks whether to download the sounds of this server. They have to press Yes. Your recordings go to everyone who joins, so ask your friends before you use their voice.')),
    sounds.list.map((group) => ({ ...group, sounds: group.sounds.filter((sound) => all.some((one) => one.id === sound.id)) })).filter((group) => group.sounds.length).map((group) => h('div.panel.lines', h('h2', group.group), group.sounds.map(row))));
}
