# PowerShell 7 and JDK 17. Frames, if supplied, are named 000.jpg ... 412.jpg.
param([string]$Frames = '',[switch]$Batch)
$ErrorActionPreference='Stop'
Set-Location -LiteralPath $PSScriptRoot
if($env:JAVA_HOME){$env:PATH="$env:JAVA_HOME\bin;$env:PATH"}
New-Item -ItemType Directory -Force -Path out/test | Out-Null
$core=Get-ChildItem src/local/cue -Filter '*.java' | Where-Object { $_.BaseName -in 'Vision','Physics','Scene','Ink','Teams','CapturePlan','Calibration','Coach','Gauge','Strength','Drive','FastCue','ViewMode' }
& javac -encoding UTF-8 -d out/test $core.FullName (Get-ChildItem tests/*.java).FullName
if($LASTEXITCODE -ne 0){throw "Cannot compile tests"}
$base=@('-Xmx512m','-Dfile.encoding=UTF-8','-cp','out/test')
if($Frames){
    $folder=(Resolve-Path -LiteralPath $Frames).Path
    $base += "-Dframes=$folder"
    & java @base local.cue.Checks frames
}else{ & java @base local.cue.Checks }
if($LASTEXITCODE -ne 0){throw "Check failed"}
if($Frames){ & java @base local.cue.FeatureChecks frames }else{ & java @base local.cue.FeatureChecks }
if($LASTEXITCODE -ne 0){throw "Feature checks failed"}
& java @base local.cue.CoachChecks
if($LASTEXITCODE -ne 0){throw "Coach checks failed"}
& java @base local.cue.PowerChecks
if($LASTEXITCODE -ne 0){throw "Power checks failed"}
& java @base local.cue.ComboChecks
if($LASTEXITCODE -ne 0){throw "Combo checks failed"}
& java @base local.cue.BoardReplay14
if($LASTEXITCODE -ne 0){throw "Fixed board replay failed"}
& java @base local.cue.FitSeed
if($LASTEXITCODE -ne 0){throw "Training seed differs from observations"}
& java @base local.cue.FitStrength14
if($LASTEXITCODE -ne 0){throw "Speed fit failed"}
if($Batch -and $Frames){
    & java @base local.cue.Batch 413
    if($LASTEXITCODE -ne 0){throw "Replay failed"}
}
