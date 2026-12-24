'use strict';

/* The Discord bot of a server. */

function discordPage() {
  const { bot, server } = app.state;
  if (!bot) {
    return h('section', head('Discord bot'),
      h('div.panel', h('p', 'The bot connects your server with your Discord: chat in both directions, moderation, tickets, giveaways and more. It is online while the server is on.'),
        botSteps(app.values.token || '', (token) => { app.values.token = token; }),
        h('div.row', h('button.primary', {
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
  const info = app.values.discord || {};
  const missing = app.values.missing || [];
  const on = server.state === 'running';
  const guilds = info.guilds || [];
  const invited = guilds.length > 0;
  const step = (done, ...children) => h('li', { className: done ? 'done' : undefined }, ...children);
  return h('section', head('Discord bot'),
    h('div.panel', h('h2', bot.name),
      h('p.help', !on ? 'The bot comes online when you start the server.' : app.state.botOnline ? 'The bot is online and runs inside your server.' : 'The bot runs inside your server.'),
      h('ol.steps',
        step(info.checked && !missing.length, 'Switch on both intents on the ', link('botPage', 'Bot page'), '.',
          missing.length > 0 && h('span.help.bad', `Still off: ${missing.join(' and ')}. Switch it on, save, then press Check again. The bot can not start without it.`)),
        step(invited, 'Invite the bot to your Discord server.',
          h('span.help', invited ? `The bot is in: ${guilds.map((one) => one.name).join(', ')}.` : 'No server yet? In Discord press the + button and make one. After inviting, come back here.'),
          guilds.some((one) => !one.admin) && h('span.help.bad', 'The bot is not Administrator everywhere. Invite it again, or give its role Administrator, so it can see every channel.'),
          h('div.row', h(invited ? 'button' : 'button.primary', { onclick: (event) => act(event, () => call('openLink', 'invite')) }, invited ? 'Invite to another server' : 'Invite the bot'))),
        step(on, 'Start your Minecraft server.', !on && h('div.row', powerButtons())),
        step(false, 'Set up the channels in Discord.',
          h('span.help', 'A new, empty Discord server is built by the bot by itself. Otherwise type ', h('code', '/setup'), ' there: it asks a few questions, shows what it will make and never deletes anything. It also picks the channel that shares its chat with Minecraft.')),
        step(bot.tested, 'Send a test message.', testMessage(info))),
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
        }, 'Disconnect'))),
    botLooks(bot));
}

/** Asks Discord where the bot is and what is still missing, then draws the page again. */
async function readDiscord() {
  if (!app.state.bot) return;
  const server = app.state.open;
  await act(null, async () => {
    const { missing } = await call('checkBot');
    const guilds = await call('botServers');
    const before = app.values.discord || {};
    const guild = guilds.find((one) => one.id === before.guild)?.id || guilds[0]?.id;
    const channels = guild ? await call('botChannels', guild) : [];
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
          await call('sendBotTest', info.channel);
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

function botLooks(bot) {
  const looks = app.values.looks ||= {};
  const picker = (key, label, help) => field(label, h('div.row',
    looks[key] && h('img', { className: `preview ${key}`, src: looks[key], alt: '' }),
    h('button', {
      type: 'button',
      onclick: (event) => act(event, async () => {
        const chosen = await call('choosePicture');
        if (chosen) looks[key] = chosen;
        render();
      }),
    }, looks[key] ? 'Choose another' : 'Choose a picture')), help);
  return h('div.panel.form', h('h2', 'Name and pictures'),
    field('Name of the bot', h('input', { id: 'bot-name', type: 'text', maxLength: 32, value: looks.name ?? bot.name, oninput: (e) => { looks.name = e.target.value; } }),
      'Discord allows only a few name changes an hour.'),
    picker('avatar', 'Profile picture', 'A square PNG, JPG or GIF works best.'),
    picker('banner', 'Banner', 'The wide picture on the bot\'s profile.'),
    h('div.row', h('button.primary', {
      onclick: (event) => act(event, async () => {
        const changes = { avatar: looks.avatar, banner: looks.banner };
        if (looks.name !== undefined && looks.name.trim() !== bot.name) changes.name = looks.name;
        await call('saveBotProfile', changes);
        app.values.looks = {};
        notice('ok', 'Saved. Discord shows the change within a few minutes.');
        render();
      }),
    }, 'Save')));
}

// Coming back from the browser or from Discord: look again.
window.addEventListener('focus', () => {
  if (app.page === 'discord' && app.state?.bot) readDiscord();
});
