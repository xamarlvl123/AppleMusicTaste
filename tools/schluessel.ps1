# Erstellt deinen Signaturschlüssel und führt dich durch die zwei GitHub-Secrets.
#
# Welches Problem löst das? Android erkennt an der Signatur, dass ein Update wirklich vom selben Absender kommt.
# Mit einem anderen Schlüssel müsstest du die App löschen, und deine Bewertungen wären weg.
# Der Schlüssel entsteht nur auf deinem PC. Er wird nirgendwohin geschickt, du trägst ihn selbst bei GitHub ein.
param([string]$Ordner = (Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'MusicTaste TV Schluessel'), [switch]$NurErstellen)
$ErrorActionPreference = 'Stop'
$datei = Join-Path $Ordner 'schluessel.p12'
$text = Join-Path $Ordner 'KEYSTORE_BASE64.txt'
$pw = Join-Path $Ordner 'KEYSTORE_PASSWORD.txt'

if (Test-Path $datei) {
    Write-Host "`nDu hast schon einen Schlüssel, ich nehme den vorhandenen:`n  $Ordner" -ForegroundColor Yellow
} else {
    New-Item -ItemType Directory -Force $Ordner | Out-Null
    # Passwort: 32 zufällige Zeichen
    $zufall = New-Object byte[] 24
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    $rng.GetBytes($zufall)
    $passwort = [Convert]::ToBase64String($zufall).Replace('+', 'a').Replace('/', 'b')
    # Schlüssel, 40 Jahre gültig
    $rsa = [Security.Cryptography.RSA]::Create(3072)
    $anfrage = New-Object Security.Cryptography.X509Certificates.CertificateRequest('CN=MusicTaste TV', $rsa, [Security.Cryptography.HashAlgorithmName]::SHA256, [Security.Cryptography.RSASignaturePadding]::Pkcs1)
    $zertifikat = $anfrage.CreateSelfSigned([DateTimeOffset]::UtcNow.AddDays(-1), [DateTimeOffset]::UtcNow.AddYears(40))
    $inhalt = $zertifikat.Export([Security.Cryptography.X509Certificates.X509ContentType]::Pfx, $passwort)
    [IO.File]::WriteAllText($pw, $passwort)
    [IO.File]::WriteAllText($text, [Convert]::ToBase64String($inhalt))
    [IO.File]::WriteAllBytes($datei, $inhalt)
    Write-Host "`nFertig, dein Schlüssel liegt hier:`n  $Ordner" -ForegroundColor Green
}
if ($NurErstellen) { return }

Write-Host "`nWICHTIG: Kopiere diesen Ordner an einen zweiten Ort, zum Beispiel auf einen USB-Stick." -ForegroundColor Yellow
Write-Host "Ohne ihn kannst du die App nie wieder aktualisieren. Zeig ihn niemandem.`n"

$seite = 'https://github.com/xamarlvl123/AppleMusicTaste/settings/secrets/actions/new'
Set-Clipboard -Value ([IO.File]::ReadAllText($text))
Write-Host "SCHRITT 1 von 2: Gleich öffnet sich GitHub." -ForegroundColor Cyan
Write-Host "  Name:    KEYSTORE_BASE64"
Write-Host "  Secret:  hineinklicken und Strg+V drücken (liegt schon in der Zwischenablage)"
Write-Host "  Dann auf 'Add secret' klicken."
Start-Process $seite
Read-Host "`nErledigt? Dann Enter drücken"

Set-Clipboard -Value ([IO.File]::ReadAllText($pw))
Write-Host "`nSCHRITT 2 von 2: Nochmal dieselbe Seite." -ForegroundColor Cyan
Write-Host "  Name:    KEYSTORE_PASSWORD"
Write-Host "  Secret:  hineinklicken und Strg+V drücken"
Write-Host "  Dann auf 'Add secret' klicken."
Start-Process $seite
Read-Host "`nErledigt? Dann Enter drücken"
Set-Clipboard -Value ' '
Write-Host "`nGeschafft. Ab jetzt baut GitHub deine App immer mit diesem Schlüssel." -ForegroundColor Green
Read-Host "Enter schließt das Fenster"
