'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');

const languages = require('../src/main/core/languages');
const { translator } = require('../src/renderer/words');
const texts = require('../tools/list-texts');

test('a new folder is a new language, with no code naming it', () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-languages-'));
  fs.mkdirSync(path.join(root, 'en'));
  fs.mkdirSync(path.join(root, 'hu'));
  fs.writeFileSync(path.join(root, 'hu', 'launcher.yml'), '# comment\n"@language": "Magyar"\n"Start": "Indítás"\n"Stop": ""\nbroken line\n"Stop {1}": "{1} leállítása"\n');
  assert.deepEqual(languages.list(root), [{ id: 'en', name: 'English' }, { id: 'hu', name: 'Magyar' }]);
  const t = translator(languages.words('hu', root));
  assert.equal(t('Start'), 'Indítás');
  assert.equal(t(' Start '), ' Indítás ');
  assert.equal(t('Stop Survival'), 'Survival leállítása');
  assert.equal(t('Stop'), 'Stop'); // still "" in the file
  assert.deepEqual(languages.words('../hu', root), {});
});

test('the English list of launcher texts is up to date (npm run texts)', () => {
  assert.equal(fs.readFileSync(texts.target, 'utf8'), texts.english());
});

// Every line of every language in the repository has to be readable, or a translator's work is silently lost.
test('every line of the translations can be read', () => {
  for (const { id } of languages.list()) {
    for (const file of fs.readdirSync(path.join(languages.folder, id))) {
      const lines = fs.readFileSync(path.join(languages.folder, id, file), 'utf8').split(/\r?\n/);
      lines.forEach((line, i) => {
        if (!line.trim() || line.trim().startsWith('#')) return;
        assert.doesNotThrow(() => {
          const found = /^\s*("(?:[^"\\]|\\.)*")\s*:\s*("(?:[^"\\]|\\.)*")\s*(#.*)?$/.exec(line);
          JSON.parse(found[1]);
          JSON.parse(found[2]);
        }, `translations/${id}/${file}, line ${i + 1}: ${line}`);
      });
    }
  }
});
