'use strict';

/*
 * The tour: a walk through the menu, one page at a time, with a bar on top of the page. Where it stands is remembered on
 * this computer, so it goes on after closing the launcher or looking at another server.
 */

const TOUR = [
  ['home', 'Your server is here: start and stop it, and copy the address your friends type to join.'],
  ['join', 'Play together: get an address that works from anywhere. Who may join is on the Players page.'],
  ['worlds', 'Something new to play: One Block, Manhunt, Challenges and more, each in a world of its own.'],
  ['features', 'Switch on homes, money, minigames and more. What is off is simply not there.'],
  ['discord', 'Optional: your own bot joins the game chat with Discord and can build your Discord server.'],
  ['phone', 'Scan a code with your phone, then look after the server from the sofa. That is all!'],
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
    return bar('Shall we show you around?', 'Six short stops: play, invite friends, and the fun parts.',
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
