'use strict';

/* Building the Discord server from the launcher: the questions, the preview and the old channels of /setup. */

const PART_NAMES = { welcome: 'Welcome', rules: 'Rules', 'how-to-join': 'Server address', tutorial: 'Tutorial', help: 'Support', tickets: 'Ticket buttons', 'staff-chat': 'Staff chat' };

const plan = () => (app.values.plan ||= {});

/** Asks what a build would do. With nothing given, the answers are those of the last time. */
async function readPlan(changes = null) {
  if (app.state.server.state !== 'running') return;
  const mine = plan();
  const server = app.state.open;
  const turn = mine.turn = (mine.turn || 0) + 1; // of several quick clicks only the last one counts
  await act(null, async () => {
    // While a build runs the list is not asked again every few seconds: Discord allows only so much.
    if (!mine.guilds?.length || !mine.building) mine.guilds = (await patiently('botServers')).map((one) => ({ id: one.id, name: one.name }));
    if (!mine.guilds.some((one) => one.id === mine.guild)) mine.guild = mine.guilds[0]?.id;
    if (!mine.guild) return;
    const given = changes && mine.setup ? { ...mine.setup.choices, ...changes } : mine.setup?.id === mine.guild ? mine.setup.choices : undefined;
    // Who it is for brings its usual parts.
    if (changes?.audience) delete given.uses;
    const setup = await call('readDiscordSetup', mine.guild, given);
    if (server !== app.state.open || mine !== plan() || turn !== mine.turn) return;
    mine.setup = setup;
    mine.away = new Set([...(mine.away || [])].filter((id) => setup.old.some((one) => one.id === id)));
  });
  if (mine.building && !mine.setup?.working) {
    mine.ask = true; // the build is done: what is left over gets a question
    readDiscord(); // the channels have new names
  }
  mine.building = Boolean(mine.setup?.working);
  if (app.page === 'discord') render();
  if (mine.setup?.working && mine === plan()) {
    clearTimeout(mine.timer);
    mine.timer = setTimeout(() => app.page === 'discord' && readPlan(), 2000);
  }
}

function buildTab() {
  const { server } = app.state;
  if (server.state !== 'running') return h('div.panel', h('p', server.state === 'stopped' ? 'The bot builds your Discord server, and it is online while your Minecraft server is on.' : 'One moment…'), h('div.row', server.state === 'stopped' && powerButtons()));
  const { guilds, guild, setup } = plan();
  if (!guilds) return h('div.panel', h('p', 'Looking at your Discord server…'));
  if (!guilds.length) return h('div.panel', h('p', 'The bot is in no Discord server yet.'), inviteBox(openInvite), h('div.row', again()));
  return [
    !setup?.built && !setup?.working && h('div.panel', h('h2', 'Build your Discord server'), h('p', 'Answer a few questions, look at the preview at the bottom, then press Build it. Nothing is made before that.')),
    guilds.length > 1 && field('Discord server', select({ id: 'plan-guild', value: guild, options: guilds.map((one) => [one.id, one.name]), onchange: (e) => { Object.assign(plan(), { guild: e.target.value, setup: null, away: new Set() }); render(); readPlan(); } })),
    !setup ? h('div.panel', h('p', 'The bot did not answer yet. After the start it needs a moment.'), h('div.row', again()))
      : setup.working ? h('div.panel', h('h2', 'Building your Discord server'), h('p', setup.working), h('progress'), h('p.help', 'This takes a minute or two. Discord limits how fast channels can be made.'))
        : [setup.last && lastBuild(setup.last), leftovers(setup), !setup.address && noAddress(), questions(setup), preview(setup), oldOnes(setup), h('div.row', buildButton(setup), again()), messages(setup)],
  ];
}

/** Asked once after a build: what was there before and is no part of the new server. Roles are only in the list below. */
function leftovers(setup) {
  const left = setup.old.filter((one) => one.kind !== 'role');
  if (!plan().ask || !left.length) return null;
  const names = left.map((one) => one.name).join(', ');
  return h('div.panel', h('h2', 'Some old channels are left'), h('p', `These are not part of the new server: ${names}.`),
    h('p.help', 'Delete them, or keep them as they are?'),
    h('div.row',
      h('button.danger', {
        id: 'left-delete',
        onclick: async (event) => {
          const button = event.currentTarget;
          if (!(await confirmFirst({ title: `Delete ${left.length} old?`, danger: true, yes: 'Delete', text: `This deletes for good, with all messages: ${names}.` }))) return;
          act({ currentTarget: button }, async () => {
            await call('buildDiscord', setup.id, setup.choices, left.map((one) => one.id));
            Object.assign(plan(), { ask: false, away: new Set() });
            await readPlan();
          });
        },
      }, 'Delete them'),
      h('button', { id: 'left-keep', onclick: () => { plan().ask = false; render(); } }, 'Keep them')));
}

const noAddress = () => h('div.panel', h('h2', 'No server address yet'),
  h('p.help', 'Discord shows the address your friends join with. Get one with the address for friends on the Home page, or type it under the Settings tab here, in Joining Minecraft. It can be done after building too.'));

const again = () => h('button', { id: 'plan-again', onclick: () => readPlan() }, 'Look again');

/** Discord's own marks have no meaning here. */
const plainText = (text) => String(text || '').replace(/\*\*|`/g, '').replace(/<[#@]&?\d+>/g, 'its channel or role');

function lastBuild(last) {
  return h('div.panel', h('h2', last.title), h('p', plainText(last.text)),
    last.fields.map((one) => h('details', h('summary', one.name), h('p.lines', plainText(one.text)))));
}

function questions({ choices, audiences, sizes, uses, looks }) {
  const cards = (key, list) => h('div.cards', { role: 'group' }, list.map((one) => h('button.card', {
    id: `plan-${key}-${one.key}`, 'aria-pressed': String(choices[key] === one.key), onclick: () => readPlan({ [key]: one.key }),
  }, h('strong', `${one.emoji} ${one.label}`), h('span.help', one.about))));
  return h('div.panel',
    h('h2', 'Style'), h('p.help', 'This is how the general channel looks.'),
    h('div.cards.looks', { role: 'group' }, looks.map((look) => h('button.card', { id: `plan-look-${look.id}`, title: look.name, 'aria-pressed': String(choices.look === look.id), onclick: () => readPlan({ look: look.id }) }, h('strong', look.sample)))),
    h('h2', 'Who is it for?'), cards('audience', audiences),
    h('h2', 'How many people?'), cards('size', sizes),
    h('h2', 'What do you want in it?'),
    uses.map((use) => h('label.line.setting', h('span', `${use.emoji} ${use.label}`, h('span.help', ` ${use.about}`)), toggle({
      id: `plan-use-${use.key}`, checked: choices.uses.includes(use.key), label: use.label,
      onchange: (e) => readPlan({ uses: e.target.checked ? [...choices.uses, use.key] : choices.uses.filter((one) => one !== use.key) }),
    }))));
}

function preview(setup) {
  const mark = { new: ['new', 'new'], rename: ['renamed', 'rename'], keep: ['stays', 'keep'] };
  const line = (item) => h('li', { className: item.type }, h('span', `${item.type === 'text' ? '# ' : item.type === 'voice' ? '🔊 ' : ''}${item.name}`), h(`span.tag.${mark[item.does][1]}`, mark[item.does][0]),
    item.does === 'rename' && h('span.help', ` now ${item.was}`));
  const roles = setup.plan.filter((item) => item.type === 'role');
  return h('div.panel', h('h2', 'Check it, then press Build'),
    h('div.columns', h('ul.tree', setup.plan.filter((item) => item.type !== 'role').map(line)), h('div', h('h3', 'Ranks'), h('ul.tree', roles.map(line)))),
    setup.plan.some((item) => item.does !== 'new') && h('label.line.setting', h('span', 'Rename my old channels too', h('span.help', ' The ones that stay get the new style as well.')),
      toggle({ id: 'plan-names', checked: setup.choices.names === 'new', label: 'Rename my old channels too', onchange: (e) => readPlan({ names: e.target.checked ? 'new' : 'keep' }) })));
}

function oldOnes({ old }) {
  if (!old.length) return null;
  const away = plan().away;
  const icon = { text: '#', voice: '🔊', category: '📁', role: '@', other: '💠' };
  const channels = old.filter((one) => one.kind !== 'role');
  return h('div.panel', h('h2', 'Old channels and ranks'),
    h('p', 'These are no part of the new server. They stay, unless you tick them. A deleted channel is gone for good, with every message in it.'),
    h('div.row', h('button.small', { id: 'old-all', disabled: !channels.length, onclick: () => { plan().away = new Set([...away, ...channels.map((one) => one.id)]); render(); } }, 'Tick all channels'),
      h('button.small', { id: 'old-none', disabled: !away.size, onclick: () => { plan().away = new Set(); render(); } }, 'Tick none')),
    h('ul.ticks', old.map((one) => h('li', h('label', h('input', {
      id: `old-${one.id}`, type: 'checkbox', checked: away.has(one.id), onchange: (e) => { if (e.target.checked) away.add(one.id); else away.delete(one.id); render(); },
    }), ` ${icon[one.kind]} ${one.name}`)))));
}

function buildButton(setup) {
  const going = setup.old.filter((one) => plan().away.has(one.id));
  return [
    setup.problems.length > 0 && h('p.help.bad', setup.problems.map(plainText).join(' ')),
    h(going.length ? 'button.danger.big' : 'button.primary.big', {
      id: 'plan-build', disabled: setup.problems.length > 0,
      onclick: async (event) => {
        const button = event.currentTarget;
        if (going.length && !(await confirmFirst({
          title: `Delete ${going.length} and build?`, danger: true, yes: `Delete ${going.length} and build`,
          text: `This deletes for good, with all messages: ${going.map((one) => one.name).join(', ')}. The new channels are made first.`,
        }))) return;
        act({ currentTarget: button }, async () => {
          await call('buildDiscord', setup.id, setup.choices, going.map((one) => one.id));
          Object.assign(plan(), { away: new Set(), building: true, ask: false });
          await readPlan();
        });
      },
    }, going.length ? `Build it and delete ${going.length} old` : setup.built ? 'Build it again' : 'Build it'),
  ];
}

/** The messages the bot keeps in its channels, posted again wherever the user wants. */
function messages(setup) {
  const mine = plan();
  const channels = app.values.discord?.guild === setup.id ? app.values.discord.channels : [];
  mine.part ||= 'tickets';
  mine.place = channels.find((one) => one.id === mine.place)?.id || channels[0]?.id;
  return h('details.panel', h('summary', 'Post a message again'),
    h('p.help', 'For example after changing the ticket reasons, which are under Settings.'),
    h('div.row', select({ id: 'post-part', value: mine.part, options: Object.entries(PART_NAMES), onchange: (e) => { mine.part = e.target.value; } }),
      select({ id: 'post-place', value: mine.place, options: channels.map((one) => [one.id, `# ${one.name}`]), onchange: (e) => { mine.place = e.target.value; } }),
      h('button', { id: 'post-now', disabled: !channels.length, onclick: (event) => act(event, async () => notice('ok', await call('postOnDiscord', setup.id, mine.part, mine.place))) }, 'Post')));
}
