# Pose les règles de Toxiproxy (à relancer après chaque redémarrage du conteneur toxiproxy).
#   « direct » : port 8443 -> nginx:443, aucun délai
#   « 3g »     : port 9443 -> nginx:443, latence 200 ms ± 50 ms dans chaque sens
#                (aller-retour d'environ 400 ms) et débit d'environ 125 Ko/s par connexion
#
# Utilisation (PowerShell, depuis la racine du dépôt) :  .\charge\configurer-toxiproxy.ps1

$ErrorActionPreference = "Stop"
$api = "http://127.0.0.1:8474"
# Toxiproxy refuse les agents qui ressemblent à un navigateur (PowerShell s'annonce « Mozilla »).
$agent = "odc-charge"

function Envoyer-Json($methode, $adresse, $objet) {
    $corps = $objet | ConvertTo-Json -Depth 5
    Invoke-RestMethod -Method $methode -Uri "$api$adresse" -UserAgent $agent -ContentType "application/json" -Body $corps | Out-Null
}

# 1. On repart de zéro : les proxys déjà créés sont retirés
$existants = Invoke-RestMethod -UserAgent $agent -Method Get -Uri "$api/proxies"
foreach ($nom in $existants.PSObject.Properties.Name) {
    Invoke-RestMethod -UserAgent $agent -Method Delete -Uri "$api/proxies/$nom" | Out-Null
}

# 2. Les deux proxys
Envoyer-Json Post "/proxies" @{ name = "direct"; listen = "0.0.0.0:8443"; upstream = "nginx:443"; enabled = $true }
Envoyer-Json Post "/proxies" @{ name = "3g"; listen = "0.0.0.0:9443"; upstream = "nginx:443"; enabled = $true }

# 3. Les règles du réseau « 3G » (downstream : serveur -> téléphone ; upstream : téléphone -> serveur)
foreach ($sens in @("downstream", "upstream")) {
    Envoyer-Json Post "/proxies/3g/toxics" @{
        name = "latence_$sens"; type = "latency"; stream = $sens; toxicity = 1.0
        attributes = @{ latency = 200; jitter = 50 }
    }
    Envoyer-Json Post "/proxies/3g/toxics" @{
        name = "debit_$sens"; type = "bandwidth"; stream = $sens; toxicity = 1.0
        attributes = @{ rate = 125 }   # en Ko/s, pour chaque connexion
    }
}

Write-Host "Toxiproxy configuré :"
Invoke-RestMethod -UserAgent $agent -Method Get -Uri "$api/proxies" | ConvertTo-Json -Depth 6
