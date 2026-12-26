'use strict';

/* The Discord bot of a server. */

function discordPage() {
  const { bot, server } = app.state;
  if (!bot) {
    return h('section', head('Discord bot'),
      h('div.panel', h('p', 'The bot connects your server with your Discord: chat in both directions, moderation, tickets, giveaways and more. It is online while the server is on.'),
        botSteps(app.values.token || '', (token) => { app.values.token = token; }),
        h('div.row', h('button.primary', {
          id: 'connect-bot',
          onclick: (event) => act(event, async () => {
            const result = await call('connectBot', app.values.token);
            app.values.token = '';
            app.values.missing = result.missing;
            notice('ok', `Connected to ${result.bot.name}.${result.restart ? ' Restart the server to bring it online.' : ''}`);
            app.values.discord = null;
            app.values.looks = {};
            await readDiscord();
            render();
          }),
        }, 'Connect'))));
  }
  const tab = app.values.botTab || 'bot';
  const tabs = { bot: 'Start here', build: 'Build the server', settings: 'Settings', looks: 'Name and pictures', write: 'Send a message' };
  return h('section', head('Discord bot'),
    h('div.row.tabs', { role: 'tablist', 'aria-label': 'Discord bot' }, Object.entries(tabs).map(([id, name]) => h('button', { id: `bot-tab-${id}`, role: 'tab', 'aria-selected': String(id === tab), onclick: () => openBotTab(id) }, name))),
    { bot: botPanel, build: buildTab, settings: botSettings, write: writeTab, looks: () => botLooks(bot) }[tab]());
}

function openBotTab(id) {
  app.values.botTab = id;
  clearProblems();
  render(true);
  readBotTab();
}

/** What a tab shows is read when it opens. */
function readBotTab() {
  const tab = app.values.botTab;
  if (tab === 'build') readPlan();
  if (tab === 'settings') readDiscordSettings(null);
  if (tab === 'looks') readLooks();
}

function openDiscordPage() {
  readDiscord();
  readBotTab();
}

function botSettings() {
  return [h('p.help', 'Everything you can set on Discord: the server address, welcome, log, tickets, AutoMod and more. '),
  h('div.row.tools', h('input', { id: 'bot-search', type: 'search', placeholder: 'Search these settings', value: app.values.search || '', oninput: (e) => { app.values.search = e.target.value; render(); } })),
  discordSettingsTab()];
}

function botPanel() {
  const { bot, server } = app.state;
  const info = app.values.discord || {};
  const missing = app.values.missing || [];
  const on = server.state === 'running';
  const guilds = info.guilds || [];
  const invited = guilds.length > 0;
  const built = Boolean(app.values.plan?.setup?.built);
  const step = (done, ...children) => h('li', { className: done ? 'done' : undefined }, ...children);
  return [h('div.panel', h('h2', bot.name),
    h('p.help', !on ? 'The bot comes online when you start the server.' : app.state.botOnline ? 'The bot is online and runs inside your server.' : 'The bot runs inside your server.'),
    h('ol.steps',
      missing.length > 0 && step(false, 'Switch on what the bot needs on its ', link('botPage', 'Bot page'), '.',
        h('span.help.bad', `Discord did not let the launcher do it. Still off: ${missing.join(' and ')}. Switch it on, save, then press Check again. The bot can not start without it.`)),
      step(invited, 'Invite the bot to your Discord server.',
        h('span.help', invited ? `The bot is in: ${guilds.map((one) => one.name).join(', ')}.` : 'No server yet? In Discord press the + button and make one. After inviting, come back here.'),
        guilds.some((one) => !one.admin) && h('span.help.bad', 'The bot is not Administrator everywhere. Invite it again, or give its role Administrator, so it can see every channel.'),
        invited ? fold('invite-again', 'Invite it again, or to another server', inviteBox(openInvite, { main: false })) : inviteBox(openInvite)),
      step(on, 'Start your Minecraft server.', !on && h('div.row', powerButtons())),
      step(built, 'Let the bot build your Discord server. This is the big one.',
        h('span.help', 'Channels, voice rooms, ranks, tickets and a tutorial. You do it all here and see everything before it is made. Nothing needs to be typed on Discord.'),
        h('div.row', h(built ? 'button' : 'button.primary.big', { id: 'to-build', disabled: !on || !invited, onclick: () => openBotTab('build') }, built ? 'Change the Discord server' : 'Build your Discord server')))),
    fold('bot-test', 'Check that the bot can write', testMessage(info))),
  h('div.row',
    h('button', {
      onclick: (event) => act(event, async () => {
        await readDiscord();
        if (app.values.discord.checked && !app.values.missing.length) notice('ok', 'Discord accepts the bot, and both intents are on.');
      }),
    }, 'Check again'),
    h('button', {
      onclick: async (event) => {
        if (await confirmFirst({ title: 'Disconnect the bot?', text: 'The launcher forgets the token. The bot stays in your Discord, but offline.', yes: 'Disconnect', danger: true })) {
          app.values.discord = null;
          act(event, () => call('forgetBot'));
        }
      },
    }, 'Disconnect'))];
}

const openInvite = (smaller) => call('openLink', smaller ? 'inviteSmaller' : 'invite');

/** Asks Discord where the bot is and what is still missing, then draws the page again. */
async function readDiscord() {
  if (!app.state.bot) return;
  const server = app.state.open;
  await act(null, async () => {
    const { missing } = await patiently('checkBot');
    const guilds = await patiently('botServers');
    const before = app.values.discord || {};
    const guild = guilds.find((one) => one.id === before.guild)?.id || guilds[0]?.id;
    const channels = guild ? await patiently('botChannels', guild) : [];
    if (server !== app.state.open) return; // another server was opened meanwhile
    app.values.missing = missing;
    app.values.discord = { ...before, checked: true, guilds, guild, channels, channel: channels.find((one) => one.id === before.channel)?.id || channels[0]?.id };
    render();
  });
}

function testMessage(info) {
  if (!info.guilds?.length || !info.channels?.length) return h('span.help', 'Possible once the bot is in your Discord server.');
  return [
    h('div.row',
      info.guilds.length > 1 && select({
        id: 'bot-guild', value: info.guild, options: info.guilds.map((one) => [one.id, one.name]),
        onchange: (e) => { info.guild = e.target.value; info.channel = null; info.sent = null; readDiscord(); },
      }),
      select({ id: 'bot-channel', value: info.channel, options: info.channels.map((one) => [one.id, `# ${one.name}`]), onchange: (e) => { info.channel = e.target.value; info.sent = null; render(); } }),
      h('button', {
        onclick: (event) => act(event, async () => {
          await patiently('sendBotTest', info.channel);
          info.sent = 'asked';
          render();
        }),
      }, 'Send')),
    info.sent === 'asked' && h('div.row', h('span', 'Did the message arrive in Discord?'),
      h('button.primary', { onclick: (event) => act(event, async () => { await call('botTestArrived'); info.sent = 'yes'; render(); }) }, 'Yes, it arrived'),
      h('button', { onclick: () => { info.sent = 'no'; render(); } }, 'No')),
    info.sent === 'yes' && h('span.help.good', 'The bot can write to your Discord. With the server on, say something in Minecraft and in that chat channel to see both directions.'),
    info.sent === 'no' && h('span.help', 'Check that you are looking at the same Discord server and channel. If it is not there, invite the bot again and send another one.'),
  ];
}

function writeTab() {
  const info = app.values.discord || {};
  if (!info.channels?.length) return h('div.panel', h('p', 'Possible once the bot is in your Discord server.'));
  return h('div.panel.form', h('h2', 'Send a message as the bot'),
    h('p.help', 'For an announcement in the bot’s name. Nothing needs this to work.'),
    field('Channel', h('div.row',
      info.guilds.length > 1 && select({ id: 'write-guild', value: info.guild, options: info.guilds.map((one) => [one.id, one.name]), onchange: (e) => { info.guild = e.target.value; info.channel = null; readDiscord(); } }),
      select({ id: 'write-channel', value: info.channel, options: info.channels.map((one) => [one.id, `# ${one.name}`]), onchange: (e) => { info.channel = e.target.value; } }))),
    field('Message', h('textarea', { id: 'write-text', rows: 5, maxLength: 2000, value: app.values.writing || '', oninput: (e) => { app.values.writing = e.target.value; } }), 'Also works while the server is off. Discord shows **bold** and links.'),
    h('div.row', h('button.primary', {
      id: 'write-send',
      onclick: (event) => act(event, async () => {
        await patiently('writeAsBot', info.channel, app.values.writing || '');
        app.values.writing = '';
        notice('ok', 'Sent.');
        render();
      }),
    }, 'Send')));
}

/** The name and pictures Discord has now. */
async function readLooks() {
  const server = app.state.open;
  const now = await act(null, () => patiently('botProfile'));
  if (!now || server !== app.state.open) return;
  app.values.looksNow = now;
  if (app.page === 'discord') render();
}

function botLooks(bot) {
  const looks = app.values.looks ||= {};
  const now = app.values.looksNow || {};
  const playing = app.state.features?.find((one) => one.id === 'statusboard')?.settings.find((one) => one.key === 'statusboard.activity')?.value;
  const picker = (key, label, help) => field(label, h('div.row',
    (looks[key] || now[key]) && h('img', { className: `preview ${key}`, src: looks[key] || now[key], alt: '' }),
    h('button', {
      type: 'button', id: `pick-${key}`,
      onclick: (event) => act(event, async () => {
        const chosen = await call('choosePicture');
        if (chosen) looks[key] = chosen;
        render();
      }),
    }, looks[key] || now[key] ? 'Choose another' : 'Choose a picture'),
    looks[key] && h('span.tag', 'not saved yet')), help);
  return h('div.panel.form', h('h2', 'Name and pictures'),
    field('Name of the bot', h('input', { id: 'bot-name', type: 'text', maxLength: 32, value: looks.name ?? now.name ?? bot.name, oninput: (e) => { looks.name = e.target.value; } }),
      'Discord allows only a few name changes an hour.'),
    field('Playing', h('input', { id: 'bot-playing', type: 'text', maxLength: 100, disabled: playing === undefined, value: looks.playing ?? playing ?? '', oninput: (e) => { looks.playing = e.target.value; } }),
      playing === undefined ? 'Start the server once to change this.' : 'Stands under the bot\'s name on Discord. {players} and {max} are filled in.'),
    picker('avatar', 'Profile picture', 'Square. PNG, JPG, or a GIF that moves.'),
    picker('banner', 'Banner', 'The wide picture on the bot\'s profile. It can move too.'),
    h('div.row', h('button.primary', {
      id: 'save-looks',
      onclick: (event) => act(event, async () => {
        const changes = { avatar: looks.avatar, banner: looks.banner };
        if (looks.name !== undefined && looks.name.trim() !== (now.name ?? bot.name)) changes.name = looks.name;
        if (looks.playing !== undefined && looks.playing !== playing) {
          const answer = await call('setFeature', 'statusboard.activity', looks.playing.trim());
          if (!answer.ok) throw new Error(answer.text);
        }
        if (Object.values(changes).some(Boolean)) await patiently('saveBotProfile', changes);
        app.values.looksNow = { ...now, ...(looks.avatar && { avatar: looks.avatar }), ...(looks.banner && { banner: looks.banner }), ...(changes.name && { name: changes.name }) };
        app.values.looks = {};
        notice('ok', 'Saved. Discord shows it within a few minutes.');
        render();
      }),
    }, 'Save')));
}

// Coming back from the browser or from Discord: look again.
window.addEventListener('focus', () => {
  if (app.page === 'discord' && app.state?.bot) readDiscord();
});
