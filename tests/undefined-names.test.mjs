// A name used where it doesn't exist (a typo, or a state declared in another component) still
// builds, but crashes the page when it is shown. That took every chat on the website down in
// Dec 2026, so this looks at every file for names that are neither declared, imported nor built in.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { parse } from '@babel/parser';
import traverseModule from '@babel/traverse';

const traverse = traverseModule.default || traverseModule;
const BROWSER = new Set(`window document navigator location localStorage sessionStorage history screen console fetch
  setTimeout clearTimeout setInterval clearInterval requestAnimationFrame cancelAnimationFrame requestIdleCallback queueMicrotask
  URL URLSearchParams Blob File FileReader FormData Image Audio AudioContext RTCPeerConnection MediaRecorder MediaStream Notification Event CustomEvent
  KeyboardEvent PointerEvent Path2D IntersectionObserver ResizeObserver MutationObserver AbortController Response Request Headers
  crypto performance matchMedia getComputedStyle createImageBitmap OffscreenCanvas TextEncoder TextDecoder atob btoa caches
  Intl Element HTMLElement Node DOMParser CSS alert confirm prompt structuredClone WebSocket Worker self undefined arguments`.split(/\s+/));

const files = fs.readdirSync('src', { recursive: true }).filter((f) => /\.jsx?$/.test(f)).map((f) => path.join('src', f));

export function unknownNames(code) {
  const found = [];
  traverse(parse(code, { sourceType: 'module', plugins: ['jsx'] }), {
    Program(p) {
      for (const [name, node] of Object.entries(p.scope.globals)) {
        if (!BROWSER.has(name) && !(name in globalThis)) found.push(`${name} (line ${node.loc.start.line})`);
      }
    },
  });
  return found;
}

test('the check notices a state that belongs to another component', () => {
  assert.deepEqual(unknownNames('function A() { const [x] = [1]; return x; }\nfunction B() { return <p>{x}</p>; }'), ['x (line 2)']);
});

test('every name used on the website exists', () => {
  const problems = files.flatMap((f) => unknownNames(fs.readFileSync(f, 'utf8')).map((n) => `${f}: ${n}`));
  assert.deepEqual(problems, []);
});
