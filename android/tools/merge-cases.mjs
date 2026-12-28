// Runs the web app's own code on made-up habits and records what it does, so that
// the tests can hold the Android app to the same results. Run again after changing
// serialize, parse, merge, ICONS or LOOKS in index.html:
//   node android/tools/merge-cases.mjs [number of cases] [output file]
import { readFileSync, writeFileSync } from 'node:fs';

const page = readFileSync(new URL('../../index.html', import.meta.url), 'utf8');
const cut = (from, to) => page.slice(page.indexOf(from), page.indexOf(to, page.indexOf(from)));
const { serialize, parse, merge, iconOf } = new Function(`
  const DAY = 864e5;
  const iso = day => new Date(day * DAY).toISOString().slice(0, 10);
  ${cut('const ICONS =', 'const picture =')}
  ${cut('function serialize(', 'async function github(')}
  return { serialize, parse, merge, iconOf };
`)();

let seed = 7; // The same cases every time.
const random = n => { seed = (seed * 1103515245 + 12345) % 2147483648; return Math.floor(seed / 65536) % n; };
const chance = percent => random(100) < percent;
const NAMES = ['Fajr', 'fajr', 'Dohr', 'Asr', 'Maghrib', 'ISHI', 'Été "x" \\ / \t', 'قرآن 🌙', 'Read <b>', 'Line\u2028\u0001\u007f', 'Gym', 'z'];
const habit = id => ({
  id, name: NAMES[random(NAMES.length)], start: 20700 + random(60), addYes: chance(40) ? random(400) - 5 : 0, addNo: chance(40) ? random(400) - 5 : 0,
  ...(chance(20) && { icon: 'star' }), yes: new Set(Array.from({ length: random(12) }, () => 20700 + random(100))),
});
const change = list => {
  const result = parse(serialize(list)).filter(() => !chance(10));
  for (const h of result) {
    if (chance(40)) { const d = 20700 + random(100); h.yes.has(d) ? h.yes.delete(d) : h.yes.add(d); }
    if (chance(20)) h.addYes += random(9) - 4;
    if (chance(20)) h.addNo += random(9) - 4;
    if (chance(10)) h.name = NAMES[random(NAMES.length)];
    if (chance(10)) h.start -= random(9);
    if (chance(10)) h.icon = 'moon';
    else if (chance(5)) delete h.icon;
  }
  while (chance(25)) result.push(habit('n' + random(1e6)));
  if (result.length > 1 && chance(10)) result.reverse();
  return result;
};
const count = Number(process.argv[2]) || 80;
const merges = Array.from({ length: count }, () => {
  const old = Array.from({ length: random(5) }, (_, i) => habit('h' + i));
  const lists = [chance(20) ? [] : old, change(old), change(old)].map(serialize);
  return [...lists, serialize(merge(...lists.map(parse)))];
});
const names = [...NAMES, 'Fadjr', 'Dhuhr', 'Zuhr', 'Icha', 'Isha', 'Subh', 'Walk 5 km', 'No phone', 'Sleep early', 'Call family', 'Save money', 'Basra', 'Journal'];
const icons = names.map(name => [name, iconOf({ name }) || '']);
writeFileSync(process.argv[3] || new URL('../app/src/test/resources/web-app-cases.json', import.meta.url), JSON.stringify({ merges, icons }));
