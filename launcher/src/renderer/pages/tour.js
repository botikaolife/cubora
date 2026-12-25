'use strict';

/*
 * The tour: a walk through the menu, one page at a time, with a bar on top of the page. Where it stands is remembered on
 * this computer, so it goes on after closing the launcher or looking at another server.
 */

const TOUR = [
  ['home', 'Start and stop the server here, and see how to join it.'],
  ['discord', 'Connect a bot, then let it build your Discord server with its channels and roles.'],
  ['worlds', 'Make worlds and choose what counts in each of them.'],
  ['features', 'Everything the server can do. Switch on what you want.'],
  ['plugins', 'Add plugins made by others, from a file or from Modrinth.'],
  ['players', 'Type your friends’ names to let them in, and choose who is an operator.'],
  ['join', 'Get the address your friends type in Minecraft.'],
  ['share', 'Let friends run this server in turns, so it does not depend on your computer.'],
  ['console', 'What the server says. You can type commands here.'],
  ['backups', 'Copies of your server to go back to when something goes wrong.'],
  ['settings', 'Difficulty, players, memory and updates. Press Save after a change.'],
  ['phone', 'Look after the server from your phone.'],
  ['developer', 'Folders, versions and a problem report, for when you need help.'],
  ['launcher', 'Language, theme and updates of this app. You can start the tour again here.'],
];

/** { status: 'offered' | 'on' | 'over', at, opened: the part of the menu the tour has unfolded } */
function tourState() {
  try {
    return JSON.parse(localStorage.getItem('tour')) || {};
  } catch {
    return {};
  }
}

const saveTour = (state) => localStorage.setItem('tour', JSON.stringify(state));

/** The menu entry the tour is at, or null. */
function tourStop() {
  const { status, at } = tourState();
  return status === 'on' ? TOUR[at]?.[0] ?? null : null;
}

/** Asks once whether someone wants the tour; the question stays on Home until it is answered. */
function offerTour() {
  if (!tourState().status) saveTour({ status: 'offered' });
}

/** Shows one stop: its page, with its part of the menu unfolded. The part opened for the stop before closes again. */
function showStop(at) {
  const [page] = TOUR[at];
  const { group } = PAGES[page];
  let { opened } = tourState();
  if (opened && opened !== group) {
    foldMenu(opened, false);
    opened = null;
  }
  if (group && !unfolded.has(group)) opened = group;
  saveTour({ status: 'on', at, opened });
  go(page);
  if (group) foldMenu(group, true); // after the menu is drawn, so that it slides
  $(`nav-${page}`)?.scrollIntoView({ block: 'nearest' });
}

const startTour = () => showStop(0);

function endTour() {
  const { opened } = tourState();
  if (opened) foldMenu(opened, false);
  saveTour({ status: 'over' });
  render();
}

/** The bar above the page: the question, the current stop, or on Home the way back to it. */
function tourBar() {
  const { status, at } = tourState();
  if (!app.state.open || !PAGES[app.page].name) return null;
  const bar = (title, text, ...buttons) => h('div.panel.line.tour', h('div', h('strong', title), h('p.help', text)), h('div.row', buttons));
  const skip = () => h('button', { id: 'tour-skip', onclick: endTour }, 'Skip tour');
  if (status === 'offered' && app.page === 'home') {
    return bar('Shall we show you around?', 'A short tour of the menu, about two minutes.',
      h('button', { id: 'tour-skip', onclick: endTour }, 'No thanks'), h('button.primary', { id: 'tour-start', onclick: startTour }, 'Show me around'));
  }
  if (status !== 'on' || !TOUR[at]) return null;
  const [page, text] = TOUR[at];
  const where = `${at + 1} of ${TOUR.length}`;
  if (app.page !== page) {
    return app.page === 'home' ? bar('The tour is waiting', `Next is ${where}.`, skip(), h('button.primary', { id: 'tour-resume', onclick: () => showStop(at) }, 'Go on')) : null;
  }
  const last = at === TOUR.length - 1;
  return bar(`${where}: ${PAGES[page].name}`, text, skip(),
    h('button', { id: 'tour-back', disabled: at === 0, onclick: () => showStop(at - 1) }, 'Back'),
    h('button.primary', { id: 'tour-next', onclick: () => (last ? endTour() : showStop(at + 1)) }, last ? 'Done' : 'Next'));
}
