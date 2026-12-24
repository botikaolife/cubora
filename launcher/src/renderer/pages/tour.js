'use strict';

/* One walk through everything that can be set, offered at the end of the setup. A bar on top of each page. */

const TOUR = [
  ['settings', 'How the server behaves: difficulty, players, memory. Press Save after a change.'],
  ['players', 'Who may join, and who is an operator.'],
  ['features', 'Everything the server can do. Switch on what you want.'],
  ['worlds', 'Each world with its own rules and features.'],
  ['discord', 'Your Discord server and what the bot does there.'],
  ['backups', 'Copies of your worlds, in case something goes wrong.'],
  ['join', 'The address your friends use.'],
];

function startTour() {
  app.tour = 0;
  go(TOUR[0][0]);
}

/** Null unless the page that shows is the current stop. Elsewhere the walk waits. */
function tourBar() {
  if (app.tour === undefined || app.tour === null) return null;
  const [page, text] = TOUR[app.tour];
  const last = app.tour === TOUR.length - 1;
  const stop = () => { app.tour = null; go('home'); };
  if (app.page !== page) {
    return app.page === 'home' ? h('div.panel.line.tour', h('div', h('strong', 'Going through the settings'), h('p.help', `${app.tour} of ${TOUR.length} seen.`)),
      h('div.row', h('button', { id: 'tour-stop', onclick: stop }, 'Stop'), h('button.primary', { id: 'tour-resume', onclick: () => go(page) }, 'Go on'))) : null;
  }
  return h('div.panel.line.tour',
    h('div', h('strong', `${app.tour + 1} of ${TOUR.length}: ${PAGES[page].name}`), h('p.help', text)),
    h('div.row', h('button', { id: 'tour-stop', onclick: stop }, 'Stop'),
      h('button.primary', { id: 'tour-next', onclick: () => { if (last) return stop(); app.tour++; return go(TOUR[app.tour][0]); } }, last ? 'Done' : 'Next')));
}
