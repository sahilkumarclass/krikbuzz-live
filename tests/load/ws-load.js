/**
 * WebSocket fan-out test. Exits non-zero unless every client receives every measured ball, in order, once, and within
 * the latency limit.
 *
 * Latency is server-to-client: arrival time minus the ball's own timestamp (taken before the ball is persisted), with
 * the clock offset between this machine and the server estimated from /api/time and removed. Client-to-client spread is
 * reported separately because it says nothing about delay from the server.
 *
 *   CLIENTS=50 BALLS=15 MAX_LATENCY_MS=1000 node load/ws-load.js
 */
import { BASE_URL, BASE_URL_2, clockOffset, Feed, match, WS_URL, WS_URL_2 } from '../lib/client.js';

const CLIENTS = Number(process.env.CLIENTS ?? 50);
const BALLS = Number(process.env.BALLS ?? 15);
const MAX_LATENCY_MS = Number(process.env.MAX_LATENCY_MS ?? 1000);

const before = await clockOffset();
const start = await match();
console.log(`Connecting ${CLIENTS} clients to ${WS_URL}${BASE_URL_2 === BASE_URL ? '' : ` and ${WS_URL_2}`} from seq ${start.latestSeq}`);

const feeds = Array.from({ length: CLIENTS }, (_, i) => new Feed({ since: start.latestSeq, url: i % 2 ? WS_URL_2 : WS_URL }));
await Promise.all(feeds.map((f) => f.opened));
// Every client must be live before anything is measured, or replay time would be counted as latency.
await Promise.all(feeds.map((f) => f.ballCount(1)));
const first = Math.max(...feeds.map((f) => f.seqs.at(-1))) + 1;
const last = first + BALLS - 1;
console.log(`All clients caught up. Measuring seq ${first}..${last}`);
await Promise.all(feeds.map((f) => f.until((x) => x.balls.at(-1).seq >= last, BALLS * 3500 + 10000, `seq ${last}`).catch(() => {})));

const after = await clockOffset();
const offset = (before.offset + after.offset) / 2;

let missing = 0, duplicates = 0, outOfOrder = 0;
const latencies = [];
const arrivals = new Map();
for (const feed of feeds) {
  const measured = feed.balls.filter((b) => b.seq >= first && b.seq <= last);
  const unique = new Set(measured.map((b) => b.seq));
  missing += BALLS - unique.size;
  duplicates += measured.length - unique.size;
  measured.forEach((b, i) => {
    if (i && b.seq < measured[i - 1].seq) outOfOrder++;
    latencies.push(b.receivedAt + offset - Date.parse(b.timestamp));
    arrivals.set(b.seq, [...(arrivals.get(b.seq) ?? []), b.receivedAt]);
  });
}
latencies.sort((a, b) => a - b);
const percentile = (p) => latencies[Math.min(latencies.length - 1, Math.ceil((p / 100) * latencies.length) - 1)] ?? NaN;
const spread = Math.max(...[...arrivals.values()].map((a) => Math.max(...a) - Math.min(...a)));
const late = latencies.filter((l) => l > MAX_LATENCY_MS).length;
const ms = (n) => `${n.toFixed(1)} ms`;

console.table({
  'clients connected': CLIENTS,
  'balls observed': BALLS,
  'deliveries expected': CLIENTS * BALLS,
  'deliveries received': latencies.length,
  missing, duplicates, 'out of order': outOfOrder,
  'latency min': ms(latencies[0] ?? NaN),
  'latency avg': ms(latencies.reduce((a, b) => a + b, 0) / latencies.length),
  'latency p95': ms(percentile(95)),
  'latency p99': ms(percentile(99)),
  'latency max': ms(latencies.at(-1) ?? NaN),
  [`over ${MAX_LATENCY_MS} ms`]: late,
  'client-to-client spread (max)': ms(spread),
  'clock offset removed': ms(offset),
  'offset uncertainty (±)': ms(Math.max(before.rtt, after.rtt) / 2),
});
feeds.forEach((f) => f.close());

const ok = !missing && !duplicates && !outOfOrder && !late && latencies.length === CLIENTS * BALLS;
console.log(ok ? 'PASS' : 'FAIL');
process.exit(ok ? 0 : 1);
