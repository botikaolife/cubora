'use strict';

/* Which language the launcher speaks: asked once at the first start, and changeable on the Launcher page. */

function languageChoices() {
  const { languages, app: preferences } = app.state;
  const chosen = preferences.language || 'en';
  return h('div.choices.languages', { role: 'radiogroup', 'aria-label': 'Language' }, languages.map((one) => h('button.choice', {
    id: `language-${one.id}`, type: 'button', role: 'radio', 'aria-checked': String(one.id === chosen),
    onclick: (event) => act(event, () => call('setPreferences', { language: one.id })),
  }, h('strong', raw(one.name)))));
}

function translateNote() {
  return h('div.translate',
    h('p', 'Is your language missing, or is something said badly? Translate Cubora into your own language and send it to us. You only need a web browser.'),
    h('div.row', link('translating', 'Help translate Cubora'), link('community', 'Ask for a language on our Discord'), link('project', 'The project on GitHub')));
}

function languagePage() {
  return h('section.welcome',
    h('img.logo', { src: 'logo.svg', alt: '' }),
    h('h1', 'Choose your language'),
    languageChoices(),
    h('div.row', h('button.primary.big', {
      id: 'language-continue',
      onclick: (event) => act(event, async () => {
        if (!app.state.app.language) await call('setPreferences', { language: 'en' });
        app.state = await call('state');
        go(startPage());
      }),
    }, 'Continue')),
    translateNote());
}
