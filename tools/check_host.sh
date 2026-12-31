#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
src=app/src/main/java/org/arete/discipline
javac --release 17 -d "$work" "$src/DailyMath.java" "$src/MeshData.java" tests/CoreChecks.java
java -cp "$work" org.arete.discipline.CoreChecks
java tools/SyntaxCheck.java app/src
python3 - <<'PY'
import pathlib, json, xml.etree.ElementTree as E
root=pathlib.Path('app/src/main')
for f in root.rglob('*.xml'): E.parse(f)
assert not list(root.rglob('*.html')), 'HTML assets must not be present'
assert not any('import android.webkit' in f.read_text(encoding='utf-8') for f in root.rglob('*.java')), 'WebView import found'
c=json.loads((root/'assets/content.json').read_text(encoding='utf-8'))
expected={'marcus','seneca','epictetus','aristotle','socrates','plato','zeno','cleanthes','chrysippus','diogenes','epicurus','nietzsche','schopenhauer','laozi','confucius'}
assert len(c['philosophers'])==len(expected) and {p['id'] for p in c['philosophers']}==expected
assert len(c['lessons'])==9 and len(c['tools'])==5
print('XML, native-only structure and philosophy corpus checks passed')
PY
