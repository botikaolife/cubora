'use strict';

/* Pairing phones that may control the servers of this launcher. */

async function readPhone() {
  try {
    app.values.phone = await call('phone');
    if (app.page === 'phone') render();
  } catch { /* the switch then waits */ }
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
      h('span.help.block', 'Big buttons for start and stop, time and weather, players and your own actions, and all the settings. The server still runs on this computer; the launcher has to be open. It works on Android and iPhone, without installing anything.')),
    toggle({ id: 'phone-on', checked: info.on, label: 'Phone control', onchange: (e) => change(null, 'setPhone', e.target.checked) })),
    info.problem && h('p.problem', { role: 'alert' }, info.problem)),
    info.on && !info.problem && (info.address ? pairPanel(info, change) : h('p.hint.warn', 'This computer is not on a network. Connect it to your Wi-Fi or router first.')),
    info.phones.length > 0 && h('div.panel.lines', h('h2', 'Paired phones'),
      info.phones.map((one) => h('div.line', h('div', h('strong', raw(one.name)), h('p.help', `Paired ${when(one.added)}. Last used around ${when(one.seen)}.`)),
        h('button.small', { id: `remove-phone-${one.id}`, onclick: async (event) => {
          const button = { currentTarget: event.currentTarget };
          if (await confirmFirst({ title: `Remove ${one.name}?`, text: 'It can not control anything any more until you pair it again.', yes: 'Remove', danger: true })) change(button, 'removePhone', one.id);
        } }, 'Remove')))),
    info.on && h('div.panel', h('h2', 'Good to know'), h('ul',
      h('li', 'A paired phone can do nearly everything you can do here, also type commands. Only pair phones you trust.'),
      h('li', 'It works in your home network only. Nothing is opened to the internet.'),
      h('li', 'If Windows asks whether the launcher may use the network, allow it for private networks.'),
      h('li', 'If the phone says that the launcher does not answer after a restart of your router, pair it again: this computer may have a new address.'))));
}

function pairPanel(info, change) {
  if (!info.pairing) {
    return h('div.panel', h('h2', 'Pair a phone'),
      h('p', 'Connect the phone to the same Wi-Fi or router as this computer. Then show the code and scan it with the camera of the phone.'),
      info.addresses.length > 1 && field('Network', select({ id: 'phone-address', value: info.address, options: info.addresses.map((one) => [one, one]), onchange: (e) => change(null, 'usePhoneAddress', e.target.value) }), 'This computer is in several networks. If the phone can not open the page, try another one.'),
      h('div.row', h('button.primary.big', { id: 'pair-phone', onclick: (event) => change(event, 'pairPhone') }, 'Pair a phone')));
  }
  clearTimeout(app.values.pairTimer);
  app.values.pairTimer = setTimeout(readPhone, Math.max(1000, info.pairing.until - Date.now() + 500));
  return h('div.panel.pairing', h('img.qr', { src: info.pairing.code, alt: 'Code to scan with the phone' }),
    h('div.stack', h('h2', 'Scan this with your phone'),
      h('ol.steps', h('li', 'Open the camera of the phone and point it at the code.'), h('li', 'Tap the link that appears.'), h('li', 'In the menu of the browser choose Add to Home Screen, and it opens like an app.')),
      h('p.help', 'The code works for one phone and for five minutes. Do not send a picture of it to anyone.'),
      h('div.row', h('button', { id: 'stop-pairing', onclick: (event) => change(event, 'stopPairing') }, 'Cancel'))));
}
