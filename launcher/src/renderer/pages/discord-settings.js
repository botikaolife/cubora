'use strict';

/* The settings of each Discord server of the bot. A tab of the Features page. */

const readDiscordSettings = (id) => act(null, () => call('readDiscordSettings', id ?? null));

function discordSettingsTab() {
  const { discordSettings: known, server } = app.state;
  if (server.state !== 'running') return h('div.panel', h('p', server.state === 'stopped' ? 'Start the server to change what the bot does on Discord.' : 'One moment…'), h('div.row', server.state === 'stopped' && powerButtons()));
  const again = h('button', { id: 'discord-again', onclick: (event) => act(event, () => call('readDiscordSettings', null)) }, 'Look again');
  if (!known) return h('div.panel', h('p', 'Cubora did not tell its Discord settings. An older Cubora does not have them yet: look under Server settings, Updates.'), h('div.row', again));
  if (!known.connected || !known.servers.length) {
    return h('div.panel', h('p', known.connected ? 'The bot is in no Discord server yet. The Discord bot page has the link that invites it.' : 'The Discord bot is not connected. Set it up on the Discord bot page first.'),
      h('div.row', h('button.primary', { id: 'discord-page', onclick: () => go('discord') }, 'Discord bot'), again));
  }
  const one = known.open;
  return [
    known.servers.length > 1 && field('Discord server', select({ id: 'discord-server', value: one?.id, options: known.servers.map((s) => [s.id, s.name]), onchange: (e) => readDiscordSettings(e.target.value) })),
    one ? discordGroups(one) : h('div.panel', h('p', 'This Discord server could not be read.'), h('div.row', again)),
  ];
}

function discordGroups(server) {
  const search = (app.values.search || '').toLowerCase();
  const fits = (option) => `${option.name} ${option.about}`.toLowerCase().includes(search);
  const groups = server.groups.map((group) => ({ ...group, all: !search || group.name.toLowerCase().includes(search), options: group.options }))
    .map((group) => ({ ...group, options: group.all ? group.options : group.options.filter(fits) })).filter((group) => group.options.length);
  return h('div.modules', groups.map((group) => {
    const open = Boolean(search) || app.values.openGroup === group.id;
    return h('article.module',
      h('div.line', h('button.expand', { id: `group-${group.id}`, 'aria-expanded': String(open), onclick: () => { app.values.openGroup = open ? null : group.id; render(); } },
        h('strong', group.name), !group.running && h('span.tag', 'off for the whole server'), h('span.help', group.about))),
      open && h('div.settings',
        !group.running && h('p.help', 'You can set this up now. It starts to work when you switch the feature on under Discord.'),
        group.options.map((option) => discordOption(server, option))));
  }), !groups.length && h('p.help', 'Nothing matches.'));
}

function discordOption(server, option) {
  const id = `discord-${option.key}`;
  const set = async (value) => {
    const answer = await act(null, () => call('setOnDiscord', server.id, option.key, value));
    if (answer) notice('ok', answer);
    render(); // also puts a switch back that was refused
  };
  const usable = option.type === 'category' ? server.categories
    : option.type.startsWith('role') ? server.roles.filter((role) => option.use !== 'give' || role.give)
      : server.channels.filter((channel) => option.use === 'any' || channel[option.use]);
  const nameOf = (one) => [...server.channels, ...server.categories, ...server.roles].find((known) => known.id === one)?.name || 'Deleted';
  const chosen = option.value ? option.value.split(',') : [];
  let control;
  if (option.type === 'switch') control = toggle({ id, checked: option.value === 'on', label: option.name, onchange: (e) => set(e.target.checked) });
  else if (option.type === 'choice') control = select({ id, value: option.value, options: option.choices, onchange: (e) => set(e.target.value) });
  else if (['channel', 'category', 'role'].includes(option.type)) {
    const gone = option.value && !usable.some((one) => one.id === option.value);
    control = select({ id, value: option.value, options: [['', 'None'], ...(gone ? [[option.value, `${nameOf(option.value)} (can't be used)`]] : []), ...usable.map((one) => [one.id, one.name])], onchange: (e) => set(e.target.value) });
  } else if (['channels', 'roles'].includes(option.type)) {
    const left = usable.filter((one) => !chosen.includes(one.id));
    control = h('span.row', chosen.map((one) => h('button.small', { id: `${id}-${one}`, type: 'button', title: 'Take off', onclick: () => set(chosen.filter((other) => other !== one).join(',')) }, `${nameOf(one)} ×`)),
      left.length > 0 && select({ id, value: '', options: [['', 'Add…'], ...left.map((one) => [one.id, one.name])], onchange: (e) => e.target.value && set([...chosen, e.target.value].join(',')) }));
  } else {
    const long = option.type === 'text' && option.max > 200;
    control = h(long ? 'textarea' : 'input', {
      id, ...(long ? { rows: 3 } : { type: option.type === 'number' ? 'number' : 'text' }), min: option.type === 'number' ? option.min : undefined, max: option.type === 'number' ? option.max : undefined,
      maxLength: option.type === 'text' ? option.max : undefined, placeholder: option.fallback, value: long ? option.value.replaceAll('\\n', '\n') : option.value, onchange: (e) => set(e.target.value),
    });
  }
  // A label around several buttons would press the first one.
  return h(option.type === 'channels' || option.type === 'roles' ? 'div.line.setting' : 'label.line.setting', h('span', option.name, option.about && h('span.help', ` ${option.about}`)), control);
}
