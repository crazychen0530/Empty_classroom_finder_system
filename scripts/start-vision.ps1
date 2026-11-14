param(
    [Parameter(Mandatory=$true)][long]$CameraId,
    [string]$Backend = 'http://127.0.0.1:8080',
    [int]$Duration = 0,
    [switch]$Headless,
    [ValidateSet('Debug','Release')][string]$Configuration = 'Release'
)
. "$PSScriptRoot\env.ps1"
if (!$env:CAMPUS_CAMERA_TOKEN) { throw 'Set CAMPUS_CAMERA_TOKEN to the device token shown when registering the camera.' }
$device = Invoke-RestMethod "$Backend/api/cameras/$CameraId/config" -Headers @{'X-Camera-Token'=$env:CAMPUS_CAMERA_TOKEN}
if ($device.code -ne 200) { throw $device.message }
if ($device.data.connection.mode -eq 'ONVIF') { throw 'ONVIF requires the Python worker: python vision/worker.py --camera-id ID --backend URL. Native C++ supports direct stream URLs.' }
$env:CAMPUS_CAMERA_SOURCE = $device.data.source
$env:CAMPUS_CAMERA_CONFIG_VERSION = [string]$device.data.configVersion
$env:OPENCV_FFMPEG_CAPTURE_OPTIONS = 'rtsp_transport;' + $device.data.connection.transport
$env:OPENCV_FFMPEG_LOGLEVEL = '-8'
$exe = Join-Path $ProjectRoot "vision\build\$Configuration\face_detection.exe"
if (!(Test-Path -LiteralPath $exe)) { & "$PSScriptRoot\build-vision.ps1" -Configuration $Configuration }
$visionArgs = @('--room',$device.data.roomNumber,'--backend',"$Backend/api/cameras/$CameraId/observations",'--duration',"$Duration",'--model',"$ProjectRoot\vision\models\haarcascade_frontalface_default.xml")
if ($Headless) { $visionArgs += '--headless' }
& $exe @visionArgs
if ($LASTEXITCODE -ne 0) { throw "Vision exited with code $LASTEXITCODE" }
