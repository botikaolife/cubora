'use strict';

/**
 * The buttons of the phone. Each one does up to ten things in a row. Everything that comes from a phone is checked
 * here, and only what is in these tables, or a command somebody typed as one, reaches the console.
 */

const crypto = require('node:crypto');
const { UserError } = require('./net');

const MAX_BUTTONS = 60;
const MAX_STEPS = 10;
const MAX_WAIT = 30;
const COLOURS = ['green', 'blue', 'purple', 'red', 'orange', 'grey'];
const PLAYER = /^\.?[A-Za-z0-9_]{1,17}$/;

/** What a step can be. "options" are the choices, "text" is what the user types, "number" a range. */
const STEPS = [
  { id: 'sky', name: 'Time or weather', options: { morning: 'Morning', noon: 'Noon', evening: 'Evening', night: 'Night', clear: 'Clear weather', rain: 'Rain', thunder: 'Thunder' } },
  { id: 'say', name: 'Write in the chat', text: 200 },
  { id: 'title', name: 'Big text on every screen', text: 60 },
  { id: 'give', name: 'Give everyone', options: { cooked_beef: 'Food', torch: 'Torches', iron_ingot: 'Iron', diamond: 'Diamonds', golden_apple: 'Golden apples', ender_pearl: 'Ender pearls', firework_rocket: 'Fireworks', cake: 'Cake' } },
  { id: 'effect', name: 'Everyone gets', options: { heal: 'Full health and no hunger', speed: 'Speed', jump_boost: 'High jumps', night_vision: 'Night vision', glowing: 'A glow', levitation: 'Floating', slow_falling: 'Slow falling', clear: 'No effects any more' } },
  { id: 'sound', name: 'Play a sound', options: { 'ui.toast.challenge_complete': 'Fanfare', 'entity.player.levelup': 'Level up', 'block.bell.use': 'Bell', 'entity.ender_dragon.growl': 'Dragon', 'entity.creeper.primed': 'Creeper', 'entity.wither.spawn': 'Wither', 'ambient.cave': 'Cave noise', 'entity.ghast.scream': 'Ghast', 'entity.pig.ambient': 'Pig' } },
  { id: 'fun', name: 'Something funny', options: { sheep: 'It rains sheep', chickens: 'It rains chickens', lightning: 'Lightning near everyone', fireworks: 'A firework over everyone' } },
  { id: 'server', name: 'The server', options: { start: 'Start', stop: 'Stop', restart: 'Restart', backup: 'Make a backup' } },
  { id: 'wait', name: 'Wait seconds', number: [1, MAX_WAIT] },
  { id: 'command', name: 'A command of your own', text: 500 },
];

/** Amounts that make sense for what is given to everyone. */
const AMOUNTS = { cooked_beef: 16, torch: 32, iron_ingot: 16, diamond: 3, golden_apple: 2, ender_pearl: 4, firework_rocket: 16, cake: 1 };

/* "minecraft:" in front, because other plugins have commands of the same names. */
const atEveryone = (command) => `minecraft:execute at @a run ${command}`;
const rain = (animal) => [[0, 0], [3, 1], [-3, 2], [1, -3], [-2, -3], [4, -2]].map(([x, z]) => atEveryone(`summon minecraft:${animal} ~${x || ''} ~8 ~${z || ''}`));

const COMMANDS = {
  say: (text) => [`minecraft:say ${text}`],
  title: (text) => [`minecraft:title @a title ${JSON.stringify({ text })}`],
  give: (item) => [`minecraft:give @a minecraft:${item} ${AMOUNTS[item]}`],
  effect: (effect) => (effect === 'heal' ? ['minecraft:effect give @a minecraft:instant_health 1 10', 'minecraft:effect give @a minecraft:saturation 5 10']
    : effect === 'clear' ? ['minecraft:effect clear @a']
      : [`minecraft:effect give @a minecraft:${effect} ${effect === 'levitation' ? 5 : 120} 1`]),
  sound: (sound) => [`minecraft:execute as @a at @s run playsound minecraft:${sound} master @s`],
  fun: (what) => ({
    sheep: rain('sheep'),
    chickens: rain('chicken'),
    lightning: [atEveryone('summon minecraft:lightning_bolt ~7 ~ ~7')],
    fireworks: [atEveryone('summon minecraft:firework_rocket ~ ~2 ~')],
  })[what],
  command: (text) => [text],
};

/** What a player's buttons do, by name of the action. The other player only for going to somebody. */
const TO_PLAYER = {
  goto: (name, other) => [`minecraft:tp ${name} ${other}`],
  bring: (name, other) => [`minecraft:tp ${other} ${name}`],
  survival: (name) => [`minecraft:gamemode survival ${name}`],
  creative: (name) => [`minecraft:gamemode creative ${name}`],
  adventure: (name) => [`minecraft:gamemode adventure ${name}`],
  spectator: (name) => [`minecraft:gamemode spectator ${name}`],
  heal: (name) => [`minecraft:effect give ${name} minecraft:instant_health 1 10`, `minecraft:effect give ${name} minecraft:saturation 5 10`],
  food: (name) => [`minecraft:give ${name} minecraft:cooked_beef 16`],
  ...Object.fromEntries(['sound', 'song', 'lag', 'boom', 'ban', 'spin', 'chickens', 'vanish', 'stop'].map((prank) => [`troll-${prank}`, (name) => [`troll ${name} ${prank}`]])),
};

const newId = () => crypto.randomBytes(4).toString('hex');
const plain = (text, max) => String(text ?? '').replace(/[\u0000-\u001f\u007f§]/g, ' ').trim().slice(0, max);

/** What a new server starts with. All of it can be changed on the phone. */
const DEFAULTS = [
  { id: 'day', name: 'New day', icon: '🌅', colour: 'orange', steps: [{ do: 'sky', value: 'morning' }, { do: 'sky', value: 'clear' }, { do: 'give', value: 'cooked_beef' }, { do: 'say', value: 'A new day! There is food for everyone.' }] },
  { id: 'food', name: 'Food for all', icon: '🍖', colour: 'green', steps: [{ do: 'give', value: 'cooked_beef' }] },
  { id: 'heal', name: 'Heal all', icon: '❤️', colour: 'red', steps: [{ do: 'effect', value: 'heal' }] },
  { id: 'party', name: 'Party', icon: '🎉', colour: 'purple', steps: [{ do: 'title', value: 'Party!' }, { do: 'sound', value: 'ui.toast.challenge_complete' }, { do: 'fun', value: 'fireworks' }] },
  { id: 'sheep', name: 'Sheep rain', icon: '🐑', colour: 'blue', steps: [{ do: 'fun', value: 'sheep' }] },
  { id: 'creeper', name: 'Creeper!', icon: '💥', colour: 'green', steps: [{ do: 'sound', value: 'entity.creeper.primed' }] },
];

function checkStep(step) {
  const kind = STEPS.find((one) => one.id === step?.do);
  if (!kind) throw new UserError('Unknown step.');
  if (kind.options) {
    if (!Object.hasOwn(kind.options, step.value)) throw new UserError('Choose one from the list.');
    return { do: kind.id, value: step.value };
  }
  if (kind.number) {
    const value = Number(step.value);
    if (!Number.isInteger(value) || value < kind.number[0] || value > kind.number[1]) throw new UserError(`Enter a whole number from ${kind.number[0]} to ${kind.number[1]}.`);
    return { do: kind.id, value };
  }
  let value = plain(step.value, kind.text);
  if (kind.id === 'command') value = value.replace(/^\/+/, '');
  if (!value) throw new UserError('Fill in every step, or take it out.');
  return { do: kind.id, value };
}

/** The whole set of buttons as the phone sends it back. */
function check(buttons) {
  if (!Array.isArray(buttons) || buttons.length > MAX_BUTTONS) throw new UserError(`A server can have up to ${MAX_BUTTONS} buttons.`);
  const taken = new Set();
  return buttons.map((one) => {
    const name = plain(one?.name, 24);
    if (!name) throw new UserError('Give the button a name.');
    if (!Array.isArray(one.steps) || !one.steps.length) throw new UserError('Choose what the button does.');
    if (one.steps.length > MAX_STEPS) throw new UserError(`A button can do up to ${MAX_STEPS} things.`);
    let id = /^[a-z0-9]{1,16}$/.test(one.id) ? one.id : newId();
    while (taken.has(id)) id = newId();
    taken.add(id);
    return { id, name, icon: [...plain(one.icon, 16)].slice(0, 8).join('') || '⭐', colour: COLOURS.includes(one.colour) ? one.colour : 'grey', steps: one.steps.map(checkStep) };
  });
}

function toPlayer(action, name, other) {
  if (!Object.hasOwn(TO_PLAYER, action)) throw new UserError('Unknown action.');
  const both = ['goto', 'bring'].includes(action);
  if (!PLAYER.test(name) || (both && !PLAYER.test(other))) throw new UserError('That is not a Minecraft name.');
  return TO_PLAYER[action](name, other);
}

module.exports = { COLOURS, COMMANDS, DEFAULTS, MAX_STEPS, STEPS, check, toPlayer };
