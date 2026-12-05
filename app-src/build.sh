#!/bin/bash
set -e
cd "$(dirname "$0")"
{ cat 00_head.html 10_body.html 20_ex.js 21_why.js 25_program.js 30_util.js 40_ui.js 50_app.js; printf '\n</script>\n</body>\n</html>\n'; } > ../index.html
wc -c ../index.html
