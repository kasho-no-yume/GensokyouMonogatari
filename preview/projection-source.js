// Display-only sources. The live source has exactly one authority boundary and no future samples.
const scratch = new Float64Array(11);

export function sampleAt(member, tick) {
  const s = member.s;
  const n = s.length;
  if (!n || tick < s[0][0] || tick > s[n - 1][0]) return null;
  let lo = 0, hi = n - 1;
  while (lo + 1 < hi) {
    const mid = (lo + hi) >> 1;
    if (s[mid][0] <= tick) lo = mid; else hi = mid;
  }
  const a = s[lo], b = s[hi];
  const w = b[0] <= a[0] ? 0 : (tick - a[0]) / (b[0] - a[0]);
  scratch[0] = tick;
  for (let i = 1; i <= 6; i++) scratch[i] = a[i] + (b[i] - a[i]) * w;
  for (let i = 7; i <= 10; i++) scratch[i] = a.length > 7 ? a[i] + (b[i] - a[i]) * w : 0;
  return scratch;
}

export function liveCounts(card) {
  const n = card.ticks + 1;
  const delta = new Int32Array(n + 1);
  for (const member of card.members) {
    if (!member.s.length) continue;
    const from = Math.max(0, Math.ceil(member.s[0][0]));
    const to = Math.min(card.ticks, Math.floor(member.s.at(-1)[0]));
    if (to < from) continue;
    delta[from]++; delta[to + 1]--;
  }
  const values = new Int32Array(n);
  for (let i = 0, count = 0; i < n; i++) { count += delta[i]; values[i] = count; }
  return values;
}

export class StaticProjectionSource {
  constructor(card) { this.card = card; }
  sample(member, tick) { return sampleAt(member, tick); }
  age(member, tick) { return Math.max(0, tick - member.born); }
}

export class LiveProjectionSource {
  constructor(packet) {
    this.card = { ...packet, live: true, ticks: packet.authorityTick,
      warnings: packet.warnings.map(w => ({ ...w, from: packet.authorityTick, until: packet.authorityTick + 1 })) };
  }
  sample(member, tick) {
    if (tick !== this.card.authorityTick) throw new Error('LIVE_BOUNDARY_MISMATCH');
    return member.visible ? member.sample : null;
  }
  age(member) { return member.age; }
}
