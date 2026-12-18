# KloronAddons music panel: once a second prints what Windows says is playing (title, artist, time, cover) as one JSON line.
# Only reads Windows' media session (the same info the volume flyout shows); sends nothing anywhere. Ends when the game closes.
# A line "vol 0.5" on stdin sets the volume of the playing app only (Windows' volume mixer), never the game's.
param([int]$game)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Runtime.WindowsRuntime
Add-Type -AssemblyName System.Drawing
$asTask = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' } | Select-Object -First 1
function Await($op, [Type]$t) { $task = $asTask.MakeGenericMethod($t).Invoke($null, @($op)); $task.Wait(-1) | Out-Null; $task.Result }
[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime] | Out-Null
[Windows.Storage.Streams.IRandomAccessStreamWithContentType,Windows.Storage.Streams,ContentType=WindowsRuntime] | Out-Null
[Windows.Storage.Streams.IInputStream,Windows.Storage.Streams,ContentType=WindowsRuntime] | Out-Null
$asStream = [System.IO.WindowsRuntimeStreamExtensions].GetMethod('AsStreamForRead', [Type[]]@([Windows.Storage.Streams.IInputStream]))
Add-Type -TypeDefinition @'
using System; using System.Runtime.InteropServices;
namespace KloronAddons {
[ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IMMDeviceEnumerator { [PreserveSig] int NotUsed(); [PreserveSig] int GetDefaultAudioEndpoint(int flow, int role, out IMMDevice dev); }
[ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IMMDevice { [PreserveSig] int Activate(ref Guid iid, int ctx, IntPtr p, [MarshalAs(UnmanagedType.IUnknown)] out object o); }
[ComImport, Guid("77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IAudioSessionManager2 { [PreserveSig] int NotUsed1(); [PreserveSig] int NotUsed2(); [PreserveSig] int GetSessionEnumerator(out IAudioSessionEnumerator e); }
[ComImport, Guid("E2F5BB11-0570-40CA-ACDD-3AA01277DEE8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IAudioSessionEnumerator { [PreserveSig] int GetCount(out int n); [PreserveSig] int GetSession(int i, out IAudioSessionControl2 s); }
// IAudioSessionControl (9 methods) + GetSessionIdentifier, GetSessionInstanceIdentifier come before GetProcessId
[ComImport, Guid("bfb7ff88-7239-4fc9-8fa2-07c950be9c6d"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IAudioSessionControl2 { [PreserveSig] int m0(); [PreserveSig] int m1(); [PreserveSig] int m2(); [PreserveSig] int m3(); [PreserveSig] int m4(); [PreserveSig] int m5(); [PreserveSig] int m6(); [PreserveSig] int m7(); [PreserveSig] int m8(); [PreserveSig] int m9(); [PreserveSig] int m10(); [PreserveSig] int GetProcessId(out uint pid); }
[ComImport, Guid("87CE5498-68D6-44E5-9215-6DA47EF883D8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface ISimpleAudioVolume { [PreserveSig] int SetMasterVolume(float v, ref Guid ctx); [PreserveSig] int GetMasterVolume(out float v); }
[ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")] class MMDeviceEnumerator { }
public static class Volume {
  // Volume (0..1) of the audio sessions whose process name is part of the playing app's id, set to `set` first when set is 0..1; -1 when none.
  public static float Run(string app, float set) {
    float result = -1;
    if (string.IsNullOrEmpty(app)) return result;
    var en = (IMMDeviceEnumerator)new MMDeviceEnumerator(); IMMDevice dev;
    if (en.GetDefaultAudioEndpoint(0, 1, out dev) != 0) return result;
    var iid = typeof(IAudioSessionManager2).GUID; object o;
    if (dev.Activate(ref iid, 23, IntPtr.Zero, out o) != 0) return result;
    IAudioSessionEnumerator se; ((IAudioSessionManager2)o).GetSessionEnumerator(out se); int n; se.GetCount(out n);
    for (int i = 0; i < n; i++) {
      IAudioSessionControl2 s; se.GetSession(i, out s); uint pid; s.GetProcessId(out pid); if (pid == 0) continue;
      string name; try { name = System.Diagnostics.Process.GetProcessById((int)pid).ProcessName; } catch { continue; }
      if (name.Length < 3 || app.IndexOf(name, StringComparison.OrdinalIgnoreCase) < 0) continue;
      var v = (ISimpleAudioVolume)s; var g = Guid.Empty;
      if (set >= 0 && set <= 1) v.SetMasterVolume(set, ref g);
      float cur; if (v.GetMasterVolume(out cur) == 0) result = Math.Max(result, cur);
    }
    return result;
  }
}}
'@
$mgr = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
$md5 = [Security.Cryptography.MD5]::Create()
$lastCover = $null
$stdin = New-Object IO.StreamReader([Console]::OpenStandardInput()) # Console.In would block on ReadLineAsync
$cmd = $stdin.ReadLineAsync()
$step = 0
while ($true) {
  # a line from the game: "vol 0.5" sets the playing app's volume
  $set = -1
  if ($cmd.IsCompleted) {
    $line = $cmd.Result
    if ($null -eq $line) { exit } # the game closed its end
    if ($line -match '^vol ([0-9.]+)$') { $set = [float]::Parse($Matches[1], [Globalization.CultureInfo]::InvariantCulture) }
    $cmd = $stdin.ReadLineAsync()
  }
  if ($set -lt 0 -and $step++ % 10 -ne 0) { Start-Sleep -Milliseconds 100; continue }
  # the game is gone (closed or crashed): stop too
  if ($game -and -not (Get-Process -Id $game -ErrorAction SilentlyContinue)) { exit }
  try {
    $s = $mgr.GetCurrentSession()
    if ($null -eq $s) { $lastCover = $null; '{}' }
    else {
      $p = Await ($s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
      $t = $s.GetTimelineProperties()
      $o = [ordered]@{ title = $p.Title; artist = $p.Artist; pos = [long]$t.Position.TotalMilliseconds; end = [long]$t.EndTime.TotalMilliseconds
        at = $t.LastUpdatedTime.ToUnixTimeMilliseconds(); playing = ($s.GetPlaybackInfo().PlaybackStatus -eq 'Playing')
        vol = [KloronAddons.Volume]::Run($s.SourceAppUserModelId, $set) }
      # the cover is read every time and sent when it changed: players often swap it a moment after the title
      if ($null -ne $p.Thumbnail) {
        try {
          $st = Await ($p.Thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])
          $raw = New-Object IO.MemoryStream; $asStream.Invoke($null, @($st)).CopyTo($raw)
          $hash = [Convert]::ToBase64String($md5.ComputeHash($raw.ToArray()))
          if ($hash -ne $lastCover) {
            $raw.Position = 0
            $img = [System.Drawing.Image]::FromStream($raw)
            $small = New-Object System.Drawing.Bitmap 64, 64
            $g = [System.Drawing.Graphics]::FromImage($small); $g.InterpolationMode = 'HighQualityBicubic'; $g.DrawImage($img, 0, 0, 64, 64); $g.Dispose()
            $ms = New-Object IO.MemoryStream; $small.Save($ms, [System.Drawing.Imaging.ImageFormat]::Png)
            $o.cover = [Convert]::ToBase64String($ms.ToArray()); $img.Dispose(); $small.Dispose()
            $lastCover = $hash
          }
        } catch { }
      }
      $o | ConvertTo-Json -Compress
    }
  } catch { '{}' }
  [Console]::Out.Flush()
}
