# Lance un scénario k6 contre le serveur de test et enregistre son résumé dans charge/resultats/.
#
# Exemples (sur le 2e PC, dans le dossier k6) :
#   .\lancer.ps1 -Scenario offres -Serveur 192.168.1.20 -Reseau direct
#   .\lancer.ps1 -Scenario offres -Serveur 192.168.1.20 -Reseau 3g
#   .\lancer.ps1 -Scenario offres -Serveur 192.168.1.20 -Essai     (20 utilisateurs, 1 minute)
#   .\lancer.ps1 -Scenario messagerie-pire-cas -Serveur 192.168.1.20   (ancien comportement, pour comparer)
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('offres', 'connexion', 'messagerie', 'messagerie-pire-cas', 'mixte', 'rupture')]
    [string] $Scenario,

    [Parameter(Mandatory = $true)]
    [string] $Serveur,

    [ValidateSet('direct', '3g')]
    [string] $Reseau = 'direct',

    [switch] $Essai,

    [int] $Decalage = 0
)

$port = if ($Reseau -eq '3g') { 9443 } else { 8443 }
$baseUrl = "https://${Serveur}:$port"
$resultats = Join-Path $PSScriptRoot '..\resultats'
New-Item -ItemType Directory -Force $resultats | Out-Null

$suffixe = if ($Essai) { '-essai' } else { '' }
$horodatage = Get-Date -Format 'yyyyMMdd-HHmmss'
$resume = Join-Path $resultats "$Scenario-$Reseau$suffixe-$horodatage.json"

$arguments = @('run', '-e', "BASE_URL=$baseUrl", '-e', "DECALAGE=$Decalage", '--summary-export', $resume)
if ($Essai) { $arguments += @('-e', 'ESSAI=1') }
$arguments += (Join-Path $PSScriptRoot "$Scenario.js")

Write-Host "Scénario $Scenario, réseau $Reseau, serveur $baseUrl"
Write-Host "Résumé : $resume"
& k6 @arguments
$code = $LASTEXITCODE
Write-Host ""
if ($code -eq 99) {
    Write-Host "Terminé : au moins un seuil du cahier des charges n'est PAS respecté (voir les lignes marquées d'une croix)."
} elseif ($code -ne 0) {
    Write-Host "k6 s'est arrêté avec le code $code (108 = arrêt automatique sur trop d'erreurs)."
} else {
    Write-Host "Terminé : tous les seuils sont respectés."
}
Write-Host "Fichier à envoyer : $resume"
