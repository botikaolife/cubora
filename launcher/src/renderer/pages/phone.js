'use strict';

/* Pairing phones that may control the servers of this launcher. */

async function readPhone() {
  try {
    app.values.phone = await call('phone');
    if (app.page === 'phone') render();
  } catch { /* the switch then waits */ }
}

/** Switches phone control on where that is needed, and has a code ready to scan. */
async function showPhoneCode(event) {
  const button = { currentTarget: event?.currentTarget };
  const info = await act(button, async () => {
    let now = await call('phone');
    if (!now.on) now = await call('setPhone', true);
    if (!now.problem && !now.pairing && (now.address || now.far.state === 'on')) now = await call('pairPhone');
    return now;
  });
  if (info) app.values.phone = info;
  return Boolean(info);
}

/** For the home page, because the page itself is easy to miss in the menu. */
function phoneCard() {
  return h('div.panel.line', { id: 'phone-card' },
    h('div', h('strong', 'Control from your phone'), h('p.help', 'Start, stop, players, worlds and more on your phone. Scan a QR code and it is ready, on Android and iPhone.')),
    h('div.row', h('button.link', { id: 'phone-settings', onclick: () => go('phone') }, 'Phone control'),
      h('button.primary', { id: 'phone-code', onclick: async (event) => { if (await showPhoneCode(event)) go('phone'); } }, 'Show the QR code')));
}

function phonePage() {
  const info = app.values.phone;
  if (!info) return h('section', head('Phone control'), h('p.help', 'One moment…'));
  const change = async (event, ...request) => {
    const now = await act(event, () => call(...request));
    if (now) app.values.phone = now;
    render();
  };
  return h('section', head('Phone control'),
    h('div.panel', h('label.line', h('span', h('strong', 'Control your servers from your phone'),
      h('span.help.block', 'Start and stop, players, worlds, performance and all the settings. The server still runs on this computer; the launcher has to be open. It works on Android and iPhone.')),
    toggle({ id: 'phone-on', checked: info.on, label: 'Phone control', onchange: async (e) => {
      if (e.target.checked && !info.phones.length) { await showPhoneCode(); render(); } else change(null, 'setPhone', e.target.checked);
    } })),
    info.problem && h('p.problem', { role: 'alert' }, info.problem)),
    info.on && !info.problem && [farPanel(info, change),
      info.address || info.far.state === 'on' ? pairPanel(info, change) : h('p.hint.warn', 'This computer is not on a network. Connect it to your Wi-Fi or router first.'),
      info.far.state === 'on' && helpPanel(info, change)],
    info.phones.length > 0 && h('div.panel.lines', h('h2', 'Paired phones'),
      info.phones.map((one) => h('div.line', h('div', h('strong', raw(one.name)),
        one.only && h('p.help', h('span', one.role === 'helper' ? 'Can help with: ' : 'Can do everything with: '), raw(one.only)),
        h('p.help', `Paired ${when(one.added)}. Last used around ${when(one.seen)}.`)),
      h('button.small', { id: `remove-phone-${one.id}`, onclick: async (event) => {
        const button = { currentTarget: event.currentTarget };
        if (await confirmFirst({ title: `Remove ${one.name}?`, text: 'It can not control anything any more until you pair it again.', yes: 'Remove', danger: true })) change(button, 'removePhone', one.id);
      } }, 'Remove')))),
    info.on && h('div.panel', h('h2', 'Good to know'), h('ul',
      h('li', 'Your own phone can do nearly everything you can do here, also type commands. Only pair phones you trust.'),
      h('li', 'If Windows asks whether the launcher may use the network, allow it for private networks.'),
      info.far.on ? h('li', 'The computer has to be on, and the launcher open. A phone can not wake it up.')
        : h('li', 'If the phone says that the launcher does not answer after a restart of your router, pair it again: this computer may have a new address.'))));
}

/* What happens after the switch is turned: [text, where the bar begins, how much of it this part is]. */
const FAR_STEPS = { download: ['Downloading a small program of Cloudflare. Only the first time.', 0, 60], connect: ['Connecting to Cloudflare.', 60, 25], tell: ['Telling your phones where this computer is.', 85, 10] };

function farPanel({ far }, change) {
  const { name = 'download', done = 0, total = 0 } = far.step || {};
  const [text, from, share] = FAR_STEPS[name];
  return h('div.panel', { id: 'far' }, h('label.line', h('span', h('strong', 'From anywhere'),
    h('span.help.block', 'Your phone then also works away from home, for example on mobile data, and friends can help you from theirs. The way goes through Cloudflare, free and without an account. Only your phones can read what is sent.')),
  toggle({ id: 'phone-far', checked: far.on, label: 'From anywhere', onchange: (e) => change(null, 'setPhoneFar', e.target.checked) })),
  far.on && far.state === 'starting' && [h('p', { id: 'far-state', role: 'status' }, text), h('progress', { max: 100, value: from + share * (total ? done / total : 0) }),
    h('p.help', total && name === 'download' ? `${size(done)} of ${size(total)}` : 'This usually takes less than a minute.')],
  far.on && far.state === 'on' && h('p.good', { id: 'far-state', role: 'status' }, 'Ready. Paired phones find this computer from everywhere.'),
  far.on && far.state === 'problem' && [h('p.problem', { role: 'alert' }, far.problem), h('p.help', { id: 'far-state' }, 'It is tried again by itself.')]);
}

function helpPanel(info, change) {
  const { servers, invites } = info;
  const chosen = (app.values.invite ||= { role: 'helper' });
  if (!servers.some((one) => one.id === chosen.server)) chosen.server = servers.some((one) => one.id === app.state.open) ? app.state.open : servers[0]?.id;
  if (!servers.length) return null;
  return h('div.panel', { id: 'invite' }, h('h2', 'Invite a friend to help'),
    h('p.help', 'They get this one server on their phone. The link works for one phone and for a day; send it only to that person.'),
    servers.length > 1 && field('Server', select({ id: 'invite-server', value: chosen.server, options: servers.map((one) => [one.id, one.name]), onchange: (e) => { chosen.server = e.target.value; } })),
    field('What they may do', select({ id: 'invite-role', value: chosen.role, options: [['helper', 'Help: start, stop, players, world, backup'], ['all', 'Everything with this server']], onchange: (e) => { chosen.role = e.target.value; render(); } }),
      chosen.role === 'all' ? 'They can also type commands, add plugins, delete backups and change every setting. A plugin can do anything on this computer, so choose this only for someone you trust fully.'
        : 'They can not type commands, make operators, ban, add plugins or change settings.'),
    h('div.row', h('button.primary', { id: 'invite-make', onclick: (event) => change(event, 'invitePhone', chosen.server, chosen.role) }, 'Make an invitation link')),
    invites.map((one) => h('div.line', { className: 'line invitation' },
      h('div', h('strong', raw(one.only)), h('p.help', h('span', one.role === 'helper' ? 'Help' : 'Everything'), h('span', `, until ${when(one.until)}`))),
      h('div.row', h('button.small', { id: `copy-invite-${one.id}`, onclick: (event) => act(event, async () => { await call('copy', one.link); notice('ok', 'Copied. Send it to your friend.'); }) }, 'Copy link'),
        h('button.small', { id: `show-invite-${one.id}`, onclick: () => showInvitation(one) }, 'Show code'),
        h('button.small', { id: `drop-invite-${one.id}`, onclick: (event) => change(event, 'dropPhoneInvite', one.id) }, 'Take back')))));
}

function showInvitation({ code }) {
  const dialog = $('dialog');
  dialog.onclose = null;
  dialog.replaceChildren(h('h2', 'Scan this with the phone of your friend'), h('img.qr', { src: code, alt: 'Code to scan with the phone' }), h('div.row.end', h('button', { onclick: () => dialog.close() }, 'Close')));
  dialog.showModal();
}

function pairPanel(info, change) {
  const far = info.far.state === 'on';
  if (!info.pairing) {
    return h('div.panel', h('h2', 'Pair your phone'),
      h('p', far ? 'Show the code and scan it with the camera of your phone. It then works at home and everywhere else.' : 'Connect the phone to the same Wi-Fi or router as this computer. Then show the code and scan it with the camera of the phone.'),
      !far && info.addresses.length > 1 && field('Network', select({ id: 'phone-address', value: info.address, options: info.addresses.map((one) => [one, one]), onchange: (e) => change(null, 'usePhoneAddress', e.target.value) }), 'This computer is in several networks. If the phone can not open the page, try another one.'),
      h('div.row', h('button.primary.big', { id: 'pair-phone', onclick: (event) => change(event, 'pairPhone') }, 'Show the QR code')));
  }
  clearTimeout(app.values.pairTimer);
  app.values.pairTimer = setTimeout(readPhone, Math.max(1000, info.pairing.until - Date.now() + 500));
  return h('div.panel.pairing', h('img.qr', { src: info.pairing.code, alt: 'Code to scan with the phone' }),
    h('div.stack', h('h2', 'Scan this with your phone'),
      h('ol.steps', h('li', 'Open the camera of the phone and point it at the code.'), h('li', 'Tap the link that appears.'), h('li', 'In the menu of the browser choose Add to Home Screen, and it opens like an app.')),
      h('p.help', 'The code works for one phone and for five minutes. Do not send a picture of it to anyone.'),
      h('div.row', h('button', { id: 'stop-pairing', onclick: (event) => change(event, 'stopPairing') }, 'Cancel'))));
}
