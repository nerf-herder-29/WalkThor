#!/usr/bin/env python3
"""Builds ui/SettingsIndex.kt (what Settings' Search looks through) from the settings' own rows.
Run it after adding or renaming a setting; a test checks the index matches."""
import re, pathlib
UI = pathlib.Path(__file__).resolve().parent.parent / 'app/src/main/java/com/nerfherder/walkthor/ui'
LIT = re.compile(r'"((?:[^"\\]|\\.)*)"')

def rows(path, fixed_section=None):
    out = []; section = fixed_section; group = None
    lines = path.read_text().split('\n')
    for i, line in enumerate(lines):
        m = re.search(r'SettingsSection\.(\w+) ->', line)
        if m and fixed_section is None: section = m.group(1); group = None
        m = re.search(r'SettingsGroup\("((?:[^"\\]|\\.)*)"', line)
        if m: group = m.group(1)
        m = re.search(r'\bSetting(?:Row|Switch)\(', line)
        if not m or 'fun Setting' in line: continue
        rest = line[m.end():]
        args = []
        j = i
        text = rest
        while len(args) < 2 and j < i + 4:
            if args or text.strip():
                s = text.strip()
                if s.startswith('"'):
                    args.append(LIT.match(s).group(1))
                elif s.startswith('if ') and LIT.search(s):
                    args.append(LIT.search(s).group(1))
                elif s and not s.startswith(')'):
                    args.append(None)
            j += 1
            if j < len(lines): text = lines[j]
        title = args[0] if args else None
        # (rows that only say how things stand right now aren't settings to find)
        if title and section and section != 'SEARCH' and title not in ('No controllers found',):
            out.append((section, group, title, args[1] if len(args) > 1 else None))
    return out

items = []
seen = set()
for s_, g, t, d in rows(UI / 'LibraryScreen.kt') + rows(UI / 'ConnectivityPanel.kt', 'CONNECTIVITY') + rows(UI / 'ControllersPanel.kt', 'CONNECTIVITY'):
    if d and '${' in d: d = None  # worked out when shown
    if (s_, t) in seen:
        # the same setting written twice (one line or another): keep the one with a description
        if d: items = [(a, b, c, d if (a, c) == (s_, t) and e is None else e) for a, b, c, e in items]
        continue
    seen.add((s_, t)); items.append((s_, g, t, d))
def k(s): return 'null' if s is None else '"' + s.replace('$', '\\$') + '"'
body = ',\n'.join(f'    SettingsIndex.Entry(SettingsSection.{s}, {k(g)}, {k(t)}, {k(d)})' for s, g, t, d in items)
(UI / 'SettingsIndex.kt').write_text(f'''package com.nerfherder.walkthor.ui

// Made by tools/settings_index.py from the settings' rows. Don't edit by hand.

/** Every setting, for Settings' Search: where it lives, its name and the line under it. */
object SettingsIndex {{
    data class Entry(val section: SettingsSection, val group: String?, val title: String, val subtitle: String?)

    val all: List<Entry> = listOf(
{body},
    )
}}
''')
print(len(items), 'settings')
