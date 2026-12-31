#!/usr/bin/env python3
"""Makes ELF files look for their libraries beside themselves: writes $ORIGIN over the build's (longer) RUNPATH.

The source paths inside them (__FILE__) also lose the name of the builder's home folder, for one of the same length.
"""
import os
import struct
import sys

HOME = os.path.expanduser('~').encode()

for path in sys.argv[1:]:
    data = bytearray(open(path, 'rb').read())
    data = data.replace(HOME, b'/home/'.ljust(len(HOME), b'x') if len(HOME) > 6 else HOME)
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
        open(path, 'wb').write(data)
        continue
    load = next(s for s in segments if s[0] == 1 and s[3] <= strings < s[3] + s[5])
    start = strings - load[3] + load[2] + runpath
    end = data.index(0, start)
    new = b'$ORIGIN'
    assert end - start >= len(new), path
    data[start:end] = new + b'\0' * (end - start - len(new))
    open(path, 'wb').write(data)
