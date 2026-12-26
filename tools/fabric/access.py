"""Resolve a small set of vanilla access changes into both development and Fabric namespaces."""
import re


def widen(tiny, minor):
    renderer = 'net/minecraft/client/renderer/'
    render_type = renderer + ('rendertype/' if minor == 11 else '') + 'RenderType'
    shard = renderer + 'RenderStateShard'
    classes = set()
    methods = {render_type: {'create'}}
    fields = {
        renderer + 'LevelRenderer': {'ticks'},
        'net/minecraft/server/network/ServerCommonPacketListenerImpl': {'connection'},
        'net/minecraft/network/Connection': {'channel'},
    }
    if minor >= 9:
        methods['net/minecraft/server/network/ServerGamePacketListenerImpl'] = {'markClientLoaded'}
    if minor < 5:
        classes.update({render_type+'$CompositeState', render_type+'$CompositeRenderType',
                        render_type+'$CompositeState$CompositeStateBuilder',
                        shard+'$ShaderStateShard', shard+'$TextureStateShard'})
        fields[shard] = {'TRANSLUCENT_TRANSPARENCY', 'NO_CULL', 'COLOR_WRITE', 'POSITION_COLOR_SHADER',
                         'LIGHTNING_TRANSPARENCY', 'RENDERTYPE_LIGHTNING_SHADER', 'WEATHER_TARGET'}
    names, rows = {}, []
    with tiny.open(encoding='utf8') as stream:
        if stream.readline().strip() != 'tiny\t2\t0\tofficial\tintermediary\tnamed':
            raise ValueError("Unexpected mapping namespaces")
        for line in stream:
            if line.startswith('c\t'):
                _, owner, intermediary, named = line.rstrip('\n').split('\t')
                names[owner] = (intermediary, named)
                active = named in fields or named in methods
                if named in classes:
                    rows.append(('class', owner, None, None))
            elif active and line.startswith(('\tm\t', '\tf\t')):
                _, kind, desc, obf, intermediary, member = line.rstrip('\n').split('\t')
                if member in (fields if kind == 'f' else methods).get(named, ()):
                    rows.append(('field' if kind == 'f' else 'method', owner, (intermediary, member), desc))
    def emit(index, namespace):
        result = ["accessWidener v2 " + namespace]
        for kind, owner, member, desc in rows:
            row = f"accessible {kind} {names[owner][index]}"
            if member:
                descriptor = re.sub(r'L([^;]+);', lambda m: 'L' + names.get(m[1], (m[1], m[1]))[index] + ';', desc)
                row += f" {member[index]} {descriptor}"
            result.append(row)
        return ("\n".join(result)+"\n").encode()
    return emit(1, "named"), emit(0, "intermediary")
