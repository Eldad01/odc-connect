# Relève toutes les 5 secondes l'usage CPU et mémoire des conteneurs du test de charge
# (docker stats) dans un fichier CSV de charge/resultats/. Arrêt : Ctrl+C.
#
# Utilisation (PowerShell, depuis la racine du dépôt) :  .\charge\surveillance.ps1
# Option : .\charge\surveillance.ps1 -Intervalle 10
#
# Lecture : CPU en % d'un cœur (100 % = 1 vCPU ; l'API est limitée à 125 %, PostgreSQL à 60 %,
# nginx à 15 %). Mémoire : utilisée / limite du conteneur.

param([int]$Intervalle = 5)

$dossier = Join-Path $PSScriptRoot "resultats"
New-Item -ItemType Directory -Force -Path $dossier | Out-Null
$fichier = Join-Path $dossier ("surveillance-" + (Get-Date -Format "yyyyMMdd-HHmmss") + ".csv")
"date;conteneur;cpu_pourcent;memoire_utilisee;memoire_limite;memoire_pourcent;reseau_entree_sortie;disque_lecture_ecriture" |
    Out-File -FilePath $fichier -Encoding utf8

Write-Host "Surveillance en cours dans $fichier (Ctrl+C pour arrêter)"
while ($true) {
    $debut = Get-Date
    $horodatage = $debut.ToString("yyyy-MM-dd HH:mm:ss")
    $lignes = docker stats --no-stream --format "{{.Name}};{{.CPUPerc}};{{.MemUsage}};{{.MemPerc}};{{.NetIO}};{{.BlockIO}}"
    foreach ($ligne in $lignes) {
        if ($ligne -notlike "odc-charge-*") { continue }
        $c = $ligne.Split(";")
        $memoire = $c[2].Split("/")
        $valeurs = @($horodatage, $c[0], $c[1].TrimEnd("%"), $memoire[0].Trim(), $memoire[1].Trim(),
            $c[3].TrimEnd("%"), $c[4], $c[5])
        ($valeurs -join ";") | Out-File -FilePath $fichier -Append -Encoding utf8
    }
    $attente = $Intervalle - ((Get-Date) - $debut).TotalSeconds
    if ($attente -gt 0) { Start-Sleep -Milliseconds ([int]($attente * 1000)) }
}
