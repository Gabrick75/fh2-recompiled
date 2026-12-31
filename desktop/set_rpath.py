#!/usr/bin/env python3
"""Makes ELF files look for their libraries beside themselves: writes $ORIGIN over the build's (longer) RUNPATH."""
import struct
import sys

for path in sys.argv[1:]:
    data = bytearray(open(path, 'rb').read())
    assert data[:6] == b'\x7fELF\x02\x01', path
    table, = struct.unpack_from('<Q', data, 0x20)
    size, count = struct.unpack_from('<HH', data, 0x36)
    segments = [struct.unpack_from('<IIQQQQQQ', data, table + i * size) for i in range(count)]
    dynamic = next((s for s in segments if s[0] == 2), None)
    strings = runpath = None
    for at in range(dynamic[2], dynamic[2] + dynamic[5], 16):
        tag, value = struct.unpack_from('<QQ', data, at)
        if tag == 5:
            strings = value
        elif tag in (15, 29):
            runpath = value
    if runpath is None:
        continue
    load = next(s for s in segments if s[0] == 1 and s[3] <= strings < s[3] + s[5])
    start = strings - load[3] + load[2] + runpath
    end = data.index(0, start)
    new = b'$ORIGIN'
    assert end - start >= len(new), path
    data[start:end] = new + b'\0' * (end - start - len(new))
    open(path, 'wb').write(data)
