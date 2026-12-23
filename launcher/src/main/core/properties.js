'use strict';

const fs = require('node:fs');

/** Reads and changes server.properties line by line, so comments, order and unknown keys stay as they are. */

function unescape(text) {
  return text.replace(/\\(u[0-9a-fA-F]{4}|.)/g, (_, code) => {
    if (/^u[0-9a-fA-F]{4}$/.test(code)) return String.fromCharCode(parseInt(code.slice(1), 16));
    return { n: '\n', t: '\t', r: '\r' }[code] ?? code;
  });
}

function escape(text) {
  return String(text).replace(/[\r\n]+/g, ' ').replace(/\\/g, '\\\\').replace(/^ /, '\\ ')
    .replace(/[^\x20-\x7e]/g, (c) => `\\u${c.charCodeAt(0).toString(16).padStart(4, '0')}`);
}

const LINE = /^\s*([^#!=:\s][^=:\s]*)\s*[=:]\s?(.*)$/;

function parse(text) {
  const values = {};
  for (const line of text.split(/\r?\n/)) {
    const match = LINE.exec(line);
    if (match) values[unescape(match[1])] = unescape(match[2]);
  }
  return values;
}

function change(text, changes) {
  const left = { ...changes };
  const lines = text.split(/\r?\n/).map((line) => {
    const match = LINE.exec(line);
    const key = match && unescape(match[1]);
    if (!key || !(key in left)) return line;
    const next = `${match[1]}=${escape(left[key])}`;
    delete left[key];
    return next;
  });
  while (lines.length && lines.at(-1) === '') lines.pop();
  for (const [key, value] of Object.entries(left)) lines.push(`${key}=${escape(value)}`);
  return `${lines.join('\n')}\n`;
}

function read(file) {
  try {
    return parse(fs.readFileSync(file, 'utf8'));
  } catch (error) {
    if (error.code === 'ENOENT') return {};
    throw error;
  }
}

function write(file, changes) {
  let text = '';
  try {
    text = fs.readFileSync(file, 'utf8');
  } catch (error) {
    if (error.code !== 'ENOENT') throw error;
  }
  fs.writeFileSync(`${file}.tmp`, change(text, changes));
  fs.renameSync(`${file}.tmp`, file);
}

module.exports = { change, parse, read, write };
