'use strict';

/* Draws the widget. In the launcher's window it asks the launcher; as a wallpaper it reads status.js beside it. */

const STATES = { stopped: 'Off', starting: 'Starting', running: 'On', stopping: 'Stopping' };
const bridge = window.cuboraWidget;
const at = (id) => document.getElementById(id);

function draw(status) {
  // The launcher writes every five seconds; an old file means it is closed.
  const live = Boolean(status) && Date.now() - status.updated < 30_000;
  const value = live ? status : {};
  const state = value.state || 'stopped';
  at('card').className = state;
  at('name').textContent = value.name || 'Cubora';
  at('state').lastElementChild.textContent = !live ? 'The launcher is closed' : !value.name ? 'No server yet' : STATES[state];
  const players = value.players || [];
  at('players').hidden = state !== 'running';
  at('players').textContent = `${players.length}${value.max ? ` of ${value.max}` : ''} playing${players.length ? `: ${players.join(', ')}` : ''}`;
  at('memory').hidden = !value.memory;
  at('memory').textContent = value.memory ? `Memory: ${(value.memory / 1024 ** 3).toFixed(1)} GB` : '';
  at('address-line').hidden = !value.address;
  at('address').textContent = value.address || '';
}

function readFile() {
  const script = document.createElement('script');
  script.src = `status.js?${Date.now()}`;
  script.onload = () => { draw(window.cuboraStatus); script.remove(); };
  script.onerror = () => { draw(null); script.remove(); };
  document.head.append(script);
}

async function update() {
  if (bridge) draw(await bridge.status());
  else readFile();
}

if (bridge) {
  at('copy').onclick = async () => {
    await bridge.copy();
    at('copy').textContent = 'Copied';
    setTimeout(() => { at('copy').textContent = 'Copy'; }, 1500);
  };
  at('show').onclick = () => bridge.show();
  at('hide').onclick = () => bridge.hide();
}
update();
setInterval(update, 5000);
