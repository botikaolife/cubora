/** Counts events per key inside a sliding time window. */
export class WindowCounter {
  private readonly windowMs: number;
  private readonly now: () => number;
  private readonly hits = new Map<string, number[]>();

  constructor(windowMs: number, now: () => number = Date.now) {
    this.windowMs = windowMs;
    this.now = now;
  }

  private prune(key: string): number[] {
    const cutoff = this.now() - this.windowMs;
    const list = (this.hits.get(key) ?? []).filter((t) => t > cutoff);
    if (list.length === 0) this.hits.delete(key);
    else this.hits.set(key, list);
    return list;
  }

  /** Records one event and returns how many fall inside the window (including this one). */
  hit(key: string): number {
    const list = this.prune(key);
    list.push(this.now());
    this.hits.set(key, list);
    return list.length;
  }

  count(key: string): number {
    return this.prune(key).length;
  }

  reset(key: string): void {
    this.hits.delete(key);
  }
}
