'use strict';

/* The Performance tab: how the server does now and did in the last two hours, and which world is the heaviest. */

const RANGES = [[10, '10 minutes'], [30, '30 minutes'], [120, '2 hours']];

async function readNumbers() {
  if (app.state?.server?.state !== 'running') return;
  const id = app.state.open;
  try {
    const [stats, past, load] = await Promise.all(['stats', 'history', 'worldLoad'].map((one) => phoneLink.send(one, id)));
    if (app.state.open !== id) return;
    Object.assign(app.values, { stats: stats.value, past: past.value, load: load.value });
    if (app.page === 'numbers' && !app.values.touching) $('numbers')?.replaceWith(numbersPart());
  } catch { /* the next look says what is wrong */ }
}

function numbersTab() {
  const range = app.values.range || 10;
  return h('section', h('h1', 'Performance'),
    !running() ? h('p.hint', app.state.server.state === 'stopped' ? 'Start the server to see how it does.' : 'One moment…') : [
      h('div.levels.three', { role: 'group', 'aria-label': 'Time' }, RANGES.map(([minutes, name]) => h('button', { id: `range-${minutes}`, 'aria-pressed': String(minutes === range), onclick: () => { app.values.range = minutes; render(); } }, name))),
      numbersPart()]);
}

const percent = (value) => `${Math.round(value)}%`;

function numbersPart() {
  const { stats, past = [], load } = app.values;
  const { memoryMb, server } = app.state;
  const from = Date.now() - (app.values.range || 10) * 60_000;
  // Newest last. The live value stands at the end, so that the number and the line agree.
  const all = [...past.filter((one) => one.at >= from), ...(stats ? [{ ...stats, at: Date.now(), players: server.players.length }] : [])];
  const series = (key) => all.filter((one) => typeof one[key] === 'number').map((one) => [one.at, one[key]]);
  const memory = series('memory').map(([at, bytes]) => [at, bytes / 1024 ** 3]);
  const [words, tone] = speed(stats?.tps);
  const full = memoryMb / 1024;
  const near = memory.length && memory.at(-1)[1] > full * 1.15; // Java needs some on top of what the world gets
  const most = Math.max(5, ...series('players').map(([, value]) => value));
  return h('div.stack.numbers', { id: 'numbers' },
    h('div.panel.verdict', { className: `panel verdict ${tone}` }, h('i.dot'), h('div', h('strong', stats ? words : 'One moment…'),
      h('p.help', !stats || typeof stats.tps !== 'number' ? 'Asking the server.' : stats.tps >= 19 ? 'The game runs at full speed.' : advice(load, near)))),
    chart({ id: 'tps', name: 'Ticks per second', points: series('tps'), top: 20, unit: (value) => value.toFixed(1), note: '20 is full speed. Below 15 everybody notices it.' }),
    chart({ id: 'processor', name: 'Processor', points: series('processor'), top: 100, unit: percent, note: 'Of the whole computer, by this server.' }),
    chart({ id: 'memory', name: 'Memory', points: memory, top: Math.max(full, ...memory.map(([, value]) => value)), unit: (value) => `${value.toFixed(1)} GB`, note: `The server may use ${gigabytes(memoryMb)} for worlds and players, and a little more for itself.` }),
    chart({ id: 'online', name: 'Players', points: series('players'), top: most, unit: (value) => String(Math.round(value)), steps: true }),
    load?.length > 0 && h('div.panel', h('h2', 'What each world costs'),
      load.filter((one) => one.players || one.chunks || one.things).map((one) => {
        const bar = h('div.bar', h('i'));
        bar.firstChild.style.width = `${one.share}%`;
        return h('div.world', h('div.line', h('strong', raw(one.name)), h('span', percent(one.share))), bar,
          h('span.help', `${one.players} players · ${one.chunks} chunks · ${one.things} creatures and items`), one.busiest && h('span.help', `Most around ${one.busiest}: ${one.near}`));
      }), h('p.help', 'The share is an estimate from what is loaded.')),
    server.startedAt && h('p.help', `On for ${duration(Date.now() - server.startedAt)}.`));
}

function advice(load, near) {
  const heavy = load?.[0];
  if (heavy && heavy.things > 1500) return `There are ${heavy.things} creatures and items in ${heavy.name}. Clearing dropped items or thinning out farms helps.`;
  if (near) return 'The memory is nearly used up. Give the server more in its settings.';
  return 'Often many new chunks are being made, or a big farm is running. A restart helps when it stays like this.';
}

/** One line over time. Hold a finger on it to read a moment. */
function chart({ id, name, points, top, unit, note, steps }) {
  const WIDTH = 320;
  const HEIGHT = 96;
  const now = h('b', points.length ? unit(points.at(-1)[1]) : '–');
  const at = h('span.help', points.length ? 'now' : '');
  const values = points.map(([, value]) => value);
  const panel = h('div.panel.chart', { id: `chart-${id}` }, h('div.line', h('h2', name), h('span', now, ' ', at)));
  if (points.length < 2) {
    panel.append(h('p.help', 'The line appears after about a minute.'));
    return panel;
  }
  const make = (tag, attributes) => {
    const one = document.createElementNS('http://www.w3.org/2000/svg', tag);
    for (const [key, value] of Object.entries(attributes)) one.setAttribute(key, value);
    return one;
  };
  const [first, last] = [points[0][0], points.at(-1)[0]];
  const x = (time) => ((time - first) / Math.max(1, last - first)) * WIDTH;
  const y = (value) => HEIGHT - 2 - (Math.min(value, top) / top) * (HEIGHT - 6);
  const shape = points.map(([time, value], i) => (i === 0 ? `M${x(time).toFixed(1)} ${y(value).toFixed(1)}` : `${steps ? `H${x(time).toFixed(1)}V` : `L${x(time).toFixed(1)} `}${y(value).toFixed(1)}`)).join('');
  const svg = make('svg', { viewBox: `0 0 ${WIDTH} ${HEIGHT}`, preserveAspectRatio: 'none', role: 'img', 'aria-label': `${t(name)}: ${unit(points.at(-1)[1])}` });
  for (const share of [0, 0.5, 1]) svg.append(make('line', { class: 'grid', x1: 0, x2: WIDTH, y1: y(top * share), y2: y(top * share) }));
  svg.append(make('path', { class: 'area', d: `${shape}V${HEIGHT - 2}H0Z` }), make('path', { class: 'plot', d: shape }));
  const cross = make('line', { class: 'cross', y1: 0, y2: HEIGHT, visibility: 'hidden' });
  svg.append(cross);
  const read = (event) => {
    const box = svg.getBoundingClientRect();
    const time = first + ((event.clientX - box.left) / box.width) * (last - first);
    const near = points.reduce((best, one) => (Math.abs(one[0] - time) < Math.abs(best[0] - time) ? one : best));
    app.values.touching = true;
    cross.setAttribute('x1', x(near[0]));
    cross.setAttribute('x2', x(near[0]));
    cross.setAttribute('visibility', 'visible');
    now.textContent = unit(near[1]);
    at.textContent = clock(near[0]);
  };
  const end = () => {
    app.values.touching = false;
    cross.setAttribute('visibility', 'hidden');
    now.textContent = unit(points.at(-1)[1]);
    at.textContent = t('now');
  };
  svg.addEventListener('pointerdown', read);
  svg.addEventListener('pointermove', (event) => { if (event.pointerType === 'mouse' || app.values.touching) read(event); });
  for (const kind of ['pointerup', 'pointerleave', 'pointercancel']) svg.addEventListener(kind, end);
  panel.append(h('div.plot', svg, h('span.top', raw(unit(top))), h('span.bottom', raw(unit(0)))),
    h('div.line.ends', h('span', raw(clock(first))), h('span', 'now')),
    h('p.help', `Lowest ${unit(Math.min(...values))}, highest ${unit(Math.max(...values))}.`), note && h('p.help', note));
  return panel;
}

const clock = (time) => new Date(time).toLocaleTimeString(dateLocale(), { hour: '2-digit', minute: '2-digit' });
