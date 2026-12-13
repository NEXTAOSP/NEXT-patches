#!/usr/bin/env node
// AuroraAOSP boot animation offline renderer.
// Serves web/ + fonts/, drives headless Chromium, collects JPEG frames.
//
//   node render.mjs --out ../phone-z60u-aurora
//   node render.mjs --mode still --name still.jpg --phase 0.1 --wipe 0.9
//
// The page renders deterministically from phase/params - no wall clock.

import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, '..');

const argv = process.argv.slice(2);
const arg = (k, d) => {
  const i = argv.indexOf('--' + k);
  return i >= 0 ? argv[i + 1] : d;
};
const flag = k => argv.includes('--' + k);

const W = parseInt(arg('w', '1116'), 10);
const H = parseInt(arg('h', '2480'), 10);
const FPS = parseFloat(arg('fps', '30'));
const LOOP = parseFloat(arg('loop', '6'));
const N0 = parseInt(arg('n0', '84'), 10);
const N1 = parseInt(arg('n1', '180'), 10);
const MODE = arg('mode', 'full');
const QUALITY = arg('q', '0.93');
const OUT = path.resolve(arg('out', path.join(ROOT, 'out-aurora')));
const TIMEOUT = parseInt(arg('timeout', '3600'), 10) * 1000;

const chrome = arg('chrome', '/usr/bin/chromium');
const tmp = path.join(OUT, '.tmp');
fs.mkdirSync(path.join(OUT, 'part0'), { recursive: true });
fs.mkdirSync(path.join(OUT, 'part1'), { recursive: true });
fs.mkdirSync(tmp, { recursive: true });

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.glsl': 'text/plain; charset=utf-8',
  '.ttf': 'font/ttf',
  '.js': 'text/javascript; charset=utf-8',
};

let finished = null;

const server = http.createServer((req, res) => {
  const url = new URL(req.url, 'http://127.0.0.1');

  if (req.method === 'POST' && url.pathname === '/frame') {
    const name = url.searchParams.get('name');
    if (!name || name.includes('..')) { res.writeHead(400); res.end(); return; }
    const dest = path.join(OUT, name);
    fs.mkdirSync(path.dirname(dest), { recursive: true });
    const chunks = [];
    req.on('data', c => chunks.push(c));
    req.on('end', () => {
      fs.writeFileSync(dest, Buffer.concat(chunks));
      res.writeHead(200); res.end('ok');
    });
    return;
  }

  if (req.method === 'POST' && url.pathname === '/log') {
    const chunks = [];
    req.on('data', c => chunks.push(c));
    req.on('end', () => { console.log('[page]', Buffer.concat(chunks).toString()); res.writeHead(200); res.end(); });
    return;
  }

  if (req.method === 'POST' && url.pathname === '/done') {
    res.writeHead(200); res.end('ok');
    if (finished) finished(url.searchParams.get('error') ? 2 : 0);
    return;
  }

  let p = url.pathname === '/' ? '/index.html' : decodeURIComponent(url.pathname);
  let file;
  if (p.startsWith('/fonts/')) file = path.join(HERE, 'fonts', p.slice('/fonts/'.length));
  else file = path.join(HERE, p);
  fs.readFile(file, (err, buf) => {
    if (err) { res.writeHead(404); res.end('not found'); return; }
    res.writeHead(200, { 'content-type': MIME[path.extname(file)] || 'application/octet-stream' });
    res.end(buf);
  });
});

await new Promise(r => server.listen(0, '127.0.0.1', r));
const port = server.address().port;

const query = new URLSearchParams({
  w: W, h: H, fps: FPS, loop: LOOP, n0: N0, n1: N1,
  mode: MODE, q: QUALITY,
});
for (const k of ['phase', 'intro', 'descend', 'mountain', 'wipe', 'text', 'name']) {
  const v = arg(k);
  if (v !== undefined) query.set(k, v);
}

const url = `http://127.0.0.1:${port}/index.html?${query}`;
console.log('render', url);
console.log('out   ', OUT);

const child = spawn(chrome, [
  '--headless=new',
  '--no-sandbox',
  '--no-zygote',
  '--disable-dev-shm-usage',
  '--disable-gpu-sandbox',
  '--enable-unsafe-swiftshader',
  '--use-angle=swiftshader',
  '--disable-crash-reporter',
  '--disable-breakpad',
  '--hide-scrollbars',
  '--force-device-scale-factor=1',
  `--user-data-dir=${path.join(tmp, 'profile')}`,
  `--window-size=${W},${H}`,
  url,
], {
  env: { ...process.env, HOME: tmp, TMPDIR: tmp },
  stdio: ['ignore', 'ignore', 'pipe'],
});

const errlog = fs.createWriteStream(path.join(OUT, 'chromium.log'));
child.stderr.pipe(errlog);

const started = Date.now();
const code = await new Promise(resolve => {
  finished = resolve;
  child.on('exit', c => resolve(c ?? 1));
  setTimeout(() => { console.error('timeout'); resolve(3); }, TIMEOUT);
});

try { child.kill('SIGKILL'); } catch {}
server.close();

const secs = ((Date.now() - started) / 1000).toFixed(1);
const count = (d) => { try { return fs.readdirSync(path.join(OUT, d)).length; } catch { return 0; } };
console.log(`done code=${code} ${secs}s  part0=${count('part0')} part1=${count('part1')}`);
process.exit(code === 0 ? 0 : 1);
