# Распознавание слов для мимика

[tinyASR](https://github.com/dkaraush/tinyasr), Apache-2.0. Пакет en-ru-uk, используется только русский. Детектор речи Silero VAD, MIT.
В мод и в архив CurseForge не входит: `deploy.sh` и `dev.sh` копируют папку в `config/slaviki_asr/` на компьютере хоста.
Библиотеки здесь собраны под:
- Mac Apple Silicon: `libtinyasr.dylib` (`cargo rustc --offline --release --lib --features c-api --crate-type cdylib`)
- Windows x64: `tinyasr.dll` (`CARGO_TARGET_X86_64_PC_WINDOWS_GNU_LINKER=x86_64-w64-mingw32-gcc cargo rustc --offline --release --target x86_64-pc-windows-gnu --lib --features c-api --crate-type cdylib`)
На остальных платформах, или если файлов нет в `config/slaviki_asr/`, фразы разбираются по интонации.
