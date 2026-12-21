$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

# Seguridad: que no se cuele ningun archivo de firma
$prohibidos = Get-ChildItem -Recurse -Force -File | Where-Object { $_.Name -eq 'keystore.properties' -or $_.Extension -eq '.keystore' }
if ($prohibidos) {
    Write-Host 'OJO: hay archivos de firma en la carpeta. Quitalos antes de subir nada:'
    $prohibidos | ForEach-Object { Write-Host $_.FullName }
    pause
    exit 1
}

git init -b main
git add .
git commit -m "Miratela multiplataforma: base iOS"
git remote add origin https://github.com/dr6214362-rgb/miratela.git
git push -u origin main

Write-Host ''
Write-Host 'OK: Miratela subida a GitHub'
pause
