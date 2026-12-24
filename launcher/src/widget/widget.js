'use strict';

/* Draws the widget. */

const STATES = { stopped: 'Off', starting: 'Starting', running: 'On', stopping: 'Stopping' };
const bridge = window.cuboraWidget;
const at = (id) => document.getElementById(id);

function draw(value) {
  const { state } = value;
  at('card').className = state;
  at('name').textContent = value.name || 'Cubora';
  at('state').lastElementChild.textContent = !value.name ? 'No server yet' : STATES[state];
  const { players } = value;
  at('players').hidden = state !== 'running';
  at('players').textContent = `${players.length}${value.max ? ` of ${value.max}` : ''} playing${players.length ? `: ${players.join(', ')}` : ''}`;
  at('memory').hidden = !value.memory;
  at('memory').textContent = value.memory ? `Memory: ${(value.memory / 1024 ** 3).toFixed(1)} GB` : '';
  at('address-line').hidden = !value.address;
  at('address').textContent = value.address || '';
}

async function update() {
  draw(await bridge.status());
}

at('copy').onclick = async () => {
  await bridge.copy();
  at('copy').textContent = 'Copied';
  setTimeout(() => { at('copy').textContent = 'Copy'; }, 1500);
};
at('show').onclick = () => bridge.show();
at('hide').onclick = () => bridge.hide();
update();
setInterval(update, 5000);
