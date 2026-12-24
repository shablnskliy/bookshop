@echo off
cd /d "%~dp0"
for %%s in (inventory payments notifications orders) do start "%%s" java -Xmx128m -jar "%%s\target\%%s-1.0.jar"
