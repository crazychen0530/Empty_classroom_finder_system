param([ValidateSet('Debug', 'Release')][string]$Configuration = 'Release')
. "$PSScriptRoot\env.ps1"
& cmake -S "$ProjectRoot\vision" -B "$ProjectRoot\vision\build" -G 'Visual Studio 17 2022' -A x64
if ($LASTEXITCODE -ne 0) { throw 'CMake configuration failed' }
& cmake --build "$ProjectRoot\vision\build" --config $Configuration
if ($LASTEXITCODE -ne 0) { throw 'C++ build failed' }
