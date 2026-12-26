import assert from 'node:assert/strict';
import test from 'node:test';
import { assertContiguous, ballsSince, Feed, match, sleep } from '../lib/client.js';

test('a dropped client resumes with every missed ball, then continues live', async () => {
  const first = new Feed();
  await first.ballCount(3);
  await first.close();
  const last = first.seqs.at(-1);

  while ((await match()).latestSeq < last + 5) await sleep(500);
  const missedUpTo = (await match()).latestSeq;

  const second = new Feed({ since: last });
  await second.until((f) => f.balls.at(-1)?.seq >= missedUpTo + 2, 20000, 'replay and two live balls');
  assertContiguous(second.seqs, last + 1);

  const persisted = (await ballsSince(last)).map((b) => b.seq);
  assert.deepEqual(second.seqs, persisted.slice(0, second.seqs.length));
  await second.close();
});

test('reconnecting at any moment while balls are being bowled never loses or repeats one', async () => {
  // Fifty connects spread over several deliveries, each with a history to replay, so many of them straddle a new ball.
  const { latestSeq } = await match();
  const since = Math.max(0, latestSeq - 200);
  const feeds = [];
  for (let i = 0; i < 50; i++) {
    feeds.push(new Feed({ since }));
    await sleep(120);
  }
  const target = (await match()).latestSeq + 2;
  await Promise.all(feeds.map((f) => f.until((x) => x.balls.at(-1)?.seq >= target, 20000, 'live balls after replay')));
  feeds.forEach((f) => assertContiguous(f.seqs, since + 1));
  await Promise.all(feeds.map((f) => f.close()));
});

test('repeated short sessions chained by last sequence reproduce the stream exactly', async () => {
  let last = (await match()).latestSeq;
  const start = last;
  const seen = [];
  for (let i = 0; i < 8; i++) {
    const feed = new Feed({ since: last });
    await feed.opened;
    await sleep(700 + i * 130);
    await feed.close();
    seen.push(...feed.seqs);
    last = feed.seqs.at(-1) ?? last;
    await sleep(300);
  }
  assertContiguous(seen, start + 1);
  assert.ok(seen.length >= 3);
});
