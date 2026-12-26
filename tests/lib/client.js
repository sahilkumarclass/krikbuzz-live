import { randomUUID } from 'node:crypto';
import WebSocket from 'ws';

export const BASE_URL = (process.env.BASE_URL ?? 'http://localhost').replace(/\/$/, '');
export const WS_URL = (process.env.WS_URL ?? BASE_URL.replace(/^http/, 'ws')).replace(/\/$/, '');
/** The second instance, for tests that prove two backends act as one. Defaults to the same address. */
export const BASE_URL_2 = (process.env.BASE_URL_2 ?? BASE_URL).replace(/\/$/, '');
export const WS_URL_2 = BASE_URL_2.replace(/^http/, 'ws');
export const MATCH = process.env.MATCH_ID ?? 'demo';

export const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

export async function api(method, path, { body, token, base = BASE_URL, headers = {} } = {}) {
  const res = await fetch(base + path, {
    method,
    headers: {
      ...(body !== undefined && { 'Content-Type': 'application/json' }),
      ...(token && { Authorization: `Bearer ${token}` }),
      ...headers,
    },
    body: body === undefined ? undefined : typeof body === 'string' ? body : JSON.stringify(body),
  });
  const text = await res.text();
  let json = null;
  try {
    json = text ? JSON.parse(text) : null;
  } catch {
    // left null: the caller asserts on it
  }
  return { status: res.status, headers: res.headers, json, text };
}

export const newUser = (name = 'Test Fan') => ({
  email: `fan-${randomUUID()}@example.test`,
  password: 'SecurePassword123!',
  name,
});

/** Auth flows must run against an isolated SMTP inbox, never a developer's Gmail account. */
export async function inboxCode(email) {
  const inbox = process.env.MAILPIT_URL;
  if (!inbox || !email.endsWith('@example.test')) throw new Error('Configure a test Mailpit inbox.');
  for (let attempt = 0; attempt < 20; attempt++) {
    const res = await fetch(new URL('/api/v1/messages', inbox));
    const { messages } = await res.json();
    const message = messages.find(m => m.To.some(address => address.Address === email));
    if (message) {
      const data = await (await fetch(new URL('/api/v1/message/' + message.ID, inbox))).json();
      const code = data.Text.match(/\b[0-9]{6}\b/);
      if (code) return code[0];
    }
    await sleep(150);
  }
  throw new Error('No verification code arrived in the test inbox.');
}

export async function finishSignup(challenge) {
  const { email, verificationId } = challenge;
  const code = await inboxCode(email);
  return api('POST', '/api/auth/verify-email', { body: { email, verificationId, code } });
}

export async function signup(name) {
  if (!process.env.MAILPIT_URL) throw new Error('Set MAILPIT_URL to run signup tests.');
  const user = newUser(name);
  const pending = await api('POST', '/api/auth/signup', { body: user });
  if (pending.status !== 202) throw new Error(`Signup failed: ${pending.status}`);
  const res = await finishSignup(pending.json);
  if (res.status !== 200) throw new Error(`Verification failed: ${res.status}`);
  return { ...user, token: res.json.token, id: res.json.user.id };
}

export const match = async (base) => (await api('GET', `/api/matches/${MATCH}`, { base })).json;
export const ballsSince = async (since) =>
  (await api('GET', `/api/matches/${MATCH}/balls?since=${since}`)).json.balls;

/** A recording WebSocket client. */
export class Feed {
  constructor({ since, url = WS_URL, matchId = MATCH } = {}) {
    this.events = [];
    this.balls = [];
    this.waiters = new Set();
    this.socket = new WebSocket(`${url}/ws?matchId=${matchId}${since === undefined ? '' : `&since=${since}`}`);
    this.opened = new Promise((resolve, reject) => {
      this.socket.once('open', resolve);
      this.socket.once('error', reject);
    });
    this.closed = new Promise((resolve) => this.socket.once('close', (code) => resolve(code)));
    this.socket.on('message', (data) => {
      const event = JSON.parse(data.toString());
      event.receivedAt = Date.now();
      this.events.push(event);
      if (event.type === 'ball') this.balls.push(event);
      for (const check of this.waiters) check();
    });
  }

  get seqs() {
    return this.balls.map((b) => b.seq);
  }

  until(predicate, timeoutMs = 15000, what = 'condition') {
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        this.waiters.delete(check);
        reject(new Error(`Timed out waiting for ${what}`));
      }, timeoutMs);
      const check = () => {
        const value = predicate(this);
        if (value) {
          clearTimeout(timer);
          this.waiters.delete(check);
          resolve(value);
        }
      };
      this.waiters.add(check);
      check();
    });
  }

  ballCount(n, timeoutMs = n * 3500 + 5000) {
    return this.until((f) => f.balls.length >= n, timeoutMs, `${n} balls`);
  }

  close() {
    this.socket.close();
    return this.closed;
  }
}

/** Fails unless seqs run upwards by exactly one, which rules out gaps, duplicates and reordering together. */
export function assertContiguous(seqs, first) {
  seqs.forEach((seq, i) => {
    const expected = (first ?? seqs[0]) + i;
    if (seq !== expected) throw new Error(`Expected seq ${expected} at position ${i}, got ${seq}`);
  });
}

/** NTP-style: the sample with the shortest round trip bounds the clock offset most tightly. */
export async function clockOffset(samples = 15) {
  let best = { rtt: Infinity, offset: 0 };
  for (let i = 0; i < samples; i++) {
    const sent = performance.now();
    const wall = Date.now();
    const { json } = await api('GET', '/api/time');
    const rtt = performance.now() - sent;
    if (rtt < best.rtt) best = { rtt, offset: json.epochMs - (wall + rtt / 2) };
  }
  return best;
}
