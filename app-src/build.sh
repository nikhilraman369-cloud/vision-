#!/bin/bash
set -e
cd "$(dirname "$0")"
# Quote pools for the intro (one quote per line in quotes/*.txt).
python3 - <<'PY'
import json
def load(f): return [l.strip() for l in open(f, encoding='utf-8') if l.strip()]
open('22_quotes.js', 'w', encoding='utf-8').write(
  '/* Intro quotes: generated from app-src/quotes/*.txt by build.sh */\n'
  'const QUOTES_TIME = ' + json.dumps(load('quotes/time.txt'), ensure_ascii=False, separators=(',\n', ':')) + ';\n'
  'const QUOTES_GEN = ' + json.dumps(load('quotes/general.txt'), ensure_ascii=False, separators=(',\n', ':')) + ';\n')
PY
{ cat 00_head.html 10_body.html 20_ex.js 21_why.js 22_quotes.js 25_program.js 30_util.js 40_ui.js 50_app.js 60_intro.js; printf '\n</script>\n</body>\n</html>\n'; } > ../index.html
wc -c ../index.html
