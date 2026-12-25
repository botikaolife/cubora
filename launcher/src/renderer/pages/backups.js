'use strict';

/* Copies of a server. */

function backupsPage() {
  const { backups, server, dailyBackup, busy } = app.state;
  const kinds = { manual: 'Made by you', automatic: 'Automatic', 'before update': 'Before an update' };
  return h('section', head('Backups', h('button.primary', {
    id: 'backup', disabled: Boolean(busy), onclick: (event) => act(event, async () => { await call('backup'); notice('ok', 'The backup is done.'); }),
  }, 'Back up now')),
  h('p', 'A backup is a saved copy of your server: worlds, players and settings. If something goes wrong, such as a ruined building or a broken world, you can go back to it.'),
  h('div.panel.line', h('div', h('strong', 'Back up once a day'), h('p.help', 'When the server starts and the last one is older than a day. The newest five are kept.')),
    toggle({ id: 'daily', checked: dailyBackup, label: 'Back up once a day', onchange: (e) => act(null, () => call('saveSettings', { dailyBackup: e.target.checked })) })),
  h('div.panel', backups.length ? h('ul.people', backups.map((one) => h('li',
    h('div', h('strong', when(one.created)), h('span.help', ` ${kinds[one.kind] || ''} · Minecraft ${one.paper} · ${size(one.size)}`)),
    h('div.row',
      h('button.small', {
        disabled: server.state !== 'stopped' || Boolean(busy), title: server.state === 'stopped' ? '' : 'Stop the server first',
        onclick: async (event) => {
          if (!(await confirmFirst({ title: 'Go back to this backup?', text: `Worlds, players and settings become what they were on ${when(one.created)}. What you have now is kept in a folder beside the server.`, yes: 'Restore' }))) return;
          const aside = await act(event, () => call('restoreBackup', one.id));
          if (aside) notice('ok', `Restored. What was there before is in ${aside}`);
        },
      }, 'Restore'),
      h('button.small', {
        onclick: async (event) => {
          if (await confirmFirst({ title: 'Delete this backup?', text: when(one.created), yes: 'Delete', danger: true })) act(event, () => call('deleteBackup', one.id));
        },
      }, 'Delete'))))) : h('p.help', 'There is no backup yet.')),
  !app.phone && h('p.small', h('button.link', { onclick: (event) => act(event, () => call('openFolder', 'backups')) }, 'Open the backup folder'), '. Copy important backups to another drive too.'));
}
