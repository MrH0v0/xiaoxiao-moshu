// Every printable, projected, or pixel mark uses this assembly of the seven masters.
export const positions = ['body', 'heart', 'foot'];

export function makeSigns(foundation, strokes) {
  const runes = new Map(foundation.runes.map(rune => [rune.id, rune]));
  const defs = Object.entries(strokes.masters).map(([id, master]) =>
    `<g id="rune-master-${id}">${master.paths.map(d => `<path d="${d}"/>`).join('')}</g>`
  ).join('');
  const cuts = 'fill="none" stroke-linejoin="miter" stroke-miterlimit="3" stroke-linecap="square"';
  function root(id) {
    if (!Object.hasOwn(strokes.masters, id)) throw new Error('Missing primitive ' + id);
    return `<g data-primitive="${id}" ${cuts} stroke="currentColor" stroke-width="${strokes.weights.master}"><use href="#rune-master-${id}"/></g>`;
  }
  function rune(id) {
    const entry = runes.get(id);
    if (!entry) throw new Error('Missing rune ' + id);
    const components = entry.parts.map((part, index) => {
      const position = positions[index];
      if (!position || !Object.hasOwn(strokes.masters, part)) throw new Error('Invalid composition ' + id);
      return `<g data-slot="${position}" data-primitive="${part}" stroke="var(--rune-${position},currentColor)" stroke-width="${strokes.weights[position]}" transform="matrix(${strokes.layouts[position].join(' ')})"><use href="#rune-master-${part}"/></g>`;
    });
    const y = entry.parts.length === 2 ? strokes.twoPartOffsetY : 0;
    return `<g data-rune="${id}" ${cuts} transform="translate(0 ${y})">${components.join('')}</g>`;
  }
  return { defs, root, rune };
}
