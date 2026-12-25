'use strict';

/* Newer versions of the launcher, Cubora, Paper and Minecraft, shown on the server settings page. */

/** Asked once, quietly; the home page says when something newer is there. */
function lookForUpdates() {
  const { updates, busy } = app.state;
  if (!updates && !busy && app.values.lookedForUpdates !== app.state.open) {
    app.values.lookedForUpdates = app.state.open;
    call('checkUpdates').catch(() => {}); // without internet the page works as before
  }
}

function updateLauncherButton(text) {
  const running = app.state.servers.some((one) => one.state !== 'stopped') || Boolean(app.state.busy);
  return h('button.primary', {
    id: 'update-launcher', disabled: running || app.updatingLauncher, title: running ? 'Stop your servers first' : '',
    onclick: async (event) => {
      const button = { currentTarget: event.currentTarget };
      app.updatingLauncher = true;
      app.progress = { step: 'launcher' };
      drawWork();
      await act(button, () => call('updateLauncher'));
      app.updatingLauncher = false;
      drawWork();
    },
  }, text);
}

/** Asked with the button, so the answer belongs where the user looks. */
async function checkForUpdates(event) {
  const tell = typeof sayInTheMiddle === 'function' ? sayInTheMiddle : (text) => notice('ok', text); // the phone has no middle
  app.checking = true;
  drawWork();
  const done = await act(event, async () => { await call('checkUpdates'); return true; });
  app.checking = false;
  drawWork();
  if (!done) return;
  app.state = await call('state');
  const { updates } = app.state;
  const news = [updates.launcher && `the launcher ${updates.launcher.version}`, updates.plugin && `Cubora ${updates.plugin}`, updates.build && `Paper build ${updates.build}`].filter(Boolean);
  tell(news.length ? `New: ${news.join(', ')}.` : 'Everything is up to date.');
  render();
}

function updatesPanels() {
  const { updates, paper, plugin, version, server, busy, autoUpdate, canUpdate } = app.state;
  const off = server.state === 'stopped' && !busy;
  const update = (text, question, action, ...args) => h('button.primary', {
    disabled: !off, title: off ? '' : 'Stop the server first',
    onclick: async (event) => {
      if (question && !(await confirmFirst(question))) return;
      if ((await act(event, async () => { await call(action, ...args); return true; }))) notice('ok', 'Updated. A backup from before is on the Backups page.');
    },
  }, text);
  const newer = updates?.minecraft.filter((one) => !updates.early.includes(one)) || [];
  const chosen = newer.includes(app.values.upgrade) ? app.values.upgrade : newer[0];
  return [h('header.head', h('h2', 'Updates'), h('button', { id: 'check', disabled: Boolean(busy), onclick: checkForUpdates }, 'Check now')),
    !off && h('p.hint', 'Stop the server to install updates.'),
    h('div.panel.line', h('div', h('h2', 'Update Minecraft by itself'),
      h('p.help', 'When a newer Minecraft has a finished Paper, it is installed at the next start, after a backup. Everyone then needs the new version to join, your other plugins must support it, and the world can only go back from a backup.')),
      toggle({ id: 'auto-update', checked: autoUpdate, label: 'Update Minecraft by itself', onchange: (e) => act(null, () => call('saveSettings', { autoUpdate: e.target.checked })) })),
    h('div.panel.line', h('div', h('h2', 'Cubora'), h('p.help', `Installed: ${plugin.version}`)),
      updates && (updates.plugin ? update(`Update to ${updates.plugin}`, null, 'updatePlugin') : h('span.good', 'Up to date'))),
    h('div.panel.line', h('div', h('h2', `Paper for Minecraft ${paper.version}`), h('p.help', `Installed: build ${paper.build}`)),
      updates && (updates.build ? update(`Update to build ${updates.build}`, null, 'updatePaper', paper.version) : h('span.good', 'Up to date'))),
    newer.length > 0 && h('div.panel.line', h('div', h('h2', 'Newer Minecraft version'), h('p.help', 'Everyone needs the new version to join, and other plugins must support it. The world can not go back, except from a backup.')),
      h('div.row', select({ id: 'upgrade', value: chosen, options: newer, onchange: (e) => { app.values.upgrade = e.target.value; render(); } }),
        update('Upgrade', { title: `Upgrade to Minecraft ${chosen}?`, text: 'A backup is made first. After the upgrade everyone needs the new version to join.', yes: 'Upgrade' }, 'updatePaper', chosen))),
    !app.phone && h('div.panel.line', h('div', h('h2', 'This launcher'), h('p.help', `Installed: ${version}`)),
      updates && (updates.launcher
        ? (canUpdate ? updateLauncherButton(`Update to ${updates.launcher.version}`)
          : h('button', { onclick: (event) => act(event, () => call('openLink', 'releases')) }, `Download ${updates.launcher.version}`))
        : h('span.good', 'Up to date'))),
    updates && h('p.small', `Last checked ${when(updates.checkedAt)}.`)];
}
