# Lists copied code in the app: 10 or more equal lines in a row, ignoring blanks, imports,
# comments, annotations and lone braces. Run from the repo root: python3 <this file>
# The count is the number of copied lines between those files (it can sum several blocks); the
# position is the first copy. dupranges.py shows each block of one pair.
import collections
import os
import re

ROOT = 'app/src/main/java/com/best/deskclock'
WINDOW = 10
SKIP_PREFIXES = ('//', '*', '/*', 'import ', 'package ', '@')
SKIP_LINES = ('}', '{', '});', ')')

index = collections.defaultdict(list)
for folder, _, files in os.walk(ROOT):
    for name in files:
        if not name.endswith('.java'):
            continue
        path = os.path.join(folder, name)
        lines = []
        for number, line in enumerate(open(path, encoding='utf-8'), 1):
            text = line.strip()
            if not text or text.startswith(SKIP_PREFIXES) or text in SKIP_LINES:
                continue
            lines.append((number, re.sub(r'\s+', ' ', text)))
        for k in range(len(lines) - WINDOW + 1):
            key = '\n'.join(text for _, text in lines[k:k + WINDOW])
            index[key].append((path[len(ROOT) + 1:], lines[k][0]))

pairs = collections.Counter()
where = {}
for key, places in index.items():
    if len(places) > 1:
        files = tuple(sorted({path for path, _ in places}))
        pairs[files] += 1
        where.setdefault(files, places)
for files, windows in pairs.most_common(40):
    print(windows + WINDOW - 1, 'lines', ' | '.join(f'{p}:{n}' for p, n in sorted(where[files])[:4]))
