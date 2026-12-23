'use strict';

const sources = require('./sources');
const { getJson } = require('./net');

/** -1, 0 or 1. A pre-release such as 1.0.0-rc.1 comes before 1.0.0. */
function compare(a, b) {
  const split = (version) => {
    const [numbers, pre = ''] = version.replace(/^v/, '').split(/-(.*)/s);
    return { numbers: numbers.split('.').map(Number), pre };
  };
  const left = split(a);
  const right = split(b);
  for (let i = 0; i < 3; i++) {
    const difference = (left.numbers[i] || 0) - (right.numbers[i] || 0);
    if (difference) return Math.sign(difference);
  }
  if (left.pre === right.pre) return 0;
  if (!left.pre) return 1;
  if (!right.pre) return -1;
  return left.pre.localeCompare(right.pre, 'en', { numeric: true }) < 0 ? -1 : 1;
}

/** The newest published MineCord, or null while there is none. */
async function latest() {
  let release;
  try {
    release = await getJson(sources.releases, { headers: { Accept: 'application/vnd.github+json' } });
  } catch (error) {
    if (error.status === 404) return null;
    throw error;
  }
  const jar = (release.assets || []).find((asset) => asset.name === 'minecord.jar');
  const digest = /^sha256:([0-9a-f]{64})$/.exec(jar?.digest || '');
  return {
    version: String(release.tag_name).replace(/^v/, ''),
    page: release.html_url,
    jar: jar && digest ? { url: jar.browser_download_url, sha256: digest[1], size: jar.size } : null,
  };
}

module.exports = { compare, latest };
