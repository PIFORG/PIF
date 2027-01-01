# Lance le service vocal local de Finboursa sur 127.0.0.1:3010 (voix XTTS-v2 + dictée Whisper).
# Premier lancement : crée l'environnement .venv et installe les dépendances (plusieurs Go).
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if (-not (Test-Path .venv)) {
  py -3.10 -m venv .venv
  .\.venv\Scripts\python.exe -m pip install --upgrade pip
  .\.venv\Scripts\python.exe -m pip install torch==2.6.0 torchaudio==2.6.0 --index-url https://download.pytorch.org/whl/cu124
  .\.venv\Scripts\python.exe -m pip install -r requirements.txt
}
$env:COQUI_TOS_AGREED = '1'
$env:PYTHONIOENCODING = 'utf-8'
.\.venv\Scripts\python.exe server.py
