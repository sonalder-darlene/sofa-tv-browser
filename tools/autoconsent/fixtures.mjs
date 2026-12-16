// Writes what autoconsent's own filterCompactRules gives for a set of addresses, so the unit test can check Sofa's
// Kotlin copy of it (consent/ConsentRules.kt) against the original. Each case keeps the rule names and the kept
// strings as SHA-256 digests, which keeps the file small. Usage: node fixtures.mjs RULES OUT
import { filterCompactRules } from '@duckduckgo/autoconsent';
import { createHash } from 'node:crypto';
import fs from 'node:fs';

const [rulesPath, outPath] = process.argv.slice(2);
const rules = JSON.parse(fs.readFileSync(rulesPath, 'utf8'));
const urls = [
  'https://www.example.com/',
  'https://example.org/some/page?x=1',
  'http://192.168.1.1/',
  'https://consent.youtube.com/m?continue=https%3A%2F%2Fwww.youtube.com%2F',
  'https://consent.google.com/ml?continue=https://www.google.com/',
  'about:blank',
];
// An address for every 40th site-specific rule, made from its own pattern: "^https?://(www\.)?a\.example/" gives
// "https://a.example/".
const [from, to] = rules.index.specificRuleRange;
for (let i = from; i < to; i += 40) {
  const p = rules.r[i][3].replace(/^\^/, '').replace('https?', 'https').replace(/\([^)]*\)\?/g, '').replaceAll('\\.', '.');
  const m = /^https?:\/\/[a-z0-9.-]+\//i.exec(p);
  if (m) urls.push(m[0]);
}
const sha = (s) => createHash('sha256').update(s).digest('hex');
const cases = [];
for (const url of urls) for (const mainFrame of [true, false]) {
  const out = filterCompactRules(rules, { url, mainFrame });
  cases.push({
    url, mainFrame,
    rules: out.r.length, names: sha(out.r.map((r) => r[1]).join('\n')),
    strings: out.s.length, kept: sha(out.s.join('\u0000')),
  });
}
fs.writeFileSync(outPath, JSON.stringify(cases, null, 1) + '\n');
console.log(`${cases.length} cases -> ${outPath}`);
