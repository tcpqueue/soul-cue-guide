# Run with PowerShell 7 and JDK 17. ANDROID_JAR and BUILD_TOOLS may be absolute paths.
$ErrorActionPreference='Stop'
Set-Location -LiteralPath $PSScriptRoot
if(!$env:ANDROID_JAR){$env:ANDROID_JAR=Join-Path $env:ANDROID_HOME "platforms/android-35/android.jar"}
if(!$env:BUILD_TOOLS){$env:BUILD_TOOLS=Join-Path $env:ANDROID_HOME "build-tools/35.0.0"}
$jar=(Resolve-Path $env:ANDROID_JAR).Path
$tools=(Resolve-Path $env:BUILD_TOOLS).Path
if($env:JAVA_HOME){$env:PATH="$env:JAVA_HOME\bin;$env:PATH"}
function checkTool([string]$step){if($LASTEXITCODE -ne 0){throw "$step exited with $LASTEXITCODE"}}
$out=Join-Path $PSScriptRoot ("out/build-"+[Guid]::NewGuid().ToString("N").Substring(0,10))
New-Item -ItemType Directory -Path "$out/gen","$out/obj","$out/dex","signing" -Force | Out-Null
& "$tools/aapt2.exe" compile --dir res -o "$out/res.zip"
checkTool 'aapt compile'
& "$tools/aapt2.exe" link -I $jar --manifest AndroidManifest.xml --java "$out/gen" -o "$out/base.apk" "$out/res.zip"
checkTool 'aapt link'
$sources=Get-ChildItem src,"$out/gen" -Recurse -Filter *.java
& javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$jar;$tools/core-lambda-stubs.jar" -d "$out/obj" $sources.FullName
checkTool 'javac'
& jar cf "$out/classes.jar" -C "$out/obj" .
checkTool 'jar'
& java -cp "$tools/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 30 --lib $jar --output "$out/dex" "$out/classes.jar"
checkTool 'D8'
$z=[System.IO.Compression.ZipFile]::Open("$out/base.apk",[System.IO.Compression.ZipArchiveMode]::Update)
try{
    foreach($dex in Get-ChildItem "$out/dex/*.dex"){
        [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($z,$dex.FullName,$dex.Name,[IO.Compression.CompressionLevel]::NoCompression)|Out-Null
    }
}finally{$z.Dispose()}
& "$tools/zipalign.exe" -f -p 4 "$out/base.apk" "$out/aligned.apk"
checkTool 'zipalign'
$key=Join-Path $PSScriptRoot 'signing/local.p12'
$secret=Join-Path $PSScriptRoot 'signing/local.pass'
try {
    if(!(Test-Path $key)){
        if(Test-Path $secret){throw 'Key file is missing. Check signing directory before building.'}
        $env:CUE_LOCAL_PASS=[Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(36))
        [IO.File]::WriteAllText($secret,$env:CUE_LOCAL_PASS)
        & keytool -genkeypair -keystore $key -storetype PKCS12 -storepass:env CUE_LOCAL_PASS -keypass:env CUE_LOCAL_PASS -alias local -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=CueGuide Local"
        checkTool 'keytool'
    }
    $env:CUE_LOCAL_PASS=[IO.File]::ReadAllText($secret).Trim()
    & java -jar "$tools/lib/apksigner.jar" sign --ks $key --ks-key-alias local --ks-pass env:CUE_LOCAL_PASS --out "$out/CueGuide.apk" "$out/aligned.apk"
    checkTool 'apksigner sign'
}finally{$env:CUE_LOCAL_PASS=$null}
& java -jar "$tools/lib/apksigner.jar" verify --verbose "$out/CueGuide.apk"
checkTool 'apksigner verify'
& "$tools/zipalign.exe" -c -p 4 "$out/CueGuide.apk"
checkTool 'alignment'
Copy-Item -LiteralPath "$out/CueGuide.apk" -Destination out/CueGuide.apk -Force
Get-FileHash out/CueGuide.apk | Format-List Hash,Path
