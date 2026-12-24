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
  const gigabytes = (bytes) => (bytes / 1024 ** 3).toFixed(1).replace(/\.0$/, '');
  at('memory').textContent = value.memory ? `Memory: ${gigabytes(value.memory)}${value.allowed ? ` of ${gigabytes(value.allowed)}` : ''} GB` : '';
  // 20 ticks a second is full speed; the same limits as on the launcher's home page.
  const { tps } = value;
  const known = tps !== null && tps !== undefined;
  at('speed').hidden = !known;
  at('speed').className = !known ? '' : tps >= 19 ? 'good' : tps >= 15 ? 'slow' : 'bad';
  at('speed').textContent = !known ? '' : tps >= 19 ? 'No lag' : tps >= 15 ? `A bit slow (${tps.toFixed(1)} TPS)` : `Lagging (${tps.toFixed(1)} TPS)`;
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
