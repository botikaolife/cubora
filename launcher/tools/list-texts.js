'use strict';

/*
 * Writes translations/en/launcher.yml: every English text the launcher can show. Run `npm run texts` after changing
 * texts; a test fails when the list is out of date. It reads the source, so it may list a few things nobody sees, and
 * a text built in an unusual way can be missing.
 */

const fs = require('node:fs');
const path = require('node:path');
const acorn = require('acorn');

const src = path.join(__dirname, '..', 'src');
const target = path.join(__dirname, '..', '..', 'translations', 'en', 'launcher.yml');

/* In the main process only texts in these places reach the window; the rest are file names, commands and keys. */
const SHOWN_KEYS = new Set(['title', 'message', 'detail', 'label', 'name', 'about', 'text', 'help', 'description', 'why', 'note', 'hint', 'kind', 'buttons']);
const ERRORS = /(Error|Problem)$/;

const files = (dir) => fs.readdirSync(dir, { withFileTypes: true }).flatMap((one) => (one.isDirectory() ? files(path.join(dir, one.name)) : [path.join(dir, one.name)]));

/** The texts an expression can become, with {1}, {2} for what changes. */
function texts(node) {
  if (node.type === 'Literal') return typeof node.value === 'string' ? [node.value] : [];
  if (node.type === 'ConditionalExpression') return [...texts(node.consequent), ...texts(node.alternate)];
  if (node.type === 'LogicalExpression') return [...texts(node.left), ...texts(node.right)];
  const pieces = [];
  const flatten = (one) => {
    if (one.type === 'BinaryExpression' && one.operator === '+') {
      flatten(one.left);
      flatten(one.right);
    } else if (one.type === 'TemplateLiteral') {
      one.quasis.forEach((quasi, i) => {
        pieces.push(quasi.value.cooked);
        if (one.expressions[i]) flatten(one.expressions[i]);
      });
    } else if (one.type === 'Literal' && typeof one.value === 'string') pieces.push(one.value);
    else pieces.push(one);
  };
  flatten(node);
  if (!pieces.some((piece) => typeof piece === 'string' && piece)) return [];
  let slots = 0;
  return [pieces.map((piece) => (typeof piece === 'string' ? piece : `{${(slots += 1)}}`)).join('')];
}

function looksShown(text) {
  const own = text.replace(/\{\d\}/g, '');
  if ((own.match(/\p{L}/gu) || []).length < 3) return false;
  if (/^[\s/.#[]|:\/\/|^[a-z0-9_-]+([.#][A-Za-z0-9_-]+)+$|^[\w-]+\/|[<>]\s*$|=>|\.(js|json|yml|jar|zip|css|html|svg|png|exe|properties|txt)$/.test(text)) return false;
  if (/^(settings|messages|worlds|say|op|deop|whitelist|ban|pardon|kick|password|sound|kit|save-\w+) /.test(text)) return false;
  // One lowercase word is a key or a CSS class; a capital or a second word makes it something to read.
  return /^\p{Lu}[\p{Ll}’']*[.!?…]?$/u.test(text) || /\p{L}[.,!?:…]? +\p{L}|\{\d\} +\p{L}|\p{L} +\{\d\}/u.test(text);
}

function collect(file, everything, found) {
  const tree = acorn.parse(fs.readFileSync(file, 'utf8'), { ecmaVersion: 'latest', sourceType: 'script', allowReturnOutsideFunction: true });
  const add = (node) => texts(node).forEach((text) => looksShown(text.trim()) && found.add(text.trim()));
  const visit = (node, shown) => {
    if (!node || typeof node.type !== 'string') return;
    let inside = shown;
    if (node.type === 'NewExpression' && ERRORS.test(node.callee.name || '')) inside = true;
    if (node.type === 'Property' && SHOWN_KEYS.has(node.key.name || node.key.value)) inside = true;
    if (inside && (node.type === 'Literal' || node.type === 'TemplateLiteral' || (node.type === 'BinaryExpression' && node.operator === '+'))) {
      add(node);
      // A sentence that depends on something has its variants inside.
      if (node.type === 'Literal') return;
    }
    // Selectors and names are not texts: the first argument of h() and call(), and what a value is compared with.
    const skip = new Set();
    if (node.type === 'CallExpression' && ['h', 'call', '$', 'require', 'at', 'querySelector', 'querySelectorAll'].includes(node.callee.name || node.callee.property?.name)) skip.add(node.arguments[0]);
    if (node.type === 'BinaryExpression' && /^[=!]==?$/.test(node.operator)) [node.left, node.right].forEach((side) => skip.add(side));
    for (const [key, value] of Object.entries(node)) {
      if (node.type === 'Property' && key === 'key') continue;
      for (const child of Array.isArray(value) ? value : [value]) if (!skip.has(child)) visit(child, inside);
    }
  };
  visit(tree, everything);
}

function english() {
  const found = new Set();
  for (const file of files(src).filter((one) => one.endsWith('.js') && !one.endsWith('words.js')).sort()) {
    collect(file, !file.startsWith(path.join(src, 'main')), found);
  }
  const data = (node) => {
    if (Array.isArray(node)) node.forEach(data);
    else if (node && typeof node === 'object') for (const [key, value] of Object.entries(node)) typeof value === 'string' ? SHOWN_KEYS.has(key) && found.add(value) : data(value);
  };
  data(JSON.parse(fs.readFileSync(path.join(src, 'main', 'core', 'feature-categories.json'), 'utf8')));
  for (const file of ['index.html', path.join('..', 'widget', 'index.html'), path.join('..', 'phone', 'index.html')].map((one) => path.join(src, 'renderer', one))) {
    for (const [, text] of fs.readFileSync(file, 'utf8').matchAll(/(?:title="|aria-label="|<(?:button|title|h1)[^>]*>)([^<"×{}]{3,})["<]/g)) found.add(text.trim());
  }
  const lines = [...found].sort((a, b) => a.toLowerCase().localeCompare(b.toLowerCase(), 'en') || (a < b ? -1 : 1));
  return ['# Made by launcher/tools/list-texts.js. Left: the English text. Right: your translation; "" stays English.',
    '# {1}, {2} ... are the parts that change. See docs/TRANSLATING.md.',
    '# The first line is the name of your language, written in that language, such as "Magyar".',
    '"@language": ""', ...lines.map((text) => `${JSON.stringify(text)}: ""`), ''].join('\n');
}

if (require.main === module) {
  fs.writeFileSync(target, english());
  console.log(`${english().split('\n').length - 5} launcher texts`);
}

module.exports = { english, target };
