'use strict';

/* What the server says, and typing commands. */

function consolePage() {
  const log = h('div.log', { id: 'log', tabIndex: 0, role: 'log', 'aria-label': 'Server console' });
  const onlyDiscord = app.values.onlyDiscord || false;
  log.classList.toggle('discord', onlyDiscord);
  for (const line of app.lines) log.append(logLine(line));
  const enter = (event) => {
    event.preventDefault();
    const line = $('command').value.trim();
    if (!line) return;
    act(null, async () => {
      await call('command', line.replace(/^\//, ''));
      app.history.push(line);
      app.historyAt = app.history.length;
      app.values.command = '';
      $('command').value = '';
    });
  };
  const keys = (event) => {
    if (!['ArrowUp', 'ArrowDown'].includes(event.key) || !app.history.length) return;
    event.preventDefault();
    app.historyAt = Math.max(0, Math.min(app.history.length, app.historyAt + (event.key === 'ArrowUp' ? -1 : 1)));
    event.target.value = app.values.command = app.history[app.historyAt] || '';
  };
  return h('section.console', head('Console', powerButtons()),
    h('label.line.setting', h('span', 'Only what happens on Discord'), toggle({ id: 'only-discord', checked: onlyDiscord, label: 'Only what happens on Discord', onchange: (e) => { app.values.onlyDiscord = e.target.checked; render(); } })), log,
    h('form.row', { onsubmit: enter },
      h('input', { id: 'command', placeholder: app.state.server.state === 'running' ? 'Type a command, for example: say Hello' : 'Start the server to type commands', autocomplete: 'off',
        disabled: app.state.server.state !== 'running', value: app.values.command || '', oninput: (e) => { app.values.command = e.target.value; }, onkeydown: keys }),
      h('button', 'Send')));
}

function logLine(line) {
  const kind = /^\[[\d:]+ (WARN|ERROR|FATAL)/.exec(line)?.[1] || (/^\s+at |^Caused by|^\S+(Exception|Error)\b/.test(line) ? 'ERROR' : '');
  return h('div', { className: `${line.includes('[Discord]') ? 'discord ' : ''}${kind === 'WARN' ? 'warn' : kind ? 'error' : ''}` }, raw(line));
}
