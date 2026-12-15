# Shows every copied block between two files, with the line range in each, using the same
# filter as dups.py. Paths are relative to app/src/main/java/com/best/deskclock/.
# Run from the repo root: python3 <this file> timer/TimerItem.java timer/TimerItemCompact.java
import re
import sys

ROOT = 'app/src/main/java/com/best/deskclock/'
WINDOW = 10
SKIP_PREFIXES = ('//', '*', '/*', 'import ', 'package ', '@')
SKIP_LINES = ('}', '{', '});', ')')


def normalized(path):
    out = []
    for number, line in enumerate(open(ROOT + path, encoding='utf-8'), 1):
        text = line.strip()
        if not text or text.startswith(SKIP_PREFIXES) or text in SKIP_LINES:
            continue
        out.append((number, re.sub(r'\s+', ' ', text)))
    return out


a, b = normalized(sys.argv[1]), normalized(sys.argv[2])
starts = {}
for k in range(len(b) - WINDOW + 1):
    starts.setdefault(tuple(text for _, text in b[k:k + WINDOW]), k)
k = 0
while k <= len(a) - WINDOW:
    j = starts.get(tuple(text for _, text in a[k:k + WINDOW]))
    if j is None:
        k += 1
        continue
    n = WINDOW
    while k + n < len(a) and j + n < len(b) and a[k + n][1] == b[j + n][1]:
        n += 1
    print(f'{n} lines A:{a[k][0]}-{a[k + n - 1][0]} B:{b[j][0]}-{b[j + n - 1][0]}')
    k += n
