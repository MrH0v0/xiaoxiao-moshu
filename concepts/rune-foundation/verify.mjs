import assert from 'node:assert/strict';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { isDeepStrictEqual } from 'node:util';
import { fileURLToPath } from 'node:url';
import { resolve, sep } from 'node:path';

const root = fileURLToPath(new URL('../../', import.meta.url));
const read = path => readFileSync(resolve(root, path), 'utf8');
const resource = name => JSON.parse(read('src/main/resources/assets/cleavetime/runes/' + name + '.json'));
const script = JSON.parse(read('concepts/sky-hourglass/covenant/script.json'));
const archive = resolve(root,'concepts/rune-foundation/editions');
const data = Object.fromEntries(['foundation','strokes','spells'].map(k => [k,resource(k)]));
const baseFile = resolve(archive,'1.0.0.json');
const sealing = process.argv.includes('--seal');
assert(existsSync(baseFile) || (sealing && data.foundation.version==='1.0.0'),'missing first-edition reference');
const core = existsSync(baseFile) ? JSON.parse(readFileSync(baseFile,'utf8')).foundation : structuredClone(data.foundation);
const nonempty = s => typeof s === 'string' && s.trim().length > 0;
function unique(rows, label) {
  const map = new Map();
  for (const row of rows) {
    assert.match(row.id, /^[a-z][a-z0-9_]*$/);
    assert(!map.has(row.id), label + ' duplicate ' + row.id);
    map.set(row.id, row);
  }
  return map;
}
function keys(a,b,label) {
  assert.deepEqual(Object.keys(a).sort(), Object.keys(b).sort(),label);
}
function verify({foundation, strokes, spells}) {
  assert(nonempty(foundation.version));
  assert.equal(strokes.version,foundation.version);
  assert.equal(spells.version,foundation.version);
  const primitives = unique(foundation.primitives,'primitive');
  const runes = unique(foundation.runes,'rune');
  for (const row of [...primitives.values(), ...runes.values()]) {
    assert([row.name,row.meaning].every(nonempty),row.id);
    assert(row.words.length && row.words.every(word => Object.hasOwn(script.glyphs,word)),row.id + ' words');
  }
  keys(strokes.masters,Object.fromEntries(primitives),'master coverage');
  assert.equal(strokes.grid,64);
  const ids = [...primitives.keys(), ...runes.keys()];
  assert.equal(new Set(ids).size,ids.length,'shared glyph id');
  const {order,cell,columns} = strokes.spriteSheet;
  assert.deepEqual([...order].sort(),ids.sort(),'sprite coverage');
  assert([cell,columns].every(v => Number.isSafeInteger(v) && v > 0),'sprite dimensions');
  assert(Number.isFinite(strokes.twoPartOffsetY) && Math.abs(strokes.twoPartOffsetY) < strokes.grid,'body offset');
  keys(strokes.weights,{master:1,body:1,heart:1,foot:1},'weights');
  assert(Object.values(strokes.weights).every(v => Number.isFinite(v) && v > 0 && v < strokes.grid),'stroke width');
  keys(strokes.layouts,{body:1,heart:1,foot:1},'layouts');
  for (const matrix of Object.values(strokes.layouts)) {
    assert(matrix.length === 6 && matrix.every(Number.isFinite) && matrix[0]*matrix[3] > matrix[1]*matrix[2],'invalid matrix');
  }
  const seen = new Set();
  for (const p of primitives.values()) {
    assert([p.origin,p.invariant].every(nonempty),p.id);
    const {paths} = strokes.masters[p.id];
    assert(paths.length && paths.every(path => /^M/i.test(path) && !/[^MmLlHhVvCcSsQqTtAaZz0-9.,+\s-]/.test(path)),p.id + ' paths');
    const sig = paths.map(path => path.replace(/[\s,]+/g,' ').trim()).sort().join('|');
    assert(!seen.has(sig),'duplicate master ' + p.id);
    seen.add(sig);
  }
  for (const published of core.runes) {
    const active=runes.get(published.id);
    assert(active,published.id+' missing published rune');
    assert.deepEqual(active.parts,published.parts,published.id+' published recipe');
    assert.deepEqual(active.inputs,published.inputs,published.id+' published inputs');
    assert.deepEqual(active.outputs,published.outputs,published.id+' published outputs');
  }
  const recipes = new Set();
  for (const r of runes.values()) {
    assert(r.parts.length >= 2 && r.parts.length <= 3 && r.parts.every(p => primitives.has(p)),r.id+' parts');
    const recipe = r.parts.join('/');
    assert(!recipes.has(recipe),'duplicate recipe ' + recipe);
    recipes.add(recipe);
    assert(nonempty(r.derivation),r.id + ' derivation');
    assert(Object.values(r.inputs).every(nonempty) && Object.keys(r.outputs).length && Object.values(r.outputs).every(nonempty), r.id + ' ports');
  }
  const catalogue = unique(spells.spells,'spell');
  for (const s of catalogue.values()) {
    unique(s.nodes,'node');
    const evidence = new Map();
    for (const item of s.evidence) {
      assert(nonempty(item.id) && nonempty(item.kind) && !evidence.has(item.id),'invalid evidence '+item.id);
      evidence.set(item.id,item.kind);
    }
    for (const item of [...Object.values(s.bindings),...s.nodes]) {
      assert(Array.isArray(item.evidence) && item.evidence.length && item.evidence.every(id => evidence.has(id)),'unknown or missing evidence '+item.evidence);
    }
    const ports = new Map(Object.entries(s.bindings).map(([k,v]) => {
      assert([v.type,v.label,v.source].every(nonempty),s.id+' binding '+k);
      return ['$'+k,v.type];
    }));
    for (const n of s.nodes) {
      const rune = runes.get(n.rune);
      assert(rune,n.id+' undefined rune');
      keys(n.inputs,rune.inputs,n.id+' inputs');
      for (const [port,ref] of Object.entries(n.inputs)) assert.equal(ports.get(ref),rune.inputs[port],n.id+'.'+port+' <- '+ref);
      for (const [port,type] of Object.entries(rune.outputs)) ports.set(n.id+'.'+port,type);
      assert(['inscription','design'].includes(n.basis) && nonempty(n.note),n.id+' basis');
      assert(Array.isArray(n.clauses) && n.clauses.every(c => Object.hasOwn(script.clauses,c)),n.id+' clauses');
      if (n.clauses.length) assert(n.evidence.some(id => evidence.get(id) === 'inscription'),n.id+' inscription evidence');
      if (n.basis === 'inscription') assert(n.clauses.some(c => script.clauses[c].some(w => rune.words.includes(w))),n.id+' inscription');
    }
    assert(s.evidence.length,s.id+' evidence');
    for (const e of s.evidence) {
      assert(resolve(root,e.file).startsWith(resolve(root)+sep) && nonempty(e.anchor) && nonempty(e.note),s.id+' evidence');
      const source = read(e.file);
      // The sealed cleave evidence predates the two mode flags in finishCut.
      // Keep the edition immutable and check the full current call, including flag order.
      if (s.id === 'cleave' && e.id === 'cast' && e.kind === 'implementation'
          && e.file === 'src/main/java/dev/cleavetime/net/SpellNet.java'
          && e.anchor === 'Cleave.castPath(player.serverLevel(), stroke.eye, stroke.rays, player)') {
        const call = 'Component result = Cleave.castPath(player.serverLevel(), stroke.eye, stroke.rays, player, unbound, sky);';
        assert(source.split('\n').some(line => line.trim() === call),e.file+' missing '+call);
      } else if (s.id === 'rewind' && e.id === 'restore' && e.kind === 'implementation'
          && e.file === 'src/main/java/dev/cleavetime/net/SpellNet.java'
          && e.anchor === 'LocalTime.restore(player, release.targetBlock, pending.point,') {
        // The sealed restore call predates the landing callback. Verify the locked block and release point.
        const call = 'LocalTime.Result result = LocalTime.restoreWithLanding(player, release.targetBlock, pending.point, (samples, landing) -> {';
        assert(source.split('\n').some(line => line.trim() === call),e.file+' missing '+call);
      } else {
        assert(source.includes(e.anchor),e.file+' missing '+e.anchor);
      }
    }
    for (const ref of Object.values(s.outcomes)) assert(!ref.startsWith('$') && ports.has(ref),s.id+' outcome '+ref);
    if (['rewind','cleave'].includes(s.id)) {
      assert.equal(ports.get(s.outcomes.success),'world_change');
      const endpoint = s.nodes.find(n => n.id === s.outcomes.success.split('.')[0]);
      assert.equal(endpoint.rune,s.id === 'rewind' ? 'restore' : 'cleave');
      const release = s.nodes.find(n => n.id === endpoint.inputs.at.split('.')[0]);
      assert.equal(release?.rune,'release','release edge required');
      assert.equal(s.nodes.find(n => n.id === release.inputs.allow.split('.')[0])?.rune,s.id === 'rewind' ? 'ready' : 'trace');
      if (s.id === 'rewind') {
        assert.equal(ports.get(s.outcomes.cancelled),'no_change');
        const cancel = s.nodes.find(n => n.id === s.outcomes.cancelled.split('.')[0]);
        assert.equal(cancel.rune,'cancel');
        assert.equal(cancel.inputs.edge,'$broken');
        assert.equal(s.bindings.broken.type,'break_edge');
        for (const [key,value,unit] of [['side',10,'section'],['span',8,'second'],['delta',20,'second']]) {
          assert.equal(s.bindings[key].value,value);
          assert.equal(s.bindings[key].unit,unit);
        }
        const past = s.nodes.find(n => n.id === endpoint.inputs.then.split('.')[0]);
        assert.equal(past?.rune,'past');
        assert.equal(past.inputs.at,endpoint.inputs.at,'same release instant');
        assert.equal(past.inputs.delta,'$delta');
        const ready = s.nodes.find(n => n.id === release.inputs.allow.split('.')[0]);
        assert.equal(ready.inputs.span,'$span');
        const domain = s.nodes.find(n => n.id === endpoint.inputs.region.split('.')[0]);
        assert.equal(domain?.rune,'domain');
        const anchor = s.nodes.find(n => domain.inputs.origin === n.id+'.origin');
        assert.equal(anchor?.rune,'anchor');
        assert.equal(anchor.inputs.point,'$aimed_block');
        assert.deepEqual(script.clauses[s.bindings.aimed_block.source],['ANCHOR','AIM_BLOCK','BEGIN']);
        assert.equal(domain.inputs.side,'$side');
        assert.equal(s.bindings.side.blocksPerSection,16);
        for (const key of ['side','span','delta']) {
          const binding = s.bindings[key];
          const tokens = script.clauses[binding.source];
          const numeral = String(binding.value).split('').map(digit => 'D'+digit);
          assert(tokens.join(' ').includes([...numeral,binding.unit.toUpperCase()].join(' ')),key+' inscription quantity');
        }
      } else {
        const trace = s.nodes.find(n => n.id === release.inputs.allow.split('.')[0]);
        assert.equal(endpoint.inputs.path,trace.id+'.path');
        assert.equal(release.inputs.allow,trace.id+'.allow');
        assert.equal(endpoint.inputs.reach,'$reach');
        assert.equal(s.bindings.reach.config,'cleaveRangeBlocks');
        assert.equal(s.bindings.reach.unit,'block');
      }
    }
  }
  assert(catalogue.has('rewind') && catalogue.has('cleave'));
}
verify(data);
// Freeze just the portions of the separate language used by this edition. A future,
// unrelated covenant sentence can be added without invalidating the existing spell book.
const clauses=new Set(data.spells.spells.flatMap(s=>s.nodes.flatMap(n=>n.clauses)));
const terms=new Set([
  ...script.numbers.order, ...[...data.foundation.primitives,...data.foundation.runes].flatMap(row=>row.words),
  ...Array.from(clauses,c=>script.clauses[c]).flat()
]);
const subset=(entries,wanted)=>Object.fromEntries(Object.entries(entries).filter(([id])=>wanted.has(id)));
const covenant={name:script.name,numbers:script.numbers,glyphs:subset(script.glyphs,terms),clauses:subset(script.clauses,clauses),translations:subset(script.translations,clauses)};
const version=data.foundation.version;
assert.match(version,/^\d+\.\d+\.\d+(?:-[a-zA-Z0-9.-]+)?$/,'edition version');
const editionFile=resolve(archive,version+'.json');
const edition={version,...data,covenant};
if(existsSync(editionFile)) {
  const recorded=JSON.parse(readFileSync(editionFile,'utf8'));
  for(const key of Object.keys(edition)) {
    assert(isDeepStrictEqual(recorded[key],edition[key]),version+' published '+key+' differs from the active source');
  }
} else if(sealing) {
  mkdirSync(archive,{recursive:true});
  writeFileSync(editionFile,JSON.stringify(edition,null,2)+'\n',{flag:'wx'});
  console.log('Sealed local edition '+version+'.');
} else {
  console.log('Draft edition '+version+'.');
}
if (process.argv.includes('--selftest')) {
  const rewind = d => d.spells.spells.find(s => s.id === 'rewind');
  const mutations = [
    d => { const n = rewind(d).nodes.find(n => n.rune === 'restore'); n.inputs.at = rewind(d).nodes.find(n => n.rune === 'ready').id+'.allow'; },
    d => { rewind(d).nodes.find(n => n.rune === 'domain').inputs.side = '$span'; },
    d => { const s=rewind(d); s.bindings.foot=s.bindings.aimed_block; s.nodes.find(n => n.rune==='anchor').inputs.point='$foot'; },
    d => { d.foundation.runes[0].parts.reverse(); },
    d => { d.foundation.runes[1].parts = d.foundation.runes[0].parts; },
    d => { d.strokes.masters.flow = d.strokes.masters.pin; },
    d => { rewind(d).nodes.reverse(); },
    d => { rewind(d).evidence[0].anchor = 'missing-source-anchor-847322'; },
    d => { d.strokes.version += '-wrong'; },
    d => { d.strokes.layouts.body[0] *= -1; },
    d => { d.strokes.spriteSheet.order.pop(); },
    d => { rewind(d).nodes[0].evidence = ['missing']; },
    d => { rewind(d).nodes.find(n => n.rune === 'past').inputs.delta = '$span'; },
    d => { rewind(d).outcomes.cancelled = rewind(d).outcomes.success; },
    d => {
      const spell = d.spells.spells.find(s => s.id === 'cleave');
      const i = spell.nodes.findIndex(n => n.rune === 'trace');
      const other = structuredClone(spell.nodes[i]);
      other.id = 'other_trace';
      spell.nodes.splice(i+1,0,other);
      spell.nodes.find(n => n.rune === 'cleave').inputs.path = 'other_trace.path';
    },
  ];
  for (const mutate of mutations) {
    const broken = structuredClone(data);
    mutate(broken);
    assert.throws(() => verify(broken));
  }
  console.log(mutations.length+' negative cases rejected.');
}
console.log('Rune foundation verified.');



