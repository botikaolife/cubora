'use strict';

/* What counts for the launcher itself: how it looks, and its updates. */

/** Whether it opens with the computer is known by the system, not by the launcher. */
async function readAutostart() {
  try {
    app.values.autostart = await call('autostart');
    if (app.page === 'launcher') render();
  } catch { /* the switch is then not offered */ }
}

function trayPanel(tray, set) {
  const { autostart } = app.values;
  return h('div.panel.lines', { id: 'tray' }, h('h2', 'Closing the window'),
    h('label.line', h('span', h('strong', 'Keep running in the tray'), h('span.help.block', 'When you close the window, the launcher and your servers go on. Its icon next to the clock opens the window again, and its menu closes everything.')),
      toggle({ id: 'tray-on', checked: tray, label: 'Keep running in the tray', onchange: (e) => set({ tray: e.target.checked }) })),
    autostart?.possible && h('label.line', h('span', h('strong', 'Open with Windows'), h('span.help.block', tray ? 'It opens in the tray, without its window. Servers are not started by themselves.' : 'Servers are not started by themselves.')),
      toggle({ id: 'autostart-on', checked: autostart.on, label: 'Open with Windows', onchange: (e) => act(null, async () => { app.values.autostart = await call('setAutostart', e.target.checked); render(); }) })));
}

function launcherPage() {
  const { app: preferences, themes, version, canUpdate } = app.state;
  const set = (changes) => act(null, () => call('setPreferences', changes));
  return h('section', head('Launcher', !app.state.open && h('button', { id: 'back', onclick: () => go(startPage()) }, 'Back')),
    h('div.panel', h('h2', 'Language'), languageChoices(), translateNote()),
    h('div.panel', h('h2', 'Theme'),
      h('div.choices', { role: 'radiogroup', 'aria-label': 'Theme' }, themes.map((one) => h('button.choice', {
        id: `theme-${one.id}`, type: 'button', role: 'radio', 'aria-checked': String(one.id === preferences.theme), onclick: () => set({ theme: one.id }),
      }, h('strong', one.name), h('span', one.about))))),
    trayPanel(preferences.tray, set),
    app.state.open && h('div.panel.line', h('div', h('strong', 'Tour'), h('p.help', 'A short walk through the menu, page by page.')),
      h('button', { id: 'tour-again', onclick: () => startTour() }, 'Show the tour again')),
    canUpdate && h('div.panel.line', h('div', h('strong', 'Update the launcher'), h('p.help', 'Gets only what changed, then closes and opens again. Your servers stay as they are.')),
      updateLauncherButton('Look for an update')),
    h('div.panel', h('h2', 'Licence'),
      h('p', 'Cubora by botikaolife and contributors.'),
      h('p.help', 'Free software under the AGPL, version 3 or later, without any warranty. You may share and change it if you keep the source code open and this credit.'),
      h('div.row', link('source', 'Source code'), link('licence', 'Licence and terms'))),
    h('p.small', `Cubora Launcher ${version}. These choices are for this computer and count for all your servers.`));
}
