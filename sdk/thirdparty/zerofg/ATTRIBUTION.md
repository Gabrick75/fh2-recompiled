# Using ZeroFG in your project: attribution

ZeroFG is free to use in any project, open or closed, under either license
below. Integrators only owe the attribution those licenses require. This page
gives you ready-made text for it, so the credit takes two minutes and nobody
has to guess what is needed.

## 1. Pick a license

ZeroFG is `Apache-2.0 OR GPL-2.0-or-later`, at your option:

| Your project is | Use ZeroFG under |
|---|---|
| Apache-2.0, MIT, BSD, closed source or anything permissive | Apache-2.0 ([`LICENSE`](LICENSE)) |
| GPL-2.0-only (RPCS3 and its ports, for example) | GPL-2.0-or-later ([`LICENSE-GPL-2.0`](LICENSE-GPL-2.0)) |
| GPL-2.0-or-later or GPL-3.0 | either one; say which |

## 2. Keep the license files

Ship the text of the license you chose with your source, and with your app if
it has a licenses screen. If you vendor ZeroFG as a folder, keep `LICENSE` and
`LICENSE-GPL-2.0` in it as they are.

If you use anything from `host/xendroid/` or `host/portable/include/xenia/`,
those files also carry Xenia's BSD 3-Clause license
([`LICENSE-Xenia`](host/xendroid/LICENSE-Xenia)): keep that one too. The
engine and the presenter have no Xenia code.

## 3. Paste the notice

Put this in your `NOTICE`, `THIRD_PARTY_NOTICES`, `SOURCE.md` or the
equivalent. Fill in the brackets:

```text
ZeroFG — frame generation for mobile GPUs
https://github.com/ZeroFGLabs/ZeroFG
Copyright 2026 hy300leosquizz and the ZeroFG contributors
Version: [1.3.0] (commit [1e4b887])
Used under: [Apache-2.0 | GPL-2.0-or-later]
Local changes: [none | short list, or "see patches/0001-zerofg.patch"]
```

`Local changes` is not a formality: Apache-2.0 asks modified files to say they
were changed. One line per change is enough, and it tells the next person
where your fixes are.

## 4. Mark patched files

When you carry ZeroFG as a patch over another tree, keep or add an SPDX line at
the top of each ZeroFG file and say it is modified:

```c
// SPDX-License-Identifier: Apache-2.0 OR GPL-2.0-or-later
// From ZeroFG 1.3.0 (https://github.com/ZeroFGLabs/ZeroFG), modified for [your project].
```

## 5. In the app (optional, appreciated)

Not required by either license, but it helps users know where reports go:

> Frame generation: ZeroFG ([link])

A line in the About or licenses screen, or in the frame generation setting's
description, is plenty.

## 6. Tell us

Not required either, but we like to know where ZeroFG runs. A
host can also send us its fixes, so the next release has them. Open an issue,
or write to **fgzerofg@gmail.com**.
