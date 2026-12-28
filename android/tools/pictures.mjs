// Turns the habit pictures in index.html into Android drawables for the widget.
// Run again after changing ICONS there:  node android/tools/pictures.mjs
import { readFileSync, writeFileSync } from 'node:fs';

const root = new URL('../../', import.meta.url);
const page = readFileSync(new URL('index.html', root), 'utf8');
const source = page.match(/const ICONS = \{\n([\s\S]*?)\n\};/)[1];

const oval = (x, y, rx, ry) => `M${x - rx},${y}a${rx},${ry} 0 1,0 ${2 * rx},0a${rx},${ry} 0 1,0 ${-2 * rx},0z`;
const shapes = {
  path: a => a.d,
  circle: a => oval(+a.cx, +a.cy, +a.r, +a.r),
  ellipse: a => oval(+a.cx, +a.cy, +a.rx, +a.ry),
  rect: ({ x, y, width: w, height: h, rx: r }) =>
    `M${+x + +r},${y}h${w - 2 * r}a${r},${r} 0 0,1 ${r},${r}v${h - 2 * r}a${r},${r} 0 0,1 -${r},${r}h-${w - 2 * r}a${r},${r} 0 0,1 -${r},-${r}v-${h - 2 * r}a${r},${r} 0 0,1 ${r},-${r}z`,
};

for (const [, name, svg] of source.matchAll(/^ {2}(\w+): '(.*)',$/gm)) {
  const paths = [...svg.matchAll(/<(\w+) ([^>]*?)\/>/g)].map(([, tag, attributes]) => {
    const a = Object.fromEntries([...attributes.matchAll(/([\w-]+)="([^"]*)"/g)].map(m => [m[1], m[2]]));
    const paint = !a.class ? 'android:strokeColor="#fff" android:strokeWidth="3" android:strokeLineCap="round" android:strokeLineJoin="round"'
      : `android:fillColor="#fff"${a.class.includes('soft-fill') ? ' android:fillAlpha="0.5"' : ''}`;
    return `    <path android:pathData="${shapes[tag](a)}" ${paint} />`;
  });
  writeFileSync(new URL(`android/app/src/main/res/drawable/look_${name}.xml`, root), `<!-- Made by tools/pictures.mjs -->
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="48" android:viewportHeight="48">
${paths.join('\n')}
</vector>
`);
}
