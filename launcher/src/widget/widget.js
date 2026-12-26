'use strict';

/* Draws the widget. */

const STATES = { stopped: 'Off', starting: 'Starting', running: 'On', stopping: 'Stopping' };
const bridge = window.cuboraWidget;
const at = (id) => document.getElementById(id);

function draw(value) {
  const { state } = value;
  at('card').className = state;
  at('name').textContent = value.name || 'Cubora';
  at('state').lastElementChild.textContent = t(!value.name ? 'No server yet' : STATES[state]);
  const { players } = value;
  at('players').hidden = state !== 'running';
  at('players').textContent = `${t(`${players.length}${value.max ? ` of ${value.max}` : ''} playing`)}${players.length ? `: ${players.join(', ')}` : ''}`;
  at('memory').hidden = !value.memory;
  const gigabytes = (bytes) => (bytes / 1024 ** 3).toFixed(1).replace(/\.0$/, '');
  at('memory').textContent = value.memory ? t(`Memory: ${gigabytes(value.memory)}${value.allowed ? ` of ${gigabytes(value.allowed)}` : ''} GB`) : '';
  // 20 ticks a second is full speed; the same limits as on the launcher's home page.
  const { tps } = value;
  const known = tps !== null && tps !== undefined;
  at('speed').hidden = !known;
  at('speed').className = !known ? '' : tps >= 19 ? 'good' : tps >= 15 ? 'slow' : 'bad';
  at('speed').textContent = !known ? '' : t(tps >= 19 ? 'No lag' : tps >= 15 ? `A bit slow (${tps.toFixed(1)} TPS)` : `Lagging (${tps.toFixed(1)} TPS)`);
  at('address-line').hidden = !value.address;
  at('address').textContent = value.address || '';
  at('bedrock').hidden = !value.bedrock;
  at('bedrock').textContent = value.bedrock ? t(`Bedrock: ${value.bedrock.address}, port ${value.bedrock.port}`) : '';
}

/* The fixed words of the page, taken once, and again after another language was chosen. */
const FIXED = [['copy', 'Copy'], ['show', 'Open Cubora']];

async function update() {
  useWords(await bridge.words());
  for (const [id, text] of FIXED) if (at(id).textContent !== t('Copied')) at(id).textContent = t(text);
  at('hide').title = t('Hide the widget');
  draw(await bridge.status());
}

at('copy').onclick = async () => {
  await bridge.copy();
  at('copy').textContent = t('Copied');
  setTimeout(() => { at('copy').textContent = t('Copy'); }, 1500);
};
at('show').onclick = () => bridge.show();
at('hide').onclick = () => bridge.hide();
update();
setInterval(update, 5000);
