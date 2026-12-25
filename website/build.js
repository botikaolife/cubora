'use strict';

/* Puts the website together: node website/build.js <folder>. The privacy page is made from docs/PRIVACY.md. */

const fs = require('node:fs');
const path = require('node:path');

const root = path.join(__dirname, '..');
const escape = (text) => text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
const inline = (text) => escape(text).replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>').replace(/`(.+?)`/g, '<code>$1</code>')
  .replace(/\[(.+?)\]\((https:.+?)\)/g, '<a href="$2">$1</a>');

/** The little of Markdown that docs/PRIVACY.md uses: headings, paragraphs and one kind of table. */
function toHtml(markdown) {
  return markdown.trim().split(/\n{2,}/).map((block) => {
    const heading = /^(#+) (.+)$/.exec(block);
    if (heading) return `<h${heading[1].length}>${inline(heading[2])}</h${heading[1].length}>`;
    if (!block.startsWith('|')) return `<p>${inline(block)}</p>`;
    const [head, , ...rows] = block.split('\n').map((line) => line.split('|').slice(1, -1).map((cell) => inline(cell.trim())));
    const row = (cells, tag) => `<tr>${cells.map((cell) => `<${tag}>${cell}</${tag}>`).join('')}</tr>`;
    return `<table>${row(head, 'th')}${rows.map((cells) => row(cells, 'td')).join('')}</table>`;
  }).join('\n');
}

function build(target) {
  fs.mkdirSync(target, { recursive: true });
  for (const file of ['index.html', 'terms.html', 'style.css']) fs.copyFileSync(path.join(__dirname, file), path.join(target, file));
  const frame = fs.readFileSync(path.join(__dirname, 'terms.html'), 'utf8');
  const privacy = toHtml(fs.readFileSync(path.join(root, 'docs', 'PRIVACY.md'), 'utf8'));
  fs.writeFileSync(path.join(target, 'privacy.html'), frame.replace('<title>Terms', '<title>Privacy').replace(/<main>[^]*<\/main>/, () => `<main>\n${privacy}\n</main>`));
  fs.copyFileSync(path.join(root, 'launcher', 'src', 'renderer', 'logo.svg'), path.join(target, 'logo.svg'));
  for (const image of ['banner.jpg', 'launcher-home.png']) fs.copyFileSync(path.join(root, 'docs', 'images', image), path.join(target, image));
}

if (!process.argv[2]) throw new Error('Say where to put it.');
build(path.resolve(process.argv[2]));
