#!/usr/bin/env python3
"""The Android build's R.java and BuildConfig.java, and the resources they name, for the computer's launcher.

make_resources.py <android res> <desktop res> <resources out> <java out>
"""
import pathlib
import re
import shutil
import subprocess
import sys

android, desktop, out, java = map(pathlib.Path, sys.argv[1:])
app = android.parents[2]
names = {'string': set(), 'drawable': set(), 'mipmap': set()}

for root in (android, desktop):
    for file in root.glob('values*/strings.xml'):
        names['string'].update(re.findall(r'<string name="(\w+)"', file.read_text('utf-8')))
        target = out / file.parent.name
        target.mkdir(parents=True, exist_ok=True)
        shutil.copy(file, target)
for kind, folder in (('drawable', 'drawable'), ('mipmap', 'mipmap-xxxhdpi')):
    (out / kind).mkdir(parents=True, exist_ok=True)
    for file in (android / folder).iterdir():
        if file.stem.startswith('ic_launcher'):
            continue
        names[kind].add(file.stem)
        shutil.copy(file, out / kind)

package = java / 'com/forzahorizon2/android'
package.mkdir(parents=True, exist_ok=True)
lines = ['package com.forzahorizon2.android;', '', 'public final class R {']
number = 0x7F000000
for kind, all_names in names.items():
    lines.append(f'    public static final class {kind} {{')
    for name in sorted(all_names):
        number += 1
        lines.append(f'        public static final int {name} = {number};')
    lines.append('    }')
lines.append('}')
(package / 'R.java').write_text('\n'.join(lines) + '\n', 'utf-8')


def git(*arguments):
    return subprocess.run(('git',) + arguments, capture_output=True, text=True, check=True).stdout.strip()


version = re.search(r"versionName '([^']+)'", (app / 'build.gradle').read_text('utf-8')).group(1)
library = re.search(r'^version=(.+)', pathlib.Path('tools/xenos/versao_biblioteca.txt').read_text('utf-8'), re.M).group(1)
commit = git('rev-parse', '--short', 'HEAD') + ('+' if git('status', '--porcelain', '-uno') else '')
(package / 'BuildConfig.java').write_text(f'''package com.forzahorizon2.android;

public final class BuildConfig {{
    public static final boolean DEBUG = false;
    public static final String APPLICATION_ID = "com.forzahorizon2.android";
    public static final String VERSION_NAME = "{version}";
    public static final String GIT_COMMIT = "{commit}";
    public static final String GIT_DATE = "{git('log', '-1', '--format=%cs')}";
    public static final String SHADER_LIBRARY = "{library}";
}}
''', 'utf-8')
