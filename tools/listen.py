#!/usr/bin/env python3
"""Дать GPT-6.3 Astra послушать звук: tools/listen.py "вопрос" файл.ogg [файл ...]
Работает через codex app-server: ключ -i у codex exec принимает только картинки.
Astra видит только подписи «Клип 1, 2...», имён файлов не знает. EFFORT=low|medium|high. Только чтение, без сети.
Ответ: build/gpt/<время>-слух.md"""
import json, os, pathlib, subprocess, sys, tempfile, threading, time

# Слух сервер даёт только новому Codex: он лежит в приложении ChatGPT, консольный 0.174 звук выбрасывает
CODEX = '/Applications/ChatGPT.app/Contents/Resources/codex-cli/bin/codex'
ROOT = pathlib.Path(__file__).resolve().parent.parent


def listen(question, files, effort='medium', limit=600):
    tmp = tempfile.TemporaryDirectory()
    items = [{'type': 'text', 'text': question}]
    for i, f in enumerate(files, 1):
        wav = f'{tmp.name}/{i}.wav'
        subprocess.run(['ffmpeg', '-nostdin', '-v', 'error', '-y', '-i', str(f), '-vn', '-ac', '1', '-ar', '24000',
                        '-map_metadata', '-1', wav], check=True)
        items += [{'type': 'text', 'text': f'Клип {i}:'}, {'type': 'localAudio', 'path': wav}]
    p = subprocess.Popen([CODEX, 'app-server'], stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                         stderr=subprocess.DEVNULL, text=True)
    guard = threading.Timer(limit, p.kill)
    guard.start()

    def send(method, params, id=None):
        p.stdin.write(json.dumps({'method': method, 'params': params} | ({'id': id} if id else {})) + '\n')
        p.stdin.flush()

    text, tokens = [], '?'
    try:
        send('initialize', {'clientInfo': {'name': 'listen', 'version': '1'}}, 1)
        for line in p.stdout:
            m = json.loads(line)
            if 'error' in m and 'id' in m: raise SystemExit(f'Codex: {m["error"]}')
            if m.get('id') == 1:
                send('initialized', {})
                send('thread/start', {'model': 'gpt-6.3-astra', 'sandbox': 'read-only', 'approvalPolicy': 'never',
                                      'ephemeral': True, 'cwd': tmp.name}, 2)
            elif m.get('id') == 2:
                send('turn/start', {'threadId': m['result']['thread']['id'], 'effort': effort, 'input': items}, 3)
            elif m.get('method') == 'thread/tokenUsage/updated':
                tokens = m['params']['tokenUsage']['total']['totalTokens']
            elif m.get('method') == 'item/completed' and m['params']['item']['type'] == 'agentMessage':
                text.append(m['params']['item']['text'])
            elif m.get('method') == 'error':
                print('Codex:', m['params'], file=sys.stderr)
            elif m.get('method') == 'turn/completed':
                break
    finally:
        guard.cancel()
        p.terminate()
    if not text: raise SystemExit('Ответа нет')
    return text[-1], tokens


if __name__ == '__main__':
    if len(sys.argv) < 3: raise SystemExit(__doc__)
    answer, tokens = listen(sys.argv[1], sys.argv[2:], os.environ.get('EFFORT', 'medium'))
    out = ROOT / f'build/gpt/{time.strftime("%m%d-%H%M%S")}-{os.getpid()}-слух.md'
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(answer)
    print(answer, f'\n[Astra, токенов: {tokens}, ответ в {out}]')
