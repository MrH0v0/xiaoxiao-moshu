@echo off
setlocal
cd /d "H:\CodexPlaytest\holy-swords-bedrock-20261203-134235\qa\hands-on" || exit /b 1
set "MOD_CLASSES=cleavetime%%%%H:\CodexPlaytest\holy-swords-bedrock-20261203-134235\qa\hands-on\candidate;cleavetime%%%%H:\CodexPlaytest\holy-swords-bedrock-20261203-134235\qa\hands-on\probe"
if /I "%~1"=="--check" (echo %MOD_CLASSES% & exit /b 0)
start "" "C:\Users\H\AppData\Roaming\.minecraft\runtime\java-runtime-delta\bin\javaw.exe" -Xms256m -Xmx3100m -XX:ActiveProcessorCount=5 -cp "C:\Users\H\.codex\visualizations\2026\12\02\01a23761-45d8-7621-9eec-61385ada8bf8\holy-swords-surge\qa\runtime\moddev\artifacts\neoforge-21.1.268.jar" "@C:\Users\H\.codex\visualizations\2026\12\02\01a23761-45d8-7621-9eec-61385ada8bf8\holy-swords-surge\qa\runtime\moddev\clientRunVmArgs.txt" "@H:\CodexPlaytest\holy-swords-bedrock-20261203-134235\qa\hands-on\program.args"
endlocal
