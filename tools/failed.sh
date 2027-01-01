#!/bin/sh
# Что упало в последнем прогоне gametest: имя и причина
cd "$(dirname "$0")/.." || exit 1
python3 - <<'P'
import xml.etree.ElementTree as T
cases=list(T.parse('build/gametest.xml').getroot().iter('testcase'))
bad=[(c.get('name'),(k.get('message') or k.text or '')[:900]) for c in cases for k in c if k.tag in('failure','error')]
print(len(cases),'тестов, упало',len(bad))
for b in bad: print('-',*b)
P
