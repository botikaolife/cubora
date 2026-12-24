'use strict';

/**
 * Cubora's features in plain words, sorted for the setup and the Features page. The setup needs them before a server
 * exists to ask. "needs" and "clashes" follow the plugin's ModuleCatalog
 * (LauncherCategoriesTest compares them). A feature that is missing here still shows on the Features page, under Others.
 */
const list = require('./feature-categories.json');

const features = new Map(list.flatMap((category) => category.features).map((feature) => [feature.id, feature]));

/** The chosen features with everything they need, in an order in which they can be switched on. */
function withNeeds(ids) {
  const out = [];
  const add = (id) => {
    const feature = features.get(id);
    if (!feature || out.includes(id)) return;
    (feature.needs || []).forEach(add);
    out.push(id);
  };
  ids.forEach(add);
  return out.filter((id, i) => !out.slice(0, i).some((other) => clash(id, other)));
}

const clash = (a, b) => Boolean(features.get(a)?.clashes?.includes(b) || features.get(b)?.clashes?.includes(a));

/** Features that are off in a new server until someone picks them. What the bot does ("bot") is on from the start. */
const picked = new Set(list.filter((category) => !category.bot).flatMap((category) => category.features).map((feature) => feature.id));
const knows = (id) => picked.has(id);

const name = (id) => features.get(id)?.name || id;

module.exports = { knows, list, name, withNeeds };
