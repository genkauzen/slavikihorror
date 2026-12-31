#!/usr/bin/env python3
"""Скачать Sonniss GDC 2026 в sound/raw. python3 sound/fetch.py ; состояние: python3 sound/fetch.py status
Уходит в фон отдельным процессом и живёт без Клода и терминала. Обрыв сети, сон или перезагрузка не страшны:
запусти ещё раз, продолжит с того же места. Закончив, завершается сам, в автозагрузку ничего не ставит."""
import fcntl, os, pathlib, shutil, subprocess, sys, threading, time, zipfile

RAW = pathlib.Path(__file__).resolve().parent / 'raw'
ZIP, OUT, LOG = RAW / '_zip', RAW / 'sonniss-gdc-2026', RAW / 'загрузка.log'
URL = 'https://downloads.sonniss.com/Sonniss.com-GDC2026-GameAudioBundle{}of5.zip'
SIZE = {1: 1301592146, 2: 1418237636, 3: 1490753131, 4: 1853924113, 5: 856448992}      # content-length с сервера


def ready(i): return (OUT / f'.часть{i}').exists()


def say(text):
    with LOG.open('a') as f: f.write(time.strftime('%d.%m %H:%M:%S ') + text + '\n')


def status():
    got = sum(SIZE[i] if ready(i) else (ZIP / f'{i}.zip').stat().st_size if (ZIP / f'{i}.zip').exists() else 0 for i in SIZE)
    print(f'Скачано {got / 1e9:.2f} из {sum(SIZE.values()) / 1e9:.2f} ГБ, распаковано частей: {sum(map(ready, SIZE))} из 5')
    if LOG.exists(): print(*LOG.read_text().splitlines()[-6:], sep='\n')


def fetch(i):
    f, tries, broken = ZIP / f'{i}.zip', 0, 0
    while not ready(i):
        have = f.stat().st_size if f.exists() else 0
        if have > SIZE[i]: f.unlink(); continue
        if have < SIZE[i]:
            # чётная попытка - через прокси, если он задан; нечётная - напрямую: прокси Клода исчезает вместе с ним
            direct = ['--noproxy', '*'] if tries % 2 else []
            r = subprocess.run(['curl', '-sSfL', '-C', '-', '--connect-timeout', '15', '--speed-limit', '2000', '--speed-time', '45',
                                '-A', 'sound-fetch/1.0', *direct, '-o', str(f), URL.format(i)], capture_output=True, text=True)
            grew = f.exists() and f.stat().st_size > have
            if r.returncode:
                if tries % 20 == 0: say(f'часть {i}: обрыв ({r.stderr.strip()[-120:]}), пробую дальше')
                tries += 1
                if tries > 2000: say(f'часть {i}: сдаюсь, запусти скрипт позже'); return
                time.sleep(2 if grew else min(60, 2 + tries))
            continue
        try:
            with unpack, zipfile.ZipFile(f) as z:   # контрольные суммы сверяются при распаковке
                for m in z.infolist():
                    if not m.is_dir(): z.extract(m, OUT)
        except (zipfile.BadZipFile, OSError) as e:
            broken += 1
            say(f'часть {i}: распаковка не удалась ({e})')
            if isinstance(e, OSError) or broken > 2: return
            f.unlink(); continue
        (OUT / f'.часть{i}').touch(); f.unlink()
        say(f'часть {i}: готова')


if sys.argv[1:] == ['status']: status(); sys.exit()
ZIP.mkdir(parents=True, exist_ok=True); OUT.mkdir(exist_ok=True)
lock = (RAW / '.lock').open('w')
try: fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
except OSError: print('Уже качается.'); status(); sys.exit()
if shutil.disk_usage(RAW).free < 20e9: sys.exit('Нужно хотя бы 20 ГБ свободного места')
if os.fork(): print('Ушло в фон. Состояние: python3 sound/fetch.py status'); os._exit(0)
os.setsid()
if os.fork(): os._exit(0)
null = os.open(os.devnull, os.O_RDWR)
for fd in (0, 1, 2): os.dup2(null, fd)
say(f'старт, процесс {os.getpid()}')
# пока качается, Mac не засыпает сам; закрытая крышка его всё равно усыпит
subprocess.Popen(['caffeinate', '-i', '-w', str(os.getpid())])
unpack = threading.Lock()
jobs = [threading.Thread(target=fetch, args=(i,)) for i in SIZE]
for j in jobs: j.start()
for j in jobs: j.join()
if all(map(ready, SIZE)):
    shutil.rmtree(ZIP)
    say(f"ГОТОВО: звуков {sum(1 for p in OUT.rglob('*') if p.suffix.lower() == '.wav')}")
else: say('закончил не всё, запусти ещё раз')
