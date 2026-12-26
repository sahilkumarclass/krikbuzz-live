import assert from 'node:assert/strict';
import test from 'node:test';
import WebSocket from 'ws';
import { assertContiguous, ballsSince, Feed, match, WS_URL } from '../lib/client.js';

test('a plain WebSocket receives JSON balls with integer sequences and no subscription frame', async () => {
  const feed = new Feed();
  await feed.ballCount(3);
  assertContiguous(feed.seqs);
  const [ball] = feed.balls;
  assert.equal(ball.type, 'ball');
  assert.ok(Number.isInteger(ball.seq));
  for (const f of ['matchId', 'cycleId', 'innings', 'over', 'ball', 'batsman', 'bowler', 'batRuns', 'extraRuns', 'totalRuns', 'isLegal', 'isWicket', 'score', 'timestamp']) {
    assert.ok(f in ball, f);
  }
  assert.ok(feed.events.filter((e) => e.type !== 'ball').every((e) => !('seq' in e)), 'only balls carry seq');
  await feed.close();
});

test('balls arrive at least every three seconds', async () => {
  const feed = new Feed();
  await feed.ballCount(6);
  const gaps = feed.balls.slice(1).map((b, i) => b.receivedAt - feed.balls[i].receivedAt);
  assert.ok(Math.max(...gaps) < 3000, `gaps ${gaps}`);
  await feed.close();
});

test('since=0 replays the whole match stream in order, identical to REST', async () => {
  const feed = new Feed({ since: 0 });
  const { latestSeq } = await match();
  await feed.until((f) => f.balls.at(-1)?.seq >= latestSeq, 30000, 'full replay');
  assertContiguous(feed.seqs, 1);
  const rest = (await ballsSince(0)).slice(0, 20);
  rest.forEach((b, i) => {
    const { receivedAt, commentary, commentarySource, ...ws } = feed.balls[i];
    const { commentary: _c, commentarySource: _s, ...http } = b; // AI commentary may land between the two reads
    assert.deepEqual(ws, http);
  });
  await feed.close();
});

test('bad parameters close with a specific code and foreign browser origins are refused', async () => {
  assert.equal(await new Feed({ matchId: 'nope' }).closed, 4404);
  assert.equal(await new Feed({ since: 'abc' }).closed, 4400);
  assert.equal(await new Feed({ since: -5 }).closed, 4400);
  const status = await new Promise((resolve) => {
    const s = new WebSocket(`${WS_URL}/ws?matchId=demo`, { origin: 'https://evil.example' });
    s.on('unexpected-response', (_, res) => resolve(res.statusCode));
    s.on('open', () => resolve('opened'));
    s.on('error', () => {});
  });
  assert.equal(status, 403);
});
