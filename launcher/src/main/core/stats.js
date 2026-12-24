'use strict';

/** How much memory and processor the server's Java uses, asked from the operating system. */

const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { run } = require('./run');

/** { memory: bytes, seconds: processor time used so far }, or null when the system does not say. */
async function usage(pid) {
  try {
    if (process.platform === 'linux') {
      const memory = Number(/VmRSS:\s*(\d+)/.exec(fs.readFileSync(`/proc/${pid}/status`, 'utf8'))[1]) * 1024;
      const stat = fs.readFileSync(`/proc/${pid}/stat`, 'utf8');
      const fields = stat.slice(stat.lastIndexOf(')') + 2).split(' ');
      return { memory, seconds: (Number(fields[11]) + Number(fields[12])) / 100 };
    }
    if (process.platform === 'win32') {
      const shell = path.join(process.env.SystemRoot || 'C:\\Windows', 'System32', 'WindowsPowerShell', 'v1.0', 'powershell.exe');
      const { stdout } = await run(shell, ['-NoProfile', '-NonInteractive', '-Command',
        `$p = Get-Process -Id ${Number(pid)}; "$($p.WorkingSet64) $([long]$p.TotalProcessorTime.TotalMilliseconds)"`], { timeout: 10_000 });
      const [memory, milliseconds] = stdout.trim().split(/\s+/).map(Number);
      return memory ? { memory, seconds: milliseconds / 1000 } : null;
    }
    const { stdout } = await run('ps', ['-o', 'rss=,time=', '-p', String(Number(pid))], { timeout: 10_000 });
    const [rss, time] = stdout.trim().split(/\s+/);
    const seconds = time.split(/[:-]/).reduce((total, part) => total * 60 + Number(part), 0);
    return { memory: Number(rss) * 1024, seconds };
  } catch {
    return null;
  }
}

/** Share of the whole computer's processor between two readings, in percent. */
function processor(before, now, cores = os.availableParallelism()) {
  const elapsed = (now.at - before.at) / 1000;
  if (elapsed <= 0) return null;
  return Math.max(0, Math.min(100, Math.round(((now.seconds - before.seconds) / elapsed / cores) * 100)));
}

/** "TPS from last 1m, 5m, 15m: *20.0, 19.8, 20.0" */
const TPS = /^TPS from last 1m, 5m, 15m: \*?([\d.]+)/;

module.exports = { TPS, processor, usage };
