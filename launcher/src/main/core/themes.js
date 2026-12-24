'use strict';

/**
 * The looks of the launcher. To add one: a file in renderer/themes/, its line in index.html and a line here.
 * "window" is the colour of the window before the page is drawn, the theme's --ground.
 */
const THEMES = [
  { id: 'dark', name: 'Dark', about: 'The usual look.', window: '#14181a' },
  { id: 'black', name: 'Black', about: 'Fully black, for OLED screens and dark rooms.', window: '#000000' },
  { id: 'ocean', name: 'Ocean', about: 'Deep blue with a water-blue accent.', window: '#0e1720' },
  { id: 'nether', name: 'Nether', about: 'Warm dark red and orange.', window: '#1a1112' },
  { id: 'end', name: 'End', about: 'Dark purple, like the End.', window: '#14111d' },
  { id: 'light', name: 'Light', about: 'For bright rooms.', window: '#f3f5f2' },
];

const theme = (id) => THEMES.find((one) => one.id === id) || THEMES[0];

module.exports = { THEMES, theme };
