// Each fragment is drawn in local plane coordinates. The caller supplies its ink and scale.
const path = (d, weight = 'minor', attrs = '') => `<path class="${weight}" d="${d}" ${attrs}/>`;
const face = (d, opacity) => `<path d="${d}" fill="currentColor" fill-opacity="${opacity}" stroke="none"/>`;
const group = (attrs, contents) => `<g ${attrs}>${contents.join('')}</g>`;
const rotated = (angle, contents, attrs = '') => group(`transform="rotate(${angle})" ${attrs}`, contents);
const rivet = (x, y, r = 2) => `<path class="detail" d="M${x} ${y-r}l${r} ${r} -${r} ${r} -${r} -${r}Z" fill="currentColor" stroke="none"/>`;

function boundary() {
  const sides = Array.from({length: 4}, (_, side) => {
    const ticks = Array.from({length: 9}, (_, n) => {
      const x = 20 * (n - 4);
      return path(`M${x} -100v${n === 4 ? 9 : 4}`, 'detail', 'data-feature="division"');
    });
    return rotated(90 * side, [
      path('M-100 -67V-100H-66', 'major'),
      face('M-100 -100h27l-7 5h-15v15l-5 8Z', .6),
      path('M-92 -73v-19h19m-1 8h-10v10', 'minor'),
      rivet(-90,-90,2),
      path('M-62 -100h52m20 0h52', 'minor'),
      ...ticks,
      path('M-9 -96h5l4 4 4-4h5', 'detail'),
    ], 'data-feature="corner-gauge"');
  });
  return group('data-formation="A" fill="none"', [...sides,
    group('data-feature="survey-axes"', [
      path('M0 -7v-20m-3 5 3-5 3 5M6 3l17 10m-6 0h6l-2-5M-6 3l-17 10m6 0h-6l2-5', 'minor'),
      path('M-2 -16h4m10 22-2 4m-22-4 2 4','detail'), rivet(0,0,3),
    ]),
  ]);
}

function lock() {
  const blades = Array.from({length: 8}, (_, i) => rotated(i * 45, [
    face('M-29 -73l20-22 24 4 12 14-12 2-12-7-18 7-11 18Z', .48),
    path('M-29 -73l20-22 24 4 12 14-12 2-12-7-18 7-11 18Z', 'major'),
    path('M-29 -73l14-2m6-20 12 13m12-9v16', 'minor'),
    path('M-24 -64l9-7 7-2-8 13-1 11-7 9-6-8 1-9Z', 'major'),
    face('M-24 -64l9-7-9 20v11l-6-8 1-9Z', .43),
    path('M-25 -52v8m12-29 5-5 10-2', 'detail'),
    rivet(-6,-87,2.3),
  ], 'data-feature="locking-blade"'));
  return group('data-formation="B" fill="none"', blades);
}

function timeReel() {
  // Canvas y increases downward, so decreasing angle winds counterclockwise inward.
  const polar = (t, offset = 0) => {
    const angle = (.079 - 1.36 * t) * 2 * Math.PI;
    const r = 95 - 65 * t + offset;
    return [r * Math.cos(angle), r * Math.sin(angle)];
  };
  const p = (t, offset) => polar(t, offset).map(x => +x.toFixed(2)).join(' ');
  const trace = (from, to, count, offset = 0) => Array.from({length: count + 1}, (_, i) => `${i ? 'L' : 'M'}${p(from + (to-from)*i/count,offset)}`).join('');
  const marks = Array.from({length: 4}, (_, row) => group(`data-feature="five-ticks" data-group="${row+1}"`, Array.from({length: 5}, (_, i) => {
    const t = .034 + row * .235 + i * .035;
    return path(`M${p(t, 1)}L${p(t, i === 0 ? 9 : 5)}`, i === 0 ? 'minor' : 'detail', 'data-feature="time-tick"');
  })));
  const arrow = t => {
    const d = `M${p(t-.019, 0)}L${p(t-.012,3.5)}L${p(t+.007,0)}L${p(t-.012,-2.6)}Z`;
    return face(d,.85);
  };
  const [x,y] = polar(.579);
  return group('data-formation="C" fill="none"', [
    path(trace(0,1,168), 'major', 'data-feature="open-reverse-spiral"'),
    ...marks, arrow(.218), arrow(.924),
    group(`transform="translate(${x.toFixed(2)} ${y.toFixed(2)}) rotate(${((.079-1.36*.579)*360).toFixed(2)})" data-feature="cursor"`, [
      face('M-6 -4l6-4 7 8-7 8-6-4 4-4Z', .8),
      path('M-6 -4l6-4 7 8-7 8-6-4 4-4Z','minor'), rivet(1,0,2),
    ]),
    path(`M${p(0,-3)}L${p(0,3)}`, 'minor'), rivet(...polar(1),2.1),
  ]);
}

function valve() {
  const leaf = [
    face('M-95 0l16-41 15-4 12-26 17 9 12-17 17 24-2 18-17-22-15 13-8-5-15 13-16 3Z', .43),
    path('M-95 0l16-41 15-4 12-26 17 9 12-17 17 24-2 18-17-22-15 13-8-5-15 13-16 3Z','major'),
    path('M-79 -41v6m15-10 1 7m11-33 4 20m13-11-5 16m17-33-2 20', 'minor'),
    face('M-95 0l13-5 14 21 21 15 17 5 11 13 11-1-7 12-15-6-16-10-23-14Z', .55),
    path('M-95 0l13-5 14 21 21 15 17 5 11 13 11-1-7 12-15-6-16-10-23-14Z', 'major'),
    path('M-82 -5l3-30m11 51-1 14m22 1 1 13m16-8v18', 'minor'),
    path('M-8 -37v10l6 6v9m0 20v10l-6 7v15', 'major'),
    path('M-8 -27l-5-6m5 58-5 6', 'detail'),
    rivet(-86,-9,2.5), rivet(-21,-67,2.5), rivet(-19,54,2),
  ];
  return group('data-formation="D" fill="none"', [
    group('data-feature="valve"', [group('data-feature="left-crown"',leaf),group('transform="scale(-1 1)" data-feature="right-crown"',leaf)]),
    group('data-feature="split-seam"', [path('M-2 -7l-4 5 4 4m4-9 4 5-4 4','minor'),rivet(0,6,1.6)]),
    group('data-feature="release-return" opacity=".48"', [
      path('M-12 61l-7 9-20 3-10 9m61-21 6 8 11 2', 'minor'),
      path('M-39 78l-8 7m80-12 6 1 6 5', 'detail'), rivet(-52,85,2), rivet(49,82,1.7),
    ]),
  ]);
}

const formations = { A: boundary, B: lock, C: timeReel, D: valve };

export function formation(id) {
  if (!Object.hasOwn(formations,id)) throw new RangeError(`Unknown formation: ${id}`);
  return formations[id]();
}
