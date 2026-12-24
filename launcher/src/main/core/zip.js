'use strict';

/** Reads single files out of a zip (a plugin jar or a resource pack) without unpacking it. */

const fs = require('node:fs');
const zlib = require('node:zlib');

const END = 0x06054b50;
const MAX_ENTRY = 1024 * 1024;

/** Opens `file`, hands `work` a function that returns the text of one entry or null, and closes it again. */
function withZip(file, work) {
  const handle = fs.openSync(file, 'r');
  try {
    const { size } = fs.fstatSync(handle);
    const read = (at, length) => {
      if (at < 0 || length < 0 || at + length > size) throw new Error('Not a zip file');
      const buffer = Buffer.alloc(length);
      fs.readSync(handle, buffer, 0, length, at);
      return buffer;
    };
    const tail = read(Math.max(0, size - 65_557), Math.min(size, 65_557));
    let end = tail.length - 22;
    while (end >= 0 && tail.readUInt32LE(end) !== END) end--;
    if (end < 0) throw new Error('Not a zip file');
    const directory = read(tail.readUInt32LE(end + 16), tail.readUInt32LE(end + 12));
    const entries = new Map();
    for (let at = 0; at + 46 <= directory.length;) {
      const names = directory.readUInt16LE(at + 28);
      entries.set(directory.toString('utf8', at + 46, at + 46 + names), {
        method: directory.readUInt16LE(at + 10), packed: directory.readUInt32LE(at + 20), at: directory.readUInt32LE(at + 42),
      });
      at += 46 + names + directory.readUInt16LE(at + 30) + directory.readUInt16LE(at + 32);
    }
    return work((name) => {
      const entry = entries.get(name);
      if (!entry || entry.packed > MAX_ENTRY) return null;
      const local = read(entry.at, 30);
      const data = read(entry.at + 30 + local.readUInt16LE(26) + local.readUInt16LE(28), entry.packed);
      return (entry.method === 8 ? zlib.inflateRawSync(data, { maxOutputLength: MAX_ENTRY }) : data).toString('utf8');
    }, entries);
  } finally {
    fs.closeSync(handle);
  }
}

module.exports = { withZip };
