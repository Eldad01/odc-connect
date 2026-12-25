# Génère un certificat HTTPS auto-signé pour le test de charge (valable 30 jours).
# Les fichiers vont dans charge/certificats/ (ignoré par Git), avec les mêmes noms qu'en production.
# OpenSSL est lancé dans un petit conteneur Docker : rien à installer sur Windows.
#
# Utilisation (PowerShell, depuis la racine du dépôt) :  .\charge\generer-certificat.ps1

$ErrorActionPreference = "Stop"
$dossier = Join-Path $PSScriptRoot "certificats"
New-Item -ItemType Directory -Force -Path $dossier | Out-Null

docker run --rm -v "${dossier}:/certs" alpine/openssl req -x509 -newkey rsa:2048 -nodes -days 30 `
    -subj "/CN=odc-charge" -keyout /certs/cle.pem -out /certs/certificat.pem
if ($LASTEXITCODE -ne 0) { throw "La génération du certificat a échoué (Docker Desktop est-il lancé ?)." }

Write-Host "Certificat créé : $dossier\certificat.pem et $dossier\cle.pem"
