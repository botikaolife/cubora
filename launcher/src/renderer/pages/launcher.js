'use strict';

/* What counts for the launcher itself: how it looks, and the developer mode. */

function launcherPage() {
  const { app: preferences, themes, version } = app.state;
  const set = (changes) => act(null, () => call('setPreferences', changes));
  return h('section', head('Launcher', !app.state.open && h('button', { id: 'back', onclick: () => go(startPage()) }, 'Back')),
    h('div.panel', h('h2', 'Theme'),
      h('div.choices', { role: 'radiogroup', 'aria-label': 'Theme' }, themes.map((one) => h('button.choice', {
        id: `theme-${one.id}`, type: 'button', role: 'radio', 'aria-checked': String(one.id === preferences.theme), onclick: () => set({ theme: one.id }),
      }, h('strong', one.name), h('span', one.about))))),
    h('div.panel.line', h('div', h('strong', 'Developer mode'), h('p.help', 'Adds a Developer page with technical details, errors, files and links for building on Cubora.')),
      toggle({ id: 'developer', checked: preferences.developer, label: 'Developer mode', onchange: (e) => set({ developer: e.target.checked }) })),
    h('p.small', `Cubora Launcher ${version}. These choices are for this computer and count for all your servers.`));
}
