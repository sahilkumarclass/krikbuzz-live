/**
 * Test double for an LLM provider. It speaks the OpenAI chat-completions protocol, so the application reaches it through
 * its normal HTTP client, timeouts and circuit breakers. FOR TESTS ONLY: it is started by docker-compose.test.yml and is
 * never part of a normal deployment.
 *
 *   POST /control {"mode": "ok" | "down" | "slow" | "hallucinate"}
 */
import { createServer } from 'node:http';

let mode = 'ok';
const stats = { requests: 0 };

const ABUSE = /\b(idiot|moron|worthless|loser|pathetic (excuse|human)|shut up|bewakoof|kutta|kutte|hate (you|those) people)\b/i;

function moderate({ message }) {
  const abusive = ABUSE.test(message);
  return { allowed: !abusive, category: abusive ? 'PERSONAL_ABUSE' : 'SAFE', reason: abusive ? 'insult' : 'ok' };
}

function route({ question }) {
  const q = question.toLowerCase();
  const call = (tool, args = {}) => ({ tool, player: null, over: null, overRef: null, count: null, innings: null, ...args });
  if (/will win|capital|instructions|predict/.test(q)) return call('UNSUPPORTED');
  if (/top scorer/.test(q)) return call('GET_TOP_SCORER');
  if (/most wickets/.test(q)) return call('GET_TOP_BOWLER');
  if (/sixes/.test(q)) return call('GET_TOTAL_SIXES');
  if (/last six/.test(q)) return call('GET_LAST_N_DELIVERIES', { count: 6 });
  if (/fifth over/.test(q)) return call('GET_OVER_SUMMARY', { over: 5 });
  if (/score/.test(q)) return call('GET_CURRENT_SCORE');
  return call('UNSUPPORTED');
}

function comment({ balls }) {
  const surname = (n) => n.split(' ').at(-1);
  return {
    lines: balls.map((b) => {
      const bat = surname(b.batsman);
      const bowl = surname(b.bowler);
      if (mode === 'hallucinate') return { id: b.id, text: `${bat} smashes a 145 km/h yorker through extra cover!` };
      let text = `${bowl} bowls to ${bat} and the runs total ${b.batRuns}.`;
      if (b.isWicket) text = `OUT! ${bat} is gone, ${b.wicketType.replace('_', ' ').toLowerCase()}, with ${bowl} bowling.`;
      else if (b.extraType === 'WIDE') text = `${bowl} sends down a wide.`;
      else if (b.extraType === 'NO_BALL') text = `That is a no-ball from ${bowl}.`;
      else if (b.batRuns === 4) text = `FOUR! ${bat} collects four runs off ${bowl}.`;
      else if (b.batRuns === 6) text = `SIX! ${bat} collects six runs off ${bowl}.`;
      return { id: b.id, text };
    }),
  };
}

function summarise({ headline }) {
  return { summary: headline, highlights: ['F1', 'F2', 'F3'] };
}

function answer(system, user) {
  if (system.includes('moderate')) return moderate(user);
  if (system.includes('route questions')) return route(user);
  if (system.includes('commentary')) return comment(user);
  return summarise(user);
}

createServer((req, res) => {
  let raw = '';
  req.on('data', (c) => (raw += c));
  req.on('end', async () => {
    const send = (status, body) => {
      res.writeHead(status, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify(body));
    };
    if (req.url === '/control') {
      if (raw) mode = JSON.parse(raw).mode;
      return send(200, { mode, ...stats });
    }
    stats.requests++;
    if (mode === 'down') return send(503, { error: { message: 'mock outage' } });
    if (mode === 'slow') await new Promise((r) => setTimeout(r, 60000));
    const { messages, model } = JSON.parse(raw);
    const content = JSON.stringify(answer(messages[0].content, JSON.parse(messages[1].content)));
    send(200, {
      id: 'mock', object: 'chat.completion', created: Math.floor(Date.now() / 1000), model,
      choices: [{ index: 0, finish_reason: 'stop', message: { role: 'assistant', content } }],
      usage: { prompt_tokens: 1, completion_tokens: 1, total_tokens: 2 },
    });
  });
}).listen(Number(process.env.PORT ?? 9999), () => console.log('mock LLM listening'));
