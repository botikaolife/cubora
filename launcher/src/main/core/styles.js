'use strict';

/** MineCord's built-in server profiles, in plain words for the setup screen. The ids are what /profiles understands. */
module.exports = [
  { id: 'friends', name: 'Friends', text: 'A small private server. Homes, teleports and trading, and nobody loses items on death.' },
  { id: 'survival', name: 'Survival', text: 'Public survival with money, shops, land claims, jobs and quests.' },
  { id: 'creator', name: 'Creator', text: 'For a YouTuber or streamer and their community, with claims and chat protection.' },
  { id: 'lifesteal', name: 'Lifesteal', text: 'Every kill takes a heart. Lose the last one and you are out.' },
  { id: 'hardcore', name: 'Hardcore', text: 'Three lives, no homes and no money.' },
  { id: 'skyblock', name: 'Skyblock', text: 'Every team grows its own island.', after: '/island admin createworld' },
  { id: 'factions', name: 'Factions', text: 'Land, power, allies and enemies.' },
  { id: 'prison', name: 'Prison', text: 'Mines that refill, and ranks to climb.', after: '/mine help' },
  { id: 'creative', name: 'Creative', text: 'Everyone builds on their own plot.', after: '/plot admin createworld' },
  { id: 'minigames', name: 'Minigames', text: 'A lobby with arenas, queues and duels.', after: '/arena build' },
  { id: 'events', name: 'Events', text: 'Tournaments, treasure hunts and bosses.' },
  { id: 'roleplay', name: 'Roleplay', text: 'Characters, local chat, emotes and dice.' },
];
