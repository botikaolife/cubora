'use strict';

/** The buttons of the World page: time, weather, difficulty and a few game rules. */

const paper = require('./paper');

const COMMANDS = {
  morning: 'time set day', noon: 'time set noon', evening: 'time set 12000', night: 'time set night',
  clear: 'weather clear', rain: 'weather rain', thunder: 'weather thunder',
};

/**
 * Each switch is one game rule. Minecraft 1.21.11 renamed them, so both names are kept. "reversed" means the
 * switch is on when the rule is off.
 */
const RULES = {
  alwaysDay: { before: 'doDaylightCycle', now: 'advance_time', reversed: true },
  sameWeather: { before: 'doWeatherCycle', now: 'advance_weather', reversed: true },
  keepInventory: { before: 'keepInventory', now: 'keep_inventory', reversed: false },
  noGriefing: { before: 'mobGriefing', now: 'mob_griefing', reversed: true },
};

const ruleName = (rule, version) => (paper.compareVersions(version, '1.21.11') >= 0 ? rule.now : rule.before);

/** "Gamerule keepInventory is currently set to: false" up to 1.21; "Game rule keep_inventory is currently set to false" on 26. */
const ANSWER = /^Game ?rule (?:minecraft:)?(\w+) is (?:currently|now) set to:? (true|false)$/i;

module.exports = { ANSWER, COMMANDS, RULES, ruleName };
