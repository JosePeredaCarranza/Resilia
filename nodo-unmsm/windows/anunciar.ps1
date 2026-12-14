# Windows PowerShell 5.1 proporciona la proyección WinRT incluida en Windows.
param([Parameter(Mandatory)][Guid]$Servicio)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$providerType = [Windows.Devices.Bluetooth.GenericAttributeProfile.GattServiceProvider, Windows.Devices.Bluetooth, ContentType=WindowsRuntime]
$resultType = [Windows.Devices.Bluetooth.GenericAttributeProfile.GattServiceProviderResult, Windows.Devices.Bluetooth, ContentType=WindowsRuntime]
$asTask = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.IsGenericMethod -and $_.GetParameters().Count -eq 1 -and
    $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation' + [char]96 + '1'
} | Select-Object -First 1
$operation = $providerType::CreateAsync($Servicio)
$task = $asTask.MakeGenericMethod($resultType).Invoke($null, @($operation))
if (!$task.Wait(5000)) { throw 'Bluetooth no responde' }
if ($task.Result.Error -ne 'Success') { throw "BLE: $($task.Result.Error)" }
$provider = $task.Result.ServiceProvider
$params = [Windows.Devices.Bluetooth.GenericAttributeProfile.GattServiceProviderAdvertisingParameters, Windows.Devices.Bluetooth, ContentType=WindowsRuntime]::new()
$params.IsConnectable = $true
$params.IsDiscoverable = $true
try {
    $provider.StartAdvertising($params)
    for ($i = 0; $i -lt 30 -and $provider.AdvertisementStatus -ne 'Started'; $i++) {
        Start-Sleep -Milliseconds 100
    }
    [Console]::WriteLine($provider.AdvertisementStatus.ToString())
    # Al cerrar el receptor se cierra la entrada y se retira el anuncio.
    [void][Console]::ReadLine()
} finally {
    $provider.StopAdvertising()
}
