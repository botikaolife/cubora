'use strict';

/*
 * Translation: a finished English text goes in, what the chosen language says comes out. {1}, {2} stand for the parts
 * that change. The same rules as the plugin's Phrases, so one translation works everywhere. Used by the window, the
 * widget and the main process.
 */
(() => {
  const SLOT = /\{([1-9])\}/g;

  function translator(entries) {
    const exact = new Map();
    const shapes = [];
    for (const [from, to] of Object.entries(entries || {})) {
      if (!to || !String(to).trim()) continue;
      const pieces = from.split(SLOT); // text, number, text, number, ..., text
      if (pieces.length === 1) {
        exact.set(from, to);
        continue;
      }
      const literals = pieces.filter((_, i) => i % 2 === 0);
      const slots = pieces.filter((_, i) => i % 2 === 1);
      const letters = (literals.join('').match(/\p{L}/gu) || []).length;
      // Too little text of its own, or two parts with nothing between them, would catch the wrong sentences.
      if (letters < 3 || literals.slice(1, -1).includes('')) continue;
      shapes.push({ literals, slots, to, letters });
    }
    shapes.sort((a, b) => b.letters - a.letters);

    function match({ literals, slots }, text) {
      const first = literals[0];
      const last = literals[literals.length - 1];
      if (text.length < first.length + last.length || !text.startsWith(first) || !text.endsWith(last)) return null;
      const end = text.length - last.length;
      let at = first.length;
      const parts = {};
      for (let i = 0; i < slots.length; i++) {
        const next = i === slots.length - 1 ? end : text.indexOf(literals[i + 1], at);
        if (next < at || next > end) return null;
        parts[slots[i]] = text.slice(at, next);
        at = next + (i === slots.length - 1 ? 0 : literals[i + 1].length);
      }
      return parts;
    }

    function find(text) {
      if (exact.has(text)) return exact.get(text);
      for (const shape of shapes) {
        const parts = match(shape, text);
        // A part can be a fixed word such as "on" that has an entry of its own.
        if (parts) return shape.to.replace(SLOT, (all, n) => (n in parts ? exact.get(parts[n]) || parts[n] : all));
      }
      return null;
    }

    const seen = new Map();
    return (text) => {
      if (typeof text !== 'string' || (!exact.size && !shapes.length)) return text;
      let said = seen.get(text);
      if (said === undefined) {
        // Spaces around a piece of a sentence are not part of it.
        const [, before, middle, after] = /^(\s*)([\s\S]*?)(\s*)$/.exec(text);
        const found = middle ? find(middle) : null;
        said = found === null ? text : before + found + after;
        if (seen.size > 2000) seen.clear();
        seen.set(text, said);
      }
      return said;
    };
  }

  if (typeof module !== 'undefined' && module.exports) {
    module.exports = { translator };
    return;
  }
  let say = (text) => text;
  window.t = (text) => say(text);
  window.useWords = (entries) => { say = translator(entries); };
})();
