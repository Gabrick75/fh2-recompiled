#!/usr/bin/env python3
"""Generated code: the game's atomic operations stop taking the process-wide lock.

The Xbox 360 compiler writes every interlocked operation as

    mfmsr rN / mtmsrd r13,1 / lwarx / <arithmetic> / stwcx. / mtmsrd rN,1

The two mtmsrd only turn off the interrupts of that one core, so that nothing breaks the reservation. The generator
turns them into the SDK's global recursive mutex, so each reference count of the game made its threads wait for each
other (about 20 % of the two busiest game threads on the S23 Ultra, most of it in futex calls).

stwcx. is already a compare-and-swap here, so the lock adds nothing when only register arithmetic sits between the load
and the store. Only those sequences are changed. A sequence that touches other memory in between, or branches (compare
and swap, list heads), keeps the lock: there it also hides the ABA case that a real reservation would catch.

A full fence stays after the store. Running it again changes nothing.

    tools/atomicos_sin_trava.py app/generated/default [more folders] [--check]
"""
import glob
import os
import re
import sys

FENCE = r'\tstd::atomic_thread_fence\(std::memory_order_seq_cst\);\n'
# Register arithmetic the compiler puts between the load and the store: no memory, no branch.
ARITHMETIC = r'(?:addi|add|subf|and|andc|or|xor|nor|ori|xori|neg|mr|li) '
SEQUENCE = re.compile(
    r'\t// mfmsr (?P<reg>r\d+)\n' + FENCE +
    r'(?P<dest>\t[\w.]+\.u64 = )REX_CHECK_GLOBAL_LOCK\(\);\n'
    r'(?P<enter>\t// mtmsrd r13,1\n)' + FENCE +
    r'(?P<msr1>\tctx\.msr = [^\n]*\n)'
    r'\tREX_ENTER_GLOBAL_LOCK\(\);\n'
    r'(?P<body>\t// (?:lwarx|ldarx) [^\n]*\n(?:\t(?!//)[^\n]*\n)+'
    r'(?:\t// ' + ARITHMETIC + r'[^\n]*\n(?:\t(?!//)[^\n]*\n)+){0,3}'
    r'\t// (?:stwcx\.|stdcx\.) [^\n]*\n(?:\t(?!//)[^\n]*\n)+)'
    r'(?P<leave>\t// mtmsrd (?P=reg),1\n)' + FENCE +
    r'(?P<msr2>\tctx\.msr = [^\n]*\n)'
    r'\tREX_LEAVE_GLOBAL_LOCK\(\);\n')


def without_lock(m):
    if '__sync_bool_compare_and_swap' not in m['body']:  # the store must be the atomic one
        return m[0]
    return (f"\t// mfmsr {m['reg']} (atomicos_sin_trava.py: no global lock)\n{m['dest']}0x8000;\n"
            f"{m['enter']}{m['msr1']}{m['body']}{m['leave']}"
            f"\tstd::atomic_thread_fence(std::memory_order_seq_cst);\n{m['msr2']}")


def main():
    folders = [a for a in sys.argv[1:] if not a.startswith('--')]
    check = '--check' in sys.argv
    if not folders:
        sys.exit(__doc__)
    changed = locked = files = 0
    for folder in folders:
        for path in sorted(glob.glob(os.path.join(folder, '*.cpp'))):
            with open(path, encoding='utf-8', newline='') as f:
                text = f.read()
            new = SEQUENCE.sub(without_lock, text)
            changed += text.count('REX_ENTER_GLOBAL_LOCK();') - new.count('REX_ENTER_GLOBAL_LOCK();')
            locked += new.count('REX_ENTER_GLOBAL_LOCK();')
            if new != text:
                files += 1
                if not check:
                    with open(path, 'w', encoding='utf-8', newline='') as f:
                        f.write(new)
    print(f"{'would change' if check else 'changed'} {changed} sequences in {files} files; {locked} keep the global lock")


if __name__ == '__main__':
    main()
