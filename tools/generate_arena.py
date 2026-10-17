"""Writes the GameTest arena structure (stone floor at y=0, air above).

Usage: python3 tools/generate_arena.py neoforge/src/gametest/resources/data/sbw_warfare_additions/structure/arena.nbt 16 10 48 3955
"""
import gzip, struct, sys

def tag_string(s):
    b = s.encode('utf-8'); return struct.pack('>H', len(b)) + b

def named(tid, name, payload):
    return bytes([tid]) + tag_string(name) + payload

def p_int(v): return struct.pack('>i', v)
def p_list(tid, items): return bytes([tid]) + p_int(len(items)) + b''.join(items)
def p_compound(entries): return b''.join(entries) + b'\x00'

out, sx, sy, sz, dv = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4]), int(sys.argv[5])
palette = [p_compound([named(8, 'Name', tag_string('minecraft:stone'))]),
           p_compound([named(8, 'Name', tag_string('minecraft:air'))])]
blocks = []
for x in range(sx):
    for y in range(sy):
        for z in range(sz):
            state = 0 if y == 0 else 1
            blocks.append(p_compound([named(9, 'pos', p_list(3, [p_int(x), p_int(y), p_int(z)])),
                                      named(3, 'state', p_int(state))]))
root = p_compound([
    named(3, 'DataVersion', p_int(dv)),
    named(9, 'size', p_list(3, [p_int(sx), p_int(sy), p_int(sz)])),
    named(9, 'palette', p_list(10, palette)),
    named(9, 'blocks', p_list(10, blocks)),
    named(9, 'entities', p_list(10, [])),
])
with gzip.open(out, 'wb') as f:
    f.write(named(10, '', root))
