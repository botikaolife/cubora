'use strict';

/* Cubora's features for the whole server. */

const isOn = (module) => {
  const waiting = app.state.waitingSettings[`${module.id}.enabled`];
  return waiting ? waiting === 'on' : !['off', 'not available right now'].includes(module.status);
};

/** The launcher's plain words for a feature, or what Cubora says when there are none. */
function describe(id, fallback) {
  const known = app.state.categories.flatMap((category) => category.features).find((feature) => feature.id === id);
  return known ? { name: known.name, text: known.text } : fallback;
}

/** Everything the installed Cubora has, in categories. What the launcher does not know comes last. */
function sorted(features) {
  const { categories } = app.state;
  const known = new Set(categories.flatMap((category) => category.features.map((feature) => feature.id)));
  const of = (category) => category.features.map((feature) => features.find((module) => module.id === feature.id)).filter(Boolean);
  return [
    ...categories.map((category) => ({ id: category.id, name: category.name, text: category.text, modules: of(category) })),
    // Worlds have their own page.
    { id: 'other', name: 'Others', text: 'Everything else.', modules: features.filter((module) => !known.has(module.id) && module.id !== 'worlds') },
  ].filter((category) => category.modules.length);
}

/** Discord and the game change the same settings, so they are read again when the page opens. */
const readSettings = () => act(null, () => call('readSettings'));

function featuresPage() {
  const { features, server, worlds } = app.state;
  if (!features) {
    return h('section', head('Features'), h('div.panel', h('p', server.state === 'stopped'
      ? 'Start the server once. Cubora then tells the launcher what it can do, and you can change it here.'
      : 'Cubora is being asked what it can do. This takes a moment after the start.'), h('div.row', server.state === 'stopped' && powerButtons())));
  }
  const search = (app.values.search || '').toLowerCase();
  const all = sorted(features);
  const onDiscord = app.values.category === 'your-discord';
  const category = all.find((one) => one.id === app.values.category) || all[0];
  const matches = (module) => `${module.name} ${module.id} ${module.description} ${Object.values(describe(module.id, {})).join(' ')} ${module.settings.map((s) => s.description).join(' ')}`.toLowerCase().includes(search);
  const shown = search ? all.flatMap((one) => one.modules).filter(matches) : category.modules;
  return h('section', head('Features', h('button', { id: 'open-kit', onclick: () => go('kit') }, 'Starter kit')),
    worlds && !onDiscord && h('p.hint', 'These switches count for the whole server. What works in which world is on the ', h('button.link', { onclick: () => go('worlds') }, 'Worlds page'), '.'),
    h('div.row.tools', h('input', { id: 'search', type: 'search', placeholder: onDiscord ? 'Search these settings' : 'Search all features', value: app.values.search || '', oninput: (e) => { app.values.search = e.target.value; render(); } })),
    (!search || onDiscord) && h('div.row.tabs', { role: 'tablist', 'aria-label': 'Categories' }, all.map((one) => h('button', {
      id: `category-${one.id}`, role: 'tab', 'aria-selected': String(!onDiscord && one === category), onclick: () => { app.values.category = one.id; render(); },
    }, one.name, h('span.count', `${one.modules.filter(isOn).length}/${one.modules.length}`))),
    h('button', { id: 'category-your-discord', role: 'tab', 'aria-selected': String(onDiscord), onclick: () => { app.values.category = 'your-discord'; render(); } }, 'Your Discord')),
    onDiscord ? [h('p.help', 'Channels, roles, welcome, log, AutoMod and more, for each Discord server. The same settings as on Discord and with /settings in the game.'), discordSettingsTab()] : [
      !search && h('div.line', h('p.help', category.text), allOnOff('page', (on) => setCategory(category, on))),
      h('div.modules', shown.map(moduleRow)),
      !shown.length && h('p.help', 'Nothing matches.')]);
}

async function setCategory(category, on) {
  if (!on && !(await confirmFirst({ title: `Switch off everything in ${category.name}?`, text: 'What players have is kept for when you switch it on again.', yes: 'All off' }))) return;
  const done = await act(null, async () => { await call('setFeatures', category.modules.map((module) => module.id), on); return true; });
  if (done) notice('ok', app.state.server.state === 'running' ? 'Done.' : 'Saved. It applies at the next start.');
  render();
}

async function changeFeature(key, value) {
  const answer = await act(null, () => call('setFeature', key, value));
  if (answer) notice(answer.ok ? 'ok' : 'warn', answer.text);
  render(); // also puts a switch back that Cubora refused
}

function moduleRow(module) {
  const open = app.values.open === module.id;
  const broken = module.status === 'failed to start' || module.status === 'waiting to start';
  const discord = module.status === 'not available right now';
  const { name, text } = describe(module.id, { name: module.name, text: module.description });
  return h('article.module',
    h('div.line',
      h('button.expand', { id: `open-${module.id}`, 'aria-expanded': String(open), onclick: () => { app.values.open = open ? null : module.id; render(); } },
        h('strong', name), broken && h('span.tag.warn', module.status), discord && h('span.tag', 'needs the Discord bot'), h('span.help', text)),
      toggle({ id: `switch-${module.id}`, checked: isOn(module), label: name, disabled: discord, onchange: (e) => changeFeature(`${module.id}.enabled`, e.target.checked) })),
    open && h('div.settings',
      module.notes.map((note) => h('p.help', h('b', `${note.label}: `), note.text)),
      module.settings.map(settingRow),
      !module.settings.length && h('p.help', 'There is nothing else to set here.')));
}

function settingRow(setting) {
  const waiting = app.state.waitingSettings[setting.key];
  const value = waiting ?? setting.value;
  const id = `set-${setting.key}`;
  const change = (e) => changeFeature(setting.key, e.target.type === 'checkbox' ? e.target.checked : e.target.value);
  const control = setting.type === 'switch' ? toggle({ id, checked: value === 'on', label: setting.description, onchange: change })
    : h('input', { id, type: setting.type === 'number' ? 'number' : 'text', min: setting.min, max: setting.type === 'number' ? setting.max : undefined,
      maxLength: setting.type === 'text' ? setting.max : undefined, value, onchange: change });
  return h('label.line.setting', h('span', setting.description, h('span.help', ` ${setting.key}`), waiting !== undefined && h('span.tag', 'at the next start')), control);
}
