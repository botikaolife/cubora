'use strict';

/* Newer versions of Cubora, Paper and Minecraft, shown on the server settings page. */

function updatesPanels() {
  const { updates, paper, plugin, version, server, busy, autoUpdate } = app.state;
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
  return [h('header.head', h('h2', 'Updates'), h('button', { id: 'check', disabled: Boolean(busy), onclick: (event) => act(event, () => call('checkUpdates')) }, 'Check now')),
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
    h('div.panel.line', h('div', h('h2', 'This launcher'), h('p.help', `Installed: ${version}`)),
      updates?.launcher && h('button', { onclick: (event) => act(event, () => call('openLink', 'releases')) }, `Download ${updates.launcher.version}`)),
    updates && h('p.small', `Last checked ${when(updates.checkedAt)}.`)];
}
